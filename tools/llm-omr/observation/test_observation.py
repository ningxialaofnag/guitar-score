"""Unit/integration checks for the R213 observation-first p01 prototype."""

from __future__ import annotations

import json
import sys
import unittest
from pathlib import Path

import cv2

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))

import numpy as np  # noqa: E402

from notehead_measure import (  # noqa: E402
    dedupe_measured_notes,
    extract_notehead_candidates,
    hollow_hole_candidates,
    measure_reported_note,
    snap_notes,
)
from pitch_rules import convert_snapped_notes, staff_position_to_step  # noqa: E402
from run_p01 import P01_LAYOUT, crop_plan, truth_by_measure  # noqa: E402
from run_p01_round2 import beam_group_bounds, physical_truth_by_measure  # noqa: E402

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


class LocalMeasurementTest(unittest.TestCase):
    def _blank(self):
        return np.full((300, 300), 255, dtype=np.uint8)

    def test_filled_head_split_by_staff_line_recovers_centre(self):
        image = self._blank()
        # Filled oval crossed by a long horizontal staff stroke.  The stroke
        # is deliberately long enough for the residual pass to subtract it.
        cv2.ellipse(image, (150, 150), (30, 19), 0, 0, 360, 0, -1)
        cv2.line(image, (10, 150), (290, 150), 0, 6)
        measured = measure_reported_note(
            image, {"x": 0.51, "y": 0.48, "kind": "filled"}
        )
        self.assertIsNotNone(measured)
        self.assertEqual(measured["method"], "filled_row_band")
        self.assertAlmostEqual(measured["cx"], 150.0, delta=4.0)
        self.assertAlmostEqual(measured["cy"], 150.0, delta=4.0)

    def test_hollow_interior_is_an_independent_measurement_channel(self):
        image = self._blank()
        cv2.ellipse(image, (120, 120), (32, 21), 0, 0, 360, 0, 4)
        holes = hollow_hole_candidates(image)
        self.assertEqual(len(holes), 1)
        self.assertAlmostEqual(holes[0]["cx"], 120.0, delta=3.0)
        self.assertAlmostEqual(holes[0]["cy"], 120.0, delta=3.0)
        measured = measure_reported_note(
            image, {"x": 0.37, "y": 0.44, "kind": "hollow"}
        )
        self.assertIsNotNone(measured)
        self.assertEqual(measured["method"], "hollow_hole")
        self.assertLess(abs(measured["cy"] - 120.0), 4.0)

    def test_unmeasured_report_stays_unmeasured_instead_of_guessing(self):
        measured = measure_reported_note(
            self._blank(), {"x": 0.5, "y": 0.5, "kind": "filled"}
        )
        self.assertIsNone(measured)

    def test_dedupe_keeps_same_x_chord_and_later_repeated_note(self):
        notes = [
            {"cx": 100.0, "cy": 100.0, "pitch": "G3"},
            {"cx": 102.0, "cy": 101.0, "pitch": "G3"},  # same physical head
            {"cx": 100.0, "cy": 160.0, "pitch": "B4"},  # chord at same x
            {"cx": 180.0, "cy": 100.0, "pitch": "G3"},  # repeated, later x
        ]
        result = dedupe_measured_notes(notes)
        self.assertEqual(len(result), 3)
        self.assertEqual(sum(1 for n in result if n["pitch"] == "G3"), 2)


class ZoomGeometryTest(unittest.TestCase):
    def test_dense_measures_split_into_six_beam_groups(self):
        crops = [
            (system, left, right)
            for system, (_, _, rights) in P01_LAYOUT.items()
            for left, right in zip([60] + rights, rights)
        ]
        for measure in (23, 24, 25):
            system, left, right = crops[measure - 1]
            image = cv2.imread(
                str(ROOT / f"docs/quality/evidence/R213/runs/p01/preprocess/system-{system:02d}.png"),
                cv2.IMREAD_GRAYSCALE,
            )[:, left:right]
            groups = beam_group_bounds(image, P01_LAYOUT[system][0])
            self.assertEqual(len(groups), 6, f"measure {measure}: {groups}")

    def test_frozen_truth_is_not_modified_but_physical_view_is_explicit(self):
        truth = ROOT / "docs/quality/evidence/R213/truth/truth-r213-p01.musicxml"
        original = truth_by_measure(truth)
        physical = physical_truth_by_measure(truth)
        self.assertEqual(sum(map(len, original.values())), 243)
        self.assertEqual(sum(map(len, physical.values())), 219)
        # m21–25 have 3/3/6/6/6 shared same-pitch same-onset cross-voice heads.
        self.assertEqual(
            {m: len(original[m]) - len(physical[m]) for m in range(21, 26)},
            {21: 3, 22: 3, 23: 6, 24: 6, 25: 6},
        )


if __name__ == "__main__":
    unittest.main(verbosity=2)
