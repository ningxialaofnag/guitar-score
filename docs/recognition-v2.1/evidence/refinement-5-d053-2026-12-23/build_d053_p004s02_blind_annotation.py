#!/usr/bin/env python3
"""Freeze p004-s02's fresh four-reader image-only rhythm/voice annotation.

The readers saw only neutral crops derived from the frozen normalized scan.
They disagreed on how much of several top-clipped printed digits remained
visible.  Those raw reports are preserved verbatim.  Beam counts are
adjudicated from the normalized source pixels; the complete printed triplet
digits are adjudicated from the 600 dpi render of the original PDF page,
which contains the top of every group that the normalized line crop clipped.
No recognizer output is read or used.
"""
from __future__ import annotations

import hashlib
import json
import math
from pathlib import Path
from typing import Any

from PIL import Image, ImageDraw, ImageFont


HERE = Path(__file__).resolve().parent
AFTER = HERE / "artifacts/after-slice52"
SOURCE = HERE / "artifacts/after-slice46/raw-evidence/p004-s02.normalized.png"
PAGE_BAND = HERE / "artifacts/after-slice51/raw-evidence/p004-s02.orig600-page-band-y1500-2100.png"
MANIFEST = AFTER / "blind-input/manifest.json"
REPORTS = AFTER / "blind-reports"
CONTACT = AFTER / "raw-evidence/p004-s02.orig600-printed-3-contact-sheet-3x.png"
OUTPUT = HERE / "blind-rhythm-p004-s02.json"

SOURCE_SHA = "fcb7c00763c2d604fadf6088ce051ae7f5cdccc0f29846907bcc8f25e91a9211"
PAGE_BAND_SHA = "89e8911444557826d3ea26cda7a8c6d7f4baa2bb2b5ac9334fb12d549c4dfd74"
MANIFEST_SHA = "396db365ee2d2ed358f06040f635d4ad4144e1d68f2eea9496a207893b4664f9"
CONTACT_SHA = "674c5f3c9fae365581878409ce8489c2a763fe74a4e72a26f6ebc69d7257bbd8"
REPORT_SHA = {
    "blind-p004-m1-a": "7312b0988b00e9c19942bf31f0fc52cc11d40d1349a19b2e7cf802c998c1ea24",
    "blind-p004-m1-b": "5e6d727c378dd39ff55cb1d25eb797d528beb17f293fdcdc371b0fe12feec0ad",
    "blind-p004-m2-a": "f623ebea36ccf3746869a578f24768bee66462fcdf993ac040fe5ed51d373fa4",
    "blind-p004-m2-b": "da5bca493b77d36043218dbb47f4acf0471225117891e313515839bc26a68d7a",
}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def runs(values: list[int]) -> list[tuple[int, int, int]]:
    result: list[tuple[int, int, int]] = []
    start = None
    for index, value in enumerate(values + [0]):
        if value and start is None:
            start = index
        elif not value and start is not None:
            result.append((start, index - 1, index - start))
            start = None
    return result


def detect_beam_groups(gray: Image.Image) -> list[dict[str, Any]]:
    """Find thick, short horizontal beam runs and cluster them into 16 stacks."""
    width, height = gray.size
    pixel = gray.load()
    intervals: list[tuple[int, int, int]] = []
    for y in range(0, 125):
        row = [1 if pixel[x, y] < 128 else 0 for x in range(width)]
        for x0, x1, length in runs(row):
            if 60 <= length <= 130:
                intervals.append((x0, x1, y))

    parent = list(range(len(intervals)))

    def find(a: int) -> int:
        while parent[a] != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a

    def union(a: int, b: int) -> None:
        a, b = find(a), find(b)
        if a != b:
            parent[b] = a

    for i, (x0, x1, y) in enumerate(intervals):
        for j in range(i):
            a0, a1, ay = intervals[j]
            if abs(y - ay) > 1:
                continue
            overlap = max(0, min(x1, a1) - max(x0, a0) + 1)
            if overlap >= 0.7 * min(x1 - x0 + 1, a1 - a0 + 1):
                union(i, j)
    clusters: dict[int, list[tuple[int, int, int]]] = {}
    for index, interval in enumerate(intervals):
        clusters.setdefault(find(index), []).append(interval)

    bands: list[dict[str, Any]] = []
    for members in clusters.values():
        rows = sorted({y for _, _, y in members})
        if len(rows) < 4:
            continue
        bands.append(
            {
                "x0": min(x0 for x0, _, _ in members),
                "x1": max(x1 for _, x1, _ in members),
                "y0": min(rows),
                "y1": max(rows),
                "dark_rows": len(rows),
            }
        )

    # Three bands belonging to one chord group share essentially the same x span.
    by_x: list[list[dict[str, Any]]] = []
    for band in sorted(bands, key=lambda item: (item["x0"], item["y0"])):
        matched = None
        for group in by_x:
            gx0 = min(item["x0"] for item in group)
            gx1 = max(item["x1"] for item in group)
            overlap = max(0, min(band["x1"], gx1) - max(band["x0"], gx0) + 1)
            if overlap >= 0.95 * min(band["x1"] - band["x0"] + 1, gx1 - gx0 + 1):
                matched = group
                break
        if matched is None:
            by_x.append([band])
        else:
            matched.append(band)
    by_x.sort(key=lambda group: min(item["x0"] for item in group))
    return [
        {
            "ordinal": index + 1,
            "measure_ordinal": 1 if index < 8 else 2,
            "group_in_measure_ordinal": (index % 8) + 1,
            "x_span_normalized": [
                min(item["x0"] for item in group),
                max(item["x1"] for item in group),
            ],
            "beam_count": len(group),
            "row_bands_inclusive": [[item["y0"], item["y1"]] for item in sorted(group, key=lambda item: item["y0"])],
        }
        for index, group in enumerate(by_x)
    ]


