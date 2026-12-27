#!/usr/bin/env python3
"""Stdlib-only unit tests for the first real observations producer."""
from __future__ import annotations

import copy
import unittest

import observation_producer as producer
import semantic_producer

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


class GlissandoObservationTests(unittest.TestCase):
    def test_glissando_findings_are_appended_after_accidentals_without_touching_old_fields(self):
        original = result(note("n001", 438.25, 124.6), note("n002", 482.35, 121.25))
        before = copy.deepcopy(original)
        finding = {
            "observations": [{
                "id": "obs-glissando-001", "kind": "glissando", "bbox": [0.1, 0.2, 0.3, 0.4],
                "confidence": 0.8, "event_ids": ["n001", "n002"],
                "direction": "ascending", "attachment": "complete", "slope": -0.3,
            }],
            "uncertainties": [],
        }
        out = producer.assemble_observations(
            original, [], [29.8], W, H, SP, glissando_findings=finding,
        )
        self.assertEqual(original, before)
        self.assertEqual(out["schema_version"], "recognition.line_result/1.1")
        self.assertEqual([o["kind"] for o in out["observations"]], ["glissando"])
        self.assertEqual(out["uncertainties"], [])
        # the old 1.0 payload without glissando still produces a valid 1.1 with empty observations
        self.assertEqual(producer.assemble_observations(original, [], [29.8], W, H, SP)["observations"], [])

    def test_open_fragment_appends_uncertainty_and_does_not_invent_a_second_mark(self):
        finding = {
            "observations": [{
                "id": "obs-glissando-001", "kind": "glissando", "bbox": [0.1, 0.2, 0.3, 0.4],
                "confidence": 0.8, "event_ids": ["n001"],
                "direction": "ascending", "attachment": "start", "slope": -0.3,
            }],
            "uncertainties": [{"id": "sem-glissando-open-001", "measure": 0, "event_id": "n001",
                               "bbox": [0.1, 0.2, 0.3, 0.4], "reason": "open", "kind": "ambiguous"}],
        }
        out = producer.assemble_observations(
            result(note("n001", 438.25, 124.6)), [], [], W, H, SP, glissando_findings=finding,
        )
        self.assertEqual(len(out["observations"]), 1)
        self.assertEqual(out["observations"][0]["attachment"], "start")
        self.assertEqual(len(out["uncertainties"]), 1)

    def _write_png(self, array):
        import tempfile
        from pathlib import Path
        import cv2
        handle = tempfile.NamedTemporaryFile(suffix=".png", delete=False)
        handle.close()
        cv2.imwrite(handle.name, array)
        return Path(handle.name)

    def test_pixel_detector_accepts_straight_slide_between_noteheads(self):
        try:
            import cv2
            import numpy as np
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        width, height, spacing = 600, 120, 14.0
        image = np.full((height, width), 255, np.uint8)
        for row in (30, 44, 58, 72, 86):
            cv2.line(image, (0, row), (width - 1, row), 0, 2)
        for cx, cy in ((120, 68), (200, 58)):
            cv2.ellipse(image, (cx, cy), (11, 7), 0, 0, 360, 0, -1)
        cv2.line(image, (132, 68), (188, 59), 0, 2)
        path = self._write_png(image)
        events = []
        for eid, cx, cy in (("n001", 120, 68), ("n002", 200, 58)):
            events.append({
                "id": eid, "kind": "note", "bbox": [
                    (cx - 11) / width, (cy - 7) / height, (cx + 11) / width, (cy + 7) / height,
                ],
            })
        line_result = {
            "schema_version": "recognition.line_result/1.0",
            "measures": [{"number": 0, "events": events}], "uncertainties": [],
        }
        found = producer.detect_glissando_observations(line_result, path, width, height, spacing)
        gliss = [o for o in found["observations"] if o["kind"] == "glissando"]
        self.assertEqual(len(gliss), 1, found)
        self.assertEqual(gliss[0]["attachment"], "complete")
        self.assertEqual(gliss[0]["event_ids"], ["n001", "n002"])
        self.assertEqual(gliss[0]["direction"], "ascending")

    def test_pixel_detector_rejects_curved_slur_arc_and_keeps_open_start_fragment(self):
        try:
            import cv2
            import numpy as np
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        width, height, spacing = 600, 120, 14.0
        # curved arc between the two noteheads: strongly bowed, must not become a glissando.
        arc = np.full((height, width), 255, np.uint8)
        cv2.ellipse(arc, (160, 95), (42, 30), 0, 200, 340, 0, 2)
        path = self._write_png(arc)
        events = []
        for eid, cx, cy in (("n001", 120, 68), ("n002", 200, 58)):
            events.append({
                "id": eid, "kind": "note", "bbox": [
                    (cx - 11) / width, (cy - 7) / height, (cx + 11) / width, (cy + 7) / height,
                ],
            })
        line_result = {
            "schema_version": "recognition.line_result/1.0",
            "measures": [{"number": 0, "events": events}], "uncertainties": [],
        }
        found = producer.detect_glissando_observations(line_result, path, width, height, spacing)
        self.assertEqual(found["observations"], [])

        # straight open fragment attached to the last note column = start, with uncertainty.
        open_image = np.full((height, width), 255, np.uint8)
        for row in (30, 44, 58, 72, 86):
            cv2.line(open_image, (0, row), (width - 1, row), 0, 2)
        cv2.ellipse(open_image, (120, 52), (11, 7), 0, 0, 360, 0, -1)
        cv2.line(open_image, (131, 52), (320, 20), 0, 2)
        path2 = self._write_png(open_image)
        line_result2 = {
            "schema_version": "recognition.line_result/1.0",
            "measures": [{"number": 0, "events": [{"id": "n001", "kind": "note", "bbox": [
                (120 - 11) / width, (52 - 7) / height, (120 + 11) / width, (52 + 7) / height,
            ]}]}], "uncertainties": [],
        }
        found2 = producer.detect_glissando_observations(line_result2, path2, width, height, spacing)
        gliss2 = [o for o in found2["observations"] if o["kind"] == "glissando"]
        self.assertEqual(len(gliss2), 1, found2)
        self.assertEqual(gliss2[0]["attachment"], "start")
        self.assertEqual(gliss2[0]["event_ids"], ["n001"])
        self.assertEqual(len(found2["uncertainties"]), 1)

    def test_pixel_detector_recovers_short_slide_cut_by_notehead_masks_via_centre_chord(self):
        try:
            import cv2
            import numpy as np
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        width, height, spacing = 600, 140, 14.0
        image = np.full((height, width), 255, np.uint8)
        for row in (30, 44, 58, 72, 86):
            cv2.line(image, (0, row), (width - 1, row), 0, 2)
        p1, p2 = (120, 50), (150, 58)
        for cx, cy in (p1, p2):
            cv2.ellipse(image, (cx, cy), (11, 7), 0, 0, 360, 0, -1)
        # slide drawn centre to centre; the notehead masks cut it down to a
        # short remnant whose own principal fit fails the sagitta gate.
        cv2.line(image, p1, p2, 0, 2)
        path = self._write_png(image)
        events = []
        for eid, (cx, cy) in (("n001", p1), ("n002", p2)):
            events.append({
                "id": eid, "kind": "note", "bbox": [
                    (cx - 11) / width, (cy - 7) / height, (cx + 11) / width, (cy + 7) / height,
                ],
            })
        line_result = {
            "schema_version": "recognition.line_result/1.0",
            "measures": [{"number": 0, "events": events}], "uncertainties": [],
        }
        found = producer.detect_glissando_observations(line_result, path, width, height, spacing)
        gliss = [o for o in found["observations"] if o["kind"] == "glissando"]
        self.assertEqual(len(gliss), 1, found)
        self.assertEqual(gliss[0]["attachment"], "complete")
        self.assertEqual(gliss[0]["event_ids"], ["n001", "n002"])
        self.assertEqual(gliss[0]["direction"], "descending")
        self.assertAlmostEqual(gliss[0]["slope"], (58 - 50) / (150 - 120), places=4)

    def test_pixel_detector_rejects_ledger_line_crossing_a_slanted_notehead_chord(self):
        try:
            import cv2
            import numpy as np
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        width, height, spacing = 600, 140, 14.0
        image = np.full((height, width), 255, np.uint8)
        for row in (30, 44, 58, 72, 86):
            cv2.line(image, (0, row), (width - 1, row), 0, 2)
        p1, p2 = (120, 50), (150, 58)
        for cx, cy in (p1, p2):
            cv2.ellipse(image, (cx, cy), (11, 7), 0, 0, 360, 0, -1)
        # only a horizontal ledger line crosses the slanted centre chord; it
        # must not be read as a slide even though both endpoints are noteheads.
        cv2.line(image, (100, 56), (178, 56), 0, 2)
        path = self._write_png(image)
        events = []
        for eid, (cx, cy) in (("n001", p1), ("n002", p2)):
            events.append({
                "id": eid, "kind": "note", "bbox": [
                    (cx - 11) / width, (cy - 7) / height, (cx + 11) / width, (cy + 7) / height,
                ],
            })
        line_result = {
            "schema_version": "recognition.line_result/1.0",
            "measures": [{"number": 0, "events": events}], "uncertainties": [],
        }
        found = producer.detect_glissando_observations(line_result, path, width, height, spacing)
        self.assertEqual([o for o in found["observations"] if o["kind"] == "glissando"], [])

    def test_pixel_detector_keeps_shallow_tapered_glissando_wedge(self):
        try:
            import cv2
            import numpy as np
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        width, height, spacing = 600, 140, 14.0
        image = np.full((height, width), 255, np.uint8)
        for row in (30, 44, 58, 72, 86):
            cv2.line(image, (0, row), (width - 1, row), 0, 2)
        p1, p2 = (120, 68), (200, 60)
        for cx, cy in (p1, p2):
            cv2.ellipse(image, (cx, cy), (11, 7), 0, 0, 360, 0, -1)
        # a shallow tapered slide whose row runs are longer than 1.3 spacings
        # (like a printed glissando wedge); it must not be removed as a rule.
        for x in range(131, 190):
            centre = 68 - (x - 131) * 8 / 58.0
            thick = 1 + 3 * (190 - x) / 59.0
            y0, y1 = int(round(centre - thick / 2)), int(round(centre + thick / 2))
            image[max(0, y0):y1 + 1, x] = 0
        path = self._write_png(image)
        events = []
        for eid, (cx, cy) in (("n001", p1), ("n002", p2)):
            events.append({
                "id": eid, "kind": "note", "bbox": [
                    (cx - 11) / width, (cy - 7) / height, (cx + 11) / width, (cy + 7) / height,
                ],
            })
        line_result = {
            "schema_version": "recognition.line_result/1.0",
            "measures": [{"number": 0, "events": events}], "uncertainties": [],
        }
        found = producer.detect_glissando_observations(line_result, path, width, height, spacing)
        gliss = [o for o in found["observations"] if o["kind"] == "glissando"]
        self.assertEqual(len(gliss), 1, found)
        self.assertEqual(gliss[0]["attachment"], "complete")
        self.assertEqual(gliss[0]["event_ids"], ["n001", "n002"])
        self.assertEqual(gliss[0]["direction"], "ascending")

    def test_long_rules_are_removed_from_mask_but_slanted_wedge_is_kept(self):
        try:
            import cv2
            import numpy as np
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        spacing = 14.0
        mask = np.zeros((160, 320), np.uint8)
        mask[110:112, 60:280] = 1   # long flat horizontal rule
        mask[20:140, 30:32] = 1     # long vertical rule
        # shallow slanted wedge with top row flat and thickness 4 -> 1: its
        # horizontal opening exists but is not a flat, thin horizontal rule.
        for x in range(120, 190):
            thick = 1 + int(round(3 * (190 - x) / 70.0))
            mask[60:60 + thick, x] = 1
        removed = producer._long_rule_mask(mask, spacing)
        self.assertTrue(removed[110:112, 70:270].all())
        self.assertTrue(removed[25:135, 30:32].all())
        self.assertFalse(removed[60:64, 120:190].any())
        # the wedge really produces horizontal opening pixels (the case the
        # flatness test has to reject).
        opened = cv2.morphologyEx(
            mask, cv2.MORPH_OPEN,
            cv2.getStructuringElement(cv2.MORPH_RECT, (int(round(1.3 * spacing)), 1)),
        )
        self.assertTrue(opened[60:64, 120:190].any())


