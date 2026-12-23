#!/usr/bin/env python3
"""Stdlib-only tests for D-053 raw candidate semantic projection."""
from __future__ import annotations

import copy
import json
from pathlib import Path
import struct
import tempfile
import unittest
import zlib

import semantic_producer as producer

W, H = 1000.0, 100.0


def raw(cls: str, x0: float, y0: float, x1: float, y1: float, *, conf: float = 0.99, **attrs):
    row = {"cls": cls, "conf": conf, "xyxy": [x0, y0, x1, y1]}
    if attrs:
        row["attrs"] = {
            "dots": "<na>", "grace": "<na>", "voice_slot": "1", **attrs,
        }
    return row


def gray_png(
    width: int, height: int, dark_pixels: set[tuple[int, int]],
    gray_values: dict[tuple[int, int], int] | None = None,
) -> bytes:
    """Build a tiny grayscale PNG without adding an image library to tests."""
    gray_values = gray_values or {}
    rows = []
    for y in range(height):
        rows.append(b"\x00" + bytes(
            gray_values.get((x, y), 0 if (x, y) in dark_pixels else 255)
            for x in range(width)
        ))

    def chunk(kind: bytes, data: bytes) -> bytes:
        return (
            struct.pack(">I", len(data)) + kind + data
            + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)
        )

    return (
        b"\x89PNG\r\n\x1a\n"
        + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 0, 0, 0, 0))
        + chunk(b"IDAT", zlib.compress(b"".join(rows)))
        + chunk(b"IEND", b"")
    )


def candidate(index: int, x: float, y: float, group: int, *, width: float = 20.0):
    return {
        "index": index, "pitch": "E4", "source": "base",
        "x": x, "y": y, "group": group,
        "bbox": [x - width / 2, y - 8, x + width / 2, y + 8],
        "det_conf": 0.99, "review": False, "flags": [],
    }


def line(events):
    return {
        "schema_version": "recognition.line_result/1.0",
        "system_id": "p000-s01",
        "crop_sha256": "a" * 64,
        "model_id": "copisteria/copista-28m+v12-geometry",
        "model_version": "v12",
        "prompt_version": "no-llm-prompt/v2.3-v12-s1-adapter",
        "coordinate_space": "line_crop_normalized",
        "clef": {"sign": "G", "line": 2, "octave_change": 0},
        "key": {"fifths": 0, "mode": None},
        "time": {"beats": 4, "beat_type": 4},
        "measures": [{
            "number": 0, "barline_end": "unknown", "attributes": None,
            "events": events, "texts": [], "unknown_symbols": [],
            "warnings": ["milestone_pitch_only"],
        }],
        "uncertainties": [],
    }


def event(eid: str, x: float, y: float):
    return {
        "id": eid, "kind": "note", "step": "E", "alter": 0, "octave": 4,
        "duration": None, "type": None, "dots": 0, "rest": False,
        "grace": False, "voice": "unspecified", "staff": 1, "onset": None,
        "tie": None, "slur": None, "tuplet": None, "notehead": None,
        "finger_left": None, "finger_right": None, "tech": None,
        "bbox": [(x - 10) / W, (y - 8) / H, (x + 10) / W, (y + 8) / H],
        "confidence": 0.99,
    }


def triplet_rows_and_inputs(*, ratio_conf: float = 0.70, printed_meter: bool = True,
                            second_voice_at: int | None = None):
    """Four complete 16th-triplet groups in one 2/4 measure.

    Raw note classes deliberately contradict the two-beam/printed-3 evidence
    (32nd on the first and third notes); one middle raw note row per group is
    absent.  Geometry mirrors the observed p000-s03 structure on a 1000px line.
    """
    xs = [
        80, 125, 170,
        250, 295, 340,
        420, 465, 510,
        590, 635, 680,
    ]
    rows = [
        raw("measure", 0, 20, 1000, 95),
        *( [raw("meterSig_2_4", 10, 10, 30, 90)] if printed_meter else [] ),
    ]
    events, candidates = [], []
    for index, x in enumerate(xs):
        events.append(event(f"n{index + 1:03d}", x, 40))
        # candidate.group is the detector's same-onset column, one per note
        # here; it is not the beamed tuplet group membership.
        candidates.append(candidate(index, x, 40, index))
        if index in (second_voice_at,):
            continue
    for group in range(4):
        members = xs[group * 3:group * 3 + 3]
        rows.append(raw("beam", members[0] - 10, 50, members[-1] + 10, 70, conf=0.99))
        rows.append(raw("tupletNum", members[1] - 6, 5, members[1] + 6, 20, conf=0.99))
        rows.append(raw("tuplet_3", members[1] - 12, 32, members[1] + 12, 48, conf=ratio_conf))
        for member in range(3):
            index = group * 3 + member
            if member == 1:
                continue
            voice = "2" if index == second_voice_at else "1"
            rows.append(raw(
                "note_32nd" if member in (0, 2) else "note_16th",
                xs[index] - 10, 32, xs[index] + 10, 48, voice_slot=voice,
            ))
    if second_voice_at is not None and second_voice_at % 3 != 1:
        rows.append(raw(
            "note_16th", xs[second_voice_at] - 10, 32, xs[second_voice_at] + 10, 48,
            voice_slot="2",
        ))
    return rows, events, candidates


def concurrent_voice_triplet_rows_and_inputs(
    *, printed_meter: bool = True, label_conf: float = 0.99,
    high_voice2_count: int = 2,
):
    """Two independent voices in 2/4: sixteen 32nds and two eighth-triplets.

    The upper voice's first beam has a strong raw voice-slot majority, not a
    unanimous one.  One low group mixes raw note classes and voice slots; the
    raw tuplet_3 box is deliberately weak while the printed tupletNum is
    confident.  The beam geometry mirrors the real s04 two-voice layout.
    """
    high_xs = [*(95 + 30 * i for i in range(8)), *(445 + 30 * i for i in range(8))]
    low_groups = [(95, 160, 225), (445, 510, 575)]
    low_xs = [x for group in low_groups for x in group]
    rows = [raw("measure", 0, 20, 1000, 95)]
    if printed_meter:
        rows.append(raw("meterSig_2_4", 10, 5, 30, 15))

    events, candidates = [], []
    for index, x in enumerate(high_xs):
        events.append(event(f"h{index + 1:03d}", x, 20))
        candidates.append(candidate(index, x, 20, index))
        voice = "2" if 8 - high_voice2_count <= index < 8 else "1"
        rows.append(raw(
            "note_32nd", x - 10, 12, x + 10, 28,
            conf=0.99, voice_slot=voice, stem_dir="down",
        ))
    for group_index, group in enumerate(low_groups):
        g0 = group[0]
        rows.append(raw(
            "beam", g0 - 10, 82, group[-1] + 10, 92,
            conf=0.99, voice_slot="1", stem_dir="down",
        ))
        rows.append(raw(
            "tupletNum", group[1] - 6, 94, group[1] + 6, 100,
            conf=label_conf, voice_slot="1", stem_dir="down",
        ))
        rows.append(raw(
            "tuplet_3", group[1] - 30, 78, group[1] + 30, 84,
            conf=0.20, voice_slot="1", stem_dir="down",
        ))
    rows.extend([
        raw("beam", 85, 45, 315, 55, conf=0.99, voice_slot="1", stem_dir="down"),
        raw("beam", 435, 45, 665, 55, conf=0.99, voice_slot="1", stem_dir="down"),
    ])
    low_classes_voices = [
        ("note_eighth", "2", 0.95),
        ("note_32nd", "1", 0.51),
        ("note_32nd", "2", 0.38),
        ("note_eighth", "2", 0.99),
        ("note_32nd", "1", 0.44),
        ("note_eighth", "2", 0.94),
    ]
    for index, (x, (cls, voice, confidence)) in enumerate(zip(low_xs, low_classes_voices)):
        event_index = len(high_xs) + index
        events.append(event(f"l{index + 1:03d}", x, 62))
        candidates.append(candidate(event_index, x, 62, event_index))
        rows.append(raw(
            cls, x - 10, 54, x + 10, 70,
            conf=confidence, voice_slot=voice, stem_dir="down",
        ))
    return rows, events, candidates


