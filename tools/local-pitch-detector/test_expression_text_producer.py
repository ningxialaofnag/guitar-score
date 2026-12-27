#!/usr/bin/env python3
"""Unit tests for RFC-2026-017 printed expression-text producer.

Only pure helpers / injected fakes are exercised: the OCR engine is never
initialised here, so the tests stay fast and independent of model downloads.
"""
from __future__ import annotations

import copy
import importlib.util
import json
import struct
import tempfile
import unittest
import zlib
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location(
    "expression_text_producer_under_test", HERE / "expression_text_producer.py"
)
assert SPEC and SPEC.loader
producer = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(producer)


def gray_png(width: int, height: int, value: int = 255) -> bytes:
    """Build a tiny grayscale PNG using only the stdlib."""
    rows = [b"\x00" + bytes([value]) * width for _ in range(height)]

    def chunk(kind: bytes, data: bytes) -> bytes:
        return (
            struct.pack(">I", len(data)) + kind + data
            + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)
        )

    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 0, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(b"".join(rows)))
        + chunk(b"IEND", b"")
    )


class FakeResult:
    def __init__(self, word_results):
        self.word_results = word_results


def fake_engine(chars: str, centers: list[float], *, conf: float = 0.95,
                y0: float = 40.0, y1: float = 70.0):
    """Return a fake RapidOCR engine whose word_results matches one token per char."""
    assert len(chars) == len(centers)

    def make_box(cx: float):
        return [[cx - 12.0, y0], [cx + 12.0, y0], [cx + 12.0, y1], [cx - 12.0, y1]]

    tokens = [[(ch, conf, make_box(cx)) for ch, cx in zip(chars, centers)]]
    result = FakeResult(tokens)

    def run(image, **kwargs):
        return result

    return run


class CleanSegmentTests(unittest.TestCase):
    def test_removes_section_bracket_and_metadata_words(self):
        self.assertEqual(("欢快地", 3), producer._clean_segment("【三】欢快地"))
        self.assertEqual((None, -1), producer._clean_segment("作曲张三"))
        self.assertEqual(("张三", 3), producer._clean_segment("作曲 张三"))
        self.assertEqual((None, -1), producer._clean_segment("上传 扫描 制谱"))
        self.assertEqual((None, -1), producer._clean_segment("一二三四五"))
        self.assertEqual((None, -1), producer._clean_segment("♩=196"))
        # the longest CJK run wins and the returned offset addresses raw_chars
        self.assertEqual(("柔美，幸福地", 3), producer._clean_segment("【九】柔美，幸福地"))

    def test_keeps_punctuation_and_contiguous_cjk_run(self):
        # OCR tokens carry no spaces; _clean_segment sees one contiguous CJK run.
        self.assertEqual(("慢板倾诉地较自由", 0), producer._clean_segment("慢板倾诉地较自由"))
        self.assertEqual(("热烈地", 0), producer._clean_segment("热烈地"))
        self.assertEqual(("柔美，幸福地", 0), producer._clean_segment("柔美，幸福地"))
        # a single CJK character is too short to be a confident instruction
        self.assertEqual((None, -1), producer._clean_segment("慢"))


