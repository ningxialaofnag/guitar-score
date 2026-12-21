"""Unit/integration checks for the R213 observation-first p01 prototype."""

from __future__ import annotations

import json
import hashlib
import sys
import unittest
from collections import Counter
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
from notehead_measure_v2 import (  # noqa: E402
    filled_core_candidates_v2,
    hollow_hole_candidates_v2,
    is_candidate_only_wide_hollow,
    is_strong_pixel_filled_evidence,
    measure_shape_first_v2,
    refine_normal_core_center,
    shape_candidates,
)
from pitch_rules import convert_snapped_notes, staff_position_to_step  # noqa: E402
from run_p01 import KEY_FIFTHS, P01_LAYOUT, crop_plan, parse_model_json, truth_by_measure  # noqa: E402
from run_p01_round2 import (  # noqa: E402
    beam_group_bounds,
    measure_and_convert,
    music_vertical_crop,
    physical_truth_by_measure,
)
from run_p01_round3 import SLICE_OVERLAP, prompt_slice, slice_windows  # noqa: E402
from run_adjacent_next_probe import (  # noqa: E402
    FIRST_MEASURE,
    PAGES,
    build_page_layout,
    numbered_measures,
)
from run_adjacent_next_glyph_bbox_association import (  # noqa: E402
    _associate_read,
    _components,
)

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
        cv2.ellipse(image, (120, 120), (18, 18), 0, 0, 360, 0, 5)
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

    def test_hollow_split_by_staff_line_rejoins_upper_and_lower_lobes(self):
        image = self._blank()
        # Same ~29 px interior size as the printed open heads in p01.
        cv2.ellipse(image, (120, 120), (18, 18), 0, 0, 360, 0, 6)
        # A long staff line crossing the open centre splits its white interior
        # into two small lobes; both fragments belong to one physical head.
        cv2.line(image, (10, 120), (290, 120), 0, 5)
        holes = hollow_hole_candidates(image)
        self.assertEqual(len(holes), 1)
        self.assertAlmostEqual(holes[0]["cx"], 120.0, delta=3.0)
        self.assertAlmostEqual(holes[0]["cy"], 120.0, delta=4.0)
        measured = measure_reported_note(
            image, {"x": 0.40, "y": 0.40, "kind": "hollow"}
        )
        self.assertIsNotNone(measured)
        self.assertLess(abs(measured["cy"] - 120.0), 4.0)

    def test_tall_printed_open_string_zero_is_not_a_hollow_notehead(self):
        image = self._blank()
        cv2.ellipse(image, (120, 140), (9, 23), 0, 0, 360, 0, 4)
        self.assertEqual(hollow_hole_candidates(image), [])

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

    def test_two_hollow_reports_in_one_view_do_not_share_one_hole(self):
        image = np.full((300, 300), 255, dtype=np.uint8)
        holes = [
            {"cx": 100.0, "cy": 90.0, "w": 30, "h": 28, "area": 500.0},
            {"cx": 100.0, "cy": 150.0, "w": 30, "h": 28, "area": 500.0},
        ]
        shared = {"residual": np.zeros((300, 300), dtype=bool), "holes": holes}
        reports = [
            {"x": 100.0 / 300.0, "y": 84.0 / 300.0, "kind": "hollow"},
            {"x": 100.0 / 300.0, "y": 86.0 / 300.0, "kind": "hollow"},
        ]
        final, _ = measure_and_convert(
            image, reports, top=50.0, bottom=210.0, kind="test", shared=shared
        )
        measured = [item for item in final if item.get("cx") is not None]
        self.assertEqual(len(measured), 2)
        self.assertEqual(len({item["cy"] for item in measured}), 2)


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


class HorizontalSliceGeometryTest(unittest.TestCase):
    def test_slices_partition_full_width_and_overlap_on_both_sides(self):
        for width in (506, 523, 689, 758, 954, 1011, 1286):
            windows = slice_windows(width)
            self.assertGreaterEqual(len(windows), 2)
            self.assertEqual(windows[0][0], 0)
            self.assertEqual(windows[-1][1], width)
            for left, right in zip(windows, windows[1:]):
                self.assertEqual(left[1], right[0])  # ownership cores meet, no gap
                self.assertLessEqual(left[3], right[3])
            for core_start, core_end, view_start, view_end in windows:
                self.assertLessEqual(view_start, core_start)
                self.assertGreaterEqual(view_end, core_end)
                self.assertLessEqual(core_start - view_start, SLICE_OVERLAP)
                self.assertLessEqual(view_end - core_end, SLICE_OVERLAP)
            # Interior overlap is real and the narrow crop still splits in two.
            self.assertEqual(windows[1][2], max(0, windows[1][0] - SLICE_OVERLAP))
            self.assertLessEqual(max(core_end - core_start for core_start, core_end, _, _ in windows), 450)

    def test_slice_prompt_is_local_not_a_rhythm_group(self):
        prompt = prompt_slice(7, 2, 2, 191, 523, 332, 518)
        self.assertIn("不是节奏组", prompt)
        self.assertIn("第 2/2 段", prompt)
        self.assertIn("完整可见", prompt)
        self.assertIn("空的 notes 也为合法", prompt)


