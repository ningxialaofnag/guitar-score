#!/usr/bin/env python3
"""Stdlib-only unit tests for the first real observations producer."""
from __future__ import annotations

import copy
import unittest

import observation_producer as producer

W, H, SP = 2380.0, 268.0, 14.738


def note(eid: str, cx: float, cy: float, *, kind: str = "note", bw: float = 16.0, bh: float = 12.0):
    return {
        "id": eid,
        "kind": kind,
        "bbox": [(cx - bw / 2) / W, (cy - bh / 2) / H, (cx + bw / 2) / W, (cy + bh / 2) / H],
    }


def result(*events):
    return {
        "schema_version": "recognition.line_result/1.0",
        "measures": [{"number": 0, "events": list(events)}],
        "uncertainties": [],
    }


class ObservationProducerTests(unittest.TestCase):
    def test_uses_same_kind_confidence_whole_box_and_attached_note(self):
        original = result(note("n001", 438.25, 124.6), note("n002", 482.35, 121.25))
        before = copy.deepcopy(original)
        candidate = {
            "glyph": "sharp", "confidence": 0.997,
            "bbox_px": [410.9, 108.3, 425.1, 140.8],
        }
        out = producer.assemble_observations(original, [candidate], [29.8, 351.4, 953.35], W, H, SP)
        self.assertEqual(original, before)
        self.assertEqual(out["schema_version"], "recognition.line_result/1.1")
        self.assertEqual(len(out["observations"]), 1)
        obs = out["observations"][0]
        self.assertEqual(obs["id"], "obs-accidental-001")
        self.assertEqual(obs["kind"], "accidental")
        self.assertEqual(obs["glyph"], "sharp")
        self.assertEqual(obs["confidence"], 0.997)
        self.assertEqual(obs["event_ids"], ["n001"])
        self.assertEqual(obs["bbox"], [round(v, 6) for v in (410.9 / W, 108.3 / H, 425.1 / W, 140.8 / H)])

    def test_note_subjects_only_and_unattached_candidates_are_omitted(self):
        events = [note("r001", 438.25, 124.6, kind="rest"), note("n001", 440.0, 125.0)]
        out = producer.assemble_observations(
            result(*events),
            [{"glyph": "natural", "confidence": 0.88, "bbox_px": [410.9, 108.3, 425.1, 140.8]}],
            [29.8, 351.4], W, H, SP,
        )
        self.assertEqual([o["event_ids"] for o in out["observations"]], [["n001"]])
        only_rest = producer.assemble_observations(result(events[0]), [], [29.8, 351.4], W, H, SP)
        self.assertEqual(only_rest["schema_version"], "recognition.line_result/1.1")
        self.assertEqual(only_rest["observations"], [])

    def test_next_barline_bounds_attachment(self):
        events = [note("n001", 915.0, 125.0)]
        out = producer.assemble_observations(
            result(*events),
            [{"glyph": "sharp", "confidence": 0.9, "bbox_px": [885.0, 110.0, 900.0, 140.0]}],
            [29.8, 905.0], W, H, SP,
        )
        self.assertEqual(out["observations"], [])

    def test_ids_are_deterministic_by_geometry_and_raw_order_does_not_matter(self):
        events = [note("n001", 118.0, 125.0), note("n002", 218.0, 126.0)]
        one = {"glyph": "flat", "confidence": 0.8, "bbox_px": [100.0, 110.0, 110.0, 140.0]}
        two = {"glyph": "sharp", "confidence": 0.9, "bbox_px": [200.0, 110.0, 210.0, 140.0]}
        a = producer.assemble_observations(result(*events), [two, one], [], W, H, SP)
        b = producer.assemble_observations(result(*events), [one, two], [], W, H, SP)
        self.assertEqual(a, b)
        self.assertEqual([o["id"] for o in a["observations"]], ["obs-accidental-001", "obs-accidental-002"])
        self.assertEqual([o["event_ids"] for o in a["observations"]], [["n001"], ["n002"]])

    def test_requires_1_0_input_and_valid_dimensions(self):
        with self.assertRaises(producer.ProducerError):
            producer.assemble_observations(
                {**result(), "schema_version": "recognition.line_result/9.9"}, [], [], W, H, SP,
            )
        with self.assertRaises(producer.ProducerError):
            producer.assemble_observations(
                {**result(), "schema_version": "recognition.line_result/1.1"}, [], [], W, H, SP,
            )
        with self.assertRaises(producer.ProducerError):
            producer.assemble_observations(result(), [], [], W, H, 0.0)

    def test_raw_class_mapping_is_explicit(self):
        self.assertEqual(producer.map_raw_accidental_class("accid_sharp"), "sharp")
        self.assertEqual(producer.map_raw_accidental_class("accid_natural"), "natural")
        self.assertEqual(producer.map_raw_accidental_class("accid_flat"), "flat")
        self.assertEqual(producer.map_raw_accidental_class("accid_dsharp"), "double_sharp")
        self.assertIsNone(producer.map_raw_accidental_class("accid_dflat"))
        self.assertIsNone(producer.map_raw_accidental_class("note_quarter"))


if __name__ == "__main__":
    unittest.main()
