#!/usr/bin/env python3
"""Independent audit for D-053 slice 30 (one real high three-note slur).

This audit does not import the semantic producer.  It rereads the archived
real detector rows, the normalized image header, the strict LineResult
outputs, the prior real outputs, the run logs, the JUnit reports and the
identity locks, then independently recomputes the narrow geometry and delta.
It does not claim D-053 acceptance or either product hard metric.
"""
from __future__ import annotations

from collections import Counter
from fractions import Fraction
import hashlib
import json
from pathlib import Path
import re
import struct
import xml.etree.ElementTree as ET

import jsonschema


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice30"
OLD_RESULTS = HERE / "artifacts/after-slice29/results"
OLD = "64bea6e1310a870792a9fbf1f95e62ba85e3e44513abd731726b10919d54b09a"
NEW = "22d9db5b346e19235824afa0f50ea918c0c0dd02d852695c7ef6af958629d9cc"
SLUR_WARNING = "slur_endpoints_projected_from_isolated_raw_curve_geometry"


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({
        "name": name,
        "pass": bool(condition),
        "detail": detail,
    })


old_files = sorted(
    p.relative_to(OLD_RESULTS).as_posix()
    for p in OLD_RESULTS.rglob("*.json")
)
new_files = sorted(
    p.relative_to(AFTER / "results").as_posix()
    for p in (AFTER / "results").rglob("*.json")
)
check(
    "25_real_line_result_files_and_prior_set_are_complete",
    len(old_files) == 25 and new_files == old_files,
    {"count": len(new_files)},
)

before_files = sorted(
    p.relative_to(AFTER / "before").as_posix()
    for p in (AFTER / "before").rglob("*.json")
)
check(
    "archived_before_is_byte_identical_to_slice29_real_results",
    before_files == old_files and all(
        (AFTER / "before" / rel).read_bytes() == (OLD_RESULTS / rel).read_bytes()
        for rel in old_files
    ),
)

log_keys = {
    "p000": "p000", "p001": "r5-p001", "p002": "p002",
    "p003": "p003", "p004": "p004", "p005": "p005", "d050": "d050",
}
exit_lines = (AFTER / "logs/run-exit-codes.txt").read_text(encoding="utf-8").splitlines()
check(
    "all_seven_real_batches_exit_zero_and_have_empty_stderr",
    exit_lines == [f"{name} exit=0" for name in log_keys]
    and all((AFTER / "logs" / f"{name}.stderr").stat().st_size == 0 for name in log_keys),
    exit_lines,
)

records = []
stdout_ok = True
for name, subdir in log_keys.items():
    run = read(AFTER / "logs" / f"{name}.stdout")
    stdout_ok = stdout_ok and run["source_sha256"] == NEW
    stdout_ok = stdout_ok and run["weights_sha256"] == (
        "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
    )
    stdout_ok = stdout_ok and run["params_hash"] == (
        "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
    )
    stdout_ok = stdout_ok and run["systems_recognized"] == len(run["systems"])
    for record in run["systems"]:
        file = AFTER / "results" / subdir / f"{record['system_id']}.json"
        doc = read(file)
        stdout_ok = stdout_ok and sha(file) == record["result_sha256"]
        stdout_ok = stdout_ok and record["events"] == sum(
            len(measure["events"]) for measure in doc["measures"]
        )
        stdout_ok = stdout_ok and record["measures"] == len(doc["measures"])
        stdout_ok = stdout_ok and record["uncertainties"] == len(doc["uncertainties"])
        records.append((subdir, record["system_id"]))
check(
    "25_real_outputs_are_bound_to_final_identity_weights_params_and_stdout_hashes",
    stdout_ok and len(records) == 25,
    {"records": len(records), "source_sha256": NEW},
)

schema = read(ROOT / "contracts/recognition/schema/line-result-1.1.schema.json")
validator = jsonschema.Draft202012Validator(schema)
schema_errors = {}
for rel in new_files:
    errors = list(validator.iter_errors(read(AFTER / "results" / rel)))
    if errors:
        schema_errors[rel] = [error.message for error in errors]
check(
    "all_25_real_outputs_pass_strict_line_result_1_1_schema",
    not schema_errors,
    {"valid": len(new_files) - len(schema_errors), "total": len(new_files)},
)