class ShapeFirstMeasurementV2Test(unittest.TestCase):
    """Regression checks for the round-3 shape-first offline A/B."""

    @staticmethod
    def _measure_image(measure: int) -> np.ndarray:
        saved = json.loads(
            (
                ROOT
                / "docs/quality/evidence/R213/observation-first-p01-off-r3/prediction.json"
            ).read_text(encoding="utf-8")
        )
        row = saved["records"][measure - 1]
        system = row["system"]
        left, _, right, _ = row["source_rect"]
        full = cv2.imread(
            str(
                ROOT
                / f"docs/quality/evidence/R213/runs/p01/preprocess/system-{system:02d}.png"
            ),
            cv2.IMREAD_GRAYSCALE,
        )[:, left:right]
        top, bottom = P01_LAYOUT[system][0:2]
        crop_top, crop_bottom = music_vertical_crop(full, top, bottom)
        return full[crop_top:crop_bottom]

    @staticmethod
    def _p10_v2_measure_image(measure: int) -> np.ndarray:
        saved = json.loads(
            (
                ROOT
                / "docs/quality/evidence/R213/observation-first-adjacent-p10-r2-key-aware-replay/prediction.json"
            ).read_text(encoding="utf-8")
        )
        row = next(r for r in saved["records"] if int(r["measure"]) == measure)
        system = int(row["system"])
        left, top, right, bottom = map(int, row["source_rect_in_system"])
        image = cv2.imread(
            str(
                ROOT
                / f"docs/quality/evidence/R213/runs/p10/preprocess/p10-system-{system:02d}.png"
            ),
            cv2.IMREAD_GRAYSCALE,
        )[top:bottom, left:right]
        return image

    def test_filled_core_wins_even_when_model_calls_it_hollow(self):
        image = np.full((320, 360), 255, dtype=np.uint8)
        cv2.ellipse(image, (180, 150), (33, 19), 0, 0, 360, 0, -1)
        cv2.line(image, (20, 150), (340, 150), 0, 5)
        final, _ = measure_shape_first_v2(
            image,
            [
                {
                    "x": 180 / 360,
                    "y": 150 / 320,
                    "kind": "hollow",
                    "accidental": "none",
                    "uncertain": False,
                    "_view": 1,
                }
            ],
            top=50.0,
            bottom=210.0,
            key_fifths=0,
        )
        automatic = [
            note
            for note in final
            if note.get("pitch") and not note.get("uncertain")
        ]
        self.assertEqual(len(automatic), 1)
        note = automatic[0]
        self.assertEqual(note["kind"], "filled")
        self.assertEqual(note["measurement"]["shape_source"], "normal_distance_peak")
        self.assertAlmostEqual(note["cx"], 180.0, delta=3.0)
        self.assertAlmostEqual(note["cy"], 150.0, delta=3.0)

    def test_d039_filled_report_cannot_claim_vertical_hollow_gap(self):
        from notehead_measure_v2 import assign_observations_to_candidates

        def candidate(cid: str, width: int, height: int) -> dict:
            return {
                "id": cid,
                "kind": "hollow",
                "shape_source": "single_white_contour",
                "cx": 50.0,
                "cy": 50.0,
                "w": width,
                "h": height,
            }

        filled_report = {
            "x": 0.5, "y": 0.5, "kind": "filled", "uncertain": False, "_view": 1
        }
        # D-039: the 21x35 vertical white gap was chosen by a raw filled
        # report only because association ignored morphology.
        narrow_gap = [candidate("H1", 21, 35)]
        assigned = assign_observations_to_candidates(
            [filled_report], narrow_gap, 100, 100, dummy_cost=4.0
        )
        self.assertIsNone(assigned[0]["candidate"])

        # A horizontal oval is compatible with a hollow notehead even when
        # the model misreported it as filled (the p01/p08 legitimate cases).
        wide_hollow = [candidate("H0", 35, 28)]
        assigned = assign_observations_to_candidates(
            [filled_report], wide_hollow, 100, 100, dummy_cost=4.0
        )
        self.assertEqual(assigned[0]["candidate_id"], "H0")

        # Same-kind hollow reports keep their channel; this is not a blanket
        # ban on tall hollow candidates.
        hollow_report = {**filled_report, "kind": "hollow"}
        assigned = assign_observations_to_candidates(
            [hollow_report], narrow_gap, 100, 100, dummy_cost=4.0
        )
        self.assertEqual(assigned[0]["candidate_id"], "H1")

    def test_d041_stem_joined_diamonds_are_detected_on_frozen_p10(self):
        expected = {
            143: {(1256, 272, 16, 19, 111), (953, 309, 17, 19, 122)},
            144: {(988, 308, 15, 19, 107)},
            145: {(1344, 349, 15, 20, 109), (1846, 311, 15, 20, 140)},
            146: {(82, 162, 13, 18, 156), (78, 34, 21, 13, 118)},
        }
        for measure, wanted in expected.items():
            image = self._p10_v2_measure_image(measure)
            candidates = shape_candidates(image, normal_filled_peak_min=17.0)
            got = {
                (
                    round(c["cx"]),
                    round(c["cy"]),
                    int(c["core_w"]),
                    int(c["core_h"]),
                    int(c["core_area"]),
                )
                for c in candidates
                if c.get("shape_source") == "stem_joined_diamond_core"
            }
            self.assertEqual(got, wanted, measure)
        # The similar-sized round clef loops at the left of several systems
        # are not stem-joined diamonds and must not enter.
        for measure, x, y in [
            (135, 102, 487), (137, 107, 414), (139, 112, 413),
            (141, 111, 427), (143, 109, 522), (145, 102, 563),
        ]:
            candidates = shape_candidates(
                self._p10_v2_measure_image(measure), normal_filled_peak_min=17.0
            )
            self.assertFalse(
                any(
                    c.get("shape_source") == "stem_joined_diamond_core"
                    and abs(c["cx"] - x) <= 2
                    and abs(c["cy"] - y) <= 2
                    for c in candidates
                ),
                (measure, x, y),
            )

    def test_d041_rim_tiny_duplicate_is_removed_but_genuine_tiny_graces_remain(self):
        # D-041: F176 sits on the dark rim of hollow H4 (G3) in m137.
        image = self._p10_v2_measure_image(137)
        candidates = shape_candidates(image, normal_filled_peak_min=17.0)
        self.assertFalse(
            any(
                c.get("shape_source") == "tiny_distance_peak"
                and abs(c["cx"] - 345) <= 2
                and abs(c["cy"] - 455) <= 2
                for c in candidates
            )
        )
        # A real tiny filled head (m139 F35) not on a hollow rim survives;
        # two more unobserved rim duplicates (m139 F192, m143 F212) go too.
        m139 = shape_candidates(
            self._p10_v2_measure_image(139), normal_filled_peak_min=17.0
        )
        self.assertTrue(
            any(
                c.get("shape_source") == "tiny_distance_peak"
                and abs(c["cx"] - 144) <= 2
                and abs(c["cy"] - 172) <= 2
                for c in m139
            )
        )
        self.assertFalse(
            any(
                c.get("shape_source") == "tiny_distance_peak"
                and abs(c["cx"] - 352) <= 2
                and abs(c["cy"] - 452) <= 2
                for c in m139
            )
        )
        self.assertFalse(
            any(
                c.get("shape_source") == "tiny_distance_peak"
                and abs(c["cx"] - 345) <= 2
                and abs(c["cy"] - 563) <= 2
                for c in shape_candidates(
                    self._p10_v2_measure_image(143),
                    normal_filled_peak_min=17.0,
                )
            )
        )
        # The two genuine p01 tiny grace heads F7 are away from hollow rims
        # and remain in shape_candidates.
        for measure, x, y in [(9, 336, 50), (11, 315, 107)]:
            p01 = shape_candidates(self._measure_image(measure))
            self.assertTrue(
                any(
                    c.get("shape_source") == "tiny_distance_peak"
                    and abs(c["cx"] - x) <= 2
                    and abs(c["cy"] - y) <= 2
                    for c in p01
                ),
                measure,
            )

    def test_touching_stacked_filled_heads_keep_two_cores(self):
        image = np.full((360, 360), 255, dtype=np.uint8)
        cv2.ellipse(image, (180, 120), (33, 19), 0, 0, 360, 0, -1)
        cv2.ellipse(image, (180, 155), (33, 19), 0, 0, 360, 0, -1)
        candidates = filled_core_candidates_v2(image)
        self.assertEqual(len(candidates), 2)
        self.assertGreaterEqual(abs(candidates[0]["cy"] - candidates[1]["cy"]), 25.0)

    def test_hollow_lens_is_kept_but_irregular_negative_space_is_rejected(self):
        image = np.full((300, 300), 255, dtype=np.uint8)
        cv2.ellipse(image, (150, 150), (20, 15), 0, 0, 360, 0, 5)
        holes = hollow_hole_candidates_v2(image)
        self.assertEqual(len(holes), 1)
        self.assertEqual(holes[0]["shape_source"], "single_white_contour")
        self.assertAlmostEqual(holes[0]["cx"], 150.0, delta=3.0)
        self.assertAlmostEqual(holes[0]["cy"], 150.0, delta=3.0)

        # Printed p01 m12 has a genuine open E5 at about (350,168) and an
        # irregular enclosed gap beside a stem at about (313,167).  The
        # ellipse gate must keep the former and reject the latter.
        m12 = self._measure_image(12)
        near_true = [
            hole
            for hole in hollow_hole_candidates_v2(m12)
            if abs(hole["cx"] - 350) <= 5 and abs(hole["cy"] - 168) <= 5
        ]
        near_gap = [
            hole
            for hole in hollow_hole_candidates_v2(m12)
            if abs(hole["cx"] - 313) <= 5 and abs(hole["cy"] - 167) <= 5
        ]
        self.assertEqual(len(near_true), 1)
        self.assertEqual(near_gap, [])

    def test_vertical_false_core_and_unselected_fake_hole_do_not_survive(self):
        # p01 m7: the stack of high-DT peaks at x~522 is a vertical text/line
        # structure (core only 8 px wide), not a column of filled heads.
        m7 = self._measure_image(7)
        self.assertEqual(
            [c for c in filled_core_candidates_v2(m7) if c["cx"] > 500], []
        )
        # p01 m19: v1 counted the irregular gap at (586,281) as a hollow F4.
        m19 = self._measure_image(19)
        self.assertFalse(
            any(
                abs(hole["cx"] - 586) <= 5 and abs(hole["cy"] - 281) <= 5
                for hole in hollow_hole_candidates_v2(m19)
            )
        )

    def test_small_grace_head_requires_filled_kind_and_is_one_to_one(self):
        m9 = self._measure_image(9)
        tiny = [
            candidate
            for candidate in shape_candidates(m9)
            if candidate["shape_source"] == "tiny_distance_peak"
            and abs(candidate["cx"] - 336) <= 3
            and abs(candidate["cy"] - 50) <= 3
        ]
        self.assertEqual(len(tiny), 1)
        report = {
            "x": 329.6 / m9.shape[1],
            "y": 76.2 / m9.shape[0],
            "accidental": "none",
            "uncertain": False,
            "_view": 1,
        }
        filled_final, _ = measure_shape_first_v2(
            m9,
            [{**report, "kind": "filled"}],
            top=146.0,
            bottom=296.5,
            key_fifths=1,
        )
        self.assertEqual(
            [note["pitch"] for note in filled_final if note.get("pitch")], ["D6"]
        )
        emitted = [
            note
            for note in filled_final
            if not note.get("uncertain") and note.get("pitch")
        ]
        self.assertEqual(len(emitted), 1)
        # The low-confidence tiny channel cannot claim a hollow-kind report.
        hollow_final, _ = measure_shape_first_v2(
            m9,
            [{**report, "kind": "hollow"}],
            top=146.0,
            bottom=296.5,
            key_fifths=1,
        )
        self.assertFalse(
            any(
                note.get("measurement", {}).get("shape_source")
                == "tiny_distance_peak"
                for note in hollow_final
                if note.get("measurement")
            )
        )

    def test_m11_small_a5_core_is_measured_without_inventing_a_duplicate_c6(self):
        """The cached m11 first-segment report is at the small A5 head.

        Its independent thick core is 16 px wide.  Missing that candidate sent
        the report to the far C6 candidate, where multiset scoring still
        counted the resulting duplicate C6 as correct.  Keep both the pixel
        geometry and the measured outcome of the frozen response explicit.
        """
        m11 = self._measure_image(11)
        tiny = [
            candidate
            for candidate in filled_core_candidates_v2(m11)
            if candidate["shape_source"] == "tiny_distance_peak"
        ]
        self.assertEqual(len(tiny), 1)
        self.assertEqual(
            (tiny[0]["cx"], tiny[0]["cy"], tiny[0]["core_w"], tiny[0]["core_h"]),
            (315.0, 107.0, 16, 10),
        )
        responses = (
            ROOT / "docs/quality/evidence/R213/observation-first-p01-off-r3/responses"
        )
        observations = []
        height, width = m11.shape
        for part, (_, _, view_start, view_end) in enumerate(slice_windows(width), 1):
            saved = json.loads((responses / f"m11-s{part:02}.json").read_text())
            for note in parse_model_json(saved["response"]["text"])["notes"]:
                copied = dict(note)
                local_x = float(copied.pop("x"))
                copied["x"] = (view_start + local_x * (view_end - view_start)) / width
                copied["_view"] = part
                observations.append(copied)
        final, _ = measure_shape_first_v2(
            m11, observations, top=146.0, bottom=296.5, key_fifths=KEY_FIFTHS
        )
        automatic = [
            note for note in final if note.get("pitch") and not note.get("uncertain")
        ]
        self.assertEqual([note["pitch"] for note in automatic], ["G5", "G5", "A5", "C6"])
        self.assertEqual(
            [note["candidate_id"] for note in automatic], ["F0", "F1", "F7", "F2"]
        )
        self.assertEqual(automatic[2]["measurement"]["shape_source"], "tiny_distance_peak")

    def test_cached_v2_replay_summary_keeps_both_denominators_and_unique_ids(self):
        evidence = (
            ROOT / "docs/quality/evidence/R213/observation-first-p01-off-r3-v2"
        )
        summary = json.loads((evidence / "summary.json").read_text(encoding="utf-8"))
        self.assertEqual(summary["replayed_response_count"], 51)
        self.assertEqual(summary["network_calls"], 0)
        self.assertEqual(summary["physical_unique_truth_summary"]["exact_matches"], 206)
        self.assertEqual(summary["physical_unique_truth_summary"]["truth"], 219)
        self.assertEqual(summary["xml_truth_summary"]["exact_matches"], 208)
        self.assertEqual(summary["xml_truth_summary"]["truth"], 243)
        evidence_rows = json.loads(
            (evidence / "position-evidence.json").read_text(encoding="utf-8")
        )["predictions"]
        self.assertEqual(len(evidence_rows), 140)
        self.assertEqual(
            len({row["prediction_id"] for row in evidence_rows}), len(evidence_rows)
        )
        self.assertTrue(
            all(row["position_residual_steps"] <= 0.48 for row in evidence_rows)
        )

    def test_local_gapcheck_recovers_four_filled_heads_and_withholds_tight_hollows(self):
        """Round 4a/4b are supplemental views, not edits to frozen inputs."""
        root = ROOT / "docs/quality/evidence/R213"
        r4a = json.loads(
            (root / "observation-first-p01-off-r4/summary.json").read_text(encoding="utf-8")
        )
        r4b = json.loads(
            (root / "observation-first-p01-off-r4b/summary.json").read_text(encoding="utf-8")
        )
        self.assertEqual(r4a["model_observation_calls"], 18)
        self.assertEqual(r4a["physical_unique_truth_summary"]["exact_matches"], 208)
        self.assertEqual(r4a["physical_unique_truth_summary"]["predicted"], 212)
        self.assertEqual(r4b["model_observation_calls"], 27)
        self.assertEqual(r4b["physical_unique_truth_summary"]["exact_matches"], 210)
        self.assertEqual(r4b["physical_unique_truth_summary"]["predicted"], 214)
        self.assertEqual(r4b["physical_unique_truth_summary"]["wrong_automatic_or_extra"], 4)
        self.assertEqual(r4b["xml_truth_summary"]["exact_matches"], 212)
        records = {
            row["measure"]: row
            for row in json.loads(
                (root / "observation-first-p01-off-r4b/prediction.json").read_text()
            )["records"]
        }
        # Four real filled heads missed by the coarse slices were recovered:
        # two in the full-height strips, two in the tight minimal-context zoom.
        self.assertEqual(records[10]["predicted"][0], "D6")
        self.assertEqual(records[14]["predicted"][:1], ["D6"])
        self.assertEqual(records[14]["predicted"][3], "D6")
        self.assertEqual(records[15]["predicted"][2], "B5")
        # Tight minimal-context hollow readings were clef and glyph loops.
        # They stay red and never enter the merged prediction.
        self.assertEqual(records[1]["predicted"].count("G5"), 2)  # true heads only
        self.assertEqual(records[1]["gapcheck_tight_zoom"]["admitted"], [])
        for measure, candidate_ids in ((1, {"H1"}), (6, {"H0"}), (12, {"H1"})):
            self.assertEqual(
                {x["candidate_id"] for x in records[measure]["gapcheck_tight_zoom"]["withheld_by_shape_rule"]},
                candidate_ids,
            )
            for note in records[measure]["notes"]:
                if str(note.get("view", "")).startswith("zoom-"):
                    self.assertIn(note["candidate_id"], {"F0", "F4"})
        auto_ids = [
            (m, n["candidate_id"])
            for m in range(1, 23)
            for n in records[m]["notes"]
            if n.get("pitch") and not n.get("uncertain")
        ]
        self.assertEqual(len(auto_ids), 144)
        self.assertEqual(len(set(auto_ids)), len(auto_ids))


