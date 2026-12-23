#!/usr/bin/env python3
"""Independent audit of D-053 slice 52: p004-s02 blind rhythm/voice truth.

Does not import the truth builders, scorer, semantic producer, worker, adapter
or app.  Uses only the standard library to decode the real normalized crop and
original-page 600 dpi band, re-detects all 16 three-beam groups, rechecks ink
in the 16 printed-digit ROIs, follows every frozen blind reader report,
reconstructs the 99-event truth, and independently scores the real output.
This is only visible rhythm/voice evidence; acceptance_claimed is false.
"""
from __future__ import annotations

import hashlib
import json
import struct
import zlib
from fractions import Fraction
from pathlib import Path
from typing import Any


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER52 = HERE / "artifacts/after-slice52"
AFTER51 = HERE / "artifacts/after-slice51"
SOURCE = HERE / "artifacts/after-slice46/raw-evidence/p004-s02.normalized.png"
MANIFEST = AFTER52 / "blind-input/manifest.json"
BLIND = HERE / "blind-rhythm-p004-s02.json"
TRUTH = HERE / "truth-p004-s02-rhythm-voice.json"
SCORE = AFTER52 / "field-score-p004-s02-rhythm-voice.json"
CANDIDATE = AFTER51 / "results/r5/p004-s02.json"
PAGE_BAND = AFTER51 / "raw-evidence/p004-s02.orig600-page-band-y1500-2100.png"
PAGE_RENDER = AFTER51 / "raw-evidence/p004-page5.pdfbox-600dpi.png"
CONTACT = AFTER52 / "raw-evidence/p004-s02.orig600-printed-3-contact-sheet-3x.png"

EXPECTED = {
    SOURCE: "fcb7c00763c2d604fadf6088ce051ae7f5cdccc0f29846907bcc8f25e91a9211",
    MANIFEST: "396db365ee2d2ed358f06040f635d4ad4144e1d68f2eea9496a207893b4664f9",
    BLIND: "50acaee227bd23aa7048f977cc17a31989d7a299127c79e73eb6a780ecd0c5b8",
    TRUTH: "1d5e616bfafa378e0db9ac61b60541275f78cc16204be80c6af876790eccdd65",
    SCORE: "55f2c2135f230ce272b2c02671f98f7e136a41d21ff86cd7b453f4385287b704",
    CANDIDATE: "a7a7631141e56e292d7ffb8e582ae47f1c8031d507563fd02c1d07ac884699a4",
    PAGE_BAND: "89e8911444557826d3ea26cda7a8c6d7f4baa2bb2b5ac9334fb12d549c4dfd74",
    PAGE_RENDER: "61afb7b292c43a8b0589ca4b4bdcdcfacb99a931ce523558114723e30e36c806",
    CONTACT: "674c5f3c9fae365581878409ce8489c2a763fe74a4e72a26f6ebc69d7257bbd8",
}
REPORT_SHA = {
    "blind-p004-m1-a": "7312b0988b00e9c19942bf31f0fc52cc11d40d1349a19b2e7cf802c998c1ea24",
    "blind-p004-m1-b": "5e6d727c378dd39ff55cb1d25eb797d528beb17f293fdcdc371b0fe12feec0ad",
    "blind-p004-m2-a": "f623ebea36ccf3746869a578f24768bee66462fcdf993ac040fe5ed51d373fa4",
    "blind-p004-m2-b": "da5bca493b77d36043218dbb47f4acf0471225117891e313515839bc26a68d7a",
}
PRODUCT = {
    "source_sha256": "7ed43071bfd3f24638de920af02eec04831257241789253a26798d2a2c9687e6",
    "weights_sha256": "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd",
    "params_hash": "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55",
}

