#!/usr/bin/env python3
"""Independent re-read of the page13 isolated context replay."""
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
A = HERE / "artifacts/after-slice151"
REPLAY = A / "p13-context-replay/summary.json"
OUT = A / "audit-p13-context-replay.json"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main():
    s = json.loads(REPLAY.read_text())
    checks = []

    def check(name, value):
        checks.append({"check": name, "pass": bool(value)})

    check("schema", s["schema"] == "d053.slice151.p13-context-replay/1.0")
    check("history_50", s["history_count"] == 50)
    check("history_all_match_r204", s["history_all_match_r204"] is True)
    check("history_last_prefix", s["history_last"]["prefix"] == "050-p011-s05")
    check("history_last_inherited", s["history_last"]["time_uncertainties"] == ["sem-time-inherited-001"])
    b, c = s["baseline_isolated"], s["controlled_after_50_simulator_history"]
    check("baseline_exact_real_capture", b["same_as_real_ipad_capture"] is True)
    check("baseline_hash_real_capture", b["line_result_sha256"] == "368ff910d0cf7b30ce7ca4872ef74ec389a86a43ab62392b3512b4af1e45842e")
    check("baseline_fallback_4_4", b["time"] == {"beats": 4, "beat_type": 4} and b["time_uncertainties"] == ["sem-time-fallback-001"])
    check("baseline_missing_fields", b["missing_fields"] == {"duration": ["n012", "n015"], "onset": ["n012", "n013", "n014", "n015", "n016"], "type": ["n012", "n015"], "voice": ["n012", "n015"]})
    check("controlled_changed", c["line_result_sha256"] == "d2571c5d204bbdd8a312f72149ff701e7eaa101454e5007eb5c4a073f9c69e28" and not c["same_as_real_ipad_capture"])
    check("controlled_inherited_2_4", c["time"] == {"beats": 2, "beat_type": 4} and c["time_uncertainties"] == ["sem-time-inherited-001"])
    check("controlled_no_missing", not any(c["missing_fields"].values()))
    check("both_41_events", b["event_count"] == c["event_count"] == 41)
    check("all_comparison_true", all(s["comparison"].values()))
    check("both_runs_stderr_empty", s["baseline_run"]["stderr_bytes"] == s["controlled_run"]["stderr_bytes"] == 0)
    check("baseline_one_request", len(s["baseline_run"]["requests"]) == 1)
    check("controlled_51_requests", len(s["controlled_run"]["requests"]) == 51)
    check("controlled_history_all_match", all(r["same_as_captured_response"] for r in s["controlled_run"]["requests"][:-1]))
    check("final_request_same_actual_file", s["controlled_run"]["requests"][-1]["prefix"] == s["baseline_run"]["requests"][-1]["prefix"] == "023-p012-s01")
    check("no_acceptance_claim", s["acceptance_claimed"] is False and s["product_changed"] is False)
    ok = all(x["pass"] for x in checks)
    out = {
        "schema": "d053.slice151.p13-context-replay-audit/1.0",
        "summary_sha256": sha(REPLAY),
        "checks_total": len(checks),
        "checks_passed": sum(x["pass"] for x in checks),
        "all_pass": ok,
        "checks": checks,
        "acceptance_claimed": False,
    }
    OUT.write_text(json.dumps(out, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({"output": str(OUT), "sha256": sha(OUT), "checks_total": len(checks), "checks_passed": out["checks_passed"], "all_pass": ok}, ensure_ascii=False, indent=2))
    if not ok:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