class RecoveredObservationRoundsTest(unittest.TestCase):
    """Regression checks for rounds 5 and 7-12 (frozen p01 evidence)."""

    ROOT_EVIDENCE = ROOT / "docs/quality/evidence/R213"

    @staticmethod
    def _load_prediction(name: str) -> dict:
        return json.loads(
            (ROOT / f"docs/quality/evidence/R213/{name}/prediction.json").read_text(
                encoding="utf-8"
            )
        )

    @staticmethod
    def _summary(name: str) -> dict:
        return json.loads(
            (ROOT / f"docs/quality/evidence/R213/{name}/summary.json").read_text(
                encoding="utf-8"
            )
        )

    def _measure_and_row(self, measure: int) -> tuple[np.ndarray, dict]:
        prediction = self._load_prediction("observation-first-p01-off-r9")
        row = next(r for r in prediction["records"] if r["measure"] == measure)
        system = int(row["system"])
        left, top, right, bottom = map(int, row["source_rect"])
        image = cv2.imread(
            str(
                self.ROOT_EVIDENCE
                / f"runs/p01/preprocess/system-{system:02d}.png"
            ),
            cv2.IMREAD_GRAYSCALE,
        )
        self.assertIsNotNone(image)
        return image[top:bottom, left:right], row

    def test_low_hollow_pair_guard_and_secondary_assignment_recover_m25_d3(self):
        m25, _ = self._measure_and_row(25)
        height, width = m25.shape
        old = [
            c
            for c in hollow_hole_candidates_v2(m25, pair_min_area=190.0)
            if c["cy"] > 430
        ]
        self.assertEqual(old, [])
        widened = [
            c
            for c in hollow_hole_candidates_v2(m25, pair_min_area=180.0)
            if c["cy"] > 430
        ]
        self.assertEqual(len(widened), 1)
        low = widened[0]
        self.assertEqual(low["shape_source"], "paired_white_lobes")
        self.assertEqual((low["w"], low["h"], low["area"]), (35, 27, 183.5))
        self.assertAlmostEqual(low["cx"], 76.05, delta=0.05)
        self.assertAlmostEqual(low["cy"], 573.26, delta=0.05)
        # Exact frozen coarse report for the low head in view 1: its y is far
        # above the true centre.  The old 3.2 dummy cost could not pair them.
        observation = {
            "x": 44.6 / width,
            "y": 0.74,
            "kind": "hollow",
            "accidental": "none",
            "uncertain": False,
            "_view": 1,
        }
        strict, _ = measure_shape_first_v2(
            m25, [observation], top=269.0, bottom=420.5, key_fifths=1,
            pair_min_area=180.0, dummy_cost=3.2,
        )
        self.assertFalse(any(n.get("pitch") == "D3" for n in strict))
        recovered, _ = measure_shape_first_v2(
            m25, [observation], top=269.0, bottom=420.5, key_fifths=1,
            pair_min_area=180.0, dummy_cost=4.0,
        )
        auto = [n for n in recovered if n.get("pitch") and not n.get("uncertain")]
        self.assertEqual(len(auto), 1)
        self.assertEqual(auto[0]["pitch"], "D3")
        self.assertEqual(auto[0]["candidate_id"], "H0")
        self.assertEqual(auto[0]["kind"], "hollow")
        self.assertLess(auto[0]["position_residual"], 0.48)

    def test_candidate_only_wide_hollow_signature_isolates_m11_hollow_chord_heads(self):
        m11, _ = self._measure_and_row(11)
        candidates = shape_candidates(m11, pair_min_area=180.0)
        selected = [
            c for c in candidates if is_candidate_only_wide_hollow(c)
        ]
        self.assertEqual({c["id"] for c in selected}, {"H0", "H1"})
        by_id = {c["id"]: c for c in selected}
        self.assertEqual(by_id["H0"]["shape_source"], "paired_white_lobes")
        self.assertEqual((by_id["H0"]["w"], by_id["H0"]["h"]), (35, 28))
        self.assertEqual(by_id["H0"]["area"], 280.5)
        self.assertEqual(by_id["H1"]["shape_source"], "single_white_contour")
        self.assertEqual((by_id["H1"]["w"], by_id["H1"]["h"]), (35, 26))
        self.assertEqual(by_id["H1"]["area"], 465.5)
        self.assertLessEqual(by_id["H1"]["ellipse_rms"], 0.095)
        # Tall, narrow negative spaces (handwritten zero-like loops) fail.
        false_wide = {
            "kind": "hollow", "shape_source": "single_white_contour",
            "w": 20, "h": 32, "area": 500.0, "ellipse_rms": 0.05,
        }
        self.assertFalse(is_candidate_only_wide_hollow(false_wide))
        # A wide but irregular white space is also not admitted.
        irregular = {
            "kind": "hollow", "shape_source": "single_white_contour",
            "w": 35, "h": 26, "area": 500.0, "ellipse_rms": 0.12,
        }
        self.assertFalse(is_candidate_only_wide_hollow(irregular))

    def test_strong_core_evidence_only_releases_models_own_uncertainty_flag(self):
        base = self._load_prediction("observation-first-p01-off-r9")
        m11 = next(r for r in base["records"] if r["measure"] == 11)
        f3 = next(n for n in m11["notes"] if n.get("candidate_id") == "F3")
        self.assertEqual(f3["pitch"], "C6")
        self.assertFalse(f3["uncertain"])
        self.assertTrue(f3["raw"]["uncertain"])
        self.assertTrue(f3["model_raw_uncertain"])
        self.assertEqual(f3["measurement"]["shape_source"], "normal_distance_peak")
        self.assertTrue(is_strong_pixel_filled_evidence(f3))
        weak = {**f3, "measurement": {**f3["measurement"], "peak_distance": 17.9}}
        self.assertFalse(is_strong_pixel_filled_evidence(weak))
        hollow = {**f3, "kind": "hollow"}
        self.assertFalse(is_strong_pixel_filled_evidence(hollow))
        off_step = {**f3, "position_residual": 0.49}
        self.assertFalse(is_strong_pixel_filled_evidence(off_step))

    def test_specialist_replicates_and_conservative_consensus_are_auditable(self):
        r6 = self._summary("observation-first-p01-off-r6")
        r10 = self._summary("observation-first-p01-off-r10")
        r11 = self._summary("observation-first-p01-off-r11")
        self.assertEqual(r6["physical_unique_truth_summary"]["exact_matches"], 212)
        self.assertEqual(r10["physical_unique_truth_summary"]["exact_matches"], 214)
        self.assertEqual(r11["physical_unique_truth_summary"]["exact_matches"], 206)
        final = self._summary("observation-first-p01-off-r12")
        self.assertEqual(final["network_calls"], 0)
        self.assertEqual(
            {a["measure"] for a in final["admitted_changes"]}, {2, 6}
        )
        admitted = {
            (a["measure"], a["candidate_id"]): a["majority_label"]
            for a in final["admitted_changes"]
        }
        self.assertEqual(
            admitted,
            {
                (2, "H0"): "none",
                (2, "H1"): "none",
                (2, "H2"): "none",
                (6, "H4"): "sharp",
            },
        )
        blocked = next(
            a
            for a in final["all_disagreements"]
            if a["measure"] == 4 and a["candidate_id"] == "H2"
        )
        self.assertEqual(blocked["majority_label"], "flat")
        self.assertEqual(blocked["decision"], "reject_or_unchanged")
        physical = final["physical_unique_truth_summary"]
        self.assertEqual(
            (physical["truth"], physical["predicted"], physical["exact_matches"]),
            (219, 219, 219),
        )
        self.assertEqual(physical["coverage_percent"], 100.0)
        self.assertEqual(physical["automatic_precision_percent"], 100.0)
        self.assertEqual(physical["wrong_automatic_or_extra"], 0)
        self.assertEqual(physical["unmatched_truth"], 0)
        xml = final["xml_truth_summary"]
        self.assertEqual(
            (xml["truth"], xml["predicted"], xml["exact_matches"]), (243, 219, 219)
        )
        self.assertEqual(xml["coverage_percent"], 90.12)
        self.assertEqual(xml["wrong_automatic_or_extra"], 0)
        self.assertEqual(xml["unmatched_truth"], 24)
        prediction = self._load_prediction("observation-first-p01-off-r12")
        rows = {r["measure"]: r for r in prediction["records"]}
        self.assertEqual(
            rows[2]["predicted"], ["G5", "C5", "A3", "D4", "F#5", "C6", "B5"]
        )
        self.assertEqual(
            rows[6]["predicted"], ["F#5", "C5", "A#5", "D5", "D5", "D5"]
        )
        for measure, row in rows.items():
            self.assertEqual(Counter(row["predicted"]), Counter(row["truth_physical"]), measure)


class AdjacentPageProbeTest(unittest.TestCase):
    """Regression checks for the image-only p02/p03 layout and denominators."""

    def test_adjacent_truth_has_24_physical_heads_in_every_measure(self):
        from run_adjacent_probe import event_truth_by_measure, physical_truth_by_measure

        truth = ROOT / "docs/quality/evidence/R213/truth/truth-r213-p02p03.musicxml"
        physical = physical_truth_by_measure(truth)
        events = event_truth_by_measure(truth)
        self.assertEqual(list(physical), list(range(26, 50)))
        self.assertEqual(list(events), list(range(26, 50)))
        self.assertTrue(all(len(v) == 24 for v in physical.values()))
        self.assertTrue(all(len(v) == 30 for v in events.values()))
        self.assertEqual(sum(map(len, physical.values())), 576)
        self.assertEqual(sum(map(len, events.values())), 720)
        # m46 has six heads shared between a 32nd voice and an inner voice;
        # physical dedup counts each printed head once, event view keeps all.
        self.assertEqual(len(physical[46]), 24)
        self.assertEqual(Counter(events[46])["E4"], 2)
        self.assertEqual(Counter(physical[46])["E4"], 1)

    def test_adjacent_layout_is_detected_from_pixels_for_both_pages(self):
        from run_adjacent_probe import detect_beam_groups, detect_interior_barlines, detect_staff_lines

        expected_bars = {
            "p02": [2206, 2172, 2141, 2190, 2155, 2185],
            "p03": [2208, 2269, 2241, 2171, 2202, 2188],
        }
        for page in ("p02", "p03"):
            preprocess = ROOT / f"docs/quality/evidence/R213/runs/{page}/preprocess"
            for system in range(1, 7):
                image = cv2.imread(
                    str(preprocess / f"{page}-system-{system:02d}.png"),
                    cv2.IMREAD_GRAYSCALE,
                )
                self.assertIsNotNone(image)
                _, top, bottom = detect_staff_lines(image)
                self.assertLess(25, top)
                self.assertGreater(bottom, top + 100)
                bars = detect_interior_barlines(image, top, bottom)
                self.assertEqual(len(bars), 1, (page, system, bars))
                self.assertEqual(bars[0]["x"], expected_bars[page][system - 1])
                self.assertLess(top - bars[0]["parts"][0]["lo"], 9)
                self.assertLess(bars[0]["parts"][-1]["hi"] - bottom, 9)
                if (page, system) == ("p03", 3):
                    # The repeat boundary is two close printed bars.
                    self.assertEqual(len(bars[0]["parts"]), 2)

    def test_beam_groups_exclude_volta_brackets_and_split_six_groups(self):
        from run_adjacent_probe import detect_beam_groups, detect_staff_lines
        from run_p01_round2 import beam_top_y

        for page, system, left, right in [
            ("p03", 1, 2208, 4071),
            ("p03", 3, 60, 2241),
            ("p03", 3, 2241, 4071),
            ("p02", 4, 60, 2190),
        ]:
            path = ROOT / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"
            image = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
            _, top, bottom = detect_staff_lines(image)
            step = (bottom - top) / 8.0
            crop_top = max(0, int(np.floor(top - 11 * step - 10)))
            beam_top = beam_top_y(image[:, left:right], top)
            if beam_top is not None:
                crop_top = min(crop_top, max(0, beam_top - 12))
            crop = image[crop_top:, left:right]
            groups = detect_beam_groups(crop, top - crop_top)
            self.assertEqual(len(groups), 6, (page, system, left, groups))
            self.assertTrue(all(g[1] - g[0] <= 450 for g in groups))

    def test_adjacent_replay_and_guarded_consensus_keep_frozen_evidence(self):
        def summary(name):
            return json.loads(
                (ROOT / f"docs/quality/evidence/R213/{name}/summary.json").read_text(
                    encoding="utf-8"
                )
            )

        r1 = summary("observation-first-adjacent-r1")
        r2 = summary("observation-first-adjacent-r2")
        broad = summary("observation-first-adjacent-r3-broad-majority-negative")
        final = summary("observation-first-adjacent-r4-guarded")
        self.assertEqual(r1["physical_unique_truth_summary"]["exact_matches"], 502)
        self.assertEqual(r2["network_calls"], 0)
        self.assertEqual(r2["physical_unique_truth_summary"]["exact_matches"], 536)
        # Broad majority also revoked a correctly read printed sharp and
        # destroyed pitch propagation; it is retained as a negative A/B only.
        self.assertEqual(broad["physical_unique_truth_summary"]["exact_matches"], 523)
        self.assertEqual(final["network_calls"], 0)
        self.assertEqual(final["changed_candidates"], 4)
        self.assertEqual(final["changed_pitches"], 4)
        self.assertEqual(
            {(c["page"], c["measure"], c["candidate_id"]) for c in final["changes"]},
            {("p02", 37, "F22"), ("p03", 42, "F1"), ("p03", 49, "F0"), ("p03", 49, "F1")},
        )
        self.assertTrue(all(c["before"] == "none" and c["after"] == "sharp" for c in final["changes"]))
        physical = final["physical_unique_truth_summary"]
        self.assertEqual(
            (physical["truth"], physical["predicted"], physical["exact_matches"]),
            (576, 556, 540),
        )
        self.assertEqual(physical["coverage_percent"], 93.75)
        self.assertEqual(physical["automatic_precision_percent"], 97.12)
        self.assertEqual(physical["wrong_automatic_or_extra"], 16)
        self.assertEqual(physical["unmatched_truth"], 36)
        self.assertEqual(final["xml_event_truth_summary"]["exact_matches"], 544)
        self.assertEqual(final["xml_event_truth_summary"]["truth"], 720)


    def test_optional_core_centroid_refinement_is_narrow_and_conservative(self):
        from notehead_measure_v2 import refine_normal_core_center

        # Small upward bias on a normal filled core: allowed for pitch centre.
        c = {"kind": "filled", "shape_source": "normal_distance_peak", "cx": 1673.0, "cy": 205.0,
             "core_cx": 1676.49, "core_cy": 202.37}
        cx, cy, used = refine_normal_core_center(c)
        self.assertTrue(used)
        self.assertAlmostEqual(cx, 1676.49)
        self.assertAlmostEqual(cy, 202.37)
        # Large merged-component shift is rejected (the p01 m14 regression).
        c.update(cy=169.0, core_cy=147.15, core_cx=1673.0)
        self.assertEqual(refine_normal_core_center(c), (1673.0, 169.0, False))
        # Downward shifts and hollow candidates keep the original centre.
        c.update(cy=135.0, core_cy=145.0)
        self.assertEqual(refine_normal_core_center(c), (1673.0, 135.0, False))
        c.update(kind="hollow", cy=205.0, core_cy=202.0)
        self.assertEqual(refine_normal_core_center(c), (1673.0, 205.0, False))

    def test_r5_hollow_signature_and_filled_recovery_are_pixel_only(self):
        from run_adjacent_recovery import plausible_single_hollow, recoverable_normal_filled
        from run_adjacent_probe import build_page_layout
        from run_adjacent_recovery import parse_saved_response
        # Genuine compact wide hollow at m29 x80; false digit/staff holes rejected.
        good = {"kind": "hollow", "shape_source": "single_white_contour", "w": 35, "h": 29,
                "area": 501.5, "ellipse_rms": 0.0888}
        narrow = dict(good, w=26, h=26, area=592.0)
        round_hole = dict(good, w=30, h=32, area=875.5, ellipse_rms=0.0916)
        self.assertTrue(plausible_single_hollow(good))
        self.assertFalse(plausible_single_hollow(narrow))
        self.assertFalse(plausible_single_hollow(round_hole))
        self.assertFalse(plausible_single_hollow({"kind": "hollow", "shape_source": "paired_white_lobes", "w": 35, "h": 25, "area": 400}))
        self.assertTrue(recoverable_normal_filled({"kind": "filled", "shape_source": "normal_distance_peak", "peak_distance": 17.39, "core_w": 28, "core_h": 16, "core_area": 247}))
        self.assertFalse(recoverable_normal_filled({"kind": "filled", "shape_source": "tiny_distance_peak", "peak_distance": 11.39, "core_w": 13, "core_h": 12, "core_area": 70}))
        self.assertIsNone(parse_saved_response(ROOT / "no-such-evidence-file.json"))

    def test_r5_recovery_evidence_replays_to_unique_print_closure_only(self):
        import hashlib
        directory = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-r5-audit-recovery"
        summary = json.loads((directory / "summary.json").read_text(encoding="utf-8"))
        self.assertEqual(summary["network_calls_for_replay"], 0)
        self.assertEqual(summary["retained_provider_calls"], 631)
        physical = summary["physical_unique_truth_summary"]
        self.assertEqual((physical["truth"], physical["predicted"], physical["exact_matches"]), (576, 576, 576))
        self.assertEqual(physical["coverage_percent"], 100.0)
        self.assertEqual(physical["automatic_precision_percent"], 100.0)
        self.assertEqual(physical["wrong_automatic_or_extra"], 0)
        self.assertEqual(physical["unmatched_truth"], 0)
        self.assertEqual(len(summary["per_measure"]), 24)
        self.assertTrue(all(r["score_physical"]["exact_matches"] == 24 for r in summary["per_measure"]))
        # Original event-level denominator stays visible: shared heads are not
        # multiplied into extra printed predictions.
        xml = summary["xml_event_truth_summary"]
        self.assertEqual((xml["truth"], xml["predicted"], xml["exact_matches"], xml["unmatched_truth"]), (720, 576, 576, 144))
        self.assertEqual(xml["coverage_percent"], 80.0)
        self.assertEqual(len(summary["pixel_only_admissions"]), 17)
        self.assertEqual({a["candidate_id"] for a in summary["pixel_only_admissions"] if a["kind"] == "hollow_pixel_only"}, {"H0"})
        self.assertEqual({(r["page"], r["measure"], r["candidate_id"]) for r in summary["rejected_hollow_matches"]},
                         {("p02", 34, "H1"), ("p03", 41, "H0")})
        self.assertEqual(len(summary["accepted_label_changes"]), 14)
        by_name = {c["name"]: c for c in summary["accepted_label_changes"]}
        self.assertEqual(by_name["p03-m42-F0"]["after"], "natural")
        self.assertEqual(by_name["p03-m41-F19"]["after"], "natural")
        self.assertEqual(by_name["p02-m26-F2"]["after"], "sharp")
        self.assertEqual(by_name["p03-m40-F0"]["votes"], ["natural", "natural", "sharp"])
        self.assertEqual(by_name["p03-m40-F2"]["votes"], ["none", "flat", "flat"])
        # Every retained response is inside the evidence tree and parses;
        # tight targets have matching image digests.
        targets = json.loads((directory / "tight-targets.json").read_text(encoding="utf-8"))
        self.assertEqual(len(targets), 575)
        for target in targets:
            saved = json.loads((directory / "tight-responses" / f"{target['name']}.json").read_text(encoding="utf-8"))
            self.assertEqual(saved["image_sha256"], hashlib.sha256((directory / target["crop"]).read_bytes()).hexdigest())
        for rel in summary["retained_response_files"]:
            self.assertTrue((directory / rel).exists(), rel)