def make_contact_sheet(page_band: Image.Image, groups: list[dict[str, Any]], gray: Image.Image) -> list[dict[str, Any]]:
    page_width = page_band.width
    source_width = gray.width
    band_gray = page_band.convert("L").load()
    rows: list[dict[str, Any]] = []
    for group in groups:
        x0, x1 = group["x_span_normalized"]
        center = round((x0 + x1) / 2.0 * page_width / source_width)
        y0 = y1 = None
        for start, end, _ in runs(
            [1 if any(band_gray[x, y] < 128 for x in range(center - 50, center + 51)) else 0 for y in range(280)]
        ):
            if 30 <= end - start + 1 <= 45:
                y0, y1 = start, end
                break
        if y0 is None or y1 is None:
            raise AssertionError(f"complete printed digit row band not found for group {group['ordinal']}")
        box = (center - 55, y0 - 8, center + 56, y1 + 9)
        dark = sum(
            1 for y in range(box[1], box[3]) for x in range(box[0], box[2]) if band_gray[x, y] < 128
        )
        rows.append(
            {
                "group_ordinal": group["ordinal"],
                "measure_ordinal": group["measure_ordinal"],
                "group_in_measure_ordinal": group["group_in_measure_ordinal"],
                "page_band_center_x": center,
                "digit_row_band_in_page_band": [y0, y1],
                "roi_in_page_band": list(box),
                "dark_lt128_pixels": dark,
                "visual_printed_digit": "3",
            }
        )

    cell_w, cell_h = 360, 260
    sheet = Image.new("RGB", (4 * cell_w, 4 * cell_h), "white")
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype("/System/Library/Fonts/Supplemental/Arial Bold.ttf", 22)
    except Exception:
        font = ImageFont.load_default()
    for index, row in enumerate(rows):
        patch = page_band.crop(tuple(row["roi_in_page_band"]))
        patch = patch.resize((patch.width * 3, patch.height * 3), Image.Resampling.LANCZOS)
        col, grid_row = index % 4, index // 4
        sheet.paste(patch, (col * cell_w + 40, grid_row * cell_h + 65))
        label = f"M{row['measure_ordinal']} G{row['group_in_measure_ordinal']}"
        draw.text((col * cell_w + 18, grid_row * cell_h + 15), label, fill="black", font=font)
    sheet.save(CONTACT, "PNG")
    return rows


