#!/usr/bin/env python3
"""Independent in-progress audit for D-053 slice 21.

Real p002-s01 contains two isolated raw slur arcs printed above beamed high
notes, so the old vertical-band admission rule found zero horizontally matching
endpoints.  This audit rechecks the raw boxes and note boxes, the allowed
semantic delta, schema validity, unchanged prior tracked outputs, identity and
recorded tests.  It is a slice audit, not D-053 acceptance.
"""
from __future__ import annotations

import glob
import hashlib
import json
from pathlib import Path
import struct
import xml.etree.ElementTree as ET

from jsonschema import Draft202012Validator

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice21"
PREVIOUS = HERE / "artifacts/after-slice19"
SCHEMA = REPO / "contracts/recognition/schema/line-result-1.1.schema.json"
LOCK = REPO / "tools/local-pitch-detector/lock.json"
LOCAL_HOST = REPO / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt"
OLD = "e85723ba933c34399eba7d517fd5da9c27a6bf870fdefde67ce52e9a38140b9b"
NEW = "ac8cfdc43f51a5070406861eff7a57177bb37d5e7277eebfb3de5336d70a5099"


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def png_size(path: Path):
    with open(path, "rb") as fh:
        head = fh.read(24)
    assert head[:8] == b"\x89PNG\r\n\x1a\n" and head[12:16] == b"IHDR"
    return struct.unpack(">II", head[16:24])


def test_counts(pattern: str):
    files = glob.glob(pattern)
    vals = {"files": len(files), "tests": 0, "failures": 0, "errors": 0, "skipped": 0}
    for name in files:
        attrs = ET.parse(name).getroot().attrib
        for key in ("tests", "failures", "errors", "skipped"):
            vals[key] += int(attrs.get(key, 0))
    return vals


