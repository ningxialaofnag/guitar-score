#!/usr/bin/env python3
"""Regression tests for the narrow raw pitch-vote corrections."""
from __future__ import annotations

import importlib.util
import unittest
from pathlib import Path


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
RUNNER = REPO / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v12/run_v12.py"
SPEC = importlib.util.spec_from_file_location("v12_pitch_vote_rules", RUNNER)
assert SPEC and SPEC.loader
runner = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(runner)


class PitchVoteRuleTests(unittest.TestCase):
    def test_outside_direct_attribute_token_centroid_consensus_overrides_grid(self):
        votes = {
            "S": "E6", "G": "E6", "A": "F6",
            "R": "E6", "T": "F6", "C": "F6",
        }
        self.assertEqual(
            runner.resolve_outside_staff_pitch(votes),
            ("F6", "outside_direct_position_consensus_over_grid"),
        )

    def test_outside_without_exact_consensus_keeps_grid(self):
        votes = {
            "S": "C6", "G": "C6", "A": "D6",
            "R": "C6", "T": "D6", "C": "C6",
        }
        self.assertEqual(runner.resolve_outside_staff_pitch(votes), ("C6", None))

    def test_existing_outside_unanimous_override_is_preserved(self):
        votes = {
            "S": "C6", "G": "D6", "A": "D6",
            "R": "D6", "T": "D6", "C": "D6",
        }
        self.assertEqual(
            runner.resolve_outside_staff_pitch(votes),
            ("D6", "outside_unanimous_override"),
        )

    def test_inside_sat_against_grc_uses_direct_position_consensus(self):
        votes = {
            "S": "E4", "G": "D4", "A": "E4",
            "R": "D4", "T": "E4", "C": "D4",
        }
        self.assertEqual(
            runner.resolve_inside_staff_pitch(votes, "D4"),
            ("E4", "inside_direct_position_consensus_over_center_grid"),
        )

    def test_inside_without_exact_split_keeps_existing_majority(self):
        votes = {
            "S": "A3", "G": "A3", "A": "A3",
            "R": "G3", "T": "A3", "C": "A3",
        }
        self.assertEqual(runner.resolve_inside_staff_pitch(votes, "A3"), ("A3", None))

    def test_only_low_confidence_outside_whole_candidate_is_rejected(self):
        top, bot, sp = 100.0, 200.0, 10.0
        bogus = {"cls": "note_whole", "conf": 0.191, "y": 60.0}
        self.assertTrue(runner.is_low_conf_outside_whole(bogus, top, bot, sp))
        self.assertFalse(
            runner.is_low_conf_outside_whole({**bogus, "conf": 0.25}, top, bot, sp)
        )
        self.assertFalse(
            runner.is_low_conf_outside_whole({**bogus, "cls": "note_half"}, top, bot, sp)
        )
        self.assertFalse(
            runner.is_low_conf_outside_whole({**bogus, "y": 150.0}, top, bot, sp)
        )


if __name__ == "__main__":
    unittest.main()
