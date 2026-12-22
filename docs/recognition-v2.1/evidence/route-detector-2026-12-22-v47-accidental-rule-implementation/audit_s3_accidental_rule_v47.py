#!/usr/bin/env python3
"""v47 real-output audit for the implemented S3 R-04 accidental subcase.

Calls the current shipped KMP parser/validator through the unchanged v17
evidence harness. Original v45 outputs are validated as-is. Then temporary
in-memory copies (written only under a temp dir) change one referenced note
alter from 1 to 0 to prove the new rule is active. Originals are never edited.
"""

from __future__ import annotations

import argparse
import copy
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
V45_SUMMARY = (
    HERE.parent
    / "route-detector-2026-12-22-v45-accidental-observations-producer"
    / "real-run-summary.json"
)
V17_HARNESS = (
    HERE.parent
    / "route-detector-2026-12-22-v17-s3-access-review"
    / "S3AccessAuditHarness.java"
)
DEFAULT_LIB_DIR = REPO / "tools/recognition-cli/build/install/recognition-cli/lib"
RULE_MARKER = "rule=accidental_observation_consistency"


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def tool(name: str, fallback: str) -> str:
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidate = Path(java_home) / "bin" / name
        if candidate.is_file():
            return str(candidate)
    return shutil.which(name) or fallback


def run_validator(paths: list[Path], lib_dir: Path) -> tuple[list[dict], bool]:
    jars = sorted(str(p) for p in lib_dir.glob("*.jar"))
    if not jars:
        raise SystemExit("no CLI jars; run ./gradlew :tools:recognition-cli:installDist first")
    classpath = os.pathsep.join(jars)
    with tempfile.TemporaryDirectory(prefix="gs-v47-") as td:
        classes = Path(td) / "classes"
        classes.mkdir()
        subprocess.run(
            [
                tool("javac", "javac"), "-encoding", "UTF-8", "-cp", classpath,
                "-d", str(classes), str(V17_HARNESS),
            ],
            check=True, capture_output=True, text=True,
        )
        cmd = [
            tool("java", "java"), "-Dfile.encoding=UTF-8", "-cp",
            str(classes) + os.pathsep + classpath, "S3AccessAuditHarness",
            "self0final", *[str(p) for p in paths],
        ]
        outputs = []
        for _ in range(2):
            proc = subprocess.run(cmd, check=True, capture_output=True, text=True)
            outputs.append(proc.stdout)
        repeat_identical = outputs[0] == outputs[1]
        rows = [json.loads(line) for line in outputs[0].splitlines() if line.strip()]
        if len(rows) != len(paths):
            raise SystemExit("validator row count mismatch")
        for row, path in zip(rows, paths):
            row["file"] = path.name
        return rows, repeat_identical


def has_new_rule(v: dict) -> bool:
    return RULE_MARKER in (v.get("details") or "")