identical = [
    rel for rel in old_files
    if (OLD_RESULTS / rel).read_bytes() == (AFTER / "results" / rel).read_bytes()
]
changed = sorted(set(old_files) - set(identical))
check(
    "24_real_outputs_are_byte_identical_and_only_p005_s04_changed",
    len(identical) == 24 and changed == ["p005/p005-s04.json"],
    {"byte_identical": len(identical), "changed": changed},
)

old_doc = read(OLD_RESULTS / "p005/p005-s04.json")
new_doc = read(AFTER / "results/p005/p005-s04.json")
old_events = [e for m in old_doc["measures"] for e in m["events"]]
new_events = [e for m in new_doc["measures"] for e in m["events"]]
old_by_id = {e["id"]: e for e in old_events}
new_by_id = {e["id"]: e for e in new_events}
check(
    "top_level_and_event_count_identity_are_preserved",
    all(old_doc[k] == new_doc[k] for k in old_doc if k not in ("measures", "uncertainties"))
    and len(old_doc["measures"]) == len(new_doc["measures"]) == 4
    and len(old_events) == len(new_events) == 29
    and [e["id"] for e in old_events] == [e["id"] for e in new_events],
    {"events": 29, "measures": 4},
)

event_deltas = []
other_events_equal = True
for eid in old_by_id:
    if eid in ("n017", "n019"):
        a = dict(old_by_id[eid]); b = dict(new_by_id[eid])
        a.pop("slur"); b.pop("slur")
        other_events_equal = other_events_equal and a == b
    else:
        other_events_equal = other_events_equal and old_by_id[eid] == new_by_id[eid]
for eid in ("n017", "n019"):
    event_deltas.append({
        "id": eid,
        "before": old_by_id[eid]["slur"],
        "after": new_by_id[eid]["slur"],
    })
check(
    "only_n017_and_n019_slur_fields_change_no_pitch_rhythm_or_tie_changes",
    other_events_equal
    and new_by_id["n017"]["slur"] == {"start": True, "stop": False, "kind": "legato"}
    and new_by_id["n018"]["slur"] is None
    and new_by_id["n019"]["slur"] == {"start": False, "stop": True, "kind": "legato"}
    and old_by_id["n017"]["slur"] is None and old_by_id["n018"]["slur"] is None
    and old_by_id["n019"]["slur"] is None,
    event_deltas,
)

measures_equal = all(
    old_doc["measures"][i]["events"] == new_doc["measures"][i]["events"]
    for i in (0, 1, 3)
)
warnings_equal = all(
    old_doc["measures"][i]["warnings"] == new_doc["measures"][i]["warnings"]
    for i in (0, 1, 3)
)
old_m3_warnings = old_doc["measures"][2]["warnings"]
new_m3_warnings = new_doc["measures"][2]["warnings"]
check(
    "only_measure3_adds_the_slur_projection_warning_and_other_measures_are_unchanged",
    measures_equal and warnings_equal
    and Counter(new_m3_warnings) == Counter(old_m3_warnings) + Counter([SLUR_WARNING])
    and old_doc["measures"][0]["attributes"] == new_doc["measures"][0]["attributes"],
    {"old_m3_warnings": old_m3_warnings, "new_m3_warnings": new_m3_warnings},
)

old_u = old_doc["uncertainties"]
new_u = new_doc["uncertainties"]
removed = old_u[1]
expected_new_u = [old_u[0], {**old_u[2], "id": "sem-curve-unresolved-002"}, old_u[3], old_u[4]]
check(
    "only_the_m3_zero_hit_uncertainty_is_resolved_and_remaining_evidence_is_preserved",
    len(old_u) == 5 and len(new_u) == 4 and new_u == expected_new_u
    and removed["id"] == "sem-curve-unresolved-002" and removed["measure"] == 3
    and "admits 0 vertically proximate events" in removed["reason"],
    {"removed": removed, "remaining": [u["id"] for u in new_u]},
)

