#!/usr/bin/env python3
"""Unit tests for the partial p004-s02 rhythm/voice scorer."""
from __future__ import annotations

import copy
import json
import tempfile
import unittest
from pathlib import Path

from score_d053_p004s02_rhythm_voice_truth import NOTE_FIELDS, score_document


HERE = Path(__file__).resolve().parent
TRUTH = HERE / "truth-p004-s02-rhythm-voice.json"


def candidate_from_truth(truth: dict) -> dict:
    measures = []
    for measure_ordinal in range(1, 3):
        events = []
        for note in (n for n in truth["notes"] if n["measure_ordinal"] == measure_ordinal):
            column = note["column_ordinal"]
            rank = note["column_notehead_rank_in_voice"]
            x = 0.05 + (column - 1) * 0.015
            if note["voice"] == "2":
                # Measure 1's lower quarter shares the column-1 low notehead.
                # Measure 2's half is a separate hollow head aligned with column 1.
                x = 0.05
                y = 0.26 if measure_ordinal == 1 else 0.35
            else:
                y = 0.20 + (rank - 1) * 0.03
            event = {
                "id": f"e{note['index']:03d}",
                "kind": "note",
                "step": "A",
                "alter": 0,
                "octave": 3,
                "rest": False,
                "type": note["type"],
                "duration": note["duration"],
                "dots": note["dots"],
                "onset": note["onset"],
                "voice": note["voice"],
                "grace": note["grace"],
                "tuplet": copy.deepcopy(note["tuplet"]),
                "staff": 1,
                "tie": None,
                "slur": None,
                "bbox": [x, y, x + 0.008, y + 0.03],
                "confidence": 0.99,
            }
            events.append(event)
        measures.append({
            "number": measure_ordinal,
            "barline_end": "unknown",
            "attributes": None,
            "events": events,
            "warnings": [],
        })
    return {
        "schema_version": "recognition.line_result/1.1",
        "system_id": "p004-s02",
        "crop_sha256": "synthetic-for-unit-test-not-real-result",
        "model_id": "synthetic",
        "model_version": "synthetic",
        "prompt_version": "synthetic",
        "clef": {"sign": "G", "line": 2, "octave_change": 0},
        "key": None,
        "time": {"beats": 2, "beat_type": 4},
        "measures": measures,
        "uncertainties": [],
        "observations": [],
    }


