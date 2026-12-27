#!/usr/bin/env python3
"""Stdlib-only tests for D-053 raw candidate semantic projection."""
from __future__ import annotations

import copy
import json
from pathlib import Path
import struct
import tempfile
import unittest
from unittest import mock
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


NINE_GLYPH = [
    "...######....",
    "..#########..",
    ".#####...###.",
    "#####.....##.",
    "####......##.",
    "####......##.",
    "####......###",
    "####......###",
    ".###.....####",
    ".#####..#####",
    "..###########",
    "...##########",
    "..........##.",
    "..........##.",
    "..##....####.",
    "..##....####.",
    "..#########..",
    "..########...",
]


def _paint_glyph(dark_pixels, x0, y0, glyph):
    for dy, row in enumerate(glyph):
        for dx, cell in enumerate(row):
            if cell == "#":
                dark_pixels.add((x0 + dx, y0 + dy))


def nine_tuplet_rows_and_inputs(
    *,
    label_conf: float = 0.99,
    second_label_glyph=None,
    omit_raw_member: int | None = 4,
    conflict_voice_member: int | None = None,
    omit_second_beam: bool = False,
    omit_second_label: bool = False,
    add_tenth_member_to_first_beam: bool = False,
):
    """One half-note chord measure plus two complete nine-note groups.

    The run is eighteen raw ``note_32nd`` rows, with the fourth run member's
    raw row absent (the observed high-res-only case).  Both labels' pixels
    are actual printed-9 shaped masks.  The unaffected first measure's
    simultaneous half notes end at 2 quarters, independently supplying the
    written clock that selects normal=8 for the 9-tuplet (1/9 per note).
    """
    image_height = 100
    run_xs = [200 + 30 * index for index in range(18)]
    rows = [
        raw("measure", 0, 15, 155, 95),
        raw("measure", 165, 15, 970, 95),
    ]
    dark_pixels: set[tuple[int, int]] = set()
    events = []
    candidates = []
    chord_x = 70
    for index, y in enumerate((30, 50, 70)):
        events.append(event(f"n{index + 1:03d}", chord_x, y))
        cand = candidate(index, chord_x, y, 0, width=20.0)
        cand["group_size"] = 3
        candidates.append(cand)
        rows.append(raw(
            "note_half", chord_x - 10, y - 8, chord_x + 10, y + 8,
            voice_slot="1",
        ))

    for index, x in enumerate(run_xs):
        event_index = 3 + index
        events.append(event(f"n{event_index + 1:03d}", x, 50))
        cand = candidate(event_index, x, 50, index + 1, width=20.0)
        cand["group_size"] = 1
        candidates.append(cand)
        if index == omit_raw_member:
            continue
        rows.append(raw(
            "note_32nd", x - 10, 42, x + 10, 58,
            voice_slot="2" if index == conflict_voice_member else "1",
        ))

    beam1 = (run_xs[0] - 5, 24, run_xs[8] + 10, 34)
    beam2 = (run_xs[9] - 5, 24, run_xs[17] + 10, 34)
    rows.append(raw("beam", *beam1, conf=0.99))
    if not omit_second_beam:
        rows.append(raw("beam", *beam2, conf=0.99))
    if add_tenth_member_to_first_beam:
        # Extend only the raw beam's right edge over the next group's first
        # note; the member count becomes ten and the measure must stay raw.
        for row in rows:
            if row["cls"] == "beam" and row["xyxy"][0] == beam1[0]:
                row["xyxy"] = [beam1[0], beam1[1], run_xs[9] + 10, beam1[3]]
                break

    label1 = (316, 4, 329, 22)
    label2 = (586, 4, 599, 22)
    _paint_glyph(dark_pixels, label1[0], label1[1], NINE_GLYPH)
    if not omit_second_label:
        glyph2 = second_label_glyph if second_label_glyph is not None else NINE_GLYPH
        _paint_glyph(dark_pixels, label2[0], label2[1], glyph2)
        rows.append(raw("tupletNum", *label2, conf=label_conf, voice_slot="1"))
    rows.append(raw("tupletNum", *label1, conf=0.99, voice_slot="1"))

    line_result = line(events)
    measure_template = line_result["measures"][0]
    line_result["measures"] = [
        {**measure_template, "number": 1, "events": events[:3]},
        {**measure_template, "number": 2, "events": events[3:]},
    ]
    png = gray_png(1000, image_height, dark_pixels)
    return rows, line_result, candidates, png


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

    def test_opening_upper_rests_reject_low_confidence_voice_conflict_and_attach_dot(self):
        width, height = 450.0, 242.0
        rows = [
            raw("measure", 44.2, 72.8, 369.0, 134.5, conf=0.986),
            raw("note_half", 181.8, 155.7, 203.0, 172.0, conf=0.968, voice_slot="2"),
            raw("rest_32nd", 186.1, 27.9, 212.9, 85.8, conf=0.55, voice_slot="2"),
            raw("rest_eighth", 281.5, 41.5, 298.1, 71.8, conf=0.979, voice_slot="1"),
            raw("rest_16th", 319.0, 42.2, 340.1, 83.6, conf=0.995, voice_slot="1"),
            raw("dots_1", 340.7, 46.3, 352.6, 57.9, conf=0.987),
        ]
        rows[2]["attr_p"] = {"voice_slot": 0.4766}
        rows[2]["attr_dist"] = {
            "voice_slot": {"1": 0.43, "2": 0.4766, "3": 0.0869, "4": 0.0063}
        }
        rows[1]["attr_p"] = {"voice_slot": 0.9823}
        rows[3]["attr_p"] = {"voice_slot": 0.6866}
        rows[4]["attr_p"] = {"voice_slot": 0.9728}
        base_event = event("n001", 192.4, 163.8)
        base_event["bbox"] = [
            181.8 / width, 155.7 / height, 203.0 / width, 172.0 / height
        ]
        out = producer.project_semantics(
            line([base_event]), rows, [candidate(0, 192.4, 163.8, 0)],
            width=width, height=height,
        )
        events = out["measures"][0]["events"]
        self.assertEqual([e["id"] for e in events], ["r001", "n001", "r002", "r003"])
        self.assertEqual(
            [(e["kind"], e["type"], e["duration"], e["dots"], e["voice"], e["onset"])
             for e in events],
            [
                ("rest", "32nd", "1/8", 0, "1", "0"),
                ("note", "half", "2", 0, "2", "0"),
                ("rest", "eighth", "1/2", 0, "1", "1/8"),
                ("rest", "16th", "3/8", 1, "1", "5/8"),
            ],
        )
        self.assertNotIn(
            "sem-rest-outside-measure-frame-002",
            [u["id"] for u in out["uncertainties"]],
        )
        self.assertFalse(any("sem-rest-" in u["id"] for u in out["uncertainties"]))
        by_voice: dict[str, list[tuple[str, str]]] = {}
        for e in events:
            by_voice.setdefault(e["voice"], []).append((e["id"], e["onset"]))
        self.assertEqual(by_voice["1"], [("r001", "0"), ("r002", "1/8"), ("r003", "5/8")])
        self.assertEqual(by_voice["2"], [("n001", "0")])

    def test_confident_rest_voice_is_not_rewritten_by_a_simultaneous_other_voice(self):
        rows = [
            raw("measure", 44.2, 72.8, 369.0, 134.5),
            raw("note_half", 181.8, 155.7, 203.0, 172.0, conf=0.968, voice_slot="2"),
            raw("rest_32nd", 186.1, 27.9, 212.9, 85.8, conf=0.75, voice_slot="2"),
        ]
        rows[1]["attr_p"] = {"voice_slot": 0.9823}
        rows[2]["attr_p"] = {"voice_slot": 0.88}
        out = producer.project_semantics(
            line([event("n001", 192.4, 163.8)]), rows,
            [candidate(0, 192.4, 163.8, 0)], width=450.0, height=242.0,
        )
        rest = next(e for e in out["measures"][0]["events"] if e["kind"] == "rest")
        self.assertEqual((rest["voice"], rest["type"], rest["duration"]), ("2", "32nd", "1/8"))

    def test_rest_dot_requires_one_high_confidence_dot_in_the_immediate_right_span(self):
        for dot_conf, dot_box in [
            (0.5, (340.7, 46.3, 352.6, 57.9)),
            (0.987, (347.0, 46.3, 358.9, 57.9)),
            (0.987, (340.7, 20.0, 352.6, 31.6)),
        ]:
            rows = [
                raw("measure", 44.2, 72.8, 369.0, 134.5),
                raw("rest_16th", 319.0, 42.2, 340.1, 83.6, conf=0.995, voice_slot="1"),
                raw("dots_1", *dot_box, conf=dot_conf),
            ]
            out = producer.project_semantics(
                line([]), rows, [], width=450.0, height=242.0,
            )
            rest = out["measures"][0]["events"][0]
            self.assertEqual((rest["type"], rest["duration"], rest["dots"]), ("16th", "1/4", 0))

    def test_separate_note_dot_requires_unique_owner_confidence_and_ink(self):
        width, height = 400, 100
        note_box = [100.0, 30.0, 120.0, 46.0]
        dot_box = [123.0, 23.0, 132.0, 35.0]
        note = raw(
            "note_quarter", *note_box, conf=0.943,
            voice_slot="2", stem_dir="down",
        )
        dot = raw("dots_1", *dot_box, conf=0.723)
        pixels = bytearray(b"\xff") * (width * height)
        for y in range(24, 35):
            for x in range(123, 132):
                pixels[y * width + x] = 0
        pixels = bytes(pixels)
        self.assertEqual(
            producer._attached_note_dot_count(
                "quarter", note, note_box, [note, dot],
                pixels, width, height,
            ),
            1,
        )
        low_confidence = copy.deepcopy(dot)
        low_confidence["conf"] = 0.49
        self.assertEqual(
            producer._attached_note_dot_count(
                "quarter", note, note_box, [note, low_confidence],
                pixels, width, height,
            ),
            0,
        )
        second_owner = raw(
            "note_eighth", 113.0, 29.0, 121.0, 45.0,
            conf=0.99, voice_slot="2", stem_dir="down",
        )
        self.assertEqual(
            producer._attached_note_dot_count(
                "quarter", note, note_box, [note, second_owner, dot],
                pixels, width, height,
            ),
            0,
        )
        self.assertEqual(
            producer._attached_note_dot_count(
                "quarter", note, note_box,
                [note, dot, raw("dots_1", 124.0, 24.0, 133.0, 36.0, conf=0.8)],
                pixels, width, height,
            ),
            0,
        )
        blank = bytes(b"\xff") * (width * height)
        self.assertEqual(
            producer._attached_note_dot_count(
                "quarter", note, note_box, [note, dot],
                blank, width, height,
            ),
            0,
        )
        self.assertEqual(
            producer._attached_note_dot_count(
                "quarter", note, note_box, [note, dot], None, None, None,
            ),
            0,
        )

    def test_separate_detected_dot_extends_quarter_and_shifts_following_onset(self):
        width, height = 1000.0, 100.0
        dark = {
            (x, y)
            for y in range(24, 34)
            for x in range(123, 132)
        }
        rows = [
            raw("measure", 0, 12, 1000, 95),
            raw("note_quarter", 100, 27, 120, 43, conf=0.943,
                voice_slot="2", stem_dir="down"),
            raw("dots_1", 123, 20, 132, 32, conf=0.723),
            raw("note_eighth", 210, 27, 230, 43, conf=0.99,
                voice_slot="2", stem_dir="down"),
        ]
        first = event("n001", 110, 35)
        first["bbox"] = [100 / width, 27 / height, 120 / width, 43 / height]
        second = event("n002", 220, 35)
        second["bbox"] = [210 / width, 27 / height, 230 / width, 43 / height]
        with tempfile.TemporaryDirectory() as tmp:
            image = Path(tmp) / "separate-dot.png"
            image.write_bytes(gray_png(int(width), int(height), dark))
            out = producer.project_semantics(
                line([first, second]), rows,
                [candidate(0, 110, 35, 0), candidate(1, 220, 35, 1)],
                width=width, height=height, image_path=image,
            )
        events = {e["id"]: e for e in out["measures"][0]["events"]}
        self.assertEqual(
            (events["n001"]["type"], events["n001"]["duration"],
             events["n001"]["dots"], events["n001"]["onset"]),
            ("quarter", "3/2", 1, "0"),
        )
        self.assertEqual(
            (events["n002"]["type"], events["n002"]["duration"],
             events["n002"]["dots"], events["n002"]["onset"]),
            ("eighth", "1/2", 0, "3/2"),
        )
        self.assertIn(
            producer.SEPARATE_NOTE_DOT_ATTACHED_WARNING,
            out["measures"][0]["warnings"],
        )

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

    def test_printed_nine_tuplet_glyph_predicate_is_not_a_generic_numeral_accept(self):
        def decided(glyph):
            pixels = bytearray(b"\xff" * (40 * 40))
            for dy, line_text in enumerate(glyph):
                for dx, cell in enumerate(line_text):
                    if cell == "#":
                        pixels[(5 + dy) * 40 + 5 + dx] = 0
            row = raw("tupletNum", 5, 5, 18, 5 + len(glyph), conf=0.99)
            return producer._printed_nine_tuplet_label_evidence(
                row, [5, 5, 18, 5 + len(glyph)], bytes(pixels), 40, 40,
            )

        self.assertEqual({len(line_text) for line_text in NINE_GLYPH}, {13})
        self.assertEqual(len(NINE_GLYPH), 18)
        self.assertTrue(decided(NINE_GLYPH))
        # A 3 has no closed counter; a 9 flipped top-to-bottom resembles a 6
        # with the single counter low rather than in the upper loop.
        three = [
            "....######...",
            "...#######...",
            "..###...###..",
            "..##.....##..",
            ".........##..",
            ".........##..",
            "........###..",
            ".......####..",
            ".........###.",
            ".........###.",
            "..##.....##..",
            "..###...###..",
            "..#########..",
            "....#####....",
            ".............",
            ".............",
            ".............",
            ".............",
        ]
        self.assertFalse(decided(three))
        self.assertFalse(decided(NINE_GLYPH[::-1]))
        self.assertFalse(decided(["#" * 13] * 18))
        low_conf = raw("tupletNum", 5, 5, 18, 23, conf=0.49)
        self.assertFalse(producer._printed_nine_tuplet_label_evidence(
            low_conf, [5, 5, 18, 23], bytes(bytearray(b"\xff" * (40 * 40))), 40, 40,
        ))

    def test_complete_printed_nine_tuplets_use_glyph_groups_and_uniform_clock(self):
        rows, line_result, candidates, png = nine_tuplet_rows_and_inputs()
        with tempfile.TemporaryDirectory() as directory:
            image_path = Path(directory) / "line.png"
            image_path.write_bytes(png)
            out = producer.project_semantics(
                line_result, rows, candidates,
                width=W, height=H, image_path=image_path,
            )
        self.assertEqual(out["time"], {"beats": 2, "beat_type": 4})
        first, second = out["measures"]
        self.assertEqual([e["id"] for e in first["events"]], ["n001", "n002", "n003"])
        self.assertTrue(all(e["type"] == "half" and e["duration"] == "2" for e in first["events"]))
        self.assertTrue(all(e["onset"] == "0" and e["voice"] == "1" for e in first["events"]))
        self.assertNotIn(producer.PRINTED_NINE_TUPLET_WARNING, first["warnings"])
        self.assertIn(producer.PRINTED_NINE_TUPLET_WARNING, second["warnings"])
        self.assertIn(producer.TIME_DERIVED_WARNING, second["warnings"])
        self.assertEqual(len(second["events"]), 18)
        self.assertEqual(
            [e["id"] for e in second["events"]],
            [f"n{index:03d}" for index in range(4, 22)],
        )
        for index, event_out in enumerate(second["events"]):
            self.assertEqual(event_out["type"], "32nd")
            self.assertEqual(event_out["duration"], "1/9")
            self.assertEqual(event_out["tuplet"], {"actual": 9, "normal": 8, "bracket": False})
            self.assertEqual(event_out["voice"], "1")
            self.assertEqual(event_out["onset"], producer._rational(producer.Fraction(index, 9)))
        missing = {
            u["event_id"]: u for u in out["uncertainties"]
            if str(u["id"]).startswith("sem-missing-")
        }
        # The omitted raw row is the fifth member of the first nine group.
        self.assertEqual(set(missing), {"n008"})
        self.assertIn("printed nine-note tuplet label", missing["n008"]["reason"])
        self.assertIn("1/9-quarter", missing["n008"]["reason"])
        changed = [u for u in out["uncertainties"] if u["id"] == "sem-time-derived-001"]
        self.assertEqual(len(changed), 1)
        self.assertNotIn(
            "sem-time-fallback-001",
            {u["id"] for u in out["uncertainties"]},
        )

    def test_printed_nine_tuplet_fails_closed_on_incomplete_or_conflicting_evidence(self):
        solid = ["#" * 13] * 18
        cases = {
            "one raw beam missing": nine_tuplet_rows_and_inputs(omit_second_beam=True),
            "one printed digit missing": nine_tuplet_rows_and_inputs(omit_second_label=True),
            "agreed label low confidence": nine_tuplet_rows_and_inputs(label_conf=0.49),
            "corrupt second digit ink": nine_tuplet_rows_and_inputs(second_label_glyph=solid),
            "one raw member concrete voice conflicts": nine_tuplet_rows_and_inputs(conflict_voice_member=0),
            "extra tenth member under first beam": nine_tuplet_rows_and_inputs(add_tenth_member_to_first_beam=True),
        }
        for name, (case_rows, case_line, case_candidates, case_png) in cases.items():
            with self.subTest(name=name), tempfile.TemporaryDirectory() as directory:
                image_path = Path(directory) / "line.png"
                image_path.write_bytes(case_png)
                out = producer.project_semantics(
                    case_line, case_rows, case_candidates,
                    width=W, height=H, image_path=image_path,
                )
                measure = out["measures"][1]
                self.assertNotIn(producer.PRINTED_NINE_TUPLET_WARNING, measure["warnings"])
                self.assertTrue(any(e["type"] == "32nd" and e["duration"] == "1/8" for e in measure["events"]))
                self.assertTrue(any(e["tuplet"] is None for e in measure["events"]))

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
            self.assertEqual(event_out["tuplet"], {"actual": 3, "normal": 2, "bracket": False})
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

    def test_triplet_residual_ignores_concurrent_lower_voice_half_rest(self):
        # A voice-2 half rest fills its own 2/4 clock.  It must not be
        # subtracted from voice 1's triplet residual or the printed triplet
        # is lost as soon as the rest is accepted.
        rows, events, cands = triplet_rows_and_inputs()
        rows.append(raw(
            "rest_half", 930, 40, 946, 52,
            conf=0.97, voice_slot="2",
        ))
        out = producer.project_semantics(line(events), rows, cands, width=W, height=H)
        measure = out["measures"][0]
        self.assertIn(producer.TRIPLET_RECONCILED_WARNING, measure["warnings"])
        self.assertEqual(len(measure["events"]), 13)
        notes = [e for e in measure["events"] if e["kind"] == "note"]
        self.assertEqual([e["id"] for e in notes], [f"n{i:03d}" for i in range(1, 13)])
        for index, note in enumerate(notes):
            self.assertEqual(note["type"], "16th")
            self.assertEqual(note["duration"], "1/6")
            self.assertEqual(note["tuplet"], {"actual": 3, "normal": 2, "bracket": False})
            self.assertEqual(note["voice"], "1")
            self.assertEqual(note["onset"], producer._rational(producer.Fraction(index, 6)))
        rest = next(e for e in measure["events"] if e["kind"] == "rest")
        self.assertEqual(
            (rest["type"], rest["duration"], rest["voice"], rest["onset"]),
            ("half", "2", "2", "0"),
        )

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

    def test_group_wide_ratio_rows_may_be_absent_only_with_all_complete_beam_labels(self):
        xs = [
            80, 125, 170,
            250, 295, 340,
            420, 465, 510,
            590, 635, 680,
        ]
        base_rows, events, cands = triplet_rows_and_inputs()
        rows = [
            row for row in base_rows
            if row["cls"] != "tuplet_3"
        ]
        # The compact 2380px detector may emit a group-wide tuplet_3 box
        # spanning several member noteheads, and only for some groups.  The
        # independently confident tupletNum and complete three-column beam
        # remain present for every group.
        for group in (0, 1):
            members = xs[group * 3:group * 3 + 3]
            rows.append(raw(
                "tuplet_3", members[0] - 10, 32, members[-1] + 10, 48,
                conf=0.70,
            ))
        out = producer.project_semantics(
            line(events), rows, cands, width=W, height=H,
        )
        measure = out["measures"][0]
        self.assertIn(producer.TRIPLET_RECONCILED_WARNING, measure["warnings"])
        self.assertEqual(len(measure["events"]), 12)
        for event_out in measure["events"]:
            self.assertEqual(event_out["type"], "16th")
            self.assertEqual(event_out["duration"], "1/6")
            self.assertEqual(event_out["tuplet"], {"actual": 3, "normal": 2, "bracket": False})
            self.assertEqual(event_out["voice"], "1")

        missing_label = [
            row for row in rows
            if not (
                row["cls"] == "tupletNum"
                and row["xyxy"][0] < 170
            )
        ]
        for name, case_rows in {
            "no group-wide ratio present": [
                row for row in rows
                if row["cls"] != "tuplet_3"
            ],
            "one group-wide ratio but missing printed label": missing_label,
        }.items():
            with self.subTest(name=name):
                failed = producer.project_semantics(
                    line(events), case_rows, cands, width=W, height=H,
                )["measures"][0]
                self.assertNotIn(
                    producer.TRIPLET_RECONCILED_WARNING, failed["warnings"],
                )
                self.assertTrue(any(
                    e["duration"] is None for e in failed["events"]
                ))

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
            self.assertEqual(event_out["tuplet"], {"actual": 3, "normal": 2, "bracket": False})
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
        self.assertEqual(by_id["n001"]["slur"], {"start": True, "stop": False, "kind": "legato", "direction": "above"})
        self.assertEqual(by_id["n002"]["slur"], {"start": False, "stop": True, "kind": "legato", "direction": "above"})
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
        self.assertEqual(by_id["n001"]["tie"], {"start": True, "stop": False, "direction": "above"})
        self.assertEqual(by_id["n002"]["tie"], {"start": False, "stop": True, "direction": "above"})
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
        self.assertEqual(by_id["n001"]["tie"], {"start": True, "stop": False, "direction": "above"})
        self.assertEqual(by_id["n002"]["tie"], {"start": False, "stop": True, "direction": "above"})
        self.assertEqual(by_id["n003"]["tie"], {"start": True, "stop": False, "direction": "below"})
        self.assertEqual(by_id["n004"]["tie"], {"start": False, "stop": True, "direction": "below"})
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
        self.assertEqual(by_id["n001"]["slur"], {"start": True, "stop": False, "kind": "legato", "direction": "above"})
        self.assertEqual(by_id["n002"]["slur"], {"start": False, "stop": True, "kind": "legato", "direction": "above"})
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
                middle["slur"] = {"start": True, "stop": False, "kind": "legato", "direction": "above"}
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
            by_id["n001"]["slur"], {"start": True, "stop": False, "kind": "legato", "direction": "above"},
        )
        self.assertIsNone(by_id["n002"]["slur"])
        self.assertEqual(
            by_id["n003"]["slur"], {"start": False, "stop": True, "kind": "legato", "direction": "above"},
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
                second["slur"] = {"start": True, "stop": False, "kind": "legato", "direction": "above"}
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
            by_id["n001"]["slur"], {"start": True, "stop": False, "kind": "legato", "direction": "above"},
        )
        self.assertEqual(
            by_id["n002"]["slur"], {"start": False, "stop": True, "kind": "legato", "direction": "above"},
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
            self.assertEqual(by_id["n001"]["slur"], {"start": True, "stop": False, "kind": "legato", "direction": "above"})
            self.assertEqual(by_id["n002"]["slur"], {"start": False, "stop": True, "kind": "legato", "direction": "above"})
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
                    {"start": True, "stop": False, "kind": "legato", "direction": "above"},
                )
                self.assertEqual(
                    by_id[stop_id]["slur"],
                    {"start": False, "stop": True, "kind": "legato", "direction": "above"},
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
                {"start": True, "stop": False, "kind": "legato", "direction": "above"},
            )
            self.assertEqual(
                by_id["n002"]["slur"],
                {"start": False, "stop": True, "kind": "legato", "direction": "above"},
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

    def test_downward_stem_three_solid_bars_reconcile_raw_16th_to_32nd_only(self):
        def run(*, bars=3, covering_beam=True, beam_above=False,
                stem_dir="down", note_cls="note_16th", bar_height=9,
                two_beams=False, dots="<na>", grace="<na>"):
            width, height = 200, 190
            dark = {
                (x, y)
                for y in range(82, 96)
                for x in range(100, 121)
            }
            starts = [110, 128, 146, 164][:bars]
            for start in starts:
                for y in range(start, start + bar_height):
                    for x in range(90, 181):
                        dark.add((x, y))
            stem_bottom = max(start + bar_height for start in starts)
            gray_values = {
                (x, y): 200
                for y in range(88, stem_bottom + 1)
                for x in (100, 101)
            }
            note = raw(
                note_cls, 100, 80, 120, 96, conf=0.47,
                stem_dir=stem_dir, dots=dots, grace=grace,
            )
            rows = [note]
            if covering_beam:
                rows.append(raw(
                    "beam", 90, 25 if beam_above else 110, 180,
                    55 if beam_above else 160, conf=0.99,
                ))
                if two_beams:
                    rows.append(raw(
                        "beam", 92, 110, 178, 160, conf=0.98,
                    ))
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "down-three-bars.png"
                image.write_bytes(gray_png(width, height, dark, gray_values))
                return producer._beam_layer_note_types(
                    rows, width, height, image,
                ), note

        mapped, note = run()
        self.assertEqual(mapped, {id(note): "32nd"})
        self.assertEqual(note["cls"], "note_16th")
        for label, kwargs in {
            "two_bars": {"bars": 2},
            "four_bars": {"bars": 4},
            "thin_four_px_rules": {"bar_height": 4},
            "no_covering_beam": {"covering_beam": False},
            "beam_above": {"beam_above": True},
            "two_covering_beams": {"two_beams": True},
            "up_stem_not_this_gate": {"stem_dir": "up"},
            "both_stem_not_this_gate": {"stem_dir": "both"},
            "raw_32nd_not_this_gate": {"note_cls": "note_32nd"},
            "dotted": {"dots": "1"},
            "grace": {"grace": "1"},
        }.items():
            with self.subTest(label=label):
                mapped, _ = run(**kwargs)
                self.assertEqual(mapped, {})

    def test_low_confidence_undirected_raw32_uses_right_edge_stem_and_two_bar_band_only(self):
        # Real p001-s03 m4 first A3 geometry: raw 32nd conf .498,
        # stem_dir="<na>", voice_slot 1; its right-edge stem runs upward
        # into a nearby confident raw beam whose own vertical band has two
        # thick printed bars.  The new branch must require every part.
        def run(*, bars=2, stem_dir="<na>", note_cls="note_32nd",
                conf=0.498, bars_height=7, gap=2, stem_short=False,
                stem_gray=180, beam_dx=20, beam_below=False, voice_slot="1",
                dots="<na>", grace="<na>"):
            width, height = 200, 160
            starts = [18 + (bars_height + gap) * index for index in range(bars)]
            dark = set()
            for start in starts:
                for y in range(start, start + bars_height):
                    for x in range(100, 166):
                        dark.add((x, y))
            for y in range(88, 104):
                for x in range(100, 120):
                    dark.add((x, y))
            stem_top = 70 if stem_short else starts[0]
            gray_values = {
                (x, y): stem_gray
                for y in range(stem_top, 88)
                for x in (116, 117)
            }
            beam_bottom = starts[-1] + bars_height + 3
            beam_y = 100 if beam_below else 16
            beam = raw(
                "beam", 100 + beam_dx, beam_y, 165 + beam_dx,
                beam_y + (beam_bottom - 16), conf=0.935,
            )
            note = raw(
                note_cls, 100, 88, 120, 104, conf=conf,
                stem_dir=stem_dir, dots=dots, grace=grace,
                staff_position="-8", voice_slot=voice_slot,
            )
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "low-conf-undirected-two-bars.png"
                image.write_bytes(gray_png(width, height, dark, gray_values))
                from PIL import Image
                with Image.open(image) as opened:
                    pixels = opened.convert("L").tobytes()
                proof = producer._low_confidence_undirected_two_bar_up_stem_evidence(
                    note["xyxy"], [note, beam], pixels, width, height,
                )
                mapped = producer._beam_layer_note_types(
                    [note, beam], width, height, image,
                )
                return proof, mapped, note

        proof, mapped, note = run()
        self.assertIsNotNone(proof)
        self.assertEqual(proof["bars"], 2)
        self.assertEqual(mapped, {id(note): "16th"})
        self.assertEqual(note["cls"], "note_32nd")
        self.assertEqual(note["conf"], 0.498)
        for label, kwargs in {
            "one_bar": {"bars": 1},
            "three_bars": {"bars": 3},
            "merged_gap": {"gap": 0},
            "four_px_rules_are_not_bars": {"bars_height": 4},
            "stem_short": {"stem_short": True},
            "stem_too_light": {"stem_gray": 231},
            "no_horizontal_overlap_with_beam": {"beam_dx": 80},
            "beam_below_note": {"beam_below": True},
            "raw_confidence_not_low": {"conf": 0.6},
            "raw16_not_this_branch": {"note_cls": "note_16th"},
            "voice_slot_not_1": {"voice_slot": "2"},
            "dotted": {"dots": "1"},
            "grace": {"grace": "acc"},
            "stem_direction_down": {"stem_dir": "down"},
        }.items():
            with self.subTest(label=label):
                p, mapped, note = run(**kwargs)
                self.assertEqual(mapped, {})
        # The low-confidence gate is independent of the geometry proof: a
        # high-confidence <na> row does not enter this dedicated branch.
        p, mapped, note = run(conf=0.6)
        self.assertIsNotNone(p)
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

    def test_shared_both_stem_two_bar_proof_reads_beside_thick_stem(self):
        width, height = 300, 200
        note_box = [80.0, 100.0, 102.0, 116.0]

        def run(
            *, bars=2, bar_height=10, draw_down=True, draw_up=True,
            beam_conf=0.95, merge_gap=False, note_cls="note_32nd",
        ):
            dark = {
                (x, y)
                for y in range(100, 116)
                for x in range(80, 102)
            }
            if draw_up:
                dark.update(
                    (x, y)
                    for y in range(15, 116)
                    for x in range(98, 102)
                )
            for index in range(bars):
                for y in range(17 + 12 * index, 17 + 12 * index + bar_height):
                    for x in range(80, 220):
                        dark.add((x, y))
            if merge_gap:
                dark.update(
                    (x, y) for y in range(27, 29) for x in range(88, 112)
                )
            if draw_down:
                dark.update(
                    (x, y) for x in (84, 85) for y in range(110, 156)
                )
            rows = []
            if draw_up and beam_conf is not None:
                rows.append(raw("beam", 80, 15, 220, 52, conf=beam_conf))
            note = raw(
                note_cls, 80, 100, 102, 116, conf=0.695,
                stem_dir="both", dots="<na>", grace="<na>",
                voice_slot="1",
            )
            rows.append(note)
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "shared-both-thick-stem.png"
                image.write_bytes(gray_png(width, height, dark))
                from PIL import Image
                with Image.open(image) as opened:
                    pixels = opened.convert("L").tobytes()
                proof = producer._shared_both_stem_two_bar_upward_evidence(
                    note_box, rows, pixels, width, height,
                )
                mapped = producer._beam_layer_note_types(
                    rows, width, height, image,
                )
                return proof, mapped, note

        proof, mapped, note = run()
        self.assertIsNotNone(proof)
        self.assertEqual(
            proof["bars"], [(17, 26), (29, 38)],
        )
        self.assertEqual(mapped, {id(note): "16th"})
        self.assertEqual(note["cls"], "note_32nd")
        for label, kwargs in {
            "one_bar": {"bars": 1},
            "three_bars": {"bars": 3},
            "four_px_rules_are_not_bars": {"bar_height": 4},
            "merged_gap_is_not_two_bars": {"merge_gap": True},
            "missing_plain_downward_stem": {"draw_down": False},
            "missing_upward_stem": {"draw_up": False},
            "low_confidence_raw_beam": {"beam_conf": 0.2},
            "missing_raw_beam": {"beam_conf": None},
        }.items():
            with self.subTest(label=label):
                rejected, _, _ = run(**kwargs)
                self.assertIsNone(rejected)
        _, mapped_raw16, note16 = run(note_cls="note_16th")
        self.assertEqual(mapped_raw16, {})
        self.assertEqual(note16["cls"], "note_16th")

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

    def test_shared_low_quarter_eighth_four_up_two_down_bars_use_bounded_stem_search(self):
        width, height = 260, 200

        def build(
            *, note_cls="note_quarter", top_bars=(4, 14, 24, 34),
            bottom_bars=(130, 143), up_x=100, down_x=84,
            voice_slot="1", stem_gray=None,
        ):
            dark = set()
            for start in (*top_bars, *bottom_bars):
                for y in range(start, start + 6):
                    for x in range(50, 250):
                        dark.add((x, y))
            x0, y0, x1, y1 = 100, 70, 120, 86
            for y in range(y0, y1):
                for x in range(80, 121):
                    dark.add((x, y))
            # These are 16 px and 12 px left of the raw box edges used by
            # the original edge-only stem search.
            for y in range(4, y0):
                dark.add((up_x, y))
            for y in range(y0, 150):
                dark.add((down_x, y))
            note = raw(
                note_cls, x0, y0, x1, y1, conf=0.40,
                stem_dir="both", voice_slot=voice_slot,
                staff_position="-8", dots="<na>", grace="<na>",
            )
            gray = {stem_gray: 230} if stem_gray is not None else None
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "shared-low-four-up-two-down.png"
                image.write_bytes(gray_png(width, height, dark, gray))
                return producer._beam_layer_note_types([note], width, height, image), note

        for note_cls in ("note_quarter", "note_eighth"):
            with self.subTest(note_cls=note_cls):
                mapped, note = build(note_cls=note_cls, stem_gray=(100, 40))
                self.assertEqual(mapped, {id(note): "64th"})
        for label, kwargs in {
            "wrong_voice_slot": {"voice_slot": "2"},
            "only_three_upward_bars": {"top_bars": (4, 14, 24)},
            "missing_two_downward_bars": {"bottom_bars": ()},
            "up_stem_beyond_bounded_search": {"up_x": 99},
            "down_stem_beyond_bounded_search": {"down_x": 79},
        }.items():
            with self.subTest(label=label):
                mapped, _ = build(**kwargs)
                self.assertEqual(mapped, {})

    def test_shared_16ths_under_four_bar_64th_stream_require_complete_measure_proof(self):
        width, height = 1600, 180

        def run(
            *, top_bars=(4, 14, 24, 34), bottom_bars=(130, 143),
            lower_indices=None, missing_raw_indices=(), wrong_upper_type=False,
            wrong_voice=False, wrong_onset=False,
            lower_raw_classes=None, upper_raw_classes=None, raw_x_shift=0,
        ):
            lower_indices = set(range(0, 32, 4)) if lower_indices is None else set(lower_indices)
            dark = set()
            for start in (*top_bars, *bottom_bars):
                for y in range(start, start + 6):
                    for x in range(50, 1500):
                        dark.add((x, y))
            rows: list[dict] = []
            entries = []
            raw_by_id: dict[str, dict] = {}
            for k in range(32):
                x = 80 + 40 * k
                lower = k in lower_indices
                x0, y0, x1, y1 = x - 10, 70, x + 10, 86
                for y in range(y0, y1):
                    for xx in range(x0, x1):
                        dark.add((xx, y))
                for y in range(4, y0):
                    dark.add((x1 - 2, y))
                    dark.add((x1 - 1, y))
                if lower:
                    for y in range(y0, 149):
                        dark.add((x0 - 2, y))
                        dark.add((x0 - 1, y))
                eid = f"n{k + 1:03d}"
                ev = event(eid, x, 78)
                ev.update(
                    bbox=[x0 / width, y0 / height, x1 / width, y1 / height],
                    voice="2" if wrong_voice and k == 7 else "1",
                    type="32nd" if wrong_upper_type and not lower and k == 1 else "64th",
                    duration="1/8" if wrong_upper_type and not lower and k == 1 else "1/16",
                    onset="1/8" if wrong_onset and k == 5 else str(producer.Fraction(k, 16)),
                )
                raw_cls = "note_64th"
                if lower:
                    raw_cls = "note_32nd"
                    if lower_raw_classes:
                        raw_cls = lower_raw_classes[(k // 4) % len(lower_raw_classes)]
                elif upper_raw_classes:
                    raw_cls = upper_raw_classes[k % len(upper_raw_classes)]
                raw_row = raw(
                    raw_cls,
                    x0 + raw_x_shift, y0, x1 + raw_x_shift, y1, conf=0.75,
                    stem_dir="both" if lower else "up",
                    voice_slot="1", staff_position="3",
                )
                rows.append(raw_row)
                if k not in missing_raw_indices:
                    raw_by_id[eid] = raw_row
                entries.append({"events": [ev]})
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "shared-16ths-under-64ths.png"
                image.write_bytes(gray_png(width, height, dark))
                measures = [{"events": [item["events"][0] for item in entries]}]
                matched = producer._project_shared_notehead_beamed_16th_lower_voice_events(
                    measures, raw_by_id, image,
                )
                return matched, measures[0]["events"], rows

        matched, events, _ = run()
        self.assertEqual(matched, {0})
        self.assertEqual(len(events), 40)
        upper = [e for e in events if e["voice"] == "1"]
        lower = [e for e in events if e["voice"] == "2"]
        self.assertEqual((len(upper), len(lower)), (32, 8))
        self.assertTrue(all(
            e["type"] == "64th" and e["duration"] == "1/16"
            and e["onset"] == str(producer.Fraction(i, 16))
            and e["tuplet"] is None
            for i, e in enumerate(upper)
        ))
        self.assertTrue(all(
            e["type"] == "16th" and e["duration"] == "1/4"
            and e["onset"] == str(producer.Fraction(i, 4))
            and e["tuplet"] is None
            for i, e in enumerate(lower)
        ))
        self.assertEqual([e["id"] for e in lower], [f"n{i:03d}" for i in range(33, 41)])

        # Real p008-s02 lower shared rows include raw quarter/eighth and
        # upper rows include raw 16th; these raw classes do not by themselves
        # change the complete 32×64th + 8×shared-16th printed shape.  Also
        # prove the detector boxes can sit right of the stems, but only
        # within the bounded 16 px left search.
        for label, kwargs in {
            "mixed_quarter_eighth_sixteenth_thirtysecond_lower_raw": {
                "lower_raw_classes": (
                    "note_quarter", "note_eighth", "note_16th", "note_32nd",
                ),
            },
            "raw_boxes_twelve_px_right_of_stems": {"raw_x_shift": 12},
            "all_new_raw_classes_and_offset_boxes": {
                "lower_raw_classes": (
                    "note_quarter", "note_eighth", "note_16th", "note_32nd",
                ),
                "upper_raw_classes": ("note_16th",),
                "raw_x_shift": 12,
            },
        }.items():
            with self.subTest(label=label):
                matched, events, _ = run(**kwargs)
                self.assertEqual(matched, {0})
                self.assertEqual(len(events), 40)
                self.assertEqual(
                    sum(e["voice"] == "2" for e in events), 8,
                )
        rejected, rejected_events, _ = run(raw_x_shift=20)
        self.assertEqual(rejected, set())
        self.assertEqual(len(rejected_events), 32)

        # A raw-less, already highres-recovered upper row is accepted only if
        # its own normalized bbox still proves the four upward bars.
        matched, events, _ = run(missing_raw_indices=(1, 29))
        self.assertEqual(matched, {0})
        self.assertEqual(len(events), 40)
        # A raw-less shared lower head cannot be attributed from spacing.
        matched, events, _ = run(missing_raw_indices=(4,))
        self.assertEqual(matched, set())
        self.assertEqual(len(events), 32)

        for label, kwargs in {
            "only_three_top_bars": {"top_bars": (4, 14, 24)},
            "only_one_bottom_bar": {"bottom_bars": (130,)},
            "order_is_not_eight_luuu_groups": {
                "lower_indices": (set(range(0, 32, 4)) - {4}) | {5},
            },
            "every_upper_must_start_as_64th": {"wrong_upper_type": True},
            "all_start_as_voice_one": {"wrong_voice": True},
            "onsets_must_be_the_printed_64th_grid": {"wrong_onset": True},
        }.items():
            with self.subTest(label=label):
                rejected, rejected_events, _ = run(**kwargs)
                self.assertEqual(rejected, set())
                self.assertEqual(len(rejected_events), 32)
                self.assertTrue(all(e["id"] <= "n032" for e in rejected_events))

    def test_four_interior_measure_frames_fall_back_to_the_two_printed_barlines(self):
        def rows_for(*, frames):
            return [
                raw("barLine_single", 40, 60, 48, 120, conf=0.95),
                raw("barLine_single", 2352, 60, 2360, 120, conf=0.95),
                *frames,
            ]

        frames = [
            raw("measure", 538, 70, 2109, 132, conf=0.144),
            raw("measure", 850, 70, 1900, 134, conf=0.077),
            raw("measure", 401, 70, 1398, 133, conf=0.057),
        ]
        self.assertEqual(
            producer._measure_boxes(rows_for(frames=frames), 2364),
            [],
        )
        # A genuine frame touching the outer boundaries is retained.
        valid = [raw("measure", 40, 55, 2360, 135, conf=0.95)]
        self.assertEqual(
            producer._measure_boxes(rows_for(frames=valid), 2364),
            [[40.0, 55.0, 2360.0, 135.0]],
        )
        # One frame touching the boundary prevents the narrow fallback.
        mixed = [*frames, raw("measure", 40, 70, 2360, 132, conf=0.95)]
        self.assertEqual(
            len(producer._measure_boxes(rows_for(frames=mixed), 2364)),
            4,
        )

    def test_four_bar_down_beam_group_and_faint_up_four_bars(self):
        width, height = 260, 200
        dark = set()
        for start in (72, 80, 88, 96):
            for y in range(start, start + 5):
                for x in range(90, 220):
                    dark.add((x, y))
        note = raw(
            "note_16th", 100, 50, 120, 66, conf=0.69,
            stem_dir="down", voice_slot="1",
        )
        beam = raw(
            "beam", 90, 70, 220, 105, conf=0.185,
            stem_dir="down", voice_slot="1",
        )
        with tempfile.TemporaryDirectory() as tmp:
            image = Path(tmp) / "down-four-bars.png"
            image.write_bytes(gray_png(width, height, dark))
            self.assertEqual(
                producer._beam_layer_note_types([note, beam], width, height, image),
                {id(note): "64th"},
            )
        two_bar_dark = {
            (x, y) for start in (72, 80)
            for y in range(start, start + 5) for x in range(90, 220)
        }
        with tempfile.TemporaryDirectory() as tmp:
            image = Path(tmp) / "down-two-bars.png"
            image.write_bytes(gray_png(width, height, two_bar_dark))
            self.assertEqual(
                producer._beam_layer_note_types([note, beam], width, height, image),
                {},
            )

        # A continuous faint (gray 235) up-stem reaching four bars is accepted
        # only together with the four-bar evidence; no raw class is trusted.
        up_dark = set()
        for start in (8, 18, 28, 38):
            for y in range(start, start + 5):
                for x in range(60, 230):
                    up_dark.add((x, y))
        for y in range(8, 96):
            up_dark.add((118, y))
            up_dark.add((119, y))
        up_dark.update((x, y) for y in range(80, 96) for x in range(100, 120))
        up_dark = up_dark - {(118, y) for y in range(8, 96)} - {
            (119, y) for y in range(8, 96)
        }
        up_gray = {
            **{(118, y): 235 for y in range(8, 96)},
            **{(119, y): 235 for y in range(8, 96)},
        }
        up_note = raw(
            "note_16th", 100, 80, 120, 96, conf=0.398,
            stem_dir="both", voice_slot="1",
        )
        with tempfile.TemporaryDirectory() as tmp:
            image = Path(tmp) / "faint-up-four-bars.png"
            image.write_bytes(gray_png(width, height, up_dark, up_gray))
            self.assertEqual(
                producer._beam_layer_note_types([up_note], width, height, image),
                {id(up_note): "64th"},
            )

    def test_up_stem_quarter_four_bars_and_faint_64th_guard(self):
        width, height = 260, 200

        def mapped(
            raw_cls: str,
            *,
            bars: tuple[int, ...] = (8, 18, 28, 38),
            stem_gray: int = 205,
            voice_slot: str = "1",
        ):
            dark = {
                (x, y)
                for start in bars
                for y in range(start, start + 5)
                for x in range(60, 230)
            }
            dark.update(
                (x, y) for y in range(80, 96) for x in range(100, 120)
            )
            stem = {(118, y) for y in range(8, 96)}
            stem.update((119, y) for y in range(8, 96))
            dark.update(stem)
            note = raw(
                raw_cls, 100, 80, 120, 96, conf=0.37,
                stem_dir="up", voice_slot=voice_slot,
            )
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "up-stem-bars.png"
                image.write_bytes(
                    gray_png(
                        width, height, dark,
                        {pixel: stem_gray for pixel in stem},
                    )
                )
                return producer._beam_layer_note_types(
                    [note], width, height, image,
                ), note

        for raw_cls in ("note_quarter", "note_eighth"):
            with self.subTest(raw_cls=raw_cls):
                result, note = mapped(raw_cls)
                self.assertEqual(result, {id(note): "64th"})
        for label, kwargs in {
            "only_three_upward_bars": {"bars": (8, 18, 28)},
            "wrong_voice_slot": {"voice_slot": "2"},
        }.items():
            with self.subTest(label=label):
                result, _ = mapped("note_quarter", **kwargs)
                self.assertEqual(result, {})

        # A raw 64th with a faint continuous up-stem and four bars must not
        # be downgraded by the three-bar fallback, while a genuine dark
        # three-bar up-stem still keeps the old 32nd correction.
        result, _ = mapped("note_64th", stem_gray=235)
        self.assertEqual(result, {})
        result, note = mapped(
            "note_64th", bars=(8, 18, 28), stem_gray=205,
        )
        self.assertEqual(result, {id(note): "32nd"})

    def test_four_shared_16ths_in_left_half_of_a_four_bar_64th_stream(self):
        width, height = 1600, 180

        def run(*, shared_indices=(0, 4, 8, 12), missing_raw=(),
                add_extra_both=False, wrong_voice2_onset=False):
            shared = set(shared_indices)
            dark = set()
            for start in (4, 14, 24, 34):
                for y in range(start, start + 6):
                    for x in range(50, 1500):
                        dark.add((x, y))
            for start in (130, 143):
                for y in range(start, start + 6):
                    for x in range(40, 600):
                        dark.add((x, y))
            rows: list[dict] = []
            raw_by_id: dict[str, dict] = {}
            events: list[dict] = []
            for k in range(32):
                x = 80 + 40 * k
                x0, y0, x1, y1 = x - 10, 70, x + 10, 86
                for y in range(y0, y1):
                    for xx in range(x0, x1):
                        dark.add((xx, y))
                is_shared = k in shared
                first_half = k < 16
                for y in range(4, y0):
                    if first_half or is_shared:
                        dark.add((x1 - 2, y))
                        dark.add((x1 - 1, y))
                    else:
                        dark.add((x0 - 2, y))
                        dark.add((x0 - 1, y))
                if is_shared:
                    for y in range(y0, 149):
                        dark.add((x0 - 2, y))
                        dark.add((x0 - 1, y))
                eid = f"n{k + 1:03d}"
                ev = event(eid, x, 78)
                ev.update(
                    bbox=[x0 / width, y0 / height, x1 / width, y1 / height],
                    voice="1", type="64th", duration="1/16",
                    onset=str(producer.Fraction(k, 16)),
                )
                events.append(ev)
                row = raw(
                    "note_16th" if is_shared else "note_32nd",
                    x0, y0, x1, y1, conf=0.65,
                    stem_dir="both" if is_shared else ("up" if first_half else "down"),
                    voice_slot="1",
                )
                rows.append(row)
                if eid not in missing_raw:
                    raw_by_id[eid] = row
            if add_extra_both:
                rows.append(raw(
                    "note_16th", 680, 70, 700, 86, conf=0.65,
                    stem_dir="both", voice_slot="1",
                ))
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "half-stream-shared-16ths.png"
                image.write_bytes(gray_png(width, height, dark))
                measure = {"events": events}
                matched = producer._project_shared_notehead_half_stream_lower_voice_events(
                    [measure], rows, raw_by_id, image,
                )
                return matched, measure

        matched, measure = run()
        self.assertEqual(matched, {0})
        events = measure["events"]
        self.assertEqual(len(events), 36)
        lower = [e for e in events if e["voice"] == "2"]
        self.assertEqual(
            [(e["id"], e["step"], e["octave"], e["type"], e["duration"], e["onset"])
             for e in lower],
            [
                ("n033", "E", 4, "16th", "1/4", "0"),
                ("n034", "E", 4, "16th", "1/4", "1/4"),
                ("n035", "E", 4, "16th", "1/4", "1/2"),
                ("n036", "E", 4, "16th", "1/4", "3/4"),
            ],
        )
        for label, kwargs in {
            "only_three_shared_heads": {"shared_indices": (0, 4, 8)},
            "one_shared_head_is_diagonal": {"shared_indices": (0, 4, 8, 13)},
            "missing_shared_raw_mapping": {"missing_raw": ("n005",)},
            "an_extra_both_stem_raw_row": {"add_extra_both": True},
        }.items():
            with self.subTest(label=label):
                rejected, rejected_measure = run(**kwargs)
                self.assertEqual(rejected, set())
                self.assertFalse(any(
                    e["voice"] == "2" for e in rejected_measure["events"]
                ))

    def test_six_beam_right_half_of_a_four_bar_64th_stream_adds_all_eight_lower_16ths(self):
        width, height = 1600, 180

        def run(*, right_lower_bars=True):
            dark = set()
            # Left half: upper four beams above the noteheads; lower two below.
            for start in (4, 14, 24, 34):
                for y in range(start, start + 6):
                    for x in range(50, 700):
                        dark.add((x, y))
            lower_right = 1200 if right_lower_bars else 600
            for start in (130, 143):
                for y in range(start, start + 6):
                    for x in range(40, lower_right + 1):
                        dark.add((x, y))
            # Right half: stems are down, so the upper four beams sit below the
            # noteheads; the extra lower two 16th beams, when present, run to
            # the last right-half low head at index 28 (x=1200).
            for start in (100, 111, 122, 133):
                for y in range(start, start + 6):
                    for x in range(708, 1500):
                        dark.add((x, y))
            rows: list[dict] = []
            raw_by_id: dict[str, dict] = {}
            events: list[dict] = []
            for k in range(32):
                x = 80 + 40 * k
                x0, y0, x1, y1 = x - 10, 70, x + 10, 86
                for y in range(y0, y1):
                    for xx in range(x0, x1):
                        dark.add((xx, y))
                is_shared = k in (0, 4, 8, 12)
                first_half = k < 16
                for y in range(4, y0):
                    if first_half or is_shared:
                        dark.add((x1 - 2, y))
                        dark.add((x1 - 1, y))
                    else:
                        dark.add((x0 - 2, y))
                        dark.add((x0 - 1, y))
                if is_shared:
                    for y in range(y0, 149):
                        dark.add((x0 - 2, y))
                        dark.add((x0 - 1, y))
                eid = f"n{k + 1:03d}"
                ev = event(eid, x, 78)
                ev.update(
                    bbox=[x0 / width, y0 / height, x1 / width, y1 / height],
                    voice="1", type="64th", duration="1/16",
                    onset=str(producer.Fraction(k, 16)),
                )
                events.append(ev)
                row = raw(
                    "note_16th" if is_shared else "note_32nd",
                    x0, y0, x1, y1, conf=0.65,
                    stem_dir="both" if is_shared else ("up" if first_half else "down"),
                    voice_slot="1",
                )
                rows.append(row)
                raw_by_id[eid] = row
            # A low-confidence raw beam covering the right half is only a
            # search region; the extra two lower bars are measured in pixels.
            rows.append(raw("beam", 700, 98, 1500, 165, conf=0.05))
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "six-beam-stream.png"
                image.write_bytes(gray_png(width, height, dark))
                measure = {"events": events}
                matched = producer._project_shared_notehead_half_stream_lower_voice_events(
                    [measure], rows, raw_by_id, image,
                )
                return matched, measure

        matched, measure = run()
        self.assertEqual(matched, {0})
        lower = [e for e in measure["events"] if e["voice"] == "2"]
        self.assertEqual(len(measure["events"]), 40)
        self.assertEqual(
            [(e["type"], e["duration"], e["onset"]) for e in lower],
            [("16th", "1/4", str(producer.Fraction(i, 4))) for i in range(8)],
        )
        self.assertEqual(
            sorted(e["id"] for e in lower),
            [f"n{i:03d}" for i in range(33, 41)],
        )
        rejected, rejected_measure = run(right_lower_bars=False)
        self.assertEqual(rejected, {0})
        self.assertEqual(len(rejected_measure["events"]), 36)
        self.assertEqual(
            [e["onset"] for e in rejected_measure["events"] if e["voice"] == "2"],
            ["0", "1/4", "1/2", "3/4"],
        )

    def test_mixed_shared_lower_voice_completes_two_bar_16ths_and_moves_rest(self):
        width, height = 1400, 180

        def run(*, bottom_bars=(130, 143), missing_raw=(),
                rest_duration="1", bad_onset=False, add_voice2_note=False):
            dark = set()
            for start in bottom_bars:
                for y in range(start, start + 6):
                    for x in range(40, 720):
                        dark.add((x, y))
            events, rows, raw_by_id = [], [], {}
            for k in range(32):
                x = 80 + 40 * k
                x0, y0, x1, y1 = x - 10, 70, x + 10, 86
                shared = k in (0, 4, 8, 12)
                for y in range(y0, y1):
                    for xx in range(x0, x1):
                        dark.add((xx, y))
                if shared:
                    for y in range(78, 149):
                        dark.add((x0 - 2, y))
                        dark.add((x0 - 1, y))
                eid = f"n{k + 1:03d}"
                ev = event(eid, x, 78)
                ev.update(
                    bbox=[x0 / width, y0 / height, x1 / width, y1 / height],
                    voice="1", type="64th", duration="1/16",
                    onset="1/4" if bad_onset and k == 5 else str(producer.Fraction(k, 16)),
                )
                events.append(ev)
                row = raw(
                    "note_32nd" if shared else "note_64th",
                    x0, y0, x1, y1, conf=0.7,
                    stem_dir="both" if shared else "up", voice_slot="1",
                )
                rows.append(row)
                if not (eid in missing_raw):
                    raw_by_id[eid] = row
            rest = event("r001", 800, 76)
            rest.update(
                kind="rest", rest=True, step=None, alter=None, octave=None,
                voice="2", type="quarter", duration=rest_duration, onset="0",
                grace=False, dots=0, tuplet=None, tie=None, slur=None,
                finger_left=None, finger_right=None, tech=None,
                bbox=[790 / width, 70 / height, 810 / width, 86 / height],
            )
            events.append(rest)
            if add_voice2_note:
                extra = event("n017", 900, 78)
                extra.update(
                    bbox=[890 / width, 70 / height, 910 / width, 86 / height],
                    voice="2", type="quarter", duration="1", onset="0",
                )
                events.append(extra)
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "mixed-shared-rhythm.png"
                image.write_bytes(gray_png(width, height, dark))
                measure = {"events": events}
                matched = producer._project_shared_notehead_mixed_rhythm_lower_voice_events(
                    [measure], rows, raw_by_id, image,
                )
                return matched, measure

        matched, measure = run()
        self.assertEqual(matched, {0})
        events = measure["events"]
        self.assertEqual(len(events), 37)
        self.assertEqual(
            [(e["id"], e["type"], e["duration"], e["voice"], e["onset"])
             for e in events if e["voice"] == "2" and e["kind"] == "note"],
            [
                ("n033", "16th", "1/4", "2", "0"),
                ("n034", "16th", "1/4", "2", "1/4"),
                ("n035", "16th", "1/4", "2", "1/2"),
                ("n036", "16th", "1/4", "2", "3/4"),
            ],
        )
        self.assertEqual(
            next(e for e in events if e["id"] == "r001")["onset"], "1"
        )
        self.assertTrue(all(
            e["type"] == "64th" and e["duration"] == "1/16"
            for e in events if e["voice"] == "1"
        ))

        for label, kwargs in {
            "only_one_bottom_bar": {"bottom_bars": (130,)},
            "one_shared_raw_mapping_missing": {"missing_raw": ("n005",)},
            "upper_clock_not_contiguous": {"bad_onset": True},
            "rest_duration_makes_lower_clock_three_quarters": {
                "rest_duration": "2",
            },
            "voice2_already_has_a_note": {"add_voice2_note": True},
        }.items():
            with self.subTest(label=label):
                rejected, rejected_measure = run(**kwargs)
                self.assertEqual(rejected, set())
                self.assertFalse(any(
                    e["id"] in {"n033", "n034", "n035", "n036"}
                    for e in rejected_measure["events"]
                ))

    def test_mixed_shared_lower_voice_accepts_plain_quarter_then_two_eighths(self):
        width, height = 1400, 180

        def run(*, plain_stem=True):
            dark = set()
            for y in range(130, 136):
                for x in range(700, 1080):
                    dark.add((x, y))
            events, rows, raw_by_id = [], [], {}
            for k in range(32):
                x = 80 + 40 * k
                x0, y0, x1, y1 = x - 10, 70, x + 10, 86
                shared = k in (0, 16, 24)
                for y in range(y0, y1):
                    for xx in range(x0, x1):
                        dark.add((xx, y))
                if shared:
                    end_y = 126 if k == 0 else 135
                    for y in range(78, end_y):
                        dark.add((x0 - 2, y))
                        dark.add((x0 - 1, y))
                eid = f"n{k + 1:03d}"
                ev = event(eid, x, 78)
                ev.update(
                    bbox=[x0 / width, y0 / height, x1 / width, y1 / height],
                    voice="1", type="64th", duration="1/16",
                    onset=str(producer.Fraction(k, 16)),
                )
                events.append(ev)
                row = raw(
                    "note_32nd" if k == 24 else "note_64th",
                    x0, y0, x1, y1, conf=0.7,
                    stem_dir="both" if shared else "up", voice_slot="1",
                )
                rows.append(row)
                raw_by_id[eid] = row
                if k == 0 and not plain_stem:
                    for y in range(78, 126):
                        if (x0 - 2, y) in dark:
                            dark.discard((x0 - 2, y))
                        if (x0 - 1, y) in dark:
                            dark.discard((x0 - 1, y))
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "mixed-quarter-eighths.png"
                image.write_bytes(gray_png(width, height, dark))
                measure = {"events": events}
                matched = producer._project_shared_notehead_mixed_rhythm_lower_voice_events(
                    [measure], rows, raw_by_id, image,
                )
                return matched, measure

        matched, measure = run()
        self.assertEqual(matched, {0})
        self.assertEqual(
            [(e["id"], e["type"], e["duration"], e["voice"], e["onset"])
             for e in measure["events"] if e["voice"] == "2"],
            [
                ("n033", "quarter", "1", "2", "0"),
                ("n034", "eighth", "1/2", "2", "1"),
                ("n035", "eighth", "1/2", "2", "3/2"),
            ],
        )
        self.assertEqual(len(measure["events"]), 35)
        rejected, rejected_measure = run(plain_stem=False)
        self.assertEqual(rejected, set())
        self.assertEqual(len(rejected_measure["events"]), 32)

    def test_shared_mixed_detected_direction_projects_complete_lower_clock(self):
        width, height = 900, 200

        def run(variant="ok"):
            dark = set()

            def fill(x0, y0, x1, y1):
                for yy in range(y0, y1):
                    for xx in range(x0, x1):
                        dark.add((xx, yy))

            def up_stem(x):
                for yy in range(45, 106):
                    dark.add((x + 8, yy))

            def plain_down(x, end):
                for yy in range(98, end):
                    for xx in (x - 12, x - 11):
                        dark.add((xx, yy))

            def bar(x, starts):
                for start in starts:
                    for yy in range(start, start + 6):
                        for xx in range(x - 20, x + 70):
                            dark.add((xx, yy))

            events, rows, raw_by_id = [], [], {}
            onsets = ["0", "1/2", "1", "3/2"]
            xs1 = [100, 180, 260, 340]
            for index, x in enumerate(xs1):
                fill(x - 10, 90, x + 10, 106)
                eid = f"n{index + 1:03d}"
                ev = event(eid, x, 98)
                ev.update(
                    bbox=[(x - 10) / width, 90 / height,
                          (x + 10) / width, 106 / height],
                    voice="1", type="eighth", duration="1/2",
                    dots=0, onset=onsets[index],
                )
                if variant == "bad_upper_clock" and index == 1:
                    ev["onset"] = "3/4"
                events.append(ev)
                shared = index in (0, 3)
                row = raw(
                    "note_eighth", x - 10, 90, x + 10, 106, conf=0.9,
                    stem_dir=("down" if index == 0 else "<na>")
                    if shared else "up",
                    voice_slot="1",
                )
                if variant == "stem_dir_both" and index == 0:
                    row["attrs"]["stem_dir"] = "both"
                if variant == "wrong_raw_class" and index == 0:
                    row["cls"] = "note_16th"
                rows.append(row)
                raw_by_id[eid] = row
            if variant != "missing_up_beam":
                rows.append(raw("beam", 60, 45, 400, 53, conf=0.99))
            if variant != "missing_down_stem":
                up_stem(100)
                plain_down(100, 160)
            if variant == "two_bars":
                up_stem(340)
                plain_down(340, 166)
                bar(340, (149, 160))
            elif variant.startswith("flag"):
                up_stem(340)
                plain_down(340, 166)
                # A small detached blob below the tip makes the plain
                # unflagged-stem guard fail, while this shape is not a
                # stacked beam bar; only the raw single flag may explain an
                # eighth.
                fill(334, 168, 340, 173)
                if variant != "flag_none":
                    flag = raw(
                        "flag", 330, 170 if variant == "flag_too_tall" else 120,
                        346, 190 if variant == "flag_too_tall" else 154,
                        conf=0.99,
                    )
                    if variant == "flag_unattached":
                        flag["xyxy"] = [380, 120, 396, 154]
                    rows.append(flag)
                if variant == "flag_twice":
                    rows.append(raw("flag", 330, 120, 346, 154, conf=0.99))
                if variant == "flag_with_dot":
                    rows.append(raw("dots_1", 351, 98, 357, 104, conf=0.99))
                    fill(351, 98, 357, 104)
                if variant == "flag_beam_below":
                    rows.append(raw("beam", 320, 170, 360, 177, conf=0.99))
            else:
                up_stem(340)
                plain_down(340, 166)
                bar(340, (160,))
            if variant != "missing_dot":
                rows.append(raw("dots_1", 111, 98, 117, 104, conf=0.99))
                fill(111, 98, 117, 104)
            if variant == "double_dot":
                rows.append(raw("dots_1", 114, 98, 117, 104, conf=0.99))
            if variant == "dot_on_eighth":
                rows.append(raw("dots_1", 351, 98, 357, 104, conf=0.99))

            # Second measure: the shared head exists only as a voice-2 quarter;
            # two higher voice-1 eighth chord members share its printed x.
            for y0, eid, onset in ((56, "n005", "0"), (68, "n006", "0"),
                                   (90, "n007", "1/2"), (90, "n008", "1"),
                                   (90, "n009", "3/2")):
                x = {"n005": 500, "n006": 500, "n007": 580,
                     "n008": 660, "n009": 740}[eid]
                fill(490 if eid in ("n005", "n006") else x - 10,
                     y0, 510 if eid in ("n005", "n006") else x + 10, y0 + 16)
                ev = event(eid, 500 if eid in ("n005", "n006") else x, y0 + 8)
                ev.update(
                    bbox=[(490 if eid in ("n005", "n006") else x - 10) / width,
                          y0 / height,
                          (510 if eid in ("n005", "n006") else x + 10) / width,
                          (y0 + 16) / height],
                    voice="1", type="eighth", duration="1/2", dots=0,
                    onset=onset,
                )
                events.append(ev)
                row = raw("note_eighth", ev["bbox"][0] * width, y0,
                          ev["bbox"][2] * width, y0 + 16, conf=0.9,
                          stem_dir="up", voice_slot="1")
                rows.append(row)
                raw_by_id[eid] = row
            fill(490, 90, 510, 106)
            up_stem(500)
            plain_down(500, 160)
            rows.append(raw("dots_1", 511, 98, 517, 104, conf=0.99))
            fill(511, 98, 517, 104)
            rows.append(raw("beam", 460, 45, 800, 53, conf=0.99))
            candidate = event("n010", 500, 98)
            candidate.update(
                bbox=[490 / width, 90 / height, 510 / width, 106 / height],
                voice="2", type="quarter", duration="1", dots=0, onset="0",
            )
            if variant == "missing_matching_upper":
                candidate["bbox"] = [510 / width, 90 / height,
                                     530 / width, 106 / height]
            events.append(candidate)
            candidate_raw = raw("note_quarter", 490, 90, 510, 106,
                                conf=0.86, stem_dir="down", voice_slot="2")
            rows.append(candidate_raw)
            raw_by_id["n010"] = candidate_raw
            rest = event("r001", 660, 98)
            rest.update(
                kind="rest", rest=True, step=None, alter=None, octave=None,
                voice="2", type="eighth", duration="1/2", dots=0, onset="0",
                grace=False, tuplet=None, tie=None, slur=None,
                finger_left=None, finger_right=None, tech=None,
                bbox=[650 / width, 90 / height, 670 / width, 106 / height],
            )
            if variant == "wrong_lower_total":
                rest.update(type="quarter", duration="1")
            events.append(rest)
            if variant == "unrelated_voice2_note":
                extra = event("n099", 200, 130)
                extra.update(
                    bbox=[190 / width, 122 / height, 210 / width, 138 / height],
                    voice="2", type="eighth", duration="1/2", dots=0, onset="0",
                )
                events.append(extra)

            measure1 = {"events": [e for e in events if e["id"] in
                                   {"n001", "n002", "n003", "n004", "n099"}]}
            measure2 = {"events": [e for e in events if e["id"] not in
                                   {"n001", "n002", "n003", "n004", "n099"}]}
            original = copy.deepcopy([measure1, measure2])
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "shared-detected-direction.png"
                image.write_bytes(gray_png(width, height, dark))
                matched = (
                    producer
                    ._project_shared_notehead_mixed_detected_direction_lower_voice_events(
                        [measure1, measure2], rows, raw_by_id, image,
                    )
                )
            return matched, measure1, measure2, original

        matched, m1, m2, _ = run()
        self.assertEqual(matched, {0, 1})
        self.assertEqual(
            [(e["id"], e["type"], e["duration"], e["dots"], e["voice"], e["onset"])
             for e in m1["events"] if e["voice"] == "2"],
            [
                ("n011", "quarter", "3/2", 1, "2", "0"),
                ("n012", "eighth", "1/2", 0, "2", "3/2"),
            ],
        )
        self.assertEqual(len(m1["events"]), 6)
        self.assertEqual(
            [(e["id"], e["type"], e["duration"], e["dots"], e["voice"], e["onset"])
             for e in m2["events"] if e["voice"] == "2" and e["kind"] == "note"],
            [("n010", "quarter", "3/2", 1, "2", "0")],
        )
        self.assertIn(
            ("n013", "eighth", "1/2", 0, "1", "0"),
            [(e["id"], e["type"], e["duration"], e["dots"],
              e["voice"], e["onset"]) for e in m2["events"]],
        )
        self.assertEqual(
            next(e for e in m2["events"] if e["id"] == "r001")["onset"],
            "3/2",
        )
        self.assertEqual(len(m2["events"]), 8)
        self.assertEqual(
            [e["id"] for e in m2["events"] if e["voice"] == "1"],
            ["n005", "n006", "n013", "n007", "n008", "n009"],
        )

        flagged, fm1, _, _ = run("flagged_eighth")
        self.assertEqual(flagged, {0, 1})
        self.assertEqual(
            [(e["id"], e["type"], e["duration"], e["dots"], e["voice"], e["onset"])
             for e in fm1["events"] if e["voice"] == "2"],
            [
                ("n011", "quarter", "3/2", 1, "2", "0"),
                ("n012", "eighth", "1/2", 0, "2", "3/2"),
            ],
        )

        for variant in (
            "missing_up_beam", "missing_down_stem", "two_bars",
            "missing_dot", "double_dot", "dot_on_eighth",
            "unrelated_voice2_note", "stem_dir_both", "wrong_raw_class",
            "flag_none", "flag_unattached", "flag_twice", "flag_with_dot",
            "flag_beam_below", "flag_too_tall",
        ):
            with self.subTest(variant=variant, measure=1):
                rejected, rm1, _, original = run(variant)
                self.assertNotIn(0, rejected)
                self.assertEqual(rm1["events"], original[0]["events"])
        for variant in ("bad_upper_clock",):
            with self.subTest(variant=variant, measure=1):
                rejected, rm1, _, original = run(variant)
                self.assertNotIn(0, rejected)
                self.assertEqual(rm1["events"], original[0]["events"])
        for variant in ("missing_matching_upper", "wrong_lower_total"):
            with self.subTest(variant=variant, measure=2):
                rejected, _, rm2, original = run(variant)
                self.assertNotIn(1, rejected)
                self.assertEqual(rm2["events"], original[1]["events"])

    def test_downward_single_flag_rejects_upper_chord_head_in_same_column(self):
        width, height = 200, 200
        dark = set()

        def fill(x0, y0, x1, y1):
            for y in range(y0, y1):
                for x in range(x0, x1):
                    dark.add((x, y))

        # Continuous down-stem through two touching chord heads and a flag.
        fill(100, 80, 103, 145)
        fill(100, 80, 120, 96)     # upper head
        fill(100, 96, 120, 112)    # lower head touching the upper one
        fill(100, 126, 116, 160)   # single downward flag
        upper = raw("note_eighth", 100, 80, 120, 96, conf=0.95,
                    stem_dir="<na>", voice_slot="1")
        lower = raw("note_eighth", 100, 96, 120, 112, conf=0.95,
                    stem_dir="<na>", voice_slot="1")
        flag = raw("flag", 100, 126, 116, 160, conf=0.99)
        rows = [upper, lower, flag]
        with tempfile.TemporaryDirectory() as tmp:
            image = Path(tmp) / "single-flag.png"
            image.write_bytes(gray_png(width, height, dark))
            data = image.read_bytes()
            idat, offset = b"", 8
            while offset < len(data):
                size = struct.unpack(">I", data[offset:offset + 4])[0]
                kind = data[offset + 4:offset + 8]
                payload = data[offset + 8:offset + 8 + size]
                offset += 12 + size
                if kind == b"IDAT":
                    idat += payload
        raw_rows = zlib.decompress(idat)
        pixels = b"".join(
            raw_rows[y * (width + 1) + 1:(y + 1) * (width + 1)]
            for y in range(height)
        )
        image_width, image_height = width, height
        evidence = producer._downward_single_flag_evidence(
            upper, [100, 80, 120, 96], rows, pixels, image_width, image_height,
        )
        self.assertIsNone(evidence)
        lower_evidence = producer._downward_single_flag_evidence(
            lower, [100, 96, 120, 112], rows, pixels, image_width, image_height,
        )
        self.assertIsNotNone(lower_evidence)
        self.assertAlmostEqual(lower_evidence["height_ratio"], 34.0 / 16.0)


    def test_leading_uncovered_beam_edge_reconciles_raw32_to16_only(self):
        def run(*, bars=2, beam_start=123, stem=True, note_cls="note_32nd",
                stem_dir="up"):
            width, height = 200, 200
            dark = set()
            starts = [62, 78, 94][:bars]
            for start in starts:
                for y in range(start, start + 6):
                    for x in range(112, 181):
                        dark.add((x, y))
            for y in range(62, 120):
                for x in (116, 117):
                    dark.add((x, y))
            for y in range(120, 136):
                for x in range(100, 120):
                    dark.add((x, y))
            if not stem:
                for y in range(62, 120):
                    dark.discard((116, y))
                    dark.discard((117, y))
            note = raw(
                note_cls, 100, 120, 120, 136, conf=0.445,
                stem_dir=stem_dir, dots="<na>", grace="<na>",
            )
            beam = raw("beam", beam_start, 60, 180, 118, conf=0.97)
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "leading-beam-edge.png"
                image.write_bytes(gray_png(width, height, dark))
                return producer._beam_layer_note_types(
                    [note, beam], width, height, image,
                ), note

        mapped, note = run()
        self.assertEqual(mapped, {id(note): "16th"})
        for label, kwargs in {
            "bar_does_not_nearly_touch_box": {"beam_start": 132},
            "three_bars_rejected": {"bars": 3},
            "one_bar_rejected": {"bars": 1},
            "missing_up_stem": {"stem": False},
            "raw_class_not_32nd": {"note_cls": "note_16th"},
            "stem_not_up": {"stem_dir": "both"},
        }.items():
            with self.subTest(label=label):
                rejected, _ = run(**kwargs)
                self.assertEqual(rejected, {})

    def test_highres_missing_64th_recovers_only_with_four_bars_and_two_backed_voices(self):
        def run(*, bars=4, voices=None, note_cls="note_64th", source="hi",
                group_size=1, image=True, drop_positions=(),
                low_conf_positions=()):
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
                    note_cls, x - 10, 72, x + 10, 88,
                    conf=0.489 if x in low_conf_positions else 0.75,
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
        paired, paired_rows, paired_missing, _, _ = run(
            drop_positions=(100.0,), low_conf_positions=(196.0,),
        )
        self.assertEqual(
            paired[id(paired_missing)],
            {
                "type": "64th", "duration": "1/16", "voice": "1",
                "support": "paired_high_and_low_confidence",
            },
        )
        self.assertLess(
            next(r["conf"] for r in paired_rows if r["cls"] == "note_64th"
                 and r["xyxy"][0] == 186.0),
            0.6,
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
            "weak_only_no_strong_neighbour": {
                "drop_positions": (132.0,), "low_conf_positions": (196.0,),
            },
            "weak_neighbour_on_same_side": {
                "drop_positions": (196.0,), "low_conf_positions": (100.0,),
            },
            "weak_neighbour_disagreeing_voice": {
                "drop_positions": (100.0,), "low_conf_positions": (196.0,),
                "voices": ("1", "1", "2"),
            },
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
        self.assertEqual(first["tie"], {"start": True, "stop": False, "direction": "below"})
        self.assertEqual(second["tie"], {"start": False, "stop": True, "direction": "below"})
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
        self.assertEqual(events[0]["tie"], {"start": True, "stop": False, "direction": "below"})
        self.assertEqual(events[2]["tie"], {"start": False, "stop": True, "direction": "below"})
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
        # The compact detector box can overshoot the opening barline by a
        # pixel or two while still leaving the whole final measure missing.
        # The same two-boundary evidence must recover it, but a correctly
        # closed final frame (only its own closing boundary remains) must not
        # be mistaken for another measure.
        near_boundary = producer._recover_trailing_measure_box(
            [
                raw("measure", 0, 20, 454, 95),
                raw("barLine_single", 448, 20, 452, 95),
                raw("barLine_single", 996, 20, 1000, 95),
            ],
            [[0, 20, 454, 95]], W,
        )
        self.assertEqual(near_boundary, [450.0, 20, 998.0, 95])
        closed_at_final = producer._recover_trailing_measure_box(
            [
                raw("measure", 0, 20, 996, 95),
                raw("barLine_single", 448, 20, 452, 95),
                raw("barLine_single", 996, 20, 1000, 95),
            ],
            [[0, 20, 996, 95]], W,
        )
        self.assertIsNone(closed_at_final)
        # A real p013-s03 frame ends 21.2 px before the opening barline centre
        # (frame right 1764.8, barline centre 1786.0).  The measured 24 px
        # stroke gap is now allowed; a wider 27 px gap remains rejected.
        gap_23 = producer._recover_trailing_measure_box(
            [
                raw("measure", 0, 20, 454, 95),
                raw("barLine_single", 475, 20, 479, 95),
                raw("barLine_single", 996, 20, 1000, 95),
            ],
            [[0, 20, 454, 95]], W,
        )
        self.assertEqual(gap_23, [477.0, 20, 998.0, 95])
        gap_27 = producer._recover_trailing_measure_box(
            [
                raw("measure", 0, 20, 454, 95),
                raw("barLine_single", 479, 20, 483, 95),
                raw("barLine_single", 996, 20, 1000, 95),
            ],
            [[0, 20, 454, 95]], W,
        )
        self.assertIsNone(gap_27)

    def test_missing_interior_measure_frame_is_recovered_from_two_raw_barlines(self):
        rows = [
            raw("barLine_single", 17, 20, 23, 95),
            raw("measure", 20, 20, 265, 95),
            raw("barLine_single", 263, 20, 269, 95),
            raw("measure", 267, 20, 445, 95),
            raw("barLine_single", 444, 20, 450, 95),
            raw("measure", 445, 20, 630, 95),
            raw("barLine_single", 626, 20, 632, 95),
            raw("measure", 808, 20, 997, 95),
            raw("barLine_single", 807, 20, 813, 95),
            raw("barLine_single", 994, 20, 1000, 95),
        ]
        xs = [480, 510, 550, 590, 660, 700, 740, 840, 870, 900, 950]
        events, cands = [], []
        for index, x in enumerate(xs):
            rows.append(raw("note_eighth", x - 8, 30, x + 8, 50))
            events.append(event(f"n{index + 1:03d}", x, 40))
            cands.append(candidate(index, x, 40, index))
        out = producer.project_semantics(line(events), rows, cands, width=W, height=H)
        self.assertEqual(len(out["measures"]), 5)
        self.assertEqual(
            [[e["id"] for e in m["events"]] for m in out["measures"]],
            [
                [], [], ["n001", "n002", "n003", "n004"],
                ["n005", "n006", "n007"],
                ["n008", "n009", "n010", "n011"],
            ],
        )
        # Notes in the recovered measure start their own clock again.
        self.assertEqual(
            [e["onset"] for e in out["measures"][3]["events"]],
            ["0", "1/2", "1"],
        )
        self.assertEqual(out["measures"][3]["barline_end"], "single")
        self.assertIn(
            producer.INTERIOR_MEASURE_FRAME_RECOVERED_WARNING,
            out["measures"][3]["warnings"],
        )
        self.assertNotIn(
            producer.INTERIOR_MEASURE_FRAME_RECOVERED_WARNING,
            out["measures"][2]["warnings"],
        )
        frames = [
            [20, 20, 265, 95], [267, 20, 445, 95],
            [445, 20, 630, 95], [808, 20, 997, 95],
        ]
        recovered = producer._recover_missing_interior_measure_boxes(rows, frames, W)
        self.assertIsNotNone(recovered)
        self.assertEqual(recovered[0][3], [629.0, 20, 810.0, 95])
        # Without the barline that opens the missing measure there is no
        # two-boundary evidence and no insertion.
        no_left = [r for r in rows if not (r["cls"] == "barLine_single" and r["xyxy"][0] == 626)]
        self.assertIsNone(
            producer._recover_missing_interior_measure_boxes(no_left, frames, W)
        )
        # A third printed barline inside the gap means more than one measure
        # is missing; this single-measure recovery leaves it for the caller.
        extra_inside = rows + [raw("barLine_single", 700, 20, 706, 95)]
        self.assertIsNone(
            producer._recover_missing_interior_measure_boxes(extra_inside, frames, W)
        )

    def test_missing_leading_measure_frame_is_recovered_only_from_two_raw_barlines(self):
        rows = [
            raw("barLine_single", 18, 20, 26, 95),
            raw("barLine_single", 398, 20, 406, 95),
            raw("barLine_single", 702, 20, 710, 95),
            raw("barLine_single", 882, 20, 890, 95),
            raw("barLine_single", 988, 20, 996, 95),
            # The first printed measure has no raw frame.  Its closing
            # barline is still within 6 px of the first emitted frame.
            raw("measure", 407, 20, 700, 95),
            raw("measure", 710, 20, 880, 95),
            raw("measure", 878, 20, 985, 95),
        ]
        xs = [80, 150, 500, 560, 760, 800, 920, 960]
        events, cands = [], []
        for index, x in enumerate(xs):
            rows.append(raw("note_16th", x - 8, 30, x + 8, 50))
            events.append(event(f"n{index + 1:03d}", x, 40))
            cands.append(candidate(index, x, 40, index))

        frames = producer._measure_boxes(rows)
        leading = producer._recover_missing_leading_measure_box(rows, frames, W)
        self.assertEqual(leading, [22.0, 20.0, 402.0, 95.0])

        out = producer.project_semantics(line(events), rows, cands, width=W, height=H)
        self.assertEqual(
            [[e["id"] for e in m["events"]] for m in out["measures"]],
            [["n001", "n002"], ["n003", "n004"], ["n005", "n006"], ["n007", "n008"]],
        )
        self.assertIn(
            producer.LEADING_MEASURE_FRAME_RECOVERED_WARNING,
            out["measures"][0]["warnings"],
        )
        self.assertFalse(any(
            producer.LEADING_MEASURE_FRAME_RECOVERED_WARNING in m["warnings"]
            for m in out["measures"][1:]
        ))
        # One opening or closing boundary is not enough evidence.  Likewise a
        # third boundary inside the leading region means another measure is
        # missing, which this single-leading-frame recovery must not invent.
        no_opening = [r for r in rows if r["xyxy"] != [18, 20, 26, 95]]
        self.assertIsNone(
            producer._recover_missing_leading_measure_box(no_opening, frames, W)
        )
        extra_inside = rows + [raw("barLine_single", 180, 20, 188, 95)]
        self.assertIsNone(
            producer._recover_missing_leading_measure_box(extra_inside, frames, W)
        )
        # More than one staff-space (24 px) beyond the closing barline is not
        # a small box-edge gap to the first emitted frame.
        self.assertIsNone(
            producer._recover_missing_leading_measure_box(
                rows, [[740, 20, 900, 95], [902, 20, 950, 95], [952, 20, 985, 95]], W,
            )
        )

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

    def test_morph_only_pitch_ghost_on_low_raw_half_rest_keeps_rest_and_clock(self):
        width, height = 1000.0, 120.0

        def at(eid: str, x: float, y: float):
            item = event(eid, x, y)
            item["bbox"] = [
                (x - 10) / width, (y - 8) / height,
                (x + 10) / width, (y + 8) / height,
            ]
            return item

        rows = [
            raw("meterSig_2_4", 10, 10, 30, 90),
            raw("measure", 0, 20, 1000, 95),
            raw("note_eighth", 90, 27, 110, 43, voice_slot="1"),
            raw("note_eighth", 190, 27, 210, 43, voice_slot="1"),
            raw("note_eighth", 290, 27, 310, 43, voice_slot="1"),
            raw("note_eighth", 390, 27, 410, 43, voice_slot="1"),
            raw("rest_half", 90, 96, 106, 109, conf=0.994, voice_slot="2"),
        ]
        events = [
            at("n001", 100, 35), at("n002", 200, 35),
            at("n003", 300, 35), at("n004", 400, 35),
            at("n005", 98, 103),
        ]
        events[-1]["bbox"] = [90 / width, 96 / height, 106 / width, 109 / height]
        cands = [
            candidate(0, 100, 35, 0), candidate(1, 200, 35, 1),
            candidate(2, 300, 35, 2), candidate(3, 400, 35, 3),
        ]
        ghost = candidate(4, 98, 103, 0, width=16)
        ghost.update(
            source="morph", det_conf=None, review=True,
            flags=["low_conf", "morph_only"],
        )
        cands.append(ghost)
        source = line(events)
        source["uncertainties"] = [
            {"id": "u_ghost", "event_id": "n005", "reason": "morph_only", "kind": "ambiguous"},
        ]
        out = producer.project_semantics(
            source, rows, cands, width=width, height=height,
        )
        kept = out["measures"][0]["events"]
        self.assertEqual([e["id"] for e in kept], ["n001", "r001", "n002", "n003", "n004"])
        rest = next(e for e in kept if e["id"] == "r001")
        self.assertEqual(
            (rest["kind"], rest["rest"], rest["type"], rest["duration"],
             rest["dots"], rest["voice"], rest["onset"]),
            ("rest", True, "half", "2", 0, "2", "0"),
        )
        self.assertEqual(
            [next(e for e in kept if e["id"] == eid)["onset"]
             for eid in ("n001", "n002", "n003", "n004")],
            ["0", "1/2", "1", "3/2"],
        )
        self.assertIn(
            "rest_projected_from_high_confidence_raw_rows",
            out["measures"][0]["warnings"],
        )
        self.assertFalse(any(u["id"] == "u_ghost" for u in out["uncertainties"]))
        dropped = [
            u for u in out["uncertainties"]
            if u["id"] == "sem-dropped-morph-rest-001"
        ]
        self.assertEqual(len(dropped), 1)
        self.assertEqual(dropped[0]["event_id"], "n005")
        self.assertEqual(dropped[0]["measure"], 1)
        self.assertFalse(any(
            str(u.get("id", "")).startswith("sem-missing-")
            or str(u.get("id", "")).startswith("sem-rest-")
            for u in out["uncertainties"]
        ))

        # Neither a raw-backed pitch candidate nor a low-confidence rest row
        # may use this matching path to drop the candidate or assert a rest.
        base_ghost = dict(ghost, source="base", flags=[])
        unchanged = producer.project_semantics(
            line(events), rows, [*cands[:-1], base_ghost],
            width=width, height=height,
        )
        kept2 = unchanged["measures"][0]["events"]
        self.assertEqual(len(kept2), 5)
        self.assertIsNone(next(e for e in kept2 if e["id"] == "n005")["type"])
        self.assertFalse(any(
            u["id"] == "sem-dropped-morph-rest-001"
            for u in unchanged["uncertainties"]
        ))
        weak_rows = [*rows[:-1], {**rows[-1], "conf": 0.2}]
        weak = producer.project_semantics(
            line(events), weak_rows, cands, width=width, height=height,
        )
        kept3 = weak["measures"][0]["events"]
        self.assertEqual(len(kept3), 5)
        self.assertIsNone(next(e for e in kept3 if e["id"] == "n005")["type"])
        self.assertNotIn(
            "rest_projected_from_high_confidence_raw_rows",
            weak["measures"][0]["warnings"],
        )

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
        # The App-rendered p002-s03 crop has the same single-frame geometry,
        # but its raw frame starts 125 px before the opening barline.
        real_crop = [
            raw("measure", -80.0, 149.6, 1376.3, 211.2),
            raw("barLine_single", 41.3, 150.9, 49.6, 209.1),
            raw("barLine_single", 1249.8, 149.9, 1257.7, 210.2),
            raw("barLine_single", 2356.3, 150.8, 2363.9, 209.1),
        ]
        recovered_real = producer._recover_trailing_measure_box_after_overshoot(
            real_crop, [[-80.0, 149.6, 1376.3, 211.2]], 2380.0,
        )
        self.assertIsNotNone(recovered_real)
        assert recovered_real is not None
        self.assertAlmostEqual(recovered_real[0], 1253.75)
        self.assertAlmostEqual(recovered_real[2], 2360.1)
        self.assertEqual((recovered_real[1], recovered_real[3]), (149.6, 211.2))
        bounded = producer._recover_bounded_measures_after_overshoot(
            real_crop, [[-80.0, 149.6, 1376.3, 211.2]], 2380.0,
        )
        self.assertIsNotNone(bounded)
        assert bounded is not None
        self.assertEqual(len(bounded), 2)
        self.assertEqual(bounded[0][0], -80.0)
        self.assertAlmostEqual(bounded[0][2], 1253.75)
        self.assertEqual(bounded[0][1:2] + bounded[0][3:], [149.6, 211.2])
        self.assertEqual(bounded[1], recovered_real)
        too_far_left = [real_crop[0]] + [dict(row) for row in real_crop[1:]]
        too_far_left[0] = raw("measure", -200.0, 149.6, 1376.3, 211.2)
        self.assertIsNone(producer._recover_trailing_measure_box_after_overshoot(
            too_far_left, [[-200.0, 149.6, 1376.3, 211.2]], 2380.0,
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

    def test_truncated_two_first_measure_frames_reclip_only_bounded_geometry(self):
        rows = [
            raw("measure", -190.7, 139.7, 1264.9, 207.4),
            raw("measure", 117.1, 139.8, 1454.6, 207.4),
            raw("barLine_single", 42.7, 20, 46.7, 95),
            raw("barLine_single", 1249.65, 20, 1253.65, 95),
            raw("barLine_single", 2358.25, 20, 2362.25, 95),
        ]
        frames = [[-190.7, 139.7, 1264.9, 207.4], [117.1, 139.8, 1454.6, 207.4]]
        self.assertIsNone(producer._reclip_overlapping_measure_boxes_to_barlines(
            rows, frames, 2380.0,
        ))
        self.assertEqual(
            producer._reclip_truncated_overlapping_measure_boxes_to_barlines(
                rows, frames, 2380.0,
            ),
            [
                [44.7, 139.7, 1251.65, 207.4],
                [1251.65, 139.8, 2360.25, 207.4],
            ],
        )
        for label, (case_rows, case_frames) in {
            "one_frame_only": (rows, frames[:1]),
            "three_frames": (
                rows,
                frames + [[1500.0, 139.7, 2350.0, 207.4]],
            ),
            "missing_closing_barline": (rows[:-1], frames),
            "left_overshoot_over_quarter": (
                [raw("measure", -400.0, 139.7, 1264.9, 207.4), *rows[1:]],
                [[-400.0, 139.7, 1264.9, 207.4], frames[1]],
            ),
            "later_frame_starts_before_opening": (
                rows,
                [frames[0], [20.0, 139.8, 1454.6, 207.4]],
            ),
            "first_right_edge_does_not_cross_middle": (
                rows,
                [[-190.7, 139.7, 1245.0, 207.4], frames[1]],
            ),
            "second_right_edge_overshoots_over_quarter": (
                rows,
                [frames[0], [117.1, 139.8, 1800.0, 207.4]],
            ),
            "second_right_edge_already_reaches_closing": (
                rows,
                [frames[0], [117.1, 139.8, 2350.0, 207.4]],
            ),
            "second_frame_midpoint_not_in_first_measure": (
                rows,
                [[-190.7, 139.7, 1264.9, 207.4], [1200.0, 139.8, 1450.0, 207.4]],
            ),
        }.items():
            with self.subTest(label=label):
                self.assertIsNone(
                    producer._reclip_truncated_overlapping_measure_boxes_to_barlines(
                        case_rows, case_frames, 2380.0,
                    )
                )

    def test_pixel_verified_three_bar_beams_rejoin_only_aligned_complement_fragments(self):
        width, height = 300, 100
        dark = {
            (x, y)
            for y in (10, 11, 12, 16, 17, 18, 22, 23, 24)
            for x in range(90, 221)
        }
        measure_box = [0.0, 0.0, float(width), float(height)]
        main = raw("beam", 90, 14, 220, 28, conf=0.305)
        upper = raw("beam", 90, 10, 220, 13, conf=0.119)
        with tempfile.TemporaryDirectory() as tmp:
            image_path = Path(tmp) / "split-three-bar-beam.png"
            image_path.write_bytes(gray_png(width, height, dark))
            self.assertEqual(
                producer._pixel_verified_three_bar_beam_boxes(
                    [main, upper], measure_box, float(width), float(height), image_path,
                ),
                [[90.0, 10.0, 220.0, 28.0]],
            )
            self.assertEqual(
                producer._pixel_verified_three_bar_beam_boxes(
                    [main, raw("beam", 105, 10, 235, 13, conf=0.119)],
                    measure_box, float(width), float(height), image_path,
                ),
                [],
            )
            four_bar_dark = {
                (x, y)
                for y in (10, 11, 12, 16, 17, 18, 22, 23, 24, 28, 29, 30)
                for x in range(90, 221)
            }
            image_path.write_bytes(gray_png(width, height, four_bar_dark))
            self.assertEqual(
                producer._pixel_verified_three_bar_beam_boxes(
                    [raw("beam", 90, 10, 220, 32, conf=0.305)],
                    measure_box, float(width), float(height), image_path,
                ),
                [],
            )

    def test_three_crossed_measure_frames_reclip_only_complete_four_barline_geometry(self):
        barlines = [50.0, 250.0, 450.0, 650.0]
        rows = [
            raw("measure", 60, 20, 256, 95),
            raw("measure", 180, 20, 510, 95),
            raw("measure", 400, 20, 680, 95),
            *[
                raw("barLine_single", x - 2, 20, x + 2, 95)
                for x in barlines
            ],
        ]
        frames = [[60, 20, 256, 95], [180, 20, 510, 95], [400, 20, 680, 95]]
        self.assertEqual(
            producer._reclip_three_overlapping_measure_boxes_to_barlines(
                rows, frames, W,
            ),
            [
                [50.0, 20, 250.0, 95],
                [250.0, 20, 450.0, 95],
                [450.0, 20, 650.0, 95],
            ],
        )
        for label, (case_rows, case_frames) in {
            "two_frames_only": (rows, frames[:2]),
            "missing_one_barline": (rows[:-1], frames),
            "one_frame_not_overlapping_successor": (
                rows,
                [[10, 20, 230, 95], [250, 20, 450, 95], [450, 20, 650, 95]],
            ),
            "frame_midpoint_in_wrong_interval": (
                rows,
                [[60, 20, 180, 95], [180, 20, 510, 95], [400, 20, 680, 95]],
            ),
        }.items():
            with self.subTest(label=label):
                self.assertIsNone(
                    producer._reclip_three_overlapping_measure_boxes_to_barlines(
                        case_rows, case_frames, W,
                    ),
                )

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
            self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2, "bracket": False})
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

    def test_fully_raw_chord_triplets_resolve_opening_voice_and_lower_half_rest(self):
        width, height = 1000.0, 120.0
        xs = [80 + 50 * index for index in range(12)]

        def run(*, voice_posterior: float = 0.27, solid_rest: bool = True):
            rows = [raw("measure", 0, 20, 800, 95)]
            events, candidates = [], []
            number = 0
            for group, x in enumerate(xs):
                for y, step, octave in ((36, "E", 6), (64, "G", 5)):
                    number += 1
                    item = event(f"n{number:03d}", x, y)
                    item.update(step=step, octave=octave)
                    item["bbox"] = [
                        (x - 10) / width, (y - 8) / height,
                        (x + 10) / width, (y + 8) / height,
                    ]
                    events.append(item)
                    candidates.append(candidate(number - 1, x, y, group))
                    note = raw(
                        "note_32nd", x - 10, y - 8, x + 10, y + 8,
                        voice_slot="2" if group == 0 else "1",
                    )
                    if group == 0:
                        note["attr_p"] = {
                            "staff_position": 0.99,
                            "stem_dir": 0.99,
                            "dots": 1.0,
                            "grace": 1.0,
                            "voice_slot": 0.72,
                        }
                        note["attr_dist"] = {
                            "voice_slot": {
                                "1": voice_posterior,
                                "2": 0.72,
                            },
                        }
                    rows.append(note)
            for group in range(4):
                left, right = xs[group * 3] - 10, xs[group * 3 + 2] + 10
                rows.append(raw("beam", left, 50, right, 70, conf=0.95))
                rows.append(raw(
                    "tupletNum",
                    (left + right) / 2 - 6, 5,
                    (left + right) / 2 + 6, 20, conf=0.90,
                ))
            for y, step, octave in ((36, "E", 6), (64, "G", 5)):
                number += 1
                item = event(f"n{number:03d}", 720, y)
                item.update(step=step, octave=octave)
                item["bbox"] = [
                    (720 - 10) / width, (y - 8) / height,
                    (720 + 10) / width, (y + 8) / height,
                ]
                events.append(item)
                candidates.append(candidate(number - 1, 720, y, len(xs)))
                rows.append(raw(
                    "note_quarter", 710, y - 8, 730, y + 8,
                    voice_slot="1",
                ))
            rest = raw(
                "rest_half", 72, 97, 88, 107,
                conf=0.935, voice_slot="2",
            )
            rest["attr_p"] = {
                "staff_position": 0.94,
                "stem_dir": 1.0,
                "dots": 1.0,
                "grace": 1.0,
                "voice_slot": 0.8393,
            }
            rest["attr_dist"] = {
                "voice_slot": {"1": 0.1235, "2": 0.8393, "3": 0.0366},
            }
            rows.append(rest)
            dark = {
                (x, y)
                for x in range(73, 88)
                for y in range(97, 107)
                if solid_rest
            }
            with tempfile.TemporaryDirectory() as tmp:
                image_path = Path(tmp) / "chord-triplet-lower-rest.png"
                image_path.write_bytes(gray_png(int(width), int(height), dark))
                return producer.project_semantics(
                    line(events), rows, candidates,
                    width=width, height=height, image_path=image_path,
                )

        out = run()
        measure = out["measures"][0]
        self.assertIn(producer.BEAMED_CHORD_TRIPLET_WARNING, measure["warnings"])
        self.assertIn(
            producer.LOW_SOLID_HALF_REST_BELOW_FRAME_WARNING,
            measure["warnings"],
        )
        by_id = {item["id"]: item for item in measure["events"]}
        self.assertEqual(len(measure["events"]), 27)
        rest = by_id["r001"]
        self.assertEqual(
            (rest["kind"], rest["type"], rest["duration"], rest["onset"], rest["voice"]),
            ("rest", "half", "2", "0", "2"),
        )
        for number in range(1, 27):
            item = by_id[f"n{number:03d}"]
            self.assertEqual(item["voice"], "1")
        for number in range(1, 25):
            item = by_id[f"n{number:03d}"]
            self.assertEqual(item["type"], "32nd")
            self.assertEqual(item["duration"], "1/12")
            self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2, "bracket": False})
        self.assertEqual(by_id["n025"]["onset"], "1")
        self.assertEqual(by_id["n026"]["onset"], "1")
        self.assertFalse(any(
            str(item.get("id", "")).startswith("sem-rest-")
            for item in out["uncertainties"]
        ))

        rejected = run(voice_posterior=0.15)
        rejected_measure = rejected["measures"][0]
        self.assertNotIn(
            producer.BEAMED_CHORD_TRIPLET_WARNING,
            rejected_measure["warnings"],
        )
        self.assertFalse(any(
            item.get("kind") == "rest" for item in rejected_measure["events"]
        ))
        self.assertTrue(any(
            item.get("id") == "sem-rest-outside-measure-frame-001"
            for item in rejected["uncertainties"]
        ))
        blank_rest = run(solid_rest=False)
        blank_measure = blank_rest["measures"][0]
        self.assertNotIn(
            producer.BEAMED_CHORD_TRIPLET_WARNING,
            blank_measure["warnings"],
        )
        self.assertFalse(any(
            item.get("kind") == "rest" for item in blank_measure["events"]
        ))

    def test_compact_unison_dyad_joins_only_one_complete_beamed_chord_triplet_measure(self):
        entries = []
        rows = [raw("measure", 0, 20, 1000, 95)]
        uncertainties = []
        # Twelve ordered two-note chords: nine ordinary columns then one
        # unison A3/A3 drawn as two adjacent noteheads, then two more pairs.
        # The middle noteheads of each three-column beam are not needed here;
        # only the rightmost beam contains the split unison column.
        column_xs = [100, 170, 240, 320, 390, 460, 540, 610, 680, None, 840, 910]
        event_number = 0
        for column, x in enumerate(column_xs):
            if column == 9:
                members = [
                    (750, 64, "A", 3, 9, False),
                    (771, 64, "A", 3, 10, False),
                ]
            else:
                raw_group = column if column < 9 else column + 1
                members = [
                    (x, 32, "E", 4, raw_group, True),
                    (x, 64, "G", 4, raw_group, True),
                ]
            for member_x, y, step, octave, raw_group, backed in members:
                event_number += 1
                item = event(f"n{event_number:03d}", member_x, y)
                item.update(step=step, octave=octave)
                cand = candidate(event_number - 1, member_x, y, raw_group)
                if backed:
                    item.update(type="16th", duration="1/4", voice="1")
                    rows.append(raw(
                        "note_16th", member_x - 11, y - 8, member_x + 11, y + 8,
                        voice_slot="1",
                    ))
                else:
                    item.update(voice="unassigned")
                    uncertainties.append({
                        "id": f"sem-missing-{event_number - 18:03d}",
                        "measure": None, "event_id": item["id"], "bbox": item["bbox"],
                        "reason": "v12 raw note row missing; rhythm/voice not asserted",
                        "kind": "missing_evidence",
                    })
                entries.append((member_x, y, event_number, item, cand))
        for beam_index, (left, right) in enumerate(((70, 270), (295, 490), (515, 710), (715, 935))):
            rows.append(raw("beam", left, 50, right, 70, conf=0.99))
            rows.append(raw("tupletNum", (left + right) / 2 - 6, 10, (left + right) / 2 + 6, 25, conf=0.99))

        baseline_entries = copy.deepcopy(entries)
        reconciled = producer._reconcile_beamed_chord_triplets(
            [entries], rows, [[0, 20, 1000, 95]], W, H, uncertainties,
        )
        self.assertEqual(reconciled, {0})
        self.assertEqual(entries[18][4]["group"], 9)
        self.assertEqual(entries[19][4]["group"], 9)
        for _, _, _, item, _ in entries:
            self.assertEqual(item["type"], "16th")
            self.assertEqual(item["duration"], "1/6")
            self.assertEqual(item["voice"], "1")
            self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2})
        self.assertTrue(all("adjacent same-pitch unison notehead" in u["reason"] for u in uncertainties))

        def rejects(change):
            changed = copy.deepcopy(baseline_entries)
            changed_rows = copy.deepcopy(rows)
            changed_uncertainties = copy.deepcopy(uncertainties)
            change(changed, changed_rows)
            out = producer._reconcile_beamed_chord_triplets(
                [changed], changed_rows, [[0, 20, 1000, 95]], W, H, changed_uncertainties,
            )
            self.assertEqual(out, set())
            self.assertTrue(all(item["tuplet"] is None for _, _, _, item, _ in changed))

        rejects(lambda changed, _: changed[19][3].update(step="B"))
        rejects(lambda changed, _: changed[19][3].update(voice="1"))
        rejects(lambda _, changed_rows: changed_rows.append(raw(
            "note_16th", 760, 56, 782, 72, voice_slot="1",
        )))
        rejects(lambda changed, _: changed[19][4].update(group=11))

    def test_compact_same_group_missing_unison_member_uses_only_its_raw_backed_sibling(self):
        def run(*, omit_highres_flag=False, wrong_source=False,
                also_drop_sibling_raw=False, drop_sibling_raw=False,
                voice_already=None):
            entries = []
            rows = [raw("measure", 0, 20, 1000, 95)]
            uncertainties = []
            column_xs = [100, 170, 240, 320, 390, 460, 540, 610, 680, None, 840, 910]
            event_number = 0
            for column, x in enumerate(column_xs):
                if column == 9:
                    members = [
                        (750, 64, "A", 3, 9, False),
                        (771, 64, "A", 3, 9, not drop_sibling_raw),
                    ]
                else:
                    raw_group = column
                    members = [
                        (x, 32, "E", 4, raw_group, not (column == 10 and also_drop_sibling_raw)),
                        (x, 64, "G", 4, raw_group, not (column == 10 and also_drop_sibling_raw)),
                    ]
                for member_x, y, step, octave, raw_group, backed in members:
                    event_number += 1
                    item = event(f"n{event_number:03d}", member_x, y)
                    item.update(step=step, octave=octave)
                    cand = candidate(event_number - 1, member_x, y, raw_group)
                    if backed:
                        item.update(type="16th", duration="1/4", voice="1")
                        rows.append(raw(
                            "note_16th", member_x - 11, y - 8, member_x + 11, y + 8,
                            voice_slot="1",
                        ))
                    elif event_number == 19:
                        item.update(voice="unassigned" if voice_already is None else voice_already)
                        if omit_highres_flag:
                            cand["source"] = "hi"
                            cand["flags"] = []
                        elif wrong_source:
                            cand["source"] = "base"
                            cand["flags"] = ["highres_only"]
                        else:
                            cand["source"] = "hi"
                            cand["flags"] = ["highres_only"]
                        uncertainties.append({
                            "id": f"sem-missing-{event_number - 18:03d}",
                            "measure": None, "event_id": item["id"], "bbox": item["bbox"],
                            "reason": "v12 raw note row missing; rhythm/voice not asserted",
                            "kind": "missing_evidence",
                        })
                    else:
                        item.update(voice="unassigned")
                        uncertainties.append({
                            "id": f"sem-missing-{event_number - 18:03d}",
                            "measure": None, "event_id": item["id"], "bbox": item["bbox"],
                            "reason": "v12 raw note row missing; rhythm/voice not asserted",
                            "kind": "missing_evidence",
                        })
                    entries.append((member_x, y, event_number, item, cand))
            for left, right in ((70, 270), (295, 490), (515, 710), (715, 935)):
                rows.append(raw("beam", left, 50, right, 70, conf=0.99))
                rows.append(raw("tupletNum", (left + right) / 2 - 6, 10, (left + right) / 2 + 6, 25, conf=0.99))
            statuses = [event_entry[3]["type"] for event_entry in entries]
            reconciled = producer._reconcile_beamed_chord_triplets(
                [entries], rows, [[0, 20, 1000, 95]], W, H, uncertainties,
            )
            return reconciled, entries, rows, uncertainties, statuses

        reconciled, entries, rows, uncertainties, before = run()
        self.assertEqual(reconciled, {0})
        self.assertEqual([entry[4]["group"] for entry in entries], [0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 5, 5, 6, 6, 7, 7, 8, 8, 9, 9, 10, 10, 11, 11])
        for _, _, _, item, _ in entries:
            self.assertEqual(item["type"], "16th")
            self.assertEqual(item["duration"], "1/6")
            self.assertEqual(item["voice"], "1")
            self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2})
        self.assertEqual(len(uncertainties), 1)
        self.assertIn("shares its detector chord group with a raw-backed sibling", uncertainties[0]["reason"])
        self.assertNotIn("adjacent same-pitch unison", uncertainties[0]["reason"])

        for label, kwargs in {
            "omit_highres_flag": {"omit_highres_flag": True},
            "wrong_source": {"wrong_source": True},
            "also_drop_sibling_raw": {"also_drop_sibling_raw": True},
            "drop_sibling_raw": {"drop_sibling_raw": True},
            "voice_already": {"voice_already": "1"},
        }.items():
            with self.subTest(label=label):
                rejected_changed, rejected_entries, _, rejected_uncertainties, rejected_before = run(**kwargs)
                self.assertEqual(rejected_changed, set())
                self.assertEqual([entry[3]["type"] for entry in rejected_entries], rejected_before)
                self.assertTrue(all(item["tuplet"] is None for _, _, _, item, _ in rejected_entries))
                self.assertTrue(all("shares its detector chord group" not in item["reason"] for item in rejected_uncertainties))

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
            self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2, "bracket": False})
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

    def test_rest_clock_single_noisy_chord_voice_and_low_half_rest_need_pixel_proof(self):
        width, height = 1000.0, 230.0
        xs = [75 + 36 * index for index in range(24)]
        missing_groups = {1, 4, 13, 16, 19}

        def run(*, solid_rest: bool = True, rest_conf: float = 0.91,
                rest_voice_probability: float = 0.955,
                second_noisy_chord_row: bool = False):
            rows = [raw("measure", 0, 20, 1000, 195)]
            events, candidates = [], []
            dark: set[tuple[int, int]] = set()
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
                    noisy = (
                        member == 1 and group == 18
                        or second_noisy_chord_row and member == 1 and group == 17
                    )
                    rows.append(raw(
                        "note_32nd", x - 10, y - 8, x + 10, y + 8,
                        voice_slot="2" if noisy else "1",
                    ))
            # A low half rest, raw-backed only, sits below the measure frame;
            # there is no pitch ghost at its ink in the real p013-s01 m2.
            rest_row = raw(
                "rest_half", xs[0] - 10, 198, xs[0] + 10, 209,
                conf=rest_conf, voice_slot="2",
            )
            rest_row["attr_p"] = {"voice_slot": rest_voice_probability}
            rows.append(rest_row)
            if solid_rest:
                for y in range(198, 210):
                    for x in range(66, 85):
                        dark.add((x, y))
            for group in range(0, 24, 3):
                left = xs[group] - 5
                right = xs[group + 2] + 5
                center = (xs[group] + xs[group + 2]) / 2
                rows.append(raw("beam", left, 14, right, 44, conf=0.20))
                rows.append(raw(
                    "tupletNum", center - 6, 1, center + 6, 12, conf=0.95,
                ))
                for y0, y1 in ((18, 21), (27, 30), (36, 39)):
                    for y in range(y0, y1 + 1):
                        for x in range(left, right + 1):
                            dark.add((x, y))
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "p013-s01-low-rest-dyad-triplets.png"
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
        self.assertIn(
            producer.LOW_SOLID_HALF_REST_BELOW_FRAME_WARNING,
            measure["warnings"],
        )
        self.assertEqual(49, len(measure["events"]))
        chord_events = [e for e in measure["events"] if e["kind"] == "note"]
        self.assertEqual(48, len(chord_events))
        for group, x in enumerate(xs):
            upper_id = f"n{2 * group + 1:03d}"
            lower_id = f"n{2 * group + 2:03d}"
            by_id = {e["id"]: e for e in measure["events"]}
            expected = producer._rational(producer.Fraction(group, 12))
            for eid in (upper_id, lower_id):
                item = by_id[eid]
                self.assertEqual(item["type"], "32nd")
                self.assertEqual(item["duration"], "1/12")
                self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2, "bracket": False})
                self.assertEqual(item["voice"], "1")
                self.assertEqual(item["onset"], expected)
        rest = next(e for e in measure["events"] if e["kind"] == "rest")
        self.assertEqual(
            (rest["id"], rest["type"], rest["duration"], rest["voice"], rest["onset"]),
            ("r001", "half", "2", "2", "0"),
        )
        self.assertTrue(all(
            "same-column raw-backed chord sibling" in u["reason"]
            for u in recovered["uncertainties"]
            if u["id"].startswith("sem-missing-")
        ))
        self.assertFalse(any(
            u["id"].startswith("sem-rest-") for u in recovered["uncertainties"]
        ))

        # The below-frame rest needs actual solid ink, high confidence and a
        # high-confidence concrete voice; each failed proof leaves upper
        # chord rows unresolved instead of inventing a lower clock.
        for variant in (
            {"solid_rest": False},
            {"rest_conf": 0.49},
            {"rest_voice_probability": 0.89},
            {"second_noisy_chord_row": True},
        ):
            rejected = run(**variant)
            rejected_measure = rejected["measures"][0]
            self.assertNotIn(
                producer.BEAMED_CHORD_TRIPLET_SIBLING_AND_BEAM_INK_WARNING,
                rejected_measure["warnings"],
            )
            if variant.get("second_noisy_chord_row"):
                # The rest itself still has proof; only the chord voice
                # hypothesis is rejected, so the upper fields stay unknown.
                self.assertIn(
                    producer.LOW_SOLID_HALF_REST_BELOW_FRAME_WARNING,
                    rejected_measure["warnings"],
                )
            else:
                self.assertNotIn(
                    producer.LOW_SOLID_HALF_REST_BELOW_FRAME_WARNING,
                    rejected_measure["warnings"],
                )
            by_id = {e["id"]: e for e in rejected_measure["events"]}
            for group in missing_groups:
                missing = by_id[f"n{2 * group + 2:03d}"]
                self.assertIsNone(missing["duration"])
                self.assertEqual(missing["voice"], "unassigned")
                self.assertIsNone(missing["onset"])

    def test_low_solid_half_rest_accepts_fractional_bottom_row_and_short_aspect(self):
        # Real 2380 px line: the lower-voice half-rest blocks are 16.5-17.9 px
        # wide and 11.2-12.0 px tall, and their fractional detector boxes end
        # just below an integer row.  The pixel-center row rule must keep only
        # the rows actually covered by ink, and the wider-than-tall guard must
        # accept the observed 1.375 aspect.  A missing ink row still rejects.
        width, height = 1000.0, 230.0

        def run(*, missing_row: bool = False):
            rows = [
                raw("measure", 0, 20, 1000, 195),
                raw(
                    "rest_half", 466.5, 198.3, 483.0, 210.3,
                    conf=0.91, voice_slot="2",
                ),
            ]
            rows[1]["attr_p"] = {"voice_slot": 0.96}
            dark = {
                (x, y)
                for x in range(468, 483)
                for y in range(198, 210)
                if not (missing_row and y == 203)
            }
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "low-half-rest-fractional.png"
                path.write_bytes(gray_png(int(width), int(height), dark))
                return producer.project_semantics(
                    line([]), rows, [], width=width, height=height,
                    image_path=path,
                )

        accepted = run()
        measure = accepted["measures"][0]
        self.assertIn(
            producer.LOW_SOLID_HALF_REST_BELOW_FRAME_WARNING,
            measure["warnings"],
        )
        self.assertEqual(
            [(e["kind"], e["type"], e["duration"], e["voice"], e["onset"])
             for e in measure["events"]],
            [("rest", "half", "2", "2", "0")],
        )
        self.assertFalse(any(
            u["id"].startswith("sem-rest-") for u in accepted["uncertainties"]
        ))

        rejected = run(missing_row=True)
        rejected_measure = rejected["measures"][0]
        self.assertNotIn(
            producer.LOW_SOLID_HALF_REST_BELOW_FRAME_WARNING,
            rejected_measure["warnings"],
        )
        self.assertEqual(rejected_measure["events"], [])
        self.assertIn(
            "sem-rest-outside-measure-frame-001",
            [u["id"] for u in rejected["uncertainties"]],
        )

    def test_borderline_low_half_rest_requires_complete_dominant_voice_distribution(self):
        # Real p010-s05 sixth below-frame half rest: raw rest confidence 0.962,
        # voice_slot=2 at 0.8744 with full posterior {1: 0.052, 2: 0.8744,
        # 3: 0.0688}.  A complete dominant distribution in the borderline
        # [0.85, 0.90) band proves the voice; a bare probability scalar,
        # below-band scalar, competitor mass, inconsistent attr_p, missing
        # slot or non-normalized distribution must stay rejected.
        width, height = 1000.0, 230.0

        def run(
            *, voice_probability: float = 0.8744,
            distribution: dict[str, float] | None = None,
            attr_p_override: float | None = None,
        ):
            rows = [
                raw("measure", 0, 20, 1000, 195),
                raw(
                    "rest_half", 466.5, 198.3, 483.0, 210.3,
                    conf=0.962, voice_slot="2",
                ),
            ]
            rows[1]["attr_p"] = {
                "voice_slot": (
                    voice_probability if attr_p_override is None else attr_p_override
                ),
            }
            if distribution is not None:
                rows[1]["attr_dist"] = {"voice_slot": distribution}
            dark = {
                (x, y)
                for x in range(468, 483)
                for y in range(198, 210)
            }
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "borderline-low-half-rest.png"
                path.write_bytes(gray_png(int(width), int(height), dark))
                return producer.project_semantics(
                    line([]), rows, [], width=width, height=height,
                    image_path=path,
                )

        dominant = {"1": 0.052, "2": 0.8744, "3": 0.0688}
        accepted = run(distribution=dominant)
        accepted_measure = accepted["measures"][0]
        self.assertIn(
            producer.LOW_SOLID_HALF_REST_BELOW_FRAME_WARNING,
            accepted_measure["warnings"],
        )
        self.assertEqual(
            [(e["kind"], e["type"], e["duration"], e["voice"], e["onset"])
             for e in accepted_measure["events"]],
            [("rest", "half", "2", "2", "0")],
        )
        self.assertFalse(any(
            u["id"].startswith("sem-rest-") for u in accepted["uncertainties"]
        ))

        for label, kwargs in {
            "bare scalar without attr_dist": {},
            "below corroborated band": {
                "voice_probability": 0.849,
                "distribution": {"1": 0.08, "2": 0.849, "3": 0.071},
            },
            "runner-up exceeds ten percent": {
                "distribution": {"1": 0.12, "2": 0.8744, "3": 0.0056},
            },
            "attr_p disagrees with its distribution": {
                "attr_p_override": 0.88,
                "distribution": dominant,
            },
            "distribution omits a slot": {
                "distribution": {"1": 0.052, "2": 0.8744},
            },
            "distribution not normalized": {
                "distribution": {"1": 0.052, "2": 0.8744, "3": 0.0088},
            },
        }.items():
            with self.subTest(label=label):
                rejected = run(**kwargs)
                rejected_measure = rejected["measures"][0]
                self.assertNotIn(
                    producer.LOW_SOLID_HALF_REST_BELOW_FRAME_WARNING,
                    rejected_measure["warnings"],
                )
                self.assertEqual(rejected_measure["events"], [])
                self.assertIn(
                    "sem-rest-outside-measure-frame-001",
                    [u["id"] for u in rejected["uncertainties"]],
                )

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

    def test_repeated_single_note_triplets_accept_only_complete_top_ink_and_lower_clock(self):
        width, height = 1000.0, 230.0
        xs = [75 + 36 * index for index in range(24)]
        missing = {3, 10, 20}

        def run(*, blank_group: int | None = None, seed_raw_label: bool = True,
                omit_bar_group: int | None = None, lower_cls: str = "note_half"):
            rows = [raw("measure", 0, 20, 1000, 210)]
            events, candidates = [], []
            dark: set[tuple[int, int]] = set()
            for index, x in enumerate(xs):
                item = event(f"n{index + 1:03d}", x, 88)
                item["bbox"] = [
                    (x - 10) / width, (88 - 8) / height,
                    (x + 10) / width, (88 + 8) / height,
                ]
                events.append(item)
                cand = candidate(index, x, 88, index)
                candidates.append(cand)
                if index in missing:
                    cand.update(
                        source="hi",
                        flags=["highres_only", "highres_uncertain"],
                        det_conf=0.43,
                    )
                    continue
                rows.append(raw(
                    "note_32nd", x - 10, 80, x + 10, 96,
                    voice_slot="1", stem_dir="up",
                ))
            bass = event("n025", xs[0], 190)
            bass.update(step="G", octave=4)
            bass["bbox"] = [
                (xs[0] - 11) / width, (190 - 8) / height,
                (xs[0] + 11) / width, (190 + 8) / height,
            ]
            events.append(bass)
            candidates.append(candidate(24, xs[0], 190, 24, width=22.0))
            rows.append(raw(
                lower_cls, xs[0] - 11, 182, xs[0] + 11, 198,
                voice_slot="2", stem_dir="down",
            ))
            for group_index, group in enumerate(range(0, 24, 3)):
                left = xs[group] - 5
                right = xs[group + 2] + 5
                center = int(round((xs[group] + xs[group + 2]) / 2))
                rows.append(raw("beam", left - 4, 32, right + 4, 66, conf=0.20))
                for bar_index, y0 in enumerate((36, 47, 58)):
                    if omit_bar_group == group_index and bar_index == 1:
                        continue
                    for y in range(y0, y0 + 3):
                        for x in range(left, right + 1):
                            dark.add((x, y))
                if group_index != blank_group:
                    for y in range(0, 8):
                        for x in range(center - 4, center + 5):
                            dark.add((x, y))
                if seed_raw_label and group_index == 0:
                    rows.append(raw(
                        "tupletNum", center - 10, -1, center + 10, 8, conf=0.20,
                    ))
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "p013-s02-single-note-top-ink.png"
                path.write_bytes(gray_png(int(width), int(height), dark))
                return producer.project_semantics(
                    line(events), rows, candidates,
                    width=width, height=height, image_path=path,
                    inherited_attributes={"time": {"beats": 2, "beat_type": 4}},
                )

        recovered = run()
        measure = recovered["measures"][0]
        self.assertIn(producer.REPEATED_SINGLE_TRIPLET_WARNING, measure["warnings"])
        by_id = {item["id"]: item for item in measure["events"]}
        for index, x in enumerate(xs):
            item = by_id[f"n{index + 1:03d}"]
            self.assertEqual(
                (item["type"], item["duration"], item["voice"], item["tuplet"], item["grace"]),
                ("32nd", "1/12", "1", {"actual": 3, "normal": 2, "bracket": False}, False),
            )
            self.assertEqual(item["onset"], producer._rational(producer.Fraction(index, 12)))
        lower = by_id["n025"]
        self.assertEqual(
            (lower["type"], lower["duration"], lower["voice"], lower["onset"]),
            ("half", "2", "2", "0"),
        )
        reasons = [
            item["reason"] for item in recovered["uncertainties"]
            if str(item.get("id", "")).startswith("sem-missing-")
        ]
        self.assertEqual(len(reasons), 3)
        self.assertTrue(all("directly measured dark top-clipped label ink" in text for text in reasons))

        for label, kwargs in {
            "blank_one_label_position": {"blank_group": 4},
            "no_low_confidence_clipped_raw_seed": {"seed_raw_label": False},
            "missing_one_of_three_bars": {"omit_bar_group": 2},
            "lower_clock_only_one_quarter": {"lower_cls": "note_quarter"},
        }.items():
            with self.subTest(label=label):
                rejected = run(**kwargs)
                rejected_measure = rejected["measures"][0]
                self.assertNotIn(producer.REPEATED_SINGLE_TRIPLET_WARNING, rejected_measure["warnings"])
                rejected_by_id = {item["id"]: item for item in rejected_measure["events"]}
                for index in missing:
                    item = rejected_by_id[f"n{index + 1:03d}"]
                    self.assertIsNone(item["type"])
                    self.assertIsNone(item["duration"])
                    self.assertEqual(item["voice"], "unassigned")
                    self.assertIsNone(item["onset"])
                self.assertFalse(any(
                    "directly measured dark top-clipped label ink" in item["reason"]
                    for item in rejected["uncertainties"]
                ))

    def test_explicit_acciaccatura_needs_one_attached_flag_in_single_flag_band(self):
        grace_row = raw(
            "note_32nd", 1684.9, 140.0, 1699.9, 151.2,
            conf=0.819, voice_slot="2", stem_dir="down", grace="acc",
        )
        flag = raw("flag", 1684.2, 158.2, 1697.1, 180.6, conf=0.901)
        self.assertTrue(producer._explicit_grace_has_one_attached_flag(
            [grace_row, flag], grace_row,
        ))
        for label, rows, row in [
            ("no_flag", [grace_row], grace_row),
            ("two_flags", [grace_row, flag, raw("flag", 1684.2, 159.0, 1697.0, 180.0, conf=0.9)], grace_row),
            ("double_flag_height_band", [grace_row, raw("flag", 1684.2, 158.2, 1697.1, 195.0, conf=0.901)], grace_row),
            ("beam_intersects_glyph", [grace_row, flag, raw("beam", 1650, 148, 1710, 160, conf=0.9)], grace_row),
            ("low_confidence_flag", [grace_row, raw("flag", 1684.2, 158.2, 1697.1, 180.6, conf=0.4)], grace_row),
            ("not_marked_grace", [grace_row, flag], raw(
                "note_32nd", 1684.9, 140.0, 1699.9, 151.2,
                conf=0.819, voice_slot="2", stem_dir="down",
            )),
        ]:
            with self.subTest(label=label):
                self.assertFalse(producer._explicit_grace_has_one_attached_flag(rows, row))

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
            self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2, "bracket": False})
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
            self.assertEqual(u_by_id["n001"]["tie"], {"start": True, "stop": False, "direction": "below"})
            self.assertEqual(u_by_id["n002"]["tie"], {"start": False, "stop": True, "direction": "below"})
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
            self.assertEqual(arch_by_id["n003"]["tie"], {"start": True, "stop": False, "direction": "below"})
            self.assertEqual(arch_by_id["n004"]["tie"], {"start": False, "stop": True, "direction": "below"})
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

    def test_shared_notehead_plain_down_stem_ignores_detached_dynamic_glyph_below_tip(self):
        width, height = 1000, 160

        def run(
            *, dynamic_cls="dynam_f", dynamic_box=(104, 110, 118, 126),
            glyph_ink=True, stray_ink=False,
        ):
            rows = [
                raw("meterSig_2_4", 10, 10, 30, 90),
                raw("measure", 0, 20, 1000, 95),
            ]
            events, candidates = [], []
            for index in range(8):
                x = 100 + 120 * index
                item = event(f"n{index + 1:03d}", x, 40)
                item["bbox"] = [
                    (x - 10) / width, 32 / height, (x + 10) / width, 48 / height,
                ]
                events.append(item)
                candidates.append(candidate(index, x, 40, index))
                rows.append(raw(
                    "note_16th", x - 10, 32, x + 10, 48, voice_slot="1",
                    stem_dir="both" if index == 0 else "up",
                ))
            if dynamic_cls is not None:
                bx0, by0, bx1, by1 = dynamic_box
                rows.append(raw(dynamic_cls, bx0, by0, bx1, by1, conf=0.151))
            dark = {(x, y) for y in range(32, 48) for x in range(90, 110)}
            for y in range(44, 101):
                dark.update({(94, y), (95, y)})
            if glyph_ink:
                # Dynamic letter ink at y=112..117, x=104..107 lies in the
                # 18-row below-tip visibility window (x 83..107) but inside
                # the detached dynamic box [104,110,118,126].
                for y in range(112, 118):
                    for x in range(104, 108):
                        dark.add((x, y))
            if stray_ink:
                dark.add((92, 112))
            with tempfile.TemporaryDirectory() as tmp:
                image_path = Path(tmp) / "shared-head-dynamic.png"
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
            "no_dynamic_box_step0": {"dynamic_cls": None},
            "dynamic_box_touches_stem_column": {"dynamic_box": (96, 110, 118, 126)},
            "dynamic_box_starts_at_or_above_tip": {"dynamic_box": (104, 100, 118, 126)},
            "box_class_is_not_dynamic": {"dynamic_cls": "note_16th"},
            "box_class_is_beam": {"dynamic_cls": "beam"},
            "stray_ink_outside_dynamic_box": {"stray_ink": True},
        }.items():
            with self.subTest(label=label):
                rejected = run(**kwargs)
                rejected_events = rejected["measures"][0]["events"]
                self.assertFalse(
                    producer.SHARED_NOTEHEAD_UNFLAGGED_DOWN_STEM_VOICE2_WARNING
                    in rejected["measures"][0]["warnings"],
                )
                self.assertEqual(len(rejected_events), 8)
                self.assertFalse(any(
                    item["voice"] == "2" and item["type"] == "quarter"
                    for item in rejected_events
                ))

    def test_shared_notehead_low_confidence_eighth_two_bar_proof_corrects_16th_and_adds_lower_quarter(self):
        width, height = 1000, 200

        def run(
            *, bars=2, note_cls="note_eighth", note_conf=0.482,
            stem_dir="both", beam_conf=0.99, draw_down=True, draw_up=True,
        ):
            rows = [
                raw("meterSig_2_4", 10, 10, 30, 90),
                raw("measure", 0, 20, 1000, 150),
            ]
            events, candidates = [], []
            # The shared target is low on the staff; the other seven 16ths are
            # ordinary upper notes.  Their durations are not changed.
            for index in range(8):
                x = 100 if index == 0 else 220 + 120 * (index - 1)
                cy = 108 if index == 0 else 40
                item = event(f"n{index + 1:03d}", x, cy)
                item["bbox"] = [
                    (x - 10) / width, (cy - 8) / height,
                    (x + 10) / width, (cy + 8) / height,
                ]
                if index == 0:
                    item["confidence"] = note_conf
                events.append(item)
                candidates.append(candidate(index, x, cy, index))
                rows.append(raw(
                    note_cls if index == 0 else "note_16th",
                    x - 10, cy - 8, x + 10, cy + 8,
                    conf=note_conf if index == 0 else 0.99,
                    voice_slot="1",
                    stem_dir=stem_dir if index == 0 else "up",
                ))
            dark = {
                (x, y) for y in range(100, 116) for x in range(90, 110)
            }
            if draw_up:
                dark.update((x, y) for y in range(15, 112) for x in (106, 107, 108, 109))
            for index in range(bars):
                for y in range(17 + 12 * index, 17 + 12 * index + 10):
                    for x in range(80, 220):
                        dark.add((x, y))
            if draw_down:
                dark.update((x, y) for x in (94, 95) for y in range(110, 156))
            if draw_up:
                rows.append(raw("beam", 80, 15, 220, 52, conf=beam_conf))
            # Append the beam after notes; helper scans all raw rows freely.
            with tempfile.TemporaryDirectory() as tmp:
                image = Path(tmp) / "low-confidence-shared-eighth.png"
                image.write_bytes(gray_png(width, height, dark))
                mapped = producer._beam_layer_note_types(
                    rows, width, height, image,
                )
                result = producer.project_semantics(
                    line(events), rows, candidates,
                    width=float(width), height=float(height), image_path=image,
                )
            return mapped, rows[2], result

        mapped, target, result = run()
        self.assertEqual(mapped, {id(target): "16th"})
        self.assertEqual((target["cls"], target["conf"]), ("note_eighth", 0.482))
        measure = result["measures"][0]
        self.assertEqual(
            [e["id"] for e in measure["events"]],
            [f"n{i:03d}" for i in range(1, 10)],
        )
        self.assertEqual(
            [(e["type"], e["duration"], e["voice"], e["onset"]) for e in measure["events"][:8]],
            [("16th", "1/4", "1", onset) for onset in
             ["0", "1/4", "1/2", "3/4", "1", "5/4", "3/2", "7/4"]],
        )
        lower = measure["events"][-1]
        self.assertEqual(
            (lower["id"], lower["step"], lower["octave"], lower["type"],
             lower["duration"], lower["voice"], lower["onset"], lower["grace"]),
            ("n009", "E", 4, "quarter", "1", "2", "0", False),
        )
        self.assertEqual(lower["bbox"], measure["events"][0]["bbox"])
        self.assertEqual(lower["confidence"], 0.482)
        self.assertIn(
            producer.DURATION_BEAM_SIXTEENTH_FROM_EIGHTH_WARNING,
            measure["warnings"],
        )
        self.assertIn(
            producer.SHARED_NOTEHEAD_UNFLAGGED_DOWN_STEM_VOICE2_WARNING,
            measure["warnings"],
        )
        for label, kwargs in {
            "one_bar": {"bars": 1},
            "missing_downward_stem_proof": {"draw_down": False},
            "missing_upward_stem_proof": {"draw_up": False},
            "low_confidence_raw_beam": {"beam_conf": 0.2},
            "raw_stem_not_both": {"stem_dir": "up"},
            "ordinary_raw_16th_not_this_correction": {"note_cls": "note_16th"},
        }.items():
            with self.subTest(label=label):
                rejected_map, rejected_target, rejected = run(**kwargs)
                self.assertEqual(rejected_map, {})
                self.assertEqual(rejected_target["cls"], kwargs.get("note_cls", "note_eighth"))
                rejected_events = rejected["measures"][0]["events"]
                self.assertFalse(any(e["voice"] == "2" for e in rejected_events))
                self.assertNotIn(
                    producer.DURATION_BEAM_SIXTEENTH_FROM_EIGHTH_WARNING,
                    rejected["measures"][0]["warnings"],
                )

    def test_shared_notehead_eighth_down_stem_crossing_staff_adds_only_lower_quarter(self):
        width, height = 1000, 140

        def run(*, stem_dir="both", staff_rule=True, wide_blob=False,
                note_count=4, target_cls="note_eighth", image=True):
            rows = [
                raw("meterSig_2_4", 10, 10, 30, 90),
                raw("measure", 0, 20, 1000, 120),
            ]
            events, candidates = [], []
            for index in range(note_count):
                x = 100 + 150 * index
                item = event(f"n{index + 1:03d}", x, 40)
                item["bbox"] = [
                    (x - 10) / width, 32 / height, (x + 10) / width, 48 / height,
                ]
                events.append(item)
                candidates.append(candidate(index, x, 40, index))
                rows.append(raw(
                    target_cls if index == 0 else "note_eighth",
                    x - 10, 32, x + 10, 48, voice_slot="1",
                    stem_dir=stem_dir if index == 0 else "up",
                ))
            dark = {(x, y) for y in range(32, 49) for x in range(90, 111)}
            dark.update({(94, y) for y in range(44, 101)})
            dark.update({(95, y) for y in range(44, 101)})
            if staff_rule:
                for y in range(80, 85):
                    dark.update((x, y) for x in range(width))
            if wide_blob:
                for y in range(80, 85):
                    dark.update((x, y) for x in range(50, 111))
            with tempfile.TemporaryDirectory() as tmp:
                image_path = Path(tmp) / "shared-eighth.png" if image else None
                if image_path is not None:
                    image_path.write_bytes(gray_png(width, height, dark))
                return producer.project_semantics(
                    line(events), rows, candidates,
                    width=float(width), height=float(height), image_path=image_path,
                )

        result = run()
        measure = result["measures"][0]
        self.assertEqual(
            [e["id"] for e in measure["events"]],
            ["n001", "n002", "n003", "n004", "n005"],
        )
        self.assertEqual(
            [(e["type"], e["duration"], e["voice"], e["onset"]) for e in measure["events"][:4]],
            [("eighth", "1/2", "1", onset) for onset in ["0", "1/2", "1", "3/2"]],
        )
        lower = measure["events"][-1]
        self.assertEqual(
            (lower["step"], lower["octave"], lower["type"], lower["duration"],
             lower["voice"], lower["onset"], lower["dots"], lower["grace"]),
            ("E", 4, "quarter", "1", "2", "0", 0, False),
        )
        self.assertEqual(lower["bbox"], measure["events"][0]["bbox"])
        self.assertEqual(lower["confidence"], measure["events"][0]["confidence"])
        self.assertIn(
            producer.SHARED_NOTEHEAD_UNFLAGGED_DOWN_STEM_VOICE2_WARNING,
            measure["warnings"],
        )
        for label, kwargs in {
            "raw_stem_not_both": {"stem_dir": "up"},
            "wide_blob_not_full_width_rule": {"staff_rule": False, "wide_blob": True},
            "no_image": {"image": False},
            "incomplete_upper_clock": {"note_count": 3},
            "missing_raw_eighth_type": {"target_cls": "note_16th"},
        }.items():
            with self.subTest(label=label):
                rejected = run(**kwargs)
                rejected_measure = rejected["measures"][0]
                self.assertNotIn(
                    producer.SHARED_NOTEHEAD_UNFLAGGED_DOWN_STEM_VOICE2_WARNING,
                    rejected_measure["warnings"],
                )
                self.assertFalse(any(
                    e["voice"] == "2" for e in rejected_measure["events"]
                ))

    def test_shared_notehead_beamed_triplet_plain_down_stem_adds_only_lower_quarter(self):
        width = 1200

        def run(
            *, raw_stem="<na>", raw_type="note_32nd", raw_voice="1",
            draw_down=True, draw_up=True, flag=False, short_downstem=False,
            ink_below=False, height=160, target_not_lowest=False,
            final_clock_short=False, target_tie=False, only_two_onset_zero=False,
            beam_conf=0.8, pixel_verified_beam=False, pass_measure_box=False,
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
            if pixel_verified_beam:
                for y0 in (10, 16, 22):
                    for y in range(y0, y0 + 3):
                        dark.update((x, y) for x in range(90, 221))
            with tempfile.TemporaryDirectory() as tmp:
                image_path = Path(tmp) / "triplet-shared-head.png"
                image_path.write_bytes(gray_png(width, height, dark))
                measure = {"events": events, "warnings": []}
                before = copy.deepcopy(events)
                call_args = (
                    [measure], raw_rows,
                    {"n003": raw_rows[0]},
                    image_path,
                )
                if pass_measure_box:
                    changed = (
                        producer._project_shared_notehead_beamed_triplet_lower_voice_events(
                            *call_args,
                            measure_boxes=[[0.0, 0.0, float(width), float(height)]],
                        )
                    )
                else:
                    changed = (
                        producer._project_shared_notehead_beamed_triplet_lower_voice_events(
                            *call_args,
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
        changed_pixel, measure_pixel, _ = run(
            beam_conf=0.49, pixel_verified_beam=True, pass_measure_box=True,
        )
        self.assertEqual(changed_pixel, {0})
        self.assertEqual(len(measure_pixel["events"]), 27)
        rejected_pixel, measure_without_ink, before_without_ink = run(
            beam_conf=0.49, pass_measure_box=True,
        )
        self.assertEqual(rejected_pixel, set())
        self.assertEqual(measure_without_ink["events"], before_without_ink)

    def test_unflagged_down_stem_pixel_helper_rejects_short_or_filled_wide_marks(self):
        width, height = 200, 160
        note_box = [60.0, 52.0, 82.0, 68.0]

        def pixels(*, stem_end=120, flag=False, ink_below=False, hollow=False,
                   staff_rule=False, wide_blob=False):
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
            if staff_rule:
                for y in range(80, 85):
                    dark.update((x, y) for x in range(width))
            if wide_blob:
                for y in range(80, 85):
                    dark.update((x, y) for x in range(50, 111))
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
        crossing_rule = producer._unflagged_downward_stem_evidence(
            note_box, pixels(staff_rule=True), width, height,
        )
        self.assertIsNotNone(crossing_rule)
        self.assertEqual(crossing_rule["ignored_full_width_rule_rows"], 5)
        self.assertLessEqual(crossing_rule["stem_body_max_width_px"], 6)
        for label, kwargs in {
            "short": {"stem_end": 96},
            "flag": {"flag": True},
            "ink_below": {"ink_below": True},
            "hollow_head": {"hollow": True},
            "wide_blob_not_full_width_rule": {"wide_blob": True},
        }.items():
            with self.subTest(label=label):
                self.assertIsNone(producer._unflagged_downward_stem_evidence(
                    note_box, pixels(**kwargs), width, height,
                ))
        self.assertIsNone(producer._unflagged_downward_stem_evidence(
            note_box, pixels(), width + 1, height,
        ))

    def test_shared_notehead_cropped_down_stem_adds_lower_half_from_complete_clock(self):
        width, height = 1000, 180

        def run(
            *, stem_dir="both", raw_voice="1", note_cls="note_32nd",
            raw_conf=0.80, note_count=8, draw_down=True, down_to_bottom=True,
            wide_ink=False, hollow=False, draw_up=True, beam=True,
            existing_voice2=False, target_slur=False, target_type="16th",
        ):
            rows = [
                raw("measure", 0, 20, 1000, 170),
                raw(note_cls, 82, 100, 104, 116, conf=raw_conf,
                    stem_dir=stem_dir, voice_slot=raw_voice),
            ]
            if beam:
                rows.append(raw("beam", 90, 20, 300, 30, conf=0.99))
            events = []
            for index in range(note_count):
                x = 92 + 100 * index
                item = event(f"n{index + 1:03d}", x, 108)
                item.update(
                    type="16th", duration="1/4", voice="1",
                    onset=producer._rational(producer.Fraction(index, 4)),
                )
                if index == 0:
                    item["type"] = target_type
                    if target_slur:
                        item["slur"] = {"start": True, "stop": False, "kind": "legato", "direction": "above"}
                events.append(item)
            if existing_voice2:
                events.append({
                    **copy.deepcopy(events[-1]),
                    "id": "n009", "voice": "2", "onset": "0", "duration": "2",
                    "type": "half",
                })
            dark = {
                (x, y)
                for y in range(100, 116)
                for x in range(82, 104)
                if not hollow or y in (100, 101, 114, 115) or x in (82, 83, 102, 103)
            }
            if draw_up:
                dark.update((x, y) for x in (102, 103) for y in range(20, 115))
            if beam:
                dark.update((x, y) for x in range(90, 301) for y in range(20, 31))
            if draw_down:
                end = height - 1 if down_to_bottom else 160
                dark.update((x, y) for x in (86, 87) for y in range(114, end + 1))
            if wide_ink:
                dark.update((x, y) for x in range(88, 98) for y in range(155, 170))
            with tempfile.TemporaryDirectory() as tmp:
                image_path = Path(tmp) / "cropped-shared-head.png"
                image_path.write_bytes(gray_png(width, height, dark))
                measure = {"events": events, "warnings": []}
                before = copy.deepcopy(events)
                changed = producer._project_shared_notehead_cropped_down_stem_lower_voice_events(
                    [measure], rows, {"n001": rows[1]}, image_path,
                )
                return changed, measure, before

        changed, measure, before = run()
        events = measure["events"]
        self.assertEqual(changed, {0})
        self.assertEqual(len(events), 9)
        self.assertEqual(events[:8], before)
        lower = events[-1]
        self.assertEqual(lower["id"], "n009")
        self.assertEqual(
            (lower["kind"], lower["step"], lower["alter"], lower["octave"],
             lower["type"], lower["duration"], lower["voice"], lower["onset"],
             lower["dots"], lower["grace"], lower["tie"], lower["slur"],
             lower["tuplet"]),
            ("note", "E", 0, 4, "half", "2", "2", "0",
             0, False, None, None, None),
        )
        self.assertEqual(lower["bbox"], events[0]["bbox"])
        self.assertEqual(lower["confidence"], events[0]["confidence"])

        for label, kwargs in {
            "raw_stem_not_both": {"stem_dir": "up"},
            "raw_voice_2": {"raw_voice": "2"},
            "raw_eighth_mismatch": {"note_cls": "note_eighth"},
            "low_confidence_raw_note": {"raw_conf": 0.49},
            "upper_clock_not_complete_two_quarters": {"note_count": 7},
            "missing_downward_stem": {"draw_down": False},
            "downward_stem_stops_above_crop": {"down_to_bottom": False},
            "wide_ink_on_downward_stem": {"wide_ink": True},
            "hollow_notehead": {"hollow": True},
            "missing_upward_stem": {"draw_up": False},
            "missing_confident_raw_beam": {"beam": False},
            "existing_voice2_event": {"existing_voice2": True},
            "existing_target_slur": {"target_slur": True},
            "target_not_sixteenth": {"target_type": "32nd"},
        }.items():
            with self.subTest(label=label):
                rejected_changed, rejected_measure, rejected_before = run(**kwargs)
                self.assertEqual(rejected_changed, set())
                self.assertEqual(rejected_measure["events"], rejected_before)

    def test_mixed_measure_three_clipped_labels_recover_interior_chord_triplet_group(self):
        width, height = 1000.0, 200.0
        rows = [raw("measure", 0, 30, 1000, 180)]
        entries, dark = [], set()
        missing = {1, 7}
        number = 0
        xs = [100 + 40 * column for column in range(12)]
        for column, x in enumerate(xs):
            for member, (y, step) in enumerate(((44, "C"), (72, "G"))):
                number += 1
                item = event(f"n{number:03d}", x, y)
                item.update(step=step, octave=6 if step == "C" else 5)
                cand = candidate(number - 1, x, y, column)
                if column in missing and member == 1:
                    item.update(voice="unassigned")
                    cand.update(source="hi", flags=["highres_only"])
                else:
                    item.update(type="32nd", duration="1/8", voice="1")
                    rows.append(raw(
                        "note_32nd", x - 10, y - 8, x + 10, y + 8,
                        voice_slot="1",
                    ))
                entries.append((x, y, number, item, cand))
        for x, cls, raw_type, duration in (
            (610, "note_32nd", "32nd", "1/8"),
            (670, "note_32nd", "32nd", "1/8"),
            (730, "note_16th", "16th", "1/4"),
            (790, "note_16th", "16th", "1/4"),
            (850, "note_16th", "16th", "1/4"),
        ):
            number += 1
            item = event(f"n{number:03d}", x, 100)
            item.update(step="D", octave=6, type=raw_type, duration=duration, voice="1")
            cand = candidate(number - 1, x, 100, 20 + number)
            rows.append(raw(cls, x - 10, 92, x + 10, 108, voice_slot="1"))
            entries.append((x, 100, number, item, cand))
        for beam_index in range(4):
            left = xs[beam_index * 3] - 5
            right = xs[beam_index * 3 + 2] + 5
            rows.append(raw("beam", left, 99, right, 127, conf=0.20))
            center = (left + right) / 2
            if beam_index != 2:
                rows.append(raw("tupletNum", center - 6, -2, center + 6, 8, conf=0.10))
                for y in range(2, 8):
                    for x in range(int(center - 4), int(center + 4)):
                        dark.add((x, y))
            for y in range(99, 101):
                for x in range(int(width)):
                    dark.add((x, y))
            for y0, y1 in ((104, 108), (112, 116), (120, 124)):
                for y in range(y0, y1 + 1):
                    for x in range(int(left), int(right) + 1):
                        dark.add((x, y))
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "mixed-partial-triplets.png"
            path.write_bytes(gray_png(int(width), int(height), dark))
            reconciled = producer._reconcile_partial_chord_triplets_with_remaining_clock(
                [entries], rows, [[0, 30, 1000, 180]], width, height, path, [],
            )
        self.assertEqual(reconciled, {0})
        for entry in entries[:24]:
            item = entry[3]
            self.assertEqual((item["type"], item["duration"], item["voice"]), ("32nd", "1/12", "1"))
            self.assertEqual(item["tuplet"], {"actual": 3, "normal": 2})
        ordered = producer._assign_measure_onsets(entries, height)
        by_id = {item["id"]: item for item in ordered}
        self.assertEqual(by_id["n004"]["onset"], "1/12")
        self.assertEqual(by_id["n016"]["onset"], "7/12")
        self.assertEqual(by_id["n025"]["onset"], "1")
        self.assertEqual(by_id["n026"]["onset"], "9/8")
        self.assertEqual(by_id["n027"]["onset"], "5/4")
        self.assertEqual(by_id["n029"]["onset"], "7/4")

    def test_shared_down_stem_chord_and_other_beams_reconcile_rhythm_voice(self):
        width, height = 1000.0, 220.0
        notes = [
            ("n001", "E", 5, [160, 60, 180, 76], 0, "note_16th", "<na>", "1", 0.51),
            ("n002", "D", 5, [142, 68, 162, 84], 0, "note_16th", "<na>", "1", 0.47),
            ("n003", "A", 4, [160, 90, 180, 107], 0, "note_16th", "<na>", "1", 0.53),
            ("n004", "D", 4, [152, 118, 173, 138], 1, None, None, None, None),
            ("n005", "E", 5, [260, 60, 280, 76], 2, "note_16th", "down", "2", 0.82),
            ("n006", "E", 5, [310, 60, 330, 76], 3, "note_16th", "down", "2", 0.88),
            ("n007", "E", 5, [360, 60, 380, 76], 4, "note_eighth", "down", "2", 0.78),
            ("n008", "E", 5, [460, 60, 480, 76], 5, "note_eighth", "down", "2", 0.74),
        ]

        def build(*, inner_beam=True, beams=True, missing_ink=True,
                  chord_probability=0.51, second_missing_raw=False,
                  stem_n006=True, voice_conflict=False):
            dark: set[tuple[int, int]] = set()
            for eid, step, octave, box, group, cls, stem, voice, probability in notes:
                if eid == "n004" and not missing_ink:
                    continue
                for y in range(box[1], box[3] + 1):
                    for x in range(box[0], box[2] + 1):
                        dark.add((x, y))
            for x in (159, 160, 161):
                for y in range(60, 181):
                    dark.add((x, y))
            for stem_cols in ((260, 261, 262), (310, 311, 312), (360, 361, 362), (460, 461, 462)):
                if not stem_n006 and stem_cols[0] == 310:
                    continue
                for x in stem_cols:
                    for y in range(60, 181):
                        dark.add((x, y))
            if beams:
                for y in range(174, 182):
                    for x in range(155, 321):
                        dark.add((x, y))
                if inner_beam:
                    for y in range(160, 168):
                        for x in range(260, 321):
                            dark.add((x, y))
                for y in range(174, 182):
                    for x in range(355, 481):
                        dark.add((x, y))
            rows = [raw("measure", 0, 30, 990, 205)]
            if beams:
                rows.append(raw("beam", 155, 160, 320, 182, conf=0.99))
                rows.append(raw("beam", 355, 168, 480, 182, conf=0.99))
            events, candidates = [], []
            for index, (eid, step, octave, box, group, cls, stem, voice, probability) in enumerate(notes):
                cx, cy = (box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0
                item = event(eid, cx, cy)
                item["bbox"] = [box[0] / width, box[1] / height, box[2] / width, box[3] / height]
                item.update(step=step, octave=octave, confidence=0.0 if cls is None else 0.95)
                cand = candidate(index, cx, cy, group)
                cand.update(pitch=f"{step}{octave}", bbox=box)
                if cls is None:
                    item["voice"] = "unassigned"
                    cand.update(
                        source="morph", det_conf=None, review=True,
                        flags=["low_conf", "morph_only"],
                    )
                else:
                    if not (second_missing_raw and eid == "n002"):
                        row = raw(cls, *box, conf=0.95, voice_slot=voice, stem_dir=stem)
                        row["attr_p"] = {
                            "voice_slot": (
                                probability if eid != "n001" else chord_probability
                            )
                        }
                        if voice_conflict and eid == "n007":
                            row["attrs"]["voice_slot"] = "1"
                            row["attr_p"]["voice_slot"] = 0.8
                        rows.append(row)
                events.append(item)
                candidates.append(cand)
            return rows, events, candidates, dark

        def run(**kwargs):
            rows, events, candidates, dark = build(**kwargs)
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "shared-down-stem.png"
                path.write_bytes(gray_png(int(width), int(height), dark))
                base = line(events)
                base["uncertainties"] = [{
                    "id": "u004", "measure": 0, "event_id": "n004",
                    "bbox": [box / width for box in (152, 118, 173, 138)],
                    "reason": "v12 review flag: low_conf,morph_only",
                    "kind": "ambiguous",
                }]
                return producer.project_semantics(
                    base, rows, candidates,
                    width=width, height=height, image_path=path,
                )

        result = run()
        self.assertEqual(result["time"], {"beats": 2, "beat_type": 4})
        first = result["measures"][0]
        self.assertEqual(
            [e["id"] for e in first["events"]],
            ["n001", "n002", "n003", "n004", "n005", "n006", "n007", "n008"],
        )
        self.assertTrue(all(
            e["voice"] == "1" and e["dots"] == 0 and e["grace"] is False
            and e["tuplet"] is None and e["onset"] is not None
            for e in first["events"]
        ))
        self.assertEqual(
            [(e["type"], e["duration"], e["onset"]) for e in first["events"]],
            [
                ("eighth", "1/2", "0"), ("eighth", "1/2", "0"),
                ("eighth", "1/2", "0"), ("eighth", "1/2", "0"),
                ("16th", "1/4", "1/2"), ("16th", "1/4", "3/4"),
                ("eighth", "1/2", "1"), ("eighth", "1/2", "3/2"),
            ],
        )
        self.assertEqual(first["events"][3]["confidence"], 0.0)
        self.assertEqual(first["events"][3]["step"], "D")
        self.assertEqual(first["events"][3]["octave"], 4)
        self.assertIn(producer.SHARED_DOWN_STEM_BEAMED_CHORD_WARNING, first["warnings"])
        self.assertTrue(any(
            u["event_id"] == "n004"
            and "shares its continuous downward stem with raw-backed chord members" in u["reason"]
            and "eighth type, voice 1 and 1/2 duration" in u["reason"]
            for u in result["uncertainties"]
        ))
        self.assertTrue(any(u["id"] == "u004" for u in result["uncertainties"]))

        for label, kwargs in {
            "missing chord ink": {"missing_ink": False},
            "no inner beam": {"inner_beam": False},
            "no beams": {"beams": False},
            "high confidence conflicting chord voice": {"chord_probability": 0.7},
            "second raw-missing event": {"second_missing_raw": True},
            "single stem disconnected": {"stem_n006": False},
            "conflicting concrete voice": {"voice_conflict": True},
        }.items():
            with self.subTest(label=label):
                rejected = run(**kwargs)
                events = rejected["measures"][0]["events"]
                by_id = {e["id"]: e for e in events}
                self.assertNotIn(
                    producer.SHARED_DOWN_STEM_BEAMED_CHORD_WARNING,
                    rejected["measures"][0]["warnings"],
                )
                self.assertIsNone(by_id["n004"]["type"])
                self.assertEqual(by_id["n004"]["voice"], "unassigned")
                self.assertEqual(by_id["n001"]["voice"], "1")
                self.assertEqual(by_id["n001"]["type"], "16th")
                self.assertTrue(all(e["onset"] is None for e in events))


    def test_down_stem_upper_voice_rejoins_only_against_complete_lower_half(self):
        """Rejoin low-confidence down-stem upper notes over one complete low half.

        This mirrors p005-s02 m5: a sequential upper line is printed with all
        stems down, one separate low half note fills the complete lower clock,
        and two short upper notes carry raw voice-2 labels below 0.65 while
        sharing their beam with a voice-1 note.  Only a fully complete set of
        structural gates may change voice 1, and no rhythm or raw row changes.
        """
        notes = [
            ("n027", 100, 28, "note_eighth", "1", 0.88, "5", 0, "down"),
            ("n028", 100, 88, "note_half", "2", 0.97, "-8", 0, "down"),
            ("n029", 200, 28, "note_eighth", "1", 0.67, "6", 1, "down"),
            ("n032", 300, 28, "note_eighth", "1", 0.57, "2", 2, "down"),
            ("n030", 400, 28, "note_16th", "2", 0.56, "6", 3, "down"),
            ("n031", 500, 28, "note_16th", "2", 0.60, "5", 4, "down"),
        ]
        durations = {
            "note_half": "2", "note_eighth": "1/2", "note_16th": "1/4",
            "note_quarter": "1",
        }

        def fixture(**mutations):
            rows = []
            entries = []
            by_id = {}
            beams = [] if mutations.get("no_beams") else [
                raw("beam", 90, 52, 210, 62, conf=0.99),
                raw("beam", 290, 52, 510, 62, conf=0.99),
            ]
            rows.extend(beams)
            for index, (eid, x, y, cls, voice, probability, staff, group, stem) in enumerate(notes):
                cls = mutations.get("extra_duration_cls" if eid == "n032" else "", cls)
                if eid == "n028":
                    cls = mutations.get("low_cls", cls)
                    staff = mutations.get("low_staff", staff)
                    voice = mutations.get("low_voice", voice)
                    probability = mutations.get("low_probability", probability)
                if eid == "n030":
                    probability = mutations.get("high_upper_probability", probability)
                    stem = mutations.get("upper_stem", stem)
                if eid == "n032":
                    voice = mutations.get("d5_voice", voice)
                    probability = mutations.get("d5_probability", probability)
                    group = mutations.get("duplicate_group", group)
                row = raw(
                    cls, x - 10, y - 8, x + 10, y + 8, conf=0.99,
                    voice_slot=voice, stem_dir=stem, staff_position=staff,
                )
                row["attr_p"] = {"voice_slot": probability}
                rows.append(row)
                by_id[eid] = row
                ev = event(eid, x, y)
                ev.update(
                    type=cls.removeprefix("note_"), duration=durations[cls],
                    voice=voice, staff=1,
                )
                entries.append((x, y, index, ev, candidate(index, x, y, group)))
            return entries, rows, by_id

        entries, rows, by_id = fixture()
        changed = producer._reconcile_down_stem_upper_voice_over_complete_lower_half(
            [entries], rows, by_id,
        )
        self.assertEqual(changed, {0})
        ordered = producer._assign_measure_onsets(entries, 100.0)
        by_event = {e["id"]: e for e in ordered}
        self.assertEqual(by_event["n028"]["voice"], "2")
        self.assertEqual(by_event["n028"]["onset"], "0")
        self.assertEqual(
            [(by_event[eid]["voice"], by_event[eid]["type"],
              by_event[eid]["duration"], by_event[eid]["onset"])
             for eid in ("n027", "n029", "n032", "n030", "n031")],
            [
                ("1", "eighth", "1/2", "0"),
                ("1", "eighth", "1/2", "1/2"),
                ("1", "eighth", "1/2", "1"),
                ("1", "16th", "1/4", "3/2"),
                ("1", "16th", "1/4", "7/4"),
            ],
        )

        for label, mutations in {
            "no beams": {"no_beams": True},
            "high-confidence raw voice 2": {"high_upper_probability": 0.93},
            "low note is quarter": {"low_cls": "note_quarter"},
            "low note not below staff": {"low_staff": "0"},
            "low note not concrete voice 2": {"low_voice": "1", "low_probability": 0.6},
            "upper note has upward stem": {"upper_stem": "up"},
            "duplicate upper group": {"duplicate_group": 3},
            "upper duration sum not two": {"extra_duration_cls": "note_quarter"},
            "voice-2 beam has no voice-1 anchor": {
                "d5_voice": "2", "d5_probability": 0.7,
            },
        }.items():
            with self.subTest(label=label):
                entries, rows, by_id = fixture(**mutations)
                before = {e[3]["id"]: e[3]["voice"] for e in entries}
                rejected = producer._reconcile_down_stem_upper_voice_over_complete_lower_half(
                    [entries], rows, by_id,
                )
                self.assertEqual(rejected, set())
                by_event = {e[3]["id"]: e[3] for e in entries}
                self.assertEqual(
                    {eid: e["voice"] for eid, e in by_event.items()}, before,
                )


    def test_low_confidence_upper_quarter_chord_rejoins_over_lower_quarters(self):
        """Rejoin only the mixed-voice upper quarter/chord over two low A3s.

        This mirrors p006-s01 m1: one upper quarter then an upper three-note
        quarter chord, with a separate lower A3 quarter in each same-onset
        column.  The raw upper labels mix voice 1 and voice 2 below 0.9 while
        the two low A3s are confident voice 2.  Only the structural gates may
        change the four upper labels to voice 1; the two lower labels and all
        raw/duration/type facts stay untouched.
        """
        notes = [
            ("n001", 100, 22, "A5", "1", "2", 0.62, "6", "down", 0),
            ("n002", 100, 88, "A3", "2", "2", 0.98, "-8", "down", 0),
            ("n003", 300, 22, "A5", "1", "1", 0.60, "6", "<na>", 1),
            ("n004", 300, 38, "E5", "1", "2", 0.51, "3", "<na>", 1),
            ("n005", 283, 43, "D5", "1", "1", 0.76, "2", "<na>", 1),
            ("n006", 298, 88, "A3", "2", "2", 0.93, "-8", "down", 1),
        ]

        def fixture(**mutations):
            rows, entries, by_id = [], [], {}
            for index, (eid, x, y, pitch, octave, voice, probability, staff, stem, group) in enumerate(notes):
                voice = mutations.get(f"{eid}_voice", voice)
                probability = mutations.get(f"{eid}_probability", probability)
                staff = mutations.get(f"{eid}_staff", staff)
                stem = mutations.get(f"{eid}_stem", stem)
                group = mutations.get(f"{eid}_group", group)
                group = mutations.get("all_group", group)
                row = raw(
                    mutations.get(f"{eid}_class", "note_quarter"),
                    x - 10, y - 8, x + 10, y + 8, conf=0.99,
                    voice_slot=voice, stem_dir=stem, staff_position=staff,
                )
                row["attr_p"] = {"voice_slot": probability}
                rows.append(row)
                by_id[eid] = row
                ev = event(eid, x, y)
                ev.update(
                    step=pitch[0], octave=int(pitch[1]),
                    type=mutations.get(f"{eid}_event_type", "quarter"),
                    duration="1", voice=voice, staff=1,
                )
                if eid == "n006" and mutations.get("different_low_pitch"):
                    ev.update(step="D", octave=4)
                entries.append((x, y, index, ev, candidate(index, x, y, group)))
            return entries, rows, by_id

        entries, rows, by_id = fixture()
        changed = producer._reconcile_down_stem_upper_quarter_chord_over_lower_quarters(
            [entries], rows, by_id,
        )
        self.assertEqual(changed, {0})
        ordered = producer._assign_measure_onsets(entries, 100.0)
        by_event = {event["id"]: event for event in ordered}
        self.assertEqual(
            [(by_event[eid]["voice"], by_event[eid]["type"],
              by_event[eid]["duration"], by_event[eid]["onset"])
             for eid in ("n001", "n002", "n003", "n004", "n005", "n006")],
            [
                ("1", "quarter", "1", "0"),
                ("2", "quarter", "1", "0"),
                ("1", "quarter", "1", "1"),
                ("1", "quarter", "1", "1"),
                ("1", "quarter", "1", "1"),
                ("2", "quarter", "1", "1"),
            ],
        )
        for label, mutations in {
            "no confident lower voice": {"n002_probability": 0.89},
            "lower note assigned voice 1": {"n002_voice": "1"},
            "lower stem points up": {"n002_stem": "up"},
            "lower note not below staff": {"n002_staff": "0"},
            "upper posterior high confidence": {"n004_probability": 0.90},
            "upper stem points up": {"n001_stem": "up"},
            "no raw voice-2 upper label": {"n001_voice": "1", "n004_voice": "1"},
            "third candidate group": {"n005_group": 2},
            "upper note class not quarter": {"n004_class": "note_eighth"},
            "event type not quarter": {"n005_event_type": "eighth"},
            "two low pitches differ": {"different_low_pitch": True},
        }.items():
            with self.subTest(label=label):
                entries, rows, by_id = fixture(**mutations)
                before = {e[3]["id"]: e[3]["voice"] for e in entries}
                rejected = producer._reconcile_down_stem_upper_quarter_chord_over_lower_quarters(
                    [entries], rows, by_id,
                )
                self.assertEqual(rejected, set())
                current = {e[3]["id"]: e[3]["voice"] for e in entries}
                self.assertEqual(current, before)


    def test_bare_three_marks_between_small_grace_notes_reconcile_only_with_full_ink_and_flag_evidence(self):
        """A bracketed eighth triplet, then three [down-stem grace + up-stem eighth].

        The three main eighths carry bare printed 3s, not brackets.  The small
        notes are not rests: they own a filled slanted notehead with a
        single downward flag, sit before the three principal notes, and consume
        zero time.  A sharp/natural-like sign precedes only the first small
        note.  The helper is exercised directly so the synthetic fixture only
        has to cover its documented raw and pixel evidence.
        """

        def fixture(*, missing_beam=False, extra_label=False, not_small=False,
                    missing_flag=False, missing_ink=False, low_sharp=False):
            width, height = 1000.0, 220.0
            rows = []
            events = []
            dark = set()
            # Three opening flagged-up eighth notes sharing one beam.
            for i, center in enumerate((80, 140, 200)):
                eid = f"n{i + 1:03d}"
                rows.append(raw("note_eighth", center - 11, 100, center + 11, 117,
                                stem_dir="up"))
                events.append(event(eid, center, 108.5))
                events[-1].update(type="eighth", duration="1/2", voice="1")
            if not missing_beam:
                rows.append(raw("beam", 70, 90, 210, 110, conf=0.99))
            rows.append(raw("tupletNum", 131, 50, 149, 70, conf=0.99))
            if extra_label:
                rows.append(raw("tupletNum", 331, 50, 349, 70, conf=0.99))

            # Three small grace notes followed by their principal eighths.
            for pair, (left_center, right_center) in enumerate(
                    ((300, 330), (430, 460), (560, 590))):
                left_width = 18 if (pair == 0 and not_small) else 14
                left_x0 = left_center - left_width / 2
                left_x1 = left_center + left_width / 2
                left_id = f"n{4 + pair * 2:03d}"
                right_id = f"n{5 + pair * 2:03d}"
                rows.append(raw("note_eighth", left_x0, 104, left_x1, 117,
                                stem_dir="down"))
                events.append(event(left_id, left_center, 110.5))
                events[-1].update(type="eighth", duration="1/2", voice="1")
                rows.append(raw("note_eighth", right_center - 11, 100,
                                right_center + 11, 117, stem_dir="up"))
                events.append(event(right_id, right_center, 108.5))
                events[-1].update(type="eighth", duration="1/2", voice="1")
                if not (missing_flag and pair == 1):
                    rows.append(raw("flag", left_x0 + 1, 117, left_x1 + 5, 150))
                rows.append(raw("flag", right_center + 8, 70,
                                right_center + 25, 98))
                if not (missing_ink and pair == 1):
                    gx, gy = int(right_center + 10), 15
                    # One connected 10x14 ink component with a trimmed upper
                    # left, area 104 (density 0.743): a real glyph predicate,
                    # not a solid rectangle that could pass any ink check.
                    for row in range(14):
                        trim = min(row, 8) if row < 9 else 0
                        dark.update({(x, gy + row)
                                     for x in range(gx + trim, gx + 10)})

            rows.append(raw("accid_sharp", 277, 98, 287, 116,
                            conf=0.49 if low_sharp else 0.99))
            # Derive the entry centres from the actual projected x positions
            # rather than from the pixel-normalized synthetic event boxes.
            entry_centres = [80, 140, 200, 300, 330, 430, 460, 560, 590]
            entries = [(entry_centres[i], (110.5 if i in (3, 5, 7) else 108.5),
                        i, e, None) for i, e in enumerate(events)]
            return rows, entries, dark, width, height

        def run(**mutations):
            rows, entries, dark, width, height = fixture(**mutations)
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "bare-three.png"
                path.write_bytes(gray_png(int(width), int(height), dark))
                uncertainties = []
                changed = producer._reconcile_bare_three_grace_eighth_triplets(
                    [entries], rows, [[0.0, 0.0, width, height]], width, height,
                    path, uncertainties,
                )
            ordered = producer._assign_measure_onsets(entries, height)
            return changed, ordered, uncertainties

        changed, ordered, uncertainties = run()
        self.assertEqual(changed, {0})
        by_id = {e["id"]: e for e in ordered}
        for eid in ("n001", "n002", "n003"):
            self.assertEqual(by_id[eid]["type"], "eighth")
            self.assertEqual(by_id[eid]["duration"], "1/3")
            self.assertEqual(by_id[eid]["tuplet"], {"actual": 3, "normal": 2})
            self.assertIs(by_id[eid]["grace"], False)
        self.assertEqual([by_id[f"n{i:03d}"]["onset"] for i in range(1, 4)],
                         ["0", "1/3", "2/3"])
        for grace_id, main_id, onset in (("n004", "n005", "1"),
                                         ("n006", "n007", "4/3"),
                                         ("n008", "n009", "5/3")):
            grace, main = by_id[grace_id], by_id[main_id]
            self.assertIs(grace["grace"], True)
            self.assertEqual((grace["type"], grace["duration"], grace["onset"]),
                             ("eighth", "0", onset))
            self.assertEqual(grace["alter"], 1 if grace_id == "n004" else 0)
            self.assertIsNone(grace["tuplet"])
            self.assertIs(main["grace"], False)
            self.assertEqual((main["type"], main["duration"], main["onset"]),
                             ("eighth", "1/3", onset))
            self.assertEqual(main["alter"], 0)
            self.assertEqual(main["tuplet"], {"actual": 3, "normal": 2})
        self.assertEqual(len(uncertainties), 1)
        self.assertIn("no visible bracket", uncertainties[0]["reason"])
        self.assertIn("not a bracketed marking", uncertainties[0]["reason"])

        for label, mutations in {
            "missing bracket beam": {"missing_beam": True},
            "second confident numeral": {"extra_label": True},
            "first small note not smaller than main": {"not_small": True},
            "missing downward grace flag": {"missing_flag": True},
            "missing middle bare-3 ink": {"missing_ink": True},
            "low-confidence accidental evidence": {"low_sharp": True},
        }.items():
            with self.subTest(label=label):
                rejected, unchanged, notes = run(**mutations)
                self.assertEqual(rejected, set())
                self.assertEqual(notes, [])
                for item in unchanged:
                    self.assertIs(item["grace"], False)
                    self.assertEqual(item["duration"], "1/2")
                    self.assertIsNone(item["tuplet"])
                    self.assertEqual(item["alter"], 0)

    def test_three_flagged_graces_before_bare_three_eighths_reconcile_only_with_complete_evidence(self):
        """Three [small down-flag + up-flag eighth] pairs then one quarter."""
        width, height = 1000.0, 220.0
        pairs = ((210, 245), (340, 375), (470, 505))

        def glyph(left: int, top: int, columns: int) -> set[tuple[int, int]]:
            # One connected printed-3-like stroke: width 13 (or 9), height 18.
            cells: set[tuple[int, int]] = set()
            if columns == 13:
                spans = ((0, 13), (9, 13), (3, 13), (9, 13), (9, 13), (0, 13))
            else:
                spans = ((0, 9), (6, 9), (2, 9), (6, 9), (6, 9), (0, 9))
            for band, (start, end) in enumerate(spans):
                for row in range(band * 3, band * 3 + 3):
                    cells.update((left + col, top + row) for col in range(start, end))
            return cells

        def fixture(*, missing_ink=None, narrow_ink=None, missing_flag=None, not_small=None,
                    low_sharp=False, missing_sharp=False, beam_over=False,
                    wrong_tail=False, extra_event=False):
            rows: list[dict] = []
            entries: list[tuple] = []
            dark: set[tuple[int, int]] = set()
            number = 0
            for pair, (left_center, right_center) in enumerate(pairs):
                left_width = 24 if pair == not_small else 14
                left_x0 = left_center - left_width / 2
                left_x1 = left_center + left_width / 2
                rows.append(raw("note_eighth", left_x0, 104, left_x1, 117,
                                stem_dir="down", voice_slot="1"))
                number += 1
                grace = event(f"n{number:03d}", left_center, 110.5)
                grace.update(type="eighth", duration="1/2", voice="1")
                entries.append((left_center, 110.5, number - 1, grace, None))
                rows.append(raw("note_eighth", right_center - 11, 100,
                                right_center + 11, 117, stem_dir="up", voice_slot="1"))
                number += 1
                main = event(f"n{number:03d}", right_center, 108.5)
                main.update(type="eighth", duration="1/2", voice="1")
                entries.append((right_center, 108.5, number - 1, main, None))
                if missing_flag != pair:
                    rows.append(raw("flag", left_x0 + 1, 117, left_x1 + 5, 150))
                rows.append(raw("flag", right_center + 8, 70, right_center + 25, 98))
                if pair != missing_ink:
                    columns = 9 if pair == narrow_ink else 13
                    dark |= glyph(int(right_center + 8), 10, columns)
            first_left_x0 = pairs[0][0] - (12 if not_small == 0 else 7)
            if not missing_sharp:
                rows.append(raw("accid_sharp", first_left_x0 - 21, 98,
                                first_left_x0 - 6, 116, conf=0.35 if low_sharp else 0.99))
            if beam_over:
                rows.append(raw("beam", 150, 105, 185, 108, conf=0.99))
            tail_cls = "note_eighth" if wrong_tail else "note_quarter"
            rows.append(raw(tail_cls, 749, 100, 771, 117, stem_dir="up", voice_slot="1"))
            number += 1
            end = event(f"n{number:03d}", 760, 108.5)
            end.update(type="quarter", duration="1", voice="1")
            entries.append((760, 108.5, number - 1, end, None))
            if extra_event:
                number += 1
                extra = event(f"n{number:03d}", 850, 108.5)
                extra.update(type="quarter", duration="1", voice="1")
                entries.append((850, 108.5, number - 1, extra, None))
            return rows, entries, dark, width, height

        def run(**mutations):
            rows, entries, dark, w, h = fixture(**mutations)
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "flagged-graces.png"
                path.write_bytes(gray_png(int(w), int(h), dark))
                notes: list[dict] = []
                changed = producer._reconcile_flagged_graces_before_bare_three(
                    [entries], rows, [[0.0, 0.0, w, h]], w, h, path, notes,
                )
            return changed, entries, notes

        changed, entries, notes = run()
        self.assertEqual(changed, {0})
        self.assertEqual(len(notes), 1)
        self.assertEqual(notes[0]["kind"], "ambiguous")
        self.assertIn("three small flagged", notes[0]["reason"])
        ordered = producer._assign_measure_onsets(entries, height)
        by_id = {item["id"]: item for item in ordered}
        for index, onset in enumerate(("0", "1/3", "2/3")):
            grace = by_id[f"n{2 * index + 1:03d}"]
            main = by_id[f"n{2 * index + 2:03d}"]
            self.assertIs(grace["grace"], True)
            self.assertEqual((grace["type"], grace["duration"], grace["onset"], grace["tuplet"]),
                             ("eighth", "0", onset, None))
            self.assertEqual(grace["alter"], 1 if index == 0 else 0)
            self.assertIs(main["grace"], False)
            self.assertEqual((main["type"], main["duration"], main["onset"]),
                             ("eighth", "1/3", onset))
            self.assertEqual(main["alter"], 0)
            self.assertEqual(main["tuplet"], {"actual": 3, "normal": 2})
            self.assertEqual(main["voice"], "1")
        tail = by_id["n007"]
        self.assertEqual((tail["type"], tail["duration"], tail["onset"], tail["tuplet"]),
                         ("quarter", "1", "1", None))

        for label, mutations in {
            "missing printed 3 on a main note": {"missing_ink": 1},
            "inconsistent printed 3 glyph shape": {"narrow_ink": 2},
            "small note not smaller than its main": {"not_small": 0},
            "missing small-note flag": {"missing_flag": 2},
            "low-confidence sharp": {"low_sharp": True},
            "missing sharp": {"missing_sharp": True},
            "beam overlaps the small note": {"beam_over": True},
            "tail is not a raw quarter": {"wrong_tail": True},
            "extra event in the measure": {"extra_event": True},
        }.items():
            with self.subTest(label=label):
                rejected, unchanged, rejected_notes = run(**mutations)
                self.assertEqual(rejected, set())
                self.assertEqual(rejected_notes, [])
                unchanged_by_id = {item[3]["id"]: item[3] for item in unchanged}
                for index in range(3):
                    self.assertIs(unchanged_by_id[f"n{2 * index + 1:03d}"]["grace"], False)
                    self.assertEqual(unchanged_by_id[f"n{2 * index + 1:03d}"]["duration"], "1/2")
                    self.assertEqual(unchanged_by_id[f"n{2 * index + 2:03d}"]["duration"], "1/2")
                    self.assertIsNone(unchanged_by_id[f"n{2 * index + 2:03d}"]["tuplet"])
                    self.assertEqual(unchanged_by_id[f"n{2 * index + 1:03d}"]["alter"], 0)
                    self.assertEqual(unchanged_by_id[f"n{2 * index + 2:03d}"]["alter"], 0)
                self.assertEqual(unchanged_by_id["n007"]["duration"], "1")

    def test_confident_three_beamed_eighths_need_printed_three_weak_ratio_and_clock(self):
        """Two opening eighths + one printed-3 beam group in a 2-quarter measure."""
        width, height = 1000.0, 220.0

        def fixture(*, ratio_conf=0.30, include_ratio=True, beam_span="three",
                    label_in_beam=True, member_raw_is_16th=False, baseline_extra=False,
                    prior_tuplet=False, opening=("1/2", "1/2")):
            rows: list[dict] = []
            first: list[tuple] = []
            second: list[tuple] = []
            for j, x in enumerate((60, 110, 160, 210)):
                item = event(f"a{j + 1:03d}", x, 100)
                item.update(type="eighth", duration="1/2", voice="1",
                            onset=("0", "1/2", "1", "3/2")[j])
                first.append((x, 100, j, item, None))
            for j, (x, duration) in enumerate(zip((350, 400), opening)):
                item = event(f"b{j + 1:03d}", x, 100)
                item.update(type="eighth", duration=duration, voice="1",
                            onset=("0", "1/2")[j])
                second.append((x, 100, 100 + j, item, None))
            for j, x in enumerate((480, 530, 580)):
                raw_cls = "note_16th" if (member_raw_is_16th and j == 1) else "note_eighth"
                rows.append(raw(raw_cls, x - 11, 92, x + 11, 109,
                                stem_dir="up", voice_slot="1"))
                item = event(f"b{3 + j:03d}", x, 100)
                item.update(type="eighth", duration="1/2", voice="1")
                second.append((x, 100, 102 + j, item, None))
            if prior_tuplet:
                second[0][3]["tuplet"] = {"actual": 3, "normal": 2}
            beam = {
                "three": (468, 80, 592, 84),
                "four": (388, 80, 592, 84),
                "two": (468, 80, 542, 84),
            }[beam_span]
            rows.append(raw("beam", *beam, conf=0.99))
            label = (524, 60, 536, 78) if label_in_beam else (434, 60, 446, 78)
            rows.append(raw("tupletNum", *label, conf=0.99))
            if include_ratio:
                rows.append(raw("tuplet_3", 469, 88, 541, 112, conf=ratio_conf))
            measures = [first, second]
            boxes = [[0.0, 0.0, 300.0, 220.0], [300.0, 0.0, 700.0, 220.0]]
            if baseline_extra:
                third: list[tuple] = []
                for j, x in enumerate((760, 850, 940)):
                    item = event(f"c{j + 1:03d}", x, 100)
                    item.update(type="quarter", duration="1", voice="1", onset=str(j))
                    third.append((x, 100, 200 + j, item, None))
                measures.append(third)
                boxes.append([700.0, 0.0, 1000.0, 220.0])
            return rows, measures, boxes, width, height

        def run(**mutations):
            rows, measures, boxes, w, h = fixture(**mutations)
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "confident-three.png"
                path.write_bytes(gray_png(int(w), int(h), set()))
                changed = producer._reconcile_confident_three_beamed_eighth_groups(
                    measures, rows, boxes, w, h, path,
                )
            return changed, measures

        changed, measures = run()
        self.assertEqual(changed, {1})
        for item in measures[1][:2]:
            self.assertEqual(item[3]["duration"], "1/2")
            self.assertIsNone(item[3]["tuplet"])
        for item in measures[1][2:5]:
            e = item[3]
            self.assertEqual((e["type"], e["duration"], e["voice"]), ("eighth", "1/3", "1"))
            self.assertEqual(e["tuplet"], {"actual": 3, "normal": 2})
            self.assertIs(e["grace"], False)
        ordered = producer._assign_measure_onsets(measures[1], height)
        by_id = {item["id"]: item for item in ordered}
        self.assertEqual([by_id[f"b{i:03d}"]["onset"] for i in range(1, 6)],
                         ["0", "1/2", "1", "4/3", "5/3"])

        for label, mutations in {
            "high-confidence ratio row": {"ratio_conf": 0.99},
            "no broad ratio row": {"include_ratio": False},
            "beam covers four notes": {"beam_span": "four"},
            "beam covers two notes": {"beam_span": "two"},
            "label outside beam": {"label_in_beam": False},
            "member raw is a 16th": {"member_raw_is_16th": True},
            "opening note already in a tuplet": {"prior_tuplet": True},
            "two incompatible unaffected clocks": {"baseline_extra": True},
            "remainder does not yield a 3:2 eighth": {"opening": ("3/4", "1/2")},
        }.items():
            with self.subTest(label=label):
                rejected, measures = run(**mutations)
                self.assertEqual(rejected, set())
                for item in measures[1][2:5]:
                    self.assertEqual(item[3]["duration"], "1/2")
                    self.assertIsNone(item[3]["tuplet"])

    def test_mixed_printed_nine_tuplet_group_solves_normal_count_only_from_uniform_clock(self):
        """Nine beamed 32nds plus eight ordinary 32nds in an otherwise concrete measure."""
        width, height = 1000.0, 220.0
        onsets = ("1", "9/8", "5/4", "11/8", "3/2", "13/8", "7/4", "15/8")

        def glyph(left: int, top: int) -> set[tuple[int, int]]:
            # Antialiased-width printed 9 with one small upper closed counter.
            cells: set[tuple[int, int]] = set()
            for row in range(20):
                if row <= 2:
                    span = range(left + 1, left + 11)
                elif row <= 6:
                    span = [left + 1, left + 2, left + 8, left + 9, left + 10]
                elif row <= 9:
                    span = range(left + 1, left + 11)
                elif row <= 15:
                    span = [left + 8, left + 9, left + 10]
                else:
                    span = range(left + 3, left + 11)
                cells.update((col, top + row) for col in span)
            return cells

        def fixture(*, draw_glyph=True, beam_span="nine", beam_conf=0.99,
                    label_shift=0, member_raw_is_16th=False, member_tuplet=False,
                    voice_mismatch=False, ordinary_variant="ok", baseline_ambiguous=False):
            rows: list[dict] = []
            first: list[tuple] = []
            second: list[tuple] = []
            dark: set[tuple[int, int]] = set()
            for j, x in enumerate((80, 190)):
                item = event(f"a{j + 1:03d}", x, 100)
                item.update(type="quarter", duration="1", voice="1", onset=str(j))
                first.append((x, 100, j, item, None))
            for j in range(9):
                x = 380 + 36 * j
                raw_cls = "note_16th" if (member_raw_is_16th and j == 4) else "note_32nd"
                voice = "2" if (voice_mismatch and j == 4) else "1"
                rows.append(raw(raw_cls, x - 11, 92, x + 11, 109, voice_slot=voice))
                item = event(f"b{j + 1:03d}", x, 100)
                item.update(type="32nd", duration="1/8", voice="1")
                second.append((x, 100, 100 + j, item, None))
            if member_tuplet:
                second[3][3]["tuplet"] = {"actual": 3, "normal": 2}
            for j in range(8):
                if ordinary_variant == "drop_one" and j == 7:
                    continue
                x = 760 + 28 * j
                duration = "3/16" if (ordinary_variant == "non_integer" and j == 7) else "1/8"
                item = event(f"b{10 + j:03d}", x, 100)
                item.update(type="32nd", duration=duration, voice="1", onset=onsets[j])
                second.append((x, 100, 110 + j, item, None))
            beam = {
                "nine": (368, 80, 680, 84),
                "eight": (368, 80, 644, 84),
                "wide": (368, 80, 990, 84),
            }[beam_span]
            rows.append(raw("beam", *beam, conf=beam_conf))
            label_x0 = 520 + label_shift
            rows.append(raw("tupletNum", label_x0, 20, label_x0 + 30, 60, conf=0.99))
            if draw_glyph:
                dark |= glyph(label_x0 + 13, 30)
            measures = [first, second]
            boxes = [[0.0, 0.0, 300.0, 220.0], [300.0, 0.0, 1000.0, 220.0]]
            if baseline_ambiguous:
                third: list[tuple] = []
                for j, x in enumerate((60, 120, 180)):
                    item = event(f"c{j + 1:03d}", x, 100)
                    item.update(type="quarter", duration="1", voice="1", onset=str(j))
                    third.append((x, 100, 200 + j, item, None))
                measures.append(third)
                boxes.append([0.0, 0.0, 280.0, 220.0])
            return rows, measures, boxes, dark, width, height

        def run(**mutations):
            rows, measures, boxes, dark, w, h = fixture(**mutations)
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "mixed-nine.png"
                path.write_bytes(gray_png(int(w), int(h), dark))
                changed = producer._reconcile_mixed_printed_nine_tuplet_groups(
                    measures, [[item[3] for item in measure] for measure in measures],
                    rows, boxes, w, h, path,
                )
            return changed, measures

        changed, measures = run()
        self.assertEqual(changed, {1})
        for item in measures[1][:9]:
            e = item[3]
            self.assertEqual((e["type"], e["duration"], e["voice"]), ("32nd", "1/9", "1"))
            self.assertEqual(e["tuplet"], {"actual": 9, "normal": 8})
            self.assertIs(e["grace"], False)
        for item in measures[1][9:]:
            self.assertEqual(item[3]["duration"], "1/8")
            self.assertIsNone(item[3]["tuplet"])
        ordered = producer._assign_measure_onsets(measures[1], height)
        by_id = {item["id"]: item for item in ordered}
        self.assertEqual([by_id[f"b{i:03d}"]["onset"] for i in range(1, 10)],
                         ["0", "1/9", "2/9", "1/3", "4/9", "5/9", "2/3", "7/9", "8/9"])
        self.assertEqual([by_id[f"b{i:03d}"]["onset"] for i in range(10, 18)], list(onsets))

        for label, mutations in {
            "no printed-9 ink": {"draw_glyph": False},
            "beam covers eight members": {"beam_span": "eight"},
            "beam covers more than nine": {"beam_span": "wide"},
            "low-confidence beam": {"beam_conf": 0.30},
            "label outside the beam": {"label_shift": 190},
            "member raw is a 16th": {"member_raw_is_16th": True},
            "member already in another tuplet": {"member_tuplet": True},
            "member voice disagreement": {"voice_mismatch": True},
            "two incompatible unaffected clocks": {"baseline_ambiguous": True},
            "normal count would be nine": {"ordinary_variant": "drop_one"},
            "normal count is not an integer": {"ordinary_variant": "non_integer"},
        }.items():
            with self.subTest(label=label):
                rejected, measures = run(**mutations)
                self.assertEqual(rejected, set())
                for index, item in enumerate(measures[1][:9]):
                    e = item[3]
                    self.assertEqual(e["duration"], "1/8")
                    if not (mutations.get("member_tuplet") and index == 3):
                        self.assertIsNone(e["tuplet"])
                self.assertEqual(measures[1][9][3]["duration"], "1/8")

    def test_explicit_raw_grace_rows_become_zero_time_and_single_flag_eighth(self):
        def fixture(raw_cls="note_16th", event_type="16th", raw_duration="1/4", flag=True):
            rows = [raw(raw_cls, 92.5, 44.5, 107.5, 55.5, conf=0.8,
                        stem_dir="up", voice_slot="1", grace="acc")]
            if flag:
                rows.append(raw("flag", 104.0, 20.0, 116.0, 40.0, conf=0.98))
            g = event("g1", 100.0, 50.0)
            g.update(type=event_type, duration=raw_duration, grace=True, voice="1")
            entries = [(100.0, 50.0, 0, g, None)]
            return rows, entries

        rows, entries = fixture()
        changed = producer._reconcile_explicit_grace_rows([entries], rows)
        self.assertEqual(changed, {0})
        g = entries[0][3]
        self.assertEqual((g["type"], g["duration"], g["grace"]), ("eighth", "0", True))

        rows, entries = fixture("note_eighth", "eighth", "1/2")
        self.assertEqual(producer._reconcile_explicit_grace_rows([entries], rows), {0})
        g = entries[0][3]
        self.assertEqual((g["type"], g["duration"]), ("eighth", "0"))

        # No attached single flag: zero time still holds for an explicit grace,
        # but the uncertain 16th type is not changed to eighth.
        rows, entries = fixture(flag=False)
        self.assertEqual(producer._reconcile_explicit_grace_rows([entries], rows), {0})
        g = entries[0][3]
        self.assertEqual((g["type"], g["duration"]), ("16th", "0"))

    def test_explicit_slashed_eighth_graces_ignore_only_vertically_and_horizontally_disjoint_beam(self):
        # Real p001-s01 raw geometry: five explicit grace note_16th rows each
        # have one confident flag box in the single-flag height band.  The
        # raw beam of the final m4 group lies far to the right but its bottom
        # edge is within 0.1-0.8 px of the grace note-box top; it must not be
        # treated as a beam covering the grace.  A beam that actually spans
        # the grace's x and y bands must still block the reclassification.
        cases = [
            ((441.8, 133.1, 456.9, 145.0), (455.3, 101.9, 465.4, 124.5)),
            ((1034.4, 133.4, 1049.4, 144.7), (1047.2, 101.8, 1058.8, 124.9)),
            ((1178.7, 133.8, 1193.7, 145.1), (1190.2, 101.7, 1202.9, 123.8)),
            ((1318.6, 133.8, 1332.6, 145.2), (1331.3, 101.9, 1343.6, 124.7)),
            ((1460.8, 133.8, 1475.1, 144.9), (1474.2, 101.4, 1484.2, 124.3)),
        ]
        unrelated_beam = raw("beam", 2186.9, 102.6, 2292.9, 133.9, conf=0.974)
        for index, (gb, fb) in enumerate(cases):
            with self.subTest(index=index):
                grace = raw(
                    "note_16th", *gb, conf=0.681, stem_dir="up",
                    voice_slot="1", grace="acc",
                )
                flag = raw("flag", *fb, conf=0.99)
                self.assertTrue(producer._grace_has_one_attached_single_flag(
                    [grace, flag, unrelated_beam], grace,
                ))
                g = event("g1", (gb[0] + gb[2]) / 2, (gb[1] + gb[3]) / 2)
                g.update(type="16th", duration="1/4", grace=True, voice="1")
                entries = [((gb[0] + gb[2]) / 2, (gb[1] + gb[3]) / 2, 0, g, None)]
                self.assertEqual(
                    producer._reconcile_explicit_grace_rows([entries], [grace, flag, unrelated_beam]),
                    {0},
                )
                self.assertEqual((g["type"], g["duration"], g["grace"]), ("eighth", "0", True))

        grace = raw(
            "note_16th", *cases[2][0], conf=0.895, stem_dir="up",
            voice_slot="1", grace="acc",
        )
        flag = raw("flag", *cases[2][1], conf=0.99)
        covering_beam = raw("beam", 1160.0, 131.0, 1220.0, 146.0, conf=0.9)
        self.assertFalse(producer._grace_has_one_attached_single_flag(
            [grace, flag, covering_beam], grace,
        ))
        g = event("g1", (cases[2][0][0] + cases[2][0][2]) / 2,
                  (cases[2][0][1] + cases[2][0][3]) / 2)
        g.update(type="16th", duration="1/4", grace=True, voice="1")
        entries = [((cases[2][0][0] + cases[2][0][2]) / 2,
                    (cases[2][0][1] + cases[2][0][3]) / 2, 0, g, None)]
        self.assertEqual(producer._reconcile_explicit_grace_rows(
            [entries], [grace, flag, covering_beam]), {0})
        self.assertEqual((g["type"], g["duration"]), ("16th", "0"))

    def test_low_confidence_explicit_acc_grace_needs_high_attribute_and_confident_flag(self):
        # Real p001-s03 m2 first grace geometry: raw note confidence .499 is
        # just below the general evidence floor, but attrs.grace=="acc",
        # attr_p.grace=.9557 and one confident attached flag remain visible.
        note_box = (867.7, 135.9, 882.0, 147.2)
        flag_box = (880.6, 104.5, 891.9, 128.2)

        def run(*, row_conf=0.499, attr_probability=0.9557,
                attr_label="acc", flag_conf=0.943, extra_flags=(),
                beam=None, event_type="16th"):
            grace = raw(
                "note_16th", *note_box, conf=row_conf,
                stem_dir="up", voice_slot="1", grace=attr_label,
            )
            grace["attr_p"] = {"grace": attr_probability}
            flag = raw("flag", *flag_box, conf=flag_conf)
            rows = [grace, flag, *extra_flags]
            if beam is not None:
                rows.append(beam)
            g = event("g1", 875.0, 142.0)
            g.update(type=event_type, duration="1/4", grace=True, voice="1")
            entries = [(875.0, 142.0, 0, g, None)]
            allowed = producer._grace_has_one_attached_single_flag(rows, grace)
            changed = producer._reconcile_explicit_grace_rows([entries], rows)
            return allowed, changed, g

        allowed, changed, g = run()
        self.assertTrue(allowed)
        self.assertEqual(changed, {0})
        self.assertEqual((g["type"], g["duration"], g["grace"]), ("eighth", "0", True))
        # The revision must not lower the pre-existing ordinary evidence
        # floor: the same low-confidence line without the explicit high-
        # probability grace attribute remains rejected and keeps raw 16th.
        for label, kwargs in {
            "low_grace_attribute_probability": {"attr_probability": 0.89},
            "not_explicitly_grace": {"attr_label": "<na>"},
            "missing_attribute_probability": {"attr_probability": None},
            "low_confidence_flag": {"flag_conf": 0.4},
            "second_flag": {"extra_flags": (
                raw("flag", 880.6, 104.6, 891.9, 128.1, conf=0.9),
            )},
            "covering_beam": {"beam": raw(
                "beam", 870.0, 130.0, 910.0, 143.0, conf=0.9,
            )},
            "flag_height_outside_single_band": {"extra_flags": ()},
        }.items():
            with self.subTest(label=label):
                if label == "flag_height_outside_single_band":
                    # Replace through a direct call; ratio 26.7 / 11.3 is
                    # above the single-flag band and must remain raw 16th.
                    grace = raw(
                        "note_16th", *note_box, conf=0.499,
                        stem_dir="up", voice_slot="1", grace="acc",
                    )
                    grace["attr_p"] = {"grace": 0.9557}
                    flag = raw("flag", 880.6, 104.5, 891.9, 131.2, conf=0.943)
                    allowed = producer._grace_has_one_attached_single_flag(
                        [grace, flag], grace,
                    )
                    self.assertFalse(allowed)
                elif kwargs.get("attr_probability") is None and "attr_probability" in kwargs:
                    grace = raw(
                        "note_16th", *note_box, conf=0.499,
                        stem_dir="up", voice_slot="1", grace="acc",
                    )
                    flag = raw("flag", *flag_box, conf=0.943)
                    self.assertFalse(producer._grace_has_one_attached_single_flag(
                        [grace, flag], grace,
                    ))
                else:
                    allowed, changed, g = run(**kwargs)
                    self.assertFalse(allowed)
                    self.assertEqual(
                        (g["type"], g["duration"]),
                        ("16th", "1/4" if label == "not_explicitly_grace" else "0"),
                    )

    def test_unmarked_small_single_flag_grace_requires_small_head_flag_and_clock(self):
        width, height = 1000.0, 150.0
        onset_texts = ["0", "1/4", "1/2", "3/4", "1", "5/4", "3/2", "7/4"]

        def standard_measure(prefix, xs, rows, index_start):
            entries = []
            for j, x in enumerate(xs):
                rows.append(raw("note_16th", x - 10, 90, x + 10, 104,
                                voice_slot="1"))
                e = event(f"{prefix}{j}", x, 97.0)
                e.update(type="16th", duration="1/4", onset=onset_texts[j], voice="1")
                entries.append((x, 97.0, index_start + j, e, None))
            return entries

        def fixture(include_flag=True):
            rows = []
            base0 = standard_measure("a", (20, 35, 50, 65, 80, 95, 110, 125), rows, 0)
            target = []
            candidate_raw = raw("note_16th", 92.5, 44.5, 107.5, 55.5, conf=0.8,
                                stem_dir="up", voice_slot="1")
            rows.append(candidate_raw)
            if include_flag:
                rows.append(raw("flag", 104.0, 20.0, 116.0, 40.0, conf=0.98))
            cand = event("tg", 100.0, 50.0)
            cand.update(type="16th", duration="1/4", voice="1")
            target.append((100.0, 50.0, 50, cand, None))
            main_xs = (150, 185, 220, 255, 290, 325, 360, 395)
            for j, x in enumerate(main_xs):
                rows.append(raw("note_16th", x - 10, 90, x + 10, 104, voice_slot="1"))
                e = event(f"t{j}", x, 97.0)
                e.update(type="16th", duration="1/4", voice="1")
                target.append((x, 97.0, 51 + j, e, None))
            base2 = standard_measure("b", (700, 715, 730, 745, 760, 775, 790, 805), rows, 70)
            measures = [base0, target, base2]
            for entries in measures:
                producer._assign_measure_onsets(entries, height)
            boxes = [[0.0, 0.0, width, height]] * 3
            return rows, measures, boxes

        rows, measures, boxes = fixture()
        notes = []
        changed = producer._reconcile_unmarked_small_single_flag_graces(
            measures, rows, boxes, width, height, notes,
        )
        self.assertEqual(changed, {1})
        cand = measures[1][0][3]
        self.assertEqual((cand["grace"], cand["type"], cand["duration"]),
                         (True, "eighth", "0"))
        self.assertEqual(len(notes), 1)
        self.assertIn("uniform total", notes[0]["reason"])
        ordered = producer._assign_measure_onsets(measures[1], height)
        self.assertEqual([e["onset"] for e in ordered[:3]], ["0", "0", "1/4"])
        self.assertEqual(ordered[-1]["onset"], "7/4")

        # No attached flag means no small-grace evidence: the ordinary 16th
        # remains a sounding event and the inconsistent clock is left visible.
        rows2, measures2, boxes2 = fixture(include_flag=False)
        rejected_notes = []
        self.assertEqual(producer._reconcile_unmarked_small_single_flag_graces(
            measures2, rows2, boxes2, width, height, rejected_notes,
        ), set())
        self.assertEqual(rejected_notes, [])
        cand2 = next(e for e in measures2[1] if e[3]["id"] == "tg")[3]
        self.assertEqual((cand2["grace"], cand2["duration"]), (False, "1/4"))

    def test_rest_glyph_shares_vertical_stem_rejects_block_attached_to_stem(self):
        width, height = 200, 100
        block = {(x, y) for x in range(50, 66) for y in range(50, 61)}
        stem = {(64, y) for y in range(25, 85)}
        with tempfile.TemporaryDirectory() as tmp:
            with_stem = Path(tmp) / "with-stem.png"
            with_stem.write_bytes(gray_png(width, height, block | stem))
            self.assertTrue(producer._rest_glyph_shares_vertical_stem(
                [49.0, 49.0, 67.0, 62.0], width, height, with_stem,
            ))
            block_only = Path(tmp) / "block-only.png"
            block_only.write_bytes(gray_png(width, height, block))
            self.assertFalse(producer._rest_glyph_shares_vertical_stem(
                [49.0, 49.0, 67.0, 62.0], width, height, block_only,
            ))
        self.assertFalse(producer._rest_glyph_shares_vertical_stem(
            [49.0, 49.0, 67.0, 62.0], width, height, None,
        ))

    def test_printed_six_tuplet_chord_groups_require_two_beams_labels_ratio_and_clock(self):
        width, height = 1000.0, 150.0

        def baseline(prefix, xs, index_start):
            entries = []
            for j, x in enumerate(xs):
                e = event(f"{prefix}{j}", x, 100.0)
                e.update(type="16th", duration="1/4", voice="1",
                         onset=("0", "1/4", "1/2", "3/4", "1", "5/4", "3/2", "7/4")[j])
                entries.append((x, 100.0, index_start + j, e, None))
            return entries

        def fixture(missing_label=False, missing_ratio=False):
            rows = []
            first = baseline("a", (50, 60, 70, 80, 90, 100, 110, 120), 0)
            second = baseline("b", (800, 810, 820, 830, 840, 850, 860, 870), 70)
            rows.append(raw("measure", 300, 20, 700, 140, voice_slot="1"))
            target = []
            index = 100
            xs = [340 + 30 * i for i in range(12)]
            for i, x in enumerate(xs):
                for top, y in ((True, 90.0), (False, 120.0)):
                    box = [x - 10, y - 7, x + 10, y + 7]
                    rows.append(raw("note_16th", *box, voice_slot="1"))
                    e = event(f"t{i}{'u' if top else 'l'}", x, y)
                    e.update(type="16th", duration="1/4", voice="1")
                    target.append((x, y, index, e, {"group": i, "bbox": box}))
                    index += 1
            rows.append(raw("beam", 340, 40, 490, 44, conf=0.99))
            rows.append(raw("beam", 520, 40, 670, 44, conf=0.99))
            if not missing_label:
                rows.append(raw("tupletNum", 410, 20, 422, 34, conf=0.99))
            rows.append(raw("tupletNum", 590, 20, 602, 34, conf=0.99))
            if not missing_ratio:
                rows.append(raw("tuplet_6", 340, 80, 490, 130, conf=0.54))
            boxes = [[0.0, 0.0, 300.0, 150.0], [300.0, 0.0, 700.0, 150.0],
                     [700.0, 0.0, 1000.0, 150.0]]
            return rows, [first, target, second], boxes, index

        rows, measures, boxes, _ = fixture()
        with tempfile.TemporaryDirectory() as tmp:
            image = Path(tmp) / "six.png"
            image.write_bytes(gray_png(int(width), int(height), set()))
            changed = producer._reconcile_printed_six_tuplet_chord_groups(
                measures, rows, boxes, width, height, image,
            )
        self.assertEqual(changed, {1})
        for entry in measures[1]:
            e = entry[3]
            self.assertEqual((e["type"], e["duration"], e["voice"]), ("16th", "1/6", "1"))
            self.assertEqual(e["tuplet"], {"actual": 6, "normal": 4})
        ordered = producer._assign_measure_onsets(measures[1], height)
        self.assertEqual(ordered[-1]["onset"], "11/6")
        self.assertEqual(ordered[-1]["duration"], "1/6")

        for label, mutations in {
            "missing tupletNum inside second beam": {"missing_label": True},
            "missing tuplet_6 ratio evidence": {"missing_ratio": True},
        }.items():
            with self.subTest(label=label):
                rows2, measures2, boxes2, _ = fixture(**mutations)
                with tempfile.TemporaryDirectory() as tmp:
                    image2 = Path(tmp) / "six-negative.png"
                    image2.write_bytes(gray_png(int(width), int(height), set()))
                    rejected = producer._reconcile_printed_six_tuplet_chord_groups(
                        measures2, rows2, boxes2, width, height, image2,
                    )
                self.assertEqual(rejected, set())
                for entry in measures2[1]:
                    self.assertIsNone(entry[3]["tuplet"])
                    self.assertEqual(entry[3]["duration"], "1/4")

    def test_unison_double_head_columns_merge_adjacent_same_pitch_pairs_only_with_clock(self):
        width, height = 700.0, 120.0
        onsets16 = ["0", "1/4", "1/2", "3/4", "1", "5/4", "3/2", "7/4"]

        def fixture(mismatch=False):
            rows = []
            base = []
            for j in range(4):
                x = 400.0 + 12 * j
                e = event(f"base{j}", x, 60.0)
                e.update(type="16th", duration="1/4", onset=onsets16[j], voice="1")
                base.append((x, 60.0, j, e, None))
            target = []
            pairs = []
            centers = [(100.0, 115.0), (150.0, 165.0), (200.0, 215.0), (250.0, 265.0)]
            for pi, (xl, xr) in enumerate(centers):
                raw_cls = "note_32nd" if pi == 0 else "note_16th"
                ev_type = "32nd" if pi == 0 else "16th"
                raw_dur = "1/8" if pi == 0 else "1/4"
                step = "A"
                pairs.append((xl, xr))
                for k, x in enumerate((xl, xr)):
                    step = "B" if (mismatch and pi == 2 and k == 1) else "A"
                    box = [x - 8, 44.0, x + 8, 56.0]
                    rows.append(raw(raw_cls, *box, voice_slot="1"))
                    e = event(f"p{pi}{k}", x, 50.0)
                    e.update(step=step, alter=0, octave=3, type=ev_type, duration=raw_dur, voice="1")
                    g = pi * 2 + k if k == 1 or pi == 0 else pi * 2
                    # pairs 0 and 2 use different group ids (need merging);
                    # pairs 1 and 3 already share one group id.
                    if pi in (1, 3):
                        g = pi * 2
                    target.append((x, 50.0, 10 + pi * 2 + k, e, {"group": g, "bbox": box}))
            measures = [base, target]
            for entries in measures:
                producer._assign_measure_onsets(entries, height)
            boxes = [[0.0, 0.0, 600.0, 120.0], [0.0, 0.0, 600.0, 120.0]]
            return rows, measures, boxes

        rows, measures, boxes = fixture()
        notes = []
        changed = producer._reconcile_unison_double_head_columns(
            measures, rows, boxes, width, height, notes,
        )
        self.assertEqual(changed, {1})
        self.assertEqual(len(notes), 1)
        ordered = producer._assign_measure_onsets(measures[1], height)
        self.assertEqual([e["type"] for e in ordered], ["16th"] * 8)
        self.assertEqual([e["duration"] for e in ordered], ["1/4"] * 8)
        self.assertEqual(sorted(e["onset"] for e in ordered), sorted(["0", "0", "1/4", "1/4", "1/2", "1/2", "3/4", "3/4"]))
        self.assertEqual(len({round(measures[1][i][0], 4) for i in range(0, 8, 2)}), 4)

        rows2, measures2, boxes2 = fixture(mismatch=True)
        notes2 = []
        self.assertEqual(producer._reconcile_unison_double_head_columns(
            measures2, rows2, boxes2, width, height, notes2,
        ), set())
        self.assertEqual(notes2, [])
        before = sorted((entry[3].get("type"), entry[3].get("duration"), entry[3].get("onset")) for entry in measures2[1])
        self.assertIn(("32nd", "1/8", "0"), before)

    def test_single_beamed_tuplet_groups_project_three_colon_two_chords_from_clock(self):
        from fractions import Fraction
        width, height = 600.0, 150.0
        onsets16 = ["0", "1/4", "1/2", "3/4", "1", "5/4", "3/2", "7/4"]

        def fixture(missing_label=False):
            rows = []
            base0 = []
            for j in range(8):
                x = 20.0 + 8 * j
                e = event(f"a{j}", x, 90.0); e.update(type="16th", duration="1/4", onset=onsets16[j], voice="1")
                base0.append((x, 90.0, j, e, None))
            base2 = []
            for j in range(8):
                x = 480.0 + 8 * j
                e = event(f"b{j}", x, 90.0); e.update(type="16th", duration="1/4", onset=onsets16[j], voice="1")
                base2.append((x, 90.0, 100 + j, e, None))
            target = []
            xs = [100.0 + 30 * i for i in range(9)]
            for i, x in enumerate(xs):
                for top, y in ((True, 90.0), (False, 120.0)):
                    box = [x - 10, y - 7, x + 10, y + 7]
                    tup = i >= 6
                    rows.append(raw("note_16th", *box, voice_slot="1"))
                    e = event(f"t{i}{'u' if top else 'l'}", x, y)
                    e.update(type="16th", duration="1/4", voice="1")
                    target.append((x, y, 200 + i * 2 + (0 if top else 1), e, {"group": i, "bbox": box}))
            if not missing_label:
                rows.append(raw("tupletNum", 304.0, 20.0, 316.0, 34.0, conf=0.99))
            rows.append(raw("beam", 280.0, 40.0, 355.0, 44.0, conf=0.99))
            boxes = [[0.0, 0.0, 80.0, 150.0], [80.0, 0.0, 450.0, 150.0], [450.0, 0.0, 600.0, 150.0]]
            measures = [base0, target, base2]
            for entries in measures:
                producer._assign_measure_onsets(entries, height)
            return rows, measures, boxes

        rows, measures, boxes = fixture()
        changed = producer._reconcile_single_beamed_tuplet_groups(measures, rows, boxes, width, height)
        self.assertEqual(changed, {1})
        tuplet_rows = [e[3] for e in measures[1] if e[3].get("tuplet") is not None]
        self.assertEqual(len(tuplet_rows), 6)
        self.assertTrue(all(e["tuplet"] == {"actual": 3, "normal": 2} and e["duration"] == "1/6" and e["type"] == "16th" for e in tuplet_rows))
        ordered = producer._assign_measure_onsets(measures[1], height)
        self.assertEqual(ordered[-1]["onset"], "11/6")
        self.assertEqual(sorted((e["onset"] for e in ordered if e.get("tuplet")), key=Fraction), ["3/2", "3/2", "5/3", "5/3", "11/6", "11/6"])

        rows2, measures2, boxes2 = fixture(missing_label=True)
        self.assertEqual(producer._reconcile_single_beamed_tuplet_groups(measures2, rows2, boxes2, width, height), set())
        self.assertTrue(all(e[3].get("tuplet") is None for e in measures2[1]))

    def test_multiple_beamed_chord_tuplet_groups_share_measure_residual_with_all_gates(self):
        from fractions import Fraction
        width, height = 600.0, 140.0

        def fixture(*, labels=(True, True), one_beam=False,
                    second_group_columns=3, extra_member=False,
                    member_voice_bad=False, ordinary_duration_none=False):
            rows = []

            def plain(prefix, x0, index0):
                entries = []
                for j in range(8):
                    x = x0 + 8 * j
                    box = [x - 10, 83.0, x + 10, 97.0]
                    rows.append(raw("note_16th", *box, voice_slot="1"))
                    e = event(f"{prefix}{j}", x, 90.0)
                    e.update(type="16th", duration="1/4", voice="1")
                    entries.append((x, 90.0, index0 + j, e, None))
                return entries

            base0 = plain("a", 20.0, 0)
            base2 = plain("b", 480.0, 100)
            target = []
            index = 200
            # Four ordinary chord columns: each ends the ordinary part at 1.
            for gi, x in enumerate((100.0, 130.0, 160.0, 190.0)):
                for k, y in enumerate((90.0, 115.0)):
                    box = [x - 10, y - 7, x + 10, y + 7]
                    rows.append(raw("note_16th", *box, voice_slot="1"))
                    e = event(f"o{gi}{k}", x, y)
                    e.update(type="16th", duration="1/4", voice="1")
                    if ordinary_duration_none and gi == 0 and k == 0:
                        e["duration"] = None
                    target.append((x, y, index, e, {"group": gi, "bbox": box}))
                    index += 1
            group1 = (260.0, 290.0, 320.0)
            group2 = tuple(370.0 + 30.0 * i for i in range(second_group_columns))
            groups = (group1, group2)
            beams = []
            for gid, cols in enumerate(groups):
                beam_left, beam_right = cols[0] - 10.0, cols[-1] + 8.0
                beams.append((beam_left, 40.0, beam_right, 44.0))
                if gid == 1 and one_beam:
                    continue
                rows.append(raw("beam", *beams[-1], conf=0.99))
                if labels[gid]:
                    center = (cols[0] + cols[-1]) / 2.0
                    rows.append(raw("tupletNum", center - 6.0, 20.0, center + 6.0, 34.0, conf=0.99))
                for cj, x in enumerate(cols):
                    for k, y in enumerate((90.0, 115.0)):
                        box = [x - 10, y - 7, x + 10, y + 7]
                        rows.append(raw("note_16th", *box, voice_slot="1"))
                        e = event(f"t{gid}{cj}{k}", x, y)
                        e.update(type="16th", duration="1/4", voice="1")
                        if member_voice_bad and gid == 0 and cj == 0 and k == 0:
                            e["voice"] = "2"
                        target.append((x, y, index, e, {
                            "group": len((100.0, 130.0, 160.0, 190.0)) + sum(len(g) for g in groups[:gid]) + cj,
                            "bbox": box,
                        }))
                        index += 1
                if gid == 1 and extra_member:
                    x = cols[-1]
                    box = [x - 10, 108.0, x + 10, 122.0]
                    rows.append(raw("note_16th", *box, voice_slot="1"))
                    e = event("extra", x, 115.0)
                    e.update(type="16th", duration="1/4", voice="1")
                    target.append((x, 115.0, index, e, {
                        "group": 4 + len(group1) + len(cols) - 1,
                        "bbox": box,
                    }))
                    index += 1
            if one_beam:
                rows.append(raw("beam", beams[0][0], 40.0, beams[1][2], 44.0, conf=0.99))
            boxes = [[0.0, 0.0, 80.0, 140.0], [80.0, 0.0, 460.0, 140.0], [460.0, 0.0, 600.0, 140.0]]
            measures = [base0, target, base2]
            for entries in measures:
                producer._assign_measure_onsets(entries, height)
            return rows, measures, boxes

        rows, measures, boxes = fixture()
        changed = producer._reconcile_single_beamed_tuplet_groups(
            measures, rows, boxes, width, height,
        )
        self.assertEqual(changed, {1})
        tuplet_rows = [entry[3] for entry in measures[1] if entry[3].get("tuplet") is not None]
        self.assertEqual(len(tuplet_rows), 12)
        self.assertTrue(all(
            e["type"] == "16th" and e["duration"] == "1/6"
            and e["tuplet"] == {"actual": 3, "normal": 2} and e["voice"] == "1"
            for e in tuplet_rows
        ))
        ordered = producer._assign_measure_onsets(measures[1], height)
        self.assertEqual(max(Fraction(e["onset"]) for e in ordered), Fraction(11, 6))
        self.assertEqual(
            sorted(Fraction(e["onset"]) for e in ordered if e.get("tuplet")),
            sorted(Fraction(s) for s in ("1", "7/6", "4/3", "3/2", "5/3", "11/6") for _ in range(2)),
        )
        # Two ordinary chord heads at onset zero mean the ordinary end is
        # still one quarter, not two; every group shares that one residual.
        self.assertEqual(
            sorted(Fraction(e["onset"]) for e in ordered if not e.get("tuplet")),
            sorted(Fraction(s) for s in ("0", "1/4", "1/2", "3/4") for _ in range(2)),
        )
        for label, kwargs in {
            "only_first_label_second_group_unlabelled": {"labels": (True, False)},
            "one_beam_cannot_own_two_labels": {"one_beam": True},
            "second_group_four_columns": {"second_group_columns": 4},
            "extra_chord_member": {"extra_member": True},
            "voice_mismatch_in_member": {"member_voice_bad": True},
            "ordinary_duration_missing": {"ordinary_duration_none": True},
        }.items():
            with self.subTest(label=label):
                rows2, measures2, boxes2 = fixture(**kwargs)
                before = sorted((
                    (entry[3].get("type"), entry[3].get("duration"), entry[3].get("tuplet"))
                    for entry in measures2[1]
                ), key=repr)
                self.assertEqual(
                    producer._reconcile_single_beamed_tuplet_groups(
                        measures2, rows2, boxes2, width, height,
                    ),
                    set(),
                )
                after = sorted((
                    (entry[3].get("type"), entry[3].get("duration"), entry[3].get("tuplet"))
                    for entry in measures2[1]
                ), key=repr)
                self.assertEqual(after, before)
                self.assertTrue(all(entry[3].get("tuplet") is None for entry in measures2[1]))

    def test_vertical_adjacent_second_head_split_requires_pixel_cap_and_plain_natural_event(self):
        import tempfile
        from PIL import Image
        import io
        width, height = 240, 190
        widths = [12, 16, 18, 20, 21, 21, 22, 22, 22, 21, 20, 19, 17, 15, 12, 8]

        def fixture(*, short_target=False, cap_widths=(15, 18, 20),
                    target_width=21.8, baseline_count=3, target_conf=0.987,
                    target_cls="note_16th", stem_dir="<na>", voice_slot="1",
                    dots="<na>", grace="<na>", target_alter=0,
                    event_type="16th", event_duration="1/4",
                    event_tuplet=None):
            dark = set()
            rows = []

            def draw_body(x0):
                for i, wd in enumerate(widths):
                    for x in range(int(x0), int(x0) + wd):
                        dark.add((x, 136 + i))

            baselines = []
            for bi in range(baseline_count):
                bx = 60.0 + 50.0 * bi
                draw_body(bx)
                baseline = raw(
                    "note_16th", bx, 136.0, bx + 21.5, 151.5, conf=0.997,
                    staff_position="-6", stem_dir="<na>", grace="<na>",
                    dots="<na>", voice_slot="1",
                )
                rows.append(baseline)
                baselines.append(baseline)
            tx = 20.0
            draw_body(tx)
            if short_target:
                target_top, target_bottom = 136.0, 151.5
            else:
                target_top, target_bottom = 132.2, 152.0
                for i, wd in enumerate(cap_widths):
                    for x in range(int(tx), int(tx) + wd):
                        dark.add((x, 133 + i))
            target_raw = raw(
                target_cls, tx, target_top, tx + target_width, target_bottom,
                conf=target_conf, staff_position="-6", stem_dir=stem_dir,
                grace=grace, dots=dots, voice_slot=voice_slot,
            )
            rows.append(target_raw)
            e = event("n001", tx + 10.0, 142.0)
            bbox = [tx / width, target_top / height,
                    (tx + target_width) / width, target_bottom / height]
            e.update(
                step="C", alter=target_alter, octave=4, type=event_type,
                duration=event_duration, voice="1", grace=False,
                tuplet=event_tuplet, bbox=bbox,
            )
            candidate = {"group": 0, "bbox": [tx, target_top, tx + target_width, target_bottom]}
            entries = [(tx + 10.0, 142.0, 0, e, candidate)]
            raw_by_event = {"n001": target_raw}
            png = gray_png(width, height, dark)
            return rows, entries, raw_by_event, png, e, target_raw, baselines

        def run(**kwargs):
            from PIL import Image
            import io
            rows, entries, raw_by_event, png, e, target_raw, baselines = fixture(**kwargs)
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "vertical-second-head.png"
                path.write_bytes(png)
                with Image.open(path) as opened:
                    pixels = opened.convert("L").tobytes()
                proof = producer._vertically_overlapping_adjacent_second_head_evidence(
                    target_raw, rows, pixels, width, height,
                )
                changed = producer._reconcile_vertically_overlapping_adjacent_second_heads(
                    [entries], rows, raw_by_event, path, width, height,
                )
            return proof, changed, entries, e, target_raw, baselines

        proof, changed, entries, existing, target_raw, baselines = run()
        self.assertIsNotNone(proof)
        self.assertEqual(proof["baseline_count"], 3)
        self.assertEqual(proof["target_cap_ink"], 53)
        self.assertEqual(proof["cap_row_count"], 3)
        self.assertEqual(changed, {0})
        self.assertEqual(len(entries), 2)
        ordered = producer._assign_measure_onsets(entries, height)
        self.assertEqual([(x["step"], x["octave"]) for x in ordered], [("D", 4), ("C", 4)])
        self.assertTrue(all(
            x["type"] == "16th" and x["duration"] == "1/4" and x["onset"] == "0"
            and x["voice"] == "1" and x["alter"] == 0 and x["tuplet"] is None
            for x in ordered
        ))
        upper, lower = ordered
        self.assertEqual((upper["id"], lower["id"]), ("n002", "n001"))
        self.assertEqual((upper["kind"], upper["grace"]), ("note", False))
        self.assertLess(upper["bbox"][1], lower["bbox"][1])
        self.assertEqual(target_raw["cls"], "note_16th")
        self.assertEqual(target_raw["conf"], 0.987)
        # A normal single baseline blob does not itself qualify.
        rows, entries, raw_by_event, png, e, target_raw, baselines = fixture()
        with Image.open(io.BytesIO(png)) as opened:
            pixels = opened.convert("L").tobytes()
        for baseline in baselines:
            self.assertIsNone(producer._vertically_overlapping_adjacent_second_head_evidence(
                baseline, rows, pixels, width, height,
            ))
        for label, kwargs in {
            "short_single_head": {"short_target": True},
            "tall_box_but_only_9_cap_pixels": {"cap_widths": (3, 3, 3)},
            "wide_box_like_staff_artifact": {"target_width": 35.0},
            "too_few_same_position_baselines": {"baseline_count": 1},
            "low_confidence_target": {"target_conf": 0.4},
            "raw32_not_this_gate": {"target_cls": "note_32nd"},
            "stem_direction_present": {"stem_dir": "up"},
            "voice_slot_not_1": {"voice_slot": "2"},
            "dotted_raw": {"dots": "1"},
            "explicit_grace": {"grace": "acc"},
        }.items():
            with self.subTest(label=label):
                p, changed, entries, existing, target_raw, baselines = run(**kwargs)
                self.assertIsNone(p)
                self.assertEqual(changed, set())
                self.assertEqual(len(entries), 1)
                self.assertEqual((existing["step"], existing["octave"], existing["type"]), ("C", 4, "16th"))
        for label, kwargs in {
            "altered_base_pitch_not_natural": {"target_alter": 1},
            "rhythm_not_concrete_raw_16th_quarter": {"event_type": "eighth", "event_duration": "1/2"},
            "existing_tuplet": {"event_tuplet": {"actual": 3, "normal": 2}},
        }.items():
            with self.subTest(label=label):
                p, changed, entries, existing, target_raw, baselines = run(**kwargs)
                self.assertIsNotNone(p)
                self.assertEqual(changed, set())
                self.assertEqual(len(entries), 1)

    def test_barline_end_falls_back_only_to_a_clearly_nearest_nearby_closing_barline(self):
        rows = [
            raw("barLine_single", 40, 10, 48, 60),
            raw("barLine_single", 96, 10, 104, 60),
            raw("barLine_single", 398, 10, 402, 60),
        ]
        # Existing tight alignment is retained.
        self.assertEqual(producer._barline_end_for([0, 10, 98, 60], rows), "single")
        # A measure frame ending 9 px before its closing barline is accepted
        # when that barline is unique and within 10% of the measure width.
        self.assertEqual(producer._barline_end_for([0, 10, 109, 60], rows), "single")
        # Far barline: outside the frame-edge tolerance, stay fail-closed.
        self.assertEqual(producer._barline_end_for([0, 10, 140, 60], rows), "unknown")
        # Equal nearest candidates stay fail-closed rather than choosing a class.
        tied = rows + [raw("barLine_double", 118, 10, 126, 60)]
        self.assertEqual(producer._barline_end_for([0, 10, 111, 60], tied), "unknown")

    def test_raw_final_barline_is_corrected_to_double_only_for_two_thin_strokes(self):
        def image_with(strokes: list[tuple[int, int]]) -> bytes:
            dark = set()
            for x0, x1 in strokes:
                for y in range(10, 51):
                    for x in range(x0, x1 + 1):
                        dark.add((x, y))
            return gray_png(120, 60, dark)

        with tempfile.TemporaryDirectory() as tmp:
            thin = Path(tmp) / "two-thin.png"
            thin.write_bytes(image_with([(60, 61), (68, 69)]))
            thin_row = [raw("barLine_final", 58, 8, 72, 52)]
            self.assertEqual(
                producer._barline_end_for([0, 8, 65, 52], thin_row, thin),
                "double",
            )
            self.assertEqual(
                producer._barline_end_for([0, 8, 65, 52], thin_row),
                "final",
            )

            thick = Path(tmp) / "thin-thick.png"
            thick.write_bytes(image_with([(60, 61), (68, 75)]))
            thick_row = [raw("barLine_final", 58, 8, 78, 52)]
            self.assertEqual(
                producer._barline_end_for([0, 8, 69, 52], thick_row, thick),
                "final",
            )

            one_stroke = Path(tmp) / "one-stroke.png"
            one_stroke.write_bytes(image_with([(60, 61)]))
            self.assertEqual(
                producer._barline_end_for([0, 8, 65, 52], thin_row, one_stroke),
                "final",
            )


    def test_unboxed_high_pair_admits_top_band_overlap_but_rejects_one_pixel_sag(self):
        width, height = float(producer.DETECTOR_WIDTH), 120.0

        def pixel_event(eid, x, step, onset):
            item = event(eid, 0, 0)
            item.update(
                bbox=[(x - 10) / width, 32 / height, (x + 10) / width, 48 / height],
                step=step, octave=6, duration="1/8", type="32nd",
                onset=onset, voice="1",
            )
            return item

        def run(events, pixels, tmp):
            image = Path(tmp) / "system.png"
            image.write_bytes(gray_png(producer.DETECTOR_WIDTH, 120, pixels))
            rows = [
                raw("measure", 0, 42, 2380, 95),
                raw("beam", 85, 40, 175, 44, conf=0.99),
                raw("note_32nd", 90, 32, 110, 48, voice_slot="1"),
                raw("note_32nd", 130, 32, 150, 48, voice_slot="1"),
            ]
            return producer.project_semantics(
                line(events), rows,
                [candidate(i, item["bbox"][0] * width + 10, 40, i)
                 for i, item in enumerate(events)],
                width=width, height=height, image_path=image,
            )

        pair = [
            pixel_event("n001", 100, "D", "0"),
            pixel_event("n002", 140, "C", "1/8"),
        ]
        with tempfile.TemporaryDirectory() as tmp:
            # The arc's bottom is inside the top notehead band by only a few
            # pixels, as in p000-s01.  It is still a thin, curved, isolated
            # component over a beam and is recovered with measured direction.
            curved = {
                (x, 33 + round(5 * ((x - 128) / 32) ** 2))
                for x in range(96, 161)
            } | {
                (x, 34 + round(5 * ((x - 128) / 32) ** 2))
                for x in range(96, 161)
            }
            out = run(pair, curved, tmp)
            measure = out["measures"][0]
            by_id = {item["id"]: item for item in measure["events"]}
            self.assertIn(producer.UNBOXED_HIGH_ARC_SLUR_WARNING, measure["warnings"])
            self.assertEqual(by_id["n001"]["slur"], {
                "start": True, "stop": False, "kind": "legato", "direction": "above",
            })
            self.assertEqual(by_id["n002"]["slur"], {
                "start": False, "stop": True, "kind": "legato", "direction": "above",
            })

            # A one-pixel centre sag can also look bare-margin fragment-like;
            # it is not a confidently bowed slur (real p011-s01 false pair).
            flat = {(x, 33) for x in range(110, 150)} | {(125, 32)}
            out = run(pair, flat, tmp)
            self.assertNotIn(
                producer.UNBOXED_HIGH_ARC_SLUR_WARNING,
                out["measures"][0]["warnings"],
            )
            self.assertTrue(all(e["slur"] is None for e in out["measures"][0]["events"]))

    def test_three_note_legato_accepts_below_arc_and_beam_rounding(self):
        def case(*, below: bool = False, beam_overlap: bool = False):
            events = []
            for eid, x, y, step, onset in (
                ("n001", 100, 60, "G", "0"),
                ("n002", 150, 50, "A", "1/9"),
                ("n003", 185, 60, "G", "2/9"),
            ):
                item = event(eid, x, y)
                item.update(
                    step=step, octave=5, duration="1/9", type="32nd",
                    onset=onset, voice="1",
                )
                events.append(item)
            candidates = [candidate(
                i, item["bbox"][0] * W + 10,
                (item["bbox"][1] + item["bbox"][3]) * 0.5 * H, i,
            ) for i, item in enumerate(events)]
            rows = [
                raw("meterSig_4_4", 10, 10, 30, 90),
                raw("measure", 0, 20, 1000, 95),
                raw("note_32nd", 90, 52, 110, 68, voice_slot="1"),
                raw("note_32nd", 140, 42, 160, 58, voice_slot="1"),
                raw("note_32nd", 175, 52, 195, 68, voice_slot="1"),
                raw("beam", 90, 30, 198, 40, conf=0.999),
                raw("curve", 106, 72 if below else 10, 190,
                    82 if below else (30.5 if beam_overlap else 20), conf=0.756),
            ]
            return producer.project_semantics(
                line(events), rows, candidates, width=W, height=H,
            )

        for name, kwargs, direction in (
            ("below_same_outer_pitch", {"below": True}, "below"),
            ("high_beam_box_rounding", {"beam_overlap": True}, "above"),
        ):
            with self.subTest(name=name):
                out = case(**kwargs)
                measure = out["measures"][0]
                by_id = {e["id"]: e for e in measure["events"]}
                self.assertEqual(by_id["n001"]["slur"], {
                    "start": True, "stop": False, "kind": "legato",
                    "direction": direction,
                })
                self.assertIsNone(by_id["n002"]["slur"])
                self.assertEqual(by_id["n003"]["slur"], {
                    "start": False, "stop": True, "kind": "legato",
                    "direction": direction,
                })
                self.assertFalse(any(
                    u["id"].startswith("sem-curve-") for u in out["uncertainties"]
                ))

    def test_cross_barline_above_arc_selects_top_chord_endpoints_only(self):
        def case(*, same_pitch: bool = False, nonadjacent: bool = False):
            first_top = event("n001", 445, 70)
            first_low = event("n002", 430, 82)
            second_top = event("n003", 620, 60)
            second_low = event("n004", 620, 82)
            for item, step, octave, onset in (
                (first_top, "B", 3, "7/4"), (first_low, "A", 3, "7/4"),
                (second_top, "B" if same_pitch else "D", 4 if not same_pitch else 3, "0"),
                (second_low, "A", 3, "0"),
            ):
                item.update(
                    step=step, octave=octave, type="16th",
                    duration="1/4", onset=onset, voice="1",
                )
            measures = [[first_top, first_low], [second_top, second_low]]
            boxes = [[0, 20, 500, 95], [500, 20, 1000, 95]]
            if nonadjacent:
                empty = event("n005", 800, 40)
                empty.update(step="E", octave=5, type="quarter", duration="1",
                             onset="0", voice="1")
                measures.insert(1, [empty])
                boxes = [[0, 20, 330, 95], [330, 20, 660, 95],
                         [660, 20, 1000, 95]]
                first_top.update(bbox=[(445 - 10) / W, (70 - 8) / H,
                                       (445 + 10) / W, (70 + 8) / H])
                first_low.update(bbox=[(430 - 10) / W, (82 - 8) / H,
                                       (430 + 10) / W, (82 + 8) / H])
                second_top.update(bbox=[(800 - 10) / W, (60 - 8) / H,
                                        (800 + 10) / W, (60 + 8) / H])
                second_low.update(bbox=[(800 - 10) / W, (82 - 8) / H,
                                        (800 + 10) / W, (82 + 8) / H])
            curve = raw("curve", 410, 10, 650 if nonadjacent else 640, 25, conf=0.9)
            uncertainties = []
            slurs, ties, _ = producer._project_curves(
                measures, [curve], boxes, W, H, uncertainties,
            )
            return measures, (slurs, ties), uncertainties

        measures, result, uncertainties = case()
        self.assertEqual(result, ({0}, set()))
        first_top, first_low = measures[0]
        second_top, second_low = measures[1]
        self.assertEqual(first_top["slur"], {
            "start": True, "stop": False, "kind": "legato", "direction": "above",
        })
        self.assertIsNone(first_low["slur"])
        self.assertEqual(second_top["slur"], {
            "start": False, "stop": True, "kind": "legato", "direction": "above",
        })
        self.assertIsNone(second_low["slur"])
        self.assertEqual(uncertainties, [])

        for name, kwargs in {"same_pitch": {"same_pitch": True},
                             "nonadjacent": {"nonadjacent": True}}.items():
            with self.subTest(name=name):
                measures, (slurs, ties), uncertainties = case(**kwargs)
                self.assertEqual((slurs, ties), (set(), set()))
                self.assertTrue(all(e["slur"] is None for m in measures for e in m))
                self.assertEqual(len(uncertainties), 1)


    def test_open_high_arc_emits_one_sided_slur_only_at_opposite_system_boundaries(self):
        def pair(onset, top_step, top_octave, x):
            top = event("top", x, 60)
            low = event("low", x - 18, 68)
            for item, step, octave, inner_x in (
                (top, top_step, top_octave, x),
                (low, "A", 3, x - 18),
            ):
                item.update(
                    step=step, octave=octave, type="16th",
                    duration="1/4", onset=onset, voice="1",
                    bbox=[(inner_x - 10) / W, (item["bbox"][1] * H - 10) / H,
                          (inner_x + 10) / W, (item["bbox"][3] * H + 10) / H],
                )
            return top, low

        top_o, low_o = pair("7/4", "B", 3, 950)
        boxes = [[0, 20, 500, 95], [500, 20, 1000, 95]]
        uncertainties = []
        measures = [[], [top_o, low_o]]
        slurs, ties, _ = producer._project_curves(
            measures, [raw("curve", 945, 10, 1000, 25, conf=0.9)],
            boxes, W, H, uncertainties,
        )
        self.assertEqual((slurs, ties), ({1}, set()))
        self.assertEqual(top_o["slur"], {
            "start": True, "stop": False, "kind": "legato", "direction": "above",
        })
        self.assertIsNone(low_o["slur"])
        self.assertEqual(len(uncertainties), 0)

        top_i, low_i = pair("0", "D", 4, 70)
        measures = [[top_i, low_i], []]
        slurs, ties, _ = producer._project_curves(
            measures, [raw("curve", 0, 10, 90, 25, conf=0.9)],
            boxes, W, H, uncertainties,
        )
        self.assertEqual((slurs, ties), ({0}, set()))
        self.assertEqual(top_i["slur"], {
            "start": False, "stop": True, "kind": "legato", "direction": "above",
        })
        self.assertIsNone(low_i["slur"])
        self.assertIsNone(top_i["tie"])
        self.assertIsNone(low_i["tie"])
        self.assertEqual([u for u in uncertainties if u["id"].startswith("sem-curve-")], [])

    def test_open_boundary_tie_arcs_split_stacked_chord_and_emit_one_sided_endpoints(self):
        width, height = float(producer.DETECTOR_WIDTH), 120.0

        def note(eid, x, y, step, octave, onset, duration):
            item = event(eid, 0, 0)
            item.update(
                step=step, octave=octave, duration=duration, type="half",
                onset=onset, voice="1",
                bbox=[(x - 10) / width, (y - 8) / height,
                      (x + 10) / width, (y + 8) / height],
            )
            return item

        # A single merged raw curve box contains two stacked chord arcs.  The
        # normalized ink must split them and attach each to its own notehead;
        # both start flags are one-sided, never fabricated as a complete tie.
        top = note("n001", 2240, 40, "A", 6, "0", "2")
        low = note("n002", 2240, 70, "E", 6, "0", "2")
        dark = {
            (x, y)
            for x in range(2250, 2336)
            for y in list(range(22, 28)) + list(range(52, 58))
        }
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "stacked-ties.png"
            path.write_bytes(gray_png(int(width), int(height), dark))
            uncertainties = []
            events = [top, low]
            result = producer._project_curves(
                [[], events],
                [raw("curve", 2241, 20, 2361, 58, conf=0.95)],
                [[0, 20, 1940, 100], [1940, 20, 2360, 100]],
                width, height, uncertainties, image_path=path,
            )
            self.assertEqual((result[0], result[1]), (set(), {1}))
            self.assertEqual(events[0]["tie"], {
                "start": True, "stop": False, "direction": "above",
            })
            self.assertEqual(events[1]["tie"], {
                "start": True, "stop": False, "direction": "above",
            })
            self.assertEqual(uncertainties, [])

        # A single incoming arc at the first measure yields only the stop-side
        # evidence for its onset-zero notehead.
        incoming = note("n001", 90, 40, "A", 3, "0", "2")
        dark = {
            (x, y)
            for x in range(20, 86)
            for y in range(22, 28)
        }
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "incoming-tie.png"
            path.write_bytes(gray_png(int(width), int(height), dark))
            uncertainties = []
            events = [incoming]
            result = producer._project_curves(
                [events, []],
                [raw("curve", 12, 20, 92, 28, conf=0.95)],
                [[0, 20, 1000, 100], [1000, 20, 2360, 100]],
                width, height, uncertainties, image_path=path,
            )
            self.assertEqual((result[0], result[1]), (set(), {0}))
            self.assertEqual(events[0]["tie"], {
                "start": False, "stop": True, "direction": "above",
            })
            self.assertEqual(uncertainties, [])


class TupletBracketTests(unittest.TestCase):
    def test_bracket_uses_raw_hooks_and_only_top_clipped_ink_fallback(self):
        width, height = 1000.0, 100.0

        def tuplet_event(event_id, x, onset, measure_no):
            return {
                "id": event_id, "kind": "note", "step": "C", "alter": 0,
                "octave": 4, "duration": "1/3", "type": "eighth", "dots": 0,
                "rest": False, "grace": False, "voice": "1", "staff": 1,
                "onset": onset, "tie": None, "slur": None,
                "tuplet": {"actual": 3, "normal": 2}, "notehead": None,
                "finger_left": None, "finger_right": None, "tech": None,
                "bbox": [(x - 5) / width, 0.5, (x + 5) / width, 0.6],
                "confidence": 0.9,
            }

        measures = [
            {"number": 1, "events": [
                tuplet_event("a1", 100, "0", 1),
                tuplet_event("a2", 200, "1/3", 1),
                tuplet_event("a3", 300, "2/3", 1),
                tuplet_event("b1", 500, "1", 1),
                tuplet_event("b2", 600, "4/3", 1),
                tuplet_event("b3", 700, "5/3", 1),
            ]},
            {"number": 2, "events": [
                tuplet_event("c1", 740, "0", 2),
                tuplet_event("c2", 780, "1/3", 2),
                tuplet_event("c3", 820, "2/3", 2),
            ]},
        ]
        dark = {(x, 2) for x in range(736, 825)}
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "tuplet-brackets.png"
            path.write_bytes(gray_png(int(width), int(height), dark))
            producer._annotate_tuplet_bracket_fields(
                measures,
                [
                    raw("spanEnd_tl", 90, 0, 100, 20),
                    raw("spanEnd_tr", 300, 0, 310, 20),
                ],
                image_path=path, width=width, height=height,
            )
        self.assertTrue(all(e["tuplet"]["bracket"] for e in measures[0]["events"][:3]))
        self.assertFalse(any(e["tuplet"]["bracket"] for e in measures[0]["events"][3:]))
        self.assertTrue(all(e["tuplet"]["bracket"] for e in measures[1]["events"]))


if __name__ == "__main__":
    unittest.main()


class GraceSlashTests(unittest.TestCase):
    """RFC-2026-012: grace slash comes only from local crop pixel geometry."""

    W = 200
    H = 120
    SPACING = 14

    def _png(self, *, stem_up: bool, slash_len: int, stub_len: int = 0,
             neighbor_notehead: bool = False, flag_blob: bool = False) -> tuple[bytes, int, int, list[dict]]:
        width, height = self.W, self.H
        dark: set[tuple[int, int]] = set()
        for line_y in range(20, height, self.SPACING):
            for x in range(width):
                dark.add((x, line_y))
                dark.add((x, line_y + 1))
        bx0, by0, bx1, by1 = 100, 56, 112, 66
        # Filled grace notehead.
        for y in range(by0, by1 + 1):
            for x in range(bx0, bx1 + 1):
                dark.add((x, y))
        raw_rows: list[dict] = [
            raw("note_eighth", bx0, by0, bx1, by1, grace="acc"),
        ]
        if stem_up:
            for y in range(30, by0 + 1):
                dark.add((bx1, y)); dark.add((bx1 - 1, y))
            sx, sx_lo = bx1, bx1 - 1
            if slash_len:
                # '/' slash through the stem: lower-left to upper-right.
                x0 = sx - slash_len
                y0 = by0 - 2
                for i in range(slash_len):
                    x, y = x0 + i, y0 - i
                    for dy in (0, 1):
                        for dx in (0, 1):
                            dark.add((x + dx, y + dy))
            if stub_len:
                x0 = sx - stub_len
                y0 = by1
                for i in range(stub_len):
                    dark.add((x0 + i, y0))
                    dark.add((x0 + i, y0 + 1))
            if flag_blob:
                # Flag-like solid curl to the right of the notehead/stem top.
                for y in range(28, 44):
                    for x in range(bx1 + 2, bx1 + 10):
                        if abs(x - (bx1 + 5)) + abs(y - 36) <= 6:
                            dark.add((x, y))
                raw_rows.append(raw("flag", bx1 + 2, 28, bx1 + 10, 44))
        else:
            for y in range(by1 + 1, 92):
                dark.add((bx0, y)); dark.add((bx0 + 1, y))
            sx = bx0
            if slash_len:
                # '\' slash through the stem: upper-left to lower-right.
                x0 = sx - slash_len
                y0 = by0 + 2
                for i in range(slash_len):
                    x, y = x0 + i, y0 + i
                    for dy in (0, 1):
                        for dx in (0, 1):
                            dark.add((x + dx, y + dy))
            if stub_len:
                x0 = sx - stub_len
                y0 = by1 - 2
                for i in range(stub_len):
                    dark.add((x0 + i, y0))
                    dark.add((x0 + i, y0 + 1))
            if flag_blob:
                for y in range(78, 94):
                    for x in range(sx + 3, sx + 11):
                        if abs(x - (sx + 6)) + abs(y - 86) <= 6:
                            dark.add((x, y))
                raw_rows.append(raw("flag", sx + 3, 78, sx + 11, 94))
        if neighbor_notehead:
            # Ordinary sounding note to the left with its own stem and beam.
            for y in range(58, 70):
                for x in range(70, 86):
                    if ((x - 78) / 8.0) ** 2 + ((y - 64) / 6.0) ** 2 <= 1.0:
                        dark.add((x, y))
            for y in range(40, 64):
                dark.add((85, y)); dark.add((86, y))
            for x in range(66, 160):
                for y in (38, 39):
                    dark.add((x, y))
            raw_rows.append(raw("note_16th", 70, 58, 86, 70, conf=0.99))
            raw_rows.append(raw("beam", 66, 38, 160, 39, conf=0.99))
        # A raw accidental box away from the grace slash must not disturb it.
        raw_rows.append(raw("accid_sharp", 40, 45, 52, 73, conf=0.99))
        return gray_png(width, height, dark), width, height, raw_rows

    def _event(self, grace: bool = True, kind: str = "note") -> dict:
        return {
            "id": "g1", "kind": kind, "step": "C", "alter": 0, "octave": 5,
            "duration": "0", "type": "eighth", "dots": 0, "rest": False,
            "grace": grace, "voice": "1", "staff": 1, "onset": "0",
            "tie": None, "slur": None, "tuplet": None, "notehead": None,
            "finger_left": None, "finger_right": None, "tech": None,
            "bbox": [100 / self.W, 56 / self.H, 112 / self.W, 66 / self.H],
            "confidence": 0.9,
        }

    def _classify(self, *, grace: bool = True, **kwargs) -> dict:
        blob, width, height, raw_rows = self._png(**kwargs)
        event = self._event(grace=grace)
        self.assertNotIn("grace_slash", event)
        measures = [{"number": 1, "events": [event]}]
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "grace.png"
            path.write_bytes(blob)
            producer._annotate_grace_slash_fields(
                measures, raw_rows, image_path=path, width=float(width), height=float(height),
            )
        return event

    def test_slashed_grace_true_for_down_and_up_stems(self):
        self.assertIs(True, self._classify(stem_up=False, slash_len=13)["grace_slash"])
        self.assertIs(True, self._classify(stem_up=True, slash_len=13)["grace_slash"])

    def test_unslashed_grace_and_short_stub_are_false(self):
        self.assertIs(False, self._classify(stem_up=False, slash_len=0)["grace_slash"])
        self.assertIs(False, self._classify(stem_up=True, slash_len=0)["grace_slash"])
        # A short tick beside the notehead is not a full staff-space slash.
        self.assertIs(False, self._classify(stem_up=False, slash_len=0, stub_len=4)["grace_slash"])
        self.assertIs(False, self._classify(stem_up=True, slash_len=0, stub_len=4)["grace_slash"])

    def test_neighbor_note_beam_and_flag_do_not_create_a_slash(self):
        self.assertIs(False, self._classify(
            stem_up=False, slash_len=0, neighbor_notehead=True, flag_blob=True,
        )["grace_slash"])
        self.assertIs(False, self._classify(
            stem_up=True, slash_len=0, neighbor_notehead=True, flag_blob=True,
        )["grace_slash"])

    def test_non_grace_event_never_gets_a_value(self):
        event = self._classify(grace=False, stem_up=False, slash_len=13)
        self.assertNotIn("grace_slash", event)
        self.assertIsNone(event.get("grace_slash"))


class GraceSlashResidualGateTests(unittest.TestCase):
    """D-115 / RFC-2026-027: recover only the residual tip of an occluded slash."""

    W = 200
    H = 120
    SPACING = 14
    BBOX = (100, 56, 112, 66)

    def _glyph(self, *, tip=(), stem=True, flag=True):
        width, height = self.W, self.H
        bx0, by0, bx1, by1 = self.BBOX
        dark: set[tuple[int, int]] = set()
        for line_y in range(20, height, self.SPACING):
            for x in range(width):
                dark.add((x, line_y)); dark.add((x, line_y + 1))
        for y in range(by0, by1 + 1):
            for x in range(bx0, bx1 + 1):
                dark.add((x, y))
        raw_rows: list[dict] = [raw("note_eighth", bx0, by0, bx1, by1, grace="acc")]
        if stem:
            for y in range(30, by0 + 1):
                dark.add((bx1, y)); dark.add((bx1 - 1, y))
        if flag:
            for y in range(30, 44):
                for x in range(bx1 + 2, bx1 + 9):
                    if abs(x - (bx1 + 5)) + abs(y - 37) <= 5:
                        dark.add((x, y))
            raw_rows.append(raw("flag", bx1 + 2, 30, bx1 + 9, 44))
        for x, y in tip:
            dark.add((x, y))
        return gray_png(width, height, dark), width, height, raw_rows

    def _event(self, eid: str = "residual-1", grace: bool = True) -> dict:
        bx0, by0, bx1, by1 = self.BBOX
        return {
            "id": eid, "kind": "note", "step": "C", "alter": 0, "octave": 5,
            "duration": "0", "type": "eighth", "dots": 0, "rest": False,
            "grace": grace, "voice": "1", "staff": 1, "onset": "0",
            "tie": None, "slur": None, "tuplet": None, "notehead": None,
            "finger_left": None, "finger_right": None, "tech": None,
            "bbox": [bx0 / self.W, by0 / self.H, bx1 / self.W, by1 / self.H],
            "confidence": 0.9,
        }

    def _classify(self, *, tip=(), stem=True, flag=True, grace=True, eid="residual-1"):
        blob, width, height, raw_rows = self._glyph(tip=tip, stem=stem, flag=flag)
        event = self._event(eid=eid, grace=grace)
        measures = [{"number": 1, "events": [event]}]
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "residual-grace.png"
            path.write_bytes(blob)
            producer._annotate_grace_slash_fields(
                measures, raw_rows, image_path=path,
                width=float(width), height=float(height),
            )
        return event

    def test_residual_tip_flips_slashed_grace_even_through_arbitrary_id(self):
        # The tip sits 0.5-1.6 staff spaces past the notehead on the flag side.
        event = self._classify(tip=[(103, 44), (104, 44), (103, 45), (104, 45)],
                               eid="not-a-truth-id")
        self.assertIs(True, event["grace_slash"])

    def test_unslashed_grace_has_no_residual_and_stays_false(self):
        self.assertIs(False, self._classify()["grace_slash"])

    def test_horizontal_and_vertical_remnants_are_rejected(self):
        # A two-pixel-high horizontal rule spans a full 0.75 staff space in one row.
        self.assertIs(False, self._classify(
            tip=[(x, y) for y in (44, 45) for x in range(98, 110)],
        )["grace_slash"])
        # A vertical stroke spans many rows but only one column.
        self.assertIs(False, self._classify(
            tip=[(104, y) for y in range(38, 49)],
        )["grace_slash"])

    def test_tip_must_stay_outside_the_stem_band_and_inside_the_band(self):
        # Too close to the stem (within the excluded stem band).
        self.assertIs(False, self._classify(
            tip=[(110, 44), (111, 44), (110, 45), (111, 45)],
        )["grace_slash"])
        # Farther from the notehead than the 1.6-staff-space band.
        self.assertIs(False, self._classify(
            tip=[(103, 31), (104, 31), (103, 32), (104, 32)],
        )["grace_slash"])

    def test_residual_function_is_false_without_a_tip_or_outside_the_band(self):
        from PIL import Image

        for tip, expected in (
            ((), False),
            ([(103, 44), (104, 44), (103, 45), (104, 45)], True),
            ([(103, 31), (104, 31), (103, 32), (104, 32)], False),
        ):
            blob, width, height, raw_rows = self._glyph(tip=tip)
            event = self._event(eid="residual-direct")
            raw_boxes, accid_boxes = producer._grace_slash_raw_boxes(raw_rows, 1.0)
            with tempfile.TemporaryDirectory() as tmp:
                path = Path(tmp) / "grace.png"
                path.write_bytes(blob)
                with Image.open(path) as opened:
                    pixels = opened.convert("L").tobytes()
            self.assertIs(expected, producer._grace_slash_residual_evidence(
                event, raw_boxes, accid_boxes, pixels, width, height,
            ))

    def test_residual_gate_is_only_consulted_when_primary_is_false(self):
        event = self._event(eid="residual-2")
        with mock.patch.object(
            producer, "_grace_slash_evidence", return_value=True,
        ):
            with mock.patch.object(
                producer, "_grace_slash_residual_evidence",
            ) as residual:
                with tempfile.TemporaryDirectory() as tmp:
                    path = Path(tmp) / "grace.png"
                    blob, width, height, raw_rows = self._glyph()
                    path.write_bytes(blob)
                    producer._annotate_grace_slash_fields(
                        [{"number": 1, "events": [event]}], raw_rows,
                        image_path=path, width=float(width), height=float(height),
                    )
                residual.assert_not_called()
        self.assertIs(True, event["grace_slash"])


class DynamicFieldTests(unittest.TestCase):
    """RFC-2026-013: printed dynamics come from normalized-crop pixel geometry."""

    W = 500
    H = 150
    STAFF_TOP = 20.0
    STAFF_BOTTOM = 80.0  # spacing = 15px

    def _rect(self, dark: set[tuple[int, int]], x0: int, y0: int, x1: int, y1: int) -> None:
        for y in range(y0, y1):
            for x in range(x0, x1):
                dark.add((x, y))

    def _add_glyph(
        self, dark: set[tuple[int, int]], x0: int, y0: int, x1: int, y1: int,
        mode: str = "",
    ) -> None:
        """Two touching components (one-column gap) so wide glyphs keep runs < 30px."""
        w = x1 - x0
        if not mode:
            mode = "f" if w < 28 else "fff"
        if mode == "f":
            self._rect(dark, x0, y0, x1, y1)
            return
        left_x1 = x0 + w - 4
        right_x0 = left_x1 + 1
        if mode == "fff":
            self._rect(dark, x0, y0, left_x1, y1)
        else:
            # "mf": the m half is short; only the f half reaches full glyph height.
            self._rect(dark, x0, y0, left_x1, y0 + 9)
        self._rect(dark, right_x0, y0, x1, y1)

    def _run(self, glyphs: list[tuple[int, int, int, int]], raw_rows: list[dict],
             columns: list[tuple[float, list[dict]]] | None = None,
             wide_mode: str = "fff") -> tuple[list[dict], list[dict]]:
        dark: set[tuple[int, int]] = set()
        for x0, y0, x1, y1 in glyphs:
            self._add_glyph(dark, x0, y0, x1, y1, wide_mode if x1 - x0 >= 28 else "f")
        events: list[dict] = []
        measures: list[dict] = []
        if columns is not None:
            for cx, cols in columns:
                for ev in cols:
                    events.append(ev)
            measures.append({"number": 1, "events": events})
        else:
            for index, (x0, y0, x1, y1) in enumerate(glyphs):
                if x0 == 0 and y0 == 0 and x1 <= 4 and y1 <= 4:
                    continue
                events.append({
                    "id": f"n{index}", "kind": "note", "step": "C", "alter": 0,
                    "octave": 5, "duration": "1", "type": "quarter", "dots": 0,
                    "rest": False, "grace": False, "voice": "1", "staff": 1,
                    "onset": str(index), "tie": None, "slur": None, "tuplet": None,
                    "notehead": None, "finger_left": None, "finger_right": None,
                    "tech": None, "confidence": 0.9,
                    "bbox": [((x0 + x1) / 2 - 4) / self.W, 0.1,
                             ((x0 + x1) / 2 + 4) / self.W, 0.2],
                })
            measures.append({"number": 1, "events": events})
        uncertainties: list[dict] = []
        blob = gray_png(self.W, self.H, dark)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "dynamic.png"
            path.write_bytes(blob)
            producer._annotate_dynamic_fields(
                measures, raw_rows, image_path=path,
                width=float(self.W), height=float(self.H),
                staff_top=self.STAFF_TOP, staff_bottom=self.STAFF_BOTTOM,
                extra_uncertainties=uncertainties,
            )
        return events, uncertainties

    def _event(self, eid: str, cx: float) -> dict:
        return {
            "id": eid, "kind": "note", "step": "C", "alter": 0, "octave": 5,
            "duration": "1", "type": "quarter", "dots": 0, "rest": False,
            "grace": False, "voice": "1", "staff": 1, "onset": "0", "tie": None,
            "slur": None, "tuplet": None, "notehead": None, "finger_left": None,
            "finger_right": None, "tech": None, "confidence": 0.9,
            "bbox": [(cx - 4) / self.W, 0.1, (cx + 4) / self.W, 0.2],
        }

    def test_narrow_f_and_wide_fff_bind_to_first_non_rest_event_only(self):
        glyphs = [(100, 110, 116, 132), (250, 110, 282, 132)]
        first = self._event("n1", 108.0)
        chord = self._event("n2", 108.0)
        second = self._event("n3", 266.0)
        events, uncertainties = self._run(
            glyphs, [], columns=[(108.0, [first, chord]), (266.0, [second])],
        )
        self.assertEqual("f", first["dynamic"])
        self.assertNotIn("dynamic", chord)
        self.assertEqual("fff", second["dynamic"])
        self.assertEqual([], uncertainties)

    def test_wide_glyph_uses_confident_raw_mf_but_not_low_confidence_mf(self):
        glyphs = [(100, 110, 132, 132)]
        event = self._event("n1", 116.0)
        raw_mf = [raw("dynam_mf", 100, 110, 132, 132, conf=0.96)]
        events, _ = self._run(glyphs, raw_mf, columns=[(116.0, [event])])
        self.assertEqual("mf", event["dynamic"])

        glyphs = [(100, 110, 132, 132)]
        event = self._event("n1", 116.0)
        raw_low = [raw("dynam_mf", 100, 110, 132, 132, conf=0.49)]
        self._run(glyphs, raw_low, columns=[(116.0, [event])])
        self.assertEqual("fff", event["dynamic"])

    def test_pixel_density_separates_mf_from_fff_without_raw(self):
        glyphs = [(100, 110, 132, 132)]
        event = self._event("n1", 116.0)
        self._run(glyphs, [], columns=[(116.0, [event])], wide_mode="mf")
        self.assertEqual("mf", event.get("dynamic"))
        event = self._event("n1", 116.0)
        self._run(glyphs, [], columns=[(116.0, [event])], wide_mode="fff")
        self.assertEqual("fff", event.get("dynamic"))

    def test_conflicting_candidates_for_one_column_stay_null_and_record_uncertainty(self):
        glyphs = [(100, 110, 116, 132), (112, 110, 128, 132)]
        event = self._event("n1", 114.0)
        _, uncertainties = self._run(glyphs, [], columns=[(114.0, [event])])
        # Two distinct glyph groups both map to the same event column: do not guess.
        glyphs = [(95, 110, 111, 132), (115, 110, 131, 132)]
        event = self._event("n1", 113.0)
        _, uncertainties = self._run(glyphs, [], columns=[(113.0, [event])])
        self.assertNotIn("dynamic", event)
        self.assertTrue(any(str(u.get("id", "")).startswith("sem-dynamic-conflict-") for u in uncertainties))

    def test_candidate_without_unique_column_stays_null_and_records_uncertainty(self):
        glyphs = [(100, 110, 116, 132)]
        event = self._event("n1", 250.0)
        _, uncertainties = self._run(glyphs, [], columns=[(250.0, [event])])
        self.assertNotIn("dynamic", event)
        self.assertTrue(any(str(u.get("id", "")).startswith("sem-dynamic-unmatched-") for u in uncertainties))

    def test_long_horizontal_rule_is_removed_and_in_text_row_rejected(self):
        # Glyph touching a pedal rule is still recovered after the rule is removed.
        glyphs = [(100, 110, 116, 132)]
        dark = set()
        for x0, y0, x1, y1 in glyphs:
            self._add_glyph(dark, x0, y0, x1, y1)
        for x in range(100, 165):
            dark.add((x, 109))
        event = self._event("n1", 108.0)
        blob = gray_png(self.W, self.H, dark)
        uncertainties: list[dict] = []
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "dynamic.png"
            path.write_bytes(blob)
            producer._annotate_dynamic_fields(
                [{"number": 1, "events": [event]}], [], image_path=path,
                width=float(self.W), height=float(self.H),
                staff_top=self.STAFF_TOP, staff_bottom=self.STAFF_BOTTOM,
            )
        self.assertEqual("f", event.get("dynamic"))

        # A row where ink fills most columns in the glyph band is text/rule-like.
        dark = set()
        for y in range(110, 132, 4):
            for x in range(100, 132):
                dark.add((x, y))
        for x in range(0, self.W):
            dark.add((x, 121))
        event = self._event("n1", 116.0)
        blob = gray_png(self.W, self.H, dark)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "dynamic.png"
            path.write_bytes(blob)
            producer._annotate_dynamic_fields(
                [{"number": 1, "events": [event]}], [], image_path=path,
                width=float(self.W), height=float(self.H),
                staff_top=self.STAFF_TOP, staff_bottom=self.STAFF_BOTTOM,
            )
        self.assertNotIn("dynamic", event)

    def test_missing_image_or_staff_geometry_leaves_events_unchanged(self):
        event = self._event("n1", 108.0)
        measures = [{"number": 1, "events": [event]}]
        producer._annotate_dynamic_fields(
            measures, [], image_path=None, width=float(self.W), height=float(self.H),
            staff_top=self.STAFF_TOP, staff_bottom=self.STAFF_BOTTOM,
        )
        self.assertNotIn("dynamic", event)
        producer._annotate_dynamic_fields(
            [{"number": 1, "events": [event]}], [], image_path=Path("/nonexistent.png"),
            width=float(self.W), height=float(self.H),
            staff_top=None, staff_bottom=None,
        )
        self.assertNotIn("dynamic", event)


class FingerRightFieldTests(unittest.TestCase):
    """Rank-7 printed right-finger glyphs: p/i/m/a geometry and voice-1 binding."""

    W = 500
    H = 110
    STAFF_TOP = 20.0
    STAFF_BOTTOM = 80.0  # spacing = 15px

    def _rect(self, dark: set[tuple[int, int]], x0: int, y0: int, x1: int, y1: int) -> None:
        for y in range(y0, y1):
            for x in range(x0, x1):
                dark.add((x, y))

    def _add(self, dark: set[tuple[int, int]], symbol: str, cx: int) -> None:
        if symbol == "i":
            self._rect(dark, cx - 2, 33, cx + 1, 46)   # narrow stem, 13px tall
            self._rect(dark, cx - 2, 28, cx + 1, 31)   # dot, 2px antialias gap above
        elif symbol == "a":
            self._rect(dark, cx - 7, 31, cx + 7, 46)   # 14x15 (~0.93 spacing)
        elif symbol == "m":
            self._rect(dark, cx - 10, 31, cx + 10, 46)  # 20x15 (~1.33 spacings)
        elif symbol == "p":
            self._rect(dark, cx - 6, 24, cx - 2, 46)   # left stem + descender
            self._rect(dark, cx - 2, 24, cx + 6, 28)   # top bowl bar
            self._rect(dark, cx + 2, 28, cx + 6, 36)   # bowl right side
            self._rect(dark, cx - 2, 36, cx + 6, 40)   # bowl bottom bar
        else:
            raise AssertionError(symbol)

    def _event(self, eid: str, cx: float, voice: str = "1") -> dict:
        return {
            "id": eid, "kind": "note", "step": "C", "alter": 0, "octave": 5,
            "duration": "1", "type": "quarter", "dots": 0, "rest": False,
            "grace": False, "voice": voice, "staff": 1, "onset": "0", "tie": None,
            "slur": None, "tuplet": None, "notehead": None, "finger_left": None,
            "finger_right": None, "tech": None, "confidence": 0.9,
            "bbox": [(cx - 4) / self.W, 0.1, (cx + 4) / self.W, 0.2],
        }

    def _run(self, glyphs: list[tuple[str, int]], events: list[dict]):
        dark: set[tuple[int, int]] = set()
        for symbol, cx in glyphs:
            self._add(dark, symbol, cx)
        extra: list[dict] = []
        blob = gray_png(self.W, self.H, dark)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "finger-top.png"
            path.write_bytes(blob)
            producer._annotate_finger_right_fields(
                [{"number": 1, "events": events}], image_path=path,
                width=float(self.W), height=float(self.H),
                staff_top=self.STAFF_TOP, staff_bottom=self.STAFF_BOTTOM,
                extra_uncertainties=extra,
            )
        return extra

    def test_p_i_m_a_all_recognized_only_on_their_voice1_notes(self):
        glyphs = [("p", 80), ("i", 150), ("m", 220), ("a", 290)]
        events = [self._event("n1", 80), self._event("n2", 150),
                  self._event("n3", 220), self._event("n4", 290)]
        extra = self._run(glyphs, events)
        self.assertEqual(["p", "i", "m", "a"], [e.get("finger_right") for e in events])
        self.assertEqual([], extra)

    def test_chord_member_is_selected_by_its_own_notehead_not_column_first(self):
        glyphs = [("i", 150)]
        first = self._event("n1", 140)  # chord main notehead
        second = self._event("n2", 150)  # target E5-like member, same onset
        extra = self._run(glyphs, [first, second])
        self.assertIsNone(first.get("finger_right"))
        self.assertEqual("i", second.get("finger_right"))
        self.assertEqual([], extra)

    def test_voice2_bass_cannot_steal_a_finger_from_the_voice1_note(self):
        glyphs = [("i", 150)]
        bass = self._event("n1", 150, voice="2")
        upper = self._event("n2", 156, voice="1")  # within 0.69 spacing of the glyph
        extra = self._run(glyphs, [bass, upper])
        self.assertIsNone(bass.get("finger_right"))
        self.assertEqual("i", upper.get("finger_right"))
        self.assertEqual([], extra)

    def test_no_unique_voice1_target_stays_null_and_records_uncertainty(self):
        glyphs = [("i", 102)]
        left = self._event("n1", 100)
        right = self._event("n2", 104)  # both equally near; no tie-break is guessed
        extra = self._run(glyphs, [left, right])
        self.assertIsNone(left.get("finger_right"))
        self.assertIsNone(right.get("finger_right"))
        self.assertTrue(any(str(u.get("id", "")).startswith("sem-finger-right-unmatched-") for u in extra))

    def test_two_glyphs_for_one_note_conflict_and_stay_null(self):
        glyphs = [("i", 96), ("i", 104)]
        event = self._event("n1", 100)  # both candidates within tolerance
        extra = self._run(glyphs, [event])
        self.assertIsNone(event.get("finger_right"))
        self.assertTrue(any(str(u.get("id", "")).startswith("sem-finger-right-conflict-") for u in extra))

    def test_accent_and_left_finger_digits_are_not_right_fingers(self):
        dark: set[tuple[int, int]] = set()
        self._rect(dark, 50, 32, 64, 44)   # solid 14x12 block in accent height band
        self._rect(dark, 250, 28, 259, 47)  # printed "1" proportions 9x19
        self._rect(dark, 350, 28, 363, 46)  # printed "4" proportions 13x18
        extra: list[dict] = []
        blob = gray_png(self.W, self.H, dark)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "non-fingers.png"
            path.write_bytes(blob)
            producer._annotate_finger_right_fields(
                [{"number": 1, "events": [self._event("n1", 57), self._event("n2", 254),
                                          self._event("n3", 357)]}],
                image_path=path, width=float(self.W), height=float(self.H),
                staff_top=self.STAFF_TOP, staff_bottom=self.STAFF_BOTTOM,
                extra_uncertainties=extra,
            )
        # These shapes must not be classified; no event receives a value.
        self.assertEqual([], [u for u in extra if str(u.get("id", "")).startswith("sem-finger-right-")])

    def test_missing_context_or_staff_geometry_leaves_null(self):
        event = self._event("n1", 150)
        measures = [{"number": 1, "events": [event]}]
        producer._annotate_finger_right_fields(
            measures, image_path=None, width=float(self.W), height=float(self.H),
            staff_top=self.STAFF_TOP, staff_bottom=self.STAFF_BOTTOM,
        )
        self.assertIsNone(event.get("finger_right"))
        producer._annotate_finger_right_fields(
            measures, image_path=Path("/nonexistent.png"), width=float(self.W),
            height=float(self.H), staff_top=None, staff_bottom=None,
        )
        self.assertIsNone(event.get("finger_right"))


class BelowStaffFingerRowTests(unittest.TestCase):
    """RFC-2026-024: below-staff italic i/m rows vs printed dynamics f/fff."""

    W = 900
    H = 200
    STAFF_TOP = 20.0
    STAFF_BOTTOM = 80.0  # spacing = 15 px
    ROW_TOP = 100
    ROW_H = 23  # 1.53 spacings; measured on p003-s02..s04 1.47..1.60

    def _rect(self, dark, x0, x1, y0=None, y1=None):
        y0 = self.ROW_TOP if y0 is None else y0
        y1 = (self.ROW_TOP + self.ROW_H) if y1 is None else y1
        for y in range(y0, y1):
            for x in range(x0, x1):
                dark.add((x, y))

    def _add_pair(self, dark, x, *, gap=2):
        # measured i width 0.80..1.20 sp, m width 1.67..2.20 sp at 180 ink.
        self._rect(dark, x, x + 15)
        self._rect(dark, x + 15 + gap, x + 15 + gap + 26)
        return x + 15 + gap + 26

    def _event(self, eid, cx):
        return {
            "id": eid, "kind": "note", "step": "C", "alter": 0, "octave": 5,
            "duration": "1", "type": "quarter", "dots": 0, "rest": False,
            "grace": False, "voice": "1", "staff": 1, "onset": "0", "tie": None,
            "slur": None, "tuplet": None, "notehead": None, "finger_left": None,
            "finger_right": None, "tech": None, "confidence": 0.9,
            "bbox": [(cx - 4) / self.W, 0.1, (cx + 4) / self.W, 0.2],
        }

    def _write(self, tmp, dark, gray=None):
        path = Path(tmp) / "below-row.png"
        path.write_bytes(gray_png(self.W, self.H, dark, gray))
        return path

    def _pixels(self, path):
        from PIL import Image

        with Image.open(path) as opened:
            gray = opened.convert("L")
            return gray.tobytes()

    def test_single_adjacent_i_m_pair_is_rejected(self):
        dark = set()
        self._add_pair(dark, 100)
        with tempfile.TemporaryDirectory() as tmp:
            path = self._write(tmp, dark)
            rows = producer._below_staff_finger_rows(
                self._pixels(path), self.W, self.H, self.STAFF_BOTTOM, 15.0,
            )
        self.assertEqual([], rows)

    def test_real_f_fff_with_large_gap_is_not_a_finger_row_and_stays_dynamic(self):
        dark = set()
        self._rect(dark, 100, 116)   # f: 1.07 sp wide
        self._rect(dark, 151, 180)   # fff: 1.93 sp wide, 2.33 sp gap after f
        events = [self._event("n1", 108.0), self._event("n2", 165.5)]
        with tempfile.TemporaryDirectory() as tmp:
            path = self._write(tmp, dark)
            rows = producer._below_staff_finger_rows(
                self._pixels(path), self.W, self.H, self.STAFF_BOTTOM, 15.0,
            )
            self.assertEqual([], rows)
            producer._annotate_dynamic_fields(
                [{"number": 1, "events": events}], [], image_path=path,
                width=float(self.W), height=float(self.H),
                staff_top=self.STAFF_TOP, staff_bottom=self.STAFF_BOTTOM,
            )
            producer._annotate_finger_right_fields(
                [{"number": 1, "events": events}], image_path=None,
                width=float(self.W), height=float(self.H),
                staff_top=self.STAFF_TOP, staff_bottom=self.STAFF_BOTTOM,
                dynamic_image_path=path,
            )
        self.assertEqual("f", events[0].get("dynamic"))
        self.assertEqual("fff", events[1].get("dynamic"))
        self.assertIsNone(events[0].get("finger_right"))
        self.assertIsNone(events[1].get("finger_right"))

    def test_two_adjacent_pairs_confirm_row_bind_i_m_and_drop_their_dynamics(self):
        dark = set()
        self._add_pair(dark, 100, gap=2)   # i center 107.5, m center 130.0
        self._add_pair(dark, 260, gap=2)   # i center 267.5, m center 290.0
        self._rect(dark, 500, 516, 150, 173)  # unrelated true f  (row y=150..173)
        self._rect(dark, 600, 629, 150, 173)  # unrelated true fff, 5.6 sp gap
        events = [
            self._event("n1", 107.5), self._event("n2", 130.0),
            self._event("n3", 267.5), self._event("n4", 290.0),
            self._event("n5", 508.0), self._event("n6", 614.5),
        ]
        measures = [{"number": 1, "events": events}]
        extra = []
        with tempfile.TemporaryDirectory() as tmp:
            path = self._write(tmp, dark)
            rows = producer._below_staff_finger_rows(
                self._pixels(path), self.W, self.H, self.STAFF_BOTTOM, 15.0,
            )
            self.assertEqual(2, rows[0]["pairs"])
            self.assertEqual(["i", "m", "i", "m"], [g["symbol"] for g in rows[0]["glyphs"]])
            producer._annotate_dynamic_fields(
                measures, [], image_path=path, width=float(self.W),
                height=float(self.H), staff_top=self.STAFF_TOP,
                staff_bottom=self.STAFF_BOTTOM, extra_uncertainties=extra,
            )
            self.assertIsNone(events[0].get("dynamic"))
            self.assertIsNone(events[1].get("dynamic"))
            self.assertEqual("f", events[4].get("dynamic"))
            self.assertEqual("fff", events[5].get("dynamic"))
            producer._annotate_finger_right_fields(
                measures, image_path=None, width=float(self.W),
                height=float(self.H), staff_top=self.STAFF_TOP,
                staff_bottom=self.STAFF_BOTTOM, extra_uncertainties=extra,
                dynamic_image_path=path,
            )
        self.assertEqual(["i", "m", "i", "m"], [e.get("finger_right") for e in events[:4]])
        self.assertIsNone(events[4].get("finger_right"))
        self.assertIsNone(events[5].get("finger_right"))
        self.assertEqual([], extra)

    def test_watermark_touched_m_is_recovered_by_row_limited_180_threshold(self):
        dark = set()
        self._add_pair(dark, 100, gap=2)
        self._add_pair(dark, 260, gap=2)
        gray = {}
        # The faint watermark stem inside the first m and down below it (gray
        # 210): at the top-band 220 threshold this joins the glyph; the
        # row-limited below-staff reader uses 180 so the m box stays 26 px.
        for y in range(112, 150):
            for x in range(136, 140):
                gray[(x, y)] = 210
        events = [
            self._event("n1", 107.5), self._event("n2", 130.0),
            self._event("n3", 267.5), self._event("n4", 290.0),
        ]
        with tempfile.TemporaryDirectory() as tmp:
            path = self._write(tmp, dark, gray)
            rows = producer._below_staff_finger_rows(
                self._pixels(path), self.W, self.H, self.STAFF_BOTTOM, 15.0,
            )
        self.assertEqual(1, len(rows))
        glyphs = rows[0]["glyphs"]
        self.assertEqual(["i", "m", "i", "m"], [g["symbol"] for g in glyphs])
        first_m = glyphs[1]
        self.assertEqual(26, first_m["x1"] - first_m["x0"])
        self.assertLess(glyphs[0]["x0"], first_m["x0"])
        self.assertFalse(any(g["y1"] > self.ROW_TOP + self.ROW_H for g in glyphs))

    def test_p003_s02_like_band_cover_status_is_unchanged(self):
        # s02 prints a dense i/m row: its ink covers 32.3% of the 2380 px band
        # (> 0.30), so the dynamics were already rejected by the existing
        # band_cover rule before this slice (0 extra in p003-s02).  This
        # synthetic band keeps the same dense-row property (7 pairs = 14
        # glyphs covering 31.9% of the 900 px band).
        dark = set()
        for index in range(7):
            self._add_pair(dark, 40 + index * 105, gap=2)
        events = [self._event(f"n{index}", 107.5 + index * 105) for index in range(7)]
        measures = [{"number": 1, "events": events}]
        with tempfile.TemporaryDirectory() as tmp:
            path = self._write(tmp, dark)
            rows = producer._below_staff_finger_rows(
                self._pixels(path), self.W, self.H, self.STAFF_BOTTOM, 15.0,
            )
            self.assertEqual(7, rows[0]["pairs"])
            self.assertEqual(14, len(rows[0]["glyphs"]))
            producer._annotate_dynamic_fields(
                measures, [], image_path=path, width=float(self.W),
                height=float(self.H), staff_top=self.STAFF_TOP,
                staff_bottom=self.STAFF_BOTTOM,
            )
            self.assertTrue(all(e.get("dynamic") is None for e in events))
            # Restore the pre-RFC-2026-024 behaviour (no confirmed row): the
            # dense row is still rejected by band_cover > 0.30.
            with mock.patch.object(producer, "_below_staff_finger_rows", return_value=[]):
                producer._annotate_dynamic_fields(
                    measures, [], image_path=path, width=float(self.W),
                    height=float(self.H), staff_top=self.STAFF_TOP,
                    staff_bottom=self.STAFF_BOTTOM,
                )
            self.assertTrue(all(e.get("dynamic") is None for e in events))


class BelowStaffAccentTests(unittest.TestCase):
    """RFC-2026-025: below-staff printed accent '>' and its context gate."""

    W = 900
    H = 220
    STAFF_TOP = 20.0
    STAFF_BOTTOM = 80.0  # spacing = 15 px

    def _line(self, dark, x0, y0, x1, y1, width=2):
        steps = max(abs(x1 - x0), abs(y1 - y0))
        for index in range(steps + 1):
            x = round(x0 + (x1 - x0) * index / float(steps))
            y = round(y0 + (y1 - y0) * index / float(steps))
            for dx in range(width):
                for dy in range(width):
                    dark.add((x + dx, y + dy))

    def _accent(self, dark, x0=150, x1=207, y0=120, y1=141):
        mid = (y0 + y1) / 2.0
        self._line(dark, x0, y0, x1, mid)
        self._line(dark, x0, y1, x1, mid)
        return (x0 + x1) / 2.0

    def _crescendo(self, dark, x0=222, x1=700, y0=119, y1=141):
        mid = (y0 + y1) / 2.0
        self._line(dark, x0, mid, x1, y0)
        self._line(dark, x0, mid, x1, y1)

    def _event(self, eid, cx, *, voice="1", bottom=0.4, articulations=None):
        event = {
            "id": eid, "kind": "note", "rest": False, "voice": voice,
            "articulations": list(articulations) if articulations else None,
            "bbox": [
                (cx - 4) / self.W, bottom - 0.08,
                (cx + 4) / self.W, bottom,
            ],
        }
        return event

    def _write(self, tmp, dark):
        path = Path(tmp) / "below-accent.png"
        path.write_bytes(gray_png(self.W, self.H, dark))
        return path

    def _annotate(self, path, measures):
        extra = []
        producer._annotate_below_staff_accent_fields(
            measures, image_path=path, width=float(self.W),
            height=float(self.H), staff_top=self.STAFF_TOP,
            staff_bottom=self.STAFF_BOTTOM, extra_uncertainties=extra,
        )
        return extra

    def test_accent_before_independent_long_crescendo_binds_lowest_chord_note(self):
        dark = set()
        cx = self._accent(dark)
        self._crescendo(dark)
        upper = self._event("arbitrary-a", cx, bottom=0.32)
        lowest = self._event("arbitrary-b", cx, bottom=0.40)
        far = self._event("arbitrary-c", 600.0)
        measures = [{"number": 7, "events": [upper, lowest, far]}]
        with tempfile.TemporaryDirectory() as tmp:
            extra = self._annotate(self._write(tmp, dark), measures)
        self.assertEqual(["accent"], lowest.get("articulations"))
        self.assertIsNone(upper.get("articulations"))
        self.assertIsNone(far.get("articulations"))
        self.assertEqual([], extra)

    def test_standalone_short_diminuendo_stays_unclaimed(self):
        dark = set()
        cx = self._accent(dark)  # same size/orientation, no independent long crescendo
        event = self._event("short-hairpin-target", cx)
        measures = [{"number": 4, "events": [event]}]
        with tempfile.TemporaryDirectory() as tmp:
            extra = self._annotate(self._write(tmp, dark), measures)
        self.assertIsNone(event.get("articulations"))
        self.assertEqual([], extra)

    def test_single_note_without_accent_glyph_is_not_claimed(self):
        dark = set()
        self._crescendo(dark)
        event = self._event("solo", 128.5)
        measures = [{"number": 1, "events": [event]}]
        with tempfile.TemporaryDirectory() as tmp:
            extra = self._annotate(self._write(tmp, dark), measures)
        self.assertIsNone(event.get("articulations"))
        self.assertEqual([], extra)

    def test_two_columns_inside_tolerance_fail_closed_with_uncertainty(self):
        dark = set()
        self._accent(dark)
        self._crescendo(dark)
        left = self._event("left", 172.0)
        right = self._event("right", 185.0)
        measures = [{"number": 1, "events": [left, right]}]
        with tempfile.TemporaryDirectory() as tmp:
            extra = self._annotate(self._write(tmp, dark), measures)
        self.assertIsNone(left.get("articulations"))
        self.assertIsNone(right.get("articulations"))
        self.assertEqual(1, len(extra))
        self.assertIn("below-accent", extra[0]["id"])
        self.assertEqual("ambiguous", extra[0]["kind"])

    def test_mixed_voices_share_one_column_fail_closed(self):
        dark = set()
        cx = self._accent(dark)
        self._crescendo(dark)
        first = self._event("v1", cx, voice="1")
        second = self._event("v2", cx, voice="2", bottom=0.5)
        measures = [{"number": 1, "events": [first, second]}]
        with tempfile.TemporaryDirectory() as tmp:
            extra = self._annotate(self._write(tmp, dark), measures)
        self.assertIsNone(first.get("articulations"))
        self.assertIsNone(second.get("articulations"))
        self.assertEqual(1, len(extra))
        self.assertEqual("ambiguous", extra[0]["kind"])

class Voice2LedgerHalfRestTests(unittest.TestCase):
    """RFC-2026-028 / D-117, extended by AI-CAL-013 (slice192): a flat solid
    ledger-line block overlapping an onset-0 chord is a voice-2 half rest
    unless a note already sits at the same written staff position."""

    W = 400
    H = 160
    STAFF_TOP = 30.0
    STAFF_BOTTOM = 90.0   # spacing = 15 px
    BLOCK_CX = 261.0
    BLOCK_TOP = 94
    BLOCK_BOTTOM = 103
    CORE_LEFT = 253
    CORE_RIGHT = 268      # 16 px strong-ink core
    FRINGE = 3            # 22 px light-ink run
    CLEF = {"sign": "G", "line": 2, "octave_change": 0}

    def _note(self, eid, cx, cy, *, voice="1", kind="note", step="E",
              octave=4, type_="16th", duration="1/4", onset="0"):
        return {
            "id": eid, "kind": kind, "step": step if kind == "note" else None,
            "alter": 0 if kind == "note" else None,
            "octave": octave if kind == "note" else None,
            "duration": duration, "type": type_, "dots": 0,
            "rest": kind == "rest", "grace": False, "voice": voice, "staff": 1,
            "onset": onset, "tie": None, "slur": None, "tuplet": None,
            "notehead": None, "finger_left": None, "finger_right": None,
            "tech": None,
            "bbox": [
                (cx - 8) / self.W, (cy - 8) / self.H,
                (cx + 8) / self.W, (cy + 8) / self.H,
            ],
            "confidence": 0.99,
        }

    def _measures(self, *, with_voice2_half=True, with_chord=True):
        m0_events = []
        if with_voice2_half:
            m0_events.append(self._note(
                "n001", 60.0, 60.0, voice="2", step="A", octave=3,
                type_="half", duration="2",
            ))
        for index in range(1, 4):
            m0_events.append(self._note(
                f"r{index:03d}", 20.0 + 20.0 * index, 80.0,
                kind="rest", step=None, octave=None, type_="16th",
                duration="1/4",
            ))
        m1_events = []
        if with_chord:
            m1_events.append(self._note("n002", self.BLOCK_CX, 70.0))
            m1_events.append(self._note("n003", self.BLOCK_CX, 120.0))
        return [
            {"number": 1, "events": m0_events, "warnings": []},
            {"number": 2, "events": m1_events, "warnings": []},
        ]

    def _block_pixels(self, cx=BLOCK_CX, rows=(BLOCK_TOP, BLOCK_BOTTOM),
                      core_width=16, fringe=FRINGE):
        dark = set()
        gray_values = {}
        x0 = int(round(cx - core_width / 2.0))
        for y in range(rows[0], rows[1] + 1):
            for x in range(x0, x0 + core_width):
                dark.add((x, y))
            for x in range(x0 - fringe, x0):
                gray_values[(x, y)] = 180
            for x in range(x0 + core_width, x0 + core_width + fringe):
                gray_values[(x, y)] = 180
        return dark, gray_values

    def _draw(self, dark, gray_values, *, ledger=True, ledger_span=(240, 282)):
        if ledger:
            for y in (104, 105):
                for x in range(ledger_span[0], ledger_span[1] + 1):
                    dark.add((x, y))
        return gray_values

    def _run(self, measures, measure_boxes, *, image=True, dark=None,
             gray_values=None, raw_rows=None):
        if dark is None:
            dark, gray_values = self._block_pixels()
        if gray_values is None:
            gray_values = {}
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "voice2-ledger-rest.png"
            if image:
                path.write_bytes(gray_png(self.W, self.H, dark, gray_values))
            return producer._recover_voice2_ledger_half_rests(
                measures, measure_boxes, raw_rows or [],
                image_path=path if image else None,
                width=float(self.W), height=float(self.H),
                staff_top=self.STAFF_TOP, staff_bottom=self.STAFF_BOTTOM,
                clef=self.CLEF,
            )

    def _boxes(self):
        return [[0.0, 0.0, 150.0, float(self.H)],
                [150.0, 0.0, float(self.W), float(self.H)]]

    def test_flat_ledger_block_projects_voice2_half_rest(self):
        measures = self._measures()
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual({1}, recovered)
        self.assertEqual(3, len(measures[1]["events"]))
        rest = [e for e in measures[1]["events"] if e["id"] == "r004"][0]
        self.assertEqual("half", rest["type"])
        self.assertEqual("rest", rest["kind"])
        self.assertEqual("2", rest["duration"])
        self.assertEqual(0, rest["dots"])
        self.assertEqual("0", rest["onset"])
        self.assertEqual("2", rest["voice"])
        self.assertIs(True, rest["rest"])
        self.assertIs(False, rest["grace"])
        self.assertIsNone(rest["tuplet"])
        self.assertIsNone(rest["step"])
        self.assertIsNone(rest["alter"])
        self.assertIsNone(rest["octave"])
        self.assertEqual("r004", rest["id"])
        self.assertTrue(0.0 <= rest["confidence"] <= 1.0)
        self.assertAlmostEqual(
            self.CORE_LEFT - self.FRINGE, rest["bbox"][0] * self.W, places=3,
        )
        self.assertAlmostEqual(
            self.BLOCK_TOP, rest["bbox"][1] * self.H, places=3,
        )
        self.assertAlmostEqual(
            self.BLOCK_BOTTOM + 1, rest["bbox"][3] * self.H, places=3,
        )
        self.assertIn(producer.VOICE2_LEDGER_HALF_REST_WARNING,
                      measures[1]["warnings"])
        self.assertEqual(1, measures[1]["warnings"].count(
            producer.VOICE2_LEDGER_HALF_REST_WARNING,
        ))
        # At onset 0 the events stay vertically ordered with the rest between
        # the two chord notes.
        self.assertEqual(["n002", "r004", "n003"], [
            e["id"] for e in measures[1]["events"] if e["onset"] == "0"
        ])

    def test_notehead_at_the_block_staff_position_fails_closed(self):
        # A chord member already written at D4 is a notehead, not a rest: the
        # oval head of a normal D4 note has the same ledger-space footprint.
        measures = self._measures()
        measures[1]["events"] = [
            self._note("n002", self.BLOCK_CX, 70.0, step="D", octave=4),
            self._note("n003", self.BLOCK_CX, 120.0, step="A", octave=3),
        ]
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual(set(), recovered)
        self.assertEqual(2, len(measures[1]["events"]))

    def test_chord_not_at_onset_zero_fails_closed(self):
        measures = self._measures()
        for event in measures[1]["events"]:
            event["onset"] = "1/4"
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual(set(), recovered)

    def test_chord_only_has_to_overlap_the_block_x_range(self):
        # Two adjacent A3 noteheads (indented by 7 px from the block centre)
        # still form the onset-0 chord column the block sits on.
        measures = self._measures()
        measures[1]["events"] = [
            self._note("n002", self.BLOCK_CX - 7.0, 70.0, step="C",
                       octave=4),
            self._note("n003", self.BLOCK_CX + 7.0, 120.0, step="A",
                       octave=3),
        ]
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual({1}, recovered)

    def test_overlapping_raw_rest_row_does_not_veto_the_block(self):
        # The detector's own ambiguous rest_half row may exist (it was
        # suppressed downstream for a stemmed square); the pixel block, the
        # onset-0 chord and the absence of a same-staff-position note decide.
        measures = self._measures()
        raw_rows = [{
            "cls": "rest_half", "conf": 0.689,
            "xyxy": [250.0, 94.0, 272.0, 104.0],
            "attrs": {"voice_slot": "2"},
            "attr_p": {"voice_slot": 0.94},
        }]
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values, raw_rows=raw_rows)
        self.assertEqual({1}, recovered)

    def test_voice2_half_note_precedent_is_not_required(self):
        # AI-CAL-013: the pixel + chord-column evidence alone decides the
        # rest; the line no longer needs an independent voice-2 half note.
        measures = self._measures(with_voice2_half=False)
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual({1}, recovered)
        self.assertEqual(3, len(measures[1]["events"]))

    def test_voice2_quarter_precedent_does_not_change_the_block_gate(self):
        measures = self._measures()
        measures[0]["events"][0]["type"] = "quarter"
        measures[0]["events"][0]["duration"] = "1"
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual({1}, recovered)
        self.assertEqual(3, len(measures[1]["events"]))

    def test_measure_with_existing_voice2_event_fails_closed(self):
        measures = self._measures()
        measures[1]["events"].append(self._note(
            "r010", 200.0, 80.0, kind="rest", step=None, octave=None,
            type_="eighth", duration="1/2", voice="2", onset="0",
        ))
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual(set(), recovered)
        self.assertEqual(3, len(measures[1]["events"]))

    def test_missing_ledger_line_fails_closed(self):
        measures = self._measures()
        dark, gray_values = self._block_pixels()
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual(set(), recovered)
        self.assertEqual(2, len(measures[1]["events"]))

    def test_short_ledger_line_extension_fails_closed(self):
        measures = self._measures()
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values, ledger_span=(249, 274))
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual(set(), recovered)

    def test_tapered_notehead_shaped_core_fails_closed(self):
        measures = self._measures()
        dark = set()
        gray_values = {}
        # A round-ish head: the strong-ink core tapers instead of staying flat.
        widths = [8, 11, 14, 16, 18, 18, 16, 12, 8, 5]
        for offset, width in enumerate(widths):
            y = self.BLOCK_TOP + offset
            x0 = int(round(self.BLOCK_CX - width / 2.0))
            for x in range(x0, x0 + width):
                dark.add((x, y))
            for x in range(x0 - 2, x0):
                gray_values[(x, y)] = 180
            for x in range(x0 + width, x0 + width + 2):
                gray_values[(x, y)] = 180
        for y in (104, 105):
            for x in range(240, 283):
                dark.add((x, y))
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual(set(), recovered)

    def test_single_note_column_fails_closed(self):
        measures = self._measures()
        measures[1]["events"] = measures[1]["events"][:1]
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual(set(), recovered)

    def test_misaligned_block_fails_closed(self):
        measures = self._measures()
        dark, gray_values = self._block_pixels(cx=310.0)
        self._draw(dark, gray_values, ledger_span=(289, 331))
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual(set(), recovered)

    def test_overlapping_existing_rest_fails_closed(self):
        measures = self._measures()
        measures[1]["events"].append(self._note(
            "r010", self.BLOCK_CX, 100.0, kind="rest", step=None, octave=None,
            type_="quarter", duration="1", voice="1", onset="0",
        ))
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual(set(), recovered)

    def test_two_blocks_in_one_measure_fail_closed(self):
        measures = self._measures()
        # A second chord column so both blocks have independent chord context.
        measures[1]["events"].extend([
            self._note("n010", 320.0, 70.0),
            self._note("n011", 320.0, 120.0),
        ])
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        extra_dark, extra_gray = self._block_pixels(cx=320.0)
        dark |= extra_dark
        gray_values.update(extra_gray)
        for y in (104, 105):
            for x in range(299, 341):
                dark.add((x, y))
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual(set(), recovered)
        self.assertEqual(4, len(measures[1]["events"]))

    def test_missing_staff_or_image_fails_closed(self):
        measures = self._measures()
        self.assertEqual(set(), self._run(measures, self._boxes(), image=False))
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "voice2-ledger-rest.png"
            path.write_bytes(gray_png(self.W, self.H, dark, gray_values))
            self.assertEqual(set(), producer._recover_voice2_ledger_half_rests(
                measures, self._boxes(), [],
                image_path=path, width=float(self.W), height=float(self.H),
                staff_top=None, staff_bottom=self.STAFF_BOTTOM,
                clef=self.CLEF,
            ))

    def test_arbitrary_ids_are_projected_without_truth_lookup(self):
        measures = self._measures()
        for measure in measures:
            for index, event in enumerate(measure["events"]):
                event["id"] = f"not-a-truth-id-{index}"
            measure["number"] = 99
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        recovered = self._run(measures, self._boxes(), dark=dark,
                              gray_values=gray_values)
        self.assertEqual({1}, recovered)
        added = [e for e in measures[1]["events"] if e["id"].startswith("r")]
        self.assertEqual(1, len(added))
        self.assertEqual("r001", added[0]["id"])
        self.assertNotIn("p001", added[0]["id"])

    def test_projection_is_idempotent(self):
        measures = self._measures()
        dark, gray_values = self._block_pixels()
        self._draw(dark, gray_values)
        first = self._run(measures, self._boxes(), dark=dark,
                          gray_values=gray_values)
        second = self._run(measures, self._boxes(), dark=dark,
                           gray_values=gray_values)
        self.assertEqual({1}, first)
        self.assertEqual(set(), second)
        self.assertEqual(3, len(measures[1]["events"]))
        self.assertEqual(1, measures[1]["warnings"].count(
            producer.VOICE2_LEDGER_HALF_REST_WARNING,
        ))
