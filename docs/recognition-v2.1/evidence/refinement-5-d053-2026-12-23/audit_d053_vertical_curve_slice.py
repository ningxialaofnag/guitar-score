#!/usr/bin/env python3
"""Audit D-053 slice 17: curve endpoints need vertical proximity; open ends stay unresolved.

This is an in-progress slice audit, not D-053 acceptance.  It independently
recomputes horizontal and vertical curve/event intersections from the real
p000-s04 raw-adaptive and normalized image geometry, and compares all real
outputs byte-for-byte with slice 16.  Only the p000-s04 curve uncertainty's
event_id/reason change there; the incoming p001-s01 curve is also checked
against its pre-change probe.
"""
from __future__ import annotations

from fractions import Fraction
import hashlib
import json
from pathlib import Path
import struct
from xml.etree import ElementTree as ET

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice16"
AFTER = HERE / "artifacts/after-slice17"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
LOCAL_HOST = (
    REPO / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
)
OLD_SOURCE = "28d1cc914c721f6314c329c893f0f18335ee5754f2b35144623c578c40faac50"
NEW_SOURCE = "6a0852c29bcf2c58d4336a3f25ee87542d54fee1becb2ef87419b7d0abf817b8"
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
EXPECTED_S04_DIFF = {
    "/uncertainties[0]/event_id", "/uncertainties[0]/reason",
}
EXPECTED_P001_DIFF = {
    "/uncertainties[9]/event_id", "/uncertainties[9]/reason",
}


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def png_size(path: Path):
    with open(path, "rb") as fh:
        head = fh.read(24)
    return struct.unpack(">II", head[16:24])


def diff_paths(left, right, path=""):
    out = set()
    if type(left) is not type(right):
        out.add(path)
    elif isinstance(left, dict):
        for key in sorted(set(left) | set(right)):
            child = f"{path}/{key}"
            if key not in left or key not in right:
                out.add(child)
            else:
                out |= diff_paths(left[key], right[key], child)
    elif isinstance(left, list):
        if len(left) != len(right):
            out.add(path)
        else:
            for index, (a, b) in enumerate(zip(left, right)):
                out |= diff_paths(a, b, f"{path}[{index}]")
    elif left != right:
        out.add(path)
    return out


def curve_hits(result, curve, width, height, x_tol=12.0, y_tol=8.0):
    horizontal, vertical = [], []
    lo, hi = curve[0] - x_tol, curve[2] + x_tol
    for mi, measure in enumerate(result["measures"]):
        for event in measure["events"]:
            box = event["bbox"]
            x0, x1 = box[0] * width, box[2] * width
            y0, y1 = box[1] * height, box[3] * height
            if x0 < hi and x1 > lo:
                horizontal.append(event["id"])
                if y1 >= curve[1] - y_tol and y0 <= curve[3] + y_tol:
                    vertical.append(event["id"])
    return horizontal, vertical