class TenutoAnnotationTests(unittest.TestCase):
    """RFC-2026-016 printed tenuto: geometric pixel proof plus pure event field."""

    W, H, ST, SB = 600, 160, 30.0, 86.0

    def _image(self):
        import cv2
        import numpy as np
        image = np.full((self.H, self.W), 255, np.uint8)
        for row in (30, 44, 58, 72, 86):
            cv2.line(image, (0, row), (self.W - 1, row), 0, 2)
        return image

    def _note(self, eid, cx, cy, rw=11, rh=7):
        return {
            "id": eid, "kind": "note", "rest": False, "grace": False,
            "bbox": [(cx - rw) / self.W, (cy - rh) / self.H, (cx + rw) / self.W, (cy + rh) / self.H],
        }

    def _result(self, *events):
        return {
            "schema_version": "recognition.line_result/1.0",
            "measures": [{"number": 0, "events": list(events)}], "uncertainties": [],
        }

    def _write_png(self, array):
        import tempfile
        from pathlib import Path
        import cv2
        handle = tempfile.NamedTemporaryFile(suffix=".png", delete=False)
        handle.close()
        cv2.imwrite(handle.name, array)
        return Path(handle.name)

    def _detect(self, line_result, image):
        return producer.detect_tenuto_annotations(
            line_result, self._write_png(image), float(self.W), float(self.H), 14.0,
            staff_top=self.ST, staff_bottom=self.SB,
        )

    def test_pixel_detector_accepts_tenuto_below_notehead_and_applies_to_event(self):
        try:
            import cv2
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        image = self._image()
        cv2.ellipse(image, (200, 72), (11, 7), 0, 0, 360, 0, -1)
        cv2.line(image, (183, 82), (216, 82), 0, 2)  # short solid stroke under the head
        original = self._result(self._note("n001", 200, 72))
        before = copy.deepcopy(original)
        found = self._detect(original, image)
        self.assertEqual(original, before)
        self.assertEqual(1, len(found["annotations"]), found)
        annotation = found["annotations"][0]
        self.assertEqual(annotation["event_id"], "n001")
        self.assertEqual(annotation["value"], "tenuto")
        self.assertGreater(annotation["confidence"], 0.5)
        self.assertLessEqual(annotation["confidence"], 0.95)
        applied = producer.apply_tenuto_annotations(original, found["annotations"])
        self.assertEqual(original, before, "applying must not mutate the input")
        self.assertEqual(applied["measures"][0]["events"][0]["articulations"], ["tenuto"])
        # Other event fields are untouched and no bogus observation kind appears.
        untouched = applied["measures"][0]["events"][0]
        self.assertEqual(untouched["bbox"], original["measures"][0]["events"][0]["bbox"])
        out = producer.assemble_observations(applied, [], [], float(self.W), float(self.H), 14.0,
                                             tenuto_findings=found)
        self.assertEqual(out["observations"], [])
        self.assertEqual(out["measures"][0]["events"][0]["articulations"], ["tenuto"])

    def test_required_ledger_line_is_not_tenuto(self):
        try:
            import cv2
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        image = self._image()
        # E4 on the bottom staff line and A3 below it: A3 requires ledger lines at
        # C4 (y=100) and A3 (y=114).  The C4 ledger sits even closer below the E4
        # head than a tenuto would, so only ledger rejection can separate them.
        cv2.ellipse(image, (200, 86), (11, 7), 0, 0, 360, 0, -1)
        cv2.ellipse(image, (200, 114), (11, 7), 0, 0, 360, 0, -1)
        cv2.line(image, (183, 100), (217, 100), 0, 2)  # required C4 ledger line
        cv2.line(image, (183, 114), (217, 114), 0, 2)  # A3 ledger through the head
        result = self._result(self._note("e4", 200, 86), self._note("a3", 200, 114))
        found = self._detect(result, image)
        self.assertEqual(found["annotations"], [], found)

    def test_notehead_fragment_and_beam_are_not_tenuto(self):
        try:
            import cv2
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        image = self._image()
        # A lower note on a staff row is split by staff-row removal; its top
        # sliver sits right below the note above and must never become tenuto.
        cv2.ellipse(image, (200, 55), (11, 7), 0, 0, 360, 0, -1)
        cv2.ellipse(image, (200, 72), (13, 8), 0, 0, 360, 0, -1)
        # A thick short beam above the staff is too thick and not below a head.
        cv2.rectangle(image, (120, 20), (179, 27), 0, -1)
        result = self._result(self._note("above", 200, 55), self._note("on_line", 200, 72))
        found = self._detect(result, image)
        self.assertEqual(found["annotations"], [], found)

    def test_unison_noteheads_sharing_one_tenuto_bind_to_the_left_head(self):
        try:
            import cv2
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        image = self._image()
        cv2.ellipse(image, (190, 72), (9, 7), 0, 0, 360, 0, -1)
        cv2.ellipse(image, (210, 72), (9, 7), 0, 0, 360, 0, -1)
        cv2.line(image, (181, 82), (219, 82), 0, 2)  # one stroke spans both unison heads
        result = self._result(self._note("nLeft", 190, 72, 9, 7), self._note("nRight", 210, 72, 9, 7))
        found = self._detect(result, image)
        self.assertEqual(1, len(found["annotations"]), found)
        self.assertEqual("nLeft", found["annotations"][0]["event_id"])

    def test_tenuto_token_is_not_duplicated_when_applied_twice(self):
        original = self._result(self._note("n001", 200, 72))
        first = producer.apply_tenuto_annotations(original, [
            {"event_id": "n001", "value": "tenuto", "bbox": [0.0, 0.8, 0.1, 0.9], "confidence": 0.9},
        ])
        second = producer.apply_tenuto_annotations(first, [
            {"event_id": "n001", "value": "tenuto", "bbox": [0.0, 0.8, 0.1, 0.9], "confidence": 0.9},
        ])
        self.assertEqual(second["measures"][0]["events"][0]["articulations"], ["tenuto"])
        self.assertNotIn("articulations", original["measures"][0]["events"][0])


