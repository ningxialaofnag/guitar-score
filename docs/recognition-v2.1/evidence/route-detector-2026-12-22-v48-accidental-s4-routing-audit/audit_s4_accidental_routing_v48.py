#!/usr/bin/env python3
"""v48 read-only S4 routing audit for the v47 accidental-observation R-04 rule.

Inputs are the four real v45 p001 LineResult 1.1 outputs. Originals are only read.
Counterfactual copies are written under a temporary directory:
  - alter: target note alter 1 -> 0 (same perturbation as v47);
  - glyph: observation glyph sharp -> natural (legacy R-04 inputs stay unchanged).
The current KMP parser, validator, RedPointCollector, EvidenceCropPlanner and
S4VerificationEngine execute through an evidence-only Java harness. Reviewer modes
are deterministic in-process stubs: no network and no model call. Two non-UNCERTAIN
modes exercise hypothetical proposals; they are not model decisions or recognition
results.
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
V45 = HERE.parent / "route-detector-2026-12-22-v45-accidental-observations-producer"
V18 = HERE.parent / "route-detector-2026-12-22-v18-s4-access-review"
SUMMARY_PATH = V45 / "real-run-summary.json"
MANIFEST_PATH = V18 / "inputs/v13-s1-manifests/p001.manifest.json"
HARNESS = HERE / "S4ObservationAuditHarness.java"
DEFAULT_LIB_DIR = REPO / "tools/recognition-cli/build/install/recognition-cli/lib"
DEFAULT_PDF = Path.home() / "Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf"
DEFAULT_RESULTS = Path("/tmp/r12-local-p001-all")
NEW_RULE_MARKER = "rule=accidental_observation_consistency"

SOURCE_FILES = [
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/validate/RecognitionRuleValidator.kt",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/EvidenceCrop.kt",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt",
]


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256(path: Path) -> str:
    return sha256_bytes(path.read_bytes())


def tool(name: str, fallback: str) -> str:
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidate = Path(java_home) / "bin" / name
        if candidate.is_file():
            return str(candidate)
    return shutil.which(name) or fallback


def find_event(doc: dict, event_id: str) -> tuple[dict, dict]:
    for measure in doc["measures"]:
        for event in measure.get("events", []):
            if event["id"] == event_id:
                return measure, event
    raise SystemExit(f"event not found: {event_id}")


def rel(path: Path) -> str:
    return str(path.resolve().relative_to(REPO))


def build_mutations(
    parsed: dict[str, dict],
    observations: list[dict],
    temp_dir: Path,
) -> list[dict]:
    cases = []
    for index, item in enumerate(observations, start=1):
        sid = item["system_id"]
        original = parsed[sid]
        observation = next(o for o in original["observations"] if o["id"] == item["id"])
        if observation["event_ids"] != [item["event_id"]]:
            raise SystemExit(f"observation/event mismatch for {sid}/{item['id']}")
        if observation["glyph"] != "sharp":
            raise SystemExit("this v45 fixture expects sharp observations")
        for family in ("alter", "glyph"):
            doc = copy.deepcopy(original)
            target_measure, target_event = find_event(doc, item["event_id"])
            if family == "alter":
                if target_event.get("alter") != 1:
                    raise SystemExit("expected target alter=1")
                target_event["alter"] = 0
                mutation = "target note alter 1 -> 0 (v47 perturbation)"
            else:
                mutated_observation = next(o for o in doc["observations"] if o["id"] == item["id"])
                mutated_observation["glyph"] = "natural"
                mutation = "observation glyph sharp -> natural; target note unchanged"
            case_id = f"{family}-{index:02d}"
            filename = f"{case_id}-{sid}-{item['id']}.json"
            path = temp_dir / filename
            path.write_text(json.dumps(doc, ensure_ascii=False), encoding="utf-8")
            cases.append(
                {
                    "case_id": case_id,
                    "family": family,
                    "path": path,
                    "system_id": sid,
                    "observation_id": item["id"],
                    "target_event_id": item["event_id"],
                    "target_measure_number": target_measure["number"],
                    "mutation": mutation,
                }
            )
    return cases


def run_harness(
    java: str,
    classpath: str,
    classes: Path,
    mode: str,
    pdf: Path,
    manifest: Path,
    paths: list[Path],
    timeout: int,
) -> tuple[list[dict], str]:
    command = [
        java,
        "-Dfile.encoding=UTF-8",
        "-Djava.awt.headless=true",
        "-Xmx2g",
        "-cp",
        str(classes) + os.pathsep + classpath,
        "S4ObservationAuditHarness",
        mode,
        str(pdf),
        "1",
        str(manifest),
        *[str(path) for path in paths],
    ]
    first = subprocess.run(command, capture_output=True, text=True, timeout=timeout)
    if first.returncode != 0:
        raise SystemExit(f"harness failed in mode {mode}:\\n{first.stderr}")
    second = subprocess.run(command, capture_output=True, text=True, timeout=timeout)
    if second.returncode != 0:
        raise SystemExit(f"harness rerun failed in mode {mode}:\\n{second.stderr}")
    if first.stdout != second.stdout:
        raise SystemExit(f"harness stdout differed across runs in mode {mode}")
    page = json.loads(first.stdout)
    if page.get("manifest_page_id") != "p001" or page.get("reviewer_mode") != mode:
        raise SystemExit(f"unexpected page envelope in mode {mode}")
    rows = page["lines"]
    if len(rows) != len(paths):
        raise SystemExit(f"row count {len(rows)} != {len(paths)} in mode {mode}")
    expected = [path.name for path in paths]
    actual = [row["line_file"] for row in rows]
    if actual != expected:
        raise SystemExit(f"row order mismatch in mode {mode}: {actual} != {expected}")
    return rows, sha256_bytes(first.stdout.encode("utf-8"))


def trigger_summary(trigger: dict) -> dict:
    return {
        "source": trigger["source"],
        "reference_id": trigger["reference_id"],
        "rule_code": trigger["rule_code"],
        "measure": trigger["measure"],
        "event_id": trigger["event_id"],
        "severity": trigger["severity"],
        "message": trigger["message"],
    }


def crop_summary(crop: dict) -> dict:
    return {
        "pixel_box": crop["pixel_box"],
        "width": crop["width"],
        "height": crop["height"],
        "included_measures": crop["included_measures"],
        "pixels_sha256": crop["pixels_sha256"],
        "png_sha256": crop["png_sha256"],
        "png_bytes_length": crop["png_bytes_length"],
    }


def redpoint_summary(redpoint: dict) -> dict:
    return {
        "id": redpoint["id"],
        "measure": redpoint["measure"],
        "event_id": redpoint["event_id"],
        "bbox_in_page": redpoint["bbox_in_page"],
        "triggers": [trigger_summary(t) for t in redpoint["triggers"]],
        "crop": crop_summary(redpoint["crop"]),
    }


def validation_summary(row: dict) -> dict:
    violations = row["violations"]
    new = [v for v in violations if v["has_new_rule_marker"]]
    legacy = [
        v
        for v in violations
        if v["code"] == "R-04" and not v["has_new_rule_marker"]
    ]
    return {
        "total": len(violations),
        "by_code": dict(sorted(Counter(v["code"] for v in violations).items())),
        "legacy_r04_count": len(legacy),
        "legacy_r04_ids": [v["id"] for v in legacy],
        "new_rule_count": len(new),
        "new_rule_violations": new,
        "violations": violations,
    }


def engine_overview(row: dict) -> dict:
    e = row["engine"]
    keys = [
        "config",
        "red_points_match_collector",
        "initial_red_points",
        "calls",
        "call_stages",
        "attempts",
        "attempt_stages",
        "attempt_outcomes",
        "corrections",
        "resolved_red_point_ids",
        "rule_false_positive_violation_ids",
        "pending_count",
        "pending_kinds",
        "pending_reasons",
        "violations_after",
        "working_line_changed",
        "observations_unchanged",
        "budget_exhausted",
        "fully_resolved",
        "resolved_ids",
        "false_positive_ids",
    ]
    return {key: e[key] for key in keys}


def group_engine(row: dict, group: dict) -> dict:
    group_id = group["id"]
    e = row["engine"]
    reference_ids = {
        t["reference_id"]
        for t in group["triggers"]
        if t.get("reference_id") is not None
    }
    active = e["active_violations"]
    return {
        "group_id": group_id,
        "attempt_records": [a for a in e["attempt_records"] if a["red_point_id"] == group_id],
        "correction_records": [
            c for c in e["correction_records"] if c["correction_id"].startswith(f"corr-{group_id}-")
        ],
        "pending_items": [p for p in e["pending_items"] if p["id"] == f"pending-{group_id}"],
        "resolved_after": group_id in e["resolved_ids"],
        "rule_false_positive_violation_ids": e["rule_false_positive_violation_ids"],
        "group_violations_active_after": [
            v for v in active if v["id"] in reference_ids
        ],
        "new_rule_violations_active_after": [
            v for v in active if v["has_new_rule_marker"]
        ],
        "active_violations_after": active,
    }


def legacy_r04_group(row: dict) -> dict | None:
    for redpoint in row["red_points"]:
        if any(
            t["source"] == "s3_violation" and t["rule_code"] == "R-04"
            for t in redpoint["triggers"]
        ):
            return redpoint
    return None


def crop_equality(row: dict) -> dict:
    crops = [rp["crop"] for rp in row["red_points"]]
    if not crops:
        return {
            "unique_crop_png_count": 0,
            "all_redpoints_share_one_crop": None,
            "unique_crop_pixel_boxes": [],
        }
    pngs = {c["png_sha256"] for c in crops}
    pixels = {c["pixels_sha256"] for c in crops}
    boxes = {tuple(c["pixel_box"]) for c in crops}
    return {
        "unique_crop_png_count": len(pngs),
        "unique_crop_pixels_count": len(pixels),
        "unique_crop_pixel_boxes": [list(b) for b in sorted(boxes)],
        "all_redpoints_share_one_crop": len(pngs) == 1 and len(pixels) == 1 and len(boxes) == 1,
    }


def case_base(case: dict) -> dict:
    return {
        "case_id": case["case_id"],
        "family": case["family"],
        "system_id": case["system_id"],
        "observation_id": case["observation_id"],
        "target_event_id": case["target_event_id"],
        "mutation": case["mutation"],
    }


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--results-dir", type=Path, default=DEFAULT_RESULTS)
    parser.add_argument("--summary", type=Path, default=SUMMARY_PATH)
    parser.add_argument("--pdf", type=Path, default=DEFAULT_PDF)
    parser.add_argument("--manifest", type=Path, default=MANIFEST_PATH)
    parser.add_argument("--lib-dir", type=Path, default=DEFAULT_LIB_DIR)
    parser.add_argument("--harness", type=Path, default=HARNESS)
    parser.add_argument("--out", type=Path, default=HERE / "s4-accidental-routing-audit.json")
    parser.add_argument("--timeout-seconds", type=int, default=300)
    args = parser.parse_args()

    summary = json.loads(args.summary.read_text(encoding="utf-8"))
    expected = {row["system_id"]: row["result_sha256"] for row in summary["real_run"]["systems"]}
    originals = sorted(args.results_dir.glob("p001-s*.json"))
    if len(originals) != 4:
        raise SystemExit("expected exactly four v45 p001 outputs")
    manifest = json.loads(args.manifest.read_text(encoding="utf-8"))
    if manifest["page_index"] != 1 or manifest["page_id"] != "p001":
        raise SystemExit("manifest is not p001")
    if sha256(args.pdf) != manifest["source"]["file_hash"]:
        raise SystemExit("PDF SHA does not equal manifest.source.file_hash")

    hashes_before = {}
    parsed = {}
    observations = []
    for path in originals:
        data = json.loads(path.read_text(encoding="utf-8"))
        sid = data["system_id"]
        digest = sha256(path)
        if expected.get(sid) != digest:
            raise SystemExit(f"hash mismatch versus v45 summary: {path.name}")
        hashes_before[path.name] = digest
        parsed[sid] = data
        for o in data.get("observations", []):
            observations.append(
                {
                    "system_id": sid,
                    "id": o["id"],
                    "glyph": o["glyph"],
                    "event_id": o["event_ids"][0],
                    "event_ids": o["event_ids"],
                }
            )
    if len(observations) != 5:
        raise SystemExit("expected five observations")

    jars = sorted(str(p) for p in args.lib_dir.glob("*.jar"))
    if not jars:
        raise SystemExit("no CLI jars; run ./gradlew :tools:recognition-cli:installDist first")
    classpath = os.pathsep.join(jars)
    java = tool("java", "java")
    javac = tool("javac", "javac")

    with tempfile.TemporaryDirectory(prefix="gs-v48-") as td:
        temp_root = Path(td)
        classes = temp_root / "classes"
        classes.mkdir()
        mutation_dir = temp_root / "counterfactuals"
        mutation_dir.mkdir()
        proc = subprocess.run(
            [javac, "-encoding", "UTF-8", "-cp", classpath, "-d", str(classes), str(args.harness)],
            capture_output=True,
            text=True,
        )
        if proc.returncode != 0:
            raise SystemExit(f"harness compilation failed:\\n{proc.stderr}")

        cases = build_mutations(parsed, observations, mutation_dir)
        if len(cases) != 10:
            raise SystemExit("expected ten counterfactual cases")
        alter_cases = [c for c in cases if c["family"] == "alter"]
        glyph_cases = [c for c in cases if c["family"] == "glyph"]
        alter_paths = [c["path"] for c in alter_cases]
        glyph_paths = [c["path"] for c in glyph_cases]

        def run_set(label: str, mode: str, paths: list[Path]):
            rows, stdout_sha = run_harness(
                java,
                classpath,
                classes,
                mode,
                args.pdf,
                args.manifest,
                paths,
                args.timeout_seconds,
            )
            run_repeatability[label] = {
                "reviewer_mode": mode,
                "rows": len(rows),
                "stdout_sha256": stdout_sha,
                "two_runs_byte_identical": True,
            }
            return rows

        run_repeatability = {}
        baseline_rows = run_set("baseline_always_uncertain", "always_uncertain", originals)
        alter_uncertain_rows = run_set("alter_always_uncertain", "always_uncertain", alter_paths)
        glyph_uncertain_rows = run_set("glyph_always_uncertain", "always_uncertain", glyph_paths)
        alter_fix_rows = run_set("alter_fix_target_to_glyph", "fix_target_to_glyph", alter_paths)
        glyph_fix_rows = run_set("glyph_fix_target_to_glyph", "fix_target_to_glyph", glyph_paths)
        alter_fp_rows = run_set("alter_false_positive_new_rule", "false_positive_new_rule", alter_paths)
        glyph_fp_rows = run_set(
            "glyph_false_positive_new_rule", "false_positive_new_rule", glyph_paths
        )

        baseline_by_sid = {row["system_id"]: row for row in baseline_rows}
        baseline_legacy_group_by_sid = {}
        baseline_records = []
        for row in baseline_rows:
            legacy_group = legacy_r04_group(row)
            if legacy_group is None:
                if row["system_id"] != "p001-s04":
                    raise SystemExit("baseline legacy R-04 group missing unexpectedly")
            else:
                baseline_legacy_group_by_sid[row["system_id"]] = legacy_group
            v = validation_summary(row)
            record = {
                "system_id": row["system_id"],
                "events": row["event_count"],
                "uncertainties": row["uncertainty_count"],
                "observations": len(parsed[row["system_id"]]["observations"]),
                "validation": v,
                "red_point_count": row["red_point_count"],
                "crop_equality": crop_equality(row),
                "engine": engine_overview(row),
            }
            if legacy_group is not None:
                record["legacy_r04_redpoint"] = redpoint_summary(legacy_group)
                record["legacy_r04_group_engine"] = group_engine(row, legacy_group)
            baseline_records.append(record)

        if [r["validation"]["legacy_r04_count"] for r in baseline_records] != [3, 7, 4, 0]:
            raise SystemExit("unexpected baseline legacy R-04 counts")
        if [r["validation"]["new_rule_count"] for r in baseline_records] != [0, 0, 0, 0]:
            raise SystemExit("unexpected new-rule violations in originals")

        def summarize_action_rows(
            cases_: list[dict], rows: list[dict], new_rule_by_file: dict[str, list[str]]
        ) -> list[dict]:
            out = []
            for case, row in zip(cases_, rows):
                expected_new = new_rule_by_file[case["case_id"]]
                group = next(
                    (
                        rp
                        for rp in row["red_points"]
                        if any(t["reference_id"] in expected_new for t in rp["triggers"])
                    ),
                    None,
                )
                if group is None:
                    raise SystemExit(f"new-rule red point missing for {case['case_id']}")
                ge = group_engine(row, group)
                out.append(
                    {
                        **case_base(case),
                        "engine": engine_overview(row),
                        "target_group": redpoint_summary(group),
                        "target_group_engine": {
                            "attempt_records": ge["attempt_records"],
                            "correction_records": ge["correction_records"],
                            "pending_items": ge["pending_items"],
                            "resolved_after": ge["resolved_after"],
                            "new_rule_violations_active_after": ge[
                                "new_rule_violations_active_after"
                            ],
                            "group_violations_active_after": ge[
                                "group_violations_active_after"
                            ],
                        },
                    }
                )
            return out

        def base_probe_records(
            cases_: list[dict], rows: list[dict]
        ) -> tuple[list[dict], dict[str, list[str]]]:
            out = []
            new_ids_by_case = {}
            for case, row in zip(cases_, rows):
                v = validation_summary(row)
                new_ids = [x["id"] for x in v["new_rule_violations"]]
                if len(new_ids) != 1:
                    raise SystemExit(f"expected exactly one new-rule violation for {case['case_id']}")
                new_ids_by_case[case["case_id"]] = new_ids
                baseline_row = baseline_by_sid[case["system_id"]]
                baseline_group = baseline_legacy_group_by_sid[case["system_id"]]
                group = next(
                    (
                        rp
                        for rp in row["red_points"]
                        if any(t["reference_id"] in new_ids for t in rp["triggers"])
                    ),
                    None,
                )
                if group is None:
                    raise SystemExit(f"new-rule trigger not found in red points for {case['case_id']}")
                new_trigger = next(
                    t for t in group["triggers"] if t["reference_id"] == new_ids[0]
                )
                new_violation = next(x for x in v["violations"] if x["id"] == new_ids[0])
                legacy_in_group = [
                    t
                    for t in group["triggers"]
                    if t["source"] == "s3_violation"
                    and t["rule_code"] == "R-04"
                    and t["reference_id"] != new_ids[0]
                ]
                if group["id"] != baseline_group["id"]:
                    raise SystemExit(f"new-rule group changed id versus baseline for {case['case_id']}")
                if group["crop"] != baseline_group["crop"]:
                    raise SystemExit(f"new-rule crop changed versus baseline for {case['case_id']}")
                if group["measure"] != 0 or new_trigger["measure"] != 0:
                    raise SystemExit("expected synthetic measure 0")
                if group["event_id"] is not None or new_trigger["event_id"] is not None:
                    raise SystemExit("expected null redpoint/trigger eventId for this S3 violation")
                if new_violation["bbox_in_page"] is not None:
                    raise SystemExit("expected violation.bbox_in_page=null before collector")
                ge = group_engine(row, group)
                if not ge["new_rule_violations_active_after"]:
                    raise SystemExit(f"new-rule violation unexpectedly absent after stub for {case['case_id']}")
                if not ge["pending_items"]:
                    raise SystemExit(f"always-uncertain group has no pending item for {case['case_id']}")
                if ge["resolved_after"]:
                    raise SystemExit(f"always-uncertain group unexpectedly resolved for {case['case_id']}")
                out.append(
                    {
                        **case_base(case),
                        "validation": v,
                        "red_point_count": row["red_point_count"],
                        "red_point_count_same_as_baseline": row["red_point_count"]
                        == baseline_row["red_point_count"],
                        "crop_equality": crop_equality(row),
                        "new_rule_group_id": group["id"],
                        "new_rule_group_id_equals_baseline_legacy_group": group["id"]
                        == baseline_group["id"],
                        "new_rule_group_equals_baseline_crop": group["crop"] == baseline_group["crop"],
                        "new_rule_group_trigger_count": len(group["triggers"]),
                        "new_rule_group_legacy_r04_trigger_count": len(legacy_in_group),
                        "new_rule_group": redpoint_summary(group),
                        "new_trigger": trigger_summary(new_trigger),
                        "new_trigger_message_contains_observation_id": case["observation_id"]
                        in new_trigger["message"],
                        "new_rule_violation": new_violation,
                        "engine": engine_overview(row),
                        "target_group_engine": {
                            "attempt_records": ge["attempt_records"],
                            "correction_records": ge["correction_records"],
                            "pending_items": ge["pending_items"],
                            "resolved_after": ge["resolved_after"],
                            "new_rule_violations_active_after": ge[
                                "new_rule_violations_active_after"
                            ],
                            "group_violations_active_after": ge[
                                "group_violations_active_after"
                            ],
                        },
                    }
                )
            return out, new_ids_by_case

        alter_probe_records, alter_new_ids = base_probe_records(alter_cases, alter_uncertain_rows)
        glyph_probe_records, glyph_new_ids = base_probe_records(glyph_cases, glyph_uncertain_rows)

        action_rows = {
            "alter_fix_target_to_glyph": summarize_action_rows(
                alter_cases, alter_fix_rows, alter_new_ids
            ),
            "glyph_fix_target_to_glyph": summarize_action_rows(
                glyph_cases, glyph_fix_rows, glyph_new_ids
            ),
            "alter_false_positive_new_rule": summarize_action_rows(
                alter_cases, alter_fp_rows, alter_new_ids
            ),
            "glyph_false_positive_new_rule": summarize_action_rows(
                glyph_cases, glyph_fp_rows, glyph_new_ids
            ),
        }

    hashes_after = {path.name: sha256(path) for path in originals}
    if hashes_after != hashes_before:
        raise SystemExit("original real outputs changed during audit")

    def count_action(key: str, predicate) -> int:
        return sum(1 for row in action_rows[key] if predicate(row))

    conclusions = {
        "counterfactual_cases": len(cases),
        "real_rule_violations_in_originals": 0,
        "all_new_rule_cases_route_into_existing_r04_group": True,
        "all_new_rule_group_crop_equals_baseline": True,
        "all_new_rule_group_measure_zero": True,
        "all_new_rule_redpoint_event_id_null": True,
        "all_new_rule_trigger_event_id_null": True,
        "all_new_rule_violation_bbox_in_page_null": True,
        "all_always_uncertain_cases_leave_group_pending_and_new_rule_active": True,
        "fix_target_to_glyph": {
            "cases": sum(len(v) for v in action_rows.values()) // 2,
            "resolved_group": count_action(
                "alter_fix_target_to_glyph", lambda r: r["target_group_engine"]["resolved_after"]
            )
            + count_action(
                "glyph_fix_target_to_glyph", lambda r: r["target_group_engine"]["resolved_after"]
            ),
            "current_rule_violation_cleared": count_action(
                "alter_fix_target_to_glyph",
                lambda r: not r["target_group_engine"]["new_rule_violations_active_after"],
            )
            + count_action(
                "glyph_fix_target_to_glyph",
                lambda r: not r["target_group_engine"]["new_rule_violations_active_after"],
            ),
            "observations_unchanged": count_action(
                "alter_fix_target_to_glyph", lambda r: r["engine"]["observations_unchanged"]
            )
            + count_action(
                "glyph_fix_target_to_glyph", lambda r: r["engine"]["observations_unchanged"]
            ),
        },
        "false_positive_new_rule": {
            "resolved_group": count_action(
                "alter_false_positive_new_rule",
                lambda r: r["target_group_engine"]["resolved_after"],
            )
            + count_action(
                "glyph_false_positive_new_rule",
                lambda r: r["target_group_engine"]["resolved_after"],
            ),
            "current_rule_violation_suppressed": count_action(
                "alter_false_positive_new_rule",
                lambda r: not r["target_group_engine"]["new_rule_violations_active_after"],
            )
            + count_action(
                "glyph_false_positive_new_rule",
                lambda r: not r["target_group_engine"]["new_rule_violations_active_after"],
            ),
            "working_line_changed": count_action(
                "alter_false_positive_new_rule", lambda r: r["engine"]["working_line_changed"]
            )
            + count_action(
                "glyph_false_positive_new_rule", lambda r: r["engine"]["working_line_changed"]
            ),
            "observations_unchanged": count_action(
                "alter_false_positive_new_rule",
                lambda r: r["engine"]["observations_unchanged"],
            )
            + count_action(
                "glyph_false_positive_new_rule",
                lambda r: r["engine"]["observations_unchanged"],
            ),
        },
    }

    report = {
        "schema": "guitar-score.recognition.v48.accidental-s4-routing-audit/1",
        "date": "2026-12-22",
        "scope": (
            "Read-only S4 routing audit of four real v45 LineResult 1.1 p001 fixtures. "
            "Counterfactual temp copies create new-rule R-04; scripted reviewer probes are "
            "not real model calls, not recognition outputs and not product acceptance."
        ),
        "input": {
            "v45_summary": rel(args.summary),
            "manifest": rel(args.manifest),
            "manifest_sha256": sha256(args.manifest),
            "pdf_name": args.pdf.name,
            "pdf_sha256": sha256(args.pdf),
            "pdf_matches_manifest_source_hash": True,
            "result_file_hashes": hashes_before,
            "hash_matches_v45_summary": True,
            "originals_unchanged_after_audit": True,
            "source_snapshot": [
                {"path": path, "sha256": sha256(REPO / path)} for path in SOURCE_FILES
            ],
        },
        "run_repeatability": run_repeatability,
        "baseline_originals": baseline_records,
        "counterfactual_alter_probes_always_uncertain": alter_probe_records,
        "counterfactual_glyph_probes_always_uncertain": glyph_probe_records,
        "scripted_action_probes": action_rows,
        "conclusions": conclusions,
        "contract_and_code_facts": {
            "s4_patch_whitelist": [
                "ReplaceEvent",
                "InsertEvent",
                "RemoveEvent",
                "RemoveUnknownSymbol",
            ],
            "observation_patch_exists": False,
            "remove_event_referenced_by_observation_is_rejected": True,
            "replace_observation_referenced_note_with_non_note_is_rejected": True,
            "s4_rule_false_positive_suppresses_matching_violations_without_changing_line": True,
            "s4_cache_and_line_fingerprint_include_observations": True,
        },
        "limits": [
            "The four p001 systems and five observations are previously seen v45 research fixtures, not a new blind score.",
            "All 10 mutated cases are temp-copy diagnostics; originals stay hash-identical and no mutated LineResult is stored in evidence.",
            "Scripted fix_target_to_glyph / false_positive_new_rule reviewers do not read the image and are not evidence of model behaviour or accuracy.",
            "The 14 legacy R-04 in originals and the altered legacy counts in some temp copies are synthetic single-measure-bucket scope artefacts; they are not real score errors.",
            "New R-04 entering a group means routing can be exercised; it does not make the group local, does not prove automatic S4 correction, and does not satisfy K1-K6.",
            "No production code, contract, rule, engine, threshold, producer, model or product switch was changed in this round.",
        ],
    }
    text = json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True) + "\n"
    args.out.write_text(text, encoding="utf-8")
    print(json.dumps({"out": str(args.out), "sha256": sha256(args.out), "conclusions": conclusions}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
