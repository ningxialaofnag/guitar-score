#!/usr/bin/env python3
from __future__ import annotations

import json
import tempfile
import unittest
from pathlib import Path

import score_d053_field_truth as score


def truth_document() -> dict:
    return {
        "schema": score.TRUTH_SCHEMA,
        "scope": score.TRUTH_SCOPE,
        "reference_transcription_sha256": "1" * 64,
        "final_notes_sha256": "2" * 64,
        "pitch_truth_file_sha256": "3" * 64,
        "adjudicated_fields": [
            "system_order", "pitched_note_order", "pitch_step_alter_octave",
            "printed_measure_assignment",
        ],
        "not_adjudicated_fields": ["duration", "onset", "voice", "tie", "slur"],
        "systems": [{
            "system_id": "p000-s01",
            "page_number": 1,
            "order_in_page": 1,
            "printed_measures": ["1", "2"],
            "notes": [
                {"index": 0, "pitch": "D6", "printed_measure": "1"},
                {"index": 1, "pitch": "C6", "printed_measure": "2"},
            ],
        }],
    }


def result_document(notes: list[dict], uncertainties: list | None = None) -> dict:
    return {
        "schema_version": score.RESULT_SCHEMA,
        "system_id": "p000-s01",
        "crop_sha256": "a" * 64,
        "model_id": "m",
        "model_version": "v",
        "prompt_version": "p",
        "measures": notes,
        "uncertainties": uncertainties or [],
    }


def note_event(event_id: str, step: str, alter: int, octave: int) -> dict:
    return {
        "id": event_id, "kind": "note", "step": step,
        "alter": alter, "octave": octave,
    }


class FieldTruthScoreTest(unittest.TestCase):
    def score(self, doc: dict) -> dict:
        with tempfile.TemporaryDirectory() as tmp:
            results = Path(tmp)
            (results / "p000-s01.json").write_text(json.dumps(doc), encoding="utf-8")
            truth = truth_document()
            return score.score_documents(
                truth,
                json.dumps(truth).encode("utf-8"),
                results,
            )

    def test_only_known_fields_are_counted(self):
        report = self.score(result_document([
            {"number": 1, "events": [
                note_event("n1", "D", 0, 6),
                {"id": "r1", "kind": "rest", "step": None, "alter": None, "octave": None},
            ]},
            {"number": 2, "events": [note_event("n2", "C", 0, 6)]},
        ]))
        row = report["systems"][0]
        self.assertEqual(row["pitch_exact"], 2)
        self.assertEqual(row["measure_exact"], 2)
        self.assertEqual(row["all_adjudicated_note_fields_exact"], 2)
        self.assertTrue(row["pitched_note_order_exact"])
        self.assertFalse(report["full_field_accuracy_claim"])
        self.assertIn("duration", report["not_adjudicated_fields"])
        self.assertNotIn("duration", report["adjudicated_fields"])

    def test_wrong_pitch_is_not_maskable_by_correct_measure(self):
        report = self.score(result_document([
            {"number": 1, "events": [note_event("n1", "D", 0, 5)]},
            {"number": 2, "events": [note_event("n2", "C", 0, 6)]},
        ]))
        row = report["systems"][0]
        self.assertEqual((row["pitch_exact"], row["pitch_wrong"]), (1, 1))
        self.assertEqual((row["measure_exact"], row["measure_wrong"]), (2, 0))
        self.assertEqual(row["all_adjudicated_note_fields_exact"], 1)

    def test_wrong_measure_is_not_maskable_by_correct_pitch(self):
        report = self.score(result_document([
            {"number": 1, "events": [
                note_event("n1", "D", 0, 6), note_event("n2", "C", 0, 6),
            ]},
        ]))
        row = report["systems"][0]
        self.assertEqual((row["pitch_exact"], row["measure_exact"]), (2, 1))
        self.assertEqual(row["measure_wrong"], 1)
        self.assertEqual(row["all_adjudicated_note_fields_exact"], 1)

    def test_missing_and_extra_are_kept_in_score(self):
        report = self.score(result_document([
            {"number": 1, "events": [note_event("n1", "D", 0, 6)]},
            {"number": 2, "events": [note_event("x1", "C", 0, 6), note_event("x2", "E", 0, 6)]},
        ]))
        row = report["systems"][0]
        self.assertEqual(row["truth_notes"], 2)
        self.assertEqual(row["candidate_note_events"], 3)
        self.assertEqual((row["pitch_exact"], row["pitch_wrong"]), (2, 0))
        self.assertEqual(row["pitch_extra"], 1)
        self.assertFalse(row["pitched_note_order_exact"])

    def test_uncertainty_does_not_exclude_a_correct_value(self):
        report = self.score(result_document([
            {"number": 1, "events": [note_event("n1", "D", 0, 6)]},
            {"number": 2, "events": [note_event("n2", "C", 0, 6)]},
        ], uncertainties=[{"id": "u1"}]))
        row = report["systems"][0]
        self.assertEqual(row["candidate_uncertainties_total"], 1)
        self.assertEqual(row["pitch_exact"], 2)
        self.assertEqual(row["all_adjudicated_note_fields_exact"], 2)

    def test_sharp_spelling_is_compared_not_enharmonicised(self):
        self.assertEqual(score.pitch_token(note_event("x", "D", 1, 4)), "D#4")
        self.assertEqual(score.pitch_token(note_event("x", "E", -1, 4)), "Eb4")
        self.assertNotEqual(score.pitch_token(note_event("x", "D", 1, 4)), "Eb4")


if __name__ == "__main__":
    unittest.main()
