#!/usr/bin/env python3
"""Audit D-053 slice 15: double-flag sixteenths resolve p000-s02 m3 meter conflict.

This is an in-progress slice audit, not D-053 acceptance.  It checks the
original PDF/high-resolution evidence, the raw detector geometry, the new
semantic projection, all 21 real outputs, and the rebuilt worker identity.
"""
from __future__ import annotations

from collections import Counter
from fractions import Fraction
import hashlib
import json
from pathlib import Path
import struct
from xml.etree import ElementTree as ET

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
OLD = HERE / "artifacts/after-slice14"
AFTER = HERE / "artifacts/after-slice15"
SCHEMA_11 = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
LOCAL_HOST = (
    REPO / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
)
JVM_REPORT = (
    REPO / "ios/app/build/test-results/jvmTest/"
    "TEST-com.guitarscore.app.omr.NewRecognitionRealInputTest.xml"
)
OLD_SOURCE = "70cce251b7728612d71a6e4b662aba75f60fc1e6da5ed2bb8b4ad610f1a3c563"
NEW_SOURCE = "2352125ecd8f0c95232dcf1f34fdb4bf4f8de4987045864f678bc88df2411a05"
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
DOUBLE_WARNING = "short_note_duration_reconciled_from_isolated_double_flag_raw_evidence"
EIGHTH_WARNING = "short_note_duration_reconciled_from_isolated_single_flag_raw_evidence"
CONFLICT_WARNING = "inherited_meter_conflicts_with_complete_detected_measure_duration"
CONFLICT_UNCERTAINTY = "sem-measure-duration-conflict-003"
EXPECTED_DIFF_PATHS = {
    "/measures[2]/events[4]/duration",
    "/measures[2]/events[4]/type",
    "/measures[2]/events[5]/onset",
    "/measures[2]/events[6]/onset",
    "/measures[2]/events[7]/onset",
    "/measures[2]/events[8]/onset",
    "/measures[2]/events[9]/duration",
    "/measures[2]/events[9]/onset",
    "/measures[2]/events[9]/type",
    "/measures[2]/events[10]/onset",
    "/measures[2]/events[11]/onset",
    "/measures[2]/events[12]/onset",
    "/measures[2]/events[13]/onset",
    "/measures[2]/warnings",
    "/uncertainties",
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


def measure_total(measure):
    return max(
        Fraction(event["onset"]) + Fraction(event["duration"])
        for event in measure["events"]
        if isinstance(event.get("onset"), str)
        and isinstance(event.get("duration"), str)
        and not event.get("grace")
    )


def flag_geometry(raw_rows):
    notes = [
        (row, row["xyxy"]) for row in raw_rows
        if str(row.get("cls", "")).startswith("note_")
    ]
    out = []
    for flag in raw_rows:
        if flag.get("cls") != "flag":
            continue
        fb = flag["xyxy"]
        attached = []
        for note, nb in notes:
            attrs = note.get("attrs") if isinstance(note.get("attrs"), dict) else {}
            if attrs.get("stem_dir") != "up":
                continue
            if abs(fb[0] - nb[2]) <= 5.0 and 0.0 <= nb[1] - fb[3] <= 40.0:
                attached.append((note, nb))
        if len(attached) == 1:
            note, nb = attached[0]
            nh = nb[3] - nb[1]
            fh = fb[3] - fb[1]
            ratio = fh / nh if nh > 0 else None
            band = (
                "single" if ratio is not None and 1.5 <= ratio <= 2.3
                else "double" if ratio is not None and 2.7 <= ratio <= 3.3
                else "unresolved"
            )
            out.append({
                "flag_conf": flag.get("conf"),
                "flag_xyxy": fb,
                "note_cls": note.get("cls"),
                "note_conf": note.get("conf"),
                "note_xyxy": nb,
                "note_height": round(nh, 4),
                "flag_height": round(fh, 4),
                "height_ratio": round(ratio, 4) if ratio is not None else None,
                "band": band,
            })
    out.sort(key=lambda row: row["flag_xyxy"][0])
    return out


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

    old_s02 = load(OLD / "p000/p000-s02.json")
    new_s02 = load(AFTER / "p000/p000-s02.json")
    actual_diff_paths = diff_paths(old_s02, new_s02)
    old_m3, new_m3 = old_s02["measures"][2], new_s02["measures"][2]
    ids = lambda doc: [e["id"] for m in doc["measures"] for e in m["events"]]
    event_ids_stable = ids(old_s02) == ids(new_s02) and len(ids(new_s02)) == 34
    totals_old = [measure_total(m) for m in old_s02["measures"]]
    totals_new = [measure_total(m) for m in new_s02["measures"]]
    expected_new_onsets = [
        "0", "1/8", "1/4", "3/8", "1/2", "3/4", "7/8", "1", "9/8",
        "5/4", "3/2", "13/8", "7/4", "15/8",
    ]
    expected_new_types = (
        ["32nd", "32nd", "32nd", "32nd", "16th", "32nd", "32nd"]
        + ["32nd", "32nd", "16th", "32nd", "32nd", "32nd", "32nd"]
    )
    cursor = Fraction(0)
    contiguous = True
    for event in new_m3["events"]:
        contiguous = contiguous and Fraction(event["onset"]) == cursor
        cursor += Fraction(event["duration"])
    m3_counts = Counter(e["type"] for e in new_m3["events"])
    old_unc_ids = {u["id"] for u in old_s02["uncertainties"]}
    new_unc_ids = {u["id"] for u in new_s02["uncertainties"]}

    raw = load(AFTER / "raw-evidence/p000-s02.raw-adaptive.json")
    flags = flag_geometry(raw)
    raw_meters = [row for row in raw if "meter" in str(row.get("cls", ""))]
    raw_ok = (
        len(flags) == 6
        and [row["band"] for row in flags] == ["single"] * 4 + ["double"] * 2
        and all(row["flag_conf"] >= 0.5 and row["note_conf"] >= 0.5 for row in flags)
        and [row["note_cls"] for row in flags[:4]] == ["note_eighth"] * 4
        and [row["note_cls"] for row in flags[4:]] == ["note_32nd"] * 2
        and not raw_meters
    )
    geometry = {
        "source_crop_sha256": new_s02["crop_sha256"],
        "raw_identity_sha256_unchanged": sha(
            AFTER / "raw-evidence/p000-s02.raw-adaptive.json"
        ) == sha(
            HERE / "artifacts/after-slice11/raw-evidence/p000-s02.raw-adaptive.json"
        ),
        "flags_in_x_order": flags,
        "raw_meter_rows": len(raw_meters),
    }

    highres = {}
    highres_expected = {
        "m1-single-flag-highres-crop.png": (
            [308, 369], "9782341235d2d8779aac126790d90e516ecd911632112e48bdfd95d01c3b1f26"
        ),
        "m2-single-flag-highres-crop.png": (
            [328, 369], "3fc9baf68f25ea1b8db92f63d859257bebf210c9603fec72e56058fbf40a20eb"
        ),
        "m3-first-double-flag-highres-crop.png": (
            [328, 369], "f5828434959e24eb40876ba459a1d3e2a72b01532553c6e4bac3443862aecc01"
        ),
        "m3-second-double-flag-highres-crop.png": (
            [329, 369], "aa31bf35934d7e046e5e769692acb246e9998388bb82ce040f88b4a86dd6aa47"
        ),
    }
    for name, (size, digest) in highres_expected.items():
        path = AFTER / "raw-evidence" / name
        highres[name] = {
            "size": list(png_size(path)),
            "sha256": sha(path),
            "matches_expected": list(png_size(path)) == size and sha(path) == digest,
        }

    independent = load(AFTER / "independent-tab-evidence.json")
    independent_ok = (
        independent["independent_bar_1_based"] == 6
        and independent["time_signature_at_bar"] == {
            "numerator": 2, "denominator_omitted_default": 4,
        }
        and independent["bar_start_tick"] == 9600
        and independent["next_bar_start_tick"] == 11520
        and independent["ticks_per_quarter"] == 960
        and independent["note_count"] == 14
        and independent["total_display_ticks"] == 1920
        and independent["total_quarter_note_units"] == "2"
        and independent["isolated_flagged_notes"] == [
            {"start_tick": 480, "display_duration_ticks": 240},
            {"start_tick": 1200, "display_duration_ticks": 240},
        ]
    )
    jvm_cases = ET.parse(JVM_REPORT).getroot().findall("testcase")
    jvm_new = [
        case for case in jvm_cases
        if case.attrib["name"].startswith(
            "realDoubleFlagSixteenthsCompleteInheritedTwoFourMeasureInScore"
        )
    ]
    jvm_new_passed = (
        len(jvm_new) == 1
        and jvm_new[0].find("failure") is None
        and jvm_new[0].find("error") is None
    )
    valid_summary = {
        "app_tests_886": (
            validation["app_jvmTest"]["tests"] == 886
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
        "python_tests_68": (
            validation["python_unittest"] == {"ran": 68, "status": "OK"}
            and "Ran 68 tests" in python_log and python_log.rstrip().endswith("OK")
        ),
        "ios_compile": validation["ios_simulator_compile"]["status"] == "BUILD SUCCESSFUL",
        "new_jvm_positive_test_passed": jvm_new_passed,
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
        "only_p000_s02_changed_among_21_real_outputs": (
            changed_real == ["p000/p000-s02.json"] and len(unchanged_real) == 20
        ),
        "strict_schema_21_of_21": not schema_errors,
        "s02_event_ids_and_order_unchanged": event_ids_stable,
        "s02_exact_changed_paths_only": actual_diff_paths == EXPECTED_DIFF_PATHS,
        "s02_m3_total_5_over_2_to_2": (
            [str(v) for v in totals_old] == ["2", "2", "5/2"]
            and [str(v) for v in totals_new] == ["2", "2", "2"]
        ),
        "s02_m3_two_flagged_notes_are_16th_quarter_duration": (
            [(e["id"], e["type"], e["duration"]) for e in new_m3["events"]]
            [4::5] == [
                ("n025", "16th", "1/4"),
                ("n030", "16th", "1/4"),
            ]
        ),
        "s02_m3_rhythm_sequence_and_contiguity": (
            [e["type"] for e in new_m3["events"]] == expected_new_types
            and [e["onset"] for e in new_m3["events"]] == expected_new_onsets
            and contiguous and cursor == 2
            and dict(m3_counts) == {"32nd": 12, "16th": 2}
        ),
        "s02_m3_warning_swapped_and_conflict_removed": (
            new_m3["warnings"].count(DOUBLE_WARNING) == 1
            and DOUBLE_WARNING not in old_m3["warnings"]
            and EIGHTH_WARNING in old_m3["warnings"]
            and EIGHTH_WARNING not in new_m3["warnings"]
            and CONFLICT_WARNING in old_m3["warnings"]
            and CONFLICT_WARNING not in new_m3["warnings"]
            and old_s02["measures"][:2] == new_s02["measures"][:2]
        ),
        "s02_only_conflict_uncertainty_removed": (
            old_unc_ids - new_unc_ids == {CONFLICT_UNCERTAINTY}
            and not (new_unc_ids - old_unc_ids)
            and new_unc_ids == {
                "sem-time-inherited-001", "sem-key-inherited-001",
                "sem-curve-ambiguous-001",
            }
        ),
        "meter_still_inherited_2_over_4": (
            old_s02["time"] == new_s02["time"] == {"beats": 2, "beat_type": 4}
            and new_m3.get("attributes") is None
            and "time_signature_inherited_from_previous_detected_system"
            in new_m3["warnings"]
        ),
        "raw_flag_geometry_clean_single_and_double_bands": raw_ok,
        "source_crop_and_highres_crops_bound": (
            new_s02["crop_sha256"]
            == "19574e2827f6c5870f95887f80b8332284d2452c4865c4013d21cb01d390d473"
            and all(row["matches_expected"] for row in highres.values())
            and geometry["raw_identity_sha256_unchanged"]
        ),
        "independent_public_tab_confirms_bar6_16ths_and_2_quarters": independent_ok,
        "tests_and_compile_recorded": all(valid_summary.values()),
    }
    result = {
        "scope": (
            "D-053 in-progress slice 15: original PDF and independent public "
            "tab confirm the two isolated flagged notes in p000-s02 m3 are "
            "16ths; raw flag glyphs have two hooks (height ratio band), not "
            "one. Corrected durations/onsets make all three measures total "
            "2 quarters, removing the inherited-meter conflict without "
            "changing the 2/4 meter. Still running, not acceptance."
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
        "raw_flag_geometry": geometry,
        "highres_crops": highres,
        "independent_tab_cross_check": independent,
        "p000_s02_measure_totals_before": [str(v) for v in totals_old],
        "p000_s02_measure_totals_after": [str(v) for v in totals_new],
        "p000_s02_m3_events_after": [
            {
                "id": e["id"], "type": e["type"], "duration": e["duration"],
                "onset": e["onset"], "voice": e["voice"],
            }
            for e in new_m3["events"]
        ],
        "validation_checks": valid_summary,
        "ordered_host": {
            "systems_recognized": ordered.get("systems_recognized"),
            "elapsed_ms": ordered.get("elapsed_ms"),
            "system_order": ordered_ids,
        },
        "acceptance_claimed": False,
    }
    (AFTER / "audit-double-flag-slice.json").write_text(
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
