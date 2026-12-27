#!/usr/bin/env python3
"""Unit tests for RFC-2026-019 printed crescendo/diminuendo hairpin producer."""
from __future__ import annotations

import importlib.util
import json
import tempfile
import unittest
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
SPEC = importlib.util.spec_from_file_location("hairpin_producer_under_test", HERE / "hairpin_producer.py")
assert SPEC and SPEC.loader
producer = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(producer)

SPACING = 15.0


def draw_wedge(band, x0, x1, y0, y1, kind, thickness=3):
    """Draw a two-line wedge into a grayscale band."""
    image = Image.fromarray(band)
    draw = ImageDraw.Draw(image)
    mid = (y0 + y1) / 2.0
    if kind == "crescendo":
        draw.line([(x0, mid), (x1, y0)], fill=0, width=thickness)
        draw.line([(x0, mid), (x1, y1)], fill=0, width=thickness)
    else:
        draw.line([(x0, y0), (x1, mid)], fill=0, width=thickness)
        draw.line([(x0, y1), (x1, mid)], fill=0, width=thickness)
    return np.array(image)


class CandidateTests(unittest.TestCase):
    def test_detects_crescendo_and_diminuendo_from_ink_only(self):
        for kind in ("crescendo", "diminuendo"):
            band = np.full((160, 600), 255, dtype="uint8")
            band = draw_wedge(band, 100, 400, 60, 90, kind)
            found = producer._candidates(band, SPACING)
            self.assertEqual(1, len(found), kind)
            self.assertEqual(kind, found[0]["kind"])
            self.assertEqual(100, found[0]["x0"])
            self.assertEqual(400, found[0]["x1"])
            self.assertLessEqual(found[0]["x1"] - found[0]["x0"], 300)

    def test_staff_line_is_ignored_and_thin_beam_is_not_a_wedge(self):
        band = np.full((160, 600), 255, dtype="uint8")
        band[20, :] = 0  # long horizontal staff line
        band[50:54, 100:400] = 0  # a solid beam, not a hollow wedge
        self.assertEqual([], producer._candidates(band, SPACING))

    def test_lens_splits_at_the_middle_of_its_widest_plateau(self):
        band = np.full((160, 600), 255, dtype="uint8")
        # diamond: opens 100..300, then closes 300..500
        image = Image.fromarray(band)
        draw = ImageDraw.Draw(image)
        draw.line([(100, 80), (300, 60)], fill=0, width=3)
        draw.line([(300, 60), (500, 80)], fill=0, width=3)
        draw.line([(100, 80), (300, 100)], fill=0, width=3)
        draw.line([(300, 100), (500, 80)], fill=0, width=3)
        found = producer._candidates(np.array(image), SPACING)
        self.assertEqual(2, len(found))
        kinds = [item["kind"] for item in found]
        self.assertEqual(["crescendo", "diminuendo"], kinds)
        self.assertEqual(found[0]["x1"], found[1]["x0"], "lens halves share the widest x")
        self.assertLessEqual(abs(found[0]["x1"] - 300), 3, found[0]["x1"])

    def test_clipped_or_edge_touching_wedge_is_not_reported(self):
        band = np.full((110, 600), 255, dtype="uint8")
        image = Image.fromarray(band)
        draw = ImageDraw.Draw(image)
        # both lines run off the bottom edge of the band
        draw.line([(100, 105), (400, 80)], fill=0, width=3)
        draw.line([(100, 105), (400, 120)], fill=0, width=3)
        self.assertEqual([], producer._candidates(np.array(image), SPACING))

    def test_invalid_spacing_is_not_a_hairpin(self):
        band = np.full((100, 400), 255, dtype="uint8")
        band = draw_wedge(band, 50, 350, 40, 60, "crescendo")
        self.assertEqual([], producer._candidates(band, 0.0))


class EnrichTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        root = Path(self.tmp.name)
        self.crop = root / "crop.png"
        self.context = root / "context.png"

    def tearDown(self):
        self.tmp.cleanup()

    def _write(self, path, band):
        Image.fromarray(band).save(path)

    def _line(self):
        return {
            "schema_version": "recognition.line_result/1.1",
            "system_id": "p000-s01",
            "measures": [
                {"number": 1, "events": [
                    {"id": "n1", "bbox": [0.20, 0.20, 0.24, 0.30]},
                    {"id": "n2", "bbox": [0.50, 0.20, 0.54, 0.30]},
                ]},
                {"number": 2, "events": [
                    {"id": "n3", "bbox": [0.70, 0.20, 0.74, 0.30]},
                ]},
            ],
        }

    def test_enrich_assigns_measures_by_event_column_and_keeps_payload(self):
        crop = np.full((120, 600), 255, dtype="uint8")
        context = np.full((60, 600), 255, dtype="uint8")
        band = np.concatenate([crop, context], axis=0)
        band = draw_wedge(band, 120, 500, 120, 150, "crescendo")
        self._write(self.crop, band[:120])
        self._write(self.context, band[120:])
        line = self._line()
        out = producer.enrich_from_files(
            line, crop_png_path=self.crop, context_png_path=self.context, line_spacing_px=SPACING,
        )
        self.assertIsNot(out, line)
        self.assertNotIn("hairpins", line, "the input payload must stay untouched")
        hairpins = out["hairpins"]
        self.assertEqual(1, len(hairpins))
        hairpin = hairpins[0]
        self.assertEqual("hairpin-001", hairpin["id"])
        self.assertEqual("crescendo", hairpin["kind"])
        # x 120..500 => normalized 0.2..0.833, measure 1 starts at its first column
        self.assertEqual(0, hairpin["from_measure_index"])
        self.assertEqual(1, hairpin["to_measure_index"])
        self.assertAlmostEqual(0.2, hairpin["from_x"], places=2)
        self.assertAlmostEqual(500 / 600, hairpin["to_x"], places=2)
        self.assertAlmostEqual(0.2, hairpin["bbox"][0], places=6)
        self.assertAlmostEqual(119 / 120, hairpin["bbox"][1], places=6)
        self.assertAlmostEqual(500 / 600, hairpin["bbox"][2], places=6)
        self.assertEqual(1.0, hairpin["bbox"][3])
        self.assertGreaterEqual(hairpin["confidence"], 0.0)
        self.assertLessEqual(hairpin["confidence"], 1.0)

    def test_existing_hairpins_are_never_overwritten(self):
        crop = np.full((120, 600), 255, dtype="uint8")
        band = draw_wedge(crop, 100, 400, 60, 90, "crescendo")
        self._write(self.crop, band)
        line = self._line()
        line["hairpins"] = [{"id": "keep-me"}]
        out = producer.enrich_from_files(
            line, crop_png_path=self.crop, context_png_path=None, line_spacing_px=SPACING,
        )
        self.assertIs(out, line)
        self.assertEqual([{"id": "keep-me"}], out["hairpins"])

    def test_missing_or_bad_input_fails_open_unchanged(self):
        line = self._line()
        self.assertIs(
            line,
            producer.enrich_from_files(
                line, crop_png_path=Path(self.tmp.name) / "missing.png",
                context_png_path=None, line_spacing_px=SPACING,
            ),
        )
        crop = np.full((120, 600), 255, dtype="uint8")
        self._write(self.crop, crop)
        self.assertIs(
            line,
            producer.enrich_from_files(
                line, crop_png_path=self.crop, context_png_path=None, line_spacing_px=-1.0,
            ),
        )
        self.assertIs(
            line,
            producer.enrich_from_files(
                line, crop_png_path=self.crop, context_png_path=None, line_spacing_px=float("nan"),
            ),
        )

    def test_context_width_mismatch_only_searches_the_crop(self):
        crop = np.full((120, 600), 255, dtype="uint8")
        context = np.full((40, 590), 255, dtype="uint8")
        self._write(self.crop, crop)
        self._write(self.context, context)
        line = self._line()
        out = producer.enrich_from_files(
            line, crop_png_path=self.crop, context_png_path=self.context, line_spacing_px=SPACING,
        )
        self.assertIs(line, out)

    def test_endpoint_measure_never_goes_backwards(self):
        crop = np.full((120, 600), 255, dtype="uint8")
        band = draw_wedge(crop, 100, 400, 60, 90, "crescendo")
        self._write(self.crop, band)
        line = self._line()
        # Make only the last measure contain every event: both ends map to it.
        line["measures"] = [
            {"number": 1, "events": [{"id": "n1", "bbox": [0.0, 0.2, 0.01, 0.3]}]},
            {"number": 2, "events": [{"id": "n2", "bbox": [0.0, 0.2, 1.0, 0.3]}]},
        ]
        out = producer.enrich_from_files(
            line, crop_png_path=self.crop, context_png_path=None, line_spacing_px=SPACING,
        )
        self.assertTrue(out["hairpins"])
        for hairpin in out["hairpins"]:
            self.assertLessEqual(hairpin["from_measure_index"], hairpin["to_measure_index"])


if __name__ == "__main__":
    unittest.main()


class BelowStaffAccentSuppressionTests(unittest.TestCase):
    """RFC-2026-025: the short '>' already bound as an accent is not a hairpin."""

    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.root = Path(self.tmp.name)
        self.crop = self.root / "crop.png"

    def tearDown(self):
        self.tmp.cleanup()

    def _band(self):
        band = np.full((180, 600), 255, dtype="uint8")
        band = draw_wedge(band, 100, 157, 100, 121, "diminuendo")
        band = draw_wedge(band, 172, 550, 100, 121, "crescendo")
        Image.fromarray(band).save(self.crop)
        return band

    def _line(self, articulations, finger_right=None):
        return {
            "schema_version": "recognition.line_result/1.1",
            "system_id": "p000-s01",
            "measures": [{
                "number": 1,
                "events": [
                    {
                        "id": "n1", "kind": "note", "rest": False,
                        "finger_right": finger_right,
                        "articulations": articulations,
                        "bbox": [128.5 / 600 - 0.006, 0.2, 128.5 / 600 + 0.006, 0.3],
                    },
                    {
                        "id": "n2", "kind": "note", "rest": False,
                        "finger_right": None, "articulations": None,
                        "bbox": [0.74, 0.2, 0.76, 0.3],
                    },
                ],
            }],
        }

    def _run(self, line):
        return producer.enrich_from_files(
            line, crop_png_path=self.crop, context_png_path=None,
            line_spacing_px=SPACING,
        )["hairpins"]

    def test_short_accent_shaped_wedge_is_suppressed_and_long_hairpin_kept(self):
        self._band()
        hairpins = self._run(self._line(["accent"]))
        self.assertEqual(1, len(hairpins))
        self.assertEqual("crescendo", hairpins[0]["kind"])
        self.assertAlmostEqual(172 / 600, hairpins[0]["from_x"], places=3)

    def test_standalone_short_diminuendo_without_accent_stays_a_hairpin(self):
        self._band()
        hairpins = self._run(self._line(None))
        self.assertEqual(2, len(hairpins))
        self.assertEqual(
            ["diminuendo", "crescendo"], [h["kind"] for h in hairpins],
        )

    def test_top_band_finger_accent_never_suppresses_a_below_staff_hairpin(self):
        self._band()
        hairpins = self._run(self._line(["accent"], finger_right="i"))
        self.assertEqual(2, len(hairpins))