class NextAdjacentPageProbeTest(unittest.TestCase):
    """p04/p05 use variable bars; no p02/p03 two-measure assumption."""

    def test_next_pages_detect_all_pixel_barlines_and_number_sequentially(self):
        layouts = {page: build_page_layout(page, ROOT) for page in PAGES}
        self.assertEqual([len(layouts[p]["systems"]) for p in PAGES], [6, 6])
        self.assertEqual(
            [[len(system["measures"]) for system in layouts[p]["systems"]] for p in PAGES],
            [[2, 2, 2, 2, 2, 3], [5, 4, 4, 4, 4, 3]],
        )
        self.assertEqual([layouts[p]["measure_count"] for p in PAGES], [13, 24])
        entries = numbered_measures(layouts)
        self.assertEqual(len(entries), 37)
        self.assertEqual([entries[0]["measure"], entries[-1]["measure"]], [FIRST_MEASURE, 86])
        self.assertEqual([e["measure"] for e in entries if e["page"] == "p04"][-1], 62)
        self.assertEqual([e["measure"] for e in entries if e["page"] == "p05"][0], 63)

    def test_d038_false_stem_barlines_are_rejected_without_losing_true_bars(self):
        from run_adjacent_probe import detect_interior_barlines, detect_staff_lines

        expected = {
            "p06": [[3765], [1222, 1944], [2151], [2218], [2152], [2229]],
            "p07": [[2233], [2268], [2169], [2205], [2219], [2194]],
            "p08": [[2178], [2232], [2163], [2198], [2161], [2155]],
            "p09": [[2213], [2112], [2206], [2185], [2163], [2176]],
            "p10": [[2170], [1989], [2188], [2189], [2189], [3401]],
        }
        for page, per_system in expected.items():
            for system, wanted in enumerate(per_system, start=1):
                path = (
                    ROOT
                    / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"
                )
                image = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
                self.assertIsNotNone(image)
                _, top, bottom = detect_staff_lines(image)
                bars = detect_interior_barlines(image, top, bottom)
                self.assertEqual([b["x"] for b in bars], wanted, (page, system))
        # The three D-038 regressions are stems attached to filled noteheads,
        # not the neighbouring true barlines.
        for page, system, false_x in [
            ("p07", 2, 2886),
            ("p08", 3, 3505),
            ("p09", 1, 2804),
        ]:
            path = (
                ROOT
                / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"
            )
            image = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
            _, top, bottom = detect_staff_lines(image)
            xs = [b["x"] for b in detect_interior_barlines(image, top, bottom)]
            self.assertNotIn(false_x, xs, (page, system))

    def test_r3_pixel_recovery_is_zero_call_and_rejects_wide_flat_beam_cores(self):
        directory = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r3-guarded-recovery"
        summary = json.loads((directory / "summary.json").read_text(encoding="utf-8"))
        self.assertEqual(summary["network_calls_for_replay"], 0)
        self.assertEqual(summary["stage_totals"]["base_automatic"], 447)
        self.assertEqual(summary["final_automatic"], 477)
        self.assertEqual(summary["admissions_by_page"], {"p04": 23, "p05": 7})
        self.assertEqual(summary["rejected_hollow_matches"], [])
        self.assertEqual(
            {(x["page"], x["measure"], x["candidate_id"]) for x in summary["rejected_wide_flat_beam_candidates"]},
            {("p05", 77, "F0"), ("p05", 77, "F1")},
        )
        self.assertEqual(len(summary["per_measure"]), 37)
        self.assertTrue(all(len(r["predicted"]) == r["automatic"] for r in summary["per_measure"]))

    def test_r4_strong_core_release_is_narrow_and_replayable(self):
        directory = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r4-strong-core-release"
        summary = json.loads((directory / "summary.json").read_text(encoding="utf-8"))
        self.assertEqual(summary["network_calls_for_replay"], 0)
        self.assertEqual(summary["resolved_count"], 6)
        self.assertEqual(summary["final_automatic"], 483)
        self.assertEqual(
            {(x["page"], x["measure"], x["candidate_id"], x["pitch"]) for x in summary["resolved"]},
            {
                ("p04", 54, "F20", "A#5"),
                ("p04", 60, "F12", "C5"),
                ("p04", 61, "F9", "D4"),
                ("p04", 61, "F7", "D4"),
                ("p04", 61, "F4", "D4"),
                ("p04", 61, "F10", "D4"),
            },
        )
        self.assertTrue(all(x["model_raw_uncertain"] for x in summary["resolved"]))

    def test_p04p05_print_overlay_and_final_r5_score_are_closed(self):
        truth_dir = ROOT / "docs/quality/evidence/R213/truth-dispute-p04p05"
        overlay = json.loads((truth_dir / "print-literal-p04p05.json").read_text(encoding="utf-8"))
        self.assertEqual(
            overlay["counts"],
            {"p04_physical": 304, "p05_physical": 191, "physical_total": 495, "event_total": 500},
        )
        self.assertEqual(sum(len(v) for k, v in overlay["physical_by_measure"].items() if int(k) <= 62), 304)
        self.assertEqual(sum(len(v) for k, v in overlay["physical_by_measure"].items() if int(k) >= 63), 191)
        self.assertEqual(
            set(overlay["root_reconciliation_p05"]),
            {"70", "72", "78", "80", "84", "85", "86"},
        )
        directory = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r5-paired-hollow-guard"
        scorecard = json.loads((directory / "scorecard.json").read_text(encoding="utf-8"))
        physical = scorecard["physical_unique_truth_summary"]
        self.assertEqual(
            (physical["truth"], physical["predicted"], physical["exact_matches"]),
            (495, 482, 475),
        )
        self.assertEqual(
            (
                physical["wrong_automatic_or_extra"],
                physical["unmatched_truth"],
                physical["coverage_percent"],
                physical["automatic_precision_percent"],
            ),
            (7, 20, 95.96, 98.55),
        )
        self.assertEqual(
            (
                scorecard["by_page"]["p04"]["physical_unique"]["exact_matches"],
                scorecard["by_page"]["p04"]["physical_unique"]["truth"],
                scorecard["by_page"]["p05"]["physical_unique"]["exact_matches"],
                scorecard["by_page"]["p05"]["physical_unique"]["truth"],
            ),
            (297, 304, 178, 191),
        )
        xml = scorecard["xml_event_truth_summary"]
        self.assertEqual((xml["truth"], xml["exact_matches"], xml["coverage_percent"]), (500, 475, 95.0))

    def test_p04p05_r6_stack_tiny_geometry_is_narrow_and_replayable(self):
        directory = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r6-stack-tiny-recovery"
        summary = json.loads((directory / "summary.json").read_text(encoding="utf-8"))
        self.assertEqual(summary["network_calls"], 0)
        self.assertFalse(summary["truth_used"])
        self.assertEqual(summary["final_automatic"], 494)
        self.assertEqual(
            summary["counts"],
            {
                "stack_admissions": 6,
                "tiny_admissions": 6,
                "tiny_held": 1,
                "relaxed_wide_hollow_admissions": 1,
                "same_pitch_duplicates_dropped": 1,
            },
        )
        self.assertEqual(
            {
                (x["page"], x["measure"], x["candidate_id"], x["pitch"])
                for x in summary["stack_admissions"]
            },
            {
                ("p04", 61, "S0", "G5"),
                ("p05", 66, "S0", "B5"),
                ("p05", 67, "S0", "G5"),
                ("p05", 81, "S0", "C6"),
                ("p05", 81, "S1", "C6"),
                ("p05", 81, "S2", "C6"),
            },
        )
        self.assertEqual(
            {
                (x["page"], x["measure"], x["candidate_id"], x["pitch"])
                for x in summary["tiny_admissions"]
            },
            {
                ("p05", 67, "T0", "G5"),
                ("p05", 67, "T1", "D5"),
                ("p05", 68, "T0", "B4"),
                ("p05", 69, "T0", "E5"),
                ("p05", 73, "T0", "B4"),
                ("p05", 75, "T0", "F#5"),
            },
        )
        self.assertEqual(
            {
                (x["page"], x["measure"], x["candidate_id"], x["pitch"])
                for x in summary["relaxed_wide_hollow_admissions"]
            },
            {("p05", 63, "W0", "F#6")},
        )
        # The p05 m76 tiny candidate has a non-none wide-slice accidental;
        # hold the whole candidate until a dedicated crop confirms the glyph,
        # instead of admitting a guessed pitch or silently dropping it.
        self.assertEqual(
            {
                (x["page"], x["measure"], x["candidate_id"], x["raw_accidental"])
                for x in summary["tiny_held_for_accidental_confirmation"]
            },
            {("p05", 76, "T0", "natural")},
        )
        self.assertEqual(
            {
                (x["page"], x["measure"], x["dropped_candidate_id"], x["kept_candidate_id"])
                for x in summary["same_pitch_duplicate_rejections"]
            },
            {("p05", 66, "F3", "F4")},
        )
        scorecard = json.loads((directory / "scorecard.json").read_text(encoding="utf-8"))
        physical = scorecard["physical_unique_truth_summary"]
        self.assertEqual(
            (
                physical["truth"],
                physical["predicted"],
                physical["exact_matches"],
                physical["wrong_automatic_or_extra"],
                physical["unmatched_truth"],
                physical["coverage_percent"],
                physical["automatic_precision_percent"],
            ),
            (495, 494, 487, 7, 8, 98.38, 98.58),
        )
        self.assertEqual(
            (
                scorecard["by_page"]["p04"]["physical_unique"]["exact_matches"],
                scorecard["by_page"]["p04"]["physical_unique"]["truth"],
                scorecard["by_page"]["p05"]["physical_unique"]["exact_matches"],
                scorecard["by_page"]["p05"]["physical_unique"]["truth"],
            ),
            (298, 304, 189, 191),
        )
        xml = scorecard["xml_event_truth_summary"]
        self.assertEqual(
            (xml["truth"], xml["predicted"], xml["exact_matches"], xml["unmatched_truth"]),
            (500, 494, 487, 13),
        )
        self.assertEqual(
            [
                (row["page"], row["measure"])
                for row in scorecard["per_measure"]
                if row["score_physical"]["exact_matches"] != row["score_physical"]["truth"]
            ],
            [("p04", 60), ("p05", 63), ("p05", 76)],
        )

    def test_r7_targeted_recheck_is_evidence_only_and_does_not_override_r6(self):
        directory = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r7-targeted-accidental-stack-audit"
        targets = json.loads((directory / "targets.json").read_text(encoding="utf-8"))
        self.assertEqual(len(targets), 15)
        self.assertEqual(sum(1 for t in targets if t["measure"] == 60), 12)
        self.assertEqual(
            {(t["page"], t["measure"], t["candidate_id"]) for t in targets if t["measure"] != 60},
            {
                ("p05", 63, "H4"),
                ("p05", 76, "T0"),
                ("p05", 81, "H1"),
            },
        )
        # Every cached primary response is inside evidence and records the
        # exact crop digest.  The contradictory follow-ups are retained; no
        # vote is strong enough to rewrite a prediction in this stage.
        for target in targets:
            crop = directory / "crops" / f"{target['name']}.png"
            response = json.loads(
                (directory / "responses" / f"{target['name']}.json").read_text(encoding="utf-8")
            )
            import hashlib

            self.assertEqual(
                response["image_sha256"], hashlib.sha256(crop.read_bytes()).hexdigest()
            )
        refined = json.loads(
            (directory / "refined" / "p05-m81-H1.json").read_text(encoding="utf-8")
        )
        self.assertIn("not_notehead", refined["response"]["text"])
        thinking = json.loads(
            (directory / "thinking4096" / "p05-m81-H1.json").read_text(encoding="utf-8")
        )
        self.assertIn("hollow", thinking["text"])
        # The applied prediction remains the conservative r6 artifact.
        r6 = json.loads(
            (
                ROOT
                / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r6-stack-tiny-recovery/summary.json"
            ).read_text(encoding="utf-8")
        )
        self.assertEqual(r6["final_automatic"], 494)
        self.assertEqual(r6["tiny_held_for_accidental_confirmation"][0]["measure"], 76)

    def test_r8_whole_chord_context_reads_are_retained_and_not_final(self):
        directory = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r8-contextual-chord-accidentals"
        summary = json.loads((directory / "summary.json").read_text(encoding="utf-8"))
        self.assertFalse(summary["truth_used"])
        self.assertEqual(
            (
                summary["retained_calls"],
                summary["calls_made_for_this_evidence"],
                len(summary["targets"]),
            ),
            (15, 15, 5),
        )
        self.assertEqual(summary["admitted_chords"], 4)
        votes = {v["name"]: v for v in summary["votes"]}
        self.assertTrue(votes["p04-m60-c1"]["admitted"])
        self.assertFalse(votes["p04-m60-c2"]["admitted"])
        self.assertEqual(
            votes["p04-m60-c2"]["majority"],
            {"top": "flat", "middle": "none", "bottom": "flat"},
        )
        self.assertEqual(
            votes["p05-m63-c1"]["admitted_labels"],
            {"1": "none", "2": "none", "3": "none", "4": "none"},
        )
        for target in summary["targets"]:
            for repeat in (1, 2, 3):
                path = directory / "responses" / f"{target['name']}-r{repeat}.json"
                self.assertTrue(path.exists(), path)
        score = json.loads((directory / "scorecard.json").read_text(encoding="utf-8"))
        physical = score["physical_unique_truth_summary"]
        self.assertEqual(
            (
                physical["predicted"],
                physical["exact_matches"],
                physical["coverage_percent"],
                physical["automatic_precision_percent"],
            ),
            (494, 490, 98.99, 99.19),
        )
        self.assertEqual(
            (
                score["by_page"]["p04"]["physical_unique"]["exact_matches"],
                score["by_page"]["p05"]["physical_unique"]["exact_matches"],
            ),
            (300, 190),
        )

    def test_r9_glyph_inventory_is_raw_evidence_but_association_is_not_final(self):
        directory = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r9-glyph-inventory-association"
        summary = json.loads((directory / "summary.json").read_text(encoding="utf-8"))
        self.assertFalse(summary["truth_used"])
        self.assertEqual(
            (
                summary["retained_calls"],
                summary["calls_made_for_this_evidence"],
                len(summary["targets"]),
            ),
            (12, 12, 4),
        )
        self.assertEqual(summary["final_automatic"], 494)
        votes = {v["name"]: v for v in summary["votes"]}
        # The model's glyph classes are useful; these repeated observations of
        # the chord-4 top glyph as natural are preserved for D-036.
        for repeat in range(3):
            glyphs = votes["p04-m60-c4"]["parsed_glyphs"][repeat]
            self.assertEqual(len(glyphs), 3)
            self.assertTrue(
                any(
                    g["glyph"] == "natural"
                    and abs(g["x"] - 0.42) < 0.01
                    and abs(g["y"] - 0.33) < 0.01
                    for g in glyphs
                )
            )
        # The intermediate naive association was wrong for chord 1 because
        # it counted the system key signature; it is not carried into r10.
        self.assertEqual(
            votes["p04-m60-c1"]["admitted_labels"],
            {"top": "none", "middle": "sharp", "bottom": "none"},
        )
        score = json.loads((directory / "scorecard.json").read_text(encoding="utf-8"))
        self.assertEqual(score["physical_unique_truth_summary"]["exact_matches"], 490)

    def test_r10_pixel_anchored_association_is_final_for_m60_and_m63(self):
        root = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r10-pixel-anchored-glyph-association"
        summary = json.loads((root / "summary.json").read_text(encoding="utf-8"))
        self.assertFalse(summary["truth_used"])
        self.assertEqual(
            (summary["new_network_calls"], summary["network_calls_for_replay"], summary["admitted_chords"]),
            (0, 0, 3),
        )
        self.assertEqual(summary["final_automatic"], 495)
        self.assertEqual(
            {v["name"]: v["admitted_labels"] for v in summary["votes"]},
            {
                "p04-m60-c2": {"top": "flat", "middle": "natural", "bottom": "flat"},
                "p04-m60-c3": {"top": "flat", "middle": "none", "bottom": "flat"},
                "p04-m60-c4": {"top": "natural", "middle": "sharp", "bottom": "natural"},
            },
        )
        prediction = json.loads((root / "prediction.json").read_text(encoding="utf-8"))
        records = {(r["page"], int(r["measure"])): r for r in prediction["records"]}
        m60 = records[("p04", 60)]
        self.assertEqual(
            Counter(m60["predicted"]),
            Counter(
                ["C5", "F#5", "A5", "Cb5", "F5", "Ab5", "Db5", "G5", "Bb5", "C5", "F#5", "A5"]
                + ["D4"] * 12
            ),
        )
        f23 = next(n for n in m60["notes"] if n.get("candidate_id") == "F23")
        self.assertFalse(f23["uncertain"])
        self.assertEqual(f23["pitch"], "Ab5")
        self.assertIn("r10_contextual_uncertainty_release", f23)
        self.assertEqual(
            records[("p05", 63)]["predicted"],
            ["F#6", "C6", "D5", "F#5"],
        )
        self.assertEqual(
            records[("p05", 76)]["predicted"],
            ["E5", "F#5", "C#6", "C#6", "F#5", "C#6", "F#5"],
        )
        # Directly exercise the pixel bbox/anchor path on the intermediate r9
        # responses: c3's two flats must anchor to top and bottom, not middle.
        r9 = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r9-glyph-inventory-association"
        r9s = json.loads((r9 / "summary.json").read_text(encoding="utf-8"))
        target = next(t for t in r9s["targets"] if t["name"] == "p04-m60-c3")
        vote = next(v for v in r9s["votes"] if v["name"] == "p04-m60-c3")
        image = cv2.imread(str(r9 / "crops" / "p04-m60-c3-chord.png"), cv2.IMREAD_GRAYSCALE)
        association = _associate_read(image, _components(image), vote["parsed_glyphs"][0], target)
        self.assertTrue(association["ok"])
        self.assertEqual(association["labels"], {"top": "flat", "middle": "none", "bottom": "flat"})
        # Frozen overlay was not edited: its one m60 mismatch stays visible.
        overlay = json.loads(
            (ROOT / "docs/quality/evidence/R213/truth-dispute-p04p05/print-literal-p04p05.json").read_text(
                encoding="utf-8"
            )
        )
        self.assertEqual(overlay["physical_by_measure"]["60"].count("Ab5"), 2)
        self.assertEqual(overlay["physical_by_measure"]["60"].count("A5"), 1)
        score = json.loads((root / "scorecard.json").read_text(encoding="utf-8"))
        physical = score["physical_unique_truth_summary"]
        self.assertEqual(
            (
                physical["truth"],
                physical["predicted"],
                physical["exact_matches"],
                physical["coverage_percent"],
                physical["automatic_precision_percent"],
            ),
            (495, 495, 493, 99.6, 99.6),
        )
        self.assertEqual(
            (
                score["by_page"]["p04"]["physical_unique"]["exact_matches"],
                score["by_page"]["p05"]["physical_unique"]["exact_matches"],
            ),
            (303, 190),
        )
        residual = [
            (r["page"], r["measure"])
            for r in score["per_measure"]
            if r["score_physical"]["exact_matches"] != r["score_physical"]["truth"]
            or r["score_physical"]["predicted"] != r["score_physical"]["truth"]
        ]
        self.assertEqual(residual, [("p04", 60), ("p05", 76), ("p05", 81)])
        xml = score["xml_event_truth_summary"]
        self.assertEqual((xml["truth"], xml["predicted"], xml["exact_matches"]), (500, 495, 493))

    def test_r11_context_pass_is_negative_and_partial_only(self):
        directory = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r11-residual-context-evidence"
        summary = json.loads((directory / "summary.json").read_text(encoding="utf-8"))
        self.assertFalse(summary["truth_used"])
        self.assertEqual(summary["response_files_retained"], 6)
        self.assertEqual(summary["changes"], [])
        self.assertEqual(summary["final_automatic"], 495)
        votes = {vote["name"]: vote for vote in summary["votes"]}
        m76 = votes["p05-m76-small-notehead"]
        self.assertFalse(m76["admitted"])
        self.assertFalse(any(m76["accepted_per_read"]))
        self.assertEqual([item["accidental"] for item in m76["matched_small_head_per_read"]], ["natural"] * 3)
        m81 = votes["p05-m81-low-white-contours"]
        self.assertFalse(m81["admitted"])
        self.assertEqual(m81["target_class_per_read"], ["handwritten_fingering"] * 3)
        self.assertEqual(
            m81["control_class_per_read"],
            ["printed_hollow_notehead", "printed_hollow_notehead", "handwritten_fingering"],
        )
        prediction = json.loads((directory / "prediction.json").read_text(encoding="utf-8"))
        rows = {(row["page"], int(row["measure"])): row for row in prediction["records"]}
        # Neither strict predeclared admission fired, so this intermediate
        # round may not silently alter the two residual measures.
        self.assertEqual(
            rows[("p05", 76)]["predicted"],
            ["E5", "F#5", "C#6", "C#6", "F#5", "C#6", "F#5"],
        )
        self.assertTrue(
            next(item for item in rows[("p05", 81)]["notes"] if item.get("candidate_id") == "H1")["uncertain"]
            is False
        )

    def test_r12_shape_adjudication_adds_natural_t0_and_rejects_h1(self):
        directory = ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r12-residual-adjudication"
        summary = json.loads((directory / "summary.json").read_text(encoding="utf-8"))
        self.assertFalse(summary["truth_used"])
        self.assertEqual(summary["response_files_retained"], 6)
        self.assertEqual(summary["final_automatic"], 495)
        votes = {vote["name"]: vote for vote in summary["votes"]}
        shape = votes["p05-m76-accidental-shape"]
        self.assertTrue(shape["admitted"])
        self.assertEqual(shape["admitted_glyph"], "natural")
        self.assertEqual(shape["glyphs_per_read"], ["natural"] * 3)
        h1 = votes["p05-m81-h1-class"]
        self.assertTrue(h1["admitted_as_not_notehead"])
        self.assertEqual(h1["target_class_per_read"], ["handwritten_fingering"] * 3)

        prediction = json.loads((directory / "prediction.json").read_text(encoding="utf-8"))
        rows = {(row["page"], int(row["measure"])): row for row in prediction["records"]}
        m76 = rows[("p05", 76)]
        self.assertEqual(
            m76["predicted"],
            ["C5", "E5", "F#5", "C#6", "C#6", "F#5", "C#6", "F#5"],
        )
        t0 = next(item for item in m76["notes"] if item.get("candidate_id") == "T0")
        self.assertEqual((t0["kind"], t0["accidental"], t0["pitch"]), ("filled", "natural", "C5"))
        self.assertEqual(t0["staff_position"], 3)
        self.assertFalse(t0["uncertain"])

        m81 = rows[("p05", 81)]
        self.assertEqual(
            m81["predicted"],
            ["D3", "F#5", "C6", "D6", "F#5", "C6", "D6", "F#5", "C6", "D6"],
        )
        rejected = next(item for item in m81["notes"] if item.get("candidate_id") == "H1")
        self.assertTrue(rejected["uncertain"])
        self.assertEqual(rejected["reason"], "r11_contextual_handwritten_fingering_not_notehead")

        score = json.loads((directory / "scorecard.json").read_text(encoding="utf-8"))
        physical = score["physical_unique_truth_summary"]
        self.assertEqual(
            (
                physical["truth"],
                physical["predicted"],
                physical["exact_matches"],
                physical["wrong_automatic_or_extra"],
                physical["unmatched_truth"],
            ),
            (495, 495, 493, 2, 2),
        )
        self.assertEqual(
            (
                score["by_page"]["p04"]["physical_unique"]["exact_matches"],
                score["by_page"]["p05"]["physical_unique"]["exact_matches"],
            ),
            (303, 190),
        )
        residual = [
            (r["page"], r["measure"])
            for r in score["per_measure"]
            if r["score_physical"]["exact_matches"] != r["score_physical"]["truth"]
            or r["score_physical"]["predicted"] != r["score_physical"]["truth"]
        ]
        # After r12 the only visible differences are the two frozen-truth
        # disputes: D-036 (p04 m60 A5 vs Ab5) and D-037 (p05 m76 C5 vs C#5).
        self.assertEqual(residual, [("p04", 60), ("p05", 76)])
        overlay = json.loads(
            (ROOT / "docs/quality/evidence/R213/truth-dispute-p04p05/print-literal-p04p05.json").read_text(
                encoding="utf-8"
            )
        )
        self.assertIn("C#5", overlay["physical_by_measure"]["76"])
        self.assertNotIn("C5", overlay["physical_by_measure"]["76"])

    def test_p06p07_layout_courtesy_bar_and_system_key_replay(self):
        layouts = {
            page: json.loads(
                (ROOT / f"docs/quality/evidence/R213/runs/{page}/autolayout.json").read_text(
                    encoding="utf-8"
                )
            )
            for page in ("p06", "p07")
        }
        self.assertEqual(layouts["p06"]["measure_count"], 12)
        self.assertEqual(layouts["p07"]["measure_count"], 12)
        excluded = layouts["p06"]["systems"][0]["excluded_trailing_barlines"]
        self.assertEqual(len(excluded), 1)
        self.assertEqual(excluded[0]["x"], 3765)
        entries = numbered_measures(layouts, pages=("p06", "p07"), first_measure=87)
        self.assertEqual([entry["measure"] for entry in entries], list(range(87, 111)))
        self.assertEqual(
            next(entry["measure"] for entry in entries if entry["page"] == "p07"),
            99,
        )

        base = ROOT / "docs/quality/evidence/R213"
        r1 = json.loads(
            (base / "observation-first-adjacent-p06p07-r1/prediction.json").read_text(
                encoding="utf-8"
            )
        )
        r10 = json.loads(
            (base / "observation-first-adjacent-p06p07-r10-paired-hollow-guard/prediction.json").read_text(
                encoding="utf-8"
            )
        )
        old_m90 = next(row for row in r1["records"] if row["measure"] == 90)
        new_m90 = next(row for row in r10["records"] if row["measure"] == 90)
        # The original probe hardcoded the opening G-major key; the printed
        # key changes to two flats at p06 system 2.  The zero-call replay uses
        # the frozen r1 responses and changes only pitch interpretation.
        self.assertIn("B4", old_m90["predicted"])
        self.assertIn("E5", old_m90["predicted"])
        self.assertNotIn("Bb4", old_m90["predicted"])
        self.assertEqual(new_m90["key_fifths"], -2)
        self.assertIn("Bb4", new_m90["predicted"])
        self.assertIn("Eb5", new_m90["predicted"])
        self.assertEqual(sum(len(row["predicted"]) for row in r10["records"]), 543)
        self.assertEqual(
            [row["predicted"] for row in r10["records"] if row["measure"] == 90][0][:10],
            ["G3", "D5", "D5", "D5", "D4", "D5", "D5", "D5", "Bb4", "Eb5"],
        )


