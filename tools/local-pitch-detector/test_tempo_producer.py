#!/usr/bin/env python3
"""Unit tests for RFC-2026-018 printed metronome tempo producer.

Only pure helpers and injected fakes are exercised: the OCR engine is never
initialised here, so the tests stay fast and independent of model downloads.
"""
from __future__ import annotations

import copy
import importlib.util
import struct
import tempfile
import unittest
import zlib
from pathlib import Path

HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("tempo_producer_under_test", HERE / "tempo_producer.py")
assert SPEC and SPEC.loader
producer = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(producer)
import expression_text_producer as expression_producer


def gray_png(width: int, height: int, value: int = 255) -> bytes:
    rows = [b"\x00" + bytes([value]) * width for _ in range(height)]

    def chunk(kind: bytes, data: bytes) -> bytes:
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 0, 0, 0, 0)) + chunk(
        b"IDAT", zlib.compress(b"".join(rows))
    ) + chunk(b"IEND", b"")


class FakeOcr:
    def __init__(self, txts, scores):
        self.txts = txts
        self.scores = scores


class ParseTempoTextTests(unittest.TestCase):
    def test_quarter_glyph_read_as_j(self):
        self.assertEqual(
            {"bpm": 80, "beat_unit": "quarter", "qualifier": None},
            producer.parse_tempo_text("J=80"),
        )
        self.assertEqual(196, producer.parse_tempo_text("J=196")["bpm"])
        self.assertEqual("quarter", producer.parse_tempo_text("J=196")["beat_unit"])

    def test_qualifier_and_note_symbol_variants(self):
        self.assertEqual("Moderate", producer.parse_tempo_text("Moderate ♩ = 60")["qualifier"])
        self.assertEqual(60, producer.parse_tempo_text("Moderate ♩ = 60")["bpm"])
        self.assertEqual("Moderate", producer.parse_tempo_text("Moderate= 60")["qualifier"])
        self.assertEqual(60, producer.parse_tempo_text("♩=60")["bpm"])
        self.assertEqual(60, producer.parse_tempo_text("1= 60")["bpm"])
        self.assertEqual(86, producer.parse_tempo_text("♩＝８６")["bpm"])
        self.assertEqual(120, producer.parse_tempo_text("J= 120")["bpm"])

    def test_trailing_ocr_junk_is_ignored_after_the_number(self):
        parsed = producer.parse_tempo_text("J=196de")
        self.assertEqual(196, parsed["bpm"])
        self.assertIsNone(parsed["qualifier"])

    def test_conservative_rejections(self):
        for bad in ["Moderate", "J=9", "J=999", "一二三", "", "J=19x9", "f=10", "J="]:
            self.assertIsNone(producer.parse_tempo_text(bad), bad)

    def test_quarter_bpm_conversion(self):
        self.assertEqual(60.0, producer.quarter_bpm(60, "quarter"))
        self.assertEqual(120.0, producer.quarter_bpm(60, "eighth"))
        self.assertEqual(60.0, producer.quarter_bpm(120, "half"))  # mirrors MusicXmlParser.metronomeBpm


