#!/usr/bin/env python3
"""Audit D-053's concurrent-voice triplet projection slice (slice 10).

This is an in-progress slice audit, not D-053 acceptance.  It verifies the
single real s04 change, all unrelated outputs, strict schema, identity locks,
and that the new duration/voice values follow independently from raw-adaptive
beams, printed 3 labels, and the inherited 2/4 meter.
"""
from __future__ import annotations

from collections import Counter
from fractions import Fraction
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice9"
AFTER = HERE / "artifacts/after-slice10"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
OLD_SOURCE = "c330f0f0fd03a4e080d2b265468b8983f62bfe561c7ede3652694ac725bba405"
NEW_SOURCE = "fa57cb7184b94bb2fd554ba7d735c30bdf0bc2975e5eb40d7f18d6be23cfc189"
CHANGED_IDS = {
    "n002", "n005", "n006", "n007", "n008", "n009", "n010", "n011",
    "n012", "n013", "n014", "n015", "n016", "n020",
    "n024", "n027", "n031", "n035", "n038", "n039", "n040", "n041",
    "n042", "n043", "n044",
}
LOW_IDS = [
    "n002", "n005", "n009", "n013", "n016", "n020",
    "n024", "n027", "n031", "n035", "n038", "n042",
]
HIGH_IDS = [
    "n001", "n003", "n004", "n006", "n007", "n008", "n010", "n011",
    "n012", "n014", "n015", "n017", "n018", "n019", "n021", "n022",
    "n023", "n025", "n026", "n028", "n029", "n030", "n032", "n033",
    "n034", "n036", "n037", "n039", "n040", "n041", "n043", "n044",
]
VOICE_CHANGES = {
    "n005": ("1", "2"), "n010": ("2", "1"), "n011": ("2", "1"),
    "n016": ("1", "2"), "n038": ("1", "2"),
}
TYPE_CHANGES = {
    "n005": ("32nd", "eighth"),
    "n009": ("32nd", "eighth"),
    "n016": ("32nd", "eighth"),
}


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
    for run in run_names:
        stdout = load(AFTER / "logs" / f"{run}.stdout")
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
        for rel in relpaths if rel != "p000/p000-s04.json"
    }

    old_s04 = load(OLD / "p000/p000-s04.json")
    new_s04 = load(AFTER / "p000/p000-s04.json")
    old_events, new_events = by_id(old_s04), by_id(new_s04)
    changed = changed_event_fields(old_s04, new_s04)
    changed_ids = {item["event_id"] for item in changed}
    allowed_fields = {"duration", "type", "tuplet", "voice", "onset"}
    m1_events = new_s04["measures"][0]["events"]
    m2_events = new_s04["measures"][1]["events"]

    def onset_grid(items):
        return [event["onset"] for event in items]

    high_1 = [event for event in m1_events if event["id"] in HIGH_IDS]
    high_2 = [event for event in m2_events if event["id"] in HIGH_IDS]
    low_1 = [event for event in m1_events if event["id"] in LOW_IDS]
    low_2 = [event for event in m2_events if event["id"] in LOW_IDS]
    expected_high = [str(Fraction(i, 8)) for i in range(16)]
    expected_low = ["0", "1/3", "2/3", "1", "4/3", "5/3"]

    def voice_ends(events):
        return {
            voice: max(
                Fraction(event["onset"]) + Fraction(event["duration"])
                for event in events if event["voice"] == voice
            )
            for voice in ("1", "2")
        }

    voice_changes = {
        event_id: (old_events[event_id]["voice"], new_events[event_id]["voice"])
        for event_id in sorted(old_events)
        if old_events[event_id]["voice"] != new_events[event_id]["voice"]
    }
    type_changes = {
        event_id: (old_events[event_id]["type"], new_events[event_id]["type"])
        for event_id in sorted(old_events)
        if old_events[event_id]["type"] != new_events[event_id]["type"]
    }
    raw = load(AFTER / "raw-evidence/page-01-sys4.json")
    raw_classes = Counter(row.get("cls") for row in raw)
    beams = [row for row in raw if row.get("cls") == "beam"]
    labels = [row for row in raw if row.get("cls") == "tupletNum"]
    ratios = [row for row in raw if row.get("cls") == "tuplet_3"]
    raw_old = HERE / "artifacts/after-slice4/raw-evidence/page-01-sys4.json"
    raw_new = AFTER / "raw-evidence/page-01-sys4.json"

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
        "s04_event_and_measure_counts_unchanged": (
            len(old_events) == 61 and len(new_events) == 61
            and set(old_events) == set(new_events)
            and [len(m["events"]) for m in old_s04["measures"]] == [22, 22, 17]
            and [len(m["events"]) for m in new_s04["measures"]] == [22, 22, 17]
        ),
        "changed_ids_are_exactly_m1_m2_25_events": changed_ids == CHANGED_IDS,
        "only_duration_type_tuplet_voice_onset_changed": all(
            set(item["fields"]) <= allowed_fields for item in changed
        ),
        "all_12_low_members_are_eighth_third_3_to_2_voice2": all(
            new_events[event_id]["type"] == "eighth"
            and new_events[event_id]["duration"] == "1/3"
            and new_events[event_id]["tuplet"] == {"actual": 3, "normal": 2}
            and new_events[event_id]["voice"] == "2"
            for event_id in LOW_IDS
        ),
        "all_32_high_members_keep_32nd_eighth_voice1_without_tuplet": all(
            new_events[event_id]["type"] == "32nd"
            and new_events[event_id]["duration"] == "1/8"
            and new_events[event_id]["tuplet"] is None
            and new_events[event_id]["voice"] == "1"
            for event_id in HIGH_IDS
        ),
        "m1_low_onsets_are_two_eighth_triplet_groups": (
            onset_grid(low_1) == expected_low
            and [event["id"] for event in low_1]
            == ["n002", "n005", "n009", "n013", "n016", "n020"]
        ),
        "m2_low_onsets_are_two_eighth_triplet_groups": (
            onset_grid(low_2) == expected_low
            and [event["id"] for event in low_2]
            == ["n024", "n027", "n031", "n035", "n038", "n042"]
        ),
        "m1_high_onsets_are_sixteen_32nds": (
            onset_grid(high_1) == expected_high
            and [event["id"] for event in high_1]
            == ["n001", "n003", "n004", "n006", "n007", "n008", "n010", "n011",
                "n012", "n014", "n015", "n017", "n018", "n019", "n021", "n022"]
        ),
        "m2_high_onsets_are_sixteen_32nds": (
            onset_grid(high_2) == expected_high
            and [event["id"] for event in high_2]
            == ["n023", "n025", "n026", "n028", "n029", "n030", "n032", "n033",
                "n034", "n036", "n037", "n039", "n040", "n041", "n043", "n044"]
        ),
        "m1_both_voices_end_at_inherited_2_4_total": voice_ends(m1_events) == {
            "1": Fraction(2), "2": Fraction(2),
        },
        "m2_both_voices_end_at_inherited_2_4_total": voice_ends(m2_events) == {
            "1": Fraction(2), "2": Fraction(2),
        },
        "voice_changes_are_exact_5_beam_majority_corrections": voice_changes == VOICE_CHANGES,
        "type_changes_are_exact_3_misread_low_32nds": type_changes == TYPE_CHANGES,
        "m3_events_identical": (
            old_s04["measures"][2]["events"] == new_s04["measures"][2]["events"]
        ),
        "m1_m2_all_other_event_fields_and_measure_attributes_unchanged": (
            all(
                old_events[event_id][key] == new_events[event_id][key]
                for event_id in old_events
                for key in old_events[event_id] if key not in allowed_fields
            )
            and [m["attributes"] for m in old_s04["measures"]] == [
                m["attributes"] for m in new_s04["measures"]
            ]
        ),
        "triplet_warning_added_only_to_m1_and_m2": (
            [w for w in new_s04["measures"][0]["warnings"] if w not in old_s04["measures"][0]["warnings"]]
            == ["triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter"]
            and [w for w in new_s04["measures"][1]["warnings"] if w not in old_s04["measures"][1]["warnings"]]
            == ["triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter"]
            and new_s04["measures"][2]["warnings"] == old_s04["measures"][2]["warnings"]
            and all(
                [w for w in new_s04["measures"][i]["warnings"]
                 if w != "triplet_duration_and_voice_reconciled_from_printed_3_beam_groups_and_meter"]
                == old_s04["measures"][i]["warnings"]
                for i in (0, 1)
            )
        ),
        "uncertainties_unchanged_at_2": old_s04["uncertainties"] == new_s04["uncertainties"],
        "raw_evidence_unchanged_from_before_this_slice": sha(raw_old) == sha(raw_new),
        "raw_has_10_beams_4_printed_labels_4_weak_tuplet_boxes": (
            raw_classes.get("beam") == 10 and raw_classes.get("tupletNum") == 4
            and raw_classes.get("tuplet_3") == 4
            and len(beams) == 10 and len(labels) == 4 and len(ratios) == 4
            and all(float(row["conf"]) >= 0.5 for row in beams)
            and all(float(row["conf"]) >= 0.5 for row in labels)
            and all(float(row["conf"]) < 0.5 for row in ratios)
        ),
        "raw_note_classes_still_contradict_three_low_notes": (
            raw_classes.get("note_32nd") == 51 and raw_classes.get("note_eighth") == 9
            and raw_classes.get("note_half") == 1
        ),
    }

    result = {
        "scope": "D-053 in-progress slice 10: concurrent-voice 3:2 eighth-triplet projection from beams, printed labels and per-voice meter",
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "schema_valid": schema_ok,
        "schema_errors": schema_errors,
        "unchanged_other_outputs": unchanged,
        "run_checks": run_checks,
        "changed_event_fields": changed,
        "triplet_event_ids": LOW_IDS,
        "high_32nd_event_ids": HIGH_IDS,
        "voice_changes": voice_changes,
        "type_changes": type_changes,
        "raw_classes": dict(sorted(raw_classes.items())),
        "raw_beams": len(beams),
        "raw_printed_labels": len(labels),
        "raw_weak_tuplet_boxes": len(ratios),
        "raw_label_confidence_min": min(float(row["conf"]) for row in labels),
        "raw_ratio_confidence_max": max(float(row["conf"]) for row in ratios),
        "acceptance_claimed": False,
    }
    (AFTER / "audit-concurrent-triplet-slice.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
    )
    print(json.dumps({
        "expectations_pass": result["expectations_pass"],
        "expectation_count": result["expectation_count"],
        "failed": [key for key, value in checks.items() if not value],
        "schema_valid": schema_ok,
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
