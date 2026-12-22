#!/usr/bin/env python3
"""Audit D-053's vertical measure-frame guard for raw rest projection.

This is an in-progress slice audit only.  It proves that the high-confidence
raw rest candidate caused by the printed measure number 7 above the staff is
no longer projected as a sounding rest, while every accepted event other than
the first note onset remains identical and all unrelated real outputs stay
byte/JSON identical.  It does not close D-053 or claim G-A/G-B/iPad acceptance.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice7"
AFTER = HERE / "artifacts/after-slice8"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
NEW_SOURCE = "91b94536300e6e0334aae18b117f9703f3261f56f435f1898f39a4a76d6cda6c"
OLD_SOURCE = "84c7ed88c6fdfdfee9ed2c986b84de557779f9b0c134aa6ccd0ab13db64faf72"
MISSING_IDS = {"n002", "n005", "n008", "n011", "n014", "n017", "n020", "n023"}


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def events(doc):
    return [event for measure in doc["measures"] for event in measure["events"]]


def by_id(doc):
    return {event["id"]: event for event in events(doc)}


def changed_event_fields(old_doc, new_doc):
    old_events, new_events = by_id(old_doc), by_id(new_doc)
    changed = []
    for event_id in sorted(oe := old_events.keys() & new_events.keys()):
        if old_events[event_id] == new_events[event_id]:
            continue
        fields = [
            key for key in old_events[event_id]
            if old_events[event_id][key] != new_events[event_id].get(key)
        ]
        changed.append({"event_id": event_id, "fields": fields})
    return changed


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

    run_names = ("p000", "d050", "r160-p000", "r160-p001")
    run_checks = {}
    stdout_by_run = {}
    for run in run_names:
        stdout = load(AFTER / "logs" / f"{run}.stdout")
        stdout_by_run[run] = stdout
        result_hashes_ok = True
        for system in stdout["systems"]:
            result = AFTER / run / f"{system['system_id']}.json"
            result_hashes_ok = result_hashes_ok and sha(result) == system["result_sha256"]
        run_checks[run] = {
            "stderr_empty": (AFTER / "logs" / f"{run}.stderr").stat().st_size == 0,
            "identity_matches_lock": all(
                stdout.get(key) == lock.get(key) for key in identity_keys
            ),
            "all_result_hashes_match_stdout": result_hashes_ok,
            "systems": stdout.get("systems_recognized"),
        }

    relpaths = [
        "p000/p000-s01.json", "p000/p000-s02.json", "p000/p000-s03.json",
        "p000/p000-s04.json", "d050/p002-s01.json",
        "r160-p000/p000-s01.json", "r160-p000/p000-s02.json",
        "r160-p000/p000-s03.json", "r160-p000/p000-s04.json",
        "r160-p001/p001-s01.json", "r160-p001/p001-s02.json",
        "r160-p001/p001-s03.json", "r160-p001/p001-s04.json",
    ]
    schema_ok = 0
    schema_errors = []
    for rel in relpaths:
        doc = load(AFTER / rel)
        errs = list(validator.iter_errors(doc))
        if errs:
            schema_errors.append({"path": rel, "errors": [e.message for e in errs[:3]]})
        else:
            schema_ok += 1
    unchanged = {
        rel: sha(OLD / rel) == sha(AFTER / rel)
        for rel in relpaths
        if rel != "p000/p000-s03.json"
    }

    old_s03 = load(OLD / "p000/p000-s03.json")
    new_s03 = load(AFTER / "p000/p000-s03.json")
    old_events, new_events = by_id(old_s03), by_id(new_s03)
    old_ids, new_ids = set(old_events), set(new_events)
    changed = changed_event_fields(old_s03, new_s03)
    missing = {
        event_id: new_events[event_id]
        for event_id in sorted(MISSING_IDS)
    }
    missing_still_unknown = all(
        event["type"] is None
        and event["duration"] is None
        and event["onset"] is None
        and event["voice"] == "unassigned"
        for event in missing.values()
    )

    raw = load(OLD / "raw-evidence/page-01-sys3.json")
    raw_rests = [
        row for row in raw
        if row.get("cls") == "rest_eighth"
        and row.get("xyxy") == [101.4, 110.3, 116.0, 126.0]
    ]
    measure_boxes = [
        row["xyxy"] for row in raw if row.get("cls") == "measure"
    ]
    raw_rest = raw_rests[0] if len(raw_rests) == 1 else None
    cx = (raw_rest["xyxy"][0] + raw_rest["xyxy"][2]) / 2 if raw_rest else None
    horizontal_measures = [
        box for box in measure_boxes
        if cx is not None and box[0] - 2.0 <= cx <= box[2] + 2.0
    ]
    vertically_outside = bool(raw_rest) and all(
        raw_rest["xyxy"][3] <= box[1] or raw_rest["xyxy"][1] >= box[3]
        for box in horizontal_measures
    )

    old_warnings = [m["warnings"] for m in old_s03["measures"]]
    new_warnings = [m["warnings"] for m in new_s03["measures"]]
    new_uncertainties = [
        u for u in new_s03["uncertainties"]
        if u not in old_s03["uncertainties"]
    ]
    added_uncertainties = new_uncertainties
    removed_uncertainties = [
        u for u in old_s03["uncertainties"]
        if u not in new_s03["uncertainties"]
    ]
    expected_uncertainty = {
        "id": "sem-rest-outside-measure-frame-001",
        "measure": None,
        "event_id": None,
        "bbox": None,
        "reason": (
            "raw rest rest_eighth is vertically outside every horizontally "
            "containing measure frame; not asserted"
        ),
        "kind": "missing_evidence",
    }

    checks = {
        "new_identity_matches_lock": all(
            identity.get(key) == lock.get(key) for key in identity_keys
        ),
        "source_identity_is_new": (
            lock["source_sha256"] == NEW_SOURCE == identity["source_sha256"]
        ),
        "source_identity_changed_from_old": (
            old_identity["source_sha256"] == OLD_SOURCE != NEW_SOURCE
        ),
        "weights_and_params_unchanged": all(
            identity[key] == old_identity[key]
            for key in ("weights_sha256", "params_hash")
        ),
        "all_runs_have_empty_stderr": all(
            check["stderr_empty"] for check in run_checks.values()
        ),
        "all_runs_match_lock_identity": all(
            check["identity_matches_lock"] for check in run_checks.values()
        ),
        "all_result_hashes_match_stdout": all(
            check["all_result_hashes_match_stdout"] for check in run_checks.values()
        ),
        "recognized_4_1_4_4_systems": [
            run_checks[name]["systems"] for name in run_names
        ] == [4, 1, 4, 4],
        "strict_schema_13_of_13": schema_ok == 13 and not schema_errors,
        "all_other_real_outputs_identical": all(unchanged.values()),
        "s03_event_count_49_to_48": len(old_events) == 49 and len(new_events) == 48,
        "only_r001_removed_no_event_added": (
            old_ids - new_ids == {"r001"} and new_ids - old_ids == set()
        ),
        "only_n001_onset_changed": (
            changed == [{"event_id": "n001", "fields": ["onset"]}]
            and old_events["n001"]["onset"] == "1/2"
            and new_events["n001"]["onset"] == "0"
        ),
        "m1_rest_warning_removed_others_unchanged": (
            old_warnings[0][:2] == new_warnings[0][:2]
            and old_warnings[0][3:] == new_warnings[0][2:]
            and "rest_projected_from_high_confidence_raw_rows" in old_warnings[0]
            and "rest_projected_from_high_confidence_raw_rows" not in new_warnings[0]
            and old_warnings[1:] == new_warnings[1:]
        ),
        "only_frame_guard_uncertainty_added": (
            added_uncertainties == [expected_uncertainty]
            and removed_uncertainties == []
        ),
        "raw_rest_is_horizontal_in_frame_but_vertical_outside": (
            raw_rest is not None
            and raw_rest["conf"] == 0.556
            and abs(cx - ((raw_rest["xyxy"][0] + raw_rest["xyxy"][2]) / 2)) < 1e-9
            and len(horizontal_measures) == 1
            and vertically_outside
        ),
        "missing_raw_rows_still_unknown_8": (
            len(missing) == 8 and missing_still_unknown
        ),
        "m2_m3_event_content_unchanged": (
            all(
                new_events[event_id] == old_events[event_id]
                for event_id in new_events
                if event_id != "n001"
            )
            and all(m["events"] == old_s03["measures"][1]["events"] for m in [new_s03["measures"][1]])
            and all(m["events"] == old_s03["measures"][2]["events"] for m in [new_s03["measures"][2]])
        ),
        "no_rest_event_remains_in_s03": not any(
            event["kind"] == "rest" for event in new_events.values()
        ),
        "acceptance_not_claimed": True,
    }
    report = {
        "scope": "D-053 in-progress slice 8: reject raw rest outside vertical measure frame",
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "schema_valid": schema_ok,
        "schema_errors": schema_errors,
        "unchanged_other_outputs": unchanged,
        "run_checks": run_checks,
        "changed_event_fields": changed,
        "removed_event_ids": sorted(old_ids - new_ids),
        "added_event_ids": sorted(new_ids - old_ids),
        "added_uncertainties": added_uncertainties,
        "removed_uncertainties": removed_uncertainties,
        "raw_rest": raw_rest,
        "horizontally_containing_measure_frames": horizontal_measures,
        "raw_rest_vertical_gap_px": (
            raw_rest["xyxy"][1] - horizontal_measures[0][1]
            if raw_rest and horizontal_measures else None
        ),
        "missing_rows_still_unknown": sorted(MISSING_IDS),
        "new_source_sha256": NEW_SOURCE,
        "old_source_sha256": OLD_SOURCE,
        "acceptance_claimed": False,
        "remaining": [
            "p000-s03 m1/m2 still have 8 missing raw rows with null rhythm/onset",
            "tuplets are not projected",
            "p000-s02 m3 inherited-meter total conflict remains",
            "p000-s04 rhythm still does not match inherited 2/4",
            "key fallback, cross-page context, tie/slur producer, fixed truth scoring",
            "final App simulator/iPad acceptance and G-A/G-B are not measured",
        ],
    }
    out = AFTER / "audit-rest-frame-slice.json"
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "expectations_pass": report["expectations_pass"],
        "expectation_count": report["expectation_count"],
        "failed": [name for name, ok in checks.items() if not ok],
        "schema_valid": schema_ok,
    }, ensure_ascii=False))
    raise SystemExit(0 if report["expectations_pass"] else 1)


if __name__ == "__main__":
    main()
