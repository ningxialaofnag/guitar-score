#!/usr/bin/env python3
"""Stdlib-only unit tests for the local detector worker (fake detector subprocess)."""
from __future__ import annotations

import hashlib
import importlib.util
import json
import sys
import tempfile
import textwrap
import unittest
from pathlib import Path


HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("local_detector_worker", HERE / "worker.py")
assert SPEC and SPEC.loader
worker = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(worker)

FAKE_ADAPTER = textwrap.dedent(
    r'''
    import argparse, hashlib, json
    from pathlib import Path

    ap = argparse.ArgumentParser()
    ap.add_argument("--s1-dir", type=Path)
    ap.add_argument("--work-dir", type=Path)
    ap.add_argument("--out-dir", type=Path)
    ap.add_argument("--detector-runner", type=Path)
    args = ap.parse_args()
    manifests = sorted((args.s1_dir / "manifests").glob("*/*.json"))
    m = json.loads(manifests[0].read_text())
    s = m["systems"][-1]
    sid = s["system_id"]
    import os
    mode = os.environ.get("FAKE_ADAPTER_MODE", "ok")
    if mode == "fail":
        print("synthetic detector failure", file=__import__("sys").stderr)
        raise SystemExit(7)
    if mode == "only-target" and len(m["systems"]) != 1:
        raise SystemExit("expected the requested system without a synthetic shim")
    if os.environ.get("FAKE_ADAPTER_RAW") == "1":
        for item in m["systems"]:
            raw = args.work_dir / "detector-raw" / "raw-adaptive" / f"page-01-sys{item['order']}.json"
            raw.parent.mkdir(parents=True, exist_ok=True)
            raw.write_text("[]\n", encoding="utf-8")
    template = {
        "schema_version": "recognition.line_result/1.0",
        "system_id": sid,
        "crop_sha256": s["crop_sha256"],
        "model_id": "copisteria/copista-28m+v12-geometry",
        "model_version": "v12",
        "prompt_version": "no-llm-prompt/v2.3-v12-s1-adapter",
        "coordinate_space": "line_crop_normalized",
        "clef": {"sign": "G", "line": 2, "octave_change": 0},
        "key": {"fifths": 0, "mode": None},
        "time": {"beats": 4, "beat_type": 4},
        "measures": [],
        "uncertainties": [],
    }
    for item in m["systems"]:
        result = dict(template)
        result["system_id"] = (
            "p000-s99" if mode == "wrong-system" and item["system_id"] == sid
            else item["system_id"]
        )
        result["crop_sha256"] = item["crop_sha256"]
        out = args.out_dir / "line-results" / f"{item['system_id']}.json"
        out.parent.mkdir(parents=True, exist_ok=True)
        out.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    ''',
).strip() + "\n"


