#!/usr/bin/env python3
"""Regression tests for the S1 adapter's five-staff-line locator."""
from __future__ import annotations

import importlib.util
import unittest
from pathlib import Path

import cv2
import numpy as np

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
ADAPTER = REPO / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v13-s1-adapter/run_s1_local_adapter.py"
SPEC = importlib.util.spec_from_file_location("s1_local_adapter", ADAPTER)
assert SPEC and SPEC.loader
adapter = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(adapter)


class StaffLineLocatorTests(unittest.TestCase):
    def test_real_d098_staff_with_horizontal_page_indent_is_found(self):
        gray = cv2.imread(str(HERE / "testdata/d098-p000-s01.png"), cv2.IMREAD_GRAYSCALE)
        self.assertEqual(gray.shape, (273, 2163))
        # The old full-width 95% rule found only the middle band (y=129.5).
        self.assertEqual(adapter.find_five_staff_lines(gray, 20.999893), (87.5, 171.5))

    def test_full_width_staff_still_uses_the_strict_rule(self):
        gray = np.full((120, 1000), 255, np.uint8)
        for i in range(5):
            y = 10 + i * 21
            gray[y:y + 4, :] = 0
        self.assertEqual(adapter.find_five_staff_lines(gray, 21.0), (11.5, 95.5))

    def test_real_d100_rerendered_staff_finds_the_antialiased_top_line(self):
        gray = cv2.imread(str(HERE / "testdata/d100-p000-s03.png"), cv2.IMREAD_GRAYSCALE)
        self.assertEqual(gray.shape, (344, 2002))
        # At gray<160 only the lower four lines span >95%; the top line is
        # anti-aliased into the 160..180 ink band after the A4 PDF round-trip.
        self.assertEqual(adapter.find_five_staff_lines(gray, 18.374968), (112.5, 186.0))

    def test_real_d050_scanned_staff_finds_the_weaker_outer_line_at_the_absolute_floor(self):
        crop = REPO / (
            "docs/recognition-v2.1/evidence/refinement-4-d050-2026-12-23/"
            "input/derived/v21-s1-0.2/p002/p002-s01.png"
        )
        gray = cv2.imread(str(crop), cv2.IMREAD_GRAYSCALE)
        self.assertEqual(gray.shape, (625, 4311))
        # At gray<180 the lower four rows pass the 96.5%-of-strongest cut, but
        # the top line peaks at 90.7% versus the 94.2% strongest line.  The
        # absolute 90% floor and the unchanged spacing/fit gates recover all 5.
        self.assertEqual(adapter.find_five_staff_lines(gray, 38.372625), (186.0, 338.0))

    def test_faint_rows_above_the_antialias_ink_limit_are_not_promoted(self):
        gray = np.full((120, 1000), 255, np.uint8)
        for i in range(5):
            y = 10 + i * 21
            gray[y:y + 4, :] = 190  # uniformly faint, outside both ink bands
        with self.assertRaisesRegex(ValueError, "cannot find five regularly spaced staff lines"):
            adapter.find_five_staff_lines(gray, 21.0)

    def test_adaptive_rule_accepts_indented_bands_near_the_strongest_row(self):
        gray = np.full((120, 1000), 255, np.uint8)
        for i in range(5):
            y = 10 + i * 21
            gray[y:y + 4, 30:970] = 0  # 94% dark: strict >95% misses all five
        self.assertEqual(adapter.find_five_staff_lines(gray, 21.0), (11.5, 95.5))

    def test_weak_dark_rows_below_ninety_percent_are_not_promoted(self):
        gray = np.full((120, 1000), 255, np.uint8)
        for i in range(5):
            y = 10 + i * 21
            gray[y:y + 4, 100:950] = 0  # 85% dark
        with self.assertRaisesRegex(ValueError, "cannot find five regularly spaced staff lines"):
            adapter.find_five_staff_lines(gray, 21.0)

    def test_irregular_long_rows_are_still_rejected(self):
        gray = np.full((140, 1000), 255, np.uint8)
        for y in (10, 31, 52, 73, 105):
            gray[y:y + 4, :] = 0
        with self.assertRaisesRegex(ValueError, "cannot find five regularly spaced staff lines"):
            adapter.find_five_staff_lines(gray, 21.0)


if __name__ == "__main__":
    unittest.main()
