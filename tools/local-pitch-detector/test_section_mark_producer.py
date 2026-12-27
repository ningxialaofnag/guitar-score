#!/usr/bin/env python3
"""Unit tests for printed section-mark parsing (RFC-2026-021)."""
from __future__ import annotations

import unittest

import section_mark_producer as producer


def token(char, x0, conf=1.0):
    return {"c": char, "conf": conf, "x0": x0, "x1": x0 + 20, "y0": 0.0, "y1": 20.0}


class SectionMarkParserTests(unittest.TestCase):
    def test_bracket_numeral_bracket(self):
        got = producer.parse_section_tokens([token("【", 0), token("二", 20), token("】", 40)])
        self.assertEqual(got["text"], "【二】")
        self.assertGreater(got["confidence"], 0.99)

    def test_ocr_dash_inside_brackets_is_horizontal_one(self):
        got = producer.parse_section_tokens([
            token("【", 0, 0.995), token("-", 20, 0.92), token("】", 40, 0.97),
        ])
        self.assertEqual(got["text"], "【一】")
        self.assertGreater(got["confidence"], 0.9)

    def test_out_of_order_rapidocr_groups_are_sorted_by_x(self):
        # RapidOCR can return the bracket token after the following words.
        tokens = [token("自", 60), token("由", 80), token("-", 20), token("】", 40), token("【", 0)]
        self.assertEqual(producer.parse_section_tokens(tokens)["text"], "【一】")

    def test_roman_or_non_numeral_inner_token_is_rejected(self):
        self.assertIsNone(producer.parse_section_tokens([token("【", 0), token("A", 20), token("】", 40)]))
        self.assertIsNone(producer.parse_section_tokens([token("【", 0), token("十", 20), token("】", 40)]))

    def test_brackets_without_marks_or_with_multiple_tokens_are_rejected(self):
        self.assertIsNone(producer.parse_section_tokens([token("", 0), token("旋律", 20), token("】", 40)]))
        self.assertIsNone(producer.parse_section_tokens([
            token("【", 0), token("一", 20), token("二", 40), token("】", 60),
        ]))
        self.assertIsNone(producer.parse_section_tokens([token("一", 0), token("二", 20)]))

    def test_low_confidence_tokens_are_rejected(self):
        self.assertIsNone(producer.parse_section_tokens([
            token("【", 0, 1.0), token("三", 20, 0.5), token("】", 40, 1.0),
        ]))

    def test_missing_band_is_fail_open(self):
        original = {"measures": [{"number": 1, "texts": []}]}
        self.assertIs(producer.enrich_from_files(
            original, crop_png_path="unused.png", expression_context_png_path=None,
            line_spacing_px=14.5,
        ), original)
