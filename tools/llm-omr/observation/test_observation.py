"""Unit/integration checks for the R213 observation-first p01 prototype."""

from __future__ import annotations

import json
import sys
import unittest
from pathlib import Path

import cv2

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

from notehead_measure import extract_notehead_candidates, snap_notes  # noqa: E402
from pitch_rules import convert_snapped_notes, staff_position_to_step  # noqa: E402
from run_p01 import P01_LAYOUT, crop_plan  # noqa: E402

ROOT = HERE.parents[2]


class PitchRulesTest(unittest.TestCase):
    def test_top_line_is_f5_and_chord_positions(self):
        self.assertEqual(staff_position_to_step(0), ("F", 5))
        self.assertEqual(staff_position_to_step(-1), ("G", 5))
        self.assertEqual(staff_position_to_step(4), ("B", 4))
        self.assertEqual(staff_position_to_step(9), ("D", 4))
        self.assertEqual(staff_position_to_step(13), ("G", 3))
        self.assertEqual(staff_position_to_step(8), ("E", 4))

    def test_key_signature_and_measure_local_accidental_state(self):
        top, bottom = 100.0, 180.0  # step = 10 px
        # staff 0 = F5; one sharp makes F#5. A printed natural cancels it for
        # the rest of the measure (third note has no printed accidental).
        notes = [
            {"cy": top, "accidental": "none"},
            {"cy": top, "accidental": "natural"},
            {"cy": top, "accidental": "none"},
            {"cy": top - 10, "accidental": "none"},  # G5 (staff -1), unaffected by key
        ]
        pitches = [n["pitch"] for n in convert_snapped_notes(notes, top, bottom, 1)]
        self.assertEqual(pitches, ["F#5", "F5", "F5", "G5"])

    def test_repeated_sharp_then_natural(self):
        top, bottom = 100.0, 180.0
        notes = [
            {"cy": top + 10, "accidental": "sharp"},  # E5 -> E#5
            {"cy": top + 10, "accidental": "none"},
            {"cy": top + 10, "accidental": "natural"},
        ]
        pitches = [n["pitch"] for n in convert_snapped_notes(notes, top, bottom, 1)]
        self.assertEqual(pitches, ["E#5", "E#5", "E5"])


class GeometryTest(unittest.TestCase):
    def test_locked_p01_layout_has_25_measures(self):
        self.assertEqual(len(list(crop_plan())), 25)
        self.assertEqual(sum(len(v[2]) for v in P01_LAYOUT.values()), 25)

    def test_m1_program_measurement_and_model_snapping(self):
        """End-to-end m1: model enumerates 8 heads, pixels measure them."""
        image = cv2.imread(
            str(ROOT / "docs/quality/evidence/R213/runs/p01/preprocess/system-01.png"),
            cv2.IMREAD_GRAYSCALE,
        )
        self.assertIsNotNone(image)
        crop = image[:, 60:1014]  # p01 m1 locked geometry
        # Raw output of the model for m1 with thinking disabled. Its x/y are
        # approximate; its staff field (not included here) was intentionally
        # unstable and is never consumed by the program.
        notes = [
            {"x": 0.47, "y": 0.37, "kind": "hollow", "accidental": "none", "uncertain": False},
            {"x": 0.47, "y": 0.60, "kind": "hollow", "accidental": "none", "uncertain": False},
            {"x": 0.45, "y": 0.75, "kind": "hollow", "accidental": "none", "uncertain": False},
            {"x": 0.44, "y": 0.87, "kind": "hollow", "accidental": "none", "uncertain": False},
            {"x": 0.86, "y": 0.31, "kind": "filled", "accidental": "none", "uncertain": False},
            {"x": 0.86, "y": 0.53, "kind": "filled", "accidental": "none", "uncertain": False},
            {"x": 0.86, "y": 0.74, "kind": "filled", "accidental": "none", "uncertain": False},
            {"x": 0.86, "y": 0.85, "kind": "filled", "accidental": "none", "uncertain": False},
        ]
        candidates = extract_notehead_candidates(crop)
        snapped = snap_notes(notes, candidates, crop.shape[1], crop.shape[0])
        self.assertEqual(len(snapped), 8)
        measured = [
            {**item["note"], "cx": item["cx"], "cy": item["cy"]} for item in snapped
        ]
        converted = convert_snapped_notes(measured, 330.5, 481.0, 1)
        self.assertEqual(
            [n["pitch"] for n in converted],
            ["G5", "B4", "D4", "G3", "G5", "B4", "D4", "G3"],
        )

    def test_snap_is_one_to_one(self):
        notes = [
            {"x": 0.10, "y": 0.50},
            {"x": 0.50, "y": 0.50},
        ]
        candidates = [
            {"cx": 100.0, "cy": 500.0, "w": 40, "h": 30},
            {"cx": 505.0, "cy": 502.0, "w": 40, "h": 30},
        ]
        snapped = snap_notes(notes, candidates, 1000, 1000)
        self.assertEqual(len(snapped), 2)
        self.assertEqual(len({item["candidate_index"] for item in snapped}), 2)


if __name__ == "__main__":
    unittest.main(verbosity=2)
