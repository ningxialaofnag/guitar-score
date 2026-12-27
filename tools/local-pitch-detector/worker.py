#!/usr/bin/env python3
"""Local pitch-detector worker for the guitar-score JVM host boundary.

Protocol: newline-delimited JSON envelopes on stdin/stdout, protocol version
``local-pitch-detector/1.0``.  stdout is protocol-only; never add prints/logs.

This is the research v2.3 local Copisteria detector behind a managed process
boundary.  The adapter produces the frozen LineResult 1.0 surface.  The worker
projects raw detector duration/type/voice/measure candidates onto that result
and then adds accidental observations with their own raw class, score and whole
box (LineResult 1.1).  Candidate semantics are not calibrated truth, and known
raw defects remain tracked in the refinement queue.  Model weights and the
Copisteria runtime remain external to this repository; their real SHA-256 values
are part of the handshake identity and therefore of the host cache key.
"""
from __future__ import annotations

import argparse
import contextlib
import hashlib
import importlib.metadata
import importlib.util
import json
import os
import re
import shutil
import struct
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from typing import Any

HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))
import observation_producer  # noqa: E402
import semantic_producer  # noqa: E402
import expression_text_producer  # noqa: E402
import tempo_producer  # noqa: E402
import section_mark_producer  # noqa: E402
import hairpin_producer  # noqa: E402
import technique_text_producer  # noqa: E402


PROTOCOL_VERSION = "local-pitch-detector/1.0"
MODEL_ID = "copisteria/copista-28m+v12-geometry"
MODEL_VERSION = "v12"
PROMPT_VERSION = "no-llm-prompt/v2.3-v12-s1-adapter"
DETECTOR_WIDTH = 2380
SYSTEM_RE = re.compile(r"^(p[0-9]{3})-s([0-9]{2})$")


class WorkerError(Exception):
    def __init__(self, code: str, message: str, retryable: bool = False):
        super().__init__(message)
        self.code = code
        self.message = message
        self.retryable = retryable