def main():
    lock = load(LOCK)
    old_identity = load(PREVIOUS / "logs/worker-identity.json")
    new_identity = load(AFTER / "logs/worker-identity.json")
    local_host = LOCAL_HOST.read_text(encoding="utf-8")
    manifest = load(AFTER / "raw-evidence/p002.manifest.json")
    system = next(s for s in manifest["systems"] if s["system_id"] == "p002-s01")
    before = load(AFTER / "before/p002-s01.json")
    after = load(AFTER / "results/p002-s01/p002-s01.json")
    raw = load(AFTER / "raw-evidence/p002-s01.raw-adaptive.json")
    width, height = png_size(AFTER / "raw-evidence/p002-s01.normalized.png")
    curves = [(i, row["xyxy"], row.get("conf")) for i, row in enumerate(raw) if row.get("cls") == "curve"]

    def event_info(event):
        b = event["bbox"]
        return {
            "id": event["id"],
            "pitch": f'{event.get("step")}{event.get("alter", 0)}{event.get("octave")}',
            "bbox_px": [round(b[0] * width, 1), round(b[1] * height, 1), round(b[2] * width, 1), round(b[3] * height, 1)],
            "onset": event.get("onset"),
            "type": event.get("type"),
            "duration": event.get("duration"),
            "voice": event.get("voice"),
            "slur": event.get("slur"),
        }

    flat = []
    for mi, measure in enumerate(before["measures"]):
        for event in measure["events"]:
            b = event["bbox"]
            flat.append({
                "measure": mi, "event": event,
                "x0": b[0] * width, "x1": b[2] * width,
                "y0": b[1] * height, "y1": b[3] * height,
            })

    curve_analysis = []
    for raw_index, curve, conf in curves:
        x0, y0, x1, y1 = curve
        horizontal = [item for item in flat if item["x0"] < x1 + 12 and item["x1"] > x0 - 12]
        vertical = [item for item in horizontal if item["y1"] >= y0 - 8 and item["y0"] <= y1 + 8]
        gaps = []
        for item in horizontal:
            if item["y0"] > y1:
                gaps.append(round(item["y0"] - y1, 2))
            elif item["y1"] < y0:
                gaps.append(round(y0 - item["y1"], 2))
            else:
                gaps.append(0.0)
        curve_analysis.append({
            "raw_index": raw_index,
            "raw_box_px": curve,
            "raw_confidence": conf,
            "horizontal_candidate_count": len(horizontal),
            "horizontal_candidates": [event_info(item["event"]) for item in horizontal],
            "strict_vertical_band_candidate_count": len(vertical),
            "nearest_vertical_gap_px": min(gaps) if gaps else None,
        })

    after_by_id = {e["id"]: e for m in after["measures"] for e in m["events"]}
    before_by_id = {e["id"]: e for m in before["measures"] for e in m["events"]}
    changed_paths = []
    for mid, (mb, ma) in enumerate(zip(before["measures"], after["measures"])):
        eb = {e["id"]: e for e in mb["events"]}
        ea = {e["id"]: e for e in ma["events"]}
        assert list(eb) == list(ea), "event order must not change"
        for eid in eb:
            for key in eb[eid]:
                if eb[eid].get(key) != ea[eid].get(key):
                    changed_paths.append(f"m{mid+1}/{eid}/{key}")
        for key in mb:
            if key != "events" and mb.get(key) != ma.get(key):
                changed_paths.append(f"m{mid+1}/{key}")
    for key in before:
        if key != "measures" and before.get(key) != after.get(key):
            changed_paths.append(key)

    rerun_relative = [
        "p000/p000-s01.json", "p000/p000-s02.json", "p000/p000-s03.json", "p000/p000-s04.json",
        "d050/p002-s01.json", "r5-p001/p001-s01.json",
    ]
    expected_diff = {
        "m2/n018/slur", "m2/n019/slur", "m2/warnings",
        "m4/n041/slur", "m4/n042/slur", "m4/warnings",
        "uncertainties",
    }
    allowed_pairs = [
        ("n018", {"start": True, "stop": False, "kind": "legato"}),
        ("n019", {"start": False, "stop": True, "kind": "legato"}),
        ("n041", {"start": True, "stop": False, "kind": "legato"}),
        ("n042", {"start": False, "stop": True, "kind": "legato"}),
    ]
    validators = Draft202012Validator(load(SCHEMA))
    schema_errors = {}
    result_files = sorted((AFTER / "results").glob("*/*.json"))
    for path in result_files:
        data = load(path)
        errors = list(validators.iter_errors(data))
        if errors:
            schema_errors[str(path.relative_to(AFTER))] = [e.message for e in errors]

    jvm = test_counts(str(REPO / "ios/app/build/test-results/jvmTest/TEST-*.xml"))
    cli = test_counts(str(REPO / "tools/recognition-cli/build/test-results/test/TEST-*.xml"))
    py_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
    gradle_log = (AFTER / "logs/gradle.log").read_text(encoding="utf-8")
    stdout_ids = []
    for path in sorted((AFTER / "logs").glob("*.stdout")):
        doc = load(path)
        stdout_ids.append({
            "file": path.name,
            "source_sha256": doc.get("source_sha256"),
            "systems_recognized": doc.get("systems_recognized"),
        })
    checks = {
        "source_identity_advanced_and_weight_params_unchanged": (
            old_identity["source_sha256"] == OLD and new_identity["source_sha256"] == NEW
            and lock["source_sha256"] == NEW and NEW in local_host
            and old_identity["weights_sha256"] == new_identity["weights_sha256"] == lock["weights_sha256"]
            and old_identity["params_hash"] == new_identity["params_hash"] == lock["params_hash"]
        ),
        "all_stdout_runs_bound_to_new_identity": (
            len(stdout_ids) == 4 and all(r["source_sha256"] == NEW for r in stdout_ids)
            and sum(r["systems_recognized"] for r in stdout_ids) == 7
        ),
        "new_p002_output_bound_to_manifest_crop": after["crop_sha256"] == system["crop_sha256"],
        "two_isolated_raw_curves_observed": len(curves) == 2,
        "both_arcs_had_zero_strict_vertical_hits": all(c["strict_vertical_band_candidate_count"] == 0 for c in curve_analysis),
        "both_arcs_had_exactly_two_horizontal_candidates": all(c["horizontal_candidate_count"] == 2 for c in curve_analysis),
        "curve0_exact_horizontal_pair": [c["id"] for c in curve_analysis[0]["horizontal_candidates"]] == ["n018", "n019"],
        "curve1_exact_horizontal_pair": [c["id"] for c in curve_analysis[1]["horizontal_candidates"]] == ["n041", "n042"],
        "arc_vertical_gaps_are_stem_beam_scale_not_notehead_band": all(40 < c["nearest_vertical_gap_px"] < 100 for c in curve_analysis),
        "only_allowed_semic_delta_after_fix": set(changed_paths) == expected_diff,
        "proj_pair_0": all(after_by_id[eid]["slur"] == val for eid, val in allowed_pairs[:2]),
        "proj_pair_1": all(after_by_id[eid]["slur"] == val for eid, val in allowed_pairs[2:]),
        "before_had_no_slur_or_tie": all(e.get("slur") is None and e.get("tie") is None for e in before_by_id.values()),
        "after_has_only_four_slur_endpoints_and_no_tie": (
            sum(1 for e in after_by_id.values() if e.get("slur") is not None) == 4
            and all(e.get("tie") is None for e in after_by_id.values())
        ),
        "two_old_curve_uncertainties_removed_and_two_props_kept": (
            [u["id"] for u in before["uncertainties"]] == ["sem-curve-unresolved-001", "sem-curve-unresolved-002", "sem-time-fallback-001", "sem-key-fallback-001"]
            and [u["id"] for u in after["uncertainties"]] == ["sem-time-fallback-001", "sem-key-fallback-001"]
        ),
        "prior_six_reruns_byte_identical_to_slice19": all((AFTER / "results" / rel).read_bytes() == (PREVIOUS / rel).read_bytes() for rel in rerun_relative),
        "seven_real_outputs_strict_schema_valid": len(result_files) == 7 and not schema_errors,
        "python_73_tests_ok": "Ran 73 tests" in py_log and "\nOK" in py_log,
        "app_jvm_893_zero_failures": jvm == {"files": 112, "tests": 893, "failures": 0, "errors": 0, "skipped": 0},
        "cli_29_zero_failures": cli == {"files": 8, "tests": 29, "failures": 0, "errors": 0, "skipped": 0},
        "ios_simulator_compile_successful": "compileKotlinIosSimulatorArm64" in gradle_log and "BUILD SUCCESSFUL" in gradle_log,
        "raw_evidence_and_2x_crops_present": all((AFTER / "raw-evidence" / n).is_file() for n in (
            "p002-s01.raw-adaptive.json", "p002-s01.normalized.png", "p002-s01-curve0-2x.png", "p002-s01-curve1-2x.png", "p002.manifest.json",
        )),
    }
    report = {
        "scope": (
            "D-053 in-progress slice 21: real p002-s01 contains two isolated raw curve arcs printed above beamed "
            "high-register notes. Their notehead boxes have 0 strict vertical-band hits but exactly two horizontal "
            "candidates each. Only in that zero-vertical-hit / exactly-two-horizontal-candidate case, the existing "
            "endpoint/voice/onset/column checks now admit the pair as two legato slurs. Still running, not acceptance."
        ),
        "expectations_pass": all(checks.values()),
        "expectation_count": len(checks),
        "checks": checks,
        "source_identity_old": OLD,
        "source_identity_new": NEW,
        "weights_sha256": new_identity["weights_sha256"],
        "params_hash": new_identity["params_hash"],
        "image_size_px": [width, height],
        "p002_raw_curve_analysis": curve_analysis,
        "p002_before_event_count": sum(len(m["events"]) for m in before["measures"]),
        "p002_after_event_count": sum(len(m["events"]) for m in after["measures"]),
        "p002_before_measures": len(before["measures"]),
        "p002_after_measures": len(after["measures"]),
        "p002_before_uncertainty_ids": [u["id"] for u in before["uncertainties"]],
        "p002_after_uncertainty_ids": [u["id"] for u in after["uncertainties"]],
        "p002_changed_paths": sorted(changed_paths),
        "p002_endpoints_after": {eid: event_info(after_by_id[eid]) for eid, _ in allowed_pairs},
        "rerun_byte_identical_paths": rerun_relative,
        "new_real_schema_files": [str(p.relative_to(AFTER)) for p in result_files],
        "schema_valid": len(result_files) - len(schema_errors),
        "schema_total": len(result_files),
        "schema_errors": schema_errors,
        "python_unittest": {"tests": 73, "status": "OK"},
        "app_jvmTest": jvm,
        "recognition_cli_test": cli,
        "stdout_identity_bindings": stdout_ids,
        "acceptance_claimed": False,
    }
    out = AFTER / "audit-high-curve-slice.json"
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "expectations_pass": report["expectations_pass"],
        "expectation_count": report["expectation_count"],
        "failed": [k for k, v in checks.items() if not v],
        "schema_valid": report["schema_valid"],
        "schema_total": report["schema_total"],
    }, ensure_ascii=False))
    if not all(checks.values()) or schema_errors:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
