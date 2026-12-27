#!/usr/bin/env python3
"""Regression test for the v12 refined_cy inclusive vertical scan bound."""
from __future__ import annotations

import importlib.util
import unittest
from pathlib import Path

import numpy as np

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
RUNNER = REPO / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v12/run_v12.py"
SPEC = importlib.util.spec_from_file_location("v12_runner", RUNNER)
assert SPEC and SPEC.loader
runner = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(runner)
SHAPE = REPO / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v3/shape_filter.py"
SHAPE_SPEC = importlib.util.spec_from_file_location("v3_shape_filter", SHAPE)
assert SHAPE_SPEC and SHAPE_SPEC.loader
shape_filter = importlib.util.module_from_spec(SHAPE_SPEC)
SHAPE_SPEC.loader.exec_module(shape_filter)
ADAPTER = REPO / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v13-s1-adapter/run_s1_local_adapter.py"
ADAPTER_SPEC = importlib.util.spec_from_file_location("v13_adapter", ADAPTER)
assert ADAPTER_SPEC and ADAPTER_SPEC.loader
adapter = importlib.util.module_from_spec(ADAPTER_SPEC)
ADAPTER_SPEC.loader.exec_module(adapter)


class RefinedCyBoundsTests(unittest.TestCase):
    def test_bottom_touching_box_is_clamped_to_last_valid_row(self):
        im = np.full((136, 80), 255, np.uint8)
        im[132:136, 20:50] = 0

        # Baseline D-047 shape: y1 == h (and y1 + 2 > h). The inclusive scan
        # used to visit row 136 on a 136-row image and raise IndexError.
        value = runner.refined_cy(im, 20, 126, 50, 136)

        self.assertAlmostEqual(value, 133.5)

    def test_bottom_touching_box_keeps_ink_weighted_centroid(self):
        im = np.full((100, 60), 255, np.uint8)
        im[94:97, 20:40] = 0
        im[97:99, 20:40] = 160

        value = runner.refined_cy(im, 20, 90, 40, 140)

        self.assertLess(value, 96.0)
        self.assertGreater(value, 94.0)

    def test_bottom_touching_box_profile_skips_rows_outside_image(self):
        im = np.full((40, 80), 255, np.uint8)
        im[35:40, 20:30] = 0

        # D-047's second failure: the inclusive profile loop requested y=40
        # for this bottom-touching 40-row image, while all valid rows 35..39
        # must keep contributing to the measured width.
        out = shape_filter.profile_features(
            im, {"x": 25, "y": 37, "bbox": [18, 34, 32, 40]},
        )

        self.assertEqual(out, {"n": 5, "Lmax": 10, "mid": 10.0})

    def test_detector_bbox_crossing_bottom_edge_clamps_to_visible_crop(self):
        # Exact D-047 detector box: the full strict schema only allows [0,1].
        out = adapter.normalized_bbox([258.9, 122.9, 284.3, 139.3], 2380, 136)

        self.assertEqual(
            out,
            [round(258.9 / 2380, 6), round(122.9 / 136, 6),
             round(284.3 / 2380, 6), 1.0],
        )
        self.assertTrue(all(0.0 <= value <= 1.0 for value in out))

    def test_detector_bbox_entirely_outside_crop_still_rejected(self):
        with self.assertRaisesRegex(ValueError, "does not intersect detector crop"):
            adapter.normalized_bbox([10, 140, 20, 150], 2380, 136)
        with self.assertRaisesRegex(ValueError, "does not intersect detector crop"):
            adapter.normalized_bbox([-30, 10, -10, 20], 2380, 136)

    def test_in_bounds_detector_bbox_normalization_is_unchanged(self):
        self.assertEqual(
            adapter.normalized_bbox([100, 68, 200, 102], 2380, 136),
            [round(100 / 2380, 6), round(68 / 136, 6),
             round(200 / 2380, 6), round(102 / 136, 6)],
        )


if __name__ == "__main__":
    unittest.main()