class NextAdjacentResidualRecoveryTest(unittest.TestCase):
    def _read(self, relative: str):
        return json.loads((ROOT / relative).read_text(encoding="utf-8"))

    def test_print_literal_arbitration_and_root_corrections(self):
        overlay = self._read(
            "docs/quality/evidence/R213/truth-dispute-p06p07/print-literal-p06p07.json"
        )
        physical = overlay["physical_by_measure"]
        self.assertEqual(sorted(map(int, physical)), list(range(87, 111)))
        self.assertEqual(sum(map(len, physical.values())), 547)
        self.assertEqual(sum(len(physical[str(i)]) for i in range(87, 99)), 259)
        self.assertEqual(sum(len(physical[str(i)]) for i in range(99, 111)), 288)
        self.assertNotIn("111", physical)
        # Two p06 arbiter first-read disagreements were resolved by pixel
        # geometry and key signature; raw arbiter JSON stays untouched.
        self.assertEqual(physical["97"][0], "Bb3")
        self.assertNotIn("C4", physical["97"])
        self.assertEqual(physical["98"][0], "Eb4")
        self.assertNotIn("E4", physical["98"])

    def test_r10_physical_reindex_merges_false_p07_split_only(self):
        from run_adjacent_next_residual_recovery import physical_records

        base = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p06p07-r10-paired-hollow-guard/prediction.json"
        )
        rows = physical_records(base)
        p07 = [row for row in rows if row["page"] == "p07"]
        self.assertEqual([row["measure"] for row in p07], list(range(99, 111)))
        self.assertEqual(sum(len(row["predicted"]) for row in rows), 543)
        merged = next(row for row in p07 if row["measure"] == 102)
        old = {
            row["measure"]: row
            for row in base["records"]
            if row["page"] == "p07"
        }
        self.assertEqual(
            merged["predicted"], old[102]["predicted"] + old[103]["predicted"]
        )
        self.assertEqual(merged["source_measures_r10"], [102, 103])
        self.assertEqual(
            next(row for row in p07 if row["measure"] == 110)["predicted"],
            old[111]["predicted"],
        )

    def test_targeted_recovery_has_three_votes_and_only_seven_changes(self):
        from run_adjacent_next_residual_recovery import physical_records

        base = physical_records(
            self._read(
                "docs/quality/evidence/R213/observation-first-adjacent-p06p07-r10-paired-hollow-guard/prediction.json"
            )
        )
        out = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p06p07-r11-residual-recovery/prediction.json"
        )
        summary = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p06p07-r11-residual-recovery/summary.json"
        )
        self.assertEqual(summary["network_calls"], 21)
        self.assertEqual(summary["final_automatic"], 547)
        self.assertEqual(len(summary["changes"]), 7)
        self.assertEqual(len(summary["votes"]), 7)
        for vote in summary["votes"]:
            self.assertTrue(vote["admitted"])
            self.assertEqual(len(vote["labels_per_read"]), 3)
            self.assertEqual(len(set(vote["labels_per_read"])), 1)
        changed = {(c["page"], c["measure"]) for c in summary["changes"]}
        self.assertEqual(
            changed, {("p06", 95), ("p07", 100), ("p07", 101), ("p07", 104), ("p07", 105), ("p07", 106)}
        )
        before = {(r["page"], int(r["measure"])): r["predicted"] for r in base}
        after = {(r["page"], int(r["measure"])): r["predicted"] for r in out["records"]}
        self.assertEqual(set(before), set(after))
        for key in before:
            if key not in changed:
                self.assertEqual(before[key], after[key], key)
        self.assertEqual(sum(map(len, after.values())), 547)
        self.assertIn("G3", after[("p06", 95)])
        self.assertEqual(after[("p06", 95)].count("Bb4"), 2)
        self.assertEqual(after[("p07", 100)].count("Eb4"), 1)
        self.assertEqual(after[("p07", 101)].count("E5"), 2)
        self.assertEqual(after[("p07", 104)].count("E5"), 2)
        self.assertEqual(after[("p07", 105)].count("F#5"), 2)
        self.assertEqual(after[("p07", 106)].count("D3"), 1)
        score = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p06p07-r11-residual-recovery/scorecard.json"
        )
        physical = score["physical_unique_truth_summary"]
        self.assertEqual(
            (
                physical["truth"], physical["predicted"], physical["exact_matches"],
                physical["wrong_automatic_or_extra"], physical["unmatched_truth"],
            ),
            (547, 547, 547, 0, 0),
        )


