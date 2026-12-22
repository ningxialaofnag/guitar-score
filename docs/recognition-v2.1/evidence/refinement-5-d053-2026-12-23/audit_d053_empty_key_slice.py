#!/usr/bin/env python3
"""Audit D-053's opening empty-key-signature evidence slice (slice 12).

This is an in-progress slice audit, not D-053 acceptance.  It independently
decodes the saved normalized PNGs, bounds the clef-to-first-music-symbol zone,
verifies that all non-staff pixels there are white, and checks that only
provenance fields changed in the eight opening-page outputs.
"""
from __future__ import annotations

import hashlib
import json
import math
from pathlib import Path
import struct
import zlib

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice11"
AFTER = HERE / "artifacts/after-slice12"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
OLD_SOURCE = "b9ab36876f13a45a9834a00a8acf84a2b7c262df1dfb990facb8112487a008f9"
NEW_SOURCE = "d9ca4a800ffbd54469295b09269e9cd1da3b31419105612805b370214841082d"
KEY_FALLBACK = "key_signature_not_observed_in_this_crop_retained_line_default"
KEY_INHERITED = "key_signature_inherited_from_previous_detected_system"
KEY_EXPLICIT = "key_signature_explicitly_absent_between_clef_and_first_music_symbol"
OPENING = {
    "p000/p000-s01.json": "p000-s01",
    "r160-p000/p000-s01.json": "r160-p000-s01",
}
CHANGED = sorted([
    "p000/p000-s01.json", "p000/p000-s02.json",
    "p000/p000-s03.json", "p000/p000-s04.json",
    "r160-p000/p000-s01.json", "r160-p000/p000-s02.json",
    "r160-p000/p000-s03.json", "r160-p000/p000-s04.json",
])
ALL_RELS = [
    "p000/p000-s01.json", "p000/p000-s02.json", "p000/p000-s03.json",
    "p000/p000-s04.json", "d050/p002-s01.json",
    *[f"r160-p000/p000-s0{i}.json" for i in range(1, 5)],
    *[f"r160-p001/p001-s0{i}.json" for i in range(1, 5)],
]


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def event_lists(doc):
    return [measure["events"] for measure in doc["measures"]]


def decode_gray_png(path: Path):
    """Decode the detector's 8-bit non-interlaced grayscale PNG with stdlib."""
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError(f"not a PNG: {path}")
    pos = 8
    idat = []
    width = height = bit_depth = color_type = interlace = None
    while pos + 12 <= len(data):
        length = struct.unpack(">I", data[pos:pos + 4])[0]
        kind = data[pos + 4:pos + 8]
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if kind == b"IHDR":
            width, height, bit_depth, color_type, _, _, interlace = struct.unpack(
                ">IIBBBBB", body,
            )
        elif kind == b"IDAT":
            idat.append(body)
        elif kind == b"IEND":
            break
    if (
        width is None or height is None or bit_depth != 8
        or color_type != 0 or interlace != 0
    ):
        raise ValueError(f"unsupported normalized PNG: {path}")
    raw = zlib.decompress(b"".join(idat))
    stride = width
    if len(raw) != height * (stride + 1):
        raise ValueError("unexpected PNG scanline length")
    rows = []
    previous = bytearray(stride)
    cursor = 0
    for _ in range(height):
        filter_type = raw[cursor]
        cursor += 1
        scan = bytearray(raw[cursor:cursor + stride])
        cursor += stride
        if filter_type == 1:
            for x in range(stride):
                left = scan[x - 1] if x else 0
                scan[x] = (scan[x] + left) & 255
        elif filter_type == 2:
            for x in range(stride):
                scan[x] = (scan[x] + previous[x]) & 255
        elif filter_type == 3:
            for x in range(stride):
                left = scan[x - 1] if x else 0
                scan[x] = (scan[x] + ((left + previous[x]) >> 1)) & 255
        elif filter_type == 4:
            for x in range(stride):
                left = scan[x - 1] if x else 0
                up = previous[x]
                up_left = previous[x - 1] if x else 0
                estimate = left + up - up_left
                distances = (
                    abs(estimate - left), abs(estimate - up),
                    abs(estimate - up_left),
                )
                predictor = (
                    left if distances[0] <= distances[1] and distances[0] <= distances[2]
                    else up if distances[1] <= distances[2] else up_left
                )
                scan[x] = (scan[x] + predictor) & 255
        elif filter_type != 0:
            raise ValueError(f"unsupported PNG filter {filter_type}")
        rows.append(scan)
        previous = scan
    return width, height, rows


