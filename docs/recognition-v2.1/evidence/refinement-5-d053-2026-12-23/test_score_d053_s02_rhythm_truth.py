#!/usr/bin/env python3
"""Unit tests for the partial p000-s02 rhythm/voice scorer."""
from __future__ import annotations

import copy
import json
import tempfile
import unittest
from pathlib import Path

from score_d053_s02_rhythm_truth import NOTE_FIELDS, score_document


HERE = Path(__file__).resolve().parent
TRUTH = HERE / "truth-p000-s02-rhythm.json"


def note_fields(pitch: str) -> dict[str, object]:
    step = pitch[0]
    rest = pitch[1:]
    alter = 0
    while rest and rest[0] in "#b":
        alter += 1 if rest[0] == "#" else -1
        rest = rest[1:]
    return {
        "kind": "note",
        "step": step,
        "alter": alter,
        "octave": int(rest),
        "rest": False,
    }


def candidate_from_truth(truth: dict) -> dict:
    system = truth["systems"][0]
    measures = []
    cursor = 0
    for ordinal, measure in enumerate(system["measures"], start=1):
        events = []
        for index in measure["note_global_indices"]:
            note = system["notes"][index]
            event = {
                "id": f"n{index + 1:03d}",
                **note_fields(note["pitch"]),
                "duration": note["duration"],
                "type": note["type"],
                "dots": note["dots"],
                "voice": note["voice"],
                "staff": 1,
                "onset": note["onset"],
                "tie": None,
                "slur": None,
                "tuplet": note["tuplet"],
                "grace": note["grace"],
                "bbox": [0.0, 0.0, 1.0, 1.0],
                "confidence": 0.99,
            }
            events.append(event)
            cursor += 1
        measures.append({
            "number": ordinal,
            "barline_end": "unknown",
            "attributes": None,
            "events": events,
            "warnings": [],
        })
    return {
        "schema_version": "recognition.line_result/1.1",
        "system_id": "p000-s02",
        "crop_sha256": "synthetic-for-unit-test-not-real-result",
        "model_id": "synthetic",
        "model_version": "synthetic",
        "prompt_version": "synthetic",
        "clef": {"sign": "G", "line": 2, "octave_change": 0},
        "key": None,
        "time": dict(truth["page_meter_context"]),
        "measures": measures,
        "uncertainties": [],
        "observations": [],
    }


class RhythmScoreTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.truth_bytes = TRUTH.read_bytes()
        cls.truth = json.loads(cls.truth_bytes)
        cls.base = candidate_from_truth(cls.truth)

    def score(self, candidate: dict) -> dict:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "p000-s02.json"
            path.write_text(json.dumps(candidate), encoding="utf-8")
            return score_document(self.truth, self.truth_bytes, path)

    def mutate_event(self, index: int, field: str, value: object) -> dict:
        candidate = copy.deepcopy(self.base)
        flat = [
            event
            for measure in candidate["measures"]
            for event in measure["events"]
        ]
        flat[index][field] = value
        return candidate

    def test_exact_34_notes_and_all_seven_rhythm_fields(self):
        report = self.score(self.base)
        summary = report["summary"]
        self.assertEqual(summary["truth_notes_total"], 34)
        self.assertEqual(summary["pitch_exact"], 34)
        self.assertEqual(summary["measure_exact"], 34)
        for field in NOTE_FIELDS:
            self.assertEqual(summary[f"{field}_exact"], 34, field)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 34)
        self.assertTrue(summary["page_meter_context_exact"])
        self.assertTrue(summary["visible_rest_absence_exact"])
        self.assertTrue(summary["scoring_complete_for_adjudicated_fields"])

    def test_wrong_type_is_counted_alone_and_cannot_pass_all_rhythm(self):
        report = self.score(self.mutate_event(4, "type", "16th"))
        summary = report["summary"]
        self.assertEqual(summary["type_exact"], 33)
        self.assertEqual(summary["duration_exact"], 34)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 33)
        self.assertIn("type", report["system"]["non_exact_notes"][0]["failed_fields"])

    def test_wrong_duration_is_counted_even_when_type_matches(self):
        report = self.score(self.mutate_event(4, "duration", "1/4"))
        summary = report["summary"]
        self.assertEqual(summary["type_exact"], 34)
        self.assertEqual(summary["duration_exact"], 33)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 33)

    def test_wrong_onset_rational_is_counted(self):
        report = self.score(self.mutate_event(6, "onset", "5/4"))
        summary = report["summary"]
        self.assertEqual(summary["onset_exact"], 33)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 33)

    def test_wrong_voice_and_grace_are_independent_failures(self):
        candidate = self.mutate_event(0, "voice", "2")
        candidate["measures"][0]["events"][1]["grace"] = True
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["voice_exact"], 33)
        self.assertEqual(summary["grace_exact"], 33)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 32)
        failed = {
            row["truth_index"]: set(row["failed_fields"])
            for row in report["system"]["non_exact_notes"]
        }
        self.assertIn("voice", failed[0])
        self.assertIn("grace", failed[1])

    def test_wrong_dots_or_tuplet_cannot_hide_behind_correct_type_duration(self):
        candidate = self.mutate_event(2, "dots", 1)
        candidate["measures"][0]["events"][3]["tuplet"] = {"actual": 3, "normal": 2}
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["type_exact"], 34)
        self.assertEqual(summary["duration_exact"], 34)
        self.assertEqual(summary["dots_exact"], 33)
        self.assertEqual(summary["tuplet_exact"], 33)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 32)

    def test_equivalent_fraction_spelling_is_equal(self):
        candidate = copy.deepcopy(self.base)
        first = candidate["measures"][0]["events"][0]
        first["duration"] = "2/16"
        first["onset"] = "0/5"
        report = self.score(candidate)
        self.assertEqual(report["summary"]["duration_exact"], 34)
        self.assertEqual(report["summary"]["onset_exact"], 34)

    def test_uncertain_candidate_remains_in_denominator(self):
        candidate = copy.deepcopy(self.base)
        candidate["uncertainties"] = [{
            "id": "synthetic-review-item",
            "event_id": "n005",
            "reason": "unit-test-only",
        }]
        report = self.score(candidate)
        self.assertEqual(report["summary"]["candidate_uncertainties_total"], 1)
        self.assertEqual(report["summary"]["truth_notes_total"], 34)
        self.assertEqual(report["summary"]["all_adjudicated_note_fields_exact"], 34)
        self.assertFalse(report["summary"]["acceptance_claimed"])

    def test_wrong_pitch_cannot_be_masked_by_correct_rhythm(self):
        report = self.score(self.mutate_event(0, "step", "E"))
        summary = report["summary"]
        self.assertEqual(summary["pitch_wrong"], 1)
        for field in NOTE_FIELDS:
            self.assertEqual(summary[f"{field}_exact"], 33, field)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 33)

    def test_missing_note_stays_in_34_note_denominator(self):
        candidate = copy.deepcopy(self.base)
        del candidate["measures"][0]["events"][0]
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["truth_notes_total"], 34)
        self.assertEqual(summary["pitch_missing"], 1)
        for field in NOTE_FIELDS:
            self.assertEqual(summary[f"{field}_exact"], 33, field)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 33)

    def test_extra_rest_and_wrong_meter_are_reported_not_ignored(self):
        candidate = copy.deepcopy(self.base)
        candidate["measures"][0]["events"].append({
            "id": "r999",
            "kind": "rest",
            "rest": True,
            "type": "eighth",
            "duration": "1/2",
            "onset": "0",
            "voice": "1",
        })
        candidate["time"] = {"beats": 4, "beat_type": 4}
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["candidate_rest_events_total"], 1)
        self.assertFalse(summary["visible_rest_absence_exact"])
        self.assertFalse(summary["page_meter_context_exact"])
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 34)
        self.assertFalse(report["summary"]["full_field_accuracy_claim"])

    def test_truth_scope_is_only_s02_and_disclaims_full_acceptance(self):
        report = self.score(self.base)
        self.assertEqual(report["previously_adjudicated_rhythm_system_ids"], [
            "p000-s01",
        ])
        self.assertEqual(report["unadjudicated_rhythm_system_ids"], [
            "p000-s03", "p000-s04",
        ])
        self.assertFalse(report["meter_visible_in_crop"])
        self.assertEqual(
            report["page_meter_context_source"],
            "independently blind-read printed 2/4 time signature in p000-s01; "
            "not visible in the p000-s02 crop",
        )
        self.assertEqual(report["scope"],
                         "blind_image_adjudicated_rhythm_fields_for_p000_s02_only_not_full_score_not_G-A")
        self.assertFalse(report["full_field_accuracy_claim"])
        self.assertFalse(report["GA_G_B_claimed"])
        self.assertFalse(report["summary"]["acceptance_claimed"])


if __name__ == "__main__":
    unittest.main()