class SemanticProducerTests(unittest.TestCase):
    def test_projects_measure_membership_duration_voice_onset_and_attributes(self):
        rows = [
            raw("clef_G2", 10, 10, 30, 90),
            raw("meterSig_3_4", 40, 10, 60, 90),
            raw("keySig_2s", 70, 10, 85, 90),
            raw("measure", 0, 20, 500, 95),
            raw("measure", 503, 20, 1000, 95),
            raw("barLine_single", 498, 20, 502, 95),
            raw("barLine_final", 997, 20, 1000, 95),
            raw("note_eighth", 90, 30, 110, 50, voice_slot="1"),
            raw("note_eighth", 90, 60, 110, 80, voice_slot="2"),
            raw("note_quarter", 250, 30, 270, 50, voice_slot="1"),
            raw("note_eighth", 550, 30, 570, 50, voice_slot="1"),
            raw("note_eighth", 700, 30, 720, 50, voice_slot="1"),
        ]
        events = [
            event("n001", 100, 40), event("n002", 100, 70),
            event("n003", 260, 40), event("n004", 560, 40),
            event("n005", 710, 40),
        ]
        cands = [
            candidate(0, 100, 40, 0), candidate(1, 100, 70, 0),
            candidate(2, 260, 40, 1), candidate(3, 560, 40, 2),
            candidate(4, 710, 40, 3),
        ]
        original = copy.deepcopy(line(events))
        out = producer.project_semantics(line(events), rows, cands, width=W, height=H)
        self.assertEqual(line(events), original)
        self.assertEqual(out["time"], {"beats": 3, "beat_type": 4})
        self.assertEqual(out["key"], {"fifths": 2, "mode": None})
        self.assertEqual(out["schema_version"], "recognition.line_result/1.0")
        self.assertEqual(len(out["measures"]), 2)
        self.assertEqual(sum(len(m["events"]) for m in out["measures"]), 5)
        m1, m2 = out["measures"]
        self.assertEqual(m1["number"], 1)
        self.assertEqual(m1["barline_end"], "single")
        self.assertEqual(m2["number"], 2)
        self.assertEqual(m2["barline_end"], "final")
        self.assertEqual(len(m1["events"]), 3)
        self.assertEqual(len(m2["events"]), 2)
        self.assertEqual([e["voice"] for e in m1["events"]], ["1", "2", "1"])
        self.assertEqual([e["onset"] for e in m1["events"]], ["0", "0", "1/2"])
        self.assertEqual(m1["events"][2]["type"], "quarter")
        self.assertEqual(m1["events"][2]["duration"], "1")
        self.assertEqual(m2["events"][1]["onset"], "1/2")
        self.assertNotIn("milestone_pitch_only", m1["warnings"])
        self.assertEqual(out["uncertainties"], [])

    def test_dotted_duration_is_exact_and_voice_slot_is_kept(self):
        rows = [
            raw("meterSig_4_4", 10, 10, 30, 90),
            raw("keySig_1f", 40, 10, 55, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_quarter", 100, 30, 120, 50, dots="1", voice_slot="3"),
        ]
        out = producer.project_semantics(
            line([event("n001", 110, 40)]),
            rows, [candidate(0, 110, 40, 0)], width=W, height=H,
        )
        e = out["measures"][0]["events"][0]
        self.assertEqual(out["key"]["fifths"], -1)
        self.assertEqual(e["type"], "quarter")
        self.assertEqual(e["duration"], "3/2")
        self.assertEqual(e["dots"], 1)
        self.assertEqual(e["voice"], "3")

    def test_missing_raw_note_is_not_filled_and_blocks_onset(self):
        rows = [
            raw("meterSig_4_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_eighth", 100, 30, 120, 50, voice_slot="1"),
            raw("note_quarter", 490, 30, 510, 50, voice_slot="1"),
        ]
        out = producer.project_semantics(
            line([event("n001", 110, 40), event("n002", 310, 40), event("n003", 500, 40)]),
            rows,
            [candidate(0, 110, 40, 0), candidate(1, 310, 40, 1), candidate(2, 500, 40, 2)],
            width=W, height=H,
        )
        events = out["measures"][0]["events"]
        missing = next(e for e in events if e["id"] == "n002")
        after = next(e for e in events if e["id"] == "n003")
        self.assertIsNone(missing["duration"])
        self.assertIsNone(missing["type"])
        self.assertIsNone(missing["onset"])
        self.assertEqual(missing["voice"], "unassigned")
        # The later known-voice note must not silently advance through the
        # unknown span as if the missing row did not consume any time.
        self.assertEqual(after["duration"], "1")
        self.assertEqual(after["voice"], "1")
        self.assertIsNone(after["onset"])
        self.assertTrue(any(
            u["event_id"] == "n002" and u["kind"] == "missing_evidence"
            for u in out["uncertainties"]
        ))
        self.assertEqual(sum(1 for m in out["measures"] for e in m["events"] if e["duration"] is None), 1)

    def test_missing_printed_meter_uses_only_uniform_detected_total_with_warning(self):
        rows = [
            raw("measure", 0, 20, 500, 95),
            raw("measure", 503, 20, 1000, 95),
            raw("note_eighth", 90, 30, 110, 50),
            raw("note_eighth", 150, 30, 170, 50),
            raw("note_eighth", 210, 30, 230, 50),
            raw("note_eighth", 590, 30, 610, 50),
            raw("note_eighth", 650, 30, 670, 50),
            raw("note_eighth", 710, 30, 730, 50),
        ]
        events = [event(f"n{i:03d}", x, 40) for i, x in enumerate((100, 160, 220, 600, 660, 720), 1)]
        cands = [candidate(i, x, 40, i) for i, x in enumerate((100, 160, 220, 600, 660, 720))]
        out = producer.project_semantics(line(events), rows, cands, width=W, height=H)
        # Three eighth notes per measure = 3/8; the derived candidate is 3/8.
        self.assertEqual(out["time"], {"beats": 3, "beat_type": 8})
        self.assertTrue(any("derived_from_uniform" in w for w in out["measures"][0]["warnings"]))
        self.assertTrue(any(u["id"] == "sem-time-derived-001" for u in out["uncertainties"]))

    def test_high_confidence_rest_is_projected_and_advances_onset(self):
        rows = [
            raw("clef_G2", 10, 10, 30, 90),
            raw("meterSig_4_4", 10, 10, 30, 90),
            raw("keySig_0s", 40, 10, 55, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("rest_eighth", 90, 30, 106, 50, conf=0.94, voice_slot="1"),
            raw("note_eighth", 260, 30, 280, 50, voice_slot="1"),
            raw("note_quarter", 560, 30, 580, 50, voice_slot="1"),
        ]
        out = producer.project_semantics(
            line([event("n001", 270, 40), event("n002", 570, 40)]),
            rows,
            [candidate(0, 270, 40, 1), candidate(1, 570, 40, 2)],
            width=W, height=H,
        )
        events = out["measures"][0]["events"]
        self.assertEqual([e["id"] for e in events], ["r001", "n001", "n002"])
        rest = events[0]
        self.assertEqual(rest["kind"], "rest")
        self.assertEqual((rest["step"], rest["alter"], rest["octave"]), (None, None, None))
        self.assertTrue(rest["rest"])
        self.assertFalse(rest["grace"])
        self.assertEqual(rest["type"], "eighth")
        self.assertEqual(rest["duration"], "1/2")
        self.assertEqual(rest["onset"], "0")
        self.assertEqual(rest["voice"], "1")
        self.assertEqual(rest["confidence"], 0.94)
        self.assertEqual([e["onset"] for e in events], ["0", "1/2", "1"])
        self.assertIn("rest_projected_from_high_confidence_raw_rows", out["measures"][0]["warnings"])
        self.assertEqual(out["uncertainties"], [])

    def test_low_confidence_rest_is_not_projected_and_stays_visible(self):
        rows = [
            raw("meterSig_4_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("rest_eighth", 90, 30, 106, 50, conf=0.138),
            raw("note_eighth", 260, 30, 280, 50),
        ]
        out = producer.project_semantics(
            line([event("n001", 270, 40)]),
            rows, [candidate(0, 270, 40, 1)], width=W, height=H,
        )
        events = out["measures"][0]["events"]
        self.assertEqual([e["id"] for e in events], ["n001"])
        self.assertEqual(events[0]["onset"], "0")
        low = [u for u in out["uncertainties"] if u["id"] == "sem-rest-low-confidence-001"]
        self.assertEqual(len(low), 1)
        self.assertEqual(low[0]["kind"], "ambiguous")
        self.assertIn("below the existing v12 0.50 gate", low[0]["reason"])
        self.assertNotIn("rest_projected_from_high_confidence_raw_rows", out["measures"][0]["warnings"])

    def test_high_confidence_rest_outside_vertical_measure_frame_is_not_projected(self):
        rows = [
            raw("meterSig_4_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("rest_eighth", 90, 2, 106, 16, conf=0.97, voice_slot="1"),
            raw("note_eighth", 260, 30, 280, 50, voice_slot="1"),
        ]
        out = producer.project_semantics(
            line([event("n001", 270, 40)]),
            rows, [candidate(0, 270, 40, 0)], width=W, height=H,
        )
        events = out["measures"][0]["events"]
        self.assertEqual([e["id"] for e in events], ["n001"])
        self.assertEqual(events[0]["onset"], "0")
        outside = [
            u for u in out["uncertainties"]
            if u["id"] == "sem-rest-outside-measure-frame-001"
        ]
        self.assertEqual(len(outside), 1)
        self.assertEqual(outside[0]["kind"], "missing_evidence")
        self.assertIn("vertically outside", outside[0]["reason"])
        self.assertNotIn(
            "rest_projected_from_high_confidence_raw_rows",
            out["measures"][0]["warnings"],
        )

    def test_rest_sharing_note_column_does_not_advance_clock_twice(self):
        rows = [
            raw("meterSig_4_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("rest_eighth", 90, 60, 106, 80, conf=0.97, voice_slot="2"),
            raw("note_eighth", 90, 30, 110, 50, voice_slot="1"),
            raw("note_eighth", 250, 30, 270, 50, voice_slot="1"),
        ]
        out = producer.project_semantics(
            line([event("n001", 100, 40), event("n002", 260, 40)]),
            rows,
            [candidate(0, 100, 40, 0), candidate(1, 260, 40, 1)],
            width=W, height=H,
        )
        events = out["measures"][0]["events"]
        self.assertEqual([e["id"] for e in events], ["n001", "r001", "n002"])
        self.assertEqual([e["onset"] for e in events], ["0", "0", "1/2"])
        self.assertEqual([e["voice"] for e in events], ["1", "2", "1"])
        self.assertEqual(events[1]["bbox"], [0.09, 0.6, 0.106, 0.8])

    def test_voices_have_independent_onset_clocks_in_the_same_measure(self):
        rows = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_32nd", 90, 30, 110, 50, voice_slot="1"),
            raw("note_quarter", 90, 60, 110, 80, voice_slot="2"),
            raw("note_32nd", 190, 30, 210, 50, voice_slot="1"),
            raw("note_32nd", 290, 30, 310, 50, voice_slot="1"),
            raw("note_eighth", 290, 60, 310, 80, voice_slot="2"),
        ]
        out = producer.project_semantics(
            line([
                event("n001", 100, 40), event("n002", 100, 70),
                event("n003", 200, 40), event("n004", 300, 40),
                event("n005", 300, 70),
            ]),
            rows,
            [
                candidate(0, 100, 40, 0), candidate(1, 100, 70, 0),
                candidate(2, 200, 40, 1), candidate(3, 300, 40, 2),
                candidate(4, 300, 70, 2),
            ],
            width=W, height=H,
        )
        events = out["measures"][0]["events"]
        self.assertEqual([e["id"] for e in events], ["n001", "n002", "n003", "n004", "n005"])
        self.assertEqual([e["voice"] for e in events], ["1", "2", "1", "1", "2"])
        self.assertEqual(
            [e["onset"] for e in events],
            ["0", "0", "1/8", "1/4", "1"],
        )
        self.assertEqual([e["duration"] for e in events], ["1/8", "1", "1/8", "1/8", "1/2"])

    def test_low_conf_rest_reclassified_as_note_is_not_reported_again(self):
        rows = [
            raw("meterSig_4_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("rest_half", 100, 30, 120, 50, conf=0.2),
        ]
        out = producer.project_semantics(
            line([event("n001", 110, 40)]),
            rows, [candidate(0, 110, 40, 0)], width=W, height=H,
        )
        self.assertEqual([e["id"] for e in out["measures"][0]["events"]], ["n001"])
        self.assertFalse(any("raw rest" in u["reason"] for u in out["uncertainties"]))

    def test_high_confidence_unsupported_mrest_is_not_asserted_as_rest(self):
        rows = [
            raw("meterSig_4_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("mRest_measure", 100, 30, 125, 50, conf=0.97),
            raw("note_quarter", 260, 30, 280, 50),
        ]
        out = producer.project_semantics(
            line([event("n001", 270, 40)]),
            rows, [candidate(0, 270, 40, 1)], width=W, height=H,
        )
        self.assertEqual([e["id"] for e in out["measures"][0]["events"]], ["n001"])
        unsupported = [u for u in out["uncertainties"] if u["id"] == "sem-rest-unsupported-001"]
        self.assertEqual(len(unsupported), 1)
        self.assertEqual(unsupported[0]["kind"], "missing_evidence")

    def test_missing_printed_attributes_inherit_only_from_previous_detected_state(self):
        rows = [
            raw("measure", 0, 20, 1000, 95),
            raw("note_eighth", 100, 30, 120, 50, voice_slot="1"),
        ]
        inherited = {
            "clef": {"sign": "G", "line": 2, "octave_change": 0},
            "key": {"fifths": 4, "mode": None},
            "time": {"beats": 2, "beat_type": 4},
        }
        out = producer.project_semantics(
            line([event("n001", 110, 40)]), rows,
            [candidate(0, 110, 40, 0)], width=W, height=H,
            inherited_attributes=inherited,
        )
        self.assertEqual(out["clef"], inherited["clef"])
        self.assertEqual(out["key"], inherited["key"])
        self.assertEqual(out["time"], inherited["time"])
        warnings = out["measures"][0]["warnings"]
        self.assertIn(producer.CLEF_INHERITED_WARNING, warnings)
        self.assertIn(producer.KEY_INHERITED_WARNING, warnings)
        self.assertIn(producer.TIME_INHERITED_WARNING, warnings)
        for absent in (
            producer.CLEF_FALLBACK_WARNING,
            producer.KEY_FALLBACK_WARNING,
            producer.TIME_FALLBACK_WARNING,
            producer.TIME_DERIVED_WARNING,
        ):
            self.assertNotIn(absent, warnings)
        ids = {u["id"] for u in out["uncertainties"]}
        self.assertEqual(
            ids, {
                "sem-time-inherited-001", "sem-key-inherited-001",
                "sem-clef-inherited-001", "sem-measure-duration-conflict-001",
            },
        )
        self.assertIn(producer.MEASURE_DURATION_CONFLICT_WARNING, warnings)
        carry = producer.resolved_attribute_carry(out)
        self.assertEqual(carry, inherited)

    def test_inherited_meter_matching_complete_measure_has_no_conflict_warning(self):
        rows = [
            raw("measure", 0, 20, 400, 95),
            raw("note_quarter", 90, 30, 110, 50, voice_slot="1"),
            raw("note_quarter", 240, 30, 260, 50, voice_slot="1"),
        ]
        out = producer.project_semantics(
            line([event("n001", 100, 40), event("n002", 250, 40)]), rows,
            [candidate(0, 100, 40, 0), candidate(1, 250, 40, 1)],
            width=W, height=H,
            inherited_attributes={"time": {"beats": 2, "beat_type": 4}},
        )
        warnings = out["measures"][0]["warnings"]
        self.assertNotIn(producer.MEASURE_DURATION_CONFLICT_WARNING, warnings)
        self.assertFalse(any(
            u["id"].startswith("sem-measure-duration-conflict-")
            for u in out["uncertainties"]
        ))
        self.assertEqual([e["onset"] for e in out["measures"][0]["events"]], ["0", "1"])

    def test_inherited_meter_conflict_records_5_2_without_rewriting_meter_or_durations(self):
        rows = [
            raw("measure", 0, 20, 1000, 95),
            raw("note_eighth", 90, 30, 110, 50, voice_slot="1"),
            raw("note_eighth", 190, 30, 210, 50, voice_slot="1"),
            raw("note_eighth", 290, 30, 310, 50, voice_slot="1"),
            raw("note_eighth", 390, 30, 410, 50, voice_slot="1"),
            raw("note_eighth", 490, 30, 510, 50, voice_slot="1"),
        ]
        events = [event(f"n{i:03d}", 100 + 100 * i, 40) for i in range(5)]
        out = producer.project_semantics(
            line(events), rows,
            [candidate(i, 100 + 100 * i, 40, i) for i in range(5)],
            width=W, height=H,
            inherited_attributes={"time": {"beats": 2, "beat_type": 4}},
        )
        measure = out["measures"][0]
        conflict = [
            u for u in out["uncertainties"]
            if u["id"] == "sem-measure-duration-conflict-001"
        ]
        self.assertEqual(len(conflict), 1)
        self.assertEqual(conflict[0]["kind"], "ambiguous")
        self.assertEqual(conflict[0]["measure"], 1)
        self.assertIn("2 quarter notes", conflict[0]["reason"])
        self.assertIn("5/2 quarter notes", conflict[0]["reason"])
        self.assertIn(producer.MEASURE_DURATION_CONFLICT_WARNING, measure["warnings"])
        self.assertEqual(out["time"], {"beats": 2, "beat_type": 4})
        self.assertEqual([e["duration"] for e in measure["events"]], ["1/2"] * 5)
        self.assertEqual(
            [e["onset"] for e in measure["events"]],
            ["0", "1/2", "1", "3/2", "2"],
        )

    def test_conflict_check_skips_incomplete_mixed_voice_and_unprojected_semantics(self):
        meter = {"beats": 2, "beat_type": 4}
        base = {
            "kind": "note", "duration": "1/2", "onset": "0", "voice": "1",
            "grace": False, "tie": None, "slur": None, "tuplet": None,
        }
        mismatched = [dict(base, duration="1"), dict(base, onset="1")]
        self.assertEqual(
            producer._inherited_meter_conflict(mismatched, meter),
            (producer.Fraction(3, 2), producer.Fraction(2)),
        )
        for changed in (
            {"duration": None},
            {"onset": None},
            {"voice": "unassigned"},
            {"voice": "2"},
            {"tuplet": "triplet"},
            {"tie": "start"},
            {"grace": True},
        ):
            events = [dict(base), dict(base, onset="1")]
            events[0].update(changed)
            self.assertIsNone(producer._inherited_meter_conflict(events, meter))

    def test_printed_attributes_in_this_crop_override_inherited_state(self):
        rows = [
            raw("clef_G2", 10, 10, 30, 90),
            raw("meterSig_3_4", 40, 10, 60, 90),
            raw("keySig_2s", 70, 10, 85, 90),
            raw("measure", 100, 20, 1000, 95),
            raw("note_quarter", 200, 30, 220, 50, voice_slot="1"),
        ]
        inherited = {
            "clef": {"sign": "F", "line": 4, "octave_change": 0},
            "key": {"fifths": -3, "mode": None},
            "time": {"beats": 2, "beat_type": 4},
        }
        out = producer.project_semantics(
            line([event("n001", 210, 40)]), rows,
            [candidate(0, 210, 40, 0)], width=W, height=H,
            inherited_attributes=inherited,
        )
        self.assertEqual(out["clef"], {"sign": "G", "line": 2, "octave_change": 0})
        self.assertEqual(out["key"], {"fifths": 2, "mode": None})
        self.assertEqual(out["time"], {"beats": 3, "beat_type": 4})
        warnings = out["measures"][0]["warnings"]
        self.assertNotIn(producer.KEY_INHERITED_WARNING, warnings)
        self.assertNotIn(producer.TIME_INHERITED_WARNING, warnings)
        self.assertNotIn(producer.CLEF_INHERITED_WARNING, warnings)
        self.assertEqual(out["uncertainties"], [])

    def test_inherited_meter_wins_without_deriving_a_second_meter(self):
        rows = [
            raw("measure", 0, 20, 500, 95),
            raw("measure", 503, 20, 1000, 95),
            raw("note_eighth", 90, 30, 110, 50),
            raw("note_eighth", 150, 30, 170, 50),
            raw("note_eighth", 210, 30, 230, 50),
            raw("note_eighth", 590, 30, 610, 50),
            raw("note_eighth", 650, 30, 670, 50),
            raw("note_eighth", 710, 30, 730, 50),
        ]
        events = [event(f"n{i:03d}", x, 40) for i, x in enumerate((100, 160, 220, 600, 660, 720), 1)]
        cands = [candidate(i, x, 40, i) for i, x in enumerate((100, 160, 220, 600, 660, 720))]
        out = producer.project_semantics(
            line(events), rows, cands, width=W, height=H,
            inherited_attributes={"time": {"beats": 2, "beat_type": 4}},
        )
        self.assertEqual(out["time"], {"beats": 2, "beat_type": 4})
        warnings = out["measures"][0]["warnings"]
        self.assertIn(producer.TIME_INHERITED_WARNING, warnings)
        self.assertNotIn(producer.TIME_DERIVED_WARNING, warnings)
        ids = {u["id"] for u in out["uncertainties"]}
        self.assertNotIn("sem-time-derived-001", ids)
        self.assertIn("sem-time-inherited-001", ids)

    def test_fallback_defaults_are_not_carried_as_detected_attributes(self):
        rows = [
            raw("clef_G2", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_quarter", 100, 30, 120, 50),
        ]
        out = producer.project_semantics(
            line([event("n001", 110, 40)]), rows,
            [candidate(0, 110, 40, 0)], width=W, height=H,
        )
        carry = producer.resolved_attribute_carry(out)
        self.assertEqual(carry["clef"], {"sign": "G", "line": 2, "octave_change": 0})
        self.assertIsNone(carry["key"])
        self.assertIsNone(carry["time"])

    def test_verified_empty_opening_key_is_observed_zero_and_carries(self):
        rows = [
            raw("clef_G2", 10, 10, 30, 90),
            raw("meterSig_4_4", 40, 10, 60, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_quarter", 100, 30, 120, 50),
        ]
        out = producer.project_semantics(
            line([event("n001", 110, 40)]), rows,
            [candidate(0, 110, 40, 0)], width=W, height=H,
            opening_key_absence_verified=True,
        )
        self.assertEqual(out["key"], {"fifths": 0, "mode": None})
        warnings = out["measures"][0]["warnings"]
        self.assertIn(producer.KEY_EXPLICIT_ABSENCE_WARNING, warnings)
        self.assertNotIn(producer.KEY_FALLBACK_WARNING, warnings)
        self.assertFalse(any(
            u["id"] == "sem-key-fallback-001" for u in out["uncertainties"]
        ))
        self.assertEqual(
            producer.resolved_attribute_carry(out)["key"],
            {"fifths": 0, "mode": None},
        )

    def test_printed_key_still_overrides_verified_empty_flag(self):
        rows = [
            raw("clef_G2", 10, 10, 30, 90),
            raw("keySig_2s", 35, 10, 50, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_quarter", 100, 30, 120, 50),
        ]
        out = producer.project_semantics(
            line([event("n001", 110, 40)]), rows,
            [candidate(0, 110, 40, 0)], width=W, height=H,
            opening_key_absence_verified=True,
        )
        self.assertEqual(out["key"], {"fifths": 2, "mode": None})
        self.assertNotIn(
            producer.KEY_EXPLICIT_ABSENCE_WARNING,
            out["measures"][0]["warnings"],
        )

    def test_empty_key_pixel_probe_requires_blank_staff_zone_and_no_raw_key(self):
        width, height = producer.DETECTOR_WIDTH, 60
        staff = [(x, y) for y in (10, 20, 30, 40, 50) for x in range(width)]
        rows = [
            raw("clef_G2", 10, 10, 40, 50),
            raw("note_quarter", 200, 20, 220, 30),
        ]
        with tempfile.TemporaryDirectory() as tmp:
            clean = Path(tmp) / "clean.png"
            clean.write_bytes(gray_png(width, height, set(staff)))
            self.assertTrue(producer.explicit_empty_key_signature(clean, rows))

            marked = Path(tmp) / "marked.png"
            marked.write_bytes(gray_png(width, height, set(staff) | {(100, 25)}))
            self.assertFalse(producer.explicit_empty_key_signature(marked, rows))

            self.assertFalse(producer.explicit_empty_key_signature(
                clean, rows + [raw("keySig_1s", 50, 10, 60, 50)],
            ))

    def test_meter_changes_are_bound_to_their_own_measures(self):
        rows = [
            raw("measure", 0, 20, 400, 95),
            raw("measure", 402, 20, 800, 95),
            raw("measure", 802, 20, 1200, 95),
            raw("meterSig_3_4", 403, 10, 421, 90),
            raw("meterSig_2_4", 803, 10, 821, 90),
            raw("note_quarter", 90, 30, 110, 50),
            raw("note_quarter", 490, 30, 510, 50),
            raw("note_quarter", 890, 30, 910, 50),
        ]
        out = producer.project_semantics(
            line([event("n001", 100, 40), event("n002", 500, 40), event("n003", 900, 40)]),
            rows,
            [candidate(0, 100, 40, 0), candidate(1, 500, 40, 1), candidate(2, 900, 40, 2)],
            width=W, height=H,
            inherited_attributes={"time": {"beats": 2, "beat_type": 4}},
        )
        self.assertEqual(out["time"], {"beats": 2, "beat_type": 4})
        self.assertEqual(
            [m["attributes"]["time"] for m in out["measures"]],
            [
                {"beats": 2, "beat_type": 4},
                {"beats": 3, "beat_type": 4},
                {"beats": 2, "beat_type": 4},
            ],
        )
        first, second, third = out["measures"]
        self.assertIn(producer.TIME_INHERITED_WARNING, first["warnings"])
        self.assertNotIn(producer.TIME_FALLBACK_WARNING, first["warnings"])
        self.assertNotIn(producer.TIME_INHERITED_WARNING, second["warnings"])
        self.assertNotIn(producer.TIME_INHERITED_WARNING, third["warnings"])
        time_uncertainties = [
            u["id"] for u in out["uncertainties"]
            if u["id"].startswith("sem-time-")
        ]
        self.assertEqual(time_uncertainties, ["sem-time-inherited-001"])
        self.assertEqual(producer.resolved_attribute_carry(out)["time"], {"beats": 2, "beat_type": 4})

    def test_final_in_system_meter_is_carried_even_without_its_own_attributes_block(self):
        rows = [
            raw("measure", 0, 20, 400, 95),
            raw("measure", 402, 20, 800, 95),
            raw("measure", 802, 20, 1200, 95),
            raw("meterSig_3_4", 403, 10, 421, 90),
            raw("note_quarter", 90, 30, 110, 50),
            raw("note_quarter", 490, 30, 510, 50),
            raw("note_quarter", 890, 30, 910, 50),
        ]
        out = producer.project_semantics(
            line([event("n001", 100, 40), event("n002", 500, 40), event("n003", 900, 40)]),
            rows,
            [candidate(0, 100, 40, 0), candidate(1, 500, 40, 1), candidate(2, 900, 40, 2)],
            width=W, height=H,
            inherited_attributes={"time": {"beats": 2, "beat_type": 4}},
        )
        self.assertEqual(
            [m["attributes"]["time"] if m["attributes"] else None for m in out["measures"]],
            [{"beats": 2, "beat_type": 4}, {"beats": 3, "beat_type": 4}, None],
        )
        self.assertEqual(producer.resolved_attribute_carry(out)["time"], {"beats": 3, "beat_type": 4})

    def test_later_printed_meter_does_not_backfill_an_unknown_opening_measure(self):
        rows = [
            raw("measure", 0, 20, 400, 95),
            raw("measure", 402, 20, 800, 95),
            raw("meterSig_3_4", 403, 10, 421, 90),
            raw("note_quarter", 90, 30, 110, 50),
            raw("note_quarter", 490, 30, 510, 50),
        ]
        out = producer.project_semantics(
            line([event("n001", 100, 40), event("n002", 500, 40)]),
            rows,
            [candidate(0, 100, 40, 0), candidate(1, 500, 40, 1)],
            width=W, height=H,
        )
        self.assertEqual(out["time"], {"beats": 4, "beat_type": 4})
        self.assertIn(producer.TIME_FALLBACK_WARNING, out["measures"][0]["warnings"])
        self.assertNotIn(producer.TIME_DERIVED_WARNING, out["measures"][0]["warnings"])
        self.assertEqual(out["measures"][1]["attributes"]["time"], {"beats": 3, "beat_type": 4})
        self.assertNotIn(producer.TIME_FALLBACK_WARNING, out["measures"][1]["warnings"])
        self.assertEqual(producer.resolved_attribute_carry(out)["time"], {"beats": 3, "beat_type": 4})

    def test_isolated_single_flag_reconciles_short_note_to_eighth(self):
        rows = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_32nd", 100, 79, 122, 95, stem_dir="up"),
            raw("flag", 119, 27, 138, 62, conf=0.97),
            raw("note_32nd", 300, 79, 322, 95, stem_dir="up"),
            raw("flag", 319, 27, 338, 62, conf=0.95),
            raw("beam", 250, 90, 380, 135, conf=0.99),
        ]
        out = producer.project_semantics(
            line([event("n001", 111, 87), event("n002", 311, 87)]),
            rows, [candidate(0, 111, 87, 0), candidate(1, 311, 87, 1)],
            width=W, height=H,
        )
        flagged, beamed = out["measures"][0]["events"]
        self.assertEqual((flagged["type"], flagged["duration"]), ("eighth", "1/2"))
        self.assertEqual(flagged["onset"], "0")
        self.assertEqual((beamed["type"], beamed["duration"]), ("32nd", "1/8"))
        self.assertEqual(beamed["onset"], "1/2")
        self.assertIn(producer.DURATION_FLAG_EIGHTH_WARNING, out["measures"][0]["warnings"])

    def test_isolated_double_flag_reconciles_short_note_to_sixteenth(self):
        rows = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_32nd", 100, 79, 122, 95, stem_dir="up"),
            raw("flag", 119, 16, 138, 62, conf=0.97),
        ]
        out = producer.project_semantics(
            line([event("n001", 111, 87)]),
            rows, [candidate(0, 111, 87, 0)], width=W, height=H,
        )
        flagged = out["measures"][0]["events"][0]
        self.assertEqual((flagged["type"], flagged["duration"]), ("16th", "1/4"))
        self.assertEqual(flagged["onset"], "0")
        self.assertIn(producer.DURATION_FLAG_SIXTEENTH_WARNING, out["measures"][0]["warnings"])
        self.assertNotIn(producer.DURATION_FLAG_EIGHTH_WARNING, out["measures"][0]["warnings"])

    def test_down_stem_single_flag_attaches_on_the_lower_left(self):
        rows = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_32nd", 100, 40, 120, 56, stem_dir="down"),
            raw("flag", 100, 68, 116, 95, conf=0.96),
        ]
        out = producer.project_semantics(
            line([event("n001", 110, 48)]),
            rows, [candidate(0, 110, 48, 0)], width=W, height=H,
        )
        flagged = out["measures"][0]["events"][0]
        self.assertEqual((flagged["type"], flagged["duration"]), ("eighth", "1/2"))
        self.assertIn(producer.DURATION_FLAG_EIGHTH_WARNING, out["measures"][0]["warnings"])

    def test_flag_duration_evidence_skips_low_confidence_grace_wrong_type_and_duplicates(self):
        cases = {
            "low-confidence flag": (
                [raw("note_32nd", 100, 79, 122, 95, stem_dir="up"),
                 raw("flag", 119, 16, 138, 62, conf=0.49)],
                "32nd",
            ),
            "grace note": (
                [raw("note_32nd", 100, 79, 122, 95, stem_dir="up", grace="acc"),
                 raw("flag", 119, 16, 138, 62, conf=0.97)],
                "32nd",
            ),
            "different raw class": (
                [raw("note_16th", 100, 79, 122, 95, stem_dir="up"),
                 raw("flag", 119, 16, 138, 62, conf=0.97)],
                "16th",
            ),
            "flag height ratio in unresolved gap": (
                [raw("note_32nd", 100, 79, 122, 95, stem_dir="up"),
                 raw("flag", 119, 22, 138, 62, conf=0.97)],
                "32nd",
            ),
            "two flag rows": (
                [raw("note_32nd", 100, 79, 122, 95, stem_dir="up"),
                 raw("flag", 119, 16, 138, 62, conf=0.97),
                 raw("flag", 119, 20, 138, 60, conf=0.94)],
                "32nd",
            ),
        }
        for name, (tail, expected_type) in cases.items():
            with self.subTest(name=name):
                rows = [
                    raw("meterSig_2_4", 10, 10, 30, 90),
                    raw("measure", 0, 20, 1000, 95),
                    *tail,
                ]
                out = producer.project_semantics(
                    line([event("n001", 111, 87)]),
                    rows, [candidate(0, 111, 87, 0)], width=W, height=H,
                )
                flagged = out["measures"][0]["events"][0]
                self.assertEqual(flagged["type"], expected_type)
                self.assertNotIn(
                    producer.DURATION_FLAG_EIGHTH_WARNING, out["measures"][0]["warnings"],
                )
                self.assertNotIn(
                    producer.DURATION_FLAG_SIXTEENTH_WARNING, out["measures"][0]["warnings"],
                )

    def test_complete_triplet_measure_reconciles_printed_3_beams_and_voice(self):
        rows, events, cands = triplet_rows_and_inputs()
        out = producer.project_semantics(line(events), rows, cands, width=W, height=H)
        measure = out["measures"][0]
        self.assertIn(producer.TRIPLET_RECONCILED_WARNING, measure["warnings"])
        self.assertEqual(len(measure["events"]), 12)
        self.assertEqual([e["id"] for e in measure["events"]], [f"n{i:03d}" for i in range(1, 13)])
        for index, event_out in enumerate(measure["events"]):
            self.assertEqual(event_out["type"], "16th")
            self.assertEqual(event_out["duration"], "1/6")
            self.assertEqual(event_out["tuplet"], {"actual": 3, "normal": 2})
            self.assertEqual(event_out["voice"], "1")
            self.assertEqual(event_out["onset"], producer._rational(producer.Fraction(index, 6)))
        self.assertIsNone(measure["events"][-1]["tie"])
        self.assertEqual(measure["events"][-1]["bbox"], events[-1]["bbox"])
        recovered = {
            u["event_id"]: u for u in out["uncertainties"]
            if str(u["id"]).startswith("sem-missing-")
        }
        self.assertEqual(set(recovered), {"n002", "n005", "n008", "n011"})
        self.assertTrue(all("derived from printed 3 label" in u["reason"] for u in recovered.values()))

    def test_triplet_reconciliation_requires_full_labels_and_supported_evidence(self):
        base_rows, events, cands = triplet_rows_and_inputs()

        missing_ratio = copy.deepcopy(base_rows)
        missing_ratio[:] = [
            row for row in missing_ratio
            if not (row["cls"] == "tuplet_3" and row["xyxy"][1] == 32 and row["xyxy"][0] < 170)
        ]
        cases = {
            "missing one ratio row": (missing_ratio, events, cands),
            "low confidence ratio": (
                triplet_rows_and_inputs(ratio_conf=0.49)[0], events, cands,
            ),
            "fallback meter": (
                triplet_rows_and_inputs(printed_meter=False)[0], events, cands,
            ),
            "conflicting known voices": (
                triplet_rows_and_inputs(second_voice_at=0)[0], events, cands,
            ),
        }
        for name, (rows, case_events, case_cands) in cases.items():
            with self.subTest(name=name):
                out = producer.project_semantics(
                    line(case_events), rows, case_cands, width=W, height=H,
                )
                measure = out["measures"][0]
                self.assertNotIn(producer.TRIPLET_RECONCILED_WARNING, measure["warnings"])
                recovered = [e for e in measure["events"] if e["id"] in {"n002", "n005", "n008", "n011"}]
                self.assertTrue(all(e["duration"] is None for e in recovered))
                self.assertTrue(all(e["tuplet"] is None for e in recovered))

    def test_concurrent_voice_triplets_use_beam_voice_and_per_voice_meter(self):
        rows, events, cands = concurrent_voice_triplet_rows_and_inputs()
        out = producer.project_semantics(line(events), rows, cands, width=W, height=H)
        measure = out["measures"][0]
        self.assertIn(producer.TRIPLET_RECONCILED_WARNING, measure["warnings"])
        self.assertEqual(len(measure["events"]), 22)
        by_id = {e["id"]: e for e in measure["events"]}
        high_xs = [*(95 + 30 * i for i in range(8)), *(445 + 30 * i for i in range(16 - 8))]
        low_xs = [95, 160, 225, 445, 510, 575]
        for i, x in enumerate(high_xs):
            event_out = by_id[f"h{i + 1:03d}"]
            self.assertEqual(event_out["type"], "32nd")
            self.assertEqual(event_out["duration"], "1/8")
            self.assertEqual(event_out["voice"], "1")
            self.assertIsNone(event_out["tuplet"])
            self.assertEqual(event_out["onset"], producer._rational(producer.Fraction(i, 8)))
        for i, x in enumerate(low_xs):
            event_out = by_id[f"l{i + 1:03d}"]
            self.assertEqual(event_out["type"], "eighth")
            self.assertEqual(event_out["duration"], "1/3")
            self.assertEqual(event_out["tuplet"], {"actual": 3, "normal": 2})
            self.assertEqual(event_out["voice"], "2")
            self.assertEqual(event_out["onset"], producer._rational(producer.Fraction(i, 3)))
        for voice in ("1", "2"):
            ends = [
                producer.Fraction(e["onset"]) + producer.Fraction(e["duration"])
                for e in measure["events"] if e["voice"] == voice
            ]
            self.assertEqual(max(ends), producer.Fraction(2))

    def test_concurrent_voice_triplets_fail_closed_without_full_evidence(self):
        base_rows, events, cands = concurrent_voice_triplet_rows_and_inputs()
        cases = {
            "fallback meter": concurrent_voice_triplet_rows_and_inputs(printed_meter=False)[0],
            "low-confidence printed label": concurrent_voice_triplet_rows_and_inputs(label_conf=0.49)[0],
            "beam voice has no 2:1 weighted majority": (
                concurrent_voice_triplet_rows_and_inputs(high_voice2_count=4)[0]
            ),
        }
        missing_label = copy.deepcopy(base_rows)
        missing_label = [
            row for row in missing_label
            if not (row["cls"] == "tupletNum" and row["xyxy"][0] < 500)
        ]
        cases["three-member beam without a label"] = missing_label
        missing_stem = copy.deepcopy(base_rows)
        for row in missing_stem:
            if row["cls"] == "note_32nd" and row["xyxy"][0] > 500 and "stem_dir" in row["attrs"]:
                del row["attrs"]["stem_dir"]
                break
        cases["missing stem direction"] = missing_stem
        for name, rows in cases.items():
            with self.subTest(name=name):
                out = producer.project_semantics(
                    line(events), rows, cands, width=W, height=H,
                )
                measure_out = out["measures"][0]
                self.assertNotIn(producer.TRIPLET_RECONCILED_WARNING, measure_out["warnings"])
                self.assertTrue(all(e["tuplet"] is None for e in measure_out["events"]))

    def test_isolated_curve_between_adjacent_distinct_pitches_projects_slur(self):
        first = event("n001", 100, 40)
        second = event("n002", 150, 40)
        first.update(step="D", octave=6)
        second.update(step="C", octave=6)
        rows = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_eighth", 90, 32, 110, 48, voice_slot="1"),
            raw("note_eighth", 140, 32, 160, 48, voice_slot="1"),
            # Raw curve confidence is low and is not promoted to a threshold;
            # the isolated two-note, distinct-pitch geometry carries the claim.
            raw("curve", 106, 20, 144, 30, conf=0.06),
        ]
        out = producer.project_semantics(
            line([first, second]), rows,
            [candidate(0, 100, 40, 0), candidate(1, 150, 40, 1)],
            width=W, height=H,
        )
        measure = out["measures"][0]
        self.assertIn(producer.SLUR_PROJECTED_WARNING, measure["warnings"])
        by_id = {e["id"]: e for e in measure["events"]}
        self.assertEqual(by_id["n001"]["slur"], {"start": True, "stop": False, "kind": "legato"})
        self.assertEqual(by_id["n002"]["slur"], {"start": False, "stop": True, "kind": "legato"})
        self.assertTrue(all(e["tie"] is None for e in measure["events"]))
        self.assertEqual([u for u in out["uncertainties"] if u["id"].startswith("sem-curve-")], [])

    def test_isolated_curve_between_adjacent_same_pitch_notes_projects_tie(self):
        first = event("n001", 100, 40)
        second = event("n002", 150, 40)
        first.update(step="D", octave=6)
        second.update(step="D", octave=6)
        rows = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_eighth", 90, 32, 110, 48, voice_slot="1"),
            raw("note_eighth", 140, 32, 160, 48, voice_slot="1"),
            raw("curve", 106, 20, 144, 30, conf=0.06),
        ]
        out = producer.project_semantics(
            line([first, second]), rows,
            [candidate(0, 100, 40, 0), candidate(1, 150, 40, 1)],
            width=W, height=H,
        )
        measure = out["measures"][0]
        self.assertIn(producer.TIE_PROJECTED_WARNING, measure["warnings"])
        self.assertNotIn(producer.SLUR_PROJECTED_WARNING, measure["warnings"])
        by_id = {e["id"]: e for e in measure["events"]}
        self.assertEqual(by_id["n001"]["onset"], "0")
        self.assertEqual(by_id["n001"]["duration"], "1/2")
        self.assertEqual(by_id["n002"]["onset"], "1/2")
        self.assertEqual(by_id["n001"]["tie"], {"start": True, "stop": False})
        self.assertEqual(by_id["n002"]["tie"], {"start": False, "stop": True})
        self.assertTrue(all(e["slur"] is None for e in measure["events"]))
        self.assertEqual([u for u in out["uncertainties"] if u["id"].startswith("sem-curve-")], [])

    def test_curve_projection_fails_closed_for_ambiguous_or_non_slur_geometry(self):
        def two_note_case(rows, *, same_pitch=False):
            first = event("n001", 100, 40)
            second = event("n002", 150, 40)
            first.update(step="D", octave=6)
            second.update(step="D" if same_pitch else "C", octave=6)
            return producer.project_semantics(
                line([first, second]), rows,
                [candidate(0, 100, 40, 0), candidate(1, 150, 40, 1)],
                width=W, height=H,
            )

        base = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_eighth", 90, 32, 110, 48, voice_slot="1"),
            raw("note_eighth", 140, 32, 160, 48, voice_slot="1"),
        ]
        cases = {
            "one admitted event": (
                [*base, raw("curve", 92, 20, 108, 30, conf=0.06)],
                "not exactly two",
            ),
            "two overlapping curve candidates": (
                [
                    *base, raw("curve", 106, 20, 144, 30, conf=0.06),
                    raw("curve", 108, 21, 143, 29, conf=0.07),
                ],
                "overlap",
            ),
        }
        for name, (rows, expected_reason) in cases.items():
            with self.subTest(name=name):
                out = two_note_case(rows)
                measure = out["measures"][0]
                self.assertNotIn(producer.SLUR_PROJECTED_WARNING, measure["warnings"])
                self.assertNotIn(producer.TIE_PROJECTED_WARNING, measure["warnings"])
                self.assertTrue(all(e["slur"] is None for e in measure["events"]))
                self.assertTrue(all(e["tie"] is None for e in measure["events"]))
                curve_notes = [
                    u for u in out["uncertainties"] if u["id"].startswith("sem-curve-")
                ]
                self.assertEqual(len(curve_notes), 1)
                self.assertIn(expected_reason, curve_notes[0]["reason"])

        cross_voice = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_eighth", 90, 32, 110, 48, voice_slot="1"),
            raw("note_eighth", 140, 32, 160, 48, voice_slot="2"),
            raw("curve", 106, 20, 144, 30, conf=0.06),
        ]
        out = two_note_case(cross_voice)
        self.assertTrue(all(e["slur"] is None for e in out["measures"][0]["events"]))
        self.assertIn("share one concrete voice", json.dumps(out["uncertainties"]))

    def test_chord_ties_project_only_the_unique_member_immediately_below_each_curve(self):
        def chord_tie_case(*, third_column: bool = False, mutate_bottom_pitch: bool = False):
            top1 = event("n001", 100, 40)
            top2 = event("n002", 150, 40)
            bottom1 = event("n003", 100, 60)
            bottom2 = event("n004", 150, 60)
            for item, step, onset in (
                (top1, "D", "0"), (top2, "D", "1/2"),
                (bottom1, "E", "0"), (bottom2, "E", "1/2"),
            ):
                item.update(
                    step=step, octave=5, duration="1/2", type="eighth",
                    onset=onset, voice="1",
                )
            events = [top1, top2, bottom1, bottom2]
            if mutate_bottom_pitch:
                bottom2.update(step="F")
            rows = [raw("measure", 0, 20, 1000, 95)]
            if third_column:
                top3 = event("n005", 200, 40)
                bottom3 = event("n006", 200, 60)
                for item, step in ((top3, "D"), (bottom3, "E")):
                    item.update(
                        step=step, octave=5, duration="1/2", type="eighth",
                        onset="1", voice="1",
                    )
                events.extend([top3, bottom3])
                rows.append(raw("curve", 106, 44, 194, 48, conf=0.997))
            else:
                # Upper member's tie: the strict vertical band already admits
                # only the two upper noteheads.  Omit it for the different-
                # pitch negative so the unresolved assertion isolates the
                # lower multi-event curve.
                if not mutate_bottom_pitch:
                    rows.append(raw("curve", 106, 15, 144, 28, conf=0.994))
                # Lower member's tie: the old vertical band admits both A5
                # and E5 at both columns (four events).  Only E5 notehead tops
                # sit 0..8 px below this curve's bottom.
                rows.append(raw("curve", 106, 45, 144, 48, conf=0.997))
            uncertainties = []
            slurs, ties, pixel_resolved = producer._project_curves(
                [events], rows, [[0, 20, 1000, 95]], W, H, uncertainties,
            )
            return events, slurs, ties, pixel_resolved, uncertainties

        events, slurs, ties, pixel_resolved, uncertainties = chord_tie_case()
        self.assertEqual((slurs, ties, pixel_resolved), (set(), {0}, set()))
        by_id = {item["id"]: item for item in events}
        self.assertEqual(by_id["n001"]["tie"], {"start": True, "stop": False})
        self.assertEqual(by_id["n002"]["tie"], {"start": False, "stop": True})
        self.assertEqual(by_id["n003"]["tie"], {"start": True, "stop": False})
        self.assertEqual(by_id["n004"]["tie"], {"start": False, "stop": True})
        self.assertTrue(all(item["slur"] is None for item in events))
        self.assertEqual(uncertainties, [])

        # A third printed column under the lower curve is still ambiguous.
        events, slurs, ties, pixel_resolved, uncertainties = chord_tie_case(third_column=True)
        self.assertEqual((slurs, ties, pixel_resolved), (set(), set(), set()))
        self.assertTrue(all(item["tie"] is None for item in events))
        self.assertEqual(len(uncertainties), 1)
        self.assertIn("admits 6 vertically proximate events", uncertainties[0]["reason"])

        # The same chord-member geometry with different written pitches is
        # not narrowed into a tie (or guessed as a slur).
        events, slurs, ties, pixel_resolved, uncertainties = chord_tie_case(mutate_bottom_pitch=True)
        self.assertEqual((slurs, ties, pixel_resolved), (set(), set(), set()))
        self.assertTrue(all(item["tie"] is None and item["slur"] is None for item in events))
        self.assertEqual(len(uncertainties), 1)
        self.assertIn("admits 4 vertically proximate events", uncertainties[0]["reason"])

    def test_curve_endpoints_require_vertical_band_and_open_end_is_named_not_projected(self):
        # A low-staff curve passes beneath two unrelated upper-staff notes.
        # Only the vertically proximate low note can be an endpoint; reaching
        # the system's right boundary is reported as an open one-sided
        # observation, never guessed as a tie or slur.
        upper_one = event("n001", 250, 40)
        upper_two = event("n002", 500, 40)
        lower = event("n003", 900, 90)
        for item, onset, voice in (
            (upper_one, "0", "1"), (upper_two, "1/2", "1"), (lower, "1/2", "2"),
        ):
            item.update(
                step="A", octave=3 if item is lower else 5,
                duration="1/2", type="eighth", onset=onset, voice=voice,
            )
        curve = raw("curve", 230, 80, 1005, 94, conf=0.39)
        uncertainties = []
        slurs, ties, pixel_resolved = producer._project_curves(
            [[upper_one, upper_two, lower]], [curve], [[0, 20, 1000, 95]],
            W, H, uncertainties,
        )
        self.assertEqual((slurs, ties, pixel_resolved), (set(), set(), set()))
        self.assertTrue(all(e["tie"] is None and e["slur"] is None for e in (upper_one, upper_two, lower)))
        self.assertEqual(len(uncertainties), 1)
        self.assertEqual(uncertainties[0]["event_id"], "n003")
        self.assertEqual(uncertainties[0]["measure"], 1)
        self.assertIn("vertically attaches to one pitched note n003", uncertainties[0]["reason"])
        self.assertIn("open-ended curve remains unprojected", uncertainties[0]["reason"])

        # The same one-sided evidence at the left boundary names the onset-zero
        # note but still cannot assert what lies before this crop.
        first = event("n001", 100, 90)
        first.update(step="A", octave=3, duration="1/2", type="eighth", onset="0", voice="2")
        incoming = raw("curve", 80, 80, 110, 94, conf=0.98)
        uncertainties = []
        slurs, ties, pixel_resolved = producer._project_curves(
            [[first]], [incoming], [[0, 20, 1000, 95]], W, H, uncertainties,
        )
        self.assertEqual((slurs, ties, pixel_resolved), (set(), set(), set()))
        self.assertIsNone(first["tie"])
        self.assertIsNone(first["slur"])
        self.assertEqual(len(uncertainties), 1)
        self.assertEqual(uncertainties[0]["event_id"], "n001")
        self.assertIn("enters the first measure from the left", uncertainties[0]["reason"])
        self.assertIn("open-ended curve remains unprojected", uncertainties[0]["reason"])

    def test_high_curve_above_beamed_pair_projects_only_when_exactly_two_columns_remain(self):
        # A slur above a beamed high-register pair sits far above both
        # noteheads, so the strict vertical band admits none.  When the
        # horizontal candidates are exactly the two adjacent notes in one
        # concrete voice, the isolated arc is still a slur.  A third column
        # under the same kind of arc stays unresolved.
        def case(extra_third: bool):
            first = event("n001", 100, 60)
            second = event("n002", 150, 60)
            first.update(step="G", octave=5)
            second.update(step="A", octave=5)
            events = [first, second]
            candidates = [candidate(0, 100, 60, 0), candidate(1, 150, 60, 1)]
            rows = [
                raw("meterSig_2_4", 10, 10, 30, 90),
                raw("measure", 0, 20, 1000, 95),
                raw("note_eighth", 90, 52, 110, 68, voice_slot="1"),
                raw("note_eighth", 140, 52, 160, 68, voice_slot="1"),
                raw("curve", 106, 10, 190 if extra_third else 144, 20, conf=0.825),
            ]
            if extra_third:
                third = event("n003", 195, 60)
                third.update(step="B", octave=5)
                events.append(third)
                candidates.append(candidate(2, 195, 60, 2))
                rows.append(raw("note_eighth", 185, 52, 205, 68, voice_slot="1"))
            return producer.project_semantics(
                line(events), rows, candidates, width=W, height=H,
            )

        projected = case(False)
        measure = projected["measures"][0]
        self.assertIn(producer.SLUR_PROJECTED_WARNING, measure["warnings"])
        by_id = {e["id"]: e for e in measure["events"]}
        self.assertEqual(by_id["n001"]["slur"], {"start": True, "stop": False, "kind": "legato"})
        self.assertEqual(by_id["n002"]["slur"], {"start": False, "stop": True, "kind": "legato"})
        self.assertEqual(
            [u for u in projected["uncertainties"] if u["id"].startswith("sem-curve-")], [],
        )

        unresolved = case(True)
        self.assertNotIn(producer.SLUR_PROJECTED_WARNING, unresolved["measures"][0]["warnings"])
        self.assertTrue(all(e["slur"] is None for e in unresolved["measures"][0]["events"]))
        curve_notes = [
            u for u in unresolved["uncertainties"] if u["id"].startswith("sem-curve-")
        ]
        self.assertEqual(len(curve_notes), 1)
        self.assertIn("admits 0 vertically proximate events", curve_notes[0]["reason"])

    def test_high_raw_curve_over_three_beamed_notes_projects_outer_legato_only_when_complete(self):
        # p005-s04 m3 has one raw curve wholly above three beamed notes.  A
        # table of pitch changes inside the arc (A5-B5-A5) proves it cannot be
        # a same-pitch tie.  The raw curve receives the ordinary legato
        # endpoint representation only when it actually covers the three
        # columns; a short arc or an ambiguous middle pitch stays unresolved.
        def case(
            *, short_arc: bool = False, repeat_middle: bool = False,
            different_voice: bool = False, existing_slur: bool = False,
        ):
            first = event("n001", 100, 60)
            middle = event("n002", 150, 60)
            last = event("n003", 185, 60)
            first.update(
                step="A", octave=5, duration="1/8", type="32nd",
                onset="1/2", voice="1",
            )
            middle.update(
                step="A" if repeat_middle else "B", octave=5,
                duration="1/8", type="32nd", onset="5/8", voice="1",
            )
            last.update(
                step="A", octave=5, duration="1/4", type="16th",
                onset="3/4", voice="2" if different_voice else "1",
            )
            if existing_slur:
                middle["slur"] = {"start": True, "stop": False, "kind": "legato"}
            events = [first, middle, last]
            candidates = [
                candidate(0, 100, 60, 0),
                candidate(1, 150, 60, 1),
                candidate(2, 185, 60, 2),
            ]
            rows = [
                raw("meterSig_4_4", 10, 10, 30, 90),
                raw("measure", 0, 20, 1000, 95),
                raw("note_32nd", 90, 52, 110, 68, voice_slot="1"),
                raw("note_32nd", 140, 52, 160, 68, voice_slot="1"),
                raw(
                    "note_16th", 175, 52, 195, 68,
                    voice_slot="2" if different_voice else "1",
                ),
                raw("beam", 90, 30, 198, 40, conf=0.999),
                raw("curve", 106, 10, 165 if short_arc else 190, 20, conf=0.756),
            ]
            return producer.project_semantics(
                line(events), rows, candidates, width=W, height=H,
            )

        projected = case()
        measure = projected["measures"][0]
        by_id = {e["id"]: e for e in measure["events"]}
        self.assertEqual(
            by_id["n001"]["slur"], {"start": True, "stop": False, "kind": "legato"},
        )
        self.assertIsNone(by_id["n002"]["slur"])
        self.assertEqual(
            by_id["n003"]["slur"], {"start": False, "stop": True, "kind": "legato"},
        )
        self.assertTrue(all(e["tie"] is None for e in measure["events"]))
        self.assertIn(producer.SLUR_PROJECTED_WARNING, measure["warnings"])
        self.assertFalse(any(
            u["id"].startswith("sem-curve-") for u in projected["uncertainties"]
        ))

        for name, kwargs in {
            "short_arc": {"short_arc": True},
            "same_pitch_middle": {"repeat_middle": True},
            "different_voice": {"different_voice": True},
            "existing_slur": {"existing_slur": True},
        }.items():
            with self.subTest(negative=name):
                unresolved = case(**kwargs)
                negative_measure = unresolved["measures"][0]
                self.assertNotIn(producer.SLUR_PROJECTED_WARNING, negative_measure["warnings"])
                self.assertTrue(all(
                    e["slur"] is None or (name == "existing_slur" and e["id"] == "n002")
                    for e in negative_measure["events"]
                ))
                curve_notes = [
                    u for u in unresolved["uncertainties"]
                    if u["id"].startswith("sem-curve-")
                ]
                self.assertEqual(len(curve_notes), 1)
                self.assertIn("admits 0 vertically proximate events", curve_notes[0]["reason"])

    def test_high_short_arc_over_first_two_of_three_beamed_notes_needs_near_box_pair(self):
        # p003-s01 m3 and p004-s04 m3 each have a short high arc touching the
        # first two boxes of a three-note beam group; the third box is only
        # within the broad 12px endpoint tolerance.  The narrow branch may
        # project only that near pair.  If the raw arc actually touches the
        # third box, is wider than the two selected boxes together, lacks a
        # beam, or has ambiguous pitch/voice/relationship evidence, it stays
        # unresolved.
        def case(
            *, third_x: float = 164.0, same_pitch: bool = False,
            third_voice: str = "1", no_beam: bool = False,
            existing_slur: bool = False, oversized_arc: bool = False,
        ):
            first = event("n001", 100, 60)
            second = event("n002", 130, 60)
            third = event("n003", 175.5 if oversized_arc else third_x, 60)
            first.update(
                step="G", octave=5, duration="1/8", type="32nd",
                onset="1/2", voice="1",
            )
            second.update(
                step="G" if same_pitch else "A", octave=5,
                duration="1/8", type="32nd", onset="5/8", voice="1",
            )
            third.update(
                step="B", octave=5, duration="1/4", type="16th",
                onset="3/4", voice=third_voice,
            )
            if existing_slur:
                second["slur"] = {"start": True, "stop": False, "kind": "legato"}
            events = [first, second, third]
            candidates = [
                candidate(0, 100, 60, 0),
                candidate(1, 130, 60, 1),
                candidate(2, 175.5 if oversized_arc else third_x, 60, 2),
            ]
            rows = [
                raw("meterSig_4_4", 10, 10, 30, 90),
                raw("measure", 0, 20, 1000, 95),
                raw("note_32nd", 90, 52, 110, 68, voice_slot="1"),
                raw("note_32nd", 120, 52, 140, 68, voice_slot="1"),
                raw(
                    "note_16th", (175.5 if oversized_arc else third_x) - 10,
                    52, (175.5 if oversized_arc else third_x) + 10, 68,
                    voice_slot=third_voice,
                ),
            ]
            if not no_beam:
                rows.append(raw("beam", 94, 30, 145, 40, conf=0.999))
            rows.append(raw(
                "curve", 111, 10, 154 if oversized_arc else 143, 20, conf=0.596,
            ))
            return producer.project_semantics(
                line(events), rows, candidates, width=W, height=H,
            )

        projected = case()
        measure = projected["measures"][0]
        by_id = {item["id"]: item for item in measure["events"]}
        self.assertEqual(
            by_id["n001"]["slur"], {"start": True, "stop": False, "kind": "legato"},
        )
        self.assertEqual(
            by_id["n002"]["slur"], {"start": False, "stop": True, "kind": "legato"},
        )
        self.assertIsNone(by_id["n003"]["slur"])
        self.assertTrue(all(item["tie"] is None for item in measure["events"]))
        self.assertIn(producer.SLUR_PROJECTED_WARNING, measure["warnings"])
        self.assertFalse(any(
            uncertainty["id"].startswith("sem-curve-")
            for uncertainty in projected["uncertainties"]
        ))

        for name, kwargs in {
            "third_box_attached": {"third_x": 154.0},
            "same_pitch_pair": {"same_pitch": True},
            "different_voice": {"third_voice": "2"},
            "missing_beam": {"no_beam": True},
            "existing_slur": {"existing_slur": True},
            "arc_wider_than_two_boxes": {"oversized_arc": True},
        }.items():
            with self.subTest(negative=name):
                unresolved = case(**kwargs)
                negative_measure = unresolved["measures"][0]
                self.assertNotIn(producer.SLUR_PROJECTED_WARNING, negative_measure["warnings"])
                self.assertTrue(all(
                    item["slur"] is None or (name == "existing_slur" and item["id"] == "n002")
                    for item in negative_measure["events"]
                ))
                curve_notes = [
                    uncertainty for uncertainty in unresolved["uncertainties"]
                    if uncertainty["id"].startswith("sem-curve-")
                ]
                self.assertEqual(len(curve_notes), 1)
                self.assertIn("admits 0 vertically proximate events", curve_notes[0]["reason"])

    def test_overlapping_curve_fragment_resolves_only_from_unique_connected_arc_pixel_evidence(self):
        width, height = float(producer.DETECTOR_WIDTH), 120.0

        def pixel_event(eid, x, step):
            item = event(eid, 0, 0)
            item.update(
                bbox=[(x - 10) / width, 32 / height, (x + 10) / width, 48 / height],
                step=step, octave=6, duration="1/2", type="eighth",
                onset="0" if eid == "n001" else "1/2", voice="1",
            )
            return item

        events = [pixel_event("n001", 100, "D"), pixel_event("n002", 150, "C")]
        candidates = [candidate(0, 100, 40, 0), candidate(1, 150, 40, 1)]
        base_rows = [
            raw("meterSig_4_4", 10, 10, 30, 90),
            raw("measure", 0, 30, 2380, 95),
            raw("note_eighth", 90, 32, 110, 48, voice_slot="1"),
            raw("note_eighth", 140, 32, 160, 48, voice_slot="1"),
        ]
        # One visible connected arc belongs wholly to the second raw box; the
        # first overlapping raw box covers only a left-hand fragment of it.
        owner_box = raw("curve", 107, 19, 144, 31, conf=0.06)
        fragment_box = raw("curve", 60, 16, 115, 28, conf=0.05)
        arc_pixels = {
            (x, y) for x in range(111, 140) for y in (21, 22, 23)
        }
        with tempfile.TemporaryDirectory() as tmp:
            good = Path(tmp) / "good.png"
            good.write_bytes(gray_png(producer.DETECTOR_WIDTH, 120, arc_pixels))
            out = producer.project_semantics(
                line(events), [*base_rows, fragment_box, owner_box], candidates,
                width=width, height=height, image_path=good,
            )
            measure = out["measures"][0]
            by_id = {e["id"]: e for e in measure["events"]}
            self.assertEqual(by_id["n001"]["slur"], {"start": True, "stop": False, "kind": "legato"})
            self.assertEqual(by_id["n002"]["slur"], {"start": False, "stop": True, "kind": "legato"})
            self.assertIn(producer.SLUR_PROJECTED_WARNING, measure["warnings"])
            self.assertIn(producer.OVERLAPPING_CURVE_PIXEL_WARNING, measure["warnings"])
            self.assertFalse(any(u["id"].startswith("sem-curve-") for u in out["uncertainties"]))

            # Two raw boxes both completely enclosing the same arc are still
            # ambiguous: pixel ink alone does not choose a raw owner.
            both = Path(tmp) / "both.png"
            both.write_bytes(gray_png(producer.DETECTOR_WIDTH, 120, arc_pixels))
            duplicate_owner = raw("curve", 105, 18, 148, 32, conf=0.05)
            out = producer.project_semantics(
                line(events), [*base_rows, owner_box, duplicate_owner], candidates,
                width=width, height=height, image_path=both,
            )
            self.assertNotIn(producer.SLUR_PROJECTED_WARNING, out["measures"][0]["warnings"])
            self.assertTrue(all(e["slur"] is None for e in out["measures"][0]["events"]))
            self.assertIn("overlap", json.dumps(out["uncertainties"]))

            # More than one residual connected arc is not a unique owner.
            two_arcs = set(arc_pixels) | {
                (x, y) for x in range(124, 139) for y in (25, 26, 27)
            }
            split = Path(tmp) / "split.png"
            split.write_bytes(gray_png(producer.DETECTOR_WIDTH, 120, two_arcs))
            out = producer.project_semantics(
                line(events), [*base_rows, fragment_box, owner_box], candidates,
                width=width, height=height, image_path=split,
            )
            self.assertNotIn(producer.OVERLAPPING_CURVE_PIXEL_WARNING, out["measures"][0]["warnings"])
            self.assertTrue(all(e["slur"] is None for e in out["measures"][0]["events"]))
            self.assertIn("overlap", json.dumps(out["uncertainties"]))

            # Missing image evidence preserves the old fail-closed overlap rule.
            missing = Path(tmp) / "missing.png"
            out = producer.project_semantics(
                line(events), [*base_rows, fragment_box, owner_box], candidates,
                width=width, height=height, image_path=missing,
            )
            self.assertNotIn(producer.OVERLAPPING_CURVE_PIXEL_WARNING, out["measures"][0]["warnings"])
            self.assertTrue(all(e["slur"] is None for e in out["measures"][0]["events"]))
            self.assertIn("overlap", json.dumps(out["uncertainties"]))

    def test_two_separated_curves_with_one_spanning_duplicate_resolve_from_pixel_owners(self):
        width, height = float(producer.DETECTOR_WIDTH), 120.0

        def pixel_event(eid: str, x: int, step: str, onset: str):
            item = event(eid, 0, 0)
            item.update(
                bbox=[(x - 10) / width, 32 / height, (x + 10) / width, 48 / height],
                step=step, octave=6, duration="1/2", type="eighth",
                onset=onset, voice="1",
            )
            return item

        events = [
            pixel_event("n001", 100, "D", "0"),
            pixel_event("n002", 150, "C", "1/2"),
            pixel_event("n003", 240, "D", "1"),
            pixel_event("n004", 290, "C", "3/2"),
        ]
        candidates = [
            candidate(0, 100, 40, 0),
            candidate(1, 150, 40, 1),
            candidate(2, 240, 40, 2),
            candidate(3, 290, 40, 3),
        ]
        base_rows = [
            raw("measure", 0, 30, 2380, 95),
            raw("note_eighth", 90, 32, 110, 48, voice_slot="1"),
            raw("note_eighth", 140, 32, 160, 48, voice_slot="1"),
            raw("note_eighth", 230, 32, 250, 48, voice_slot="1"),
            raw("note_eighth", 280, 32, 300, 48, voice_slot="1"),
        ]
        first_owner = raw("curve", 94, 20, 158, 32, conf=0.9)
        second_owner = raw("curve", 234, 20, 298, 32, conf=0.9)
        # One wide low-confidence duplicate covers both arcs; it must not be
        # selected as the owner of either one.
        spanning_duplicate = raw("curve", 90, 16, 302, 34, conf=0.07)
        arc_pixels = {
            (x, y) for x in range(105, 146) for y in (22, 23)
        } | {
            (x, y) for x in range(245, 286) for y in (22, 23)
        }
        with tempfile.TemporaryDirectory() as tmp:
            image = Path(tmp) / "separated.png"
            image.write_bytes(gray_png(producer.DETECTOR_WIDTH, 120, arc_pixels))
            out = producer.project_semantics(
                line(events),
                [*base_rows, first_owner, second_owner, spanning_duplicate],
                candidates, width=width, height=height, image_path=image,
            )
            measure = out["measures"][0]
            by_id = {item["id"]: item for item in measure["events"]}
            for start_id, stop_id in (("n001", "n002"), ("n003", "n004")):
                self.assertEqual(
                    by_id[start_id]["slur"],
                    {"start": True, "stop": False, "kind": "legato"},
                )
                self.assertEqual(
                    by_id[stop_id]["slur"],
                    {"start": False, "stop": True, "kind": "legato"},
                )
            self.assertIn(producer.OVERLAPPING_CURVE_PIXEL_WARNING, measure["warnings"])
            self.assertIn(producer.SLUR_PROJECTED_WARNING, measure["warnings"])
            self.assertFalse(any(
                item["id"].startswith("sem-curve-") for item in out["uncertainties"]
            ))

            # The pixel-box allowance is 2px, not an arbitrary search radius.
            too_short = raw("curve", 94, 25, 158, 32, conf=0.9)
            out = producer.project_semantics(
                line(events),
                [*base_rows, too_short, second_owner, spanning_duplicate],
                candidates, width=width, height=height, image_path=image,
            )
            self.assertNotIn(
                producer.OVERLAPPING_CURVE_PIXEL_WARNING, out["measures"][0]["warnings"],
            )
            self.assertTrue(all(item["slur"] is None for item in out["measures"][0]["events"]))
            self.assertIn("overlap", json.dumps(out["uncertainties"]))

            # A duplicate covering both arcs cannot lend ownership when one
            # separated arc has no partial owner of its own.
            out = producer.project_semantics(
                line(events),
                [*base_rows, first_owner, spanning_duplicate],
                candidates, width=width, height=height, image_path=image,
            )
            self.assertNotIn(
                producer.OVERLAPPING_CURVE_PIXEL_WARNING, out["measures"][0]["warnings"],
            )
            self.assertTrue(all(item["slur"] is None for item in out["measures"][0]["events"]))
            self.assertIn("overlap", json.dumps(out["uncertainties"]))

    def test_unboxed_high_ink_arc_recovers_only_an_isolated_curved_two_column_pair(self):
        width, height = float(producer.DETECTOR_WIDTH), 120.0

        def pixel_event(eid, x, step, onset):
            item = event(eid, 0, 0)
            item.update(
                bbox=[(x - 10) / width, 32 / height, (x + 10) / width, 48 / height],
                step=step, octave=6, duration="1/8", type="32nd",
                onset=onset, voice="1",
            )
            return item

        # A thin isolated arc that bows upward above a raw beam, wholly above
        # the highest notehead boxes.  Both raw detector scales omitted this
        # shape on real systems, so the normalized ink itself is the evidence.
        curved_arc = {
            (x, 6 + round(5 * ((x - 128) / 32) ** 2))
            for x in range(96, 161)
        } | {
            (x, 7 + round(5 * ((x - 128) / 32) ** 2))
            for x in range(96, 161)
        }
        straight_line = {
            (x, y) for x in range(96, 161) for y in (10, 11)
        }
        common_rows = [
            raw("measure", 0, 20, 2380, 95),
            raw("beam", 85, 18, 175, 28, conf=0.99),
        ]

        def run(events, rows, pixels, tmp):
            image = Path(tmp) / "system.png"
            image.write_bytes(gray_png(producer.DETECTOR_WIDTH, 120, pixels))
            return producer.project_semantics(
                line(events), rows,
                [candidate(i, item["bbox"][0] * width + 10, 40, i)
                 for i, item in enumerate(events)],
                width=width, height=height, image_path=image,
            )

        with tempfile.TemporaryDirectory() as tmp:
            pair = [
                pixel_event("n001", 100, "D", "0"),
                pixel_event("n002", 140, "C", "1/8"),
            ]
            rows = [
                *common_rows,
                raw("note_32nd", 90, 32, 110, 48, voice_slot="1"),
                raw("note_32nd", 130, 32, 150, 48, voice_slot="1"),
            ]
            out = run(pair, rows, curved_arc, tmp)
            measure = out["measures"][0]
            by_id = {e["id"]: e for e in measure["events"]}
            self.assertIn(producer.UNBOXED_HIGH_ARC_SLUR_WARNING, measure["warnings"])
            self.assertNotIn(producer.SLUR_PROJECTED_WARNING, measure["warnings"])
            self.assertEqual(
                by_id["n001"]["slur"],
                {"start": True, "stop": False, "kind": "legato"},
            )
            self.assertEqual(
                by_id["n002"]["slur"],
                {"start": False, "stop": True, "kind": "legato"},
            )
            self.assertFalse(any(u["id"].startswith("sem-pixel-arc-") for u in out["uncertainties"]))
            self.assertIsNone(by_id["n001"]["tie"])
            self.assertIsNone(by_id["n002"]["tie"])

            # A flat residual line has the same dimensions but zero upward
            # sag, so it is never promoted to a slur.
            out = run(pair, rows, straight_line, tmp)
            self.assertNotIn(
                producer.UNBOXED_HIGH_ARC_SLUR_WARNING, out["measures"][0]["warnings"],
            )
            self.assertTrue(all(e["slur"] is None for e in out["measures"][0]["events"]))
            self.assertFalse(any(u["id"].startswith("sem-pixel-arc-") for u in out["uncertainties"]))

            # A third printed column under the candidate defeats the pair
            # rule and records why it stays unprojected.
            third = [*pair, pixel_event("n003", 170, "B", "1/4")]
            third_rows = [
                *rows, raw("note_32nd", 160, 32, 180, 48, voice_slot="1"),
            ]
            out = run(third, third_rows, curved_arc, tmp)
            self.assertNotIn(
                producer.UNBOXED_HIGH_ARC_SLUR_WARNING, out["measures"][0]["warnings"],
            )
            self.assertTrue(all(e["slur"] is None for e in out["measures"][0]["events"]))
            notes = [u for u in out["uncertainties"] if u["id"].startswith("sem-pixel-arc-")]
            self.assertEqual(len(notes), 1)
            self.assertIn("admits 3 printed event boxes", notes[0]["reason"])

            # A raw tuplet bracket/digit near the candidate is not a slur.
            tuplet_rows = [
                *rows, raw("tupletNum", 195, 5, 210, 20, conf=0.98),
            ]
            out = run(pair, tuplet_rows, curved_arc, tmp)
            self.assertNotIn(
                producer.UNBOXED_HIGH_ARC_SLUR_WARNING, out["measures"][0]["warnings"],
            )
            self.assertTrue(all(e["slur"] is None for e in out["measures"][0]["events"]))
            self.assertFalse(any(u["id"].startswith("sem-pixel-arc-") for u in out["uncertainties"]))

    def test_below_staff_outgoing_curve_names_only_a_complete_single_last_note(self):
        # p005-s01/s03 both print a long low-voice arc below the final measure
        # and leaving to the right; the following system starts with its A3
        # continuation.  Only the boundary half is visible here.  A raw box
        # that begins 0.2px after the note box, or 12.4px after it (0.4px
        # beyond the generic endpoint tolerance), may name that one outgoing
        # endpoint, but never write a one-sided tie or slur.
        def case(
            *, curve_x0: float = 702.4, curve_y0: float = 88.0,
            curve_x1: float = 1000.0, low_duration: str = "2",
            low_tie=None, second_vertical: bool = False,
        ):
            low = event("n001", 680, 80)
            low.update(
                step="A", octave=3, duration=low_duration, type="half",
                onset="0", voice="2", tie=low_tie,
            )
            last_measure = [low]
            if low_duration == "1":
                filler = event("n002", 800, 40)
                filler.update(
                    step="E", octave=5, duration="1", type="quarter",
                    onset="1", voice="1",
                )
                last_measure.append(filler)
            if second_vertical:
                other = event("n003", 830, 82)
                other.update(
                    step="A", octave=3, duration="1", type="quarter",
                    onset="1/2", voice="3",
                )
                last_measure.append(other)
            measures = [[], last_measure]
            boxes = [[0, 20, 500, 78], [500, 20, 1000, 78]]
            curve = raw("curve", curve_x0, curve_y0, curve_x1, curve_y0 + 9.0)
            uncertainties = []
            slurs, ties, pixel_resolved = producer._project_curves(
                measures, [curve], boxes, W, H, uncertainties,
            )
            return low, (slurs, ties, pixel_resolved), uncertainties

        for label, x0 in {"overlaps_right_edge": 690.2, "starts_beyond_tolerance": 702.4}.items():
            with self.subTest(label=label):
                low, result, uncertainties = case(curve_x0=x0)
                self.assertEqual(result, (set(), set(), set()))
                self.assertEqual(len(uncertainties), 1)
                self.assertEqual(uncertainties[0]["event_id"], "n001")
                self.assertEqual(uncertainties[0]["measure"], 2)
                self.assertIn("leaves the system at the right boundary", uncertainties[0]["reason"])
                self.assertIsNone(low["tie"])
                self.assertIsNone(low["slur"])

        for label, kwargs in {
            "curve_does_not_reach_right_boundary": {"curve_x1": 995.9},
            "curve_is_not_below_measure_frame": {"curve_y0": 70.0},
            "note_does_not_fill_completed_measure_clock": {"low_duration": "1"},
            "ambiguous_second_vertical_note": {"second_vertical": True},
            "existing_tie": {"low_tie": {"start": True, "stop": False}},
        }.items():
            with self.subTest(label=label):
                if label == "note_does_not_fill_completed_measure_clock":
                    # A same-system upper-voice note fills the clock, while
                    # the one below-staff note reaches only half of it.
                    low, result, uncertainties = case(low_duration="1")
                    low["duration"] = "1"
                    self.assertEqual(result, (set(), set(), set()))
                    self.assertEqual(uncertainties[0]["event_id"], None)
                else:
                    low, result, uncertainties = case(**kwargs)
                    self.assertEqual(result, (set(), set(), set()))
                self.assertFalse(any(
                    "leaves the system at the right boundary" in item["reason"]
                    for item in uncertainties
                ))
                self.assertEqual(low["slur"], None)
                if "low_tie" in kwargs:
                    self.assertEqual(low["tie"], kwargs["low_tie"])
                else:
                    self.assertIsNone(low["tie"])

    def test_two_visible_beam_bars_reconcile_raw_32nd_to_16th_only(self):
        def run(*, bars=2, stem_dir="up", note_cls="note_32nd"):
            width = height = 200
            dark = set()
            starts = [62, 78, 94][:bars]
            for start in starts:
                for y in range(start, start + 6):
                    for x in range(105, 180):
                        dark.add((x, y))
            attrs = {"stem_dir": stem_dir, "staff_position": "6", "voice_slot": "1"}
            note = raw(note_cls, 100, 120, 120, 136, conf=0.718, **attrs)
            beam = raw("beam", 105, 60, 180, 118, conf=0.99)
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "two-bars.png"
                image.write_bytes(gray_png(width, height, dark))
                return producer._beam_layer_note_types([note, beam], width, height, image), note

        mapped, note = run()
        self.assertEqual(mapped, {id(note): "16th"})
        mapped, low_note = run(stem_dir="both")
        self.assertEqual(mapped, {id(low_note): "16th"})
        for label, kwargs in {
            "one_bar": {"bars": 1},
            "three_bars": {"bars": 3},
            "both_one_bar": {"bars": 1, "stem_dir": "both"},
            "both_three_bars": {"bars": 3, "stem_dir": "both"},
            "no_stem_direction": {"stem_dir": "<na>"},
            "raw_class_is_not_32nd": {"note_cls": "note_16th"},
        }.items():
            with self.subTest(label=label):
                mapped, _ = run(**kwargs)
                self.assertEqual(mapped, {})

    def test_light_stem_two_thick_bars_with_one_covering_raw_beam_is_16th_only(self):
        def run(*, bars=2, covering_beam=True, beam_below=False,
                stem_dir="up", note_cls="note_32nd", stem_short=False,
                bar_height=9):
            width, height = 200, 160
            dark = set()
            for start in [20 + 16 * index for index in range(bars)]:
                for y in range(start, start + bar_height):
                    for x in range(110, 181):
                        dark.add((x, y))
            for y in range(88, 104):
                for x in range(100, 114):
                    dark.add((x, y))
            stem_top = 50 if stem_short else 20
            gray_values = {
                (x, y): 180
                for y in range(stem_top, 88)
                for x in (113, 114)
            }
            rows = [raw(
                note_cls, 100, 88, 114, 104, conf=0.487,
                stem_dir=stem_dir, dots="<na>", grace="<na>",
                staff_position="9", voice_slot="1",
            )]
            if covering_beam:
                rows.append(raw(
                    "beam", 105, 99 if beam_below else 15, 181,
                    119 if beam_below else 65, conf=0.935,
                ))
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "light-stem-two-bars.png"
                image.write_bytes(gray_png(width, height, dark, gray_values))
                return producer._beam_layer_note_types(
                    rows, width, height, image,
                ), rows[0]

        mapped, note = run()
        self.assertEqual(mapped, {id(note): "16th"})
        self.assertEqual(note["cls"], "note_32nd")
        for label, kwargs in {
            "one_bar": {"bars": 1},
            "three_bars": {"bars": 3},
            "no_covering_beam": {"covering_beam": False},
            "beam_below_note": {"beam_below": True},
            "stem_dir_both_not_this_gate": {"stem_dir": "both"},
            "raw16_not_this_gate": {"note_cls": "note_16th"},
            "stem_shorter_than_three_heads": {"stem_short": True},
            "four_px_rules_are_not_bars": {"bar_height": 4},
        }.items():
            with self.subTest(label=label):
                mapped, _ = run(**kwargs)
                self.assertEqual(mapped, {})
        mapped, note = run(bars=4)
        self.assertEqual(mapped, {id(note): "64th"})

    def test_four_visible_beam_bars_reconcile_raw_32nd_and_16th_to_64th_only(self):
        def run(*, bars=4, stem_dir="up", note_cls="note_32nd",
                dots="<na>", grace="<na>"):
            width = height = 200
            dark = set()
            for start in [4 + 12 * index for index in range(bars)]:
                for y in range(start, start + 5):
                    for x in range(90, 136):
                        dark.add((x, y))
            # Low notes cross thin staff/ledger rules.  Their 4 px height must
            # not be counted as a beam; only the five px printed bars qualify.
            for start in (52, 60):
                for y in range(start, start + 4):
                    for x in range(80, 151):
                        dark.add((x, y))
            for y in range(4, 80):
                for x in (120, 121):
                    dark.add((x, y))
            for y in range(80, 96):
                for x in range(100, 120):
                    dark.add((x, y))
            note = raw(
                note_cls, 100, 80, 120, 96, conf=0.47,
                stem_dir=stem_dir, dots=dots, grace=grace,
            )
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "four-bars.png"
                image.write_bytes(gray_png(width, height, dark))
                return producer._beam_layer_note_types(
                    [note], width, height, image,
                ), note

        for note_cls in ("note_32nd", "note_16th"):
            for stem_dir in ("up", "both"):
                with self.subTest(note_cls=note_cls, stem_dir=stem_dir):
                    mapped, note = run(
                        note_cls=note_cls, stem_dir=stem_dir,
                    )
                    self.assertEqual(mapped, {id(note): "64th"})
        for label, kwargs in {
            "three_bars": {"bars": 3},
            "five_bars": {"bars": 5},
            "down_stem": {"stem_dir": "down"},
            "dotted": {"dots": "1"},
            "grace": {"grace": "1"},
            "raw_class_is_64th": {"note_cls": "note_64th"},
        }.items():
            with self.subTest(label=label):
                mapped, _ = run(**kwargs)
                self.assertEqual(mapped, {})
        width = height = 200
        note = raw(
            "note_32nd", 100, 80, 120, 96, conf=0.47, stem_dir="up",
        )
        self.assertEqual(
            producer._beam_layer_note_types([note], width, height, None), {},
        )

    def test_attached_beam_layers_lower_raw64_and_recover_boundary_gray_32nd(self):
        def run(
            *, bars, note_cls, stem_dir="up", dots="<na>", grace="<na>",
            bar_height=5, stem_short=False, boundary_gray_gap=False,
        ):
            width, height = 200, 140
            dark = set()
            starts = (
                [50, 57, 64][:bars] if stem_short
                else [8 + 10 * index for index in range(bars)]
            )
            for start in starts:
                for y in range(start, start + bar_height):
                    for x in range(104, 160):
                        dark.add((x, y))
            # Thin staff rules are deliberately present beside the beams.
            # At 4 px they do not meet the five-px solid-beam layer floor.
            if not stem_short:
                for start in (60, 66, 71):
                    for y in range(start, start + 4):
                        for x in range(70, 170):
                            dark.add((x, y))
            for y in range(starts[0] if stem_short else 8, 80):
                for x in (120, 121):
                    dark.add((x, y))
            for y in range(80, 96):
                for x in range(100, 120):
                    dark.add((x, y))
            gray_values = {}
            if boundary_gray_gap:
                # Both columns of the anti-aliased stem have one pixel at
                # exactly the old exclusive limit 210.  The strict four-bar
                # path rejects; the explicit adjacent-class path accepts.
                for x in (120, 121):
                    gray_values[(x, 14)] = 210
            note = raw(
                note_cls, 100, 80, 120, 96, conf=0.47,
                stem_dir=stem_dir, dots=dots, grace=grace,
            )
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "attached-bars.png"
                image.write_bytes(gray_png(width, height, dark, gray_values))
                return producer._beam_layer_note_types(
                    [note], width, height, image,
                ), note

        mapped, note = run(bars=3, note_cls="note_64th")
        self.assertEqual(mapped, {id(note): "32nd"})
        mapped, note = run(
            bars=4, note_cls="note_32nd", boundary_gray_gap=True,
        )
        self.assertEqual(mapped, {id(note): "64th"})
        for label, kwargs in {
            "raw64_four_bars_stays64": {"bars": 4, "note_cls": "note_64th"},
            "raw64_two_bars": {"bars": 2, "note_cls": "note_64th"},
            "raw32_three_bars_stays32": {"bars": 3, "note_cls": "note_32nd"},
            "raw32_one_bar": {"bars": 1, "note_cls": "note_32nd"},
            "raw32_two_bars_stays32": {"bars": 2, "note_cls": "note_32nd"},
            "raw16_two_bars": {"bars": 2, "note_cls": "note_16th"},
            "raw64_down_stem": {
                "bars": 3, "note_cls": "note_64th", "stem_dir": "down",
            },
            "raw64_both_stem": {
                "bars": 3, "note_cls": "note_64th", "stem_dir": "both",
            },
            "raw64_no_stem_direction": {
                "bars": 3, "note_cls": "note_64th", "stem_dir": "<na>",
            },
            "raw32_down_stem": {
                "bars": 2, "note_cls": "note_32nd", "stem_dir": "down",
            },
            "raw32_both_stem": {
                "bars": 2, "note_cls": "note_32nd", "stem_dir": "both",
            },
            "raw64_dotted": {
                "bars": 3, "note_cls": "note_64th", "dots": "1",
            },
            "raw64_grace": {
                "bars": 3, "note_cls": "note_64th", "grace": "1",
            },
            "raw32_dotted": {
                "bars": 4, "note_cls": "note_32nd", "dots": "1",
            },
            "raw32_grace": {
                "bars": 4, "note_cls": "note_32nd", "grace": "1",
            },
            "four_px_rules_are_not_beams": {
                "bars": 3, "note_cls": "note_64th", "bar_height": 4,
            },
            "stem_shorter_than_three_heads": {
                "bars": 3, "note_cls": "note_64th", "stem_short": True,
            },
        }.items():
            with self.subTest(label=label):
                mapped, _ = run(**kwargs)
                self.assertEqual(mapped, {})
        width = height = 200
        for note_cls, bars in (("note_64th", 3), ("note_32nd", 4)):
            note = raw(
                note_cls, 100, 80, 120, 96, conf=0.47,
                stem_dir="up", dots="<na>", grace="<na>",
            )
            self.assertEqual(
                producer._beam_layer_note_types([note], width, height, None),
                {},
            )

    def test_highres_missing_64th_recovers_only_with_four_bars_and_two_backed_voices(self):
        def run(*, bars=4, voices=None, note_cls="note_64th", source="hi",
                group_size=1, image=True, drop_positions=()):
            positions = (100.0, 132.0, 164.0, 196.0)
            missing_x = 164.0
            voices = voices or ("1", "1", "1")
            dark = set()
            for start in [4 + 10 * index for index in range(bars)]:
                for y in range(start, start + 5):
                    for x in range(90, 208):
                        dark.add((x, y))
            for x in positions:
                stem_x = int(x) + 9
                for y in range(4, 88):
                    dark.add((stem_x, y))
                for y in range(74, 87):
                    for px in range(int(x) - 8, int(x) + 9):
                        dark.add((px, y))

            rows = [raw("measure", 0, 20, 400, 95)]
            for x, voice in zip((100.0, 132.0, 196.0), voices):
                if x in drop_positions:
                    continue
                rows.append(raw(
                    note_cls, x - 10, 72, x + 10, 88, conf=0.75,
                    stem_dir="up", voice_slot=voice,
                ))
            missing = candidate(0, missing_x, 80, 10)
            missing.update(
                source=source, det_conf=0.892, in_staff=None,
                group_size=group_size, flags=["highres_only"] if source == "hi" else [],
                votes={"S": "E4", "G": None, "A": None, "R": None, "T": None, "C": None},
            )
            with tempfile.TemporaryDirectory() as tmp:
                image_path = Path(tmp) / "four-bars.png"
                image_path.write_bytes(gray_png(1000, 100, dark))
                return producer._recover_highres_only_four_beam_stream_notes(
                    rows, producer._raw_notes(rows), [missing], W, H,
                    image_path if image else None,
                ), rows, missing, dark, image_path

        recovered, rows, missing, dark, image_path = run()
        self.assertEqual(
            recovered[id(missing)],
            {"type": "64th", "duration": "1/16", "voice": "1"},
        )

        # End-to-end projection removes the clock stop only for the eligible
        # highres-only member and retains a transparent raw-row-missing record.
        events, candidates = [], []
        for index, x in enumerate((100.0, 132.0, 164.0, 196.0)):
            events.append(event(f"n{index + 1:03d}", x, 80))
            item = candidate(index, x, 80, index)
            if x == 164.0:
                item.update(
                    source="hi", det_conf=0.892, in_staff=None,
                    flags=["highres_only"], group_size=1,
                    votes={"S": "E4", "G": None, "A": None, "R": None, "T": None, "C": None},
                )
            candidates.append(item)
        with tempfile.TemporaryDirectory() as tmp:
            project_image = Path(tmp) / "four-bars.png"
            project_image.write_bytes(gray_png(1000, 100, dark))
            out = producer.project_semantics(
                line(events), rows, candidates, width=W, height=H,
                image_path=project_image,
            )
        ordered = out["measures"][0]["events"]
        self.assertEqual(
            [(e["id"], e["type"], e["duration"], e["voice"], e["onset"]) for e in ordered],
            [
                ("n001", "64th", "1/16", "1", "0"),
                ("n002", "64th", "1/16", "1", "1/16"),
                ("n003", "64th", "1/16", "1", "1/8"),
                ("n004", "64th", "1/16", "1", "3/16"),
            ],
        )
        self.assertIn(
            producer.HIGHRES_ONLY_FOUR_BEAM_64TH_WARNING,
            out["measures"][0]["warnings"],
        )
        recorded = [
            u for u in out["uncertainties"]
            if str(u.get("id", "")).startswith("sem-missing-")
        ]
        self.assertEqual(len(recorded), 1)
        self.assertEqual(recorded[0]["event_id"], "n003")
        self.assertIn("four pixel-verified beam bars", recorded[0]["reason"])

        for label, kwargs in {
            "three_bars": {"bars": 3},
            "five_bars": {"bars": 5},
            "only_one_backed_neighbour": {"drop_positions": (100.0, 196.0)},
            "disagreeing_neighbour_voice": {"voices": ("1", "2", "1")},
            "neighbour_class_is_not_64th": {"note_cls": "note_32nd"},
            "non_highres_source": {"source": "base"},
            "not_a_singleton_column": {"group_size": 2},
            "missing_image": {"image": False},
        }.items():
            with self.subTest(label=label):
                rejected, _, _, _, _ = run(**kwargs)
                self.assertEqual(rejected, {})

    def test_immediately_below_notehead_outgoing_curve_names_only_a_high_boundary_note(self):
        # p005-s04 ends with an A5 whose curve begins 2.2px after the printed
        # box, lies immediately below that notehead, and leaves the last
        # measure at the right boundary.  The helper may name only that one
        # outgoing endpoint; it must never write a one-sided tie or slur.
        def case(
            *, curve_x0: float = 912.2, curve_y0: float = 51.0,
            curve_x1: float = 992.0, onset: str = "11/8",
            high_tie=None,
        ):
            previous = event("n028", 760, 40)
            previous.update(
                step="A", alter=0, octave=5, duration="1/2", type="eighth",
                onset="7/8", voice="1",
            )
            high = event("n029", 900, 40)
            high.update(
                step="A", alter=0, octave=5, duration="1/2", type="eighth",
                onset=onset, voice="1", tie=high_tie,
            )
            last_measure = [previous, high]
            measures = [[], last_measure]
            boxes = [[0, 20, 500, 78], [500, 20, 1000, 78]]
            curve = raw("curve", curve_x0, curve_y0, curve_x1, curve_y0 + 9.0)
            uncertainties = []
            slurs, ties, pixel_resolved = producer._project_curves(
                measures, [curve], boxes, W, H, uncertainties,
            )
            return high, (slurs, ties, pixel_resolved), uncertainties

        high, result, uncertainties = case()
        self.assertEqual(result, (set(), set(), set()))
        self.assertEqual(len(uncertainties), 1)
        self.assertEqual(uncertainties[0]["event_id"], "n029")
        self.assertEqual(uncertainties[0]["measure"], 2)
        self.assertIn("immediately below this notehead", uncertainties[0]["reason"])
        self.assertIn("leaves the system at the right boundary", uncertainties[0]["reason"])
        self.assertIn("open-ended curve remains unprojected", uncertainties[0]["reason"])
        self.assertIsNone(high["tie"])
        self.assertIsNone(high["slur"])

        for label, kwargs in {
            "curve_not_below_notehead": {"curve_y0": 45.0},
            "curve_starts_after_small_post_head_margin": {"curve_x0": 925.0},
            "curve_does_not_approach_right_boundary": {"curve_x1": 980.0},
            "note_does_not_reach_completed_measure_end": {"onset": "5/8"},
            "existing_tie": {"high_tie": {"start": True, "stop": False}},
        }.items():
            with self.subTest(label=label):
                high, result, uncertainties = case(**kwargs)
                self.assertEqual(result, (set(), set(), set()))
                self.assertFalse(any(
                    "immediately below this notehead" in item["reason"]
                    for item in uncertainties
                ))
                self.assertIsNone(high["slur"])
                if "high_tie" in kwargs:
                    self.assertEqual(high["tie"], kwargs["high_tie"])
                else:
                    self.assertIsNone(high["tie"])

    def test_cross_barline_same_pitch_curve_requires_a_complete_adjacent_tie_clock(self):
        def case(
            *,
            second_step="A",
            first_duration="2",
            second_onset="0",
            second_voice="2",
            first_tie=None,
            nonadjacent=False,
        ):
            first = event("n001", 100, 70)
            first.update(
                step="A", octave=3, duration=first_duration, type="half",
                onset="0", voice="2", tie=first_tie,
            )
            measure_one = [first]
            if first_duration != "2":
                # Keep the first measure's completed end at two quarters,
                # while the candidate low note itself no longer reaches it.
                filler = event("n002", 250, 40)
                filler.update(
                    step="E", octave=5, duration="1/2", type="eighth",
                    onset="3/2", voice="1",
                )
                measure_one.append(filler)
            stop = event("n003", 650, 70)
            stop.update(
                step=second_step, octave=3, duration="2", type="half",
                onset=second_onset, voice=second_voice,
            )
            measures = [measure_one, [stop]]
            boxes = [[0, 20, 500, 95], [500, 20, 1000, 95]]
            if nonadjacent:
                empty = event("n004", 850, 40)
                empty.update(
                    step="E", octave=5, duration="1/2", type="eighth",
                    onset="0", voice="1",
                )
                measures.insert(1, [empty])
                boxes = [[0, 20, 330, 95], [330, 20, 660, 95], [660, 20, 1000, 95]]
                # Keep both admitted endpoints in first and last measures.
                first["bbox"] = [(100 - 10) / W, (70 - 8) / H, (100 + 10) / W, (70 + 8) / H]
                stop["bbox"] = [(850 - 10) / W, (70 - 8) / H, (850 + 10) / W, (70 + 8) / H]
            uncertainties = []
            slurs, ties, pixel_resolved = producer._project_curves(
                measures,
                [raw("curve", 110, 78, 855 if nonadjacent else 645, 84, conf=0.94)],
                boxes, W, H, uncertainties,
            )
            return measures, (slurs, ties, pixel_resolved), uncertainties

        measures, (slurs, ties, pixel_resolved), uncertainties = case()
        self.assertEqual((slurs, ties, pixel_resolved), (set(), {0, 1}, set()))
        first, second = measures[0][0], measures[1][0]
        self.assertEqual(first["tie"], {"start": True, "stop": False})
        self.assertEqual(second["tie"], {"start": False, "stop": True})
        self.assertIsNone(first["slur"])
        self.assertIsNone(second["slur"])
        self.assertEqual(uncertainties, [])

        for label, kwargs in {
            "different_pitch": {"second_step": "B"},
            "first_not_at_measure_end": {"first_duration": "1"},
            "second_not_at_next_onset_zero": {"second_onset": "1/2"},
            "different_voice": {"second_voice": "1"},
            "existing_tie": {"first_tie": {"start": True, "stop": False}},
            "not_adjacent": {"nonadjacent": True},
        }.items():
            with self.subTest(label=label):
                measures, (slurs, ties, pixel_resolved), uncertainties = case(**kwargs)
                self.assertEqual((slurs, ties, pixel_resolved), (set(), set(), set()))
                for measure in measures:
                    for item in measure:
                        self.assertIsNone(item["slur"])
                        if item is measures[0][0] and kwargs.get("first_tie") is not None:
                            self.assertEqual(item["tie"], kwargs["first_tie"])
                        else:
                            self.assertIsNone(item["tie"])
                self.assertEqual(len(uncertainties), 1)
                self.assertIn("spans more than one measure", uncertainties[0]["reason"])

    def test_same_pitch_curve_rejects_missing_or_noncontiguous_voice_clock(self):
        first = event("n001", 100, 40)
        second = event("n002", 150, 40)
        first.update(
            step="D", octave=6, duration=None, type=None, onset="0", voice="1",
        )
        second.update(
            step="D", octave=6, duration=None, type=None, onset="1/2", voice="1",
        )
        for expected_reason in (
            "lack concrete written durations",
            "not contiguous in one voice clock",
        ):
            with self.subTest(expected_reason=expected_reason):
                if expected_reason == "not contiguous in one voice clock":
                    first.update(duration="1/2", type="eighth")
                    second.update(duration="1/2", type="eighth", onset="1")
                uncertainties = []
                slurs, ties, pixel_resolved = producer._project_curves(
                    [[first, second]], [raw("curve", 106, 20, 144, 30, conf=0.06)],
                    [[0, 20, 1000, 95]], W, H, uncertainties,
                )
                self.assertEqual((slurs, ties, pixel_resolved), (set(), set(), set()))
                self.assertTrue(
                    all(e["tie"] is None and e["slur"] is None for e in (first, second))
                )
                self.assertIn(expected_reason, uncertainties[0]["reason"])

    def test_same_pitch_tie_in_one_voice_may_cross_only_other_voice_columns(self):
        def project_case(*, middle_voice="1", middle_kind="note",
                         endpoint_duration="1", middle_rest=False):
            first = event("n001", 100, 60)
            middle = event("n002", 125, 40)
            second = event("n003", 150, 60)
            for item, onset, duration in (
                (first, "0", endpoint_duration),
                (second, "0" if endpoint_duration != "1" else "1", "1"),
            ):
                item.update(
                    step="A", alter=0, octave=3, type="quarter",
                    duration=duration, onset=onset, voice="2",
                )
            middle.update(
                kind="rest" if middle_kind == "rest" else "note",
                rest=middle_rest, step=None if middle_kind == "rest" else "D",
                octave=None if middle_kind == "rest" else 5,
                type="quarter", duration="1", onset="0", voice=middle_voice,
            )
            rows = [
                raw("measure", 0, 20, 1000, 95),
                raw("note_quarter", 90, 52, 110, 68, voice_slot="2"),
                raw("note_quarter", 115, 32, 135, 48),
                raw("note_quarter", 140, 52, 160, 68, voice_slot="2"),
                raw("curve", 104, 69, 146, 75, conf=0.997),
            ]
            uncertainties = []
            events = [first, middle, second]
            slurs, ties, _ = producer._project_curves(
                [events], rows, [[0, 20, 1000, 95]],
                W, H, uncertainties,
            )
            return events, slurs, ties, uncertainties

        events, slurs, ties, uncertainties = project_case()
        self.assertEqual((slurs, ties), (set(), {0}))
        self.assertEqual(events[0]["tie"], {"start": True, "stop": False})
        self.assertEqual(events[2]["tie"], {"start": False, "stop": True})
        self.assertIsNone(events[1]["tie"])
        self.assertIsNone(events[0]["slur"])
        self.assertIsNone(events[2]["slur"])
        self.assertEqual(
            [u for u in uncertainties if u["id"].startswith("sem-curve-")], []
        )
        for name, kwargs in {
            "same-voice intervening note": {"middle_voice": "2"},
            "unspecified intervening voice": {"middle_voice": "unspecified"},
            "intervening rest": {"middle_kind": "rest", "middle_rest": True},
            "non-contiguous endpoint clock": {"endpoint_duration": "1/2"},
        }.items():
            with self.subTest(name=name):
                events, slurs, ties, uncertainties = project_case(**kwargs)
                self.assertEqual((slurs, ties), (set(), set()))
                self.assertTrue(all(e["tie"] is None for e in events))
                self.assertEqual(
                    len([u for u in uncertainties
                         if u["id"].startswith("sem-curve-")]), 1
                )

    def test_requires_pitch_only_1_0_input_and_matching_candidate_count(self):
        rows = [raw("measure", 0, 20, 1000, 95)]
        with self.assertRaises(producer.ProducerError):
            producer.project_semantics(
                {**line([]), "schema_version": "recognition.line_result/1.1"},
                rows, [], width=W, height=H,
            )
        with self.assertRaises(producer.ProducerError):
            producer.project_semantics(line([event("n001", 110, 40)]), rows, [], width=W, height=H)

    def test_missing_trailing_measure_frame_is_recovered_only_from_two_raw_barlines(self):
        rows = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 450, 95),
            raw("barLine_single", 464, 20, 468, 95),
            raw("barLine_final", 996, 20, 1000, 95),
            raw("note_16th", 90, 30, 110, 50),
            raw("note_16th", 160, 30, 180, 50),
            raw("note_16th", 640, 30, 660, 50),
            raw("note_16th", 710, 30, 730, 50),
        ]
        events = [
            event("n001", 100, 40), event("n002", 170, 40),
            event("n003", 650, 40), event("n004", 720, 40),
        ]
        cands = [
            candidate(0, 100, 40, 0), candidate(1, 170, 40, 1),
            candidate(2, 650, 40, 2), candidate(3, 720, 40, 3),
        ]
        out = producer.project_semantics(line(events), rows, cands, width=W, height=H)
        self.assertEqual(len(out["measures"]), 2)
        self.assertEqual(
            [[e["id"] for e in m["events"]] for m in out["measures"]],
            [["n001", "n002"], ["n003", "n004"]],
        )
        self.assertEqual(
            [[e["onset"] for e in m["events"]] for m in out["measures"]],
            [["0", "1/4"], ["0", "1/4"]],
        )
        self.assertEqual(out["measures"][1]["barline_end"], "final")
        self.assertIn(
            producer.TRAILING_MEASURE_FRAME_RECOVERED_WARNING,
            out["measures"][1]["warnings"],
        )
        self.assertNotIn(
            producer.TRAILING_MEASURE_FRAME_RECOVERED_WARNING,
            out["measures"][0]["warnings"],
        )
        # One trailing barline does not enclose a new measure: keep the old
        # failure to identify it instead of inventing a boundary.
        without_final = [r for r in rows if r["cls"] != "barLine_final"]
        incomplete = producer.project_semantics(line(events), without_final, cands, width=W, height=H)
        self.assertEqual(len(incomplete["measures"]), 1)
        self.assertFalse(any(
            producer.TRAILING_MEASURE_FRAME_RECOVERED_WARNING in m["warnings"]
            for m in incomplete["measures"]
        ))

    def test_morph_only_pitch_ghost_on_raw_accidental_is_dropped_without_blocking_clock(self):
        rows = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 500, 95),
            raw("accid_sharp", 98, 27, 115, 53, conf=0.984),
            raw("note_16th", 128, 30, 148, 46, voice_slot="1"),
            raw("note_16th", 188, 30, 208, 46, voice_slot="1"),
        ]
        ghost_event = event("n001", 106, 40)
        events = [ghost_event, event("n002", 138, 40), event("n003", 198, 40)]
        ghost = candidate(0, 106, 40, 0)
        ghost.update(source="morph", det_conf=None, flags=["low_conf", "morph_only"])
        cands = [ghost, candidate(1, 138, 40, 1), candidate(2, 198, 40, 2)]
        source = line(events)
        source["uncertainties"] = [
            {"id": "u_ghost", "event_id": "n001", "reason": "morph_only", "kind": "ambiguous"},
        ]
        out = producer.project_semantics(source, rows, cands, width=W, height=H)
        kept = out["measures"][0]["events"]
        self.assertEqual([e["id"] for e in kept], ["n002", "n003"])
        self.assertEqual([e["onset"] for e in kept], ["0", "1/4"])
        self.assertFalse(any(u["id"] == "u_ghost" for u in out["uncertainties"]))
        dropped = [
            u for u in out["uncertainties"]
            if u["id"] == "sem-dropped-morph-accidental-001"
        ]
        self.assertEqual(len(dropped), 1)
        self.assertEqual(dropped[0]["event_id"], "n001")
        self.assertEqual(dropped[0]["measure"], 1)
        # A non-morph candidate in the same accidental box is still an
        # unmatched pitch candidate and must keep the fail-closed clock stop.
        base_ghost = dict(ghost, source="base", flags=[])
        unchanged = producer.project_semantics(
            line(events), rows, [base_ghost, *cands[1:]], width=W, height=H,
        )
        kept2 = unchanged["measures"][0]["events"]
        self.assertEqual(len(kept2), 3)
        self.assertIsNone(next(e for e in kept2 if e["id"] == "n001")["onset"])
        self.assertIsNone(next(e for e in kept2 if e["id"] == "n002")["onset"])
        self.assertTrue(any(u["event_id"] == "n001" and u["kind"] == "missing_evidence"
                            for u in unchanged["uncertainties"]))

    def test_highres_blank_gap_ghost_is_dropped_only_with_two_ink_bounded_siblings(self):
        rows = [
            raw("measure", 0, 20, 500, 95),
            raw("note_16th", 100, 30, 120, 46, voice_slot="1"),
            raw("note_16th", 100, 54, 120, 70, voice_slot="1"),
        ]
        events = [event("n001", 110, 38), event("n002", 110, 50), event("n003", 110, 62)]
        upper = candidate(0, 110, 38, 1)
        ghost = candidate(1, 110, 50, 1, width=16)
        ghost.update(
            source="hi", det_conf=0.603, in_staff=None, flags=["highres_only"],
            votes={"S": "E4", "G": None, "A": None, "R": None, "T": None, "C": None},
        )
        lower = candidate(2, 110, 62, 1)
        cands = [upper, ghost, lower]
        # Only the top and bottom edge fragments of the two real sibling
        # noteheads lie inside the candidate box; its middle rows are blank.
        dark = {
            (x, y) for y in list(range(42, 46)) + list(range(55, 58))
            for x in range(102, 118)
        }
        with tempfile.TemporaryDirectory() as tmp:
            image = Path(tmp) / "siblings.png"
            image.write_bytes(gray_png(1000, 100, dark))
            recovered = producer.project_semantics(
                line(events), rows, cands, width=W, height=H, image_path=image,
            )
            kept = recovered["measures"][0]["events"]
            self.assertEqual([e["id"] for e in kept], ["n001", "n003"])
            # Both remaining notes are the two members of the same onset
            # column; unlike before they now receive their concrete onset.
            self.assertEqual([e["onset"] for e in kept], ["0", "0"])
            self.assertIn(
                producer.UNMATCHED_HIGHRES_BLANK_GAP_WARNING,
                recovered["measures"][0]["warnings"],
            )
            dropped = [
                u for u in recovered["uncertainties"]
                if u["id"] == "sem-dropped-highres-blank-gap-001"
            ]
            self.assertEqual(len(dropped), 1)
            self.assertEqual(dropped[0]["event_id"], "n002")
            self.assertEqual(dropped[0]["measure"], 1)
            self.assertEqual(dropped[0]["kind"], "ambiguous")
            self.assertFalse(any(
                str(u.get("id", "")).startswith("sem-missing-")
                for u in recovered["uncertainties"]
            ))

            # A dark pixel in the otherwise blank middle means unexplained
            # third-note ink: retain the candidate and stop the clock.
            with_ink = Path(tmp) / "with-ink.png"
            with_ink.write_bytes(gray_png(1000, 100, dark | {(110, 50)}))
            rejected = producer.project_semantics(
                line(events), rows, cands, width=W, height=H, image_path=with_ink,
            )
            self.assertEqual(
                {e["id"] for e in rejected["measures"][0]["events"]},
                {"n001", "n002", "n003"},
            )
            self.assertIsNone(next(
                e for e in rejected["measures"][0]["events"] if e["id"] == "n002"
            )["onset"])
            self.assertNotIn(
                producer.UNMATCHED_HIGHRES_BLANK_GAP_WARNING,
                rejected["measures"][0]["warnings"],
            )
            self.assertTrue(any(
                u["event_id"] == "n002" and u["kind"] == "missing_evidence"
                for u in rejected["uncertainties"]
            ))

            # No image, non-highres provenance, or only one raw-backed
            # sibling keeps the existing fail-closed behavior.
            for bad_cands, bad_rows, use_image in (
                (cands, rows, False),
                ([upper, dict(ghost, source="base", flags=[]), lower], rows, True),
                (cands, rows[:-1], True),
            ):
                unchanged = producer.project_semantics(
                    line(events), bad_rows, bad_cands, width=W, height=H,
                    image_path=image if use_image else None,
                )
                self.assertEqual(len(unchanged["measures"][0]["events"]), 3)
                self.assertIsNone(next(
                    e for e in unchanged["measures"][0]["events"] if e["id"] == "n002"
                )["onset"])
                self.assertNotIn(
                    producer.UNMATCHED_HIGHRES_BLANK_GAP_WARNING,
                    unchanged["measures"][0]["warnings"],
                )

    def test_no_measure_frame_or_two_barlines_is_explicit_failure(self):
        rows = [raw("note_eighth", 100, 30, 120, 50)]
        with self.assertRaisesRegex(producer.ProducerError, "neither measure frames nor two barlines"):
            producer.project_semantics(
                line([event("n001", 110, 40)]), rows,
                [candidate(0, 110, 40, 0)], width=W, height=H,
            )

    def test_raw_frame_overshoot_recovers_only_the_missed_trailing_measure(self):
        rows = [
            raw("measure", 0, 20, 540, 95),
            raw("barLine_single", 28, 20, 32, 95),
            raw("barLine_single", 498, 20, 502, 95),
            raw("barLine_single", 988, 20, 992, 95),
        ]
        recovered = producer._recover_trailing_measure_box_after_overshoot(
            rows, [[0, 20, 540, 95]], 1000.0,
        )
        self.assertEqual(recovered, [500.0, 20, 990.0, 95])
        # Existing raw frames that stop before the middle barline are owned
        # by the older trailing-frame rule; this helper must not duplicate it.
        short = [rows[0], rows[1], rows[2], rows[3]]
        short[0] = raw("measure", 0, 20, 480, 95)
        self.assertIsNone(producer._recover_trailing_measure_box_after_overshoot(
            short, [[0, 20, 480, 95]], 1000.0,
        ))
        self.assertIsNone(producer._recover_trailing_measure_box_after_overshoot(
            rows, [[0, 20, 540, 95], [700, 20, 900, 95]], 1000.0,
        ))
        self.assertIsNone(producer._recover_trailing_measure_box_after_overshoot(
            rows[:3], [[0, 20, 540, 95]], 1000.0,
        ))

    def test_crossed_overlapping_measure_frames_are_reclipped_to_printed_barlines(self):
        rows = [
            raw("measure", 0, 20, 540, 95),
            raw("measure", 450, 20, 990, 95),
            raw("barLine_single", 48, 20, 52, 95),
            raw("barLine_single", 498, 20, 502, 95),
            raw("barLine_single", 948, 20, 952, 95),
        ]
        xs = [100.0, 480.0, 520.0, 800.0]
        events, candidates = [], []
        for index, x in enumerate(xs):
            eid = f"n{index + 1:03d}"
            events.append(event(eid, x, 38))
            candidates.append(candidate(index, x, 38, index))
            rows.append(raw("note_quarter", x - 10, 30, x + 10, 46))

        reconciled = producer.project_semantics(
            line(events), rows, candidates, width=W, height=H,
        )
        measures = reconciled["measures"]
        self.assertEqual(len(measures), 2)
        self.assertEqual([e["id"] for e in measures[0]["events"]], ["n001", "n002"])
        self.assertEqual([e["id"] for e in measures[1]["events"]], ["n003", "n004"])
        self.assertEqual([e["onset"] for e in measures[0]["events"]], ["0", "1"])
        self.assertEqual([e["onset"] for e in measures[1]["events"]], ["0", "1"])
        self.assertEqual([m["barline_end"] for m in measures], ["single", "single"])
        for measure in measures:
            self.assertIn(
                producer.OVERLAPPING_MEASURE_FRAMES_RECLIPPED_WARNING,
                measure["warnings"],
            )

        # Keep the original fail-closed containing-frame assignment unless
        # exactly two crossed frames and three ordered printed barlines agree.
        self.assertIsNone(producer._reclip_overlapping_measure_boxes_to_barlines(
            rows[:-6], [[0, 20, 540, 95], [450, 20, 990, 95]], W,
        ))
        self.assertIsNone(producer._reclip_overlapping_measure_boxes_to_barlines(
            rows, [[0, 20, 480, 95], [450, 20, 990, 95]], W,
        ))
        self.assertIsNone(producer._reclip_overlapping_measure_boxes_to_barlines(
            rows + [raw("barLine_single", 700, 20, 704, 95)],
            [[0, 20, 540, 95], [450, 20, 990, 95]], W,
        ))
        self.assertIsNone(producer._reclip_overlapping_measure_boxes_to_barlines(
            rows, [[0, 20, 540, 95]], W,
        ))

    def test_beamed_two_note_chord_triplets_use_three_columns_not_six_members(self):
        def chord_triplet_case(*, omit_label: bool = False):
            xs = [100, 150, 200, 300, 350, 400, 500, 550, 600]
            rows = [raw("measure", 0, 20, 1000, 95)]
            events, candidates = [], []
            number = 0
            for group, x in enumerate(xs):
                for y, step, octave in ((32, "E", 6), (64, "G", 5)):
                    number += 1
                    item = event(f"n{number:03d}", x, y)
                    item.update(step=step, octave=octave)
                    events.append(item)
                    candidates.append(candidate(number - 1, x, y, group))
                    rows.append(raw(
                        "note_32nd", x - 10, y - 8, x + 10, y + 8,
                        voice_slot="1",
                    ))
            for beam_index, start in enumerate((80, 280, 480)):
                rows.append(raw("beam", start, 50, start + 140, 70, conf=0.99))
                if not (omit_label and beam_index == 1):
                    rows.append(raw(
                        "tupletNum", start + 65, 5, start + 75, 20, conf=0.99,
                    ))
            # Final ordinary quarter-note chord, outside every beam.
            for y, step, octave in ((32, "E", 6), (64, "G", 5)):
                number += 1
                item = event(f"n{number:03d}", 700, y)
                item.update(step=step, octave=octave)
                events.append(item)
                candidates.append(candidate(number - 1, 700, y, len(xs)))
                rows.append(raw(
                    "note_quarter", 690, y - 8, 710, y + 8,
                    voice_slot="1",
                ))
            out = producer.project_semantics(
                line(events), rows, candidates, width=W, height=H,
            )
            return out

        out = chord_triplet_case()
        measure = out["measures"][0]
        by_id = {item["id"]: item for item in measure["events"]}
        self.assertIn(producer.BEAMED_CHORD_TRIPLET_WARNING, measure["warnings"])
        for number in range(1, 19):
            item = by_id[f"n{number:03d}"]
            self.assertEqual(item["type"], "32nd")
            self.assertEqual(item["duration"], "1/12")
            self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2})
            self.assertEqual(item["voice"], "1")
        self.assertEqual(by_id["n019"]["type"], "quarter")
        self.assertIsNone(by_id["n019"]["tuplet"])
        self.assertEqual(by_id["n019"]["onset"], "3/4")
        # Onsets advance per chord column, not per notehead: both members
        # share each onset and only nine triplet columns consume time.
        self.assertEqual(by_id["n001"]["onset"], "0")
        self.assertEqual(by_id["n002"]["onset"], "0")
        self.assertEqual(by_id["n017"]["onset"], "2/3")
        self.assertEqual(by_id["n018"]["onset"], "2/3")

        incomplete = chord_triplet_case(omit_label=True)
        bad_measure = incomplete["measures"][0]
        self.assertNotIn(producer.BEAMED_CHORD_TRIPLET_WARNING, bad_measure["warnings"])
        self.assertTrue(all(
            item["tuplet"] is None
            for item in bad_measure["events"]
        ))

    def test_missing_chord_siblings_recover_only_from_verified_eight_three_bar_beams(self):
        width, height = 1000.0, 200.0
        xs = [75 + 36 * index for index in range(24)]
        missing_groups = {1, 4, 13, 16, 19}

        def run(*, omit_label: bool = False, omit_bar: bool = False,
                omit_both_raw_rows: bool = False):
            rows = [raw("measure", 0, 20, 1000, 195)]
            events, candidates = [], []
            number = 0
            for group, x in enumerate(xs):
                for member, (y, step) in enumerate(((52, "E"), (82, "G"))):
                    number += 1
                    item = event(f"n{number:03d}", x, y)
                    item.update(
                        step=step, octave=6 if step == "E" else 5,
                        bbox=[
                            (x - 10) / width, (y - 8) / height,
                            (x + 10) / width, (y + 8) / height,
                        ],
                    )
                    events.append(item)
                    candidates.append(candidate(number - 1, x, y, group))
                    drop_raw = group in missing_groups and (
                        member == 1 or (omit_both_raw_rows and group == 4)
                    )
                    if not drop_raw:
                        rows.append(raw(
                            "note_32nd", x - 10, y - 8, x + 10, y + 8,
                            voice_slot="1",
                        ))
            number += 1
            bass = event(f"n{number:03d}", xs[0], 158)
            bass.update(
                step="D", octave=4,
                bbox=[
                    (xs[0] - 10) / width, (158 - 8) / height,
                    (xs[0] + 10) / width, (158 + 8) / height,
                ],
            )
            events.append(bass)
            candidates.append(candidate(number - 1, xs[0], 158, 0))
            rows.append(raw(
                "note_half", xs[0] - 10, 158 - 8, xs[0] + 10, 158 + 8,
                voice_slot="2",
            ))
            dark: set[tuple[int, int]] = set()
            for beam_index, group in enumerate(range(0, 24, 3)):
                left = xs[group] - 5
                right = xs[group + 2] + 5
                rows.append(raw("beam", left, 14, right, 44, conf=0.20))
                bars = [(18, 21), (27, 30), (36, 39)]
                if omit_bar and beam_index == 3:
                    bars = bars[1:]
                for y0, y1 in bars:
                    for y in range(y0, y1 + 1):
                        for x in range(left, right + 1):
                            dark.add((x, y))
                if not (omit_label and beam_index == 2):
                    center = (xs[group] + xs[group + 2]) / 2
                    rows.append(raw(
                        "tupletNum", center - 6, 1, center + 6, 12, conf=0.95,
                    ))
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "p002-s04-chord-beams.png"
                path.write_bytes(gray_png(int(width), int(height), dark))
                return producer.project_semantics(
                    line(events), rows, candidates,
                    width=width, height=height, image_path=path,
                )

        recovered = run()
        measure = recovered["measures"][0]
        self.assertIn(
            producer.BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING,
            measure["warnings"],
        )
        by_id = {item["id"]: item for item in measure["events"]}
        for number in range(1, 49):
            item = by_id[f"n{number:03d}"]
            self.assertEqual(item["type"], "32nd")
            self.assertEqual(item["duration"], "1/12")
            self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2})
            self.assertEqual(item["voice"], "1")
        for group in range(24):
            upper = by_id[f"n{2 * group + 1:03d}"]
            lower = by_id[f"n{2 * group + 2:03d}"]
            expected = producer._rational(producer.Fraction(group, 12))
            self.assertEqual(upper["onset"], expected)
            self.assertEqual(lower["onset"], expected)
        bass = by_id["n049"]
        self.assertEqual(
            (bass["type"], bass["duration"], bass["voice"], bass["onset"]),
            ("half", "2", "2", "0"),
        )
        missing_uncertainties = [
            item for item in recovered["uncertainties"]
            if str(item.get("id", "")).startswith("sem-missing-")
        ]
        self.assertEqual(len(missing_uncertainties), 5)
        self.assertTrue(all(
            "pixel-verified three-bar beam groups" in item["reason"]
            for item in missing_uncertainties
        ))
        self.assertEqual(
            {item["event_id"] for item in missing_uncertainties},
            {f"n{2 * group + 2:03d}" for group in missing_groups},
        )

        for variant in (
            {"omit_label": True},
            {"omit_bar": True},
            {"omit_both_raw_rows": True},
        ):
            rejected = run(**variant)
            rejected_measure = rejected["measures"][0]
            self.assertNotIn(
                producer.BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING,
                rejected_measure["warnings"],
            )
            rejected_by_id = {
                item["id"]: item for item in rejected_measure["events"]
            }
            for group in missing_groups:
                missing = rejected_by_id[f"n{2 * group + 2:03d}"]
                self.assertIsNone(missing["type"])
                self.assertIsNone(missing["duration"])
                self.assertEqual(missing["voice"], "unassigned")
                self.assertIsNone(missing["onset"])

    def test_top_clipped_triplet_labels_require_ink_and_whole_measure_context(self):
        width, height = 1000.0, 200.0
        xs = [75 + 36 * index for index in range(24)]
        missing_groups = {1, 4, 13, 16, 19}

        def run(*, labels):
            # labels maps beam index -> (confidence, y0, y1, draw_ink).
            rows = [raw("measure", 0, 20, 1000, 195)]
            events, candidates = [], []
            number = 0
            for group, x in enumerate(xs):
                for member, (y, step) in enumerate(((52, "E"), (82, "G"))):
                    number += 1
                    item = event(f"n{number:03d}", x, y)
                    item.update(
                        step=step, octave=6 if step == "E" else 5,
                        bbox=[
                            (x - 10) / width, (y - 8) / height,
                            (x + 10) / width, (y + 8) / height,
                        ],
                    )
                    events.append(item)
                    candidates.append(candidate(number - 1, x, y, group))
                    if group in missing_groups and member == 1:
                        continue
                    rows.append(raw(
                        "note_32nd", x - 10, y - 8, x + 10, y + 8,
                        voice_slot="1",
                    ))
            number += 1
            bass = event(f"n{number:03d}", xs[0], 158)
            bass.update(
                step="D", octave=4,
                bbox=[
                    (xs[0] - 10) / width, (158 - 8) / height,
                    (xs[0] + 10) / width, (158 + 8) / height,
                ],
            )
            events.append(bass)
            candidates.append(candidate(number - 1, xs[0], 158, 0))
            rows.append(raw(
                "note_half", xs[0] - 10, 158 - 8, xs[0] + 10, 158 + 8,
                voice_slot="2",
            ))
            dark: set[tuple[int, int]] = set()
            for beam_index, group in enumerate(range(0, 24, 3)):
                left = xs[group] - 5
                right = xs[group + 2] + 5
                rows.append(raw("beam", left, 14, right, 44, conf=0.20))
                for y0, y1 in ((18, 21), (27, 30), (36, 39)):
                    for y in range(y0, y1 + 1):
                        for x in range(left, right + 1):
                            dark.add((x, y))
                if beam_index not in labels:
                    continue
                confidence, label_y0, label_y1, draw_ink = labels[beam_index]
                center = (xs[group] + xs[group + 2]) / 2
                rows.append(raw(
                    "tupletNum", center - 6, label_y0, center + 6, label_y1,
                    conf=confidence,
                ))
                if draw_ink:
                    for y in range(max(0, int(label_y0)), min(199, int(label_y1) + 1)):
                        for x in range(int(center) - 3, int(center) + 4):
                            dark.add((x, y))
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "p004-s02-clipped-triplet-labels.png"
                path.write_bytes(gray_png(int(width), int(height), dark))
                return producer.project_semantics(
                    line(events), rows, candidates,
                    width=width, height=height, image_path=path,
                )

        full = {
            index: (0.20 if index in (5, 6, 7) else 0.95, -3, 10, True)
            for index in range(8)
        }
        recovered = run(labels=full)
        measure = recovered["measures"][0]
        self.assertIn(
            producer.BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING,
            measure["warnings"],
        )
        self.assertIn(
            producer.BEAMED_CHORD_TRIPLET_TOP_CLIPPED_LABELS_WARNING,
            measure["warnings"],
        )
        self.assertNotIn(
            producer.BEAMED_CHORD_TRIPLET_ONE_UNLABELLED_UNIFORM_GROUP_WARNING,
            measure["warnings"],
        )
        self.assertEqual(len(measure["events"]), 49)
        self.assertEqual(
            sum(item["type"] == "32nd" for item in measure["events"]), 48,
        )
        self.assertEqual(
            recovered["uncertainties"][0]["id"], "sem-missing-001",
        )

        seven = {index: value for index, value in full.items() if index != 5}
        recovered = run(labels=seven)
        measure = recovered["measures"][0]
        self.assertIn(
            producer.BEAMED_CHORD_TRIPLET_TOP_CLIPPED_LABELS_WARNING,
            measure["warnings"],
        )
        self.assertIn(
            producer.BEAMED_CHORD_TRIPLET_ONE_UNLABELLED_UNIFORM_GROUP_WARNING,
            measure["warnings"],
        )
        self.assertEqual(48, sum(item["type"] == "32nd" for item in measure["events"]))
        self.assertTrue(all(
            "seven top-clipped ink-backed printed 3 labels" in item["reason"]
            for item in recovered["uncertainties"]
            if item["id"].startswith("sem-missing-")
        ))

        # The missing-label exception is only for a top-clipped label row:
        # fully visible high-confidence rows must still have a label per group.
        high_visible = {
            index: (0.95, 2, 15, True)
            for index in range(8) if index != 5
        }
        # One present label is not clipped, so the all-clipped context fails.
        partly_visible = dict(seven)
        partly_visible[0] = (0.95, 2, 15, True)
        # The omitted label cannot be at the boundary of the eight-group run.
        boundary = {
            index: (0.20 if index in (6, 7) else 0.95, -3, 10, True)
            for index in range(1, 8)
        }
        # A low-confidence clipped row without visible ink is not a printed 3.
        blank_low = dict(full)
        blank_low[5] = (0.20, -3, 10, False)
        blank_low[7] = (0.20, -3, 10, False)
        for variant in (high_visible, partly_visible, boundary, blank_low):
            rejected = run(labels=variant)
            rejected_measure = rejected["measures"][0]
            self.assertNotIn(
                producer.BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING,
                rejected_measure["warnings"],
            )
            self.assertNotIn(
                producer.BEAMED_CHORD_TRIPLET_TOP_CLIPPED_LABELS_WARNING,
                rejected_measure["warnings"],
            )
            for group in missing_groups:
                missing = next(
                    item for item in rejected_measure["events"]
                    if item["id"] == f"n{2 * group + 2:03d}"
                )
                self.assertIsNone(missing["type"])
                self.assertIsNone(missing["duration"])
                self.assertEqual(missing["voice"], "unassigned")
                self.assertIsNone(missing["onset"])

    def test_shared_bass_three_note_first_column_chord_triplets_recover(self):
        width, height = 1000.0, 200.0
        xs = [75 + 36 * index for index in range(24)]
        missing_groups = {1, 4, 13, 16, 19}

        def run(*, omit_label: bool = False, omit_bar: bool = False,
                omit_shared_bass: bool = False, wrong_chord_type: bool = False):
            rows = [raw("measure", 0, 20, 1000, 195)]
            events, candidates, expected_group, missing_ids = [], [], {}, set()
            number = 0
            for group, x in enumerate(xs):
                members = [(32, "E", 6), (64, "G", 5)]
                if group == 0 and not omit_shared_bass:
                    members.append((150, "A", 3))
                for member, (y, step, octave) in enumerate(members):
                    number += 1
                    eid = f"n{number:03d}"
                    item = event(eid, x, y)
                    item.update(
                        step=step, octave=octave,
                        bbox=[
                            (x - 10) / width, (y - 8) / height,
                            (x + 10) / width, (y + 8) / height,
                        ],
                    )
                    events.append(item)
                    candidates.append(candidate(number - 1, x, y, group))
                    expected_group[eid] = group
                    drop_raw = group in missing_groups and member == 1
                    if drop_raw:
                        missing_ids.add(eid)
                    else:
                        if group == 10 and member == 0:
                            cls = "note_16th" if wrong_chord_type else "note_64th"
                        else:
                            cls = "note_32nd"
                        rows.append(raw(
                            cls, x - 10, y - 8, x + 10, y + 8,
                            voice_slot="1",
                        ))
            dark: set[tuple[int, int]] = set()
            for beam_index, group in enumerate(range(0, 24, 3)):
                left = xs[group] - 5
                right = xs[group + 2] + 5
                rows.append(raw("beam", left, 14, right, 44, conf=0.20))
                bars = [(18, 21), (27, 30), (36, 39)]
                if omit_bar and beam_index == 3:
                    bars = bars[1:]
                for y0, y1 in bars:
                    for y in range(y0, y1 + 1):
                        for x in range(left, right + 1):
                            dark.add((x, y))
                if not (omit_label and beam_index == 2):
                    center = (xs[group] + xs[group + 2]) / 2
                    rows.append(raw(
                        "tupletNum", center - 6, 1, center + 6, 12, conf=0.95,
                    ))
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "p002-s03-shared-bass-triplets.png"
                path.write_bytes(gray_png(int(width), int(height), dark))
                return producer.project_semantics(
                    line(events), rows, candidates,
                    width=width, height=height, image_path=path,
                ), expected_group, missing_ids

        recovered, expected_group, missing_ids = run()
        measure = recovered["measures"][0]
        self.assertIn(
            producer.BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING,
            measure["warnings"],
        )
        self.assertEqual(len(measure["events"]), 49)
        for item in measure["events"]:
            self.assertEqual(item["type"], "32nd")
            self.assertEqual(item["duration"], "1/12")
            self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2})
            self.assertEqual(item["voice"], "1")
            expected = producer._rational(
                producer.Fraction(expected_group[item["id"]], 12)
            )
            self.assertEqual(item["onset"], expected)
        self.assertEqual(recovered["time"], {"beats": 2, "beat_type": 4})
        missing_uncertainties = [
            item for item in recovered["uncertainties"]
            if str(item.get("id", "")).startswith("sem-missing-")
        ]
        self.assertEqual(len(missing_uncertainties), len(missing_groups))
        self.assertEqual(
            {item["event_id"] for item in missing_uncertainties},
            missing_ids,
        )
        self.assertTrue(all(
            "pixel-verified three-bar beam groups" in item["reason"]
            for item in missing_uncertainties
        ))

        for variant in (
            {"omit_label": True},
            {"omit_bar": True},
            {"omit_shared_bass": True},
            {"wrong_chord_type": True},
        ):
            rejected, _, _ = run(**variant)
            rejected_measure = rejected["measures"][0]
            self.assertNotIn(
                producer.BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING,
                rejected_measure["warnings"],
            )
            self.assertFalse(any(
                item.get("tuplet") is not None
                for item in rejected_measure["events"]
            ))
            self.assertTrue(any(
                item.get("type") is None
                for item in rejected_measure["events"]
            ))

    def test_pixel_bow_below_chord_selects_upper_member_and_arch_selects_lower(self):
        width, height = float(producer.DETECTOR_WIDTH), 120.0

        def pixel_event(eid, x, y, step, onset):
            item = event(eid, 0, 0)
            item.update(
                step=step, octave=6 if step == "E" else 5,
                type="eighth", duration="1/2", onset=onset, voice="1",
                bbox=[(x - 10) / width, (y - 8) / height,
                      (x + 10) / width, (y + 8) / height],
            )
            return item

        events = [
            pixel_event("n001", 100, 32, "E", "0"),
            pixel_event("n002", 200, 32, "E", "1/2"),
            pixel_event("n003", 100, 64, "G", "0"),
            pixel_event("n004", 200, 64, "G", "1/2"),
        ]
        rows = [raw("curve", 108, 44, 192, 50, conf=0.99)]
        with tempfile.TemporaryDirectory() as tmp:
            def run(shape: str):
                pixels = set()
                for x in range(108, 193):
                    fraction = (x - 150) / 42.0
                    offset = round(4.0 * (1.0 - fraction * fraction))
                    # U bows down (greater y at centre); arch bows up.
                    y = 44 + offset if shape == "U" else 49 - offset
                    pixels.add((x, y))
                path = Path(tmp) / f"{shape}.png"
                path.write_bytes(gray_png(2380, 120, pixels))
                result_events = copy.deepcopy(events)
                result = producer._project_curves(
                    [result_events], copy.deepcopy(rows),
                    [[0, 20, 1000, 95]], width, height, [], image_path=path,
                )
                return (*result, result_events)

            u_slurs, u_ties, _, u_events = run("U")
            self.assertEqual((u_slurs, u_ties), (set(), {0}))
            u_by_id = {item["id"]: item for item in u_events}
            self.assertEqual(u_by_id["n001"]["tie"], {"start": True, "stop": False})
            self.assertEqual(u_by_id["n002"]["tie"], {"start": False, "stop": True})
            self.assertIsNone(u_by_id["n003"]["tie"])
            self.assertIsNone(u_by_id["n004"]["tie"])
            self.assertEqual(
                producer._curve_bow_direction_from_pixels(
                    Path(tmp) / "U.png", [108, 44, 192, 50], width, height,
                ),
                "downward",
            )
            arch_slurs, arch_ties, _, arch_events = run("arch")
            self.assertEqual((arch_slurs, arch_ties), (set(), {0}))
            arch_by_id = {item["id"]: item for item in arch_events}
            self.assertIsNone(arch_by_id["n001"]["tie"])
            self.assertIsNone(arch_by_id["n002"]["tie"])
            self.assertEqual(arch_by_id["n003"]["tie"], {"start": True, "stop": False})
            self.assertEqual(arch_by_id["n004"]["tie"], {"start": False, "stop": True})
            self.assertEqual(
                producer._curve_bow_direction_from_pixels(
                    Path(tmp) / "arch.png", [108, 44, 192, 50], width, height,
                ),
                "upward",
            )

    def test_shared_notehead_plain_down_stem_adds_only_a_lower_voice_quarter(self):
        width, height = 1000, 160

        def run(
            *, stem_dir="both", note_cls="note_16th", image=True, flag=False,
            ink_below=False, stem_gap=False, note_count=8, extra_voice2=False,
        ):
            rows = [
                raw("meterSig_2_4", 10, 10, 30, 90),
                raw("measure", 0, 20, 1000, 95),
            ]
            events, candidates = [], []
            for index in range(note_count):
                x = 100 + 120 * index
                item = event(f"n{index + 1:03d}", x, 40)
                item["bbox"] = [
                    (x - 10) / width, 32 / height, (x + 10) / width, 48 / height,
                ]
                events.append(item)
                candidates.append(candidate(index, x, 40, index))
                rows.append(raw(
                    note_cls if index == 0 else "note_16th",
                    x - 10, 32, x + 10, 48, voice_slot="1",
                    stem_dir=stem_dir if index == 0 else "up",
                ))
            if extra_voice2:
                item = event("n009", 555, 40)
                item["bbox"] = [
                    545 / width, 32 / height, 565 / width, 48 / height,
                ]
                events.append(item)
                candidates.append(candidate(8, 555, 40, 8))
                rows.append(raw(
                    "note_quarter", 545, 32, 565, 48, voice_slot="2",
                    stem_dir="down",
                ))
            dark = {
                (x, y)
                for y in range(32, 48)
                for x in range(90, 110)
            }
            for y in range(44, 101):
                if stem_gap and y == 80:
                    continue
                dark.update({(94, y), (95, y)})
            if flag:
                for y in range(90, 98):
                    for x in range(96, 106):
                        dark.add((x, y))
            if ink_below:
                dark.add((101, 106))
            with tempfile.TemporaryDirectory() as tmp:
                image_path = None
                if image:
                    image_path = Path(tmp) / "shared-head.png"
                    image_path.write_bytes(gray_png(width, height, dark))
                result = producer.project_semantics(
                    line(events), rows, candidates,
                    width=width, height=height, image_path=image_path,
                )
            return result

        result = run()
        measure = result["measures"][0]
        events = measure["events"]
        self.assertEqual([item["id"] for item in events], [f"n{i:03d}" for i in range(1, 10)])
        self.assertEqual(
            [(item["type"], item["duration"], item["voice"], item["onset"]) for item in events[:8]],
            [("16th", "1/4", "1", onset)
             for onset in ["0", "1/4", "1/2", "3/4", "1", "5/4", "3/2", "7/4"]],
        )
        for index, item in enumerate(events[:8]):
            for actual, expected in zip(
                item["bbox"],
                [(100 + 120 * index) / width - 0.01, 0.2,
                 (100 + 120 * index) / width + 0.01, 0.3],
            ):
                self.assertAlmostEqual(actual, expected, places=12)
        lower = events[-1]
        self.assertEqual(lower["id"], "n009")
        self.assertEqual(
            (lower["step"], lower["alter"], lower["octave"], lower["type"],
             lower["duration"], lower["voice"], lower["onset"], lower["dots"],
             lower["grace"], lower["tie"], lower["slur"], lower["tuplet"]),
            ("E", 0, 4, "quarter", "1", "2", "0", 0, False, None, None, None),
        )
        self.assertEqual(lower["bbox"], events[0]["bbox"])
        self.assertEqual(lower["confidence"], events[0]["confidence"])
        self.assertIn(
            producer.SHARED_NOTEHEAD_UNFLAGGED_DOWN_STEM_VOICE2_WARNING,
            measure["warnings"],
        )

        for label, kwargs in {
            "raw_stem_not_both": {"stem_dir": "up"},
            "raw_32nd_without_two_bar_upper_evidence": {"note_cls": "note_32nd"},
            "no_image": {"image": False},
            "down_stem_has_flag": {"flag": True},
            "ink_below_stem_tip": {"ink_below": True},
            "broken_down_stem": {"stem_gap": True},
            "incomplete_two_quarter_upper_clock": {"note_count": 7},
            "another_voice2_already_exists": {"extra_voice2": True},
        }.items():
            with self.subTest(label=label):
                rejected = run(**kwargs)
                rejected_events = rejected["measures"][0]["events"]
                self.assertFalse(
                    producer.SHARED_NOTEHEAD_UNFLAGGED_DOWN_STEM_VOICE2_WARNING
                    in rejected["measures"][0]["warnings"],
                )
                self.assertEqual(
                    len(rejected_events), 9 if kwargs.get("extra_voice2") else (7 if kwargs.get("note_count") == 7 else 8),
                )
                self.assertFalse(any(
                    item["voice"] == "2" and item["type"] == "quarter" and item["id"] != "n009"
                    for item in rejected_events
                ))

    def test_shared_notehead_beamed_triplet_plain_down_stem_adds_only_lower_quarter(self):
        width = 1200

        def run(
            *, raw_stem="<na>", raw_type="note_32nd", raw_voice="1",
            draw_down=True, draw_up=True, flag=False, short_downstem=False,
            ink_below=False, height=160, target_not_lowest=False,
            final_clock_short=False, target_tie=False, only_two_onset_zero=False,
            beam_conf=0.8,
        ):
            events = []

            def add_event(eid, center_y, onset, x_center):
                events.append({
                    "id": eid, "kind": "note", "step": "A", "alter": 0,
                    "octave": 3, "duration": "1/12", "type": "32nd",
                    "dots": 0, "rest": False, "grace": False, "voice": "1",
                    "staff": 1, "onset": onset, "tie": None, "slur": None,
                    "tuplet": {"actual": 3, "normal": 2}, "notehead": None,
                    "finger_left": None, "finger_right": None, "tech": None,
                    "bbox": [
                        (x_center - 10) / width, (center_y - 8) / height,
                        (x_center + 10) / width, (center_y + 8) / height,
                    ],
                    "confidence": 0.77,
                })

            add_event("n001", 40, "0", 100)
            add_event("n002", 90 if target_not_lowest else 60, "0", 100)
            if not only_two_onset_zero:
                add_event("n003", 80, "0", 100)
            for index in range(1, 24):
                add_event(
                    f"n{index + 3:03d}", 40,
                    "1/12" if final_clock_short and index == 23 else f"{index}/12",
                    170 + 30 * (index - 1),
                )
            if target_tie:
                events[2]["tie"] = {"start": True, "stop": False}
            raw_rows = [
                raw("beam", 90, 10, 220, 28, conf=beam_conf, voice_slot="1"),
            ]
            raw_rows = [
                raw(
                    raw_type, 90, 72, 110, 88, conf=0.7,
                    voice_slot=raw_voice, stem_dir=raw_stem,
                ),
            ] + raw_rows
            dark = {
                (x, y)
                for y in range(72, 88)
                for x in range(90, 110)
            }
            if draw_up:
                for y in range(12, 80):
                    dark.update({(108, y), (109, y)})
            if draw_down:
                end_y = 110 if short_downstem else 132
                for y in range(84, end_y + 1):
                    dark.update({(93, y), (94, y)})
            if flag:
                for y in range(124, 133):
                    for x in range(95, 107):
                        dark.add((x, y))
            if ink_below:
                dark.add((99, 140))
            with tempfile.TemporaryDirectory() as tmp:
                image_path = Path(tmp) / "triplet-shared-head.png"
                image_path.write_bytes(gray_png(width, height, dark))
                measure = {"events": events, "warnings": []}
                before = copy.deepcopy(events)
                changed = (
                    producer._project_shared_notehead_beamed_triplet_lower_voice_events(
                        [measure], raw_rows,
                        {"n003": raw_rows[0]},
                        image_path,
                    )
                )
                return changed, measure, before

        changed, measure, before = run()
        events = measure["events"]
        self.assertEqual(changed, {0})
        self.assertEqual(len(events), 27)
        self.assertEqual(events[:26], before)
        lower = events[-1]
        upper = events[2]
        self.assertEqual(lower["id"], "n027")
        self.assertEqual(
            (lower["step"], lower["alter"], lower["octave"], lower["type"],
             lower["duration"], lower["voice"], lower["onset"], lower["dots"],
             lower["grace"], lower["tuplet"]),
            ("A", 0, 3, "quarter", "1", "2", "0", 0, False, None),
        )
        self.assertEqual(lower["bbox"], upper["bbox"])
        self.assertEqual(lower["confidence"], upper["confidence"])

        for label, kwargs in {
            "raw_stem_up": {"raw_stem": "up"},
            "raw_type_16th": {"raw_type": "note_16th"},
            "raw_voice_2": {"raw_voice": "2"},
            "missing_downstem": {"draw_down": False},
            "short_downstem": {"short_downstem": True},
            "flagged_downstem": {"flag": True},
            "ink_below_tip": {"ink_below": True},
            "fewer_than_ten_visible_rows_below": {"height": 140},
            "missing_upward_stem": {"draw_up": False},
            "low_confidence_beam": {"beam_conf": 0.49},
            "target_not_lowest_onset_zero": {"target_not_lowest": True},
            "upper_clock_does_not_end_at_two": {"final_clock_short": True},
            "existing_tie_on_target": {"target_tie": True},
            "only_two_onset_zero_events": {"only_two_onset_zero": True},
        }.items():
            with self.subTest(label=label):
                rejected_changed, rejected_measure, rejected_before = run(**kwargs)
                self.assertEqual(rejected_changed, set())
                self.assertEqual(rejected_measure["events"], rejected_before)
                self.assertEqual(
                    len(rejected_measure["events"]),
                    25 if kwargs.get("only_two_onset_zero") else 26,
                )

    def test_unflagged_down_stem_pixel_helper_rejects_short_or_filled_wide_marks(self):
        width, height = 200, 160
        note_box = [60.0, 52.0, 82.0, 68.0]

        def pixels(*, stem_end=120, flag=False, ink_below=False, hollow=False):
            dark = {
                (x, y)
                for y in range(52, 68)
                for x in range(60, 82)
                if not hollow or y in (52, 53, 66, 67) or x in (60, 61, 80, 81)
            }
            for y in range(64, stem_end + 1):
                dark.update({(62, y), (63, y)})
            if flag:
                for y in range(stem_end - 6, stem_end + 1):
                    for x in range(64, 73):
                        dark.add((x, y))
            if ink_below:
                dark.add((69, stem_end + 6))
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "pixels.png"
                path.write_bytes(gray_png(width, height, dark))
                from PIL import Image
                with Image.open(path) as opened:
                    gray = opened.convert("L")
                    return gray.tobytes()

        proof = producer._unflagged_downward_stem_evidence(
            note_box, pixels(), width, height,
        )
        self.assertIsNotNone(proof)
        self.assertEqual(proof["dark_pixels_below_tip"], 0)
        self.assertLessEqual(proof["stem_body_max_width_px"], 6)
        self.assertGreaterEqual(proof["stem_length_px"], 40)
        for label, kwargs in {
            "short": {"stem_end": 96},
            "flag": {"flag": True},
            "ink_below": {"ink_below": True},
            "hollow_head": {"hollow": True},
        }.items():
            with self.subTest(label=label):
                self.assertIsNone(producer._unflagged_downward_stem_evidence(
                    note_box, pixels(**kwargs), width, height,
                ))
        self.assertIsNone(producer._unflagged_downward_stem_evidence(
            note_box, pixels(), width + 1, height,
        ))

if __name__ == "__main__":
    unittest.main()