raw = read(AFTER / "raw-evidence/p005-s04.raw-adaptive.json")
curves = [row for row in raw if row.get("cls") == "curve"]
target_rows = [row for row in curves if abs(row["conf"] - 0.756) < 1e-9]
image = (AFTER / "raw-evidence/p005-s04.normalized.png").read_bytes()
width, height = struct.unpack(">II", image[16:24])
old_image = (
    HERE / "artifacts/after-slice29/raw-evidence/p005-s04.normalized.png"
).read_bytes()
check(
    "raw_capture_has_four_curves_and_the_unique_expected_0756_curve_at_2380x293",
    len(curves) == 4 and len(target_rows) == 1
    and target_rows[0]["xyxy"] == [1305.3, 15.2, 1386.4, 26.1]
    and (width, height) == (2380, 293) and image == old_image,
    {"width": width, "height": height, "curve_count": len(curves)},
)
curve = target_rows[0]["xyxy"]
expected_bbox = [round(v, 6) for v in (
    curve[0] / width, curve[1] / height, curve[2] / width, curve[3] / height,
)]
check(
    "old_sem_curve_unresolved_bbox_is_exactly_the_raw_curve_normalized_box",
    removed["bbox"] == expected_bbox,
    {"normalized_bbox": expected_bbox},
)

horizontal = []
vertical = []
for mi, measure in enumerate(old_doc["measures"]):
    for event in measure["events"]:
        box = event["bbox"]
        x0, y0, x1, y1 = box[0] * width, box[1] * height, box[2] * width, box[3] * height
        if x1 > curve[0] - 12.0 and x0 < curve[2] + 12.0:
            horizontal.append((mi + 1, event["id"]))
            if y1 >= curve[1] - 8.0 and y0 <= curve[3] + 8.0:
                vertical.append(event["id"])
check(
    "zero_vertical_hits_but_exactly_three_horizontal_columns_all_in_measure3",
    horizontal == [(3, "n017"), (3, "n018"), (3, "n019")] and vertical == [],
    {"horizontal": horizontal, "vertical_hits": vertical},
)

triple = [old_by_id[eid] for eid in ("n017", "n018", "n019")]
pitch_names = [event["step"] + str(event["octave"]) for event in triple]
onsets = [Fraction(event["onset"]) for event in triple]
durations = [Fraction(event["duration"]) for event in triple]
centers = [
    (event["bbox"][0] + event["bbox"][2]) * width / 2.0 for event in triple
]
coverage = (curve[2] - curve[0]) / (centers[2] - centers[0])
clearance = min(event["bbox"][1] * height for event in triple) - curve[3]
beam_rows = [
    row["xyxy"] for row in raw
    if row.get("cls") == "beam"
    and row["xyxy"][0] <= curve[0] and row["xyxy"][2] >= curve[2]
    and row["xyxy"][1] > curve[3]
    and row["xyxy"][0] <= centers[0] and row["xyxy"][2] >= centers[2]
]
check(
    "three_ordered_columns_are_concrete_single_voice_legato_A5_B5_A5_not_tie",
    pitch_names == ["A5", "B5", "A5"]
    and all(e["kind"] == "note" and not e["rest"] and not e["grace"] for e in triple)
    and all(e["voice"] == "1" and e["tie"] is None for e in triple)
    and [e["type"] for e in triple] == ["32nd", "32nd", "16th"]
    and [e["duration"] for e in triple] == ["1/8", "1/8", "1/4"]
    and onsets == [Fraction("1/2"), Fraction("5/8"), Fraction("3/4")]
    and all(d > 0 for d in durations) and onsets == sorted(onsets)
    and len(set(onsets)) == 3 and len(set(pitch_names)) == 2
    and pitch_names[1] != pitch_names[0] and pitch_names[1] != pitch_names[2]
    and centers[0] < centers[1] < centers[2],
    {"pitches": pitch_names, "onsets": [str(v) for v in onsets]},
)
check(
    "arc_is_far_above_all_three_noteheads_and_covers_9343_percent_of_outer_centres",
    clearance > 8.0 and coverage >= 0.80
    and abs(coverage - 0.9343212484467359) < 1e-12,
    {"min_clearance_px": round(clearance, 6), "centre_coverage": round(coverage, 6)},
)
check(
    "one_raw_beam_lies_below_arc_and_spans_curve_and_all_three_note_centres",
    beam_rows == [[1131.2, 30.3, 1393.2, 75.6]],
    {"beam_rows": beam_rows},
)