class SpaceRestorationTests(unittest.TestCase):
    def test_restores_space_from_ink_center_gap_only(self):
        # gaps after 板 (45) and 地 (55) are > 1.13 * median (35); the rest are not.
        centers = [50, 85, 130, 165, 200, 255, 290, 325]
        image = np.full((120, 420), 255, dtype=np.uint8)
        got = producer._recognize_crop(image, fake_engine("慢板倾诉地较自由", centers))
        self.assertIsNotNone(got)
        self.assertEqual("慢板 倾诉地 较自由", got["text"])
        self.assertAlmostEqual(0.95, got["score"])

    def test_never_inserts_space_at_reserved_glue_or_before_punctuation(self):
        # Equal gaps stay space-free.
        centers = [50, 120, 190, 260, 330]
        image = np.full((120, 500), 255, dtype=np.uint8)
        got = producer._recognize_crop(image, fake_engine("快乐的心情", centers))
        self.assertIsNotNone(got)
        self.assertEqual("快乐的心情", got["text"])

        # A large gap immediately before 地 (a no-space-before char) never gets a space.
        # gaps: 35,45,35,85,35,35 -> median 35; the 85 gap after 诉 is blocked before 地.
        centers = [50, 85, 130, 165, 250, 285, 320]
        image = np.full((120, 420), 255, dtype=np.uint8)
        got = producer._recognize_crop(image, fake_engine("快板倾诉地自由", centers))
        self.assertIsNotNone(got)
        self.assertEqual("快板 倾诉地自由", got["text"])

        # A gap after the full-width comma (no-space-after punctuation) never gets a space.
        # gaps: 20,20,40,20 -> median 20; the 40 gap after ， is blocked.
        centers = [50, 70, 90, 130, 150]
        image = np.full((120, 420), 255, dtype=np.uint8)
        got = producer._recognize_crop(image, fake_engine("柔美，幸福", centers))
        self.assertIsNotNone(got)
        self.assertEqual("柔美，幸福", got["text"])

    def test_low_confidence_candidates_are_dropped(self):
        centers = [50, 85, 120]
        image = np.full((120, 300), 255, dtype=np.uint8)
        self.assertIsNone(producer._recognize_crop(image, fake_engine("快板地", centers, conf=0.60)))
        # a single low-confidence char among confident ones also rejects the line (min<0.70)
        result = FakeResult([[
            (c, 0.95 if i else 0.65,
             [[cx - 12, 40], [cx + 12, 40], [cx + 12, 70], [cx - 12, 70]])
            for i, (c, cx) in enumerate(zip("快板地", centers))
        ]])
        engine = lambda image, **kwargs: result
        self.assertIsNone(producer._recognize_crop(image, engine))


class CandidateGeometryTests(unittest.TestCase):
    @staticmethod
    def text_like_band(spacing: float = 15.0) -> np.ndarray:
        """Vertical strokes whose ink-band height fits 0.85–3.4 * spacing."""
        gray = np.full((240, 800), 255, dtype=np.uint8)
        for glyph in range(8):
            x = 100 + glyph * 20
            gray[60:82, x:x + 7] = 0
        return gray

    def test_detects_one_wide_text_line_and_ignores_tiny_marks(self):
        boxes = producer._candidates(self.text_like_band(), top_height=240, crop_height=0, spacing=15.0)
        self.assertGreaterEqual(len(boxes), 1)
        x0, y0, x1, y1 = boxes[0]
        self.assertLessEqual(y0, 60)
        self.assertGreaterEqual(y1, 81)
        self.assertGreaterEqual(x1 - x0 + 1, int(2.2 * 15))
        self.assertEqual([], producer._candidates(self.text_like_band(), 240, 0, 0.0))
        self.assertEqual([], producer._candidates(np.full((3, 3), 255, dtype=np.uint8), 3, 0, 15.0))

    def test_rejects_long_horizontal_rule_remnants_only_when_no_text(self):
        gray = np.full((240, 800), 255, dtype=np.uint8)
        gray[100:102, 50:700] = 0  # a staff-like horizontal rule; removed by the long open
        self.assertEqual([], producer._candidates(gray, 240, 0, 15.0))


class EnrichFromFilesTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        root = Path(self.tmp.name)
        self.crop = root / "crop.png"
        self.top = root / "top.png"
        self.top_wrong_width = root / "top-wrong.png"
        self.crop.write_bytes(gray_png(100, 50))
        self.top.write_bytes(gray_png(100, 30))
        self.top_wrong_width.write_bytes(gray_png(99, 30))
        self.line = {
            "schema_version": "recognition.line_result/1.1",
            "system_id": "p000-s01",
            "measures": [
                {"number": 1, "events": [{"id": "n1", "bbox": [0.0, 0.2, 0.45, 0.6]}],
                 "texts": [{"id": "expr-001", "kind": "other", "text": "保留", "bbox": [0, 0, 0.1, 0.1], "confidence": 0.5}]},
                {"number": 2, "events": [{"id": "n2", "bbox": [0.55, 0.2, 1.0, 0.6]}], "texts": []},
            ],
        }

    def tearDown(self):
        self.tmp.cleanup()

    def _enrich(self, line=None, **kw):
        args = dict(
            crop_png_path=self.crop,
            expression_context_png_path=self.top,
            context_png_path=None,
            line_spacing_px=15.0,
        )
        args.update(kw)
        return producer.enrich_from_files(copy.deepcopy(self.line) if line is None else line, **args)

    def test_missing_context_or_engine_returns_input_unchanged(self):
        line = copy.deepcopy(self.line)
        self.assertIs(line, producer.enrich_from_files(
            line, crop_png_path=self.crop, expression_context_png_path=None,
            context_png_path=None, line_spacing_px=15.0))
        old_engine = producer._engine
        producer._engine = lambda: None
        try:
            self.assertIs(line, self._enrich(line))
        finally:
            producer._engine = old_engine

    def test_bad_band_fails_open(self):
        line = copy.deepcopy(self.line)
        old_engine = producer._engine
        producer._engine = lambda: object()
        try:
            self.assertIs(line, self._enrich(line, expression_context_png_path=self.top_wrong_width))
            self.assertIs(line, self._enrich(line, crop_png_path=Path(self.tmp.name) / "absent.png"))
            self.assertIs(line, self._enrich(line, line_spacing_px=float("nan")))
        finally:
            producer._engine = old_engine

    def test_appends_instruction_texts_in_measured_measures_without_mutating_input(self):
        original = copy.deepcopy(self.line)
        old_engine, old_candidates, old_recognize = producer._engine, producer._candidates, producer._recognize_crop
        producer._engine = lambda: object()
        producer._candidates = lambda gray, top, crop, spacing: [[10, 0, 40, 20], [60, 0, 95, 20]]
        producer._recognize_crop = lambda patch, engine: {"text": "快板", "score": 0.9, "min_conf": 0.85}
        try:
            out = self._enrich()
        finally:
            producer._engine, producer._candidates, producer._recognize_crop = old_engine, old_candidates, old_recognize
        self.assertEqual(original, self.line, "input LineResult must not be mutated")
        m0, m1 = out["measures"]
        self.assertEqual(["expr-001", "expr-002"], [t["id"] for t in m0["texts"]])
        self.assertEqual("保留", m0["texts"][0]["text"])
        added = m0["texts"][1]
        self.assertEqual("instruction", added["kind"])
        self.assertEqual("快板", added["text"])
        self.assertEqual([0.1, 0.0, 0.4, 0.005], added["bbox"])
        self.assertAlmostEqual(0.9, added["confidence"])
        # absolute band y=0 lies above the crop top (30px), so y is clamped to [0,1]
        self.assertEqual("instruction", m1["texts"][0]["kind"])
        self.assertEqual([0.6, 0.0, 0.95, 0.005], m1["texts"][0]["bbox"])
        self.assertEqual("expr-001", m0["texts"][0]["id"], "existing ids are never reused")

    def test_extending_crop_bottom_zone_maps_to_clamped_bbox(self):
        bottom = Path(self.tmp.name) / "bottom.png"
        bottom.write_bytes(gray_png(100, 20))
        old_engine, old_candidates, old_recognize = producer._engine, producer._candidates, producer._recognize_crop
        producer._engine = lambda: object()
        # candidate inside the bottom context band: band y = 30(top)+50(crop)+5
        producer._candidates = lambda gray, top, crop, spacing: [[10, 80, 40, 90]]
        producer._recognize_crop = lambda patch, engine: {"text": "渐慢", "score": 0.88, "min_conf": 0.8}
        try:
            out = self._enrich(context_png_path=bottom)
        finally:
            producer._engine, producer._candidates, producer._recognize_crop = old_engine, old_candidates, old_recognize
        added = out["measures"][0]["texts"][-1]
        self.assertEqual("渐慢", added["text"])
        self.assertEqual([0.1, 0.995, 0.4, 1.0], added["bbox"])

    def test_candidates_far_above_crop_are_ignored_before_ocr(self):
        # A page-header credit line sits ~14 spacings above the crop; only
        # candidates within 8 spacings can belong to this system.
        top = Path(self.tmp.name) / "top-tall.png"
        crop = Path(self.tmp.name) / "crop-small.png"
        top.write_bytes(gray_png(100, 300))
        crop.write_bytes(gray_png(100, 50))
        old_engine, old_candidates, old_recognize = producer._engine, producer._candidates, producer._recognize_crop
        seen_shapes = []

        def recognize(patch, engine):
            seen_shapes.append(patch.shape)
            return {"text": "快板", "score": 0.9, "min_conf": 0.85}

        producer._engine = lambda: object()
        producer._candidates = lambda gray, t, c, spacing: [[10, 0, 40, 20], [10, 200, 40, 230]]
        producer._recognize_crop = recognize
        try:
            out = self._enrich(self.line, crop_png_path=crop, expression_context_png_path=top)
        finally:
            producer._engine, producer._candidates, producer._recognize_crop = old_engine, old_candidates, old_recognize
        # 300 - 20 = 280 px above crop top (> 8*15=120) is dropped before OCR.
        self.assertEqual(1, len(seen_shapes), "only the near candidate reaches OCR")
        added = [t for m in out["measures"] for t in m["texts"] if t.get("kind") == "instruction"]
        self.assertEqual(["快板"], [t["text"] for t in added])
        # the kept box [10,200,40,230] lies above the crop top: y stays clamped to [0,1]
        self.assertEqual([0.1, 0.0, 0.4, 0.005], added[0]["bbox"])

    def test_locality_bound_is_eight_line_spacings(self):
        top = Path(self.tmp.name) / "top-tall.png"
        crop = Path(self.tmp.name) / "crop-small.png"
        top.write_bytes(gray_png(100, 300))
        crop.write_bytes(gray_png(100, 50))
        old_engine, old_candidates, old_recognize = producer._engine, producer._candidates, producer._recognize_crop
        producer._engine = lambda: object()
        producer._recognize_crop = lambda patch, engine: {"text": "渐慢", "score": 0.88, "min_conf": 0.8}
        try:
            # spacing 20 => limit 160 px. bottom y=140 is exactly 160 px above crop top: kept.
            producer._candidates = lambda gray, t, c, spacing: [[10, 120, 40, 140]]
            kept = self._enrich(self.line, crop_png_path=crop, expression_context_png_path=top, line_spacing_px=20.0)
            self.assertEqual(
                ["渐慢"],
                [t["text"] for m in kept["measures"] for t in m["texts"] if t.get("kind") == "instruction"],
            )
            # one pixel farther (161 px above the crop top) is dropped.
            producer._candidates = lambda gray, t, c, spacing: [[10, 119, 40, 139]]
            dropped = self._enrich(self.line, crop_png_path=crop, expression_context_png_path=top, line_spacing_px=20.0)
            self.assertIs(self.line, dropped)
        finally:
            producer._engine, producer._candidates, producer._recognize_crop = old_engine, old_candidates, old_recognize

    def test_no_candidates_returns_input_unchanged(self):
        old_engine, old_candidates = producer._engine, producer._candidates
        producer._engine = lambda: object()
        producer._candidates = lambda gray, top, crop, spacing: []
        try:
            line = self.line
            self.assertIs(line, self._enrich(line))
        finally:
            producer._engine, producer._candidates = old_engine, old_candidates


if __name__ == "__main__":
    unittest.main()