class RecognizeTempoTests(unittest.TestCase):
    def test_joined_qualifier_line(self):
        out = producer._recognize_tempo(
            __import__("numpy").full((20, 120), 255, dtype="uint8"),
            lambda image, **kw: FakeOcr(("Moderate", "=60"), (1.0, 0.998)),
        )
        self.assertEqual("Moderate", out["qualifier"])
        self.assertEqual(60, out["bpm"])
        self.assertAlmostEqual(1.0, out["confidence"])

    def test_low_confidence_or_junk_is_rejected(self):
        engine = lambda image, **kw: FakeOcr(("J=80",), (0.5,))
        self.assertIsNone(producer._recognize_tempo(__import__("numpy").full((20, 120), 255, dtype="uint8"), engine))
        engine = lambda image, **kw: FakeOcr(("欢快地",), (0.99,))
        self.assertIsNone(producer._recognize_tempo(__import__("numpy").full((20, 120), 255, dtype="uint8"), engine))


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
                 "texts": [{"id": "expr-001", "kind": "instruction", "text": "保留", "bbox": [0, 0, 0.1, 0.1], "confidence": 0.5}]},
                {"number": 2, "events": [{"id": "n2", "bbox": [0.55, 0.2, 1.0, 0.6]}], "texts": []},
            ],
        }

    def tearDown(self):
        self.tmp.cleanup()

    def _enrich(self, line=None, **kw):
        args = dict(
            crop_png_path=self.crop,
            expression_context_png_path=self.top,
            line_spacing_px=15.0,
        )
        args.update(kw)
        return producer.enrich_from_files(copy.deepcopy(self.line) if line is None else line, **args)

    def test_missing_context_engine_or_bad_band_fails_open(self):
        line = copy.deepcopy(self.line)
        self.assertIs(line, self._enrich(line, expression_context_png_path=None))
        old_engine = expression_producer._engine
        expression_producer._engine = lambda: None
        try:
            self.assertIs(line, self._enrich(line))
            expression_producer._engine = lambda: object()
            self.assertIs(line, self._enrich(line, expression_context_png_path=self.top_wrong_width))
            self.assertIs(line, self._enrich(line, crop_png_path=Path(self.tmp.name) / "absent.png"))
            self.assertIs(line, self._enrich(line, line_spacing_px=float("nan")))
        finally:
            expression_producer._engine = old_engine

    def test_adds_one_tempo_per_matching_measure_without_mutating_input(self):
        original = copy.deepcopy(self.line)
        old_engine, old_candidates = expression_producer._engine, expression_producer._candidates
        expression_producer._engine = lambda: object()
        expression_producer._candidates = lambda gray, top, crop, spacing: [[10, 0, 40, 20], [60, 0, 95, 20]]
        produced = iter([
            {"bpm": 60, "beat_unit": "quarter", "qualifier": "Moderate", "confidence": 0.9},
            {"bpm": 80, "beat_unit": "quarter", "qualifier": None, "confidence": 0.95},
        ])
        old_recognize = producer._recognize_tempo
        producer._recognize_tempo = lambda patch, engine: next(produced)
        try:
            out = self._enrich()
        finally:
            expression_producer._engine, expression_producer._candidates = old_engine, old_candidates
            producer._recognize_tempo = old_recognize
        self.assertEqual(original, self.line, "input LineResult must not be mutated")
        m0, m1 = out["measures"]
        self.assertEqual("tempo-001", m0["tempo"]["id"])
        self.assertEqual(60, m0["tempo"]["bpm"])
        self.assertEqual("quarter", m0["tempo"]["beat_unit"])
        self.assertEqual("Moderate", m0["tempo"]["qualifier"])
        self.assertEqual([0.1, 0.0, 0.4, 0.005], m0["tempo"]["bbox"])
        self.assertAlmostEqual(0.9, m0["tempo"]["confidence"])
        self.assertEqual("tempo-002", m1["tempo"]["id"])
        self.assertEqual(80, m1["tempo"]["bpm"])
        self.assertIsNone(m1["tempo"]["qualifier"])
        # unrelated existing fields are preserved verbatim
        self.assertEqual(original["measures"][0]["texts"], m0["texts"])
        self.assertEqual(original["measures"][0]["events"], m0["events"])

    def test_existing_tempo_on_a_measure_is_not_overwritten(self):
        line = copy.deepcopy(self.line)
        line["measures"][0]["tempo"] = {
            "id": "tempo-000", "bpm": 72, "beat_unit": "quarter", "qualifier": None,
            "bbox": [0, 0, 0.1, 0.1], "confidence": 0.5,
        }
        old_engine, old_candidates = expression_producer._engine, expression_producer._candidates
        expression_producer._engine = lambda: object()
        expression_producer._candidates = lambda gray, top, crop, spacing: [[10, 0, 40, 20]]
        old_recognize = producer._recognize_tempo
        producer._recognize_tempo = lambda patch, engine: {
            "bpm": 60, "beat_unit": "quarter", "qualifier": None, "confidence": 0.9,
        }
        try:
            out = self._enrich(line)
        finally:
            expression_producer._engine, expression_producer._candidates = old_engine, old_candidates
            producer._recognize_tempo = old_recognize
        self.assertEqual("tempo-000", out["measures"][0]["tempo"]["id"])
        self.assertEqual(72, out["measures"][0]["tempo"]["bpm"])

    def test_no_candidates_returns_input_unchanged(self):
        line = copy.deepcopy(self.line)
        old_engine, old_candidates = expression_producer._engine, expression_producer._candidates
        expression_producer._engine = lambda: object()
        expression_producer._candidates = lambda gray, top, crop, spacing: []
        try:
            self.assertIs(line, self._enrich(line))
        finally:
            expression_producer._engine, expression_producer._candidates = old_engine, old_candidates


if __name__ == "__main__":
    unittest.main()
