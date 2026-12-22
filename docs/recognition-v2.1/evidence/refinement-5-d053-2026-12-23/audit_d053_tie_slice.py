#!/usr/bin/env python3
"""Audit D-053 slice 14: isolated same-pitch raw curves may project a tie.

This is a slice audit, not D-053 acceptance.  It verifies the rebuilt worker
identity and the real-input regression boundary.  The real sample set contains
no isolated same-pitch curved pair, so the positive tie path is covered only
by a synthetic unit test and is explicitly not claimed as real recognition.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice13"
AFTER = HERE / "artifacts/after-slice14"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
LOCAL_HOST = (
    REPO / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
)
OLD_SOURCE = "86d335947c1a41023007ba667d701f78dba0dc3c4a287ebba345a12f40fa98eb"
NEW_SOURCE = "70cce251b7728612d71a6e4b662aba75f60fc1e6da5ed2bb8b4ad610f1a3c563"
IDENTITY_KEYS = (
    "protocol_version", "model_id", "model_version", "prompt_version",
    "source_sha256", "weights_sha256", "params_hash", "device",
)
SINGLE_RUNS = (("p000", 4), ("d050", 1), ("r160-p000", 4), ("r160-p001", 4))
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


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    lock = load(LOCK)
    identity = load(AFTER / "logs/worker-identity.json")
    old_identity = load(OLD / "logs/worker-identity.json")
    validation = load(AFTER / "validation-summary.json")
    python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")

    run_checks = {}
    for run, expected_count in SINGLE_RUNS:
        stdout = load(AFTER / "logs" / f"{run}.stdout")
        run_checks[run] = {
            "stderr_empty": (AFTER / "logs" / f"{run}.stderr").stat().st_size == 0,
            "identity_matches_lock": all(
                stdout.get(key) == lock.get(key) for key in IDENTITY_KEYS
            ),
            "all_result_hashes_match_stdout": all(
                sha(AFTER / run / f"{system['system_id']}.json")
                == system["result_sha256"]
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
    expected_ids = [
        "p000-s01", "p000-s02", "p000-s03", "p000-s04",
        "p001-s01", "p001-s02", "p001-s03", "p001-s04",
    ]
    ordered_ids = [row["system_id"] for row in ordered["systems"]]

    regressed = [
        rel for rel in [*SINGLE_RELS, *ORDERED_RELS]
        if (AFTER / rel).read_bytes() != (OLD / rel).read_bytes()
    ]
    schema_errors = []
    for rel in [*SINGLE_RELS, *ORDERED_RELS]:
        for error in validator.iter_errors(load(AFTER / rel)):
            schema_errors.append({"path": rel, "message": error.message})
            break
    all_real_tie_none = all(
        event.get("tie") is None
        for rel in [*SINGLE_RELS, *ORDERED_RELS]
        for measure in load(AFTER / rel)["measures"]
        for event in measure["events"]
    )

    checks = {
        "new_identity_matches_lock": all(
            identity.get(key) == lock.get(key) for key in IDENTITY_KEYS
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
        "app_identity_constant_matches_lock_once": (
            LOCAL_HOST.read_text(encoding="utf-8").count(NEW_SOURCE) == 1
            and LOCAL_HOST.read_text(encoding="utf-8").count(OLD_SOURCE) == 0
        ),
        "all_single_runs_have_empty_stderr": all(
            item["stderr_empty"] for item in run_checks.values()
        ),
        "all_single_runs_match_lock_identity": all(
            item["identity_matches_lock"] for item in run_checks.values()
        ),
        "all_single_result_hashes_match_stdout": all(
            item["all_result_hashes_match_stdout"] for item in run_checks.values()
        ),
        "single_runs_recognized_4_1_4_4_systems": [
            run_checks[name]["systems"] for name, _ in SINGLE_RUNS
        ] == [4, 1, 4, 4],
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
        "real_21_outputs_byte_identical_to_slice13": not regressed,
        "strict_schema_21_of_21": not schema_errors,
        "python_unittest_67_ok": (
            validation["python_unittest"] == {"ran": 67, "status": "OK"}
            and "Ran 67 tests" in python_log and python_log.rstrip().endswith("OK")
        ),
        "python_tie_positive_and_negative_tests_logged": all(
            name in python_log
            for name in (
                "test_isolated_curve_between_adjacent_same_pitch_notes_projects_tie",
                "test_same_pitch_curve_rejects_missing_or_noncontiguous_voice_clock",
            )
        ),
        "app_cli_ios_regression_recorded": (
            validation["app_jvmTest"]["tests"] == 885
            and validation["app_jvmTest"]["failures"] == 0
            and validation["recognition_cli_test"]["tests"] == 29
            and validation["recognition_cli_test"]["failures"] == 0
            and validation["ios_simulator_compile"]["status"] == "BUILD SUCCESSFUL"
        ),
        "real_sample_has_no_projected_tie_positive": all_real_tie_none,
    }
    result = {
        "scope": (
            "D-053 in-progress slice 14: isolated raw curve between adjacent "
            "same-pitch notes projects a tie only with concrete contiguous "
            "same-voice durations; no real positive tie in the 21 real outputs; "
            "still running, not acceptance"
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "schema_valid": len(SINGLE_RELS) + len(ORDERED_RELS) - len(schema_errors),
        "schema_total": len(SINGLE_RELS) + len(ORDERED_RELS),
        "schema_errors": schema_errors,
        "source_identity_old": old_identity["source_sha256"],
        "source_identity_new": identity["source_sha256"],
        "single_run_checks": run_checks,
        "regressed_paths": regressed,
        "real_projected_tie_events": 0,
        "ordered_host": {
            "systems_recognized": ordered.get("systems_recognized"),
            "elapsed_ms": ordered.get("elapsed_ms"),
            "system_order": ordered_ids,
        },
        "acceptance_claimed": False,
    }
    (AFTER / "audit-tie-slice.json").write_text(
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
