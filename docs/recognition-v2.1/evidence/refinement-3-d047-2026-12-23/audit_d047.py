#!/usr/bin/env python3
"""Read-only audit of D-047's five strict host results and regressions."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path

from jsonschema import Draft202012Validator

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
V15 = ROOT / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v15-host-unseen-review"


def digest(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def clipped_bbox(raw: list[float], width: int, height: int) -> list[float]:
    x0, y0, x1, y1 = raw
    vx0, vy0 = max(0.0, x0), max(0.0, y0)
    vx1, vy1 = min(float(width), x1), min(float(height), y1)
    assert vx0 < vx1 and vy0 < vy1
    return [round(vx0 / width, 6), round(vy0 / height, 6),
            round(vx1 / width, 6), round(vy1 / height, 6)]


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--manifest", type=Path,
                    default=V15 / "artifacts/leyenda-p1/p000.manifest.json")
    ap.add_argument("--lock", type=Path, default=ROOT / "tools/local-pitch-detector/lock.json")
    ap.add_argument("--results", type=Path, default=HERE / "artifacts/results")
    ap.add_argument("--direct-results", type=Path, default=HERE / "artifacts/direct-line-results")
    ap.add_argument("--before-host", type=Path, default=HERE / "artifacts/before-regress-host")
    ap.add_argument("--summary", type=Path, default=HERE / "logs/after-rebuilt-full.stdout.txt")
    ap.add_argument("--identity", type=Path, default=HERE / "logs/after-identity.json")
    ap.add_argument("--candidates", type=Path,
                    default=HERE / "artifacts/direct-analysis/candidates.json")
    ap.add_argument("--normalization", type=Path,
                    default=HERE / "artifacts/direct-analysis/normalization-report.json")
    ap.add_argument("--raw-sys1", type=Path,
                    default=HERE / "artifacts/detector-raw/raw-adaptive-sys1.json")
    args = ap.parse_args()

    schema = load(ROOT / "contracts/recognition/schema/line-result-1.1.schema.json")
    Draft202012Validator.check_schema(schema)
    validator = Draft202012Validator(schema)
    lock = load(args.lock)
    identity = load(args.identity)
    manifest = load(args.manifest)
    summary = load(args.summary)
    systems = manifest["systems"]
    by_id = {s["system_id"]: s for s in systems}

    checks = {}
    checks["manifest_has_five_systems"] = len(systems) == 5
    checks["host_summary_recognized_five"] = (
        summary.get("systems_recognized") == 5
        and [row["system_id"] for row in summary.get("systems", [])]
        == [s["system_id"] for s in systems]
    )
    checks["host_identity_equals_lock"] = all(
        summary.get(key) == value for key, value in lock.items()
    )
    checks["worker_identity_equals_lock"] = all(
        identity.get(key) == value for key, value in lock.items()
    )

    rows = []
    summary_by_id = {row["system_id"]: row for row in summary.get("systems", [])}
    for system in systems:
        sid = system["system_id"]
        path = args.results / f"{sid}.json"
        data = load(path)
        errors = sorted(
            [f"{list(err.absolute_path)}: {err.message}" for err in validator.iter_errors(data)]
        )
        events = [event for measure in data["measures"] for event in measure["events"]]
        event_ids = [event["id"] for event in events]
        event_id_set = set(event_ids)
        observed_ids = [obs["id"] for obs in data["observations"]]
        refs_ok = all(
            event_id in event_id_set
            and next(event for event in events if event["id"] == event_id)["kind"] == "note"
            for obs in data["observations"] for event_id in obs["event_ids"]
        )
        binding = {
            "system_id_matches_manifest": data["system_id"] == sid,
            "crop_sha256_matches_manifest": data["crop_sha256"] == system["crop_sha256"],
            "model_id_matches_lock": data["model_id"] == lock["model_id"],
            "model_version_matches_lock": data["model_version"] == lock["model_version"],
            "prompt_version_matches_lock": data["prompt_version"] == lock["prompt_version"],
        }
        srow = summary_by_id.get(sid, {})
        summary_matches = {
            "events": srow.get("events") == len(events),
            "measures": srow.get("measures") == len(data["measures"]),
            "uncertainties": srow.get("uncertainties") == len(data["uncertainties"]),
            "result_sha256": srow.get("result_sha256") == digest(path),
        }

        direct = load(args.direct_results / f"{sid}.json")
        direct_base = dict(direct)
        direct_base.pop("schema_version")
        host_base = dict(data)
        host_base.pop("schema_version")
        host_base.pop("observations")
        direct_equivalent = direct["schema_version"] == "recognition.line_result/1.0" and direct_base == host_base
        old_v15 = V15 / f"artifacts/leyenda-p1/per-system/{sid}.json"
        before_host = args.before_host / f"{sid}.json"
        rows.append({
            "system_id": sid,
            "file_sha256": digest(path),
            "schema_version": data["schema_version"],
            "schema_error_count": len(errors),
            "schema_errors": errors,
            "events": len(events),
            "measures": len(data["measures"]),
            "uncertainties": len(data["uncertainties"]),
            "observations": len(data["observations"]),
            "event_ids_unique": len(event_ids) == len(event_id_set),
            "observation_ids_unique": len(observed_ids) == len(set(observed_ids)),
            "observation_event_refs_are_existing_notes": refs_ok,
            "binding": binding,
            "host_summary_matches": summary_matches,
            "host_v11_semantic_payload_equals_direct_v10": direct_equivalent,
            "v15_legacy_direct_file_exists": old_v15.is_file(),
            "v15_legacy_direct_byte_identical": old_v15.is_file() and digest(old_v15) == digest(args.direct_results / f"{sid}.json"),
            "before_fix_host_file_exists": before_host.is_file(),
            "before_fix_host_byte_identical": before_host.is_file() and digest(before_host) == digest(path),
        })

    checks["all_five_strict_schema_zero_errors"] = all(row["schema_error_count"] == 0 for row in rows)
    checks["all_five_identity_bindings_pass"] = all(all(row["binding"].values()) for row in rows)
    checks["all_five_summary_counts_and_hashes_match"] = all(all(row["host_summary_matches"].values()) for row in rows)
    checks["all_five_observation_refs_valid_and_unique_ids"] = all(
        row["observation_event_refs_are_existing_notes"] and row["event_ids_unique"]
        and row["observation_ids_unique"] for row in rows
    )
    checks["all_five_host_semantic_payloads_equal_direct"] = all(
        row["host_v11_semantic_payload_equals_direct_v10"] for row in rows
    )
    checks["s02_s05_regression_before_host_byte_identical"] = all(
        row["before_fix_host_byte_identical"] for row in rows if row["system_id"] != "p000-s01"
    )
    checks["s02_s05_v15_direct_results_byte_identical"] = all(
        row["v15_legacy_direct_byte_identical"] for row in rows if row["system_id"] != "p000-s01"
    )
    checks["s01_legacy_had_no_result"] = rows[0]["system_id"] == "p000-s01" and not rows[0]["v15_legacy_direct_file_exists"]
    checks["s01_before_host_had_no_result"] = not rows[0]["before_fix_host_file_exists"]

    # Geometry boundary evidence: the fixed projection must clamp exactly the
    # three s01 note boxes that cross the bottom of the 2380x136 detector crop.
    norm = load(args.normalization)
    height = next(row["bottom"] for row in norm["meta"]["1"] if int(row["sys"]) == 1)
    candidates = load(args.candidates)
    sys1 = [c for c in candidates["pages"]["1"]["candidates"] if int(c["system"]) == 1]
    s01 = load(args.results / "p000-s01.json")
    events_by_id = {
        e["id"]: e for measure in s01["measures"] for e in measure["events"]
    }
    oob_rows = []
    for c in sys1:
        x0, y0, x1, y1 = c["bbox"]
        if x0 < 0 or y0 < 0 or x1 > 2380 or y1 > height:
            eid = f"n{int(c['index']) + 1:03d}"
            expected = clipped_bbox(c["bbox"], 2380, height)
            actual = events_by_id.get(eid, {}).get("bbox")
            oob_rows.append({
                "candidate_index": c["index"],
                "event_id": eid,
                "raw_bbox": c["bbox"],
                "crop_size": [2380, height],
                "expected_visible_bbox": expected,
                "result_bbox": actual,
                "matches": actual == expected,
            })
    raw = load(args.raw_sys1)
    raw_oob = [
        {"row": i, "cls": row.get("cls"), "bbox": row.get("xyxy")}
        for i, row in enumerate(raw)
        if row.get("xyxy") and (
            row["xyxy"][0] < 0 or row["xyxy"][1] < 0
            or row["xyxy"][2] > 2380 or row["xyxy"][3] > height
        )
    ]
    geometry = {
        "detector_crop_size": [2380, height],
        "oob_candidate_count": len(oob_rows),
        "oob_notes": oob_rows,
        "raw_adaptive_oob_count": len(raw_oob),
        "raw_adaptive_oob_rows": raw_oob,
    }
    checks["s01_exactly_three_oob_note_boxes_and_all_clipped_to_visible_extent"] = (
        len(oob_rows) == 3 and all(row["matches"] for row in oob_rows)
    )
    checks["s01_raw_has_three_oob_note_rows_plus_nonprojected_clef"] = (
        len(raw_oob) == 4
        and sum(row["cls"] == "note_16th" for row in raw_oob) == 3
        and sum(row["cls"] == "clef_G2" for row in raw_oob) == 1
    )

    out = {
        "scope": "D-047 host path strict schema/identity/binding and s01-s05 regression audit",
        "manifest_sha256": digest(args.manifest),
        "lock_sha256": digest(args.lock),
        "schema_sha256": digest(ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"),
        "checks": checks,
        "all_checks_pass": all(checks.values()),
        "results": rows,
        "geometry_boundary": geometry,
    }
    print(json.dumps(out, ensure_ascii=False, indent=2))
    raise SystemExit(0 if out["all_checks_pass"] else 1)


if __name__ == "__main__":
    main()