def snapshot_counts(violations: list[dict]) -> dict:
    return {
        "total": len(violations),
        "by_code": dict(sorted(Counter(v["code"] for v in violations).items())),
        "r04_total": sum(v["code"] == "R-04" for v in violations),
        "new_accidental_observation_rule": sum(has_new_rule(v) for v in violations),
        "legacy_r04_without_observation_marker": sum(
            v["code"] == "R-04" and not has_new_rule(v) for v in violations
        ),
    }


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--results-dir", type=Path, default=Path("/tmp/r12-local-p001-all"))
    ap.add_argument("--summary", type=Path, default=V45_SUMMARY)
    ap.add_argument("--lib-dir", type=Path, default=DEFAULT_LIB_DIR)
    ap.add_argument("--out", type=Path, default=HERE / "s3-accidental-rule-audit.json")
    args = ap.parse_args()

    summary = json.loads(args.summary.read_text(encoding="utf-8"))
    expected = {r["system_id"]: r["result_sha256"] for r in summary["real_run"]["systems"]}
    originals = sorted(args.results_dir.glob("p001-s*.json"))
    if len(originals) != 4:
        raise SystemExit("expected four v45 p001 outputs; rerun the v45 reproduce command first")
    hashes_before = {}
    parsed = {}
    for p in originals:
        data = json.loads(p.read_text(encoding="utf-8"))
        sid = data["system_id"]
        digest = sha256(p)
        if expected.get(sid) != digest:
            raise SystemExit(f"hash mismatch for {p.name}")
        hashes_before[p.name] = digest
        parsed[sid] = data

    rows, repeat_original = run_validator(originals, args.lib_dir)
    original_violations = [v for row in rows for v in row["violations"]]
    original_counts = snapshot_counts(original_violations)
    observations = [
        {"system_id": sid, "id": o["id"], "glyph": o["glyph"], "event_ids": o["event_ids"]}
        for sid, data in sorted(parsed.items())
        for o in data.get("observations", [])
    ]
    if original_counts["new_accidental_observation_rule"] != 0:
        raise SystemExit("unexpected observation mismatch in unmodified real outputs")

    mutated_meta = []
    with tempfile.TemporaryDirectory(prefix="gs-v47-mut-") as td:
        tmp = Path(td)
        mutated_paths = []
        for idx, sid in enumerate(sorted(parsed), start=1):
            for obs in parsed[sid].get("observations", []):
                doc = copy.deepcopy(parsed[sid])
                event_id = obs["event_ids"][0]
                target = None
                for measure in doc["measures"]:
                    for e in measure.get("events", []):
                        if e["id"] == event_id:
                            target = e
                            break
                    if target is not None:
                        break
                if target is None or target.get("alter") != 1:
                    raise SystemExit(f"unexpected target for {sid}/{obs['id']}")
                target["alter"] = 0
                path = tmp / f"mut-{len(mutated_paths) + 1:02d}-{sid}.json"
                path.write_text(json.dumps(doc, ensure_ascii=False), encoding="utf-8")
                mutated_paths.append(path)
                mutated_meta.append(
                    {"path": path, "system_id": sid, "observation_id": obs["id"], "event_id": event_id}
                )
        mut_rows, repeat_mutated = run_validator(mutated_paths, args.lib_dir)
        by_name = {row["file"]: row for row in mut_rows}
        caught = []
        for meta in mutated_meta:
            row = by_name[meta["path"].name]
            new_rules = [v for v in row["violations"] if has_new_rule(v)]
            matched = [
                v for v in new_rules
                if f"observation={meta['observation_id']};" in (v.get("details") or "")
                and f"target_event={meta['event_id']};" in (v.get("details") or "")
            ]
            caught.append(
                {
                    "system_id": meta["system_id"],
                    "observation_id": meta["observation_id"],
                    "event_id": meta["event_id"],
                    "mutation_applied_to_temp_copy_only": "alter 1 -> 0",
                    "new_rule_violation_count": len(new_rules),
                    "matching_observation_target_violation_count": len(matched),
                    "matched_violations": [
                        {
                            "id": v["id"],
                            "code": v["code"],
                            "severity": v["severity"],
                            "measure": v["measure"],
                            "expected": v["expected"],
                            "actual": v["actual"],
                            "details": v["details"],
                        }
                        for v in matched
                    ],
                }
            )

    hashes_after = {p.name: sha256(p) for p in originals}
    if hashes_after != hashes_before:
        raise SystemExit("original real outputs changed during audit")
    all_caught = all(c["matching_observation_target_violation_count"] == 1 for c in caught)
    if not all_caught:
        raise SystemExit("counterfactual was not caught once for every observation")

    report = {
        "schema": "guitar-score.recognition.v47.accidental-rule-implementation-audit/1",
        "date": "2026-12-22",
        "scope": "Read-only audit of real v45 outputs plus temp-copy counterfactuals; not a new blind test or product acceptance.",
        "input": {
            "v45_summary": str(args.summary.relative_to(REPO)),
            "result_file_hashes": hashes_before,
            "hash_matches_v45_summary": True,
            "originals_unchanged_after_audit": True,
        },
        "unmodified_real_outputs_through_current_kmp": {
            "strict_parsed_and_validated": len(rows),
            "repeat_harness_stdout_identical": repeat_original,
            **original_counts,
            "per_system": [
                {
                    "system_id": row["system_id"],
                    "violations": row["violation_count"],
                    "new_rule": sum(has_new_rule(v) for v in row["violations"]),
                }
                for row in rows
            ],
        },
        "real_observations": {
            "count": len(observations),
            "all_single_reference": all(len(o["event_ids"]) == 1 for o in observations),
            "all_sharp": all(o["glyph"] == "sharp" for o in observations),
            "items": observations,
        },
        "counterfactual_temp_copies_only": {
            "description": "Change one directly referenced note alter from 1 to 0 in a temp JSON; originals remain hash-identical.",
            "repeat_harness_stdout_identical": repeat_mutated,
            "total_observations_mutated": len(caught),
            "caught_by_exactly_one_matching_rule_violation": sum(
                c["matching_observation_target_violation_count"] == 1 for c in caught
            ),
            "results": caught,
        },
        "limits": [
            "The 4 p001 systems / 5 observations are previously seen research fixtures; this is execution evidence, not a new blind score.",
            "The counterfactuals are temp-copy test mutations, not recognized results and not written to evidence/LineResult outputs.",
            "The rule proves pointwise field consistency only; it does not prove detector correctness, K1-K6 or product readiness.",
            "Existing 14 R-04 results on unmodified outputs remain synthetic one-measure scope artifacts; the new rule does not suppress them.",
        ],
    }
    text = json.dumps(report, ensure_ascii=False, indent=2) + "\n"
    args.out.write_text(text, encoding="utf-8")
    print(text)


if __name__ == "__main__":
    main()