class _ResidentDetectorRuntime:
    """Keep the read-only detector/evidence models loaded across worker requests.

    The existing adapter and v12 entry points are executed in this process with
    only their model constructors cached.  All files remain private to the
    worker's per-request temporary directory, and no request can reuse a prior
    system's image, detections or output.
    """

    def __init__(self, adapter_path: Path, v12_runner: Path, copisteria: Path):
        self.adapter_path = adapter_path.resolve()
        self.v12_runner = v12_runner.resolve()
        self.copisteria = copisteria.resolve()
        # The previous subprocess adapter received these settings from worker.
        os.environ["COPISTERIA_DETECTOR"] = "28m"
        os.environ["CUDA_VISIBLE_DEVICES"] = ""
        src = str(self.copisteria / "src")
        if src not in sys.path:
            sys.path.insert(0, src)
        import copisteria.detect as detect_module  # noqa: PLC0415
        import copisteria.read as read_module  # noqa: PLC0415
        import torch as detector_torch  # noqa: PLC0415
        # Use the available performance cores for the resident CPU model, while
        # capping at twelve threads so a live simulator/UI still has CPU time.
        # This changes scheduling only; the checkpoint, thresholds and inputs
        # remain exactly those of the locked detector.
        detector_torch.set_num_threads(max(1, min(12, os.cpu_count() or 1)))

        detector_class = detect_module.Detector
        load_model_fn = read_module.load_model
        detector_cache: dict[str, Any] = {}
        model_cache: dict[tuple[str, str], Any] = {}

        def cached_detector(*args: Any, **kwargs: Any) -> Any:
            if "instance" not in detector_cache:
                instance = detector_class(*args, **kwargs)
                # Keep the frozen checkpoint values, class list and device
                # unchanged, but store its 4-D weights in channels-last layout
                # for the CPU convolution backend.  The v12 entry points keep
                # their original inputs and call Detector.run_array unchanged.
                instance.model.to(memory_format=instance.torch.channels_last)
                detector_cache["instance"] = instance
            return detector_cache["instance"]

        def cached_model(path: Any, device: str = "cpu") -> Any:
            key = (str(path), str(device))
            if key not in model_cache:
                model_cache[key] = load_model_fn(path, device=device)
            return model_cache[key]

        detect_module.Detector = cached_detector
        read_module.load_model = cached_model
        self.adapter = self._load_module("guitar_score_resident_adapter", self.adapter_path)
        self.v12 = self._load_module("guitar_score_resident_v12", self.v12_runner)
        # The adapter calls this injection point instead of spawning a fresh
        # Python process for each system request.
        self.adapter.run_detector = self._run_detector_in_process

    @staticmethod
    def _load_module(name: str, path: Path) -> Any:
        spec = importlib.util.spec_from_file_location(name, path)
        if spec is None or spec.loader is None:
            raise WorkerError("DETECTOR_NOT_INSTALLED", f"cannot load detector module: {path}")
        module = importlib.util.module_from_spec(spec)
        sys.modules[name] = module
        spec.loader.exec_module(module)
        return module

    def _run_detector_in_process(
        self, detector_runner: Path, norm_dir: Path, detector_out: Path, raw_dir: Path,
        pages: int, truth: Path | None, work_dir: Path,
    ) -> None:
        del detector_runner  # The resident runner is already the locked v12 module.
        if detector_out.exists():
            shutil.rmtree(detector_out)
        if raw_dir.exists():
            shutil.rmtree(raw_dir)
        truth_arg = truth if truth is not None else (work_dir / "no-truth.json")
        argv = [
            str(self.v12_runner),
            "--systems", str(norm_dir),
            "--out", str(detector_out),
            "--raw-dir", str(raw_dir),
            "--truth", str(truth_arg),
            "--copisteria", str(self.copisteria),
            "--pages", f"1-{pages}",
        ]
        old_argv = sys.argv
        try:
            sys.argv = argv
            with (work_dir / "detector.log").open("w", encoding="utf-8") as log:
                with contextlib.redirect_stdout(log):
                    self.v12.main()
        finally:
            sys.argv = old_argv

    def run_adapter(self, s1_dir: Path, work_dir: Path, out_dir: Path, detector_runner: Path) -> None:
        work_dir.mkdir(parents=True, exist_ok=True)
        out_dir.mkdir(parents=True, exist_ok=True)
        argv = [
            str(self.adapter_path),
            "--s1-dir", str(s1_dir),
            "--work-dir", str(work_dir),
            "--out-dir", str(out_dir),
            "--detector-runner", str(detector_runner),
        ]
        old_argv = sys.argv
        try:
            sys.argv = argv
            # Adapter stdout previously went to the subprocess pipe and had to
            # stay out of the worker's JSON-RPC stdout.
            with (work_dir / "adapter.stdout").open("w", encoding="utf-8") as log:
                with contextlib.redirect_stdout(log):
                    self.adapter.main()
        finally:
            sys.argv = old_argv


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def png_size(data: bytes) -> tuple[int, int]:
    if len(data) < 24 or data[:8] != b"\x89PNG\r\n\x1a\n" or data[12:16] != b"IHDR":
        raise WorkerError("INVALID_REQUEST", "crop_png is not a PNG")
    w, h = struct.unpack(">II", data[16:24])
    if w <= 0 or h <= 0 or w > 20000 or h > 20000:
        raise WorkerError("INVALID_REQUEST", f"invalid PNG dimensions {w}x{h}")
    return w, h


