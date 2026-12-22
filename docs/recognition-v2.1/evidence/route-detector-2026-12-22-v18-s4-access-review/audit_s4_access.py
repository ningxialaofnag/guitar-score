#!/usr/bin/env python3
"""Read-only audit of the existing S4 path over local-detector LineResults.

Only the 68 results that have both a frozen LineResult and an S1 PageManifest
are executable through DataRedPointCollector / EvidenceCropPlanner /
S4VerificationEngine.  The 35 v12 Sor bridge results have no PageManifest or
original full-page raster and are reported as blocked, not reconstructed.

The shipped KMP classes are called through an evidence-only Java harness.  Its
only reviewer is a deterministic in-process stub that returns UNCERTAIN; it
never calls a model or the network.  No product source, contract, rule,
engine, threshold, model, or switch is changed.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import statistics
import subprocess
import tempfile
from collections import Counter
from pathlib import Path


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EVIDENCE = REPO / "docs/recognition-v2.1/evidence"
V13 = EVIDENCE / "route-detector-2026-12-22-v13-s1-adapter/artifacts/line-results"
V15 = EVIDENCE / "route-detector-2026-12-22-v15-host-unseen-review/artifacts"


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for block in iter(lambda: f.read(1024 * 1024), b""):
            h.update(block)
    return h.hexdigest()


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def rel_to_here(path: Path) -> str:
    return os.path.relpath(path.resolve(), HERE.resolve())


def sorted_counter(counter: Counter) -> dict:
    return {str(k): counter[k] for k in sorted(counter, key=str)}


def median(values):
    return round(float(statistics.median(values)), 6) if values else None


def tool(env_name: str, fallback: str) -> str:
    home = os.environ.get("JAVA_HOME")
    if home:
        candidate = Path(home) / "bin" / env_name
        if candidate.is_file():
            return str(candidate)
    return shutil.which(env_name) or fallback


def pdf_spec(name: str, path: Path, manifest_paths: list[Path], pages: list[int]):
    if not path.is_file():
        raise SystemExit(f"missing PDF for {name}: {path}")
    actual = sha256(path)
    expected_file_hashes = set()
    for manifest_path in manifest_paths:
        expected_file_hashes.add(load(manifest_path)["source"]["file_hash"])
    if len(expected_file_hashes) != 1 or actual not in expected_file_hashes:
        raise SystemExit(
            f"{name}: PDF SHA {actual} does not equal manifest source hashes "
            f"{sorted(expected_file_hashes)}"
        )
    return {
        "dataset": name,
        "pdf_path": path,
        "record": {
            "pdf_name": path.name,
            "pdf_sha256": actual,
            "page_indices": pages,
        },
    }


def build_jobs(args):
    jobs = []
    spec_records = {}

    # v13: 15 pages / 63 frozen LineResults, one manifest per page.
    v13_manifests = sorted((HERE / "inputs/v13-s1-manifests").glob("p*.manifest.json"))
    if len(v13_manifests) != 15:
        raise SystemExit(f"expected 15 v13 manifests, got {len(v13_manifests)}")
    v13_pages = list(range(len(v13_manifests)))
    spec = pdf_spec("v13-s1-adapter", args.ural_pdf, v13_manifests, v13_pages)
    spec_records["v13-s1-adapter"] = spec["record"]
    for index, manifest_path in enumerate(v13_manifests):
        manifest = load(manifest_path)
        if manifest["page_index"] != index:
            raise SystemExit(f"v13 manifest page_index mismatch: {manifest_path}")
        expected = {s["system_id"] for s in manifest["systems"]}
        paths = sorted(V13.glob(f"p{index:03d}-s*.json"))
        if {p.stem for p in paths} != expected:
            raise SystemExit(
                f"v13 p{index:03d}: line files {[p.stem for p in paths]} != manifest {sorted(expected)}"
            )
        jobs.append(
            {
                "dataset": "v13-s1-adapter",
                "pdf": args.ural_pdf,
                "page_index": index,
                "manifest_path": manifest_path,
                "line_paths": paths,
            }
        )

    # v15 Leyenda page 1: S1 manifest has 5 systems; s01 failed inference and
    # has no strict LineResult, so only the four successful systems execute.
    leyenda_manifest = HERE / "inputs/leyenda-p000.manifest.json"
    leyenda = load(leyenda_manifest)
    if leyenda["page_index"] != 0 or leyenda["page_id"] != "p000":
        raise SystemExit("leyenda manifest is not p000")
    spec_records["v15-leyenda-p1"] = pdf_spec(
        "v15-leyenda-p1", args.leyenda_pdf, [leyenda_manifest], [0]
    )["record"]
    leyenda_lines = [V15 / f"leyenda-p1/per-system/p000-s0{i}.json" for i in range(2, 6)]
    for p in leyenda_lines:
        if not p.is_file():
            raise SystemExit(f"missing Leyenda line result: {p}")
    jobs.append(
        {
            "dataset": "v15-leyenda-p1",
            "pdf": args.leyenda_pdf,
            "page_index": 0,
            "manifest_path": leyenda_manifest,
            "line_paths": leyenda_lines,
        }
    )

    # v15 real scan page 4: only one system survived and has a strict result.
    scan_manifest = HERE / "inputs/scan72-p003.manifest.json"
    scan = load(scan_manifest)
    if scan["page_index"] != 3 or scan["page_id"] != "p003":
        raise SystemExit("scan72 manifest is not p003")
    spec_records["v15-scan72-p4"] = pdf_spec(
        "v15-scan72-p4", args.scan72_pdf, [scan_manifest], [3]
    )["record"]
    scan_line = V15 / "scan72-p4/p003-s01.json"
    if not scan_line.is_file():
        raise SystemExit(f"missing scan72 line result: {scan_line}")
    jobs.append(
        {
            "dataset": "v15-scan72-p4",
            "pdf": args.scan72_pdf,
            "page_index": 3,
            "manifest_path": scan_manifest,
            "line_paths": [scan_line],
        }
    )
    return jobs, spec_records


def blocked_v12():
    directory = EVIDENCE / "route-detector-2026-12-22-v12/bridge/line-results"
    paths = sorted(directory.glob("*.json"))
    if not paths:
        raise SystemExit(f"missing v12 bridge results: {directory}")
    events = uncertainties = 0
    for path in paths:
        j = load(path)
        events += sum(len(m["events"]) for m in j["measures"])
        uncertainties += len(j["uncertainties"])
    if not (len(paths) == 35 and events == 1108 and uncertainties == 79):
        raise SystemExit(
            f"unexpected v12 bridge counts: lines={len(paths)}, events={events}, uncertainties={uncertainties}"
        )
    return {
        "status": "not_executable_with_existing_S4_entrypoints",
        "systems": len(paths),
        "events": events,
        "uncertainties": uncertainties,
        "reason": (
            "v12 bridge has 35 frozen LineResult files but no S1 PageManifest "
            "(page dimensions, system crop SHA, transform) and no manifest-bound "
            "full-page original raster. RedPointCollector/EvidenceCropPlanner/"
            "S4VerificationEngine require PageManifest and the whole GrayPage. "
            "This audit does not invent a manifest or crop; these 35 are blocked."
        ),
    }


def compile_harness(javac, lib_dir: Path, classes: Path, harness: Path):
    jars = sorted(str(p) for p in lib_dir.glob("*.jar"))
    if not jars:
        raise SystemExit(
            f"no jars in {lib_dir}; build with ./gradlew :tools:recognition-cli:installDist first"
        )
    classpath = os.pathsep.join(jars)
    proc = subprocess.run(
        [javac, "-encoding", "UTF-8", "-cp", classpath, "-d", str(classes), str(harness)],
        capture_output=True,
        text=True,
    )
    if proc.returncode != 0:
        raise SystemExit(f"harness compilation failed:\n{proc.stderr}")
    return classpath


def run_all(java, classpath, classes, jobs):
    all_rows = []
    per_job = []
    for job in jobs:
        command = [
            java,
            "-Dfile.encoding=UTF-8",
            "-Djava.awt.headless=true",
            "-Xmx2g",
            "-cp",
            str(classes) + os.pathsep + classpath,
            "S4AccessAuditHarness",
            str(job["pdf"]),
            str(job["page_index"]),
            str(job["manifest_path"]),
            *[str(p) for p in job["line_paths"]],
        ]
        first_proc = subprocess.run(command, capture_output=True, text=True, timeout=300)
        if first_proc.returncode != 0:
            raise SystemExit(
                f"harness failed for {job['manifest_path'].name} "
                f"(exit {first_proc.returncode}):\n{first_proc.stderr}"
            )
        second_proc = subprocess.run(command, capture_output=True, text=True, timeout=300)
        if second_proc.returncode != 0:
            raise SystemExit(
                f"harness rerun failed for {job['manifest_path'].name}: {second_proc.stderr}"
            )
        if first_proc.stdout != second_proc.stdout:
            raise SystemExit(f"non-deterministic harness stdout for {job['manifest_path'].name}")
        page = json.loads(first_proc.stdout)
        if len(page["lines"]) != len(job["line_paths"]):
            raise SystemExit(f"line count mismatch for {job['manifest_path'].name}")
        for row, line_path in zip(page["lines"], job["line_paths"]):
            row["line_file"] = rel_to_here(line_path)
            row["line_sha256"] = sha256(line_path)
            all_rows.append(row)
        per_job.append(
            {
                "dataset": job["dataset"],
                "manifest_file": rel_to_here(job["manifest_path"]),
                "manifest_sha256": sha256(job["manifest_path"]),
                "line_files": [
                    {"file": rel_to_here(p), "sha256": sha256(p)} for p in job["line_paths"]
                ],
                "page": {
                    k: page[k]
                    for k in (
                        "manifest_page_index",
                        "manifest_page_id",
                        "manifest_preprocess_version",
                        "manifest_render_dpi",
                        "manifest_source",
                        "manifest_systems",
                        "rendered_page",
                    )
                },
                "audited_lines": len(page["lines"]),
                "deterministic_stdout_sha256": hashlib.sha256(first_proc.stdout.encode()).hexdigest(),
            }
        )
    return all_rows, per_job


def summarize(rows, per_job, specs):
    dataset_of = {}
    manifest_of = {}
    for job in per_job:
        for f in job["line_files"]:
            dataset_of[f["file"]] = job["dataset"]
        m = load(HERE / job["manifest_file"])
        for system in m["systems"]:
            manifest_of[f"{job['dataset']}:{system['system_id']}"] = system

    by_dataset = {}
    call_stages = Counter()
    attempt_stages = Counter()
    attempt_outcomes = Counter()
    pending_kinds = Counter()
    pending_reasons = Counter()
    violations_by_code = Counter()
    triggers_by_source = Counter()
    triggers_by_rule = Counter()
    combos = Counter()
    crop_widths = []
    crop_heights = []
    width_ratio = []
    height_ratio = []
    all_png_sha = set()
    all_png_bytes = 0
    distinct_png_bytes_per_line = 0
    lines_with_rp = 0
    lines_with_rp_single_png = 0
    lines_with_rp_multi_png = 0
    included_measure_sets = Counter()
    call_count_hist = Counter()
    zero_red_clean = True
    all_red_points_match = True
    all_working_lines_unchanged = True
    all_zero_red_resolved = True
    all_corrections_zero = True
    all_attempts_unresolved = True

    for row in rows:
        dataset = dataset_of[row["line_file"]]
        b = by_dataset.setdefault(
            dataset,
            {
                "systems": 0,
                "events": 0,
                "uncertainties": 0,
                "violations": 0,
                "systems_with_violations": 0,
                "red_points": 0,
                "systems_with_red_points": 0,
                "systems_zero_red_points": 0,
                "engine_calls": 0,
                "systems_budget_exhausted": 0,
                "pending": 0,
                "crop_distinct_png_sum": 0,
            },
        )
        e = row["engine_stub"]
        b["systems"] += 1
        b["events"] += row["event_count"]
        b["uncertainties"] += row["uncertainty_count"]
        b["violations"] += len(row["violations"])
        b["systems_with_violations"] += bool(row["violations"])
        b["red_points"] += row["red_point_count"]
        b["systems_with_red_points"] += row["red_point_count"] > 0
        b["systems_zero_red_points"] += row["red_point_count"] == 0
        b["engine_calls"] += e["calls"]
        b["systems_budget_exhausted"] += e["budget_exhausted"]
        b["pending"] += e["pending_count"]
        b["crop_distinct_png_sum"] += row["crop_distinct_png"]

        for v in row["violations"]:
            violations_by_code[v["code"]] += 1
        for rp in row["red_points"]:
            src = sorted(t["source"] for t in rp["triggers"])
            combos["+".join(src)] += 1
            for t in rp["triggers"]:
                triggers_by_source[t["source"]] += 1
                if t["source"] == "s3_violation":
                    triggers_by_rule[t["rule_code"]] += 1
            included_measure_sets[",".join(map(str, rp["crop"]["included_measures"]))] += 1
            crop_widths.append(rp["crop"]["width"])
            crop_heights.append(rp["crop"]["height"])
            system = manifest_of[f"{dataset}:{row['system_id']}"]
            sw = system["bbox_in_page"][2] - system["bbox_in_page"][0]
            sh = system["bbox_in_page"][3] - system["bbox_in_page"][1]
            width_ratio.append(rp["crop"]["width"] / sw)
            height_ratio.append(rp["crop"]["height"] / sh)
            all_png_sha.add(rp["crop"]["png_sha256"])
            all_png_bytes += rp["crop"]["png_bytes_length"]
        distinct_png_bytes_per_line += sum(
            {
                rp["crop"]["png_sha256"]: rp["crop"]["png_bytes_length"]
                for rp in row["red_points"]
            }.values()
        )
        if e["calls"]:
            call_stages.update(e["call_stages"])
            attempt_stages.update(e["attempt_stages"])
            attempt_outcomes.update(e["attempt_outcomes"])
            pending_kinds.update(e["pending_kinds"])
            pending_reasons.update(e["pending_reasons"])
            call_count_hist[str(e["calls"])] += 1
        if row["red_point_count"] == 0:
            zero_red_clean &= (
                e["calls"] == 0
                and e["pending_count"] == 0
                and not e["budget_exhausted"]
            )
            all_zero_red_resolved &= e["fully_resolved"]
        else:
            lines_with_rp += 1
            if row["crop_distinct_png"] == 1:
                lines_with_rp_single_png += 1
            else:
                lines_with_rp_multi_png += 1
        all_red_points_match &= e["red_points_match_collector"]
        all_working_lines_unchanged &= not e["working_line_changed"]
        all_corrections_zero &= e["corrections"] == 0 and e["resolved_red_point_ids"] == 0
        all_attempts_unresolved &= set(e["attempt_outcomes"]) <= {"unresolved"}

    total_events = sum(r["event_count"] for r in rows)
    total_unc = sum(r["uncertainty_count"] for r in rows)
    total_rp = sum(r["red_point_count"] for r in rows)
    total_calls = sum(r["engine_stub"]["calls"] for r in rows)
    total_distinct_per_line = sum(r["crop_distinct_png"] for r in rows)
    total_pending = sum(r["engine_stub"]["pending_count"] for r in rows)
    total_violations = sum(len(r["violations"]) for r in rows)

    assert total_events == 4448 - 1108 == 3340
    assert total_unc == 167 - 79 == 88
    assert all_red_points_match and all_working_lines_unchanged and all_corrections_zero
    assert zero_red_clean
    assert all_attempts_unresolved
    assert len(by_dataset) == 3
    assert total_pending == total_rp, (total_pending, total_rp)

    crop_stats = {
        "redpoint_crops_evaluated": total_rp,
        "distinct_png_per_line_sum": total_distinct_per_line,
        "redpoint_to_distinct_crop_ratio": round(total_rp / total_distinct_per_line, 6)
        if total_distinct_per_line
        else None,
        "lines_with_redpoints": lines_with_rp,
        "lines_where_all_redpoints_share_one_png": lines_with_rp_single_png,
        "lines_with_more_than_one_distinct_png": lines_with_rp_multi_png,
        "included_measure_sets": sorted_counter(included_measure_sets),
        "crop_width_min_median_max": [min(crop_widths), median(crop_widths), max(crop_widths)]
        if crop_widths
        else [],
        "crop_height_min_median_max": [min(crop_heights), median(crop_heights), max(crop_heights)]
        if crop_heights
        else [],
        "crop_width_over_system_bbox_min_median_max": [
            round(min(width_ratio), 6),
            median(width_ratio),
            round(max(width_ratio), 6),
        ]
        if width_ratio
        else [],
        "crop_height_over_system_bbox_min_median_max": [
            round(min(height_ratio), 6),
            median(height_ratio),
            round(max(height_ratio), 6),
        ]
        if height_ratio
        else [],
        "png_bytes_over_all_redpoint_crop_evaluations": all_png_bytes,
        "distinct_png_bytes_per_line_sum": distinct_png_bytes_per_line,
        "png_byte_redundancy_ratio": round(all_png_bytes / distinct_png_bytes_per_line, 6)
        if distinct_png_bytes_per_line
        else None,
    }

    return {
        "executable": {
            "systems": len(rows),
            "pages": len(per_job),
            "events": total_events,
            "uncertainties": total_unc,
            "violations": total_violations,
            "violations_by_code": sorted_counter(violations_by_code),
            "red_points": total_rp,
            "systems_with_red_points": lines_with_rp,
            "systems_zero_red_points": len(rows) - lines_with_rp,
            "red_points_per_system_min_median_max": [
                min(r["red_point_count"] for r in rows),
                median([r["red_point_count"] for r in rows]),
                max(r["red_point_count"] for r in rows),
            ],
            "triggers_total": sum(triggers_by_source.values()),
            "triggers_by_source": sorted_counter(triggers_by_source),
            "s3_triggers_by_rule": sorted_counter(triggers_by_rule),
            "redpoint_source_combinations": sorted_counter(combos),
            "by_dataset": {
                key: by_dataset[key] for key in sorted(by_dataset)
            },
        },
        "crop_reuse": crop_stats,
        "engine_stub_observation": {
            "reviewer": "always_uncertain_no_network",
            "is_not_a_model_verification_result": True,
            "all_initial_red_points_match_collector": all_red_points_match,
            "all_attempt_outcomes_unresolved": all_attempts_unresolved,
            "all_corrections_zero": all_corrections_zero,
            "all_working_lines_unchanged": all_working_lines_unchanged,
            "zero_red_point_systems_have_zero_calls_and_pending": zero_red_clean,
            "zero_red_point_systems_fully_resolved_flag_true": all_zero_red_resolved,
            "total_calls": total_calls,
            "calls_by_stage": sorted_counter(call_stages),
            "attempts_by_stage": sorted_counter(attempt_stages),
            "attempt_outcomes": sorted_counter(attempt_outcomes),
            "calls_per_red_containing_system_histogram": sorted_counter(call_count_hist),
            "systems_budget_exhausted": sum(e["budget_exhausted"] for e in (r["engine_stub"] for r in rows)),
            "pending_total": total_pending,
            "pending_kinds": sorted_counter(pending_kinds),
            "pending_reasons": sorted_counter(pending_reasons),
            "violations_after": sum(r["engine_stub"]["violations_after"] for r in rows),
        },
        "inputs": {
            "pdfs": specs,
            "manifest_backed_line_results": len(rows),
            "blocked_not_run": {"v12-sor-bridge": blocked_v12()},
            "excluded_v15_failed_system": {
                "system_id": "p000-s01",
                "reason": "v15 inference failed (D-047); no strict LineResult exists",
            },
            "excluded_v14_duplicate_host_output": {
                "systems": 4,
                "reason": "byte-identical to v13 p000-s01..s04; same input, no new system",
            },
        },
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--java", default=tool("java", "java"))
    parser.add_argument("--javac", default=tool("javac", "javac"))
    parser.add_argument(
        "--lib-dir",
        type=Path,
        default=REPO / "tools/recognition-cli/build/install/recognition-cli/lib",
    )
    parser.add_argument("--harness", type=Path, default=HERE / "S4AccessAuditHarness.java")
    parser.add_argument("--output", type=Path, default=HERE / "s4-access-audit.json")
    parser.add_argument(
        "--ural-pdf",
        type=Path,
        default=Path.home() / "Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf",
    )
    parser.add_argument(
        "--leyenda-pdf",
        type=Path,
        default=Path.home() / "Downloads/【精品】《阿斯图利亚传奇》古典吉他谱.pdf",
    )
    parser.add_argument(
        "--scan72-pdf",
        type=Path,
        default=Path.home() / "Downloads/吉他独奏曲合集精编72首第二集沈学朋.pdf",
    )
    args = parser.parse_args()

    jobs, pdf_records = build_jobs(args)
    with tempfile.TemporaryDirectory(prefix="s4-access-audit-") as tmp:
        work = Path(tmp)
        classes = work / "classes"
        classes.mkdir()
        classpath = compile_harness(args.javac, args.lib_dir, classes, args.harness)
        rows, per_job = run_all(args.java, classpath, classes, jobs)

    summary = summarize(rows, per_job, pdf_records)
    document = {
        "schema": "recognition.s4-access-audit/1.0",
        "scope": (
            "read-only access audit; actual shipped KMP parser/validator/collector/"
            "crop planner/S4 engine with deterministic UNCERTAIN stub; no model/network"
        ),
        "summary": summary,
        "input_pages": per_job,
        "line_audits": rows,
    }
    encoded = json.dumps(document, ensure_ascii=False, indent=2, sort_keys=True) + "\n"
    args.output.write_text(encoded, encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, indent=2, sort_keys=True))
    print("audit_sha256=" + hashlib.sha256(encoded.encode()).hexdigest())
    print(f"audit={args.output.resolve()}")


if __name__ == "__main__":
    main()