class NextAdjacentP08P09TruthReindexTest(unittest.TestCase):
    def _read(self, relative: str):
        return json.loads((ROOT / relative).read_text(encoding="utf-8"))

    def test_independent_truth_has_24_per_measure_and_576_total(self):
        overlay = self._read(
            "docs/quality/evidence/R213/truth-dispute-p08p09/print-literal-p08p09.json"
        )
        physical = overlay["physical_by_measure"]
        self.assertEqual(sorted(map(int, physical)), list(range(111, 135)))
        self.assertEqual(sum(map(len, physical.values())), 576)
        self.assertEqual([len(physical[str(i)]) for i in range(111, 123)], [24] * 12)
        self.assertEqual([len(physical[str(i)]) for i in range(123, 135)], [24] * 12)
        self.assertNotIn("135", physical)
        self.assertNotIn("136", physical)

    def test_key_aware_replay_and_false_split_remap(self):
        r1 = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p08p09-r1/prediction.json"
        )
        r2 = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p08p09-r2-key-aware-replay/prediction.json"
        )
        self.assertEqual(len(r1["records"]), 26)
        self.assertEqual(len(r2["records"]), 26)
        self.assertEqual(sum(len(r["predicted"]) for r in r2["records"]), 549)
        by = {(r["page"], int(r["measure"])): r for r in r2["records"]}
        # p08 system3 starts with two flats; printed natural/sharp changes
        # make m116 onward one sharp.  Old116+117 are both inside m116.
        self.assertEqual(by[("p08", 115)]["key_fifths"], -2)
        self.assertEqual(by[("p08", 116)]["key_fifths"], 1)
        self.assertEqual(by[("p08", 117)]["key_fifths"], 1)
        self.assertTrue(all(by[("p09", m)]["key_fifths"] == 1 for m in range(124, 137)))
        reindexed = self._read(
            "docs/quality/evidence/R213/truth-dispute-p08p09/prediction-physical-measures.json"
        )
        self.assertEqual(reindexed["predicted_total"], 549)
        self.assertEqual(
            [(r["page"], r["measure"]) for r in reindexed["records"]],
            [("p08", m) for m in range(111, 123)]
            + [("p09", m) for m in range(123, 135)],
        )
        rows = {(r["page"], r["measure"]): r for r in reindexed["records"]}
        self.assertEqual(
            rows[("p08", 116)]["predicted"],
            by[("p08", 116)]["predicted"] + by[("p08", 117)]["predicted"],
        )
        self.assertEqual(
            rows[("p09", 124)]["predicted"],
            by[("p09", 125)]["predicted"] + by[("p09", 126)]["predicted"],
        )
        score = self._read(
            "docs/quality/evidence/R213/truth-dispute-p08p09/scorecard.json"
        )
        p = score["physical_unique_truth_summary"]
        self.assertEqual(
            (p["truth"], p["predicted"], p["exact_matches"], p["wrong_automatic_or_extra"], p["unmatched_truth"]),
            (576, 549, 525, 24, 51),
        )
        self.assertEqual(score["by_page"]["p08"]["physical_unique"]["exact_matches"], 253)
        self.assertEqual(score["by_page"]["p09"]["physical_unique"]["exact_matches"], 272)

    def test_p08p09_r3_targeted_recovery_is_vote_gated_and_replayable(self):
        r2 = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p08p09-r2-key-aware-replay/prediction.json"
        )
        r3 = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p08p09-r3-residual-recovery/prediction.json"
        )
        summary = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p08p09-r3-residual-recovery/summary.json"
        )
        self.assertEqual(summary["targets_count"], 37)
        self.assertEqual(summary["network_calls"], 111)
        self.assertEqual(summary["final_automatic"], 573)
        self.assertEqual(len(summary["changes"]), 29)
        admitted = [v for v in summary["votes"] if v["admitted"]]
        rejected = [v for v in summary["votes"] if not v["admitted"]]
        self.assertEqual(len(admitted), 29)
        self.assertEqual(len(rejected), 8)
        for vote in admitted:
            self.assertEqual(len(vote["labels_per_read"]), 3)
            self.assertEqual(len(set(vote["labels_per_read"])), 1)
        self.assertEqual(
            {v["name"] for v in rejected},
            {
                "p08-m111-F10", "p08-m117-F0", "p08-m122-H1",
                "p09-m125-F19", "p09-m127-F15", "p09-m132-F10",
                "p09-m133-H3", "p08-m114-glyph",
            },
        )
        self.assertEqual(
            Counter(c["change"] for c in summary["changes"]),
            {"admit_candidate": 19, "resolve_uncertain": 5, "accidental_set": 5},
        )
        # r3 is an additive prediction layer over the frozen r2 objects.
        self.assertEqual(sum(len(r["predicted"]) for r in r2["records"]), 549)
        self.assertEqual(sum(len(r["predicted"]) for r in r3["records"]), 573)
        self.assertEqual(
            hashlib.sha256(
                (ROOT / summary["base"]).read_bytes()
            ).hexdigest(),
            summary["base_sha256"],
        )
        score = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p08p09-r3-residual-recovery/scorecard.json"
        )
        p = score["physical_unique_truth_summary"]
        self.assertEqual(
            (p["truth"], p["predicted"], p["exact_matches"],
             p["wrong_automatic_or_extra"], p["unmatched_truth"]),
            (576, 573, 568, 5, 8),
        )
        # The split B-natural vote and two false white-gap "noteheads" were
        # deliberately not guessed into the r3 automatic result.
        by_old = {(r["page"], int(r["measure"])): r for r in r3["records"]}
        self.assertEqual(
            next(n for n in by_old[("p08", 114)]["notes"]
                 if n.get("candidate_id") == "F6").get("accidental"),
            "none",
        )
        self.assertEqual(
            next(n for n in by_old[("p08", 123)]["notes"]
                 if n.get("candidate_id") == "H1").get("uncertain"),
            False,
        )

    def test_p08p09_r4_tight_views_close_576_and_screen_two_gaps(self):
        r4 = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p08p09-r4-localization-refinement/prediction.json"
        )
        physical = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p08p09-r4-localization-refinement/prediction-physical-measures.json"
        )
        summary = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p08p09-r4-localization-refinement/summary.json"
        )
        self.assertEqual(summary["targets_count"], 8)
        self.assertEqual(summary["network_calls"], 24)
        self.assertEqual(summary["final_automatic"], 576)
        self.assertEqual(len(summary["changes"]), 8)
        self.assertTrue(all(v["admitted"] for v in summary["votes"]))
        for vote in summary["votes"]:
            self.assertEqual(len(vote["labels_per_read"]), 3)
            self.assertEqual(len(set(vote["labels_per_read"])), 1)
        self.assertEqual(
            Counter(c["change"] for c in summary["changes"]),
            {"admit_candidate": 5, "screen_nonpitched": 2, "accidental_set": 1},
        )
        self.assertEqual(sum(len(r["predicted"]) for r in r4["records"]), 576)
        self.assertTrue(all(len(r["predicted"]) == 24 for r in physical["records"]))
        by_old = {(r["page"], int(r["measure"])): r for r in r4["records"]}
        for page, old, cid in (
            ("p08", 114, "F6"),
            ("p08", 123, "H1"),
            ("p09", 135, "H3"),
        ):
            note = next(
                n for n in by_old[(page, old)]["notes"]
                if n.get("candidate_id") == cid
            )
            if cid == "F6":
                self.assertEqual((note["accidental"], note["pitch"]), ("natural", "B5"))
            else:
                self.assertTrue(note["uncertain"])
                self.assertIn("screened_out_nonpitched", note)
                self.assertEqual(note["reason"], "r4_tight_view_targeted_nonpitched_symbol")
        self.assertEqual(
            Counter(by_old[("p08", 123)]["predicted"]),
            {"C5": 1, "C6": 18, "G5": 2, "E5": 2, "A5": 1},
        )
        self.assertEqual(
            Counter(by_old[("p09", 135)]["predicted"]),
            {"B4": 1, "D6": 12, "D5": 2, "F#5": 2, "E5": 1, "E6": 3, "F#6": 3},
        )
        score = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p08p09-r4-localization-refinement/scorecard.json"
        )
        p = score["physical_unique_truth_summary"]
        self.assertEqual(
            (p["truth"], p["predicted"], p["exact_matches"],
             p["wrong_automatic_or_extra"], p["unmatched_truth"]),
            (576, 576, 576, 0, 0),
        )
        for page in ("p08", "p09"):
            page_score = score["by_page"][page]["physical_unique"]
            self.assertEqual(
                (page_score["truth"], page_score["exact_matches"]), (288, 288)
            )


