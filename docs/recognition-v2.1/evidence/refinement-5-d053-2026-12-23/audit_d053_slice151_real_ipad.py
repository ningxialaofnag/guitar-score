#!/usr/bin/env python3
"""Independent read-back audit for slice151 real-iPad continuation evidence."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
A151 = HERE / "artifacts" / "after-slice151"
SUMMARY = A151 / "real-ipad-p8-14-summary.json"
OUT = A151 / "audit-d053-slice151-real-ipad.json"


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def check(checks, name, condition, detail=""):
    checks.append({"check": name, "pass": bool(condition), "detail": str(detail)})


def main() -> None:
    checks = []
    summary = json.loads(SUMMARY.read_text())
    rows = [json.loads(s) for s in (A151 / "logs/proxy-ipad-timings-p8-15.jsonl").read_text().splitlines() if s.strip()]
    host = json.loads((A151 / "logs/host-identity-ipad-p8.json").read_text())
    lock = json.loads((ROOT / "tools/local-pitch-detector/lock.json").read_text())
    cap = A151 / "app-request-capture-ipad-p8-15"

    check(checks, "summary_schema", summary.get("schema") == "d053.slice151.real-ipad-p8-14/1.0")
    check(checks, "summary_sha256_observed", True, sha(SUMMARY))
    check(checks, "30_request_rows", len(rows) == 30, len(rows))
    check(checks, "sequences_contiguous", [r["sequence"] for r in rows] == list(range(1, 31)))
    check(checks, "all_http_200", all(r["status"] == 200 for r in rows))
    check(checks, "summary_http_count", summary["capture"]["requests"] == 30 and summary["capture"]["http_200"] == 30)
    check(checks, "host_identity_matches_lock", host == lock)
    check(checks, "summary_host_matches_identity", summary["host"] == host)
    check(checks, "page_count_7", len(summary["pages"]) == 7)
    check(checks, "only_page15_not_tested", summary.get("not_tested") == [15])

    recomputed = {}
    response_count = 0
    null_rhythm_systems = []
    for page in summary["pages"]:
        p = page["ui_page"]
        rs = [r for r in rows if int(r["system_id"][1:4]) + 1 == p]
        recomputed[p] = {
            "n": len(rs),
            "first": rs[0]["t_received"],
            "last": rs[-1]["t_response_sent"],
            "first_to_last": round(rs[-1]["t_response_sent"] - rs[0]["t_received"], 4),
            "sum_up": round(sum(r["upstream_s"] for r in rs), 4),
        }
        check(checks, f"p{p}_request_count", page["http_200"] == len(rs))
        check(checks, f"p{p}_first_epoch", page["first_received_epoch"] == rs[0]["t_received"])
        check(checks, f"p{p}_last_epoch", page["last_response_epoch"] == rs[-1]["t_response_sent"])
        check(checks, f"p{p}_first_to_last", page["first_to_last_response_s"] == recomputed[p]["first_to_last"])
        check(checks, f"p{p}_sum_upstream", page["upstream_sum_s"] == recomputed[p]["sum_up"])
        events = 0
        all_complete = True
        for r in rs:
            seq = r["sequence"]
            sid = r["system_id"]
            response = json.loads((cap / f"{seq:03d}-{sid}.response.raw.json").read_text())
            raw_text = response["line_result_json"]
            check(checks, f"s{seq}_line_result_sha", hashlib.sha256(raw_text.encode()).hexdigest() == response["line_result_sha256"])
            check(checks, f"s{seq}_identity", response["identity"] == host)
            line = json.loads(raw_text)
            ev = [e for m in line["measures"] for e in m["events"]]
            events += len(ev)
            missing = any(e.get(k) is None for e in ev for k in ("duration", "onset", "type")) or any(
                e.get("voice") in (None, "", "unassigned", "unspecified") for e in ev
            )
            if missing:
                null_rhythm_systems.append((seq, sid))
            all_complete &= not missing
            response_count += 1
        check(checks, f"p{p}_events", page["events"] == events, f"{page['events']} vs {events}")
        check(checks, f"p{p}_rhythm_complete_flag", page["all_rhythm_fields_complete"] == all_complete)

    check(checks, "30_responses_read", response_count == 30, response_count)
    check(checks, "only_p012_s01_has_missing_rhythm", null_rhythm_systems == [(23, "p012-s01")], null_rhythm_systems)

    by_page = {p["ui_page"]: p for p in summary["pages"]}
    for p, expected in {8: [11.9, 12.0], 9: [11.55, 11.65], 10: [10.6, 10.7], 11: [10.49, 10.51], 12: [16.85, 16.95]}.items():
        check(checks, f"p{p}_interval", by_page[p]["touch_to_proofreading_interval_s"] == expected)
        check(checks, f"p{p}_above_10", by_page[p]["above_10s_proven"] is True and by_page[p]["within_10s"] is False)
    check(checks, "p13_ready_not_claimed", by_page[13]["within_10s"] is None and by_page[13]["above_10s_proven"] is None)
    check(checks, "p13_touch_to_failure", by_page[13]["touch_to_failure_interval_s"] == [10.65, 10.75], by_page[13]["touch_to_failure_interval_s"])
    check(checks, "p14_http_lower_bound", by_page[14]["first_to_last_response_s"] == 11.9917 and by_page[14]["above_10s_proven"] is True)
    check(checks, "p14_ui_not_claimed", by_page[14]["within_10s"] is False and by_page[14]["state"] == "http_responses_completed_ui_ready_unobserved")
    check(checks, "p14_no_video_or_ready_shot", not (A151 / "p14-run.mp4").exists() and not (A151 / "p14-ready-check.png").exists())
    check(checks, "p14_screenshot_exists", (A151 / "p14-preflight.png").is_file())
    check(checks, "no_p014_capture", not list(cap.glob("*p014*")))

    fatal = summary["page13_fatal_fields"]
    check(checks, "p13_n012_runtime_error", fatal["duration"] is None and fatal["type"] is None and fatal["onset"] is None and fatal["voice"] == "unassigned")
    check(checks, "p13_adapter_failclosed", "缺少可解析时值，拒绝合成占位谱" in fatal["app_error"])
    check(checks, "real_ipad_true", summary["status"]["real_ipad_continuation_tested"] is True)
    for key in ("GB_claimed", "GA_claimed", "D053_closed", "D110_fixed", "product_changed", "real_ipad_all15_pass"):
        check(checks, f"status_{key}_false", summary["status"][key] is False)

    ok = all(c["pass"] for c in checks)
    report = {
        "schema": "d053.slice151.real-ipad-audit/1.0",
        "summary_sha256": sha(SUMMARY),
        "checks_total": len(checks),
        "checks_passed": sum(c["pass"] for c in checks),
        "all_pass": ok,
        "checks": checks,
        "product_changed": False,
        "acceptance_claimed_for_D053": False,
    }
    OUT.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({"output": str(OUT), "sha256": sha(OUT), "checks_total": len(checks), "checks_passed": report["checks_passed"], "all_pass": ok}, ensure_ascii=False, indent=2))
    if not ok:
        for c in checks:
            if not c["pass"]:
                print("FAILED", c)
        raise SystemExit(1)


if __name__ == "__main__":
    main()
