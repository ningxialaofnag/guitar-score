#!/usr/bin/env python3
"""Read-only confidence / review-flag audit over the frozen v12 Sor bridge.

Inputs are already committed files under
docs/recognition-v2.1/evidence/route-detector-2026-12-22-v12/.
This script does not run a detector, alter results, or define a new metric.
It only joins the frozen strict score-report rows with the frozen review
reasons in the bridged LineResult files and prints descriptive counts.
"""
import argparse
import hashlib
import json
from collections import Counter, defaultdict
from pathlib import Path


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
V12 = REPO / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v12"


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def pct(n: int, d: int):
    return round(100.0 * n / d, 2) if d else None


def summarize(rows):
    n = len(rows)
    mismatches = [r for r in rows if not r["exact_match"]]
    flagged = [r for r in rows if r["review_reason"] is not None]
    return {
        "candidate_count": n,
        "exact_match_count": n - len(mismatches),
        "mismatch_count": len(mismatches),
        "mismatch_rate_pct": pct(len(mismatches), n),
        "review_flagged_count": len(flagged),
        "review_precision_for_mismatch_pct": pct(
            sum(1 for r in flagged if not r["exact_match"]), len(flagged)
        ),
    }


def policy(rows, predicate):
    flagged = [r for r in rows if predicate(r)]
    mismatches = [r for r in rows if not r["exact_match"]]
    caught = [r for r in flagged if not r["exact_match"]]
    missed = [r for r in mismatches if not predicate(r)]
    false_marks = [r for r in flagged if r["exact_match"]]
    return {
        "flagged_count": len(flagged),
        "mismatch_caught": len(caught),
        "mismatch_missed": len(missed),
        "correct_flagged_count": len(false_marks),
        "mismatch_recall_pct": pct(len(caught), len(mismatches)),
        "flagged_precision_for_mismatch_pct": pct(len(caught), len(flagged)),
    }


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--score-report", type=Path, default=V12 / "bridge/score-report.json")
    ap.add_argument("--line-results-dir", type=Path, default=V12 / "bridge/line-results")
    ap.add_argument("--output", type=Path, default=HERE / "confidence-audit.json")
    args = ap.parse_args()

    score = load(args.score_report)
    summary = score["summary"]
    reason_by_event = {}
    line_result_files = sorted(args.line_results_dir.glob("*.json"))
    for path in line_result_files:
        lr = load(path)
        sid = lr["system_id"]
        if path.stem != sid:
            raise ValueError(f"system id mismatch: {path.name} vs {sid}")
        for u in lr["uncertainties"]:
            if u.get("event_id") is None:
                continue
            key = (sid, u["event_id"])
            if key in reason_by_event:
                raise ValueError(f"multiple review uncertainties for {key}")
            reason_by_event[key] = u["reason"]

    rows = []
    status_counts = Counter()
    for system in score["results"]:
        sid = system["system_id"]
        for d in system["diffs"]:
            key = (sid, d["event_id"])
            reason_full = reason_by_event.get(key)
            # Freeze the link between the strict score row and the bridged
            # uncertainty list; do not accept a review reason that the score
            # report did not mark as an uncertainty for this event.
            uncertainty_ids = d.get("uncertainty_ids") or []
            if reason_full is not None and not uncertainty_ids:
                raise ValueError(f"reason without uncertainty id: {key}")
            if uncertainty_ids and reason_full is None:
                raise ValueError(f"uncertainty without bridged review reason: {key}")
            reason = None
            if reason_full is not None:
                prefix = "v12 review flag: "
                if not reason_full.startswith(prefix):
                    raise ValueError(f"unexpected review reason: {reason_full}")
                reason = reason_full[len(prefix):]
            expected = d.get("expected")
            actual = d.get("actual")
            exact_match = expected is not None and actual == expected
            rows.append({
                "system_id": sid,
                "event_id": d["event_id"],
                "status": d["status"],
                "expected": expected,
                "actual": actual,
                "confidence": float(d["confidence"]),
                "exact_match": exact_match,
                "extra_without_reference": expected is None,
                "review_reason": reason,
                "uncertainty_ids": uncertainty_ids,
            })
            status_counts[d["status"]] += 1

    if len(rows) != summary["candidate_pitched_events"]:
        raise ValueError("candidate count differs from frozen score summary")
    for key in ("matched", "wrong", "uncertain"):
        if status_counts[key] != summary[key]:
            raise ValueError(f"status count differs for {key}")
    if len(line_result_files) != summary["systems_scored"]:
        raise ValueError("line-result file count differs from score summary")

    status_confusion = {}
    for status in ("matched", "wrong", "uncertain"):
        part = [r for r in rows if r["status"] == status]
        status_confusion[status] = {
            "total": len(part),
            "exact_match": sum(1 for r in part if r["exact_match"]),
            "mismatch": sum(1 for r in part if not r["exact_match"]),
            "extra_without_reference": sum(1 for r in part if r["extra_without_reference"]),
            "review_flagged": sum(1 for r in part if r["review_reason"] is not None),
        }

    bins = [
        ("[0.00,0.25)", 0.00, 0.25, False),
        ("[0.25,0.50)", 0.25, 0.50, False),
        ("[0.50,0.60)", 0.50, 0.60, False),
        ("[0.60,0.85)", 0.60, 0.85, False),
        ("[0.85,0.95)", 0.85, 0.95, False),
        ("[0.95,0.99)", 0.95, 0.99, False),
        ("[0.99,1.00]", 0.99, 1.00, True),
    ]
    confidence_bins = []
    for label, lo, hi, hi_inclusive in bins:
        part = [r for r in rows if r["confidence"] >= lo and (
            r["confidence"] <= hi if hi_inclusive else r["confidence"] < hi
        )]
        item = {"bin": label, "lower_inclusive": lo, "upper": hi, "upper_inclusive": hi_inclusive}
        item.update(summarize(part))
        item["mean_confidence"] = (
            round(sum(r["confidence"] for r in part) / len(part), 6) if part else None
        )
        confidence_bins.append(item)

    reason_groups = defaultdict(list)
    for r in rows:
        reason_groups[r["review_reason"] if r["review_reason"] is not None else "(no review)"].append(r)
    reason_rows = []
    for reason, part in sorted(reason_groups.items(), key=lambda kv: (-len(kv[1]), kv[0])):
        item = {"reason": reason}
        item.update(summarize(part))
        reason_rows.append(item)

    mismatches = [r for r in rows if not r["exact_match"]]
    detail_keys = ("system_id", "event_id", "status", "expected", "actual", "confidence", "review_reason")
    output = {
        "schema": "recognition.local-confidence-audit/1.0",
        "scope": (
            "Post-hoc descriptive audit of the already-seen frozen v12 Sor six-page results. "
            "exact_match means expected != null and actual == expected in the frozen strict "
            "PitchLineEvaluator diff. It is a diagnostic label, not a new official accuracy "
            "metric, calibration certificate, independent validation, or K1-K6 result. "
            "No detector/prompt/threshold changed; no new inference run."
        ),
        "inputs": {
            "score_report": str(args.score_report.relative_to(REPO)),
            "score_report_sha256": sha256(args.score_report),
            "line_results_dir": str(args.line_results_dir.relative_to(REPO)),
            "line_result_files": len(line_result_files),
            "line_result_manifest_sha256": hashlib.sha256(
                "\n".join(f"{p.name}:{sha256(p)}" for p in line_result_files).encode("utf-8")
            ).hexdigest(),
        },
        "frozen_score_summary": {
            k: summary[k] for k in (
                "systems_total", "systems_scored", "invalid_results", "reference_notes_total",
                "candidate_pitched_events", "matched", "missing", "extra", "wrong", "uncertain",
                "exact_definite_systems", "complete",
            )
        },
        "diagnostic_population": {
            "candidates": len(rows),
            "aligned_references": sum(1 for r in rows if not r["extra_without_reference"]),
            "extra_without_reference": sum(1 for r in rows if r["extra_without_reference"]),
            "exact_matches": sum(1 for r in rows if r["exact_match"]),
            "mismatches": len(mismatches),
            "review_flagged": sum(1 for r in rows if r["review_reason"] is not None),
        },
        "frozen_status_x_exact_match": status_confusion,
        "confidence_bins": confidence_bins,
        "review_reason_groups": reason_rows,
        "flag_policies": {
            "review_flag_only": policy(rows, lambda r: r["review_reason"] is not None),
            "low_confidence_lt_0_6_only": policy(rows, lambda r: r["confidence"] < 0.6),
            "review_or_low_confidence_lt_0_6": policy(
                rows, lambda r: r["review_reason"] is not None or r["confidence"] < 0.6
            ),
            "high_confidence_ge_0_95": summarize([r for r in rows if r["confidence"] >= 0.95]),
            "high_confidence_ge_0_95_unflagged": summarize([
                r for r in rows
                if r["confidence"] >= 0.95 and r["review_reason"] is None
            ]),
        },
        "mismatch_details": [dict((k, r[k]) for k in detail_keys) for r in mismatches],
    }

    args.output.write_text(json.dumps(output, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps({
        "output": str(args.output),
        "population": output["diagnostic_population"],
        "flag_policies": output["flag_policies"],
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
