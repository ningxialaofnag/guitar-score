#!/usr/bin/env python3
"""Unit tests for the partial p000-s04 rhythm/voice/inherited-meter scorer."""
from __future__ import annotations

import copy
import json
import tempfile
import unittest
from pathlib import Path

from score_d053_s04_rhythm_truth import NOTE_FIELDS, score_document


HERE = Path(__file__).resolve().parent
TRUTH = HERE / "truth-p000-s04-rhythm.json"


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
    for ordinal, measure in enumerate(system["measures"], start=1):
        events = []
        for index in measure["note_global_indices"]:
            note = system["notes"][index]
            events.append({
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
                "tuplet": copy.deepcopy(note["tuplet"]),
                "grace": note["grace"],
                "bbox": [0.0, 0.0, 1.0, 1.0],
                "confidence": 0.99,
            })
        measures.append({
            "number": ordinal,
            "barline_end": "unknown",
            # Match the real s04 shape: m1 carries the active meter; later
            # measures have attributes=null because no signature is reprinted.
            "attributes": (
                {"time": dict(measure["effective_meter"])}
                if ordinal == 1
                else None
            ),
            "events": events,
            "warnings": [],
        })
    return {
        "schema_version": "recognition.line_result/1.1",
        "system_id": "p000-s04",
        "crop_sha256": "synthetic-for-unit-test-not-real-result",
        "model_id": "synthetic",
        "model_version": "synthetic",
        "prompt_version": "synthetic",
        "clef": {"sign": "G", "line": 2, "octave_change": 0},
        "key": None,
        "time": dict(truth["system_initial_meter"]),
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
            path = Path(directory) / "p000-s04.json"
            path.write_text(json.dumps(candidate), encoding="utf-8")
            return score_document(self.truth, self.truth_bytes, path)

    def mutate_event(self, index: int, field: str, value: object) -> dict:
        candidate = copy.deepcopy(self.base)
        flat = [event for measure in candidate["measures"] for event in measure["events"]]
        flat[index][field] = value
        return candidate

    def test_exact_61_notes_all_seven_rhythm_fields_and_effective_meters(self):
        report = self.score(self.base)
        summary = report["summary"]
        self.assertEqual(summary["truth_notes_total"], 61)
        self.assertEqual(summary["candidate_note_events_total"], 61)
        self.assertEqual(summary["pitch_exact"], 61)
        self.assertEqual(summary["measure_exact"], 61)
        for field in NOTE_FIELDS:
            self.assertEqual(summary[f"{field}_exact"], 61, field)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 61)
        self.assertTrue(summary["all_adjudicated_meter_assignments_exact"])
        self.assertTrue(summary["visible_rest_absence_exact"])
        self.assertTrue(summary["scoring_complete_for_adjudicated_fields"])
        self.assertEqual(summary["measure_meter_exact_total"], 3)
        meters = report["system"]["measure_meters"]
        self.assertEqual(meters[1]["actual_explicit_time_in_measure_attributes"], None)
        self.assertEqual(meters[2]["actual_effective_meter_resolution"],
                         "carried_forward_from_initial_or_last_explicit_measure_time")

    def test_wrong_type_is_counted_alone_and_cannot_pass_all_rhythm(self):
        report = self.score(self.mutate_event(0, "type", "eighth"))
        summary = report["summary"]
        self.assertEqual(summary["type_exact"], 60)
        self.assertEqual(summary["duration_exact"], 61)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 60)
        self.assertIn("type", report["system"]["non_exact_notes"][0]["failed_fields"])

    def test_wrong_duration_is_counted_even_when_type_matches(self):
        report = self.score(self.mutate_event(0, "duration", "1/4"))
        summary = report["summary"]
        self.assertEqual(summary["type_exact"], 61)
        self.assertEqual(summary["duration_exact"], 60)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 60)

    def test_wrong_onset_rational_is_counted(self):
        report = self.score(self.mutate_event(1, "onset", "1/3"))
        summary = report["summary"]
        self.assertEqual(summary["onset_exact"], 60)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 60)

    def test_wrong_voice_on_second_voice_and_wrong_grace_are_independent(self):
        candidate = self.mutate_event(1, "voice", "1")
        candidate["measures"][0]["events"][0]["grace"] = True
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["voice_exact"], 60)
        self.assertEqual(summary["grace_exact"], 60)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 59)
        failed = {
            row["truth_index"]: set(row["failed_fields"])
            for row in report["system"]["non_exact_notes"]
        }
        self.assertIn("voice", failed[1])
        self.assertIn("grace", failed[0])

    def test_wrong_dots_or_tuplet_cannot_hide_behind_correct_type_duration(self):
        candidate = self.mutate_event(4, "dots", 1)
        candidate["measures"][0]["events"][8]["tuplet"] = None
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["type_exact"], 61)
        self.assertEqual(summary["duration_exact"], 61)
        self.assertEqual(summary["dots_exact"], 60)
        self.assertEqual(summary["tuplet_exact"], 60)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 59)

    def test_null_tuplets_and_triplet_tuplets_are_both_exact_on_same_run(self):
        report = self.score(self.base)
        self.assertEqual(report["summary"]["tuplet_exact"], 61)
        candidate = self.mutate_event(0, "tuplet", {"actual": 3, "normal": 2})
        report = self.score(candidate)
        self.assertEqual(report["summary"]["tuplet_exact"], 60)
        self.assertEqual(report["summary"]["all_adjudicated_note_fields_exact"], 60)

    def test_equivalent_fraction_spelling_is_equal(self):
        candidate = copy.deepcopy(self.base)
        first = candidate["measures"][0]["events"][0]
        first["duration"] = "2/16"
        first["onset"] = "0/5"
        report = self.score(candidate)
        self.assertEqual(report["summary"]["duration_exact"], 61)
        self.assertEqual(report["summary"]["onset_exact"], 61)

    def test_uncertain_candidate_remains_in_denominator(self):
        candidate = copy.deepcopy(self.base)
        candidate["uncertainties"] = [{
            "id": "synthetic-review-item",
            "event_id": "n005",
            "reason": "unit-test-only",
        }]
        report = self.score(candidate)
        self.assertEqual(report["summary"]["candidate_uncertainties_total"], 1)
        self.assertEqual(report["summary"]["truth_notes_total"], 61)
        self.assertEqual(report["summary"]["all_adjudicated_note_fields_exact"], 61)
        self.assertFalse(report["summary"]["acceptance_claimed"])

    def test_wrong_pitch_cannot_be_masked_by_correct_rhythm(self):
        report = self.score(self.mutate_event(0, "step", "D"))
        summary = report["summary"]
        self.assertEqual(summary["pitch_wrong"], 1)
        for field in NOTE_FIELDS:
            self.assertEqual(summary[f"{field}_exact"], 60, field)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 60)

    def test_missing_note_stays_in_61_note_denominator(self):
        candidate = copy.deepcopy(self.base)
        del candidate["measures"][0]["events"][0]
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["truth_notes_total"], 61)
        self.assertEqual(summary["pitch_missing"], 1)
        for field in NOTE_FIELDS:
            self.assertEqual(summary[f"{field}_exact"], 60, field)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 60)

    def test_extra_rest_is_reported_not_ignored(self):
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
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["candidate_rest_events_total"], 1)
        self.assertFalse(summary["visible_rest_absence_exact"])
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 61)

    def test_wrong_one_measure_meter_is_separate_from_initial_meter(self):
        candidate = copy.deepcopy(self.base)
        candidate["measures"][1]["attributes"] = {"time": {"beats": 3, "beat_type": 4}}
        candidate["measures"][2]["attributes"] = {"time": {"beats": 2, "beat_type": 4}}
        report = self.score(candidate)
        summary = report["summary"]
        self.assertTrue(summary["system_initial_meter_exact"])
        self.assertFalse(summary["all_measure_meters_exact"])
        self.assertFalse(summary["all_adjudicated_meter_assignments_exact"])
        self.assertEqual(summary["measure_meter_exact_total"], 2)
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 61)

    def test_wrong_top_initial_meter_is_separate_from_per_measure_meters(self):
        candidate = copy.deepcopy(self.base)
        candidate["time"] = {"beats": 4, "beat_type": 4}
        report = self.score(candidate)
        summary = report["summary"]
        self.assertFalse(summary["system_initial_meter_exact"])
        self.assertTrue(summary["all_measure_meters_exact"])
        self.assertFalse(summary["all_adjudicated_meter_assignments_exact"])
        self.assertEqual(summary["all_adjudicated_note_fields_exact"], 61)

    def test_truth_scope_is_only_s04_and_disclaims_full_acceptance(self):
        report = self.score(self.base)
        self.assertEqual(report["previously_adjudicated_rhythm_system_ids"], [
            "p000-s01", "p000-s02", "p000-s03",
        ])
        self.assertEqual(report["unadjudicated_rhythm_system_ids"], [])
        self.assertFalse(report["meter_visible_in_crop"])
        self.assertEqual(report["visible_printed_meters"], [])
        self.assertEqual(
            report["scope"],
            "blind_image_adjudicated_rhythm_voice_and_inherited_effective_meter_fields_for_"
            "p000_s04_only_not_full_score_not_G-A",
        )
        self.assertFalse(report["full_field_accuracy_claim"])
        self.assertFalse(report["GA_G_B_claimed"])
        self.assertFalse(report["summary"]["acceptance_claimed"])


if __name__ == "__main__":
    unittest.main()
