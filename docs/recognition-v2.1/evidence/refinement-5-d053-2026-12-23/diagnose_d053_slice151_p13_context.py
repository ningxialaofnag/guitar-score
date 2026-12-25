#!/usr/bin/env python3
"""Document the observed meter-context difference behind iPad page13 failure.

This only compares already captured outputs.  It does not rerun or modify the
recognizer.  The causal wording is deliberately limited to an evidence-backed
hypothesis because no controlled replay was run.
"""
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
ACT = HERE / "artifacts/after-slice151/app-request-capture-ipad-p8-15"
SIM = HERE / "artifacts/after-slice145/app-request-capture-r204"
OUT = HERE / "artifacts/after-slice151/p13-meter-context-diagnostic.json"


def load_result(dir_: Path, prefix: str, sid: str):
    path = next(dir_.glob(f"*{sid}.response.raw.json"))
    envelope = json.loads(path.read_text())
    line = json.loads(envelope["line_result_json"])
    return path, line


def time_trace(lines):
    out = []
    for sid, line in lines:
        time_unc = [
            u["id"] for u in line.get("uncertainties", [])
            if str(u.get("id", "")).startswith("sem-time")
        ]
        out.append({"system_id": sid, "time": line.get("time"), "time_uncertainties": time_unc})
    return out


