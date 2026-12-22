#!/usr/bin/env python3
"""v46 read-only audit for a proposed S3 accidental-observation consistency rule.

This script does NOT change KMP rules. It parses/validates the four real v45
LineResult 1.1 outputs with the shipped LineResultParser and
RecognitionRuleValidator, then applies a small design-level predicate to show
what the proposed R-04 extension would/would not inspect.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import tempfile
from collections import Counter
from pathlib import Path


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
DEFAULT_SUMMARY = HERE.parent / "route-detector-2026-12-22-v45-accidental-observations-producer" / "real-run-summary.json"
V17_HARNESS = (
    HERE.parent
    / "route-detector-2026-12-22-v17-s3-access-review"
    / "S3AccessAuditHarness.java"
)
DEFAULT_LIB_DIR = REPO / "tools/recognition-cli/build/install/recognition-cli/lib"

GLYPH_ALTER = {
    "sharp": 1,
    "flat": -1,
    "natural": 0,
    "double_sharp": 2,
    "double_flat": -2,
}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def tool(name: str, fallback: str) -> str:
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidate = Path(java_home) / "bin" / name
        if candidate.is_file():
            return str(candidate)
    found = shutil.which(name)
    if found:
        return found
    return fallback


def stable(obj) -> str:
    return json.dumps(obj, ensure_ascii=False, sort_keys=True, separators=(",", ":"))


def run_current_validator(results: list[Path], lib_dir: Path) -> tuple[list[dict], bool]:
    """Call the shipped v17 KMP audit harness unchanged, in self0final mode."""
    jars = sorted(str(p) for p in lib_dir.glob("*.jar"))
    if not jars:
        raise SystemExit("no CLI jars; run ./gradlew :tools:recognition-cli:installDist first")
    classpath = os.pathsep.join(jars)
    with tempfile.TemporaryDirectory(prefix="gs-v46-") as td:
        work = Path(td)
        classes = work / "classes"
        classes.mkdir()
        subprocess.run(
            [
                tool("javac", "javac"),
                "-encoding",
                "UTF-8",
                "-cp",
                classpath,
                "-d",
                str(classes),
                str(V17_HARNESS),
            ],
            check=True,
            capture_output=True,
            text=True,
        )
        cmd = [
            tool("java", "java"),
            "-Dfile.encoding=UTF-8",
            "-cp",
            str(classes) + os.pathsep + classpath,
            "S3AccessAuditHarness",
            "self0final",
            *[str(p) for p in results],
        ]
        runs = []
        for _ in range(2):
            proc = subprocess.run(cmd, check=True, capture_output=True, text=True)
            runs.append(proc.stdout)
        repeat_identical = runs[0] == runs[1]
        rows = [json.loads(line) for line in runs[0].splitlines() if line.strip()]
        if len(rows) != len(results):
            raise SystemExit(f"validator returned {len(rows)} rows for {len(results)} inputs")
        for row, path in zip(rows, results):
            row["file"] = path.name  # remove machine-specific directory
        return rows, repeat_identical


def simulate_proposed_pointwise_rule(line: dict, observation: dict) -> dict:
    """Design-level predicate for the single directly referenced note case.

    This is an audit simulation, not an implementation in KMP and not a claim
    that a multi-event accidental reference is semantically settled.
    """
    ids = observation.get("event_ids", [])
    if len(ids) != 1:
        return {"status": "deferred_O07", "reason": "accidental reference cardinality > 1 is unresolved"}
    target = next(
        (
            (m.get("number"), e)
            for m in line.get("measures", [])
            for e in m.get("events", [])
            if e.get("id") == ids[0]
        ),
        None,
    )
    if target is None:
        return {"status": "skipped_invalid_reference", "reason": "R-09 owns dangling reference"}
    measure_number, e = target
    if e.get("kind") != "note":
        return {"status": "skipped_invalid_reference", "reason": "R-09 owns wrong subject kind"}
    if e.get("step") is None or e.get("octave") is None or e.get("alter") is None:
        return {"status": "skipped_invalid_reference", "reason": "R-09 owns missing pitch fields"}
    expected = GLYPH_ALTER.get(observation.get("glyph"))
    if expected is None:
        return {"status": "skipped_invalid_reference", "reason": "R-09/parser owns invalid glyph"}
    return {
        "status": "consistent" if e["alter"] == expected else "proposed_R04_mismatch",
        "measure": measure_number,
        "target_event": e.get("id"),
        "step": e.get("step"),
        "octave": e.get("octave"),
        "glyph": observation.get("glyph"),
        "expected_alter": expected,
        "actual_alter": e.get("alter"),
        "confidence_ignored_by_predicate": True,
    }


def design_matrix() -> list[dict]:
    """Pure synthetic illustrations of the proposed rule's limited scope."""

    def check_many(label: str, observations: list[dict], events: list[dict]) -> dict:
        line = {
            "measures": [{"number": 1, "events": events}],
            "key": {"fifths": 0, "mode": None},
        }
        results = [simulate_proposed_pointwise_rule(line, obs) for obs in observations]
        return {"case": label, "predicate": results[0] if len(results) == 1 else results}

    def check(label: str, obs: dict, events: list[dict]) -> dict:
        return check_many(label, [obs], events)

    note = {
        "id": "n1",
        "kind": "note",
        "step": "C",
        "octave": 4,
        "alter": 0,
        "bbox": [0.2, 0.2, 0.3, 0.3],
    }
    base = {
        "id": "o1",
        "kind": "accidental",
        "bbox": [0.1, 0.2, 0.15, 0.3],
        "confidence": 0.99,
        "event_ids": ["n1"],
    }
    cases = []
    for glyph in GLYPH_ALTER:
        e = dict(note, alter=GLYPH_ALTER[glyph])
        cases.append(check(f"consistent_{glyph}", dict(base, glyph=glyph), [e]))
    for glyph, wrong in [
        ("sharp", 0),
        ("flat", 0),
        ("natural", 1),
        ("double_sharp", 1),
        ("double_flat", -1),
    ]:
        e = dict(note, alter=wrong)
        cases.append(check(f"mismatch_{glyph}_alter_{wrong}", dict(base, glyph=glyph), [e]))
    cases.append(check("low_confidence_mismatch_still_checked", dict(base, glyph="sharp", confidence=0.0), [note]))
    cases.append(
        check_many(
            "two_conflicting_observations_checked_independently",
            [
                dict(base, id="o1", glyph="sharp", confidence=1.0),
                dict(base, id="o2", glyph="natural", confidence=1.0),
            ],
            [dict(note, alter=1)],
        )
    )
    cases.append(check("multi_reference_deferred_O07", dict(base, glyph="sharp", event_ids=["n1", "n2"]), [note]))
    rest = dict(note, id="r1", kind="rest", step=None, alter=None, octave=None)
    cases.append(check("rest_reference_left_to_R09", dict(base, glyph="sharp", event_ids=["r1"]), [rest]))
    cases.append(check("dangling_reference_left_to_R09", dict(base, glyph="sharp", event_ids=["missing"]), [note]))
    cases.append(
        {
            "case": "key_signature_not_used_pointwise_cautionary_F_sharp_in_G",
            "predicate": simulate_proposed_pointwise_rule(
                {"measures": [{"number": 1, "events": [dict(note, step="F", alter=1)]}], "key": {"fifths": 1, "mode": "major"}},
                dict(base, glyph="sharp"),
            ),
        }
    )
    return cases


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--results-dir", type=Path, default=Path("/tmp/r12-local-p001-all"))
    ap.add_argument("--summary", type=Path, default=DEFAULT_SUMMARY)
    ap.add_argument("--lib-dir", type=Path, default=DEFAULT_LIB_DIR)
    ap.add_argument("--out", type=Path, default=HERE / "accidental-semantic-audit.json")
    args = ap.parse_args()

    summary = json.loads(args.summary.read_text(encoding="utf-8"))
    expected = {
        row["system_id"]: row["result_sha256"]
        for row in summary["real_run"]["systems"]
    }
    result_paths = sorted(args.results_dir.glob("p001-s*.json"))
    if len(result_paths) != 4:
        raise SystemExit(
            f"expected 4 v45 outputs in {args.results_dir}; rerun the v45 reproduce command first"
        )
    parsed = []
    hash_checks = {}
    for path in result_paths:
        data = json.loads(path.read_text(encoding="utf-8"))
        sid = data["system_id"]
        digest = sha256(path)
        if sid not in expected or digest != expected[sid]:
            raise SystemExit(f"hash mismatch against v45 summary for {path.name}")
        hash_checks[path.name] = {"sha256": digest, "matches_v45_summary": True}
        parsed.append(data)

    rows, repeat_identical = run_current_validator(result_paths, args.lib_dir)
    by_system = {row["system_id"]: row for row in rows}

    per_system = []
    all_observations = []
    for data, path in zip(parsed, result_paths):
        sid = data["system_id"]
        events_by_id = {
            e["id"]: (m["number"], e)
            for m in data["measures"]
            for e in m.get("events", [])
        }
        obs_rows = []
        for obs in data.get("observations", []):
            sim = simulate_proposed_pointwise_rule(data, obs)
            target_meta = None
            for eid in obs.get("event_ids", []):
                if eid in events_by_id:
                    mn, e = events_by_id[eid]
                    target_meta = {
                        "measure": mn,
                        "id": e.get("id"),
                        "kind": e.get("kind"),
                        "step": e.get("step"),
                        "alter": e.get("alter"),
                        "octave": e.get("octave"),
                        "bbox": e.get("bbox"),
                        "confidence": e.get("confidence"),
                    }
            item = {
                "system_id": sid,
                "observation": obs,
                "target": target_meta,
                "predicate": sim,
            }
            obs_rows.append(item)
            all_observations.append(item)

        v = by_system[sid]["violations"]
        per_system.append(
            {
                "file": path.name,
                "system_id": sid,
                "schema_version": data["schema_version"],
                "measure_count": len(data["measures"]),
                "measure_numbers": [m.get("number") for m in data["measures"]],
                "measure_attributes_present": sum(m.get("attributes") is not None for m in data["measures"]),
                "top_key": data.get("key"),
                "event_count": len(events_by_id),
                "observation_count": len(obs_rows),
                "observations": obs_rows,
                "current_kmp_self0final": {
                    "strict_parse_and_validate_completed": True,
                    "violation_count": len(v),
                    "by_code": dict(sorted(Counter(x["code"] for x in v).items())),
                    "violations": v,
                },
            }
        )

    all_v = [x for row in rows for x in row["violations"]]
    procedure_counts = Counter(x["predicate"]["status"] for x in all_observations)
    report = {
        "schema": "guitar-score.recognition.v46.accidental-semantic-design-audit/1",
        "date": "2026-12-22",
        "scope": "Read-only design audit. Existing KMP validator is called unchanged; proposed R-04 pointwise extension is simulated only.",
        "input": {
            "v45_summary": str(args.summary.relative_to(REPO)),
            "result_files": hash_checks,
            "all_hashes_match_v45_summary": True,
            "all_four_strictly_parsed_by_current_kmp": True,
        },
        "current_kmp_self0final": {
            "context_note": "Synthetic one-measure pitch-only lines; self0final context copied from v17 is for observing current validator behavior, not truth.",
            "repeat_harness_stdout_identical": repeat_identical,
            "total_violations": len(all_v),
            "by_code": dict(sorted(Counter(x["code"] for x in all_v).items())),
            "by_severity": dict(sorted(Counter(x["severity"] for x in all_v).items())),
            "r04_violations": sum(x["code"] == "R-04" for x in all_v),
        },
        "real_v45_observations": {
            "total": len(all_observations),
            "proposed_predicate_counts": dict(sorted(procedure_counts.items())),
            "all_are_single_reference_accidental": all(len(x["observation"]["event_ids"]) == 1 for x in all_observations),
            "all_glyphs_sharp": all(x["observation"]["glyph"] == "sharp" for x in all_observations),
            "all_target_alters_one": all(x["target"]["alter"] == 1 for x in all_observations),
            "all_consistent_under_pointwise_map": all(x["predicate"]["status"] == "consistent" for x in all_observations),
        },
        "per_system": per_system,
        "design_matrix_only_not_product_tests": design_matrix(),
        "limits": [
            "Only four seen p001 systems and five observations are audited; not a new blind test or accuracy claim.",
            "The pointwise consistency check uses observation.glyph and the referenced note's final alter. It does not prove detection was correct.",
            "Key-signature scope and accidentals affecting later same-pitch notes are not evaluated here because the real outputs have one synthetic measure bucket and placeholder key attributes.",
            "The current validator's 14 R-04 results are scope artifacts of that synthetic bucket and are not corrected or suppressed by this design.",
            "The design matrix is a pure spec illustration, not executed KMP tests.",
            "S4 remediation of a mismatching observation is not designed or authorized here; S4 still has no observation edit/delete patch under O-05.",
        ],
    }
    text = json.dumps(report, ensure_ascii=False, indent=2, sort_keys=False) + "\n"
    args.out.write_text(text, encoding="utf-8")
    print(text)


if __name__ == "__main__":
    main()