def main() -> None:
    assert sha256(SOURCE) == SOURCE_SHA
    assert sha256(PAGE_BAND) == PAGE_BAND_SHA
    assert sha256(MANIFEST) == MANIFEST_SHA
    gray = Image.open(SOURCE).convert("L")
    assert gray.size == (2380, 285)
    page_band = Image.open(PAGE_BAND).convert("RGB")
    assert page_band.size == (4885, 600)

    reports: dict[str, dict[str, Any]] = {}
    for reader, expected in REPORT_SHA.items():
        path = REPORTS / f"p004-s02-{reader.rsplit('-', 2)[-2]}-{reader.rsplit('-', 1)[-1]}.json"
        assert sha256(path) == expected
        report = json.loads(path.read_text(encoding="utf-8"))
        assert report["reader"] == reader
        assert "blind_to_recognizer_output" not in report or report["blind_to_recognizer_output"] is True
        reports[reader] = report

    for reader, report in reports.items():
        assert report["measure_ordinal"] == (1 if "-m1-" in reader else 2)
        assert report["group_count"] == 8
        assert report["columns_per_group"] == 3 and report["columns_total"] == 24
        assert report["beam_count_per_group_initial"] == [3] * 8
        assert report["beam_count_per_group_closeup_recheck"] == [3] * 8
        assert report["dots_visible"] is False
        assert report["grace_notes_visible"] is False
        assert report["rest_symbol_visible"] is False
        assert report["all_beamed_noteheads_filled"] is True

    assert reports["blind-p004-m1-a"]["noteheads_per_column_left_to_right"] == [3] + [2] * 23
    assert reports["blind-p004-m1-b"]["noteheads_per_column_left_to_right"] == [3] + [2] * 23
    assert reports["blind-p004-m1-a"]["beamed_noteheads_total"] == 49
    assert reports["blind-p004-m1-b"]["beamed_noteheads_total"] == 49
    assert reports["blind-p004-m2-a"]["noteheads_per_column_left_to_right"] == [2] * 24
    assert reports["blind-p004-m2-b"]["noteheads_per_column_left_to_right"] == [2] * 24
    assert reports["blind-p004-m2-a"]["beamed_noteheads_total"] == 48
    assert reports["blind-p004-m2-b"]["beamed_noteheads_total"] == 48

    groups = detect_beam_groups(gray)
    assert len(groups) == 16, len(groups)
    assert [group["beam_count"] for group in groups] == [3] * 16
    digit_evidence = make_contact_sheet(page_band, groups, gray)
    assert sha256(CONTACT) == CONTACT_SHA

    for measure, expected in ((1, 49), (2, 48)):
        for reader in [f"blind-p004-m{measure}-a", f"blind-p004-m{measure}-b"]:
            report = reports[reader]
            assert report["beamed_noteheads_total"] == expected
            assert len(report["downward_stem_voice_inventory"]) == 1
            event = report["downward_stem_voice_inventory"][0]
            if measure == 1:
                assert event["kind"] == "shares_printed_notehead_with_upward_beamed_chord"
                assert event["aligned_onset_column_ordinal"] == 1
                assert event["notehead_filled"] is True
                assert event["own_downward_stem_visible"] is True
                assert event["visible_notation"] == "quarter"
                assert event["is_tuplet_group_applied"] is False
            else:
                assert event["kind"] == "separate_low_notehead"
                assert event["aligned_onset_column_ordinal"] == 1
                assert event["notehead_filled"] is False
                assert event["own_downward_stem_visible"] is True
                assert event["visible_notation"] == "half"
                assert event["is_tuplet_group_applied"] is False

    annotation = {
        "schema": "recognition-rhythm-voice-blind-annotation/1.2",
        "scope": "blind_image_read_of_p004_s02_two_measures_rhythm_and_voice_layers",
        "system_id": "p004-s02",
        "adjudication_kind": "four_independent_ai_visual_reads_with_source_pixel_adjudication_not_human_signature",
        "human_signature_claimed": False,
        "blind_to_recognizer_output": True,
        "source_image": "artifacts/after-slice46/raw-evidence/p004-s02.normalized.png",
        "source_image_sha256": SOURCE_SHA,
        "source_image_size": [2380, 285],
        "blind_input_manifest": "artifacts/after-slice52/blind-input/manifest.json",
        "blind_input_manifest_sha256": MANIFEST_SHA,
        "readers": list(reports),
        "reader_report_sha256": REPORT_SHA,
        "reader_reports": reports,
        "printed_measure_number_visible_at_line_start": "52",
        "printed_meter_visible_in_crop": False,
        "printed_meter": None,
        "clef_visible_in_supplied_tiles": False,
        "measure_count": 2,
        "reader_agreements": [
            "Both readers of each measure independently found 8 groups, 3 beamed columns per group, 24 columns and exactly 3 beams per group initially and after close-up recheck.",
            "Measure 1 readers both counted 49 filled beamed noteheads: 3 in column 1 and 2 in every other column; one filled low notehead is shared with a plain unflagged downward-stem quarter at column 1.",
            "Measure 2 readers both counted 48 filled beamed noteheads (2 per column) and one separate hollow half-note below the staff aligned with column 1, with its own plain unflagged downward stem.",
            "Both readers of each measure reported no visible augmentation dots, grace notes or rest symbols in the supplied neutral crops.",
        ],
        "reader_disagreements_preserved": [
            {
                "subject": "normalized-crop visibility of printed tuplet digits",
                "measure_1": {
                    "agreement": "both readers mark groups 1-4 and 7 with a legible 3; groups 5, 6 and 8 are partial/clipped at the top edge",
                    "raw_initial": {
                        reader: reports[reader]["tuplet_digits_initial"]
                        for reader in ["blind-p004-m1-a", "blind-p004-m1-b"]
                    },
                },
                "measure_2": {
                    "disagreement": "reader A marks all seven visible digit fragments partial/clipped; reader B reads groups 1-5 and 8 as 3 but marks group 7 partial/clipped; both mark group 6 absent",
                    "raw_initial": {
                        reader: reports[reader]["tuplet_digits_initial"]
                        for reader in ["blind-p004-m2-a", "blind-p004-m2-b"]
                    },
                },
                "resolution_not_overwritten": "The normalized-crop visibility reports remain exactly as read. Complete printed digits are adjudicated below from the original-page 600 dpi band; no reader report is changed.",
            },
            {
                "subject": "numeric rank convention for the low shared notehead in measure 1 column 1",
                "raw": "Both measure-1 readers call the shared notehead rank 1; the rank number is not used because they did not state a top-to-bottom convention. Both agree on the printed-notehead sharing and downward-stem quarter relation.",
                "resolution": "Only column ordinal, shared-head membership and voice are adjudicated; rank is assigned top-to-bottom by printed vertical order in the truth.",
            },
        ],
        "beam_count_adjudication": {
            "used_recognizer_output": False,
            "method": "Normalized grayscale source at <128: find horizontal dark runs of length 60..130 px above the staff, cluster adjacent-row runs by x overlap >=70% of the shorter run, then merge bands sharing >=95% x-span. Each group must have three distinct thick beam bands.",
            "groups": groups,
            "result": "All 16 groups (8 per measure) have exactly three separate continuous beam bands; readers' 3-beam counts agree with source pixels.",
        },
        "printed_triplet_digit_adjudication": {
            "used_recognizer_output": False,
            "source_page_render": "artifacts/after-slice51/raw-evidence/p004-page5.pdfbox-600dpi.png",
            "source_page_render_sha256": "61afb7b292c43a8b0589ca4b4bdcdcfacb99a931ce523558114723e30e36c806",
            "page_band": "artifacts/after-slice51/raw-evidence/p004-s02.orig600-page-band-y1500-2100.png",
            "page_band_sha256": PAGE_BAND_SHA,
            "contact_sheet": "artifacts/after-slice52/raw-evidence/p004-s02.orig600-printed-3-contact-sheet-3x.png",
            "contact_sheet_sha256": CONTACT_SHA,
            "method": "Original-page 600 dpi band, which includes the rows clipped away by the old S1 line crop. For every beam group, find the first 30-45 px tall dark row band above the bracket/beams at the group centre; crop and enlarge that printed glyph with a neutral M/G label, then visually read it.",
            "groups": digit_evidence,
            "result_per_measure": {"1": ["3"] * 8, "2": ["3"] * 8},
            "result": "All 16 groups visibly carry a complete printed 3 in the original-page 600 dpi band. The normalized line crop clips these glyphs and omits the raised measure-2 group 6 digit entirely; that visibility defect is preserved above and is not used to deny the printed 3.",
        },
        "rhythm_voice_adjudication": {
            "used_recognizer_output": False,
            "upper_voice": "Each of 8 groups per measure has three beamed columns with exactly three beams and a printed 3, so every beamed note is a 32nd-note triplet: 3:2, actual duration 1/12 quarter, 8 groups x 3 notes x 1/12 = 2 quarters per measure.",
            "measure_1_lower_voice": "One filled notehead at column 1 is shared with the upward beamed chord and also has its own plain unflagged downward stem: a distinct voice-2 quarter, duration 1, onset 0, not under the triplet. No rest is invented.",
            "measure_2_lower_voice": "One separate hollow low notehead aligned with column 1 has its own plain unflagged downward stem: a distinct voice-2 half, duration 2, onset 0, not under the triplet. No rest is invented.",
        },
        "no_rests_or_space_padding_was_invented": True,
        "uncertainties": [
            "This is a fresh AI visual adjudication, not a human signature or external performer transcription.",
            "Pitch, printed meter/time signature, key, clef octave context, tie/slur, notehead shapes beyond filled/hollow, bbox and confidence are not adjudicated by this rhythm/voice truth.",
            "The normalized crop itself clips several printed 3 glyphs; the original-page 600 dpi band supplies the complete printed digits as source-pixel evidence, not the recognizer.",
            "The lower voice visibly prints only one quarter in measure 1 and one half in measure 2; no unprinted rest or other padding is asserted.",
        ],
    }
    OUTPUT.write_text(json.dumps(annotation, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"wrote {OUTPUT} sha256={sha256(OUTPUT)}")
    print(f"readers={len(reports)} beam_groups={len(groups)} digit_groups={len(digit_evidence)}")


if __name__ == "__main__":
    main()