def main():
    checks = []
    actual = {}
    sim = {}
    for pref in ("p007", "p008", "p009", "p010", "p011", "p012", "p013"):
        a_paths = sorted(ACT.glob(f"*{pref}-s*.response.raw.json"))
        s_paths = sorted(SIM.glob(f"*{pref}-s*.response.raw.json"))
        if not a_paths:
            continue
        actual[pref] = [json.loads(json.loads(p.read_text())["line_result_json"]) for p in a_paths]
        sim[pref] = [json.loads(json.loads(p.read_text())["line_result_json"]) for p in s_paths]

    a_path, a = load_result(ACT, "p012", "p012-s01")
    s_path, s = load_result(SIM, "p012", "p012-s01")
    a_man = json.loads(next(ACT.glob("023-p012-s01.manifest.json")).read_text())
    s_man = json.loads(next(SIM.glob("051-p012-s01.manifest.json")).read_text())
    a_events = [e for m in a["measures"] for e in m["events"]]
    s_events = [e for m in s["measures"] for e in m["events"]]

    def missing(line):
        ev = [e for m in line["measures"] for e in m["events"]]
        return {
            "duration": [e["id"] for e in ev if e.get("duration") is None],
            "onset": [e["id"] for e in ev if e.get("onset") is None],
            "type": [e["id"] for e in ev if e.get("type") is None],
            "voice": [e["id"] for e in ev if e.get("voice") in (None, "", "unassigned", "unspecified")],
        }

    def event_fields(line):
        return {e["id"]: e for m in line["measures"] for e in m["events"]}

    a_by, s_by = event_fields(a), event_fields(s)
    same_ids = sorted(a_by) == sorted(s_by)
    same_pitches = same_ids and all(
        (a_by[k].get("step"), a_by[k].get("alter"), a_by[k].get("octave"))
        == (s_by[k].get("step"), s_by[k].get("alter"), s_by[k].get("octave"))
        for k in a_by
    )
    a_system = next(x for x in a_man["systems"] if x["system_id"] == "p012-s01")
    s_system = next(x for x in s_man["systems"] if x["system_id"] == "p012-s01")

    actual_sids = {f"p{int(p[1:])+1:02d}": [r["system_id"] for r in actual[p[1:]]] for p in ()}
    # Join the compact prefix map to exact system ids from each captured line.
    def traces(group, other):
        out = []
        for pref, lines in group.items():
            x = next(iter(other[pref]), None) if other else None
            out.extend(time_trace((line["system_id"], line) for line in lines))
        return out

    a_trace = traces(actual, {})
    s_trace = traces(sim, {})
    a_last = actual["p011"][-1]
    s_last = sim["p011"][-1]

    checks.append({"name": "actual_p011s05_time", "pass": a_last["time"] == {"beats": 2, "beat_type": 4}})
    checks.append({"name": "actual_p011s05_derived_warning", "pass": any(u["id"] == "sem-time-derived-001" for u in a_last.get("uncertainties", []))})
    checks.append({"name": "sim_p011s05_inherited_warning", "pass": any(u["id"] == "sem-time-inherited-001" for u in s_last.get("uncertainties", []))})
    checks.append({"name": "actual_p012s01_fallback_warning", "pass": any(u["id"] == "sem-time-fallback-001" for u in a.get("uncertainties", [])) and a["time"] == {"beats": 4, "beat_type": 4}})
    checks.append({"name": "sim_p012s01_inherited_2_4", "pass": any(u["id"] == "sem-time-inherited-001" for u in s.get("uncertainties", [])) and s["time"] == {"beats": 2, "beat_type": 4}})
    checks.append({"name": "same_41_event_ids", "pass": same_ids and len(a_events) == len(s_events) == 41})
    checks.append({"name": "same_event_pitches", "pass": same_pitches})
    checks.append({"name": "actual_has_missing_rhythm", "pass": bool(missing(a)["duration"])})
    checks.append({"name": "sim_rhythm_complete", "pass": not any(missing(s).values())})
    checks.append({"name": "same_crop_size_and_geometry", "pass": a_system["crop_size_px"] == s_system["crop_size_px"] == [2364, 315] and a_system["transform"] == s_system["transform"]})
    checks.append({"name": "different_source_and_crop_hashes", "pass": a_man["source"]["file_hash"] != s_man["source"]["file_hash"] and a_system["crop_sha256"] != s_system["crop_sha256"]})
    all_pass = all(c["pass"] for c in checks)

    report = {
        "schema": "d053.slice151.p13-meter-context-diagnostic/1.0",
        "inputs": {
            "actual_response": str(a_path.relative_to(HERE)),
            "simulator_r204_response": str(s_path.relative_to(HERE)),
            "actual_manifest": str(next(ACT.glob("023-p012-s01.manifest.json")).relative_to(HERE)),
            "simulator_manifest": str(next(SIM.glob("051-p012-s01.manifest.json")).relative_to(HERE)),
        },
        "actual_time_trace": a_trace,
        "simulator_r204_time_trace": s_trace,
        "actual_p012s01": {
            "time": a["time"], "measures": len(a["measures"]), "events": len(a_events),
            "missing_fields": missing(a), "time_uncertainties": [
                u["id"] for u in a.get("uncertainties", []) if str(u.get("id", "")).startswith("sem-time")
            ],
        },
        "simulator_p012s01": {
            "time": s["time"], "measures": len(s["measures"]), "events": len(s_events),
            "missing_fields": missing(s), "time_uncertainties": [
                u["id"] for u in s.get("uncertainties", []) if str(u.get("id", "")).startswith("sem-time")
            ],
        },
        "image_identity": {
            "same_crop_size_px": a_system["crop_size_px"] == s_system["crop_size_px"],
            "same_geometry": a_system["transform"] == s_system["transform"],
            "actual_source_file_hash": a_man["source"]["file_hash"],
            "simulator_source_file_hash": s_man["source"]["file_hash"],
            "actual_crop_sha256": a_system["crop_sha256"],
            "simulator_crop_sha256": s_system["crop_sha256"],
        },
        "source_code_facts": [
            "tools/local-pitch-detector/worker.py:476-506 carries only resolved attributes from the immediately previous physical system in the same worker process.",
            "tools/local-pitch-detector/semantic_producer.py:13962-13999 resolved_attribute_carry omits time when the last system's meter is only duration-derived.",
            "tools/local-pitch-detector/semantic_producer.py:13561-13569 uses inherited_attributes time only when present; otherwise it may fall back to a line default.",
            "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/NewRecognitionAdapter.kt:145-161 rejects events with null duration/onset/type/voice (D-053 fail-closed).",
        ],
        "interpretation": {
            "status": "evidence_backed_hypothesis_not_controlled_causation",
            "finding": "The actual iPad host started at page8 and every captured system up to p011-s05 had duration-derived (not observed/inherited) 2/4, so resolved_attribute_carry dropped it before p012-s01. p012-s01 therefore fell back to 4/4, did not recover n012/n015 triplet rhythm/voice, and the App refused the incomplete result. The simulator's same page started with inherited 2/4 and finished all 41 events without missing rhythm fields.",
            "not_proven": "No controlled replay of the actual p012-s01 crop under an injected inherited 2/4 was run; image hashes also differ between actual iPad and simulator, so a crop-only contribution is not excluded. Do not describe this as conclusively isolated or fixed.",
        },
        "checks_total": len(checks),
        "checks_passed": sum(c["pass"] for c in checks),
        "all_pass": all_pass,
        "checks": checks,
        "product_changed": False,
        "acceptance_claimed": False,
    }
    OUT.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({"output": str(OUT), "sha256": hashlib.sha256(OUT.read_bytes()).hexdigest(), "checks_total": len(checks), "checks_passed": report["checks_passed"], "all_pass": all_pass}, ensure_ascii=False, indent=2))
    if not all_pass:
        for c in checks:
            if not c["pass"]:
                print("FAILED", c)
        raise SystemExit(1)


if __name__ == "__main__":
    main()