class AccentAnnotationTests(unittest.TestCase):
    """RFC-2026-020 printed accent: tiny '>' beside right-finger i -> event.articulations."""

    W, H, ST, SB = 600, 160, 30.0, 86.0

    def _write_png(self, image):
        import tempfile
        from pathlib import Path
        import cv2

        handle = tempfile.NamedTemporaryFile(suffix=".png", delete=False)
        handle.close()
        cv2.imwrite(handle.name, image)
        return Path(handle.name)

    def _image(self, accent=True):
        import cv2
        import numpy as np

        image = np.full((self.H, self.W), 255, np.uint8)
        if accent:
            pts = np.array([[100, 41], [114, 47], [100, 54]], np.int32)
            cv2.fillPoly(image, [pts], 0)
        return image

    def _measure(self, *, finger="i", articulations=None, centre=97.0):
        event = {
            "id": "n1", "kind": "note", "rest": False, "voice": "1",
            "finger_right": finger,
            "bbox": [(centre - 12) / self.W, 0.20, (centre + 12) / self.W, 0.30],
        }
        if articulations is not None:
            event["articulations"] = list(articulations)
        return [{"number": 1, "events": [event]}]

    def _annotate(self, measures, image):
        path = self._write_png(image)
        uncertainties = []
        semantic_producer._annotate_accent_fields(
            measures, image_path=path, width=float(self.W), height=float(self.H),
            staff_top=self.ST, staff_bottom=self.SB, extra_uncertainties=uncertainties,
        )
        return uncertainties

    def test_small_right_pointing_wedge_binds_to_finger_i_event(self):
        try:
            import cv2  # noqa: F401
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        measures = self._measure()
        uncertainties = self._annotate(measures, self._image())
        self.assertEqual(["accent"], measures[0]["events"][0]["articulations"])
        self.assertEqual([], uncertainties)

    def test_reuses_existing_articulation_list_instead_of_overwriting(self):
        try:
            import cv2  # noqa: F401
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        measures = self._measure(articulations=["tenuto"])
        self._annotate(measures, self._image())
        self.assertEqual(["tenuto", "accent"], measures[0]["events"][0]["articulations"])

    def test_wedge_without_finger_i_is_left_unbound(self):
        try:
            import cv2  # noqa: F401
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        measures = self._measure(finger=None)
        self._annotate(measures, self._image())
        self.assertNotIn("articulations", measures[0]["events"][0])

    def test_square_is_not_an_accent(self):
        try:
            import cv2
            import numpy as np
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        image = np.full((self.H, self.W), 255, np.uint8)
        cv2.rectangle(image, (100, 41), (114, 54), 0, -1)
        measures = self._measure()
        self._annotate(measures, image)
        self.assertNotIn("articulations", measures[0]["events"][0])

    def test_already_accent_is_not_duplicated_and_is_recorded(self):
        try:
            import cv2  # noqa: F401
        except ImportError:
            self.skipTest("cv2/numpy unavailable")
        measures = self._measure(articulations=["accent"])
        uncertainties = self._annotate(measures, self._image())
        self.assertEqual(["accent"], measures[0]["events"][0]["articulations"])
        self.assertEqual(1, len(uncertainties))