class DetectorWorker:
    def __init__(self, repo_root: Path, adapter: Path, v12_runner: Path, copisteria: Path,
                 request_timeout_s: float, require_default_copisteria: bool = True,
                 resident_detector: bool = False):
        self.repo_root = repo_root.resolve()
        self.adapter = adapter.resolve()
        self.v12_runner = v12_runner.resolve()
        self.v3 = self.v12_runner.parent.parent / "route-detector-2026-12-22-v3"
        self.copisteria = copisteria.resolve()
        self.request_timeout_s = request_timeout_s
        self.resident_detector = resident_detector
        self._resident_runtime: _ResidentDetectorRuntime | None = None
        self._identity: dict[str, Any] | None = None
        # Detector-recognized clef/key/time from the immediately preceding
        # physical system, keyed by (page_index, order).  A fallback line
        # default is never stored here (see
        # semantic_producer.resolved_attribute_carry).  The final system of
        # page N is the predecessor of the first system of page N+1 only when
        # both were processed by this same worker in physical order.
        self._attribute_carry: dict[tuple[int, int], dict[str, Any]] = {}
        default_copisteria = (Path.home() / "Documents/musvit-eval/copisteria").resolve()
        if require_default_copisteria and self.copisteria != default_copisteria:
            raise WorkerError(
                "INVALID_CONFIGURATION",
                "the frozen v12 runner reads Copisteria from the default Documents path; "
                "non-default --copisteria is not supported by this worker",
            )

    def identity(self) -> dict[str, Any]:
        if self._identity is not None:
            return self._identity
        required = [
            self.adapter,
            self.v12_runner,
            self.v3 / "staff_grid.py",
            self.v3 / "shape_filter.py",
        ]
        for path in required:
            if not path.is_file():
                raise WorkerError("DETECTOR_NOT_INSTALLED", f"required detector source missing: {path}")
        entries: list[tuple[str, Path]] = [
            ("worker.py", Path(__file__).resolve()),
            ("observation_producer.py", HERE / "observation_producer.py"),
            ("semantic_producer.py", HERE / "semantic_producer.py"),
            ("expression_text_producer.py", HERE / "expression_text_producer.py"),
            ("tempo_producer.py", HERE / "tempo_producer.py"),
            ("section_mark_producer.py", HERE / "section_mark_producer.py"),
            ("hairpin_producer.py", HERE / "hairpin_producer.py"),
            ("technique_text_producer.py", HERE / "technique_text_producer.py"),
            ("adapter/run_s1_local_adapter.py", self.adapter),
            ("v12/run_v12.py", self.v12_runner),
            ("v3/staff_grid.py", self.v3 / "staff_grid.py"),
            ("v3/shape_filter.py", self.v3 / "shape_filter.py"),
        ]
        copista_src = self.copisteria / "src" / "copisteria"
        for path in sorted(copista_src.rglob("*.py")):
            if "__pycache__" in path.parts:
                continue
            entries.append((f"copisteria/{path.relative_to(self.copisteria).as_posix()}", path))
        lines = ["local-detector-source/1"]
        for logical, path in entries:
            lines.append(f"{logical}:{sha256_file(path)}")
        source_sha = sha256_bytes(("\n".join(lines) + "\n").encode("utf-8"))

        detector_weights = self.copisteria / "models/small/v7_obj-recall-30m_best.pt"
        evidence_weights = self.copisteria / "models/evidence-2m.pt"
        for path in (detector_weights, evidence_weights):
            if not path.is_file():
                raise WorkerError("DETECTOR_NOT_INSTALLED", f"required model weights missing: {path}")
        weight_lines = [
            "local-detector-weights/1",
            f"copista-28m:{sha256_file(detector_weights)}",
            f"evidence-2m:{sha256_file(evidence_weights)}",
        ]
        weights_sha = sha256_bytes(("\n".join(weight_lines) + "\n").encode("utf-8"))
        runtime_lines = []
        for dist in ("numpy", "opencv-python", "pillow", "torch"):
            try:
                runtime_lines.append(f"{dist}=={importlib.metadata.version(dist)}")
            except importlib.metadata.PackageNotFoundError:
                runtime_lines.append(f"{dist}==<missing>")
        params_text = "\n".join([
            "local-detector-params/1",
            f"detector_input_width={DETECTOR_WIDTH}",
            "detector_resize=INTER_AREA",
            "pipeline=v2.3-v12",
            "staff_line_hint=used",
            "device=cpu",
            "postprocess_thresholds=unchanged-v12",
            *runtime_lines,
            "",
        ])
        params_hash = sha256_bytes(params_text.encode("utf-8"))
        self._identity = {
            "protocol_version": PROTOCOL_VERSION,
            "model_id": MODEL_ID,
            "model_version": MODEL_VERSION,
            "prompt_version": PROMPT_VERSION,
            "source_sha256": source_sha,
            "weights_sha256": weights_sha,
            "params_hash": params_hash,
            "device": "cpu",
        }
        return self._identity

    def recognize(self, params: dict[str, Any]) -> dict[str, Any]:
        started = time.monotonic()
        try:
            system_id = _require_str(params, "system_id")
            crop_path = Path(_require_str(params, "crop_png"))
            declared_sha = _require_str(params, "crop_sha256")
            preprocess_version = _require_str(params, "preprocess_version")
            spacing = params.get("line_spacing_px")
            width = params.get("detector_width")
        except WorkerError:
            raise
        if not re.fullmatch(r"[0-9a-f]{64}", declared_sha):
            raise WorkerError("INVALID_REQUEST", "crop_sha256 must be 64 lowercase hex")
        m = SYSTEM_RE.fullmatch(system_id)
        if not m:
            raise WorkerError("INVALID_REQUEST", "system_id must match pNNN-sNN")
        if not isinstance(spacing, (int, float)) or isinstance(spacing, bool) or not (spacing > 0):
            raise WorkerError("INVALID_REQUEST", "line_spacing_px must be a positive number")
        if isinstance(width, bool) or width != DETECTOR_WIDTH:
            raise WorkerError("UNSUPPORTED", f"detector_width must be {DETECTOR_WIDTH}")
        if not preprocess_version.strip():
            raise WorkerError("INVALID_REQUEST", "preprocess_version must be non-empty")
        if not crop_path.is_absolute() or not crop_path.is_file():
            raise WorkerError("INVALID_REQUEST", "crop_png must be an existing absolute file")
        raw = crop_path.read_bytes()
        if len(raw) > 64 * 1024 * 1024:
            raise WorkerError("INVALID_REQUEST", "crop_png exceeds 64 MiB")
        actual_sha = sha256_bytes(raw)
        if actual_sha != declared_sha:
            raise WorkerError("CROP_HASH_MISMATCH", "crop_png SHA-256 differs from crop_sha256")
        crop_w, crop_h = png_size(raw)
        context_path_value = params.get("context_png")
        context_sha = params.get("context_sha256")
        context_raw: bytes | None = None
        context_h = 0
        context_path: Path | None = None
        if context_path_value is not None or context_sha is not None:
            if not isinstance(context_path_value, str) or not isinstance(context_sha, str):
                raise WorkerError("INVALID_REQUEST", "context_png and context_sha256 must be provided together")
            if not re.fullmatch(r"[0-9a-f]{64}", context_sha):
                raise WorkerError("INVALID_REQUEST", "context_sha256 must be 64 lowercase hex")
            context_path = Path(context_path_value)
            if not context_path.is_absolute() or not context_path.is_file():
                raise WorkerError("INVALID_REQUEST", "context_png must be an existing absolute file")
            context_raw = context_path.read_bytes()
            if len(context_raw) > 64 * 1024 * 1024:
                raise WorkerError("INVALID_REQUEST", "context_png exceeds 64 MiB")
            if sha256_bytes(context_raw) != context_sha:
                raise WorkerError("CROP_HASH_MISMATCH", "context_png SHA-256 differs from context_sha256")
            context_w, context_h = png_size(context_raw)
            if context_w != crop_w or context_h < 1:
                raise WorkerError("INVALID_REQUEST", "context_png width must equal crop width")
        finger_context_path_value = params.get("finger_context_png")
        finger_context_sha = params.get("finger_context_sha256")
        finger_context_raw: bytes | None = None
        finger_context_h = 0
        if finger_context_path_value is not None or finger_context_sha is not None:
            if not isinstance(finger_context_path_value, str) or not isinstance(finger_context_sha, str):
                raise WorkerError("INVALID_REQUEST", "finger_context_png and finger_context_sha256 must be provided together")
            if not re.fullmatch(r"[0-9a-f]{64}", finger_context_sha):
                raise WorkerError("INVALID_REQUEST", "finger_context_sha256 must be 64 lowercase hex")
            finger_context_path = Path(finger_context_path_value)
            if not finger_context_path.is_absolute() or not finger_context_path.is_file():
                raise WorkerError("INVALID_REQUEST", "finger_context_png must be an existing absolute file")
            finger_context_raw = finger_context_path.read_bytes()
            if len(finger_context_raw) > 64 * 1024 * 1024:
                raise WorkerError("INVALID_REQUEST", "finger_context_png exceeds 64 MiB")
            if sha256_bytes(finger_context_raw) != finger_context_sha:
                raise WorkerError("CROP_HASH_MISMATCH", "finger_context_png SHA-256 differs from finger_context_sha256")
            finger_context_w, finger_context_h = png_size(finger_context_raw)
            if finger_context_w != crop_w or finger_context_h < 1:
                raise WorkerError("INVALID_REQUEST", "finger_context_png width must equal crop width")
        expression_context_path_value = params.get("expression_context_png")
        expression_context_sha = params.get("expression_context_sha256")
        expression_context_raw: bytes | None = None
        expression_context_path: Path | None = None
        if expression_context_path_value is not None or expression_context_sha is not None:
            if not isinstance(expression_context_path_value, str) or not isinstance(expression_context_sha, str):
                raise WorkerError(
                    "INVALID_REQUEST",
                    "expression_context_png and expression_context_sha256 must be provided together",
                )
            if not re.fullmatch(r"[0-9a-f]{64}", expression_context_sha):
                raise WorkerError("INVALID_REQUEST", "expression_context_sha256 must be 64 lowercase hex")
            expression_context_path = Path(expression_context_path_value)
            if not expression_context_path.is_absolute() or not expression_context_path.is_file():
                raise WorkerError("INVALID_REQUEST", "expression_context_png must be an existing absolute file")
            expression_context_raw = expression_context_path.read_bytes()
            if len(expression_context_raw) > 64 * 1024 * 1024:
                raise WorkerError("INVALID_REQUEST", "expression_context_png exceeds 64 MiB")
            if sha256_bytes(expression_context_raw) != expression_context_sha:
                raise WorkerError(
                    "CROP_HASH_MISMATCH",
                    "expression_context_png SHA-256 differs from expression_context_sha256",
                )
            expression_context_w, expression_context_h = png_size(expression_context_raw)
            if expression_context_w != crop_w or expression_context_h < 1:
                raise WorkerError("INVALID_REQUEST", "expression_context_png width must equal crop width")
        page_id = m.group(1)
        order = int(m.group(2))
        if order < 1:
            raise WorkerError("INVALID_REQUEST", "system order must be at least 1")
        identity = self.identity()
        temp_root = Path(tempfile.mkdtemp(prefix="guitar-score-local-detector-"))
        try:
            s1_dir = temp_root / "s1"
            crop_rel = f"derived/transport/{page_id}/{system_id}.png"
            (s1_dir / crop_rel).parent.mkdir(parents=True, exist_ok=True)
            (s1_dir / crop_rel).write_bytes(raw)
            target_system = {
                "system_id": system_id,
                "order": order,
                "crop_ref": crop_rel,
                "crop_sha256": declared_sha,
                "crop_size_px": [crop_w, crop_h],
                "line_spacing_px": float(spacing),
            }
            # Send only the requested system.  v12 initialises the detector
            # from the first actual manifest system and reuses that first
            # adaptive detection, so no synthetic s01 shim or duplicate
            # warm-up pass is needed for orders above one.
            systems_for_adapter = [target_system]
            manifest = {
                "schema_version": "recognition.page_manifest/1.0",
                "page_index": int(page_id[1:]),
                "page_id": page_id,
                "preprocess_version": preprocess_version,
                "quality": {"status": "pass", "checks": []},
                "no_staff": False,
                "systems": systems_for_adapter,
            }
            manifest_path = s1_dir / "manifests" / "transport" / f"{page_id}.manifest.json"
            manifest_path.parent.mkdir(parents=True, exist_ok=True)
            manifest_path.write_text(json.dumps(manifest, ensure_ascii=False), encoding="utf-8")

            work_dir = temp_root / "work"
            out_dir = temp_root / "out"
            env = os.environ.copy()
            env["COPISTERIA_DETECTOR"] = "28m"
            env["CUDA_VISIBLE_DEVICES"] = ""
            env["PYTHONHASHSEED"] = "0"
            cmd = [
                sys.executable, str(self.adapter),
                "--s1-dir", str(s1_dir),
                "--work-dir", str(work_dir),
                "--out-dir", str(out_dir),
                "--detector-runner", str(self.v12_runner),
            ]
            if self.resident_detector:
                try:
                    if self._resident_runtime is None:
                        self._resident_runtime = _ResidentDetectorRuntime(
                            self.adapter, self.v12_runner, self.copisteria,
                        )
                    self._resident_runtime.run_adapter(s1_dir, work_dir, out_dir, self.v12_runner)
                except WorkerError:
                    raise
                except Exception as exc:
                    raise WorkerError(
                        "INFERENCE_FAILED",
                        f"resident detector failed: {type(exc).__name__}: {exc}",
                        retryable=False,
                    ) from exc
            else:
                try:
                    proc = subprocess.run(
                        cmd, env=env, capture_output=True, text=True,
                        timeout=self.request_timeout_s,
                    )
                except subprocess.TimeoutExpired as exc:
                    raise WorkerError(
                        "INFERENCE_TIMEOUT",
                        f"detector subprocess exceeded {self.request_timeout_s:g}s",
                        retryable=True,
                    ) from exc
                if proc.returncode != 0:
                    tail = (proc.stderr or proc.stdout or "")[-1200:]
                    raise WorkerError(
                        "INFERENCE_FAILED",
                        f"detector subprocess failed (exit {proc.returncode}): {tail}",
                        retryable=False,
                    )
            result_path = out_dir / "line-results" / f"{system_id}.json"
            if not result_path.is_file():
                raise WorkerError("OUTPUT_INVALID", "detector produced no LineResult for the requested system")
            result_bytes = result_path.read_bytes()
            try:
                result_obj = json.loads(result_bytes.decode("utf-8"))
            except (UnicodeDecodeError, json.JSONDecodeError) as exc:
                raise WorkerError("OUTPUT_INVALID", f"LineResult is not valid UTF-8 JSON: {exc}") from exc
            expected_fields = {
                "system_id": system_id,
                "crop_sha256": declared_sha,
                "model_id": identity["model_id"],
                "model_version": identity["model_version"],
                "prompt_version": identity["prompt_version"],
            }
            for key, value in expected_fields.items():
                if result_obj.get(key) != value:
                    raise WorkerError("OUTPUT_INVALID", f"LineResult {key} is not bound to this request")
            raw_evidence = (
                work_dir / "detector-raw" / "raw-adaptive" / f"page-01-sys{order}.json"
            ).is_file()
            dynamic_image_path = None
            dynamic_height = None
            finger_context_image_path = None
            if finger_context_raw is not None:
                # Top-band context is read at native pixels by the semantic
                # layer; it is never appended to the detector crop/input.
                finger_dir = work_dir / "finger-context"
                finger_dir.mkdir(parents=True, exist_ok=True)
                finger_context_image_path = finger_dir / f"page-01-sys{order}.png"
                finger_context_image_path.write_bytes(finger_context_raw)
            if context_raw is not None:
                # Detection keeps the exact frozen crop (no image-size change).
                # The optional context band below it is appended only to a
                # separate normalized image used by the dynamic pixel reader.
                import cv2
                import numpy as np
                from PIL import Image

                with Image.open(crop_path) as crop_im:
                    crop_gray = np.array(crop_im.convert("L"))
                with Image.open(context_path) as context_im:
                    context_gray = np.array(context_im.convert("L"))
                if context_gray.shape[1] != crop_gray.shape[1]:
                    raise WorkerError("INVALID_REQUEST", "context_png width must equal crop width")
                combined = np.concatenate([crop_gray, context_gray], axis=0)
                full_h = combined.shape[0]
                full_w = combined.shape[1]
                out_h = int(round(full_h * DETECTOR_WIDTH / float(full_w)))
                resized = cv2.resize(combined, (DETECTOR_WIDTH, out_h), interpolation=cv2.INTER_AREA)
                dynamic_dir = work_dir / "normalized-systems" / "dynamic-context"
                dynamic_dir.mkdir(parents=True, exist_ok=True)
                dynamic_image_path = dynamic_dir / f"page-01-sys{order}.png"
                cv2.imwrite(str(dynamic_image_path), resized)
                dynamic_height = float(out_h)
            previous_attributes = (
                self._inherited_attributes(int(page_id[1:]), order) if raw_evidence else None
            )
            try:
                result_obj = semantic_producer.enrich_from_detector_files(
                    result_obj,
                    work_dir,
                    order=order,
                    page_index=int(page_id[1:]),
                    detector_width=DETECTOR_WIDTH,
                    inherited_attributes=previous_attributes,
                    dynamic_image_path=dynamic_image_path,
                    dynamic_height=dynamic_height,
                    finger_context_image_path=finger_context_image_path,
                )
            except semantic_producer.ProducerError as exc:
                raise WorkerError("OUTPUT_INVALID", f"semantic producer failed: {exc}") from exc
            if raw_evidence:
                # Re-recognizing a system invalidates any later cached-in-this-
                # process context for the same system/page and every later
                # page; downstream context must be rebuilt in physical order
                # rather than reusing stale attributes.
                self._remember_attribute_carry(
                    int(page_id[1:]), order,
                    semantic_producer.resolved_attribute_carry(result_obj),
                )
            try:
                result_obj = observation_producer.enrich_from_detector_files(
                    result_obj,
                    work_dir,
                    order=order,
                    detector_width=DETECTOR_WIDTH,
                    v12_runner=self.v12_runner,
                )
            except observation_producer.ProducerError as exc:
                raise WorkerError("OUTPUT_INVALID", f"observation producer failed: {exc}") from exc
            # RFC-2026-017: optional expression-text OCR on explicit S1 context bands.
            # Fail-open: missing OCR runtime/models or pixel defects keep the old
            # LineResult unchanged; existing pitch output and worker identity hold.
            result_obj = expression_text_producer.enrich_from_files(
                result_obj,
                crop_png_path=crop_path,
                expression_context_png_path=expression_context_path,
                context_png_path=(context_path if context_raw is not None else None),
                line_spacing_px=float(spacing),
            )
            # RFC-2026-018: optional printed metronome tempo on the same S1 band.
            # Fail-open exactly like expression text: no band or no OCR runtime
            # leaves the LineResult unchanged.
            # RFC-2026-021: printed section/rehearsal marks 【一】…【九】 on the
            # same expression band.  Uses the same optional OCR runtime; fail-open.
            result_obj = section_mark_producer.enrich_from_files(
                result_obj,
                crop_png_path=crop_path,
                expression_context_png_path=expression_context_path,
                line_spacing_px=float(spacing),
            )
            result_obj = tempo_producer.enrich_from_files(
                result_obj,
                crop_png_path=crop_path,
                expression_context_png_path=expression_context_path,
                line_spacing_px=float(spacing),
            )
            # RFC-2026-019: optional printed crescendo/diminuendo hairpins on
            # the same crop + below-crop context band the dynamics reader uses.
            # Fail-open: missing band/pixel defects leave the LineResult unchanged.
            result_obj = hairpin_producer.enrich_from_files(
                result_obj,
                crop_png_path=crop_path,
                context_png_path=(context_path if context_raw is not None else None),
                line_spacing_px=float(spacing),
            )
            # RFC-2026-023: optional printed technique text ("P.M.") with its
            # dashed continuation and end tick in the same below-crop context
            # band.  Fail-open: no band/pixel defects leave the LineResult
            # unchanged.
            result_obj = technique_text_producer.enrich_from_files(
                result_obj,
                crop_png_path=crop_path,
                context_png_path=(context_path if context_raw is not None else None),
                line_spacing_px=float(spacing),
            )
            result_bytes = (json.dumps(result_obj, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
            return {
                "identity": identity,
                "line_result_json": result_bytes.decode("utf-8"),
                "line_result_sha256": sha256_bytes(result_bytes),
                "elapsed_ms": round((time.monotonic() - started) * 1000.0, 3),
            }
        finally:
            shutil.rmtree(temp_root, ignore_errors=True)

    def _inherited_attributes(self, page_index: int, order: int) -> dict[str, Any] | None:
        """Return only the immediately preceding physical system's state.

        Same-page inheritance requires the exact previous order.  The first
        system of a later page uses the last recorded system of the immediately
        preceding page; a missing page or a skipped/gapped first page therefore
        yields no context and the semantic producer keeps its explicit fallback.
        """
        if order > 1:
            return self._attribute_carry.get((page_index, order - 1))
        if page_index <= 0:
            return None
        prior_orders = [
            prior_order
            for prior_page, prior_order in self._attribute_carry
            if prior_page == page_index - 1
        ]
        if not prior_orders:
            return None
        return self._attribute_carry[(page_index - 1, max(prior_orders))]

    def _remember_attribute_carry(
        self, page_index: int, order: int, attributes: dict[str, Any],
    ) -> None:
        """Store resolved context and discard every now-stale downstream entry."""
        for key in [
            key for key in self._attribute_carry
            if key[0] > page_index or (key[0] == page_index and key[1] >= order)
        ]:
            del self._attribute_carry[key]
        self._attribute_carry[(page_index, order)] = attributes


def _require_str(params: dict[str, Any], key: str) -> str:
    value = params.get(key)
    if not isinstance(value, str) or not value:
        raise WorkerError("INVALID_REQUEST", f"{key} must be a non-empty string")
    return value


def _error_envelope(request_id: Any, code: str, message: str, retryable: bool) -> dict[str, Any]:
    return {
        "jsonrpc": "2.0",
        "id": request_id,
        "error": {"code": code, "message": message, "retryable": retryable},
    }


def main() -> None:
    repo_default = Path(__file__).resolve().parents[2]
    evidence_default = repo_default / "docs/recognition-v2.1/evidence"
    ap = argparse.ArgumentParser()
    ap.add_argument("--adapter", type=Path,
                    default=evidence_default /
                    "route-detector-2026-12-22-v13-s1-adapter/run_s1_local_adapter.py")
    ap.add_argument("--v12-runner", type=Path,
                    default=evidence_default / "route-detector-2026-12-22-v12/run_v12.py")
    ap.add_argument("--copisteria", type=Path,
                    default=Path.home() / "Documents/musvit-eval/copisteria")
    ap.add_argument("--request-timeout", type=float, default=600.0)
    ap.add_argument("--print-identity", action="store_true")
    args = ap.parse_args()
    try:
        worker = DetectorWorker(
            repo_default, args.adapter, args.v12_runner, args.copisteria, args.request_timeout,
            resident_detector=True,
        )
        if args.print_identity:
            print(json.dumps(worker.identity(), ensure_ascii=False, indent=2))
            return
    except WorkerError as exc:
        if args.print_identity:
            print(json.dumps({"error": {"code": exc.code, "message": exc.message}}, ensure_ascii=False))
            sys.exit(2)
        raise

    handling = True
    while handling:
        line = sys.stdin.readline()
        if line == "":
            break
        request_id: Any = None
        try:
            envelope = json.loads(line)
            if not isinstance(envelope, dict):
                raise WorkerError("INVALID_REQUEST", "envelope must be an object")
            request_id = envelope.get("id")
            if envelope.get("jsonrpc") != "2.0" or not isinstance(request_id, int) or isinstance(request_id, bool):
                raise WorkerError("INVALID_REQUEST", "JSON-RPC 2.0 envelope with integer id required")
            method = envelope.get("method")
            params = envelope.get("params")
            if not isinstance(params, dict):
                raise WorkerError("INVALID_REQUEST", "params must be an object")
            if method == "describe":
                result = worker.identity()
            elif method == "recognize":
                result = worker.recognize(params)
            elif method == "shutdown":
                sys.stdout.write(json.dumps({"jsonrpc": "2.0", "id": request_id, "result": {}}) + "\n")
                sys.stdout.flush()
                handling = False
                continue
            else:
                raise WorkerError("METHOD_NOT_FOUND", f"unknown method {method!r}")
            sys.stdout.write(json.dumps(
                {"jsonrpc": "2.0", "id": request_id, "result": result},
                ensure_ascii=False, separators=(",", ":"),
            ) + "\n")
        except WorkerError as exc:
            sys.stdout.write(json.dumps(
                _error_envelope(request_id, exc.code, exc.message, exc.retryable),
                ensure_ascii=False, separators=(",", ":"),
            ) + "\n")
        except (json.JSONDecodeError, UnicodeDecodeError) as exc:
            sys.stdout.write(json.dumps(
                _error_envelope(request_id, "INVALID_REQUEST", f"malformed JSON: {exc}", False),
                ensure_ascii=False, separators=(",", ":"),
            ) + "\n")
        except Exception as exc:  # no traceback to protocol stdout
            print(f"worker internal error: {type(exc).__name__}: {exc}", file=sys.stderr, flush=True)
            sys.stdout.write(json.dumps(
                _error_envelope(request_id, "INFERENCE_FAILED", f"unexpected worker error: {type(exc).__name__}", False),
                ensure_ascii=False, separators=(",", ":"),
            ) + "\n")
        sys.stdout.flush()


if __name__ == "__main__":
    main()
