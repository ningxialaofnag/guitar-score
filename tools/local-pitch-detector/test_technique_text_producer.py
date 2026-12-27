#!/usr/bin/env python3
"""Unit tests for RFC-2026-023 printed technique-text producer (P.M.)."""
from __future__ import annotations

import importlib.util
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location(
    "technique_text_producer_under_test", HERE / "technique_text_producer.py"
)
assert SPEC and SPEC.loader
producer = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(producer)

SPACING = 15.0
WIDTH = 600


class FakeResult:
    def __init__(self, word_results):
        self.word_results = word_results


def fake_engine(chars="P.M.", conf=0.99):
    def run(image, **kwargs):
        tokens = []
        for i, ch in enumerate(chars):
            x = 10 + 20 * i
            box = [[x, 10.0], [x + 18.0, 10.0], [x + 18.0, 30.0], [x, 30.0]]
            tokens.append((ch, conf, box))
        return FakeResult([tokens])

    return run


def draw_pm_band(tick=True, dash_count=10, text_gap=8, text_height=20, height=60):
    """Draw a synthetic P.M. text + dashed line (+ end tick) band."""
    image = Image.new("L", (WIDTH, height), 255)
    draw = ImageDraw.Draw(image)
    top = 10
    # P, ., M, . ink clusters (simple rectangles; OCR is faked in these tests).
    draw.rectangle([20, top, 34, top + text_height], fill=0)
    draw.rectangle([38, top + text_height - 4, 41, top + text_height - 1], fill=0)
    draw.rectangle([44, top, 64, top + text_height], fill=0)
    draw.rectangle([68, top + text_height - 4, 71, top + text_height - 1], fill=0)
    dash_start = 80 + text_gap
    y0 = top + 8
    x = dash_start
    for _ in range(dash_count):
        draw.rectangle([x, y0, x + 11, y0 + 3], fill=0)
        x += 18
    if tick:
        draw.rectangle([x - 5, top + 1, x, top + 16], fill=0)
    return np.array(image)


class BandTests(unittest.TestCase):
    def test_detects_pm_text_dash_chain_and_end_tick_from_ink_only(self):
        found = producer._band(draw_pm_band(), SPACING)
        self.assertEqual(1, len(found), found)
        cand = found[0]
        self.assertEqual(10, cand["dash_count"])
        self.assertLess(cand["text_bbox"][0], 80)
        self.assertGreater(cand["tick_bbox"][0], cand["dash_bbox"][2])

    def test_missing_end_tick_is_not_a_technique_text(self):
        self.assertEqual([], producer._band(draw_pm_band(tick=False), SPACING))

    def test_short_or_solid_line_is_not_a_dashboard_chain(self):
        self.assertEqual([], producer._band(draw_pm_band(dash_count=4), SPACING))
        solid = draw_pm_band(tick=True, dash_count=1)
        image = Image.fromarray(solid)
        ImageDraw.Draw(image).rectangle([80, 18, 330, 21], fill=0)
        self.assertEqual([], producer._band(np.array(image), SPACING))

    def test_text_far_from_the_dash_or_too_tall_is_rejected(self):
        self.assertEqual([], producer._band(draw_pm_band(text_gap=60), SPACING))
        self.assertEqual([], producer._band(draw_pm_band(text_height=42), SPACING))

    def test_invalid_spacing_is_not_a_technique_text(self):
        self.assertEqual([], producer._band(draw_pm_band(), 0.0))


class EnrichTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.crop = self.root / "crop.png"
        self.context = self.root / "context.png"
        self.saved_engine = producer._engine
        Image.new("L", (WIDTH, 100), 255).save(self.crop)
        Image.fromarray(draw_pm_band(dash_count=25)).save(self.context)

    def tearDown(self):
        producer._engine = self.saved_engine
        self.tmp.cleanup()

    def line(self):
        return {
            "schema_version": "recognition.line_result/1.1",
            "system_id": "p000-s01",
            "measures": [
                {"number": 1, "events": [
                    {"id": "n1", "bbox": [0.10, 0.20, 0.20, 0.30]},
                    {"id": "n2", "bbox": [0.30, 0.20, 0.32, 0.30]},
                ]},
                {"number": 2, "events": [
                    {"id": "n3", "bbox": [0.60, 0.20, 0.70, 0.30]},
                ]},
            ],
        }

    def run_enrich(self, line=None, chars="P.M.", conf=0.99):
        producer._engine = lambda: fake_engine(chars, conf)
        return producer.enrich_from_files(
            line if line is not None else self.line(),
            crop_png_path=self.crop,
            context_png_path=self.context,
            line_spacing_px=SPACING,
        )

    def test_enrich_assigns_nearest_event_columns_and_keeps_payload(self):
        line = self.line()
        out = self.run_enrich(line)
        self.assertEqual(line, self.line(), "input line must not be mutated")
        self.assertEqual(1, len(out["technique_texts"]))
        mark = out["technique_texts"][0]
        self.assertEqual("technique-001", mark["id"])
        self.assertEqual("P.M.", mark["text"])
        self.assertEqual(0, mark["from_measure_index"])
        self.assertEqual(1, mark["to_measure_index"])
        self.assertAlmostEqual(20 / WIDTH, mark["from_x"], places=5)
        self.assertAlmostEqual(mark["from_x"] * WIDTH, 20, delta=2)
        self.assertGreater(mark["to_x"], mark["from_x"])
        self.assertEqual(4, len(mark["bbox"]))
        self.assertGreaterEqual(mark["confidence"], 0.8)
        # The rest of the payload is byte-for-byte unchanged.
        for key in ("schema_version", "system_id", "measures"):
            self.assertEqual(line[key], out[key])

    def test_ocr_text_must_be_exactly_pm(self):
        for chars in ("P.M.-", "PM.", "P.M", "PM", "R.M.", "P.M.,"):
            out = self.run_enrich(chars=chars)
            self.assertNotIn("technique_texts", out, chars)

    def test_low_confidence_ocr_is_rejected(self):
        out = self.run_enrich(conf=0.5)
        self.assertNotIn("technique_texts", out)

    def test_existing_technique_texts_are_never_overwritten(self):
        line = self.line()
        line["technique_texts"] = [{"id": "keep", "text": "P.M."}]
        out = self.run_enrich(line)
        self.assertEqual(line["technique_texts"], out["technique_texts"])

    def test_absent_context_or_bad_spacing_returns_input_unchanged(self):
        line = self.line()
        producer._engine = lambda: fake_engine()
        self.assertEqual(
            line,
            producer.enrich_from_files(
                line, crop_png_path=self.crop, context_png_path=None,
                line_spacing_px=SPACING,
            ),
        )
        self.assertEqual(
            line,
            producer.enrich_from_files(
                line, crop_png_path=self.crop, context_png_path=self.context,
                line_spacing_px=0.0,
            ),
        )


if __name__ == "__main__":
    unittest.main()