checks: list[dict[str, Any]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_gray_png(path: Path):
    """Decode one non-interlaced 8-bit grayscale PNG using stdlib only."""
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("not a PNG")
    offset = 8
    width = height = None
    compressed = bytearray()
    while offset < len(data):
        length = struct.unpack(">I", data[offset:offset + 4])[0]
        kind = data[offset + 4:offset + 8]
        payload = data[offset + 8:offset + 8 + length]
        offset += 12 + length
        if kind == b"IHDR":
            width, height, depth, color, comp, filt, interlace = struct.unpack(">IIBBBBB", payload)
            if (depth, color, comp, filt, interlace) != (8, 0, 0, 0, 0):
                raise ValueError("audit decoder expects non-interlaced grayscale PNG")
        elif kind == b"IDAT":
            compressed.extend(payload)
        elif kind == b"IEND":
            break
    raw = zlib.decompress(bytes(compressed))
    if width is None or height is None or len(raw) != height * (width + 1):
        raise ValueError("unexpected PNG payload size")
    out = bytearray()
    previous = bytearray(width)
    for y in range(height):
        start = y * (width + 1)
        mode = raw[start]
        row = bytearray(raw[start + 1:start + 1 + width])
        if mode == 1:
            for x in range(1, width):
                row[x] = (row[x] + row[x - 1]) & 255
        elif mode == 2:
            for x in range(width):
                row[x] = (row[x] + previous[x]) & 255
        elif mode == 3:
            for x in range(width):
                left = row[x - 1] if x else 0
                row[x] = (row[x] + ((left + previous[x]) // 2)) & 255
        elif mode == 4:
            for x in range(width):
                left = row[x - 1] if x else 0
                up = previous[x]
                upper_left = previous[x - 1] if x else 0
                p = left + up - upper_left
                pa, pb, pc = abs(p - left), abs(p - up), abs(p - upper_left)
                predictor = left if pa <= pb and pa <= pc else (up if pb <= pc else upper_left)
                row[x] = (row[x] + predictor) & 255
        elif mode != 0:
            raise ValueError(f"unsupported PNG filter {mode}")
        out.extend(row)
        previous = row
    return width, height, bytes(out)


def runs_inclusive(values: list[int]) -> list[tuple[int, int, int]]:
    result = []
    start = None
    for index, value in enumerate(values + [0]):
        if value and start is None:
            start = index
        elif not value and start is not None:
            result.append((start, index - 1, index - start))
            start = None
    return result


def dark_fraction(pixels: bytes, width: int, height: int, box: tuple[int, int, int, int], threshold: int):
    x0, y0, x1, y1 = box
    x0, y0 = max(0, x0), max(0, y0)
    x1, y1 = min(width, x1), min(height, y1)
    dark = light = total = 0
    for y in range(y0, y1):
        for x in range(x0, x1):
            value = pixels[y * width + x]
            total += 1
            if value < threshold:
                dark += 1
            if value >= 230:
                light += 1
    return dark, light, total


def detect_beam_groups(width: int, height: int, pixels: bytes):
    """Independently find short thick horizontal beam bars and group by x span."""
    intervals = []
    for y in range(0, 125):
        row = [1 if pixels[y * width + x] < 128 else 0 for x in range(width)]
        for x0, x1, length in runs_inclusive(row):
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
    bands = []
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
            }
        )
    groups: list[list[dict[str, int]]] = []
    for band in sorted(bands, key=lambda item: (item["x0"], item["y0"])):
        matched = None
        for group in groups:
            gx0 = min(item["x0"] for item in group)
            gx1 = max(item["x1"] for item in group)
            overlap = max(0, min(band["x1"], gx1) - max(band["x0"], gx0) + 1)
            if overlap >= 0.95 * min(band["x1"] - band["x0"] + 1, gx1 - gx0 + 1):
                matched = group
                break
        if matched is None:
            groups.append([band])
        else:
            matched.append(band)
    groups.sort(key=lambda group: min(item["x0"] for item in group))
    return [
        {
            "ordinal": index + 1,
            "x_span": [min(item["x0"] for item in group), max(item["x1"] for item in group)],
            "beam_count": len(group),
            "row_bands": [[item["y0"], item["y1"]] for item in sorted(group, key=lambda item: item["y0"])],
        }
        for index, group in enumerate(groups)
    ]


def parse_fraction(value: Any):
    if not isinstance(value, str) or not value:
        return None
    try:
        return Fraction(value)
    except (ValueError, ZeroDivisionError):
        return None


def same_field(expected: dict[str, Any], actual: dict[str, Any], field: str) -> bool:
    if field in ("duration", "onset"):
        left = parse_fraction(expected.get(field))
        return left is not None and left == parse_fraction(actual.get(field))
    left, right = expected.get(field), actual.get(field)
    if field == "grace":
        return isinstance(left, bool) and isinstance(right, bool) and left == right
    if field == "dots":
        return isinstance(left, int) and not isinstance(left, bool) and isinstance(right, int) and not isinstance(right, bool) and left == right
    return left == right


def independently_score(truth: dict[str, Any], candidate: dict[str, Any]) -> dict[str, Any]:
    fields = ["type", "duration", "dots", "onset", "voice", "grace", "tuplet"]
    expected = truth["notes"]
    actual_notes = []
    rest_count = 0
    columns_by_measure = []
    for measure in candidate["measures"]:
        notes = []
        for event in measure["events"]:
            if event.get("kind") == "note":
                notes.append(event)
            elif event.get("kind") == "rest":
                rest_count += 1
        actual_notes.extend(notes)
        positioned = []
        for event in notes:
            x0, y0, x1, y1 = (float(v) for v in event["bbox"])
            positioned.append(((x0 + x1) / 2.0, (y0 + y1) / 2.0, event))
        positioned.sort(key=lambda row: (row[0], row[1], str(row[2].get("id"))))
        clauses: list[list[tuple[float, float, dict[str, Any]]]] = []
        for row in positioned:
            if not clauses or row[0] - clauses[-1][0][0] > 0.004:
                clauses.append([])
            clauses[-1].append(row)
        columns_by_measure.append(clauses)

    field_exact = {field: 0 for field in fields}
    joint = 0
    matched = missing = extra = 0
    missing_indexes = []
    failures = []
    for measure_ordinal in (1, 2):
        expected_measure = [n for n in expected if n["measure_ordinal"] == measure_ordinal]
        expected_columns: dict[int, dict[str, list[dict[str, Any]]]] = {}
        for note in expected_measure:
            expected_columns.setdefault(note["column_ordinal"], {}).setdefault(note["voice"], []).append(note)
        columns = columns_by_measure[measure_ordinal - 1]
        if len(columns) != 24:
            failures.append({"measure": measure_ordinal, "kind": "column_count", "actual": len(columns)})
        for column_index in range(max(len(columns), 24)):
            clause = [row[2] for row in columns[column_index]] if column_index < len(columns) else []
            expected_voices = expected_columns.get(column_index + 1, {})
            used = set()
            for voice in ("1", "2"):
                expected_for_voice = expected_voices.get(voice, [])
                actual_for_voice = [(idx, event) for idx, event in enumerate(clause) if str(event.get("voice")) == voice]
                paired = min(len(expected_for_voice), len(actual_for_voice))
                for pair in range(paired):
                    target = expected_for_voice[pair]
                    actual_index, actual = actual_for_voice[pair]
                    used.add(actual_index)
                    matched += 1
                    failed = []
                    for field in fields:
                        if same_field(target, actual, field):
                            field_exact[field] += 1
                        else:
                            failed.append(field)
                    if failed:
                        failures.append({
                            "measure": measure_ordinal,
                            "column": column_index + 1,
                            "truth_index": target["index"],
                            "failed_fields": failed,
                        })
                    else:
                        joint += 1
                for target in expected_for_voice[paired:]:
                    missing += 1
                    missing_indexes.append(target["index"])
                    failures.append({"measure": measure_ordinal, "column": column_index + 1, "kind": "missing", "truth_index": target["index"]})
            for actual_index, _ in enumerate(clause):
                if actual_index not in used:
                    extra += 1
                    failures.append({"measure": measure_ordinal, "column": column_index + 1, "kind": "extra"})
    return {
        "truth_note_events_total": len(expected),
        "actual_note_events_total": len(actual_notes),
        "actual_rest_events_total": rest_count,
        "matched_expected_events": matched,
        "missing_expected_events": missing,
        "extra_actual_events": extra,
        "all_adjudicated_fields_exact": joint,
        "field_exact": field_exact,
        "missing_truth_indexes": missing_indexes,
        "failures": failures,
        "actual_columns_per_measure": [len(columns) for columns in columns_by_measure],
    }


def main() -> None:
    for path, expected_hash in EXPECTED.items():
        check(f"sha256:{path.name}", sha(path) == expected_hash, sha(path))

    manifest = read(MANIFEST)
    check("blind manifest binds frozen normalized source", manifest["source_sha256"] == EXPECTED[SOURCE])
    for name, row in manifest["images"].items():
        path = AFTER52 / "blind-input" / name
        check(f"blind input hash:{name}", sha(path) == row["sha256"], row["sha256"])
    check("blind input manifest lists 9 neutral images", len(manifest["images"]) == 9, len(manifest["images"]))

    blind = read(BLIND)
    truth = read(TRUTH)
    score = read(SCORE)
    candidate = read(CANDIDATE)
    check("blind is four independent AI visual reads", blind["schema"] == "recognition-rhythm-voice-blind-annotation/1.2" and len(blind["readers"]) == 4)
    check("blind is independent of recognizer and not human signature", blind["blind_to_recognizer_output"] is True and blind["human_signature_claimed"] is False)
    check("blind reader report hashes preserved", blind["reader_report_sha256"] == REPORT_SHA)
    for reader, expected_hash in REPORT_SHA.items():
        suffix = "-".join(reader.split("-")[2:])
        path = AFTER52 / "blind-reports" / f"p004-s02-{suffix}.json"
        check(f"raw reader report exists/hash:{reader}", sha(path) == expected_hash)
        raw = read(path)
        check(f"raw report embedded verbatim:{reader}", blind["reader_reports"][reader] == raw)
        check(f"raw reader identity:{reader}", raw["reader"] == reader)

    reports = blind["reader_reports"]
    for measure_ordinal, expected_counts, total in ((1, [3] + [2] * 23, 49), (2, [2] * 24, 48)):
        for reader in (f"blind-p004-m{measure_ordinal}-a", f"blind-p004-m{measure_ordinal}-b"):
            report = reports[reader]
            check(f"{reader} groups/columns 8x3x24", (report["group_count"], report["columns_per_group"], report["columns_total"]) == (8, 3, 24))
            check(f"{reader} initial+closeup beams all three", report["beam_count_per_group_initial"] == [3] * 8 and report["beam_count_per_group_closeup_recheck"] == [3] * 8)
            check(f"{reader} notehead counts", report["noteheads_per_column_left_to_right"] == expected_counts and report["beamed_noteheads_total"] == total)
            check(f"{reader} all filled and no dots/grace/rest", report["all_beamed_noteheads_filled"] is True and report["dots_visible"] is False and report["grace_notes_visible"] is False and report["rest_symbol_visible"] is False)
            check(f"{reader} exactly one downward-voice event", len(report["downward_stem_voice_inventory"]) == 1)
            lower = report["downward_stem_voice_inventory"][0]
            if measure_ordinal == 1:
                check(f"{reader} m1 shared filled quarter plain down stem", lower["kind"] == "shares_printed_notehead_with_upward_beamed_chord" and lower["notehead_filled"] is True and lower["own_downward_stem_visible"] is True and lower["visible_notation"] == "quarter" and lower["is_tuplet_group_applied"] is False and lower["aligned_onset_column_ordinal"] == 1)
            else:
                check(f"{reader} m2 separate hollow half plain down stem", lower["kind"] == "separate_low_notehead" and lower["notehead_filled"] is False and lower["own_downward_stem_visible"] is True and lower["visible_notation"] == "half" and lower["is_tuplet_group_applied"] is False and lower["aligned_onset_column_ordinal"] == 1)
    check("m1 readers agree midi? top visible digit 3 groups", reports["blind-p004-m1-a"]["tuplet_digits_initial"] == ["3", "3", "3", "3", "partial/clipped", "partial/clipped", "3", "partial/clipped"] and reports["blind-p004-m1-b"]["tuplet_digits_initial"] == reports["blind-p004-m1-a"]["tuplet_digits_initial"])
    check("m2 reader digit disagreement preserved verbatim", reports["blind-p004-m2-a"]["tuplet_digits_initial"] == ["partial/clipped"] * 5 + ["absent", "partial/clipped", "partial/clipped"] and reports["blind-p004-m2-b"]["tuplet_digits_initial"] == ["3", "3", "3", "3", "3", "absent", "partial/clipped", "3"])

    sw, sh, source = load_gray_png(SOURCE)
    check("normalized image size 2380x285", (sw, sh) == (2380, 285))
    groups = detect_beam_groups(sw, sh, source)
    check("source pixels: 16 groups", len(groups) == 16, len(groups))
    check("source pixels: all groups exactly 3 beams", [group["beam_count"] for group in groups] == [3] * 16, [group["beam_count"] for group in groups])
    check("beam groups split 8 m1 + 8 m2 and match annotation x spans", all(
        list(group["x_span"]) == blind["beam_count_adjudication"]["groups"][index]["x_span_normalized"]
        and [[y0, y1] for y0, y1 in group["row_bands"]] == blind["beam_count_adjudication"]["groups"][index]["row_bands_inclusive"]
        for index, group in enumerate(groups)
    ))
    check("beam adjudication did not use recognizer output", blind["beam_count_adjudication"]["used_recognizer_output"] is False)

    pw, ph, page_band = load_gray_png(PAGE_BAND)
    check("original-page band size 4885x600", (pw, ph) == (4885, 600))
    digit_rows = blind["printed_triplet_digit_adjudication"]["groups"]
    check("printed digit adjudication did not use recognizer output", blind["printed_triplet_digit_adjudication"]["used_recognizer_output"] is False)
    check("printed digit contact sheet hash recorded", blind["printed_triplet_digit_adjudication"]["contact_sheet_sha256"] == EXPECTED[CONTACT])
    digit_checks = []
    for group, recorded in zip(groups, digit_rows):
        center = round(sum(group["x_span"]) / 2.0 * pw / sw)
        first = None
        for start, end, _ in runs_inclusive([1 if any(page_band[y * pw + x] < 128 for x in range(center - 50, center + 51)) else 0 for y in range(280)]):
            if 30 <= end - start + 1 <= 45:
                first = (start, end)
                break
        if first is None:
            check(f"original page digit ROI found for group {group['ordinal']}", False)
            continue
        box = (center - 55, first[0] - 8, center + 56, first[1] + 9)
        dark, light, total = dark_fraction(page_band, pw, ph, box, 128)
        digit_checks.append({
            "group": group["ordinal"],
            "center": center,
            "row_band": list(first),
            "dark_lt128": dark,
            "visual_digit": recorded["visual_printed_digit"],
        })
        check(f"original page group {group['ordinal']} has complete printed digit band and ink", first == tuple(recorded["digit_row_band_in_page_band"]) and dark == recorded["dark_lt128_pixels"] and dark >= 300 and recorded["visual_printed_digit"] == "3")
    check("all 16 original-page digit ROIs read 3", len(digit_checks) == 16 and all(row["visual_digit"] == "3" for row in digit_checks))
    check("normalized-crop reader visibility disagreement preserved", len(blind["reader_disagreements_preserved"]) >= 2)

    # Low-voice pixel facts directly from the normalized source.
    m1_head_dark, m1_head_light, _ = dark_fraction(source, sw, sh, (155, 212, 186, 233), 128)
    m1_center_dark, _, m1_center_total = dark_fraction(source, sw, sh, (165, 218, 176, 227), 128)
    m2_head_dark, m2_head_light, _ = dark_fraction(source, sw, sh, (1300, 188, 1328, 210), 128)
    m2_center_dark, m2_center_light, m2_center_total = dark_fraction(source, sw, sh, (1311, 196, 1319, 204), 128)
    check("m1 low notehead is filled (solid centre ink)", m1_head_dark >= 250 and m1_center_dark == m1_center_total, {"head_dark": m1_head_dark, "center_dark": m1_center_dark, "center_total": m1_center_total})
    check("m2 low notehead is hollow (light open centre)", m2_head_dark >= 150 and m2_head_light >= 200 and m2_center_dark == 0 and m2_center_light >= 30, {"head_dark": m2_head_dark, "head_light": m2_head_light, "center_dark": m2_center_dark, "center_light": m2_center_light})
    m1_up = [(x, runs_inclusive([1 if source[y * sw + x] < 210 else 0 for y in range(sh)])) for x in (180, 181)]
    m1_down = [(x, runs_inclusive([1 if source[y * sw + x] < 210 else 0 for y in range(sh)])) for x in (160, 161)]
    m2_stem = [(x, runs_inclusive([1 if source[y * sw + x] < 210 else 0 for y in range(sh)])) for x in (1305, 1306)]
    check("m1 upward stem reaches first beam and low head", any(any(a <= 60 and b >= 222 and b - a + 1 >= 160 for a, b, _ in rs) for _, rs in m1_up), m1_up)
    check("m1 own downward plain stem ends without beam", any(any(a >= 215 and b >= 270 and b - a + 1 >= 50 for a, b, _ in rs) for _, rs in m1_down), m1_down)
    check("m2 hollow half own plain downward stem", any(any(a >= 194 and b >= 250 and b - a + 1 >= 54 for a, b, _ in rs) for _, rs in m2_stem), m2_stem)
    check("m2 low half is vertically separate from upper chord", all(all(y1 < 150 for _, y1 in group["row_bands"]) for group in groups[8:]) and m2_center_light >= 30)

    # Frozen truth reconstruction, independent of builder.
    check("truth identity and explicit rhythm/voice-only scope", truth["schema"] == "recognition-rhythm-voice-truth/1.1" and truth["system_id"] == "p004-s02" and truth["page_number"] == 4 and truth["scope"].startswith("blind_image_adjudicated_rhythm_voice_p004_s02_only"))
    check("truth remains not human-signed, not pitch, not meter", truth["human_signature_claimed"] is False and truth["pitch_truth_adjudicated"] is False and truth["printed_meter_adjudicated"] is False and truth["rhythm_voice_truth_adjudicated"] is True)
    check("truth binds blind annotation, source and contact sheet", truth["blind_annotation_sha256"] == EXPECTED[BLIND] and truth["source_image_sha256"] == EXPECTED[SOURCE] and truth["printed_triplet_digit_contact_sheet_sha256"] == EXPECTED[CONTACT])
    notes = truth["notes"]
    check("truth has 99 indexed notes", len(notes) == 99 and [n["index"] for n in notes] == list(range(99)))
    check("truth voices 97 beamed + 2 lower", truth["truth_note_events_by_voice"] == {"1": 97, "2": 2} and sum(1 for n in notes if n["voice"] == "1") == 97 and sum(1 for n in notes if n["voice"] == "2") == 2)
    expected_notes = []
    for measure_ordinal, counts in ((1, [3] + [2] * 23), (2, [2] * 24)):
        for column, count in enumerate(counts, start=1):
            for rank in range(1, count + 1):
                expected_notes.append((measure_ordinal, column, rank, "32nd", Fraction(1, 12), Fraction(column - 1, 12), "1", {"actual": 3, "normal": 2}))
        if measure_ordinal == 1:
            expected_notes.append((1, 1, 1, "quarter", Fraction(1), Fraction(0), "2", None))
        else:
            expected_notes.append((2, 1, 1, "half", Fraction(2), Fraction(0), "2", None))
    matches_expected = True
    for note, (mo, col, rank, type_name, duration, onset, voice, tuplet) in zip(notes, expected_notes):
        if not (
            note["measure_ordinal"] == mo and note["column_ordinal"] == col
            and note["column_notehead_rank_in_voice"] == rank and note["voice"] == voice
            and note["type"] == type_name and parse_fraction(note["duration"]) == duration
            and parse_fraction(note["onset"]) == onset and note["dots"] == 0 and note["grace"] is False
            and note["tuplet"] == tuplet
        ):
            matches_expected = False
            break
    check("truth event sequence reconstructs 97 triplets + quarter + half", matches_expected)
    check("truth measure reading-order ranges", truth["measures"][0]["note_indices_in_reading_order"] == list(range(0, 50)) and truth["measures"][1]["note_indices_in_reading_order"] == list(range(50, 99)))
    check("truth measure notes by voice 49+1 and 48+1", notes[49]["type"] == "quarter" and notes[49]["voice"] == "2" and notes[98]["type"] == "half" and notes[98]["voice"] == "2")
    measure_checks = []
    for measure_ordinal in (1, 2):
        subset = [n for n in notes if n["measure_ordinal"] == measure_ordinal]
        voice1 = [n for n in subset if n["voice"] == "1"]
        voice2 = [n for n in subset if n["voice"] == "2"]
        measure_checks.append({
            "measure": measure_ordinal,
            "upper_count": len(voice1),
            "lower_count": len(voice2),
            "upper_clock": str(max(parse_fraction(n["onset"]) + parse_fraction(n["duration"]) for n in voice1)),
            "lower_clock": str(max(parse_fraction(n["onset"]) + parse_fraction(n["duration"]) for n in voice2)),
            "lower_type": voice2[0]["type"],
        })
    check("truth both upper voice clocks total 2 quarters", [m["upper_clock"] for m in measure_checks] == ["2", "2"])
    check("truth lower visible totals m1=1 quarter and m2=2 quarters", [m["lower_clock"] for m in measure_checks] == ["1", "2"] and [m["lower_type"] for m in measure_checks] == ["quarter", "half"])
    check("truth beams/columns/digits per measure", all(truth["measures"][i]["beamed_group_count"] == 8 and truth["measures"][i]["beam_count_per_group"] == [3] * 8 and truth["measures"][i]["columns_total_under_beamed_voice"] == 24 and truth["measures"][i]["printed_tuplet_digit_per_group"] == ["3"] * 8 for i in (0, 1)))
    check("truth no rests or invented padding", truth["no_rests_or_space_padding_was_invented_for_lower_voice"] is True and all(truth["measures"][i]["has_visible_rest_symbols"] is False for i in (0, 1)))

    # Real candidate scoring, independent of the scorer module.
    check("candidate is two-measure p004-s02 LineResult 1.1", candidate["schema_version"] == "recognition.line_result/1.1" and candidate["system_id"] == "p004-s02" and len(candidate["measures"]) == 2)
    scored = independently_score(truth, candidate)
    check("independent scoring matches 99 expected events", scored["matched_expected_events"] == 99 and scored["missing_expected_events"] == 0 and scored["extra_actual_events"] == 0)
    check("independent scoring: all seven fields exact for all 99", scored["all_adjudicated_fields_exact"] == 99 and all(v == 99 for v in scored["field_exact"].values()))
    check("independent scoring: no rest and 24 x-clusters each measure", scored["actual_rest_events_total"] == 0 and scored["actual_columns_per_measure"] == [24, 24])
    summary = score["summary"]
    check("frozen score summary equals independent score", summary["matched_expected_events"] == scored["matched_expected_events"] and summary["missing_expected_events"] == scored["missing_expected_events"] and summary["extra_actual_events"] == scored["extra_actual_events"] and summary["all_adjudicated_fields_exact"] == scored["all_adjudicated_fields_exact"] and summary["all_adjudicated_fields_exact_rate_of_truth"] == 1.0)
    check("frozen score fields equal independent field counts", all(summary[f"{field}_exact"] == scored["field_exact"][field] == 99 for field in scored["field_exact"]))
    check("frozen score remains bounded (no pitch/meter/full/G-A acceptance)", score["full_field_accuracy_claim"] is False and score["GA_G_B_claimed"] is False and score["acceptance_claimed"] is False and summary["pitch_truth_adjudicated"] is False and summary["printed_meter_adjudicated"] is False and summary["candidate_uncertainties_total"] == 7 and summary["uncertainties_excluded_from_denominator"] is False)
    check("candidate has 99 concrete note events and 0 rest events", scored["actual_note_events_total"] == 99 and scored["actual_rest_events_total"] == 0)
    check("candidate ids are exactly n001..n099", sorted(event["id"] for measure in candidate["measures"] for event in measure["events"] if event.get("kind") == "note") == [f"n{i:03d}" for i in range(1, 100)])

    lock = read(ROOT / "tools/local-pitch-detector/lock.json")
    slice51_lock = read(AFTER51 / "lock-identity.json")
    check("product lock unchanged from slice51", all(lock[k] == PRODUCT[k] == slice51_lock[k] for k in PRODUCT), {k: lock[k] for k in PRODUCT})
    check("candidate model id/version/prompt match unchanged product lock", candidate["model_id"] == lock["model_id"] and candidate["model_version"] == lock["model_version"] and candidate["prompt_version"] == lock["prompt_version"])

    report = {
        "schema": "d053.p004-s02-rhythm-voice-blind-audit/1.0",
        "slice": "after-slice52",
        "system_id": "p004-s02",
        "acceptance_claimed": False,
        "D053_closed": False,
        "product_changed": False,
        "source_image_sha256": EXPECTED[SOURCE],
        "blind_annotation_sha256": EXPECTED[BLIND],
        "truth_sha256": EXPECTED[TRUTH],
        "score_sha256": EXPECTED[SCORE],
        "candidate_sha256": EXPECTED[CANDIDATE],
        "checks": checks,
        "summary": {
            "total": len(checks),
            "passed": sum(1 for row in checks if row["pass"]),
            "failed": sum(1 for row in checks if not row["pass"]),
            "pass": all(row["pass"] for row in checks),
        },
        "evidence": {
            "beam_groups": groups,
            "digit_roi_checks": digit_checks,
            "measure_truth_checks": measure_checks,
            "low_voice_pixels": {
                "m1_head_dark_lt128": m1_head_dark,
                "m1_head_light_ge230": m1_head_light,
                "m1_center_dark_lt128": m1_center_dark,
                "m1_center_total": m1_center_total,
                "m2_head_dark_lt128": m2_head_dark,
                "m2_head_light_ge230": m2_head_light,
                "m2_center_dark_lt128": m2_center_dark,
                "m2_center_light_ge230": m2_center_light,
                "m2_center_total": m2_center_total,
                "m1_upward_stem_columns_runs": m1_up,
                "m1_downward_stem_columns_runs": m1_down,
                "m2_downward_stem_columns_runs": m2_stem,
            },
            "independent_score": scored,
            "published_score_summary": summary,
        },
        "limitations": [
            "The audit independently verifies source pixels, reader reports, digits' ROI ink and all event counts/onsets against the frozen blind truth.",
            "Printed digit semantic value 3 is the recorded visual reading of the original-page 600 dpi contact sheet; the standard-library audit does not run OCR over glyph shapes.",
            "This evidence covers only p004-s02 visible rhythm and voice layers; pitch, printed meter, key, tie/slur and all other systems are unadjudicated.",
            "No product source/weights/thresholds/contracts changed in this slice; acceptance_claimed is false and D-053 remains open.",
        ],
    }
    out = AFTER52 / "audit-p004-s02-rhythm-voice-slice.json"
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"total": len(checks), "passed": report["summary"]["passed"], "failed": report["summary"]["failed"], "pass": report["summary"]["pass"], "report_sha256": sha(out)}, ensure_ascii=False))
    if not report["summary"]["pass"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