class NextAdjacentP10TruthAndRecoveryTest(unittest.TestCase):
    def _read(self, relative: str):
        return json.loads((ROOT / relative).read_text(encoding="utf-8"))

    def test_p10_two_isolated_readers_and_printed_truth_are_frozen(self):
        overlay = self._read(
            "docs/quality/evidence/R213/truth-dispute-p10/print-literal-p10.json"
        )
        physical = overlay["physical_by_measure"]
        self.assertEqual(sorted(map(int, physical)), list(range(135, 147)))
        self.assertEqual(
            [len(physical[str(i)]) for i in range(135, 147)],
            [24] * 11 + [8],
        )
        self.assertEqual(sum(map(len, physical.values())), 272)
        self.assertEqual(
            overlay["page_boundary_finding"]["p10_printed_starts"],
            [135, 137, 139, 141, 143, 145],
        )
        self.assertTrue(overlay["page_boundary_finding"]["auto_layout_matches_print"])
        self.assertNotIn("147", physical)
        a = self._read(
            "docs/quality/evidence/R213/truth-dispute-p10/arbiter-p10-a.json"
        )
        b = self._read(
            "docs/quality/evidence/R213/truth-dispute-p10/arbiter-p10-b.json"
        )
        self.assertEqual(a["uncertainties"], [])
        self.assertEqual(b["uncertainties"], [])
        self.assertEqual(
            [m["pitches"] for m in a["measures"]],
            [m["pitches"] for m in b["measures"]],
        )
        self.assertEqual([m["measure"] for m in a["measures"]], list(range(135, 147)))

    def test_p10_frozen_blind_baseline_has_no_retroactive_cleanup(self):
        r1 = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p10-r1/prediction.json"
        )
        r2 = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p10-r2-key-aware-replay/prediction.json"
        )
        self.assertEqual(len(r1["records"]), 12)
        self.assertEqual([int(r["measure"]) for r in r1["records"]], list(range(135, 147)))
        self.assertTrue(all(int(r["key_fifths"]) == 1 for r in r2["records"]))
        self.assertTrue(
            all(a["predicted"] == b["predicted"] for a, b in zip(r1["records"], r2["records"]))
        )
        self.assertEqual(sum(len(r["predicted"]) for r in r2["records"]), 254)
        score = self._read(
            "docs/quality/evidence/R213/truth-dispute-p10/scorecard.json"
        )
        p = score["physical_unique_truth_summary"]
        self.assertEqual(
            (
                p["truth"], p["predicted"], p["exact_matches"],
                p["wrong_automatic_or_extra"], p["unmatched_truth"],
            ),
            (272, 254, 250, 4, 22),
        )

    def test_p10_r3_vote_gated_recovery_and_rejections_are_replayable(self):
        summary = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p10-r3-residual-recovery/summary.json"
        )
        self.assertEqual(summary["targets_count"], 26)
        self.assertEqual(summary["network_calls"], 78)
        self.assertEqual(summary["final_automatic"], 268)
        self.assertEqual(summary["targets_with_local_measurement"], 7)
        self.assertEqual(sum(v["admitted"] for v in summary["votes"]), 18)
        self.assertEqual(
            {v["name"] for v in summary["votes"] if not v["admitted"]},
            {
                "p10-m137-F0", "p10-m138-F11", "p10-m138-F17",
                "p10-m141-F13", "p10-m137-F176", "p10-m143-H2",
                "p10-m144-H1", "p10-m146-X1",
            },
        )
        self.assertEqual(
            Counter(c["change"] for c in summary["changes"]),
            {
                "admit_existing_candidate": 10,
                "admit_locally_measured_hidden_candidate": 6,
                "screen_nonpitched_or_duplicate_fragment": 2,
            },
        )
        for vote in summary["votes"]:
            if vote["admitted"]:
                self.assertEqual(len(vote["labels_per_read"]), 3)
                self.assertEqual(len(set(vote["labels_per_read"])), 1)
        r3 = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p10-r3-residual-recovery/prediction.json"
        )
        self.assertEqual(sum(len(r["predicted"]) for r in r3["records"]), 268)
        by = {int(r["measure"]): r for r in r3["records"]}
        self.assertEqual(
            next(n for n in by[146]["notes"] if n.get("candidate_id") == "X0")["pitch"],
            "B6",
        )
        self.assertFalse(
            any(n.get("candidate_id") == "X1" for n in by[146]["notes"])
        )
        score = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p10-r3-residual-recovery/scorecard.json"
        )
        p = score["physical_unique_truth_summary"]
        self.assertEqual(
            (
                p["truth"], p["predicted"], p["exact_matches"],
                p["wrong_automatic_or_extra"], p["unmatched_truth"],
            ),
            (272, 268, 266, 2, 6),
        )

    def test_p10_r4_and_r5_close_272_without_overriding_split_vote(self):
        r4s = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p10-r4-localization-refinement/summary.json"
        )
        self.assertEqual(r4s["targets_count"], 7)
        self.assertEqual(r4s["network_calls"], 21)
        self.assertEqual(r4s["final_automatic"], 271)
        self.assertEqual(sum(v["admitted"] for v in r4s["votes"]), 6)
        self.assertEqual(
            [v["name"] for v in r4s["votes"] if not v["admitted"]],
            ["p10-m146-X1-local"],
        )
        self.assertEqual(
            Counter(c["change"] for c in r4s["changes"]),
            {
                "admit_existing_candidate_tight_localization": 4,
                "resolve_uncertain_hollow": 1,
                "screen_nonpitched_or_duplicate_fragment": 1,
                "screen_duplicate_fragment": 1,
            },
        )
        r4score = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p10-r4-localization-refinement/scorecard.json"
        )
        p4 = r4score["physical_unique_truth_summary"]
        self.assertEqual(
            (p4["truth"], p4["predicted"], p4["exact_matches"], p4["unmatched_truth"]),
            (272, 271, 271, 1),
        )
        r5s = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p10-r5-column-disambiguation/summary.json"
        )
        self.assertEqual(r5s["network_calls"], 3)
        self.assertTrue(r5s["applied"])
        self.assertEqual(r5s["labels_per_read"], ["printed_filled_notehead"] * 3)
        self.assertEqual(r5s["final_automatic"], 272)
        r5 = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p10-r5-column-disambiguation/prediction.json"
        )
        self.assertEqual(sum(len(r["predicted"]) for r in r5["records"]), 272)
        self.assertEqual(
            len(next(r for r in r5["records"] if int(r["measure"]) == 146)["predicted"]), 8
        )
        r5score = self._read(
            "docs/quality/evidence/R213/observation-first-adjacent-p10-r5-column-disambiguation/scorecard.json"
        )
        p5 = r5score["physical_unique_truth_summary"]
        self.assertEqual(
            (
                p5["truth"], p5["predicted"], p5["exact_matches"],
                p5["wrong_automatic_or_extra"], p5["unmatched_truth"],
            ),
            (272, 272, 272, 0, 0),
        )
        self.assertTrue(
            all(r["score_physical"]["exact_matches"] == 24 for r in r5score["per_measure"][:11])
        )
        self.assertEqual(r5score["per_measure"][-1]["score_physical"]["exact_matches"], 8)