class P004S02RhythmVoiceScoreTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.truth_bytes = TRUTH.read_bytes()
        cls.truth = json.loads(cls.truth_bytes)
        cls.base = candidate_from_truth(cls.truth)

    def score(self, candidate: dict) -> dict:
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "p004-s02.json"
            path.write_text(json.dumps(candidate), encoding="utf-8")
            return score_document(self.truth, self.truth_bytes, path)

    def flat(self, candidate: dict) -> list[dict]:
        return [event for measure in candidate["measures"] for event in measure["events"]]

    def event_by_truth_index(self, candidate: dict, index: int) -> dict:
        return next(event for event in self.flat(candidate) if event["id"] == f"e{index:03d}")

    def test_exact_99_events_in_two_voices_scores_all_fields(self):
        report = self.score(self.base)
        summary = report["summary"]
        self.assertEqual(summary["truth_note_events_total"], 99)
        self.assertEqual(summary["actual_note_events_total"], 99)
        self.assertEqual(summary["truth_note_events_by_voice"], {"1": 97, "2": 2})
        self.assertEqual(summary["matched_expected_events_by_voice"], {"1": 97, "2": 2})
        self.assertEqual(summary["missing_expected_events"], 0)
        self.assertEqual(summary["extra_actual_events"], 0)
        for field in NOTE_FIELDS:
            self.assertEqual(summary[f"{field}_exact"], 99, field)
        self.assertEqual(summary["all_adjudicated_fields_exact"], 99)
        self.assertEqual(summary["all_adjudicated_fields_exact_rate_of_truth"], 1.0)
        self.assertEqual(report["system"]["per_measure"][0]["actual_note_columns_by_x"], 24)
        self.assertEqual(report["system"]["per_measure"][1]["actual_note_columns_by_x"], 24)
        self.assertFalse(summary["acceptance_claimed"])

    def test_real_shape_upper_97_only_missing_shared_quarter_and_separate_half(self):
        candidate = copy.deepcopy(self.base)
        for measure in candidate["measures"]:
            measure["events"] = [e for e in measure["events"] if str(e["voice"]) != "2"]
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["actual_note_events_total"], 97)
        self.assertEqual(summary["matched_expected_events"], 97)
        self.assertEqual(summary["missing_expected_events"], 2)
        self.assertEqual(summary["extra_actual_events"], 0)
        self.assertEqual(summary["missing_expected_events_by_voice"], {"1": 0, "2": 2})
        self.assertEqual(summary["truth_note_events_by_voice"], {"1": 97, "2": 2})
        for field in NOTE_FIELDS:
            self.assertEqual(summary[f"{field}_exact"], 97, field)
            self.assertEqual(summary[f"{field}_rate_of_truth"], 0.979798, field)
        self.assertEqual(summary["all_adjudicated_fields_exact"], 97)
        self.assertEqual(summary["all_adjudicated_fields_exact_rate_of_truth"], 0.979798)
        missing = report["system"]["missing_expected_notes"]
        self.assertEqual([row["truth_index"] for row in missing], [49, 98])
        self.assertEqual([row["measure_ordinal"] for row in missing], [1, 2])
        self.assertEqual([row["expected"]["type"] for row in missing], ["quarter", "half"])
        self.assertEqual([row["expected"]["duration"] for row in missing], ["1", "2"])
        self.assertTrue(all(row["truth_voice"] == "2" and row["expected"]["onset"] == "0" for row in missing))
        self.assertEqual(report["system"]["per_measure"][0]["actual_note_columns_by_x"], 24)
        self.assertEqual(report["system"]["per_measure"][1]["actual_note_columns_by_x"], 24)
        self.assertFalse(report["full_field_accuracy_claim"])
        self.assertFalse(report["GA_G_B_claimed"])
        self.assertFalse(report["acceptance_claimed"])

    def test_voice_two_at_same_bbox_as_lower_shared_notehead_is_separate(self):
        candidate = copy.deepcopy(self.base)
        lower = self.event_by_truth_index(candidate, 49)
        upper_low = self.event_by_truth_index(candidate, 2)
        self.assertEqual(lower["bbox"], upper_low["bbox"])
        report = self.score(candidate)
        self.assertEqual(report["summary"]["matched_expected_events_by_voice"], {"1": 97, "2": 2})
        self.assertEqual(report["summary"]["all_adjudicated_fields_exact"], 99)

    def test_measure_2_half_is_separate_low_event_aligned_with_column_1(self):
        candidate = copy.deepcopy(self.base)
        lower = self.event_by_truth_index(candidate, 98)
        upper_first = self.event_by_truth_index(candidate, 50)
        self.assertEqual(lower["bbox"][2] - lower["bbox"][0], upper_first["bbox"][2] - upper_first["bbox"][0])
        self.assertNotEqual(lower["bbox"][1], upper_first["bbox"][1])
        report = self.score(candidate)
        self.assertEqual(report["summary"]["all_adjudicated_fields_exact"], 99)

    def test_wrong_lower_duration_is_failure_even_when_type_voice_match(self):
        candidate = copy.deepcopy(self.base)
        self.event_by_truth_index(candidate, 49)["duration"] = "1/2"
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["type_exact"], 99)
        self.assertEqual(summary["voice_exact"], 99)
        self.assertEqual(summary["duration_exact"], 98)
        self.assertEqual(summary["all_adjudicated_fields_exact"], 98)
        self.assertEqual(report["system"]["non_exact_notes"][0]["failed_fields"], ["duration"])

    def test_wrong_voice_on_lower_quarter_causes_extra_and_missing(self):
        candidate = copy.deepcopy(self.base)
        self.event_by_truth_index(candidate, 49)["voice"] = "1"
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["missing_expected_events"], 1)
        self.assertEqual(summary["missing_expected_events_by_voice"], {"1": 0, "2": 1})
        self.assertEqual(summary["extra_actual_events"], 1)
        self.assertEqual(summary["voice_exact"], 98)
        self.assertEqual(summary["all_adjudicated_fields_exact"], 98)

    def test_wrong_tuplet_on_one_upper_event_scores_tuplet_failure(self):
        candidate = copy.deepcopy(self.base)
        self.event_by_truth_index(candidate, 0)["tuplet"] = None
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["tuplet_exact"], 98)
        self.assertEqual(summary["all_adjudicated_fields_exact"], 98)
        self.assertEqual(report["system"]["non_exact_notes"][0]["failed_fields"], ["tuplet"])

    def test_missing_one_chord_notehead_stays_in_99_event_denominator(self):
        candidate = copy.deepcopy(self.base)
        measure = candidate["measures"][0]
        measure["events"] = [e for e in measure["events"] if e["id"] != "e001"]
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["actual_note_events_total"], 98)
        self.assertEqual(summary["matched_expected_events"], 98)
        self.assertEqual(summary["missing_expected_events"], 1)
        self.assertEqual(summary["missing_expected_events_by_voice"], {"1": 1, "2": 0})
        self.assertEqual(summary["all_adjudicated_fields_exact"], 98)

    def test_extra_note_in_existing_column_is_reported_not_ignored(self):
        candidate = copy.deepcopy(self.base)
        extra = copy.deepcopy(self.event_by_truth_index(candidate, 1))
        extra["id"] = "e999"
        candidate["measures"][0]["events"].append(extra)
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["actual_note_events_total"], 100)
        self.assertEqual(summary["matched_expected_events"], 99)
        self.assertEqual(summary["extra_actual_events"], 1)
        self.assertIn(report["system"]["extra_actual_notes"][0]["candidate_id"], {"e002", "e999"})

    def test_equivalent_fraction_spelling_is_equal(self):
        candidate = copy.deepcopy(self.base)
        first = self.event_by_truth_index(candidate, 0)
        first["duration"] = "2/24"
        first["onset"] = "0/5"
        report = self.score(candidate)
        self.assertEqual(report["summary"]["duration_exact"], 99)
        self.assertEqual(report["summary"]["onset_exact"], 99)

    def test_uncertainties_never_remove_truth_events_from_denominator(self):
        candidate = copy.deepcopy(self.base)
        for measure in candidate["measures"]:
            measure["events"] = [e for e in measure["events"] if str(e["voice"]) != "2"]
        candidate["uncertainties"] = [{"id": "synthetic-review", "event_id": "e000", "reason": "unit-test-only"}]
        report = self.score(candidate)
        summary = report["summary"]
        self.assertEqual(summary["candidate_uncertainties_total"], 1)
        self.assertFalse(summary["uncertainties_excluded_from_denominator"])
        self.assertEqual(summary["truth_note_events_total"], 99)
        self.assertEqual(summary["missing_expected_events"], 2)
        self.assertEqual(summary["all_adjudicated_fields_exact_rate_of_truth"], 0.979798)

    def test_no_pitch_meter_or_full_accuracy_claim(self):
        report = self.score(self.base)
        self.assertEqual(report["scope"], "blind_image_adjudicated_rhythm_voice_for_p004_s02_only_not_full_score_not_G-A")
        self.assertFalse(report["summary"]["printed_meter_adjudicated"])
        self.assertFalse(report["summary"]["pitch_truth_adjudicated"])
        self.assertFalse(report["full_field_accuracy_claim"])
        self.assertFalse(report["GA_G_B_claimed"])
        self.assertFalse(report["acceptance_claimed"])
        self.assertIn("pitch", report["unadjudicated_fields"])
        self.assertIn("printed_meter", report["unadjudicated_fields"])


if __name__ == "__main__":
    unittest.main()