def main() -> None:
    from jsonschema import Draft202012Validator

    validator = Draft202012Validator(load(SCHEMA_11))
    lock = load(LOCK)
    identity = load(AFTER / "logs/worker-identity.json")
    old_identity = load(AFTER / "raw-evidence/worker-identity-before-slice17.json")
    validation = load(AFTER / "validation-summary.json")
    python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
    gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")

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

    all_real_rels = [*SINGLE_RELS, *ORDERED_RELS]
    changed_real = [
        rel for rel in all_real_rels
        if (AFTER / rel).read_bytes() != (OLD / rel).read_bytes()
    ]
    unchanged_real = [rel for rel in all_real_rels if rel not in changed_real]
    schema_errors = []
    for rel in all_real_rels:
        for error in validator.iter_errors(load(AFTER / rel)):
            schema_errors.append({"path": rel, "message": error.message})
            break

    old_s04 = load(OLD / "p000/p000-s04.json")
    new_s04 = load(AFTER / "p000/p000-s04.json")
    actual_s04_diff = diff_paths(old_s04, new_s04)
    old_u, new_u = old_s04["uncertainties"][0], new_s04["uncertainties"][0]
    old_s04_without_u = {k: v for k, v in old_s04.items() if k != "uncertainties"}
    new_s04_without_u = {k: v for k, v in new_s04.items() if k != "uncertainties"}
    old_rest_u, new_rest_u = old_s04["uncertainties"][1:], new_s04["uncertainties"][1:]

    raw = load(AFTER / "raw-evidence/p000-s04.raw-adaptive.json")
    old_raw = load(HERE / "artifacts/after-slice11/raw-evidence/p000-s04.raw-adaptive.json")
    curve_rows = [(i, r) for i, r in enumerate(raw) if r.get("cls") == "curve"]
    curve = curve_rows[0][1]["xyxy"]
    width, height = png_size(AFTER / "raw-evidence/p000-s04.normalized.png")
    s04_horizontal, s04_vertical = curve_hits(new_s04, curve, width, height)
    n046 = next(e for e in new_s04["measures"][2]["events"] if e["id"] == "n046")
    m3_events = new_s04["measures"][2]["events"]
    ends = [
        Fraction(e["onset"]) + Fraction(e["duration"])
        for e in m3_events if not e.get("grace")
    ]

    old_p001 = load(AFTER / "raw-evidence/p001-s01-before-slice17.json")
    old_p001_stdout = load(AFTER / "raw-evidence/p001-s01-before-slice17.stdout.json")
    new_p001 = load(AFTER / "p001-s01-single/p001-s01.json")
    p001_diff = diff_paths(old_p001, new_p001)
    p001_raw = load(AFTER / "raw-evidence/p001-s01.raw-adaptive.json")
    p001_curve = next(r for r in p001_raw if r.get("cls") == "curve")["xyxy"]
    p001_width, p001_height = png_size(AFTER / "raw-evidence/p001-s01.normalized.png")
    p001_horizontal, p001_vertical = curve_hits(
        new_p001, p001_curve, p001_width, p001_height,
    )
    p001_new_u = [u for u in new_p001["uncertainties"] if u["id"] == "sem-curve-unresolved-001"][0]

    valid_summary = {
        "app_tests_887": (
            validation["app_jvmTest"]["tests"] == 887
            and validation["app_jvmTest"]["failures"] == 0
            and validation["app_jvmTest"]["errors"] == 0
            and validation["app_jvmTest"]["skipped"] == 0
        ),
        "cli_tests_29": (
            validation["recognition_cli_test"]["tests"] == 29
            and validation["recognition_cli_test"]["failures"] == 0
            and validation["recognition_cli_test"]["errors"] == 0
            and validation["recognition_cli_test"]["skipped"] == 0
        ),
        "python_tests_70": (
            validation["python_unittest"] == {"ran": 70, "status": "OK"}
            and "Ran 70 tests" in python_log and python_log.rstrip().endswith("OK")
        ),
        "ios_compile": (
            validation["ios_simulator_compile"]["status"] == "BUILD SUCCESSFUL"
            and "BUILD SUCCESSFUL" in gradle_log
            and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log
        ),
    }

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
        "only_p000_s04_changed_among_21_real_outputs": (
            changed_real == ["p000/p000-s04.json"] and len(unchanged_real) == 20
        ),
        "strict_schema_21_of_21": not schema_errors,
        "s04_exact_changed_paths_only": actual_s04_diff == EXPECTED_S04_DIFF,
        "s04_measures_and_every_event_exactly_unchanged": (
            old_s04_without_u == new_s04_without_u
            and old_s04["measures"] == new_s04["measures"]
            and all(e.get("tie") is None and e.get("slur") is None for e in m3_events)
        ),
        "s04_other_uncertainties_exactly_unchanged": old_rest_u == new_rest_u,
        "s04_curve_uncertainty_same_identity_measure_bbox_kind": (
            old_u["id"] == new_u["id"] == "sem-curve-unresolved-001"
            and old_u["measure"] == new_u["measure"] == 3
            and old_u["bbox"] == new_u["bbox"]
            and old_u["kind"] == new_u["kind"] == "missing_evidence"
            and old_u["event_id"] is None
        ),
        "s04_open_curve_now_names_only_n046_without_17_event_claim": (
            new_u["event_id"] == "n046"
            and "one pitched note n046" in new_u["reason"]
            and "open-ended curve remains unprojected" in new_u["reason"]
            and "17 events" not in new_u["reason"]
            and "not asserted as a slur or tie" in new_u["reason"]
        ),
        "s04_n046_is_A3_half_voice2_start0_end2_at_measure_end": (
            (n046["step"], n046["alter"], n046["octave"], n046["type"])
            == ("A", 0, 3, "half")
            and n046["voice"] == "2" and n046["onset"] == "0"
            and n046["duration"] == "2"
            and Fraction(n046["onset"]) + Fraction(n046["duration"]) == max(ends)
            and max(ends) == Fraction(2) and len(m3_events) == 17
        ),
        "s04_curve_geometry_recomputed_horizontal17_vertical_only_n046": (
            curve_rows and curve_rows[0][0] == 91
            and curve == [1695.4, 134.8, 2428.3, 157.4]
            and (width, height) == (2380, 216)
            and len(s04_horizontal) == 17 and s04_vertical == ["n046"]
            and curve[2] >= 2400.3 and curve[2] > width
        ),
        "s04_raw_and_normalized_exactly_unchanged": (
            raw == old_raw
            and (AFTER / "raw-evidence/p000-s04.raw-adaptive.json").read_bytes()
            == (HERE / "artifacts/after-slice11/raw-evidence/p000-s04.raw-adaptive.json").read_bytes()
            and (AFTER / "raw-evidence/p000-s04.normalized.png").read_bytes()
            == (HERE / "artifacts/after-slice11/raw-evidence/p000-s04.normalized.png").read_bytes()
        ),
        "p001_probe_old_identity_bound": (
            old_p001_stdout["source_sha256"] == OLD_SOURCE
            and old_p001_stdout["systems"][0]["system_id"] == "p001-s01"
        ),
        "p001_only_curve_uncertainty_event_id_and_reason_changed": (
            p001_diff == EXPECTED_P001_DIFF
            and old_p001["measures"] == new_p001["measures"]
            and old_p001["uncertainties"][9]["event_id"] is None
            and new_p001["uncertainties"][9]["event_id"] == "n001"
            and p001_new_u["measure"] == 1
            and "enters the first measure from the left" in p001_new_u["reason"]
            and "open-ended curve remains unprojected" in p001_new_u["reason"]
            and all(
                e.get("tie") is None and e.get("slur") is None
                for e in new_p001["measures"][0]["events"]
            )
        ),
        "p001_entering_curve_has_one_vertically_admitted_onset_zero_endpoint": (
            (p001_width, p001_height) == (2380, 268)
            and p001_horizontal == ["n001"] and p001_vertical == ["n001"]
            and p001_curve[0] < new_p001["measures"][0]["events"][-1]["bbox"][0] * 2380
            and p001_new_u["event_id"] == "n001"
        ),
        "tests_and_compile_recorded": all(valid_summary.values()),
    }
    result = {
        "scope": (
            "D-053 in-progress slice 17: raw curve endpoints must share the "
            "printed vertical band; p000-s04 m3's low curve no longer claims "
            "17 horizontal events and now names only n046 (A3 half, ends the "
            "last measure) as an open right-boundary curve; p001-s01's single "
            "real p001 crop likewise names incoming n001. Neither open end is "
            "asserted as a tie/slur because the other side is outside its crop. "
            "No note/rhythm/relationship field changed. Still running, not D-053 acceptance."
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "schema_valid": len(all_real_rels) - len(schema_errors),
        "schema_total": len(all_real_rels),
        "schema_errors": schema_errors,
        "source_identity_old": old_identity["source_sha256"],
        "source_identity_new": identity["source_sha256"],
        "single_run_checks": run_checks,
        "changed_real_outputs": changed_real,
        "unchanged_real_outputs": len(unchanged_real),
        "p000_s04_curve_geometry": {
            "raw_row": curve_rows[0][0], "curve_xyxy": curve,
            "normalized_size": [width, height], "measure_right_x": 2400.3,
            "horizontal_admitted_event_ids": s04_horizontal,
            "vertical_admitted_event_ids": s04_vertical,
            "vertical_tolerance_px": 8.0,
            "measure_end_quarters": str(max(ends)),
            "only_endpoint": n046,
        },
        "p000_s04_uncertainty_before": old_u,
        "p000_s04_uncertainty_after": new_u,
        "p001_s01_curve_geometry": {
            "curve_xyxy": p001_curve, "normalized_size": [p001_width, p001_height],
            "horizontal_admitted_event_ids": p001_horizontal,
            "vertical_admitted_event_ids": p001_vertical,
            "uncertainty_before": old_p001["uncertainties"][9],
            "uncertainty_after": p001_new_u,
        },
        "validation_checks": valid_summary,
        "ordered_host": {
            "systems_recognized": ordered.get("systems_recognized"),
            "elapsed_ms": ordered.get("elapsed_ms"),
            "system_order": ordered_ids,
        },
        "acceptance_claimed": False,
    }
    (AFTER / "audit-vertical-curve-slice.json").write_text(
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