class D039CrossKindAssociationTest(unittest.TestCase):
    def test_d039_frozen_recheck_removes_false_gaps_without_losing_legitimate_cross_kind(self):
        path = (
            ROOT
            / "docs/quality/evidence/R213/p04b-d039-cross-kind-association/recheck.json"
        )
        data = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual(data["defect"], "D-039")
        self.assertEqual(data["new_model_calls"], 0)
        self.assertEqual(
            data["p08p09"]["before"],
            {"truth": 576, "predicted": 549, "exact_matches": 525,
             "wrong_or_extra": 24, "unmatched_truth": 51},
        )
        self.assertEqual(
            data["p08p09"]["after"],
            {"truth": 576, "predicted": 548, "exact_matches": 525,
             "wrong_or_extra": 23, "unmatched_truth": 51},
        )
        self.assertEqual(
            data["p10"]["before"],
            {"truth": 272, "predicted": 254, "exact_matches": 250,
             "wrong_or_extra": 4, "unmatched_truth": 22},
        )
        self.assertEqual(
            data["p10"]["after"],
            {"truth": 272, "predicted": 252, "exact_matches": 251,
             "wrong_or_extra": 1, "unmatched_truth": 21},
        )
        self.assertEqual(
            {
                (c["page"], c["r2_measure"], c["candidate_id"])
                for c in data["avoided_false_cases"]
            },
            {
                ("p08", 123, "H1"),
                ("p09", 135, "H3"),
                ("p10", 138, "H1"),
                ("p10", 138, "H2"),
                ("p10", 144, "H1"),
            },
        )
        self.assertTrue(all(not c["after_auto"] for c in data["avoided_false_cases"]))
        self.assertEqual(
            data["p10_m144_recovered_compatible_filled_F21"],
            {"pitch": "G5", "kind": "filled", "matched_cost": 2.5917, "uncertain": False},
        )
        self.assertEqual(data["preserved_p01_r12_cross_kind"]["count"], 6)
        self.assertTrue(data["preserved_p01_r12_cross_kind"]["all_wide"])


class D041DetectorRecheckTest(unittest.TestCase):
    def test_d041_frozen_recheck_has_seven_diamonds_and_one_remaining_wrong_spelling(self):
        path = (
            ROOT
            / "docs/quality/evidence/R213/p04c-d041-diamond-core-and-rim-tiny/recheck.json"
        )
        data = json.loads(path.read_text(encoding="utf-8"))
        self.assertEqual(data["defect"], "D-041")
        self.assertEqual(data["new_model_calls"], 0)
        self.assertEqual(
            data["before_frozen_r2"],
            {"truth": 272, "predicted": 254, "exact_matches": 250,
             "wrong_or_extra": 4, "unmatched_truth": 22},
        )
        self.assertEqual(
            data["after_d039_only"],
            {"truth": 272, "predicted": 252, "exact_matches": 251,
             "wrong_or_extra": 1, "unmatched_truth": 21},
        )
        self.assertEqual(
            data["after_d039_plus_d041"],
            {"truth": 272, "predicted": 255, "exact_matches": 254,
             "wrong_or_extra": 1, "unmatched_truth": 18},
        )
        self.assertEqual(len(data["stem_joined_candidate_mappings"]), 7)
        self.assertEqual(
            {m["audited_name"] for m in data["stem_joined_candidate_mappings"]},
            {
                "p10-m143-X0", "p10-m143-X1", "p10-m144-X0",
                "p10-m145-X0", "p10-m145-X1", "p10-m146-X0", "p10-m146-X1",
            },
        )
        self.assertEqual(
            {(x["measure"], x["candidate_id"], x["pitch"])
             for x in data["stem_joined_automatic"]},
            {
                (143, "F23", "G5"), (143, "F19", "B5"),
                (146, "F5", "B6"), (146, "F4", "Bb5"),
            },
        )
        self.assertEqual(
            {(x["measure"], x["candidate_id"]) for x in data["stem_joined_unclaimed"]},
            {(144, "F18"), (145, "F20"), (145, "F21")},
        )
        self.assertEqual(
            [(x["measure"], x["cx"], x["cy"])
             for x in data["tiny_candidates_after_rim_guard"]],
            [(139, 144.0, 172.0)],
        )
        self.assertTrue(data["f176_removed_from_candidates_and_notes"])


class ObservationStageClosureTest(unittest.TestCase):
    def test_stage_closure_manifest_rechecks_all_ten_pages(self):
        from verify_observation_stage_closure import verify

        result = verify(ROOT)
        self.assertEqual(
            result,
            {
                "gate_signed": True,
                "groups": 6,
                "locked_files": 51,
                "measures": 146,
                "pages": 10,
                "printed_unique_heads": 2685,
                "stages": 28,
            },
        )

    def test_owner_approval_is_recorded_as_all_a_and_limited_gate(self):
        manifest = json.loads(
            (
                ROOT
                / "docs/quality/evidence/R213/observation-first-stage-closure/manifest.json"
            ).read_text(encoding="utf-8")
        )
        self.assertEqual(manifest["status"], "limited_stage_closure_signed")
        self.assertTrue(manifest["gate_signed"])
        decision = manifest["owner_decision"]
        self.assertEqual(decision["user_reply"], "好，全部按建议。")
        self.assertTrue(decision["effective"])
        self.assertEqual(
            decision["selected"],
            {
                "P-01": "A",
                "P-02a": "A",
                "P-02b": "A",
                "P-03": "A",
                "P-04": "A",
                "P-05": "A",
            },
        )
        self.assertEqual(
            manifest["p01_primary_denominator"],
            {
                "decision": "P-01 A",
                "name": "printed_unique_pitched_noteheads",
                "count": 219,
                "parallel_xml_event_count": 243,
            },
        )
        self.assertEqual(manifest["open_disputes"], ["D-037"])
        self.assertEqual(
            manifest["authorized_repair_order"], ["D-038", "D-039", "D-041"]
        )

    def test_p02a_versioned_overlay_changes_only_d036_and_rescore_is_494(self):
        truth_dir = ROOT / "docs/quality/evidence/R213/truth-dispute-p04p05"
        v1_raw = (truth_dir / "print-literal-p04p05.json").read_bytes()
        v1 = json.loads(v1_raw)
        v2 = json.loads((truth_dir / "print-literal-p04p05-v2.json").read_text(encoding="utf-8"))
        self.assertEqual(
            hashlib.sha256(v1_raw).hexdigest(),
            "a91492bd9cb0ff2d74e92e8fd9446032282207375013c2d5b044cb97c1f31192",
        )
        self.assertEqual(v2["superseded_sha256"], hashlib.sha256(v1_raw).hexdigest())
        self.assertEqual(v2["owner_decision"]["decision"], "P-02a option A")
        self.assertEqual(v2["owner_decision"]["user_reply"], "好，全部按建议。")
        self.assertEqual(
            v2["changes_from_v1"],
            [
                {
                    "list": "physical_by_measure",
                    "measure": 60,
                    "index_0based": 20,
                    "before": "Ab5",
                    "after": "A5",
                },
                {
                    "list": "event_by_measure",
                    "measure": 60,
                    "index_0based": 20,
                    "before": "Ab5",
                    "after": "A5",
                },
            ],
        )
        for key in ("physical_by_measure", "event_by_measure"):
            self.assertEqual(set(v1[key]), set(v2[key]))
            for measure in v1[key]:
                old_list = list(v1[key][measure])
                new_list = list(v2[key][measure])
                if int(measure) == 60:
                    self.assertEqual(old_list[20], "Ab5")
                    self.assertEqual(new_list[20], "A5")
                    old_list[20] = "A5"
                self.assertEqual(old_list, new_list, (key, measure))
            self.assertEqual(v2[key]["60"].count("Ab5"), 1)
            self.assertEqual(v2[key]["60"].count("A5"), 2)
        rescore = json.loads(
            (
                truth_dir
                / "d036-owner-approved-rescore/scorecard.json"
            ).read_text(encoding="utf-8")
        )
        self.assertEqual(rescore["truth_sha256"], hashlib.sha256(
            (truth_dir / "print-literal-p04p05-v2.json").read_bytes()
        ).hexdigest())
        self.assertEqual(
            rescore["physical_unique_truth_summary"],
            {
                "truth": 495,
                "predicted": 495,
                "exact_matches": 494,
                "coverage_percent": 99.8,
                "automatic_precision_percent": 99.8,
                "wrong_automatic_or_extra": 1,
                "unmatched_truth": 1,
            },
        )
        self.assertEqual(
            rescore["xml_event_truth_summary"]["exact_matches"], 494
        )
        self.assertEqual(rescore["xml_event_truth_summary"]["truth"], 500)
        self.assertEqual(
            (
                rescore["by_page"]["p04"]["physical_unique"]["exact_matches"],
                rescore["by_page"]["p04"]["physical_unique"]["truth"],
                rescore["by_page"]["p05"]["physical_unique"]["exact_matches"],
                rescore["by_page"]["p05"]["physical_unique"]["truth"],
            ),
            (304, 304, 190, 191),
        )
        residual = [
            (r["page"], r["measure"])
            for r in rescore["per_measure"]
            if r["score_physical"]["exact_matches"] != r["score_physical"]["truth"]
            or r["score_physical"]["predicted"] != r["score_physical"]["truth"]
        ]
        self.assertEqual(residual, [("p05", 76)])


if __name__ == "__main__":
    unittest.main(verbosity=2)