manifest = read(AFTER / "raw-evidence/p005.manifest.json")
manifest_system = next(s for s in manifest["systems"] if s["system_id"] == "p005-s04")
check(
    "manifest_and_both_outputs_bind_the_same_real_crop_sha",
    old_doc["crop_sha256"] == new_doc["crop_sha256"] == manifest_system["crop_sha256"],
    {"crop_sha256": new_doc["crop_sha256"]},
)

worker_identity = read(AFTER / "logs/worker-identity.json")
lock = read(ROOT / "tools/local-pitch-detector/lock.json")
host_text = (
    ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt"
).read_text(encoding="utf-8")
old_summary = read(HERE / "artifacts/after-slice29/validation-summary.json")
check(
    "final_source_identity_is_in_worker_log_lock_and_app_and_old_summary_names_previous_identity",
    worker_identity["source_sha256"] == NEW == lock["source_sha256"]
    and f'sourceSha256 = "{NEW}"' in host_text
    and old_summary["source_identity_after"] == OLD
    and worker_identity["weights_sha256"] == old_summary["weights_sha256"]
    and worker_identity["params_hash"] == old_summary["params_hash"],
    {"before": OLD, "after": NEW},
)

python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
python_count = int(re.search(r"Ran (\d+) tests", python_log).group(1))
check(
    "full_python_suite_is_77_tests_ok",
    python_count == 77 and "\nOK\n" in python_log and "FAILED" not in python_log,
    {"tests": python_count},
)


def junit_counts(directory: Path):
    files = list(directory.glob("TEST-*.xml"))
    totals = Counter()
    for file in files:
        root = ET.parse(file).getroot()
        for key in ("tests", "failures", "errors", "skipped"):
            totals[key] += int(root.attrib.get(key, 0))
    return len(files), dict(totals)


app_files, app = junit_counts(ROOT / "ios/app/build/test-results/jvmTest")
cli_files, cli = junit_counts(ROOT / "tools/recognition-cli/build/test-results/test")
gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
check(
    "final_app_jvm_896_cli_29_all_pass_and_ios_simulator_target_compiles",
    app_files == 112 and app == {"tests": 896, "failures": 0, "errors": 0, "skipped": 0}
    and cli_files == 8 and cli == {"tests": 29, "failures": 0, "errors": 0, "skipped": 0}
    and "BUILD SUCCESSFUL" in gradle_log
    and ":ios:app:compileKotlinIosSimulatorArm64" in gradle_log,
    {"app": app, "cli": cli},
)

report = {
    "schema_version": "d053-three-note-slur-audit/1",
    "scope": "D-053 slice 30: one real high raw arc over three beamed notes; no acceptance claim",
    "acceptance_claimed": False,
    "source_identity_before": OLD,
    "source_identity_after": NEW,
    "checks_total": len(checks),
    "checks_passed": sum(1 for item in checks if item["pass"]),
    "all_checks_pass": all(item["pass"] for item in checks),
    "checks": checks,
    "real_delta": {
        "changed_system": "p005-s04",
        "event_deltas": event_deltas,
        "removed_uncertainty": removed,
        "byte_identical_prior_outputs": len(identical),
    },
    "independent_geometry": {
        "image": [width, height],
        "curve_xyxy": curve,
        "curve_conf": target_rows[0]["conf"],
        "horizontal_columns": horizontal,
        "vertical_hits": vertical,
        "centres": centers,
        "coverage": coverage,
        "min_clearance_px": clearance,
        "covering_beams": beam_rows,
    },
    "artifact_sha256": {
        "normalized_png": sha(AFTER / "raw-evidence/p005-s04.normalized.png"),
        "raw_adaptive": sha(AFTER / "raw-evidence/p005-s04.raw-adaptive.json"),
        "p005_s04_result": sha(AFTER / "results/p005/p005-s04.json"),
    },
}
out = HERE / "artifacts/after-slice30/audit-three-note-slur-slice.json"
out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({
    "checks_passed": report["checks_passed"],
    "checks_total": report["checks_total"],
    "all_checks_pass": report["all_checks_pass"],
    "output": str(out),
}, ensure_ascii=False))
if not report["all_checks_pass"]:
    raise SystemExit(1)
