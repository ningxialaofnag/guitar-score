#!/usr/bin/env python3
"""Read-only strict schema, identity and binding audit for D-050."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path

from jsonschema import Draft202012Validator

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
PRIOR_D098 = ROOT / "docs/recognition-v2.1/evidence/refinement-1-d098-2026-12-23"


def digest(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def summary_line(path: Path) -> dict:
    lines = [line for line in path.read_text(encoding="utf-8").splitlines() if line.strip()]
    return json.loads(lines[-1])


def validate_result(
    root: Path,
    result_path: Path,
    expected_system_id: str,
    lock: dict,
    validator: Draft202012Validator,
    summary_row: dict,
) -> dict:
    data = load(result_path)
    errors = sorted(
        f"{list(err.absolute_path)}: {err.message}"
        for err in validator.iter_errors(data)
    )
    events = [event for measure in data["measures"] for event in measure["events"]]
    event_ids = [event["id"] for event in events]
    observations = data.get("observations", [])
    observed_ids = [obs["id"] for obs in observations]
    notes = {event["id"] for event in events if event["kind"] == "note"}
    refs_ok = all(
        event_id in notes
        for obs in observations
        for event_id in obs.get("event_ids", [])
    )
    binding = {
        "system_id": data["system_id"] == expected_system_id,
        "crop_sha256": bool(data["crop_sha256"]),
        "model_id": data["model_id"] == lock["model_id"],
        "model_version": data["model_version"] == lock["model_version"],
        "prompt_version": data["prompt_version"] == lock["prompt_version"],
        "summary_counts": (
            summary_row.get("events") == len(events)
            and summary_row.get("measures") == len(data["measures"])
            and summary_row.get("uncertainties") == len(data["uncertainties"])
        ),
        "summary_result_sha256": summary_row.get("result_sha256") == digest(result_path),
        "event_ids_unique": len(event_ids) == len(set(event_ids)),
        "observation_ids_unique": len(observed_ids) == len(set(observed_ids)),
        "observation_refs_are_existing_notes": refs_ok,
    }
    return {
        "system_id": expected_system_id,
        "file_sha256": digest(result_path),
        "schema_version": data["schema_version"],
        "schema_error_count": len(errors),
        "schema_errors": errors,
        "events": len(events),
        "measures": len(data["measures"]),
        "uncertainties": len(data["uncertainties"]),
        "observations": len(observations),
        "binding": binding,
        "data": data,
    }


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--lock", type=Path, default=ROOT / "tools/local-pitch-detector/lock.json")
    args = ap.parse_args()
    schema = load(ROOT / "contracts/recognition/schema/line-result-1.1.schema.json")
    Draft202012Validator.check_schema(schema)
    validator = Draft202012Validator(schema)
    lock = load(args.lock)
    identity = load(HERE / "logs/after-identity.json")
    manifest_path = HERE / "input/manifests/v21-s1-0.2/p002.manifest.json"
    manifest = load(manifest_path)
    system = manifest["systems"][0]
    crop = HERE / "input/derived/v21-s1-0.2/p002/p002-s01.png"
    summary = summary_line(HERE / "logs/after-full.stdout.txt")
    before_exit = int((HERE / "logs/before-full.exit.txt").read_text().strip())
    after_exit = int((HERE / "logs/after-full.exit.txt").read_text().strip())
    before_error = (HERE / "logs/before-full.stderr.txt").read_text(encoding="utf-8")
    before_files = sorted((HERE / "artifacts/before-results").glob("*.json")) if (
        HERE / "artifacts/before-results"
    ).exists() else []
    after_files = sorted((HERE / "artifacts/after-results").glob("*.json"))
    summary_rows = {row["system_id"]: row for row in summary.get("systems", [])}
    d050 = validate_result(
        HERE,
        HERE / "artifacts/after-results/p002-s01.json",
        "p002-s01",
        lock,
        validator,
        summary_rows.get("p002-s01", {}),
    )
    d050["binding"]["crop_sha256"] = (
        d050["data"]["crop_sha256"] == system["crop_sha256"] == digest(crop)
    )
    d050["binding"]["manifest_crop_size"] = crop.is_file()
    d050.pop("data")

    d098_rows = []
    d098_summaries = {}
    for page in ("p000", "p001"):
        d098_summaries[page] = summary_line(HERE / f"logs/d098-{page}.stdout.txt")
    d098_summary_rows = {
        row["system_id"]: (page, row)
        for page, summary in d098_summaries.items()
        for row in summary["systems"]
    }
    old_responses = {
        path.stem: load(path)
        for path in sorted((PRIOR_D098 / "artifacts/host-responses").glob("*.json"))
    }
    for page in ("p000", "p001"):
        for result_path in sorted((HERE / f"artifacts/d098-rerun/{page}").glob("*.json")):
            sid = result_path.stem
            _p, summary_row = d098_summary_rows[sid]
            row = validate_result(HERE, result_path, sid, lock, validator, summary_row)
            old = old_responses[sid]
            old_data = json.loads(old["line_result_json"])
            row["old_d098_host_result_sha256_matches"] = (
                row["file_sha256"] == old["line_result_sha256"]
            )
            row["semantic_payload_equals_old_d098_host_result"] = (
                row["data"] == old_data
            )
            row.pop("data")
            d098_rows.append(row)

    checks = {
        "d050_before_exit_2": before_exit == 2,
        "d050_before_no_line_result": len(before_files) == 0,
        "d050_before_error_has_staff_line_rejection": (
            "cannot find five regularly spaced staff lines" in before_error
            and "hint=38.372625" in before_error
        ),
        "d050_after_exit_0": after_exit == 0,
        "d050_after_one_result_file": len(after_files) == 1,
        "d050_host_recognized_one_system": (
            summary.get("systems_recognized") == 1
            and len(summary.get("systems", [])) == 1
            and summary["systems"][0]["system_id"] == "p002-s01"
        ),
        "d050_identity_equals_lock": all(
            summary.get(key) == value for key, value in lock.items()
        ),
        "worker_identity_equals_lock": all(
            identity.get(key) == value for key, value in lock.items()
        ),
        "d050_strict_schema_zero_errors": d050["schema_error_count"] == 0,
        "d050_binding_all_pass": all(d050["binding"].values()),
        "d050_42_events_one_measure_zero_uncertainty": (
            d050["events"] == 42
            and d050["measures"] == 1
            and d050["uncertainties"] == 0
        ),
    }
    d098_checks = {
        "d098_both_pages_exit_0": (
            int((HERE / "logs/d098-p000.exit.txt").read_text().strip()) == 0
            and int((HERE / "logs/d098-p001.exit.txt").read_text().strip()) == 0
        ),
        "d098_eight_results": len(d098_rows) == 8,
        "d098_host_each_page_recognized_four": all(
            summary.get("systems_recognized") == 4 for summary in d098_summaries.values()
        ),
        "d098_identity_equals_lock": all(
            all(summary.get(key) == value for key, value in lock.items())
            for summary in d098_summaries.values()
        ),
        "d098_all_schema_zero_errors": all(
            row["schema_error_count"] == 0 for row in d098_rows
        ),
        "d098_all_bindings_pass": all(
            all(row["binding"].values()) for row in d098_rows
        ),
        "d098_all_old_result_sha256_identical": all(
            row["old_d098_host_result_sha256_matches"] for row in d098_rows
        ),
        "d098_all_semantic_payload_identical_to_old": all(
            row["semantic_payload_equals_old_d098_host_result"] for row in d098_rows
        ),
        "d098_147_events_total": sum(row["events"] for row in d098_rows) == 147,
    }
    checks.update(d098_checks)
    out = {
        "scope": "D-050 strict host result plus two-page D-098 no-regression audit",
        "manifest_sha256": digest(manifest_path),
        "input_crop_sha256": digest(crop),
        "lock_sha256": digest(args.lock),
        "schema_sha256": digest(
            ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"
        ),
        "checks": checks,
        "all_checks_pass": all(checks.values()),
        "d050": d050,
        "d098_rerun": d098_rows,
    }
    print(json.dumps(out, ensure_ascii=False, indent=2))
    raise SystemExit(0 if out["all_checks_pass"] else 1)


if __name__ == "__main__":
    main()