def key_gap_probe(png_path: Path, raw_path: Path):
    """Independently verify the bounded opening key-signature zone is empty."""
    raw = load(raw_path)
    result = {
        "png_sha256": sha(png_path),
        "raw_sha256": sha(raw_path),
        "raw_key_candidates": [
            row for row in raw
            if str(row.get("cls", "")).startswith("keySig_")
        ],
    }
    clefs = [
        row for row in raw
        if str(row.get("cls", "")).startswith("clef_")
    ]
    if len(clefs) != 1 or result["raw_key_candidates"]:
        result.update(verified=False, reason="missing/ambiguous clef or raw key row")
        return result
    clef = clefs[0]["xyxy"]
    left = math.ceil(clef[2] + 3.0)
    following = []
    for row in raw:
        cls = str(row.get("cls", ""))
        box = row.get("xyxy")
        if not isinstance(box, list) or len(box) != 4 or box[0] < clef[2] - 1.0:
            continue
        if cls.startswith((
            "meterSig_", "note_", "rest_", "grace", "barLine_", "accid_",
        )):
            following.append((box[0], cls))
    if not following:
        result.update(verified=False, reason="no following music symbol bound")
        return result
    right = math.floor(min(following)[0] - 2.0)
    width, height, rows = decode_gray_png(png_path)
    groups = []
    start = None
    for y, row in enumerate(rows):
        if sum(1 for value in row if value < 180) > width * 0.8:
            if start is None:
                start = y
        elif start is not None:
            groups.append([start, y - 1])
            start = None
    if start is not None:
        groups.append([start, height - 1])
    result.update({
        "image_px": [width, height],
        "clef_box": clef,
        "key_zone_x": [left, right],
        "first_following_symbol": min(following)[1],
        "first_following_x": min(following)[0],
        "staff_groups": groups,
    })
    if width != 2380 or len(groups) != 5 or right <= left:
        result.update(verified=False, reason="unexpected normalized staff geometry")
        return result
    top, bottom = groups[0][0], groups[-1][1]
    excluded = set()
    for first, last in groups:
        excluded.update(range(max(top, first - 3), min(bottom, last + 3) + 1))
    ink = []
    for y in range(top, bottom + 1):
        if y in excluded:
            continue
        for x in range(left, right + 1):
            if rows[y][x] < 180:
                ink.append([x, y])
    result.update({
        "staff_band_y": [top, bottom],
        "staff_antialias_exclusion_px": 3,
        "nonstaff_dark_pixels_in_key_zone": len(ink),
        "dark_pixel_sample": ink[:12],
        "verified": not ink,
    })
    return result


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    lock = load(LOCK)
    identity = load(AFTER / "logs/worker-identity.json")
    old_identity = load(OLD / "logs/worker-identity.json")
    identity_keys = (
        "protocol_version", "model_id", "model_version", "prompt_version",
        "source_sha256", "weights_sha256", "params_hash", "device",
    )
    run_checks = {}
    for run, expected_count in (("p000", 4), ("d050", 1), ("r160-p000", 4), ("r160-p001", 4)):
        stdout = load(AFTER / "logs" / f"{run}.stdout")
        hashes_ok = all(
            sha(AFTER / run / f"{system['system_id']}.json") == system["result_sha256"]
            for system in stdout["systems"]
        )
        run_checks[run] = {
            "stderr_empty": (AFTER / "logs" / f"{run}.stderr").stat().st_size == 0,
            "identity_matches_lock": all(stdout.get(key) == lock.get(key) for key in identity_keys),
            "all_result_hashes_match_stdout": hashes_ok,
            "systems": stdout.get("systems_recognized"),
            "expected_systems": expected_count,
        }

    schema_ok = 0
    schema_errors = []
    for rel in ALL_RELS:
        errors = list(validator.iter_errors(load(AFTER / rel)))
        if errors:
            schema_errors.append({"path": rel, "errors": [error.message for error in errors[:3]]})
        else:
            schema_ok += 1

    old_docs = {rel: load(OLD / rel) for rel in ALL_RELS}
    new_docs = {rel: load(AFTER / rel) for rel in ALL_RELS}
    changed_rels = sorted(rel for rel in ALL_RELS if sha(OLD / rel) != sha(AFTER / rel))
    unchanged_outputs = {
        rel: old_docs[rel] == new_docs[rel] for rel in ALL_RELS
    }

    unchanged_core = {}
    warning_transform = {}
    uncertainty_transform = {}
    for rel in CHANGED:
        old_doc, new_doc = old_docs[rel], new_docs[rel]
        opening = rel in OPENING
        expected_new_warning = KEY_EXPLICIT if opening else KEY_INHERITED
        unchanged_core[rel] = (
            event_lists(old_doc) == event_lists(new_doc)
            and [m.get("attributes") for m in old_doc["measures"]]
                == [m.get("attributes") for m in new_doc["measures"]]
            and all(
                old_doc.get(key) == new_doc.get(key)
                for key in old_doc.keys() - {"measures", "uncertainties"}
            )
            and old_doc["key"] == new_doc["key"] == {"fifths": 0, "mode": None}
        )
        warning_transform[rel] = (
            len(old_doc["measures"]) == len(new_doc["measures"])
            and all(
                old_m["warnings"].count(KEY_FALLBACK) == 1
                and new_m["warnings"].count(expected_new_warning) == 1
                and [w for w in old_m["warnings"] if w != KEY_FALLBACK]
                    == [w for w in new_m["warnings"] if w != expected_new_warning]
                for old_m, new_m in zip(old_doc["measures"], new_doc["measures"])
            )
        )
        old_ids = [str(u["id"]) for u in old_doc["uncertainties"]]
        new_ids = [str(u["id"]) for u in new_doc["uncertainties"]]
        old_without = [u for u in old_doc["uncertainties"] if u["id"] != "sem-key-fallback-001"]
        new_without = [
            u for u in new_doc["uncertainties"] if u["id"] != "sem-key-inherited-001"
        ]
        uncertainty_transform[rel] = (
            old_ids.count("sem-key-fallback-001") == 1
            and old_without == new_without
            and (
                new_ids.count("sem-key-inherited-001") == 0
                if opening else new_ids.count("sem-key-inherited-001") == 1
            )
        )

    old_s01 = HERE / "artifacts/after-slice11/raw-evidence/p000-s01.raw-adaptive.json"
    old_s01_png = HERE / "artifacts/after-slice11/raw-evidence/p000-s01.normalized.png"
    probes = {
        rel: key_gap_probe(
            AFTER / "raw-evidence" / f"{name}.normalized.png",
            AFTER / "raw-evidence" / f"{name}.raw-adaptive.json",
        )
        for rel, name in OPENING.items()
    }

    checks = {
        "new_identity_matches_lock": all(identity.get(key) == lock.get(key) for key in identity_keys),
        "source_identity_is_new": lock["source_sha256"] == NEW_SOURCE == identity["source_sha256"],
        "source_identity_changed_from_old": old_identity["source_sha256"] == OLD_SOURCE != NEW_SOURCE,
        "weights_and_params_unchanged": all(
            identity[key] == old_identity[key]
            for key in ("weights_sha256", "params_hash")
        ),
        "all_runs_have_empty_stderr": all(item["stderr_empty"] for item in run_checks.values()),
        "all_runs_match_lock_identity": all(
            item["identity_matches_lock"] for item in run_checks.values()
        ),
        "all_result_hashes_match_stdout": all(
            item["all_result_hashes_match_stdout"] for item in run_checks.values()
        ),
        "recognized_4_1_4_4_systems": [
            run_checks[name]["systems"] for name in ("p000", "d050", "r160-p000", "r160-p001")
        ] == [4, 1, 4, 4],
        "strict_schema_13_of_13": schema_ok == 13 and not schema_errors,
        "changed_outputs_are_exactly_eight_opening_page_systems": changed_rels == CHANGED,
        "five_other_outputs_are_byte_identical": all(
            unchanged_outputs[rel] for rel in ALL_RELS if rel not in CHANGED
        ),
        "events_attributes_values_and_other_top_fields_unchanged": all(unchanged_core.values()),
        "each_measure_replaces_only_key_provenance_warning": all(warning_transform.values()),
        "only_one_key_uncertainty_is_removed_or_replaced_per_output": all(
            uncertainty_transform.values()
        ),
        "two_real_opening_key_zones_are_pixel_empty": all(
            probe.get("verified") is True for probe in probes.values()
        ),
        "saved_p000_s01_raw_and_normalized_identical_to_slice11": (
            sha(AFTER / "raw-evidence/p000-s01.raw-adaptive.json") == sha(old_s01)
            and sha(AFTER / "raw-evidence/p000-s01.normalized.png") == sha(old_s01_png)
        ),
    }

    result = {
        "scope": (
            "D-053 in-progress slice 12: opening-page empty key-signature pixel "
            "evidence resolves fifths=0 and carries it to following systems on "
            "the same page; later pages keep fallback"
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "schema_valid": schema_ok,
        "schema_errors": schema_errors,
        "changed_outputs": changed_rels,
        "unchanged_other_outputs": unchanged_outputs,
        "run_checks": run_checks,
        "opening_key_gap_probes": probes,
        "acceptance_claimed": False,
    }
    (AFTER / "audit-empty-key-slice.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
    )
    print(json.dumps({
        "expectations_pass": result["expectations_pass"],
        "expectation_count": result["expectation_count"],
        "failed": [key for key, value in checks.items() if not value],
        "schema_valid": schema_ok,
    }, ensure_ascii=False))
    if not all(checks.values()) or schema_errors:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
