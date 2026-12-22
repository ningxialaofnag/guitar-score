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
import hashlib
import importlib.metadata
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
                 request_timeout_s: float, require_default_copisteria: bool = True):
        self.repo_root = repo_root.resolve()
        self.adapter = adapter.resolve()
        self.v12_runner = v12_runner.resolve()
        self.v3 = self.v12_runner.parent.parent / "route-detector-2026-12-22-v3"
        self.copisteria = copisteria.resolve()
        self.request_timeout_s = request_timeout_s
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
            systems_for_adapter = []
            if order != 1:
                # The frozen v12 runner warms up unconditionally on
                # normalized-systems/page-01-sys1.png.  A single-system
                # worker request for order>1 therefore includes an internal
                # order-1 shim with the same crop; only the requested system's
                # result is returned and the shim never enters the output.
                systems_for_adapter.append({
                    **target_system,
                    "system_id": f"{page_id}-s01",
                    "order": 1,
                })
            systems_for_adapter.append(target_system)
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
