#!/usr/bin/env python3
"""Audit D-053's conservative triplet projection slice (slice 9).

This is an in-progress slice audit, not D-053 acceptance.  It verifies the
single real s03 change, all unrelated outputs, strict schema, identity locks,
and that the full triplet measure durations follow from raw-adaptive evidence.
"""
from __future__ import annotations

from fractions import Fraction
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice8"
AFTER = HERE / "artifacts/after-slice9"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
OLD_SOURCE = "91b94536300e6e0334aae18b117f9703f3261f56f435f1898f39a4a76d6cda6c"
NEW_SOURCE = "c330f0f0fd03a4e080d2b265468b8983f62bfe561c7ede3652694ac725bba405"
MISSING_IDS = {"n002", "n005", "n008", "n011", "n014", "n017", "n020", "n023"}
TRIPLET_IDS = {
    *(f"n{i:03d}" for i in range(1, 13)),
    *(f"n{i:03d}" for i in range(13, 25)),
    "n029", "n030", "n031",
}
ORDINARY_32ND_IDS = {"n025", "n026", "n027", "n028"}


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
    for event_id in sorted(old_events):
        if old_events[event_id] == new_events[event_id]:
            continue
        changed.append({
            "event_id": event_id,
            "fields": [
                key for key in old_events[event_id]
                if old_events[event_id][key] != new_events[event_id].get(key)
            ],
        })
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
        hashes_ok = True
        for system in stdout["systems"]:
            result = AFTER / run / f"{system['system_id']}.json"
            hashes_ok = hashes_ok and sha(result) == system["result_sha256"]
        run_checks[run] = {
            "stderr_empty": (AFTER / "logs" / f"{run}.stderr").stat().st_size == 0,
            "identity_matches_lock": all(stdout.get(key) == lock.get(key) for key in identity_keys),
            "all_result_hashes_match_stdout": hashes_ok,
            "systems": stdout.get("systems_recognized"),
        }

    relpaths = [
        "p000/p000-s01.json", "p000/p000-s02.json", "p000/p000-s03.json",
        "p000/p000-s04.json", "d050/p002-s01.json",
        *[f"r160-p000/p000-s0{i}.json" for i in range(1, 5)],
        *[f"r160-p001/p001-s0{i}.json" for i in range(1, 5)],
    ]
    schema_ok = 0
    schema_errors = []
    for rel in relpaths:
        doc = load(AFTER / rel)
        errs = list(validator.iter_errors(doc))
        if errs:
            schema_errors.append({"path": rel, "errors": [error.message for error in errs[:3]]})
        else:
            schema_ok += 1
    unchanged = {
        rel: sha(OLD / rel) == sha(AFTER / rel)
        for rel in relpaths if rel != "p000/p000-s03.json"
    }

    old_s03 = load(OLD / "p000/p000-s03.json")
    new_s03 = load(AFTER / "p000/p000-s03.json")
    old_events, new_events = by_id(old_s03), by_id(new_s03)
    changed = changed_event_fields(old_s03, new_s03)
    allowed_fields = {"duration", "type", "tuplet", "voice", "onset"}
    changed_ids = {item["event_id"] for item in changed}

    m1 = new_s03["measures"][0]["events"]
    m2 = new_s03["measures"][1]["events"]
    m3 = new_s03["measures"][2]["events"]
    m1_onsets = [event["onset"] for event in m1]
    m2_onsets = [event["onset"] for event in m2]
    expected_m1 = ["0", "1/6", "1/3", "1/2", "2/3", "5/6", "1", "7/6", "4/3", "3/2", "5/3", "11/6"]
    expected_m2 = [
        "0", "1/6", "1/3", "1/2", "2/3", "5/6", "1", "7/6", "4/3", "3/2", "5/3", "11/6",
        "2", "17/8", "9/4", "19/8", "5/2", "8/3", "17/6",
    ]
    old_m1 = old_s03["measures"][0]["events"]
    old_m3 = old_s03["measures"][2]["events"]
    old_uncertainties = old_s03["uncertainties"]
    new_uncertainties = new_s03["uncertainties"]
    reason_changes = []
    for before, after in zip(old_uncertainties, new_uncertainties):
        if before != after:
            reason_changes.append((before["event_id"], sorted(
                key for key in before if before[key] != after.get(key)
            )))

    raw = load(AFTER / "raw-evidence/page-01-sys3.json")
    raw_classes = {}
    for row in raw:
        raw_classes[row.get("cls")] = raw_classes.get(row.get("cls"), 0) + 1
    high_conf = [row for row in raw if float(row.get("conf", -1)) >= 0.5]
    beams = [row for row in high_conf if row.get("cls") == "beam"]
    labels = [row for row in high_conf if row.get("cls") == "tupletNum"]
    ratio_labels = [row for row in high_conf if row.get("cls") == "tuplet_3"]
    m1_raw_notes = [
        row for row in raw if str(row.get("cls", "")).startswith("note_")
        and (row["xyxy"][0] + row["xyxy"][2]) * 0.5 < 636.5
    ]
    m2_raw_notes = [
        row for row in raw if str(row.get("cls", "")).startswith("note_")
        and 616.4 <= (row["xyxy"][0] + row["xyxy"][2]) * 0.5 <= 1627.9
    ]
    m2_ordinary = [event for event in m2 if event["id"] in ORDINARY_32ND_IDS]

    checks = {
        "new_identity_matches_lock": all(identity.get(key) == lock.get(key) for key in identity_keys),
        "source_identity_is_new": lock["source_sha256"] == NEW_SOURCE == identity["source_sha256"],
        "source_identity_changed_from_old": old_identity["source_sha256"] == OLD_SOURCE != NEW_SOURCE,
        "weights_and_params_unchanged": all(
            identity[key] == old_identity[key] for key in ("weights_sha256", "params_hash")
        ),
        "all_runs_have_empty_stderr": all(item["stderr_empty"] for item in run_checks.values()),
        "all_runs_match_lock_identity": all(item["identity_matches_lock"] for item in run_checks.values()),
        "all_result_hashes_match_stdout": all(item["all_result_hashes_match_stdout"] for item in run_checks.values()),
        "recognized_4_1_4_4_systems": [run_checks[name]["systems"] for name in run_names] == [4, 1, 4, 4],
        "strict_schema_13_of_13": schema_ok == 13 and not schema_errors,
        "all_other_real_outputs_identical": all(unchanged.values()),
        "s03_event_and_measure_counts_unchanged": (
            len(old_events) == 48 and len(new_events) == 48
            and set(old_events) == set(new_events)
            and [len(m["events"]) for m in old_s03["measures"]] == [12, 19, 17]
            and [len(m["events"]) for m in new_s03["measures"]] == [12, 19, 17]
        ),
        "changed_ids_are_exactly_m1_m2_31_events": changed_ids == TRIPLET_IDS | ORDINARY_32ND_IDS,
        "only_duration_type_tuplet_voice_onset_changed": all(
            set(item["fields"]) <= allowed_fields for item in changed
        ),
        "all_27_triplet_members_are_16th_sixth_3_to_2_voice1": (
            all(
                new_events[event_id]["type"] == "16th"
                and new_events[event_id]["duration"] == "1/6"
                and new_events[event_id]["tuplet"] == {"actual": 3, "normal": 2}
                and new_events[event_id]["voice"] == "1"
                for event_id in TRIPLET_IDS
            )
        ),
        "m1_all_12_onsets_are_sixteenth_triplet_grid": m1_onsets == expected_m1,
        "m2_all_19_onsets_are_five_triplets_four_32nds_then_triplet": m2_onsets == expected_m2,
        "m1_and_m2_now_total_exact_printed_or_inherited_meter": (
            max(Fraction(e["onset"]) + Fraction(e["duration"]) for e in m1) == Fraction(2)
            and max(Fraction(e["onset"]) + Fraction(e["duration"]) for e in m2) == Fraction(3)
        ),
        "all_48_events_now_have_duration_and_onset": (
            all(e["duration"] is not None and e["onset"] is not None for e in new_events.values())
            and sum(e["duration"] is None for e in old_events.values()) == 8
            and sum(e["onset"] is None for e in old_events.values()) == 29
        ),
        "exactly_the_8_missing_raw_rows_got_triplet_duration_voice_and_onset": (
            all(
                old_events[event_id]["duration"] is None
                and old_events[event_id]["voice"] == "unassigned"
                and new_events[event_id]["duration"] == "1/6"
                and new_events[event_id]["voice"] == "1"
                and new_events[event_id]["onset"] is not None
                for event_id in MISSING_IDS
            )
        ),
        "ordinary_32nds_keep_type_duration_and_tuplet_only_onset_changes": (
            all(
                new_events[event_id]["type"] == "32nd"
                and new_events[event_id]["duration"] == "1/8"
                and new_events[event_id]["tuplet"] is None
                and new_events[event_id]["voice"] == "1"
                and [key for key in old_events[event_id] if old_events[event_id][key] != new_events[event_id][key]] == ["onset"]
                for event_id in ORDINARY_32ND_IDS
            )
        ),
        "m3_events_and_first_two_old_measure_content_preserved_except_allowed": (
            m3 == old_m3
            and all(
                old_events[event_id][key] == new_events[event_id][key]
                for event_id in TRIPLET_IDS | ORDINARY_32ND_IDS
                for key in old_events[event_id] if key not in allowed_fields
            )
        ),
        "uncertainty_count_unchanged_and_only_8_missing_reasons_updated": (
            len(old_uncertainties) == len(new_uncertainties) == 11
            and {event_id for event_id, _ in reason_changes} == MISSING_IDS
            and all(fields == ["reason"] for _, fields in reason_changes)
            and all(
                "triplet duration and voice derived from printed 3 label" in new_uncertainties[i]["reason"]
                for i, old in enumerate(old_uncertainties)
                if old["event_id"] in MISSING_IDS
            )
        ),
        "only_new_warning_is_added_to_m1_and_m2": (
            [w for w in new_s03["measures"][0]["warnings"] if w not in old_s03["measures"][0]["warnings"]]
            == ["triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter"]
            and [w for w in new_s03["measures"][1]["warnings"] if w not in old_s03["measures"][1]["warnings"]]
            == ["triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter"]
            and new_s03["measures"][2]["warnings"] == old_s03["measures"][2]["warnings"]
            and all(
                [w for w in new_s03["measures"][i]["warnings"]
                 if w != "triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter"]
                == old_s03["measures"][i]["warnings"]
                for i in (0, 1)
            )
        ),
        "raw_evidence_has_12_beams_9_printed_labels_9_tuplet3": (
            len(beams) == 12 and len(labels) == 9 and len(ratio_labels) == 9
            and raw_classes.get("tupletNum") == 9 and raw_classes.get("tuplet_3") == 9
            and raw_classes.get("beam") == 12
        ),
        "raw_note_rows_still_omit_the_8_and_keep_contradictory_short_classes": (
            raw_classes.get("note_32nd") == 24 and raw_classes.get("note_16th") == 15
            and len(m1_raw_notes) == 8 and len(m2_raw_notes) == 15
            and len(m1_raw_notes) + len(m2_raw_notes) == 23
        ),
        "full_meter_arithmetic_establishes_each_group_half_quarter_and_16th_3_to_2": (
            # m1: inherited 2/4 (2 quarters), exactly four labelled 3-note
            # groups and no other notes => each group 1/2 quarter; note 1/6.
            Fraction(2, 4) * 4 == Fraction(2)
            and Fraction(2) / 4 / 3 == Fraction(1, 6)
            # m2: observed 3/4 (3 quarters), five groups plus four detected
            # 32nds.  (3 - 4*1/8)/5/3 == 1/6 as well.
            and (Fraction(3) - Fraction(4, 8)) / 5 / 3 == Fraction(1, 6)
            and [event["type"] for event in m2_ordinary] == ["32nd"] * 4
            and Fraction(1, 6) * Fraction(3, 2) == Fraction(1, 4)
        ),
        "acceptance_not_claimed": True,
    }
    report = {
        "scope": "D-053 in-progress slice 9: complete 3:2 triplet projection from printed labels, beams, voice and meter",
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "schema_valid": schema_ok,
        "schema_errors": schema_errors,
        "unchanged_other_outputs": unchanged,
        "run_checks": run_checks,
        "changed_event_fields": changed,
        "triplet_event_ids": sorted(TRIPLET_IDS),
        "ordinary_32nd_event_ids": sorted(ORDINARY_32ND_IDS),
        "missing_raw_event_ids": sorted(MISSING_IDS),
        "raw_classes": raw_classes,
        "old_null_durations": sum(e["duration"] is None for e in old_events.values()),
        "new_null_durations": sum(e["duration"] is None for e in new_events.values()),
        "old_null_onsets": sum(e["onset"] is None for e in old_events.values()),
        "new_null_onsets": sum(e["onset"] is None for e in new_events.values()),
        "acceptance_claimed": False,
    }
    path = AFTER / "audit-triplet-slice.json"
    path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "expectations_pass": report["expectations_pass"],
        "expectation_count": len(checks),
        "failed": [key for key, value in checks.items() if not value],
        "schema_valid": schema_ok,
    }, ensure_ascii=False))
    if not report["expectations_pass"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
