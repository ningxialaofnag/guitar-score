#!/usr/bin/env python3
"""Audit D-053 in-progress slice 13: ordered cross-page attribute carry.

This is a slice audit, not D-053 acceptance or an accuracy claim.  It checks
that single-page local-detect outputs did not change, that one persistent real
local-host processed r160 p000 then p001 in physical order, and that only the
key-signature provenance of p001 changed from explicit fallback to inherited.
"""
from __future__ import annotations

from copy import deepcopy
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice12"
AFTER = HERE / "artifacts/after-slice13"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
OLD_SOURCE = "d9ca4a800ffbd54469295b09269e9cd1da3b31419105612805b370214841082d"
NEW_SOURCE = "86d335947c1a41023007ba667d701f78dba0dc3c4a287ebba345a12f40fa98eb"
KEY_FALLBACK = "key_signature_not_observed_in_this_crop_retained_line_default"
KEY_INHERITED = "key_signature_inherited_from_previous_detected_system"
KEY_FALLBACK_REASON = (
    "key signature not observed in this crop; retained line default is not "
    "claimed as recognized"
)
KEY_INHERITED_REASON = (
    "key signature not printed in this crop; inherited the preceding detected key"
)
IDENTITY_KEYS = (
    "protocol_version", "model_id", "model_version", "prompt_version",
    "source_sha256", "weights_sha256", "params_hash", "device",
)
SINGLE_RUNS = (
    ("p000", 4), ("d050", 1), ("r160-p000", 4), ("r160-p001", 4),
)
SINGLE_RELS = [
    "p000/p000-s01.json", "p000/p000-s02.json", "p000/p000-s03.json",
    "p000/p000-s04.json", "d050/p002-s01.json",
    *[f"r160-p000/p000-s0{i}.json" for i in range(1, 5)],
    *[f"r160-p001/p001-s0{i}.json" for i in range(1, 5)],
]
ORDERED_RELS = [
    *[f"ordered-host/r160-p000/p000-s0{i}.json" for i in range(1, 5)],
    *[f"ordered-host/r160-p001/p001-s0{i}.json" for i in range(1, 5)],
]


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def transformed_key_provenance(old: dict) -> dict:
    """Apply only the documented fallback->inherited key provenance change."""
    expected = deepcopy(old)
    for measure in expected["measures"]:
        warnings = measure["warnings"]
        if warnings.count(KEY_FALLBACK) != 1:
            raise ValueError("old measure does not have exactly one key fallback warning")
        warnings[warnings.index(KEY_FALLBACK)] = KEY_INHERITED
    fallback = [u for u in expected["uncertainties"] if u["id"] == "sem-key-fallback-001"]
    if len(fallback) != 1:
        raise ValueError("old output does not have exactly one key fallback uncertainty")
    fallback[0]["id"] = "sem-key-inherited-001"
    fallback[0]["reason"] = KEY_INHERITED_REASON
    return expected


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    lock = load(LOCK)
    identity = load(AFTER / "logs/worker-identity.json")
    old_identity = load(OLD / "logs/worker-identity.json")
    run_checks = {}
    for run, expected_count in SINGLE_RUNS:
        stdout = load(AFTER / "logs" / f"{run}.stdout")
        run_checks[run] = {
            "stderr_empty": (AFTER / "logs" / f"{run}.stderr").stat().st_size == 0,
            "identity_matches_lock": all(stdout.get(key) == lock.get(key) for key in IDENTITY_KEYS),
            "all_result_hashes_match_stdout": all(
                sha(AFTER / run / f"{system['system_id']}.json") == system["result_sha256"]
                for system in stdout["systems"]
            ),
            "systems": stdout.get("systems_recognized"),
            "expected_systems": expected_count,
        }

    ordered = load(AFTER / "ordered-host/summary.json")
    ordered_rows_ok = all(
        sha(
            AFTER / "ordered-host" / f"r160-{row['system_id'].split('-')[0]}"
            / f"{row['system_id']}.json"
        ) == row["result_sha256"]
        for row in ordered["systems"]
    )
    ordered_ids = [row["system_id"] for row in ordered["systems"]]
    expected_ids = [
        "p000-s01", "p000-s02", "p000-s03", "p000-s04",
        "p001-s01", "p001-s02", "p001-s03", "p001-s04",
    ]

    schema_paths = [*SINGLE_RELS, *ORDERED_RELS]
    schema_errors = []
    for rel in schema_paths:
        for error in validator.iter_errors(load(AFTER / rel)):
            schema_errors.append({"path": rel, "message": error.message})
            break

    single_unchanged = {
        rel: (AFTER / rel).read_bytes() == (OLD / rel).read_bytes()
        for rel in SINGLE_RELS
    }
    ordered_p000_unchanged = {
        f"p000-s0{i}": (
            (AFTER / f"ordered-host/r160-p000/p000-s0{i}.json").read_bytes()
            == (OLD / f"r160-p000/p000-s0{i}.json").read_bytes()
        )
        for i in range(1, 5)
    }
    old_p000_last = load(OLD / "r160-p000/p000-s04.json")
    provenance_only = {}
    for i in range(1, 5):
        old_doc = load(OLD / f"r160-p001/p001-s0{i}.json")
        new_doc = load(AFTER / f"ordered-host/r160-p001/p001-s0{i}.json")
        try:
            expected = transformed_key_provenance(old_doc)
            provenance_only[f"p001-s0{i}"] = (
                expected == new_doc
                and new_doc["key"] == old_doc["key"] == old_p000_last["key"]
                and all(m["warnings"].count(KEY_INHERITED) == 1 for m in new_doc["measures"])
                and not any(
                    m["warnings"].count(KEY_FALLBACK) for m in new_doc["measures"]
                )
                and [u["id"] for u in new_doc["uncertainties"]].count("sem-key-inherited-001") == 1
                and [u["id"] for u in new_doc["uncertainties"]].count("sem-key-fallback-001") == 0
            )
        except ValueError:
            provenance_only[f"p001-s0{i}"] = False

    checks = {
        "new_identity_matches_lock": all(identity.get(key) == lock.get(key) for key in IDENTITY_KEYS),
        "source_identity_is_new": lock["source_sha256"] == NEW_SOURCE == identity["source_sha256"],
        "source_identity_changed_from_old": old_identity["source_sha256"] == OLD_SOURCE != NEW_SOURCE,
        "weights_and_params_unchanged": all(
            identity[key] == old_identity[key]
            for key in ("weights_sha256", "params_hash")
        ),
        "all_single_runs_have_empty_stderr": all(item["stderr_empty"] for item in run_checks.values()),
        "all_single_runs_match_lock_identity": all(
            item["identity_matches_lock"] for item in run_checks.values()
        ),
        "all_single_result_hashes_match_stdout": all(
            item["all_result_hashes_match_stdout"] for item in run_checks.values()
        ),
        "single_runs_recognized_4_1_4_4_systems": [
            run_checks[name]["systems"] for name, _ in SINGLE_RUNS
        ] == [4, 1, 4, 4],
        "single_page_13_outputs_byte_identical_to_slice12": all(single_unchanged.values()),
        "ordered_host_stderr_empty": (
            AFTER / "logs/host-sequence.stderr"
        ).stat().st_size == 0,
        "ordered_host_identity_matches_lock": all(
            ordered.get(key) == lock.get(key) for key in IDENTITY_KEYS
        ),
        "ordered_host_recognized_exact_physical_order": (
            ordered.get("systems_recognized") == 8 and ordered_ids == expected_ids
        ),
        "all_ordered_result_hashes_match_summary": ordered_rows_ok,
        "ordered_p000_four_outputs_byte_identical_to_slice12": all(
            ordered_p000_unchanged.values()
        ),
        "only_p001_key_provenance_changed_to_inherited": (
            all(provenance_only.values())
            and all(
                (OLD / f"r160-p001/p001-s0{i}.json").read_bytes()
                != (AFTER / f"ordered-host/r160-p001/p001-s0{i}.json").read_bytes()
                for i in range(1, 5)
            )
        ),
        "single_page_r160_p001_without_predecessor_remains_fallback": all(
            (AFTER / f"r160-p001/p001-s0{i}.json").read_bytes()
            == (OLD / f"r160-p001/p001-s0{i}.json").read_bytes()
            for i in range(1, 5)
        ),
        "strict_schema_21_of_21": not schema_errors,
    }
    result = {
        "scope": (
            "D-053 in-progress slice 13: one persistent local-host carries the "
            "resolved key signature from the last r160 p000 system into p001 "
            "first system and following systems on that page; no predecessor "
            "keeps fallback; still running, not acceptance"
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "schema_valid": len(schema_paths) - len(schema_errors),
        "schema_total": len(schema_paths),
        "schema_errors": schema_errors,
        "source_identity_old": old_identity["source_sha256"],
        "source_identity_new": identity["source_sha256"],
        "single_run_checks": run_checks,
        "single_unchanged": single_unchanged,
        "ordered_p000_unchanged": ordered_p000_unchanged,
        "p001_provenance_only": provenance_only,
        "ordered_host": {
            "systems_recognized": ordered.get("systems_recognized"),
            "elapsed_ms": ordered.get("elapsed_ms"),
            "system_order": ordered_ids,
        },
        "acceptance_claimed": False,
    }
    (AFTER / "audit-cross-page-slice.json").write_text(
        json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
    )
    print(json.dumps({
        "expectations_pass": result["expectations_pass"],
        "expectation_count": result["expectation_count"],
        "failed": [key for key, value in checks.items() if not value],
        "schema_valid": result["schema_valid"],
        "schema_total": result["schema_total"],
    }, ensure_ascii=False))
    if not all(checks.values()) or schema_errors:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