class WorkerTests(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.evidence = self.root / "repo/docs/recognition-v2.1/evidence"
        v13 = self.evidence / "route-detector-2026-12-22-v13-s1-adapter"
        v12 = self.evidence / "route-detector-2026-12-22-v12"
        v3 = self.evidence / "route-detector-2026-12-22-v3"
        for d in (v13, v12, v3, self.root / "copisteria/src/copisteria", self.root / "copisteria/models/small"):
            d.mkdir(parents=True, exist_ok=True)
        self.adapter = v13 / "run_s1_local_adapter.py"
        self.adapter.write_text(FAKE_ADAPTER)
        self.v12 = v12 / "run_v12.py"
        self.v12.write_text("# fake marker\n")
        (v3 / "staff_grid.py").write_text("# fake\n")
        (v3 / "shape_filter.py").write_text("# fake\n")
        (self.root / "copisteria/src/copisteria/front.py").write_text("# fake\n")
        (self.root / "copisteria/models/small/v7_obj-recall-30m_best.pt").write_bytes(b"detector weights")
        (self.root / "copisteria/models/evidence-2m.pt").write_bytes(b"evidence weights")
        self.worker = worker.DetectorWorker(
            self.root / "repo", self.adapter, self.v12, self.root / "copisteria", 30.0,
            require_default_copisteria=False,
        )
        self.sid = "p000-s01"
        self.raw = (
            b"\x89PNG\r\n\x1a\n" + (13).to_bytes(4, "big") + b"IHDR"
            + (8).to_bytes(4, "big") + (6).to_bytes(4, "big") + b"payload"
        )
        self.sha = hashlib.sha256(self.raw).hexdigest()
        self.crop = self.root / f"{self.sid}.png"
        self.crop.write_bytes(self.raw)

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def params(self, **changes):
        p = {
            "system_id": self.sid, "crop_png": str(self.crop), "crop_sha256": self.sha,
            "preprocess_version": "v21-s1-0.2", "line_spacing_px": 30.25, "detector_width": 2380,
        }
        p.update(changes)
        return p

    def test_identity_is_stable_and_covers_real_file_bytes(self):
        first = self.worker.identity()
        self.assertEqual(first, self.worker.identity())
        self.assertEqual(worker.PROTOCOL_VERSION, first["protocol_version"])
        for field in ("source_sha256", "weights_sha256", "params_hash"):
            self.assertRegex(first[field], r"^[0-9a-f]{64}$")
        (self.root / "copisteria/models/evidence-2m.pt").write_bytes(b"changed evidence weights")
        self.worker._identity = None
        changed = self.worker.identity()
        self.assertNotEqual(first["weights_sha256"], changed["weights_sha256"])

    def test_ok_response_is_bound_and_hashed(self):
        out = self.worker.recognize(self.params())
        data = out["line_result_json"].encode("utf-8")
        self.assertEqual(hashlib.sha256(data).hexdigest(), out["line_result_sha256"])
        obj = json.loads(data)
        self.assertEqual(self.sid, obj["system_id"])
        self.assertEqual(self.sha, obj["crop_sha256"])
        self.assertEqual(self.worker.identity(), out["identity"])

    def test_order_above_one_returns_only_requested_system_without_a_shim(self):
        self.sid = "p000-s04"
        import os
        old = os.environ.get("FAKE_ADAPTER_MODE")
        os.environ["FAKE_ADAPTER_MODE"] = "only-target"
        try:
            out = self.worker.recognize(self.params(system_id=self.sid))
        finally:
            if old is None:
                os.environ.pop("FAKE_ADAPTER_MODE", None)
            else:
                os.environ["FAKE_ADAPTER_MODE"] = old
        obj = json.loads(out["line_result_json"])
        self.assertEqual("p000-s04", obj["system_id"])
        self.assertEqual(self.sha, obj["crop_sha256"])

    def test_hash_mismatch_and_invalid_params_are_typed(self):
        with self.assertRaises(worker.WorkerError) as cm:
            self.worker.recognize(self.params(crop_sha256="0" * 64))
        self.assertEqual("CROP_HASH_MISMATCH", cm.exception.code)
        with self.assertRaises(worker.WorkerError) as cm:
            self.worker.recognize(self.params(system_id="bad"))
        self.assertEqual("INVALID_REQUEST", cm.exception.code)
        with self.assertRaises(worker.WorkerError) as cm:
            self.worker.recognize(self.params(detector_width=4885))
        self.assertEqual("UNSUPPORTED", cm.exception.code)

    def test_expression_context_band_is_optional_validated_and_forwarded(self):
        def raw_png(width: int, height: int) -> bytes:
            return (
                b"\x89PNG\r\n\x1a\n" + (13).to_bytes(4, "big") + b"IHDR"
                + width.to_bytes(4, "big") + height.to_bytes(4, "big") + b"payload"
            )

        band = self.root / "expression.png"
        band.write_bytes(raw_png(8, 4))
        band_sha = hashlib.sha256(band.read_bytes()).hexdigest()
        wrong_width = self.root / "expression-wrong-width.png"
        wrong_width.write_bytes(raw_png(7, 4))
        wrong_width_sha = hashlib.sha256(wrong_width.read_bytes()).hexdigest()

        # Validation happens before any detector subprocess / OCR work.
        with self.assertRaises(worker.WorkerError) as cm:
            self.worker.recognize(self.params(expression_context_png=str(band)))
        self.assertEqual("INVALID_REQUEST", cm.exception.code)
        with self.assertRaises(worker.WorkerError) as cm:
            self.worker.recognize(self.params(expression_context_sha256=band_sha))
        self.assertEqual("INVALID_REQUEST", cm.exception.code)
        with self.assertRaises(worker.WorkerError) as cm:
            self.worker.recognize(self.params(
                expression_context_png=str(band), expression_context_sha256="0" * 64))
        self.assertEqual("CROP_HASH_MISMATCH", cm.exception.code)
        with self.assertRaises(worker.WorkerError) as cm:
            self.worker.recognize(self.params(
                expression_context_png=str(wrong_width), expression_context_sha256=wrong_width_sha))
        self.assertEqual("INVALID_REQUEST", cm.exception.code)
        with self.assertRaises(worker.WorkerError) as cm:
            self.worker.recognize(self.params(
                expression_context_png=str(self.root / "missing.png"), expression_context_sha256=band_sha))
        self.assertEqual("INVALID_REQUEST", cm.exception.code)

        seen = {}
        original = worker.expression_text_producer.enrich_from_files

        def stub(obj, **kwargs):
            seen.update(kwargs)
            return obj

        worker.expression_text_producer.enrich_from_files = stub
        try:
            self.worker.recognize(self.params())
            self.assertIsNone(seen.get("expression_context_png_path"),
                              "absent band keeps the old no-OCR request path")
            seen.clear()
            self.worker.recognize(self.params(
                expression_context_png=str(band), expression_context_sha256=band_sha))
            self.assertEqual(str(band), str(seen["expression_context_png_path"]))
            self.assertAlmostEqual(30.25, seen["line_spacing_px"])
        finally:
            worker.expression_text_producer.enrich_from_files = original

    def test_observation_enrichment_is_serialized_and_rehashed(self):
        original = worker.observation_producer.enrich_from_detector_files

        def stub(obj, work_dir, **kwargs):
            self.assertEqual(obj["schema_version"], "recognition.line_result/1.0")
            self.assertEqual(kwargs["order"], 1)
            self.assertIsInstance(work_dir, Path)
            return {
                **obj,
                "schema_version": "recognition.line_result/1.1",
                "observations": [],
            }

        worker.observation_producer.enrich_from_detector_files = stub
        try:
            out = self.worker.recognize(self.params())
        finally:
            worker.observation_producer.enrich_from_detector_files = original
        data = out["line_result_json"].encode("utf-8")
        self.assertEqual(hashlib.sha256(data).hexdigest(), out["line_result_sha256"])
        self.assertEqual(json.loads(data)["schema_version"], "recognition.line_result/1.1")

    def test_child_failure_is_typed(self):
        import os
        old = os.environ.get("FAKE_ADAPTER_MODE")
        os.environ["FAKE_ADAPTER_MODE"] = "fail"
        try:
            with self.assertRaises(worker.WorkerError) as cm:
                self.worker.recognize(self.params())
            self.assertEqual("INFERENCE_FAILED", cm.exception.code)
            self.assertIn("synthetic detector failure", cm.exception.message)
        finally:
            if old is None:
                os.environ.pop("FAKE_ADAPTER_MODE", None)
            else:
                os.environ["FAKE_ADAPTER_MODE"] = old

    def test_wrong_system_output_is_rejected(self):
        import os
        old = os.environ.get("FAKE_ADAPTER_MODE")
        os.environ["FAKE_ADAPTER_MODE"] = "wrong-system"
        try:
            with self.assertRaises(worker.WorkerError) as cm:
                self.worker.recognize(self.params())
            self.assertEqual("OUTPUT_INVALID", cm.exception.code)
        finally:
            if old is None:
                os.environ.pop("FAKE_ADAPTER_MODE", None)
            else:
                os.environ["FAKE_ADAPTER_MODE"] = old

    def test_cross_page_carry_uses_only_the_immediately_preceding_page(self):
        page0_last = {"clef": None, "key": {"fifths": 2, "mode": None}, "time": None}
        self.worker._attribute_carry[(0, 4)] = page0_last
        self.assertEqual(self.worker._inherited_attributes(1, 1), page0_last)
        self.assertIsNone(self.worker._inherited_attributes(2, 1))
        self.assertIsNone(self.worker._inherited_attributes(0, 1))
        self.assertIsNone(self.worker._inherited_attributes(1, 2))
        page0_newer = {"clef": None, "key": {"fifths": -2, "mode": None}, "time": None}
        self.worker._attribute_carry[(0, 5)] = page0_newer
        self.assertEqual(self.worker._inherited_attributes(1, 1), page0_newer)

    def test_remembering_a_system_invalidates_same_and_later_context(self):
        for key in ((0, 1), (0, 2), (0, 4), (1, 1), (1, 4), (2, 1)):
            self.worker._attribute_carry[key] = {"marker": str(key)}
        replacement = {"clef": None, "key": {"fifths": 1, "mode": None}, "time": None}
        self.worker._remember_attribute_carry(1, 2, replacement)
        self.assertEqual(
            sorted(self.worker._attribute_carry),
            [(0, 1), (0, 2), (0, 4), (1, 1), (1, 2)],
        )
        self.assertEqual(self.worker._attribute_carry[(1, 2)], replacement)

    def test_cross_page_recognition_passes_carry_and_rebuilds_invalidated_downstream(self):
        import os
        old = os.environ.get("FAKE_ADAPTER_RAW")
        os.environ["FAKE_ADAPTER_RAW"] = "1"
        calls = []
        states = {
            "p000-s01": {"clef": None, "key": {"fifths": 2, "mode": None}, "time": None},
            "p001-s01": {"clef": None, "key": {"fifths": -1, "mode": None}, "time": None},
        }
        originals = (
            worker.semantic_producer.enrich_from_detector_files,
            worker.semantic_producer.resolved_attribute_carry,
            worker.observation_producer.enrich_from_detector_files,
        )

        def semantic_stub(obj, work_dir, **kwargs):
            calls.append((
                obj["system_id"], kwargs["page_index"], kwargs["order"],
                kwargs["inherited_attributes"],
            ))
            return {**obj, "schema_version": "recognition.line_result/1.1", "observations": []}

        worker.semantic_producer.enrich_from_detector_files = semantic_stub
        worker.semantic_producer.resolved_attribute_carry = lambda obj: states[obj["system_id"]]
        worker.observation_producer.enrich_from_detector_files = lambda obj, work_dir, **kwargs: obj
        try:
            self.worker.recognize(self.params(system_id="p000-s01"))
            self.worker.recognize(self.params(system_id="p001-s01"))
            self.assertEqual(calls[-1][0:3], ("p001-s01", 1, 1))
            self.assertEqual(calls[-1][3], states["p000-s01"])

            states["p000-s01"] = {
                "clef": None, "key": {"fifths": -2, "mode": None}, "time": None,
            }
            self.worker.recognize(self.params(system_id="p000-s01"))
            self.assertFalse(any(key[0] == 1 for key in self.worker._attribute_carry))
            self.worker.recognize(self.params(system_id="p001-s01"))
            self.assertEqual(calls[-1][3], states["p000-s01"])
        finally:
            worker.semantic_producer.enrich_from_detector_files = originals[0]
            worker.semantic_producer.resolved_attribute_carry = originals[1]
            worker.observation_producer.enrich_from_detector_files = originals[2]
            if old is None:
                os.environ.pop("FAKE_ADAPTER_RAW", None)
            else:
                os.environ["FAKE_ADAPTER_RAW"] = old


if __name__ == "__main__":
    unittest.main()
