#!/usr/bin/env python3
"""Unit tests for printed left-finger digit classification (RFC-2026-022)."""
from __future__ import annotations

import unittest

import semantic_producer as producer

SP = 14.5


def comp(x, y, w, h, area):
    return {"x": x, "y": y, "w": w, "h": h, "area": area, "cx": x + w / 2.0, "cy": y + h / 2.0}


class FingerLeftCandidateTests(unittest.TestCase):
    def test_narrow_tall_stem_is_digit_one_by_geometry(self):
        c = comp(1448, 13, 9, 19, 91)  # a printed "1" measured in the top band
        got = producer._finger_left_candidates([c], SP, 73)
        self.assertEqual(["1"], [g["symbol"] for g in got])

    def test_wider_glyph_uses_ocr_four_token(self):
        c = comp(1532, 12, 14, 18, 162)  # a printed "4"
        self.assertEqual([], producer._finger_left_candidates([c], SP, 73))
        got = producer._finger_left_candidates([c], SP, 73, ocr_digit=lambda _: "4")
        self.assertEqual(["4"], [g["symbol"] for g in got])

    def test_wider_glyph_is_rejected_when_ocr_reads_three_cjk_or_digit_six(self):
        c = comp(482, 9, 14, 20, 168)
        for text in ("3", "6", "八", "七", None, ""):
            self.assertEqual([], producer._finger_left_candidates([c], SP, 73, ocr_digit=lambda _, t=text: t))

    def test_glyph_too_close_to_band_bottom_is_not_a_finger(self):
        c = comp(500, 61, 9, 19, 91)  # touches/near crop top -> not in the top finger row
        self.assertEqual([], producer._finger_left_candidates([c], SP, 73))

    def test_square_or_too_wide_blob_is_not_a_finger(self):
        self.assertEqual([], producer._finger_left_candidates([comp(100, 10, 20, 20, 300)], SP, 73))
        self.assertEqual([], producer._finger_left_candidates([comp(100, 10, 12, 12, 100)], SP, 73))
