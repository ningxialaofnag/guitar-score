#!/usr/bin/env python3
"""Audit D-053's isolated two-note curve-to-slur projection slice (slice 11).

This is an in-progress slice audit, not D-053 acceptance.  It checks the real
p000 and D-050 outputs, their unchanged regression companions, strict schema,
identity locks, exact slur endpoint pairs, and that ambiguous/unresolved raw
curves stay explicit without inventing a slur or tie.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice10"
AFTER = HERE / "artifacts/after-slice11"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
OLD_SOURCE = "fa57cb7184b94bb2fd554ba7d735c30bdf0bc2975e5eb40d7f18d6be23cfc189"
NEW_SOURCE = "b9ab36876f13a45a9834a00a8acf84a2b7c262df1dfb990facb8112487a008f9"
WARNING = "slur_endpoints_projected_from_isolated_raw_curve_geometry"
CURVE_TOLERANCE = 12.0

EXPECTED_PAIRS = {
    "p000/p000-s01.json": [
        ("n003", "n004"), ("n008", "n009"),
        ("n013", "n014"), ("n018", "n019"),
        ("n023", "n024"), ("n028", "n029"),
    ],
    "p000/p000-s02.json": [
        ("n003", "n004"), ("n008", "n009"),
        ("n013", "n014"), ("n018", "n019"),
        ("n028", "n029"), ("n033", "n034"),
    ],
    "d050/p002-s01.json": [("n034", "n035")],
}
EXPECTED_WARNING_MEASURES = {
    "p000/p000-s01.json": [1, 2, 3],
    "p000/p000-s02.json": [1, 2, 3],
    "d050/p002-s01.json": [5],
}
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


def events(doc):
    return {event["id"]: event for measure in doc["measures"] for event in measure["events"]}


def event_measure(doc):
    return {event["id"]: index for index, measure in enumerate(doc["measures"])
            for event in measure["events"]}


def changed_event_fields(old_doc, new_doc):
    old_events, new_events = events(old_doc), events(new_doc)
    changed = []
    for event_id in sorted(old_events):
        if old_events[event_id] == new_events.get(event_id):
            continue
        changed.append({
            "event_id": event_id,
            "fields": [key for key in old_events[event_id]
                       if old_events[event_id][key] != new_events[event_id].get(key)],
        })
    return changed


def slur_pairs(doc):
    open_start = None
    pairs = []
    for measure in doc["measures"]:
        for event in measure["events"]:
            slur = event.get("slur")
            if slur is None:
                continue
            if slur["start"]:
                assert open_start is None, "nested slur in this slice"
                open_start = event["id"]
            if slur["stop"]:
                assert open_start is not None, "slur stop without start"
                pairs.append((open_start, event["id"]))
                open_start = None
    assert open_start is None, "unclosed slur"
    return pairs


def raw_note_centers(raw):
    return [
        row for row in raw
        if isinstance(row.get("cls"), str) and row["cls"].startswith("note_")
    ]


def endpoint_geometry(raw):
    centers = raw_note_centers(raw)
    result = []
    for row in raw:
        if row.get("cls") != "curve":
            continue
        box = row["xyxy"]
        hits = []
        for note in centers:
            nb = note["xyxy"]
            if nb[0] < box[2] + CURVE_TOLERANCE and nb[2] > box[0] - CURVE_TOLERANCE:
                hits.append(round((nb[0] + nb[2]) * 0.5, 1))
        result.append({
            "conf": row["conf"], "xyxy": box,
            "horizontal_note_centers": sorted(hits),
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
    run_names = ("p000", "d050", "r160-p000", "r160-p001")
    run_checks = {}
    for run in ("p000", "d050", "r160-p000", "r160-p001"):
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

    schema_ok = 0
    schema_errors = []
    for rel in ALL_RELS:
        doc = load(AFTER / rel)
        errs = list(validator.iter_errors(doc))
        if errs:
            schema_errors.append({"path": rel, "errors": [error.message for error in errs[:3]]})
        else:
            schema_ok += 1

    old_docs = {rel: load(OLD / rel) for rel in ALL_RELS}
    new_docs = {rel: load(AFTER / rel) for rel in ALL_RELS}
    changed_rels = sorted(rel for rel in ALL_RELS
                          if sha(OLD / rel) != sha(AFTER / rel))
    unchanged_outputs = {rel: old_docs[rel] == new_docs[rel] for rel in ALL_RELS}

    pair_checks = {}
    event_checks = {}
    warning_checks = {}
    uncertainty_checks = {}
    for rel, expected in EXPECTED_PAIRS.items():
        old_doc, new_doc = old_docs[rel], new_docs[rel]
        old_events, new_events = events(old_doc), events(new_doc)
        expected_ids = {event_id for pair in expected for event_id in pair}
        pair_checks[rel] = slur_pairs(new_doc) == expected and len(expected) == (
            sum(1 for event in new_events.values() if event["slur"] and event["slur"]["start"])
        )
        event_checks[rel] = (
            set(old_events) == set(new_events)
            and [len(m["events"]) for m in old_doc["measures"]]
                == [len(m["events"]) for m in new_doc["measures"]]
            and {item["event_id"] for item in changed_event_fields(old_doc, new_doc)} == expected_ids
            and all(item["fields"] == ["slur"] for item in changed_event_fields(old_doc, new_doc))
            and all(new_events[event_id]["slur"] is None
                    for event_id in new_events if event_id not in expected_ids)
            and all(new_events[event_id]["slur"] == {
                "start": True, "stop": False, "kind": "legato",
            } for event_id in expected_ids & {
                pair[0] for pair in expected
            })
            and all(new_events[event_id]["slur"] == {
                "start": False, "stop": True, "kind": "legato",
            } for event_id in expected_ids & {
                pair[1] for pair in expected
            })
            and all(new_events[event_id]["tie"] == old_events[event_id]["tie"]
                    for event_id in old_events)
        )
        old_warnings = [m["warnings"] for m in old_doc["measures"]]
        new_warnings = [m["warnings"] for m in new_doc["measures"]]
        expected_warning_measures = EXPECTED_WARNING_MEASURES[rel]
        warning_checks[rel] = (
            all(new_warnings[i] == [*old_warnings[i], WARNING]
                if i + 1 in expected_warning_measures else new_warnings[i] == old_warnings[i]
                for i in range(len(new_warnings)))
            and all(event_measure(new_doc)[pair[0]] + 1 in expected_warning_measures
                    for pair in expected)
        )
        uncertainty_checks[rel] = [
            u for u in new_doc["uncertainties"]
            if not str(u["id"]).startswith("sem-curve-")
        ] == old_doc["uncertainties"]

    s02_old, s02_new = old_docs["p000/p000-s02.json"], new_docs["p000/p000-s02.json"]
    s02_added = [u for u in s02_new["uncertainties"] if u not in s02_old["uncertainties"]]
    expected_ambiguous = {
        "id": "sem-curve-ambiguous-001",
        "measure": 3,
        "event_id": None,
        "bbox": [0.675462, 0.195671, 0.717815, 0.290909],
        "reason": "2 raw curve candidates overlap in the same visible area; their tie/slur ownership is ambiguous and none was projected",
        "kind": "ambiguous",
    }
    uncertainty_checks["p000/p000-s02.json"] = (
        uncertainty_checks["p000/p000-s02.json"]
        and s02_new["uncertainties"] == [
            s02_old["uncertainties"][0], expected_ambiguous, *s02_old["uncertainties"][1:],
        ]
    )
    # Existing conflict and inherited-meter records must survive the slur addition.
    s02_conflict = "inherited_meter_conflicts_with_complete_detected_measure_duration"
    warning_checks["p000/p000-s02.json"] = (
        warning_checks["p000/p000-s02.json"]
        and s02_conflict in s02_new["measures"][2]["warnings"]
        and "time_signature_inherited_from_previous_detected_system"
            in s02_new["measures"][2]["warnings"]
        and any(u["id"] == "sem-measure-duration-conflict-003" for u in s02_new["uncertainties"])
    )

    s04_old, s04_new = old_docs["p000/p000-s04.json"], new_docs["p000/p000-s04.json"]
    s04_added = [u for u in s04_new["uncertainties"] if u not in s04_old["uncertainties"]]
    s04_without_added = dict(s04_new)
    s04_without_added["uncertainties"] = [
        u for u in s04_new["uncertainties"] if u not in s04_added
    ]
    s04_expected = {
        "id": "sem-curve-unresolved-001",
        "measure": 3,
        "event_id": None,
        "bbox": [0.712353, 0.624074, 1.0, 0.728704],
        "reason": "raw curve horizontally admits 17 events, not exactly two adjacent printed note columns; the raw curve is not asserted as a slur or tie",
        "kind": "missing_evidence",
    }
    s04_checks = (
        s04_without_added == s04_old
        and s04_added == [s04_expected]
        and s04_new["uncertainties"] == [s04_expected, *s04_old["uncertainties"]]
        and events(s04_old) == events(s04_new)
    )

    raw_files = {
        "p000-s01": AFTER / "raw-evidence/p000-s01.raw-adaptive.json",
        "p000-s02": AFTER / "raw-evidence/p000-s02.raw-adaptive.json",
        "p000-s04": AFTER / "raw-evidence/p000-s04.raw-adaptive.json",
        "d050": AFTER / "raw-evidence/d050-p002-s01.raw-adaptive.json",
    }
    raws = {name: load(path) for name, path in raw_files.items()}
    geometry = {name: endpoint_geometry(raw) for name, raw in raws.items()}
    raw_old_s02 = HERE / "artifacts/after-slice5/raw-evidence/page-01-sys2.json"
    raw_old_s04 = HERE / "artifacts/after-slice10/raw-evidence/page-01-sys4.json"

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
        "changed_outputs_are_exactly_s01_s02_s04_d050": changed_rels == sorted([
            "p000/p000-s01.json", "p000/p000-s02.json", "p000/p000-s04.json", "d050/p002-s01.json",
        ]),
        "nine_unrelated_outputs_identical": all(
            unchanged_outputs[rel] for rel in ALL_RELS if rel not in changed_rels
        ),
        "expected_slur_pairs_exact_for_s01_s02_d050": all(pair_checks.values()),
        "only_slur_endpoint_fields_changed_for_s01_s02_d050": all(event_checks.values()),
        "slur_warning_added_exactly_to_affected_measures": all(
            warning_checks[rel] for rel in EXPECTED_PAIRS
        ),
        "existing_uncertainties_preserved_on_slur_outputs": all(
            uncertainty_checks[rel] for rel in EXPECTED_PAIRS
        ),
        "s02_supplement_is_only_ambiguous_curve_record": uncertainty_checks["p000/p000-s02.json"],
        "s04_changes_only_add_unresolved_curve_uncertainty": s04_checks,
        "raw_s02_unchanged_from_slice5": sha(raw_old_s02) == sha(raw_files["p000-s02"]),
        "raw_s04_unchanged_from_slice10": sha(raw_old_s04) == sha(raw_files["p000-s04"]),
        "raw_s01_has_6_isolated_curves_at_low_detector_confidence": (
            len(geometry["p000-s01"]) == 6
            and all(item["conf"] < 0.5 and len(item["horizontal_note_centers"]) == 2
                    for item in geometry["p000-s01"])
        ),
        "raw_s02_has_8_curves_one_overlapping_pair_at_low_conf": (
            len(geometry["p000-s02"]) == 8
            and all(item["conf"] < 0.5 for item in geometry["p000-s02"])
            and sum(1 for i, a in enumerate(geometry["p000-s02"])
                    for j, b in enumerate(geometry["p000-s02"])
                    if i < j and a["xyxy"][0] < b["xyxy"][2] and b["xyxy"][0] < a["xyxy"][2]
                    and a["xyxy"][1] < b["xyxy"][3] and b["xyxy"][1] < a["xyxy"][3]) == 1
        ),
        "raw_d050_curve_is_confident_two_note_arc": (
            len(geometry["d050"]) == 1 and geometry["d050"][0]["conf"] == 0.999
            and len(geometry["d050"][0]["horizontal_note_centers"]) == 2
        ),
        "raw_s04_long_curve_admits_17_events_and_stays_unresolved": (
            len(geometry["p000-s04"]) == 1
            and geometry["p000-s04"][0]["conf"] == 0.389
            and len(geometry["p000-s04"][0]["horizontal_note_centers"]) == 17
        ),
    }

    result = {
        "scope": "D-053 in-progress slice 11: isolated two-note distinct-pitch raw curve geometry projected as slurs; ambiguous/unresolved curves stay explicit",
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "schema_valid": schema_ok,
        "schema_errors": schema_errors,
        "changed_outputs": changed_rels,
        "unchanged_other_outputs": unchanged_outputs,
        "run_checks": run_checks,
        "slur_pairs": {rel: slur_pairs(new_docs[rel]) for rel in EXPECTED_PAIRS},
        "changed_event_fields": {rel: changed_event_fields(old_docs[rel], new_docs[rel])
                                 for rel in EXPECTED_PAIRS},
        "s02_added_uncertainty": s02_added,
        "s04_added_uncertainty": s04_added,
        "raw_curve_geometry": geometry,
        "acceptance_claimed": False,
    }
    (AFTER / "audit-slur-slice.json").write_text(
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
