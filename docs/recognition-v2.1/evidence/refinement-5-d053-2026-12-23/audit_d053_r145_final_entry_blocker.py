#!/usr/bin/env python3
"""Independent audit of the R145 final-App whole-book entry blocker.

Reads the built/installed App identities, the real XCUITest log and screenshots,
the original PDF, and deterministic S1/local-detect probe artifacts.  It does
not import the producer, the App, or the worker.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path
import subprocess
import sys


HERE = Path(__file__).resolve().parent
AFTER = HERE / "artifacts/after-slice54"
CLONE = "2097422D-47D1-453F-8588-36F6EDE36FC0"
ORIGINAL = Path("/Users/kevin/Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf")
checks: list[dict] = []


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def container(kind: str) -> Path:
    return Path(subprocess.check_output(
        ["xcrun", "simctl", "get_app_container", CLONE, "com.guitarscore.app", kind],
        text=True,
    ).strip())


lock = load(HERE.parents[3] / "tools/local-pitch-detector/lock.json")
host = load(AFTER / "host-identity.json")
identity = load(AFTER / "simulator-identities.json")
candidate = Path("ios/build/GuitarScore-debug.app/GuitarScore").resolve()
installed = container("app") / "GuitarScore"
check("candidate App binary exists", candidate.is_file())
check("candidate and installed clone binary SHA-256 agree",
      sha(candidate) == sha(installed) == identity["candidate_binary_sha256"],
      sha(installed))
check("host identity matches current lock source/weights/params",
      all(host[k] == lock[k] for k in ("source_sha256", "weights_sha256", "params_hash")),
      {k: host[k] for k in ("source_sha256", "weights_sha256", "params_hash")})
check("installed host source is the fifth-third-slice candidate 8d80eac9...36ba",
      host["source_sha256"] == "8d80eac96350b0169805cb116a5cec556df2d177cd7c93c3c610033822d936ba")

pdf_sha = sha(ORIGINAL)
check("original 15-page PDF is unchanged 36f29a89...70b1",
      pdf_sha == "36f29a89b7d1cbfb741156110353855701d40c02a328da0f703181042bf370b1" == identity["original_pdf_sha256"])
clone_pdf = container("data") / "Documents/AP06-fixtures/彝族舞曲（杨雪霏版）.pdf"
check("imported clone fixture has same original PDF bytes", sha(clone_pdf) == pdf_sha)

ui_log = (AFTER / "logs/xcodebuild-whole-book.log").read_text(encoding="utf-8", errors="replace")
check("UI log records original book import as 15 pages",
      "D053R145 IMPORTED 彝族舞曲（杨雪霏版）, 15 页" in ui_log)
check("UI log records real local detector current identity host on page 1",
      "D053R145 LAUNCHED host=http://127.0.0.1:18945" in ui_log
      and "D053R145 DETECTOR page=1 saw=true progress=新识别：本地检测器读取第 1/7 行" in ui_log)
check("UI log records exact page-1 App refusal",
      "D053R145 FAIL page=1 ready=false failure=true" in ui_log
      and "新识别事件 p000-s05/n005 缺少可解析时值，拒绝合成占位谱" in ui_log)
check("UI test failed on first page before any READY/SAVED/WHOLE_BOOK milestone",
      "Test Case '-[D053R145UITests.D053R145WholeBookTests testD053R145OriginalFifteenPageBookThroughFinalApp]' failed (104.262 seconds)" in ui_log
      and "D053R145 READY page=" not in ui_log
      and "D053R145 SAVED page=" not in ui_log
      and "D053R145 WHOLE_BOOK_OPENED" not in ui_log
      and "XCODEBUILD_EXIT=65" in ui_log)

for name in (
    "r145-00-library-before.png",
    "r145-00-imported.png",
    "r145-page1-01-original.png",
    "r145-page1-02-preflight.png",
    "r145-page1-03-failed.png",
):
    path = AFTER / "screens" / name
    check(f"screenshot exists with nonempty bytes: {name}",
          path.is_file() and path.stat().st_size > 20_000,
          {"sha256": sha(path), "bytes": path.stat().st_size} if path.is_file() else None)

m288 = load(AFTER / "s1-probe-dpi288/manifests/v21-s1-0.2/p000.manifest.json")
m600 = load(AFTER / "s1-probe-dpi600/manifests/v21-s1-0.2/p000.manifest.json")
check("288-dpi probe is the App's 2380px-wide render path (2380x3368 dpi 288)",
      m288["source"]["width_px"] == 2380 and m288["source"]["height_px"] == 3368
      and m288["source"]["dpi"] == 288.0 and m288["source"]["file_hash"] == pdf_sha)
check("288-dpi S1 returns quality pass and seven systems, reproducing App 1/7 rows",
      m288["quality"]["status"] == "pass" and len(m288["systems"]) == 7
      and [s["system_id"] for s in m288["systems"]] == [f"p000-s{i:02d}" for i in range(1, 8)],
      [round(s["line_spacing_px"], 6) for s in m288["systems"]])
check("600-dpi S1 returns four systems for the same PDF page bytes",
      m600["source"]["width_px"] == 4958 and m600["source"]["height_px"] == 7016
      and m600["source"]["dpi"] == 600.0 and m600["source"]["file_hash"] == pdf_sha
      and len(m600["systems"]) == 4,
      [round(s["line_spacing_px"], 6) for s in m600["systems"]])

before = HERE / "artifacts/after-slice53/results/r5"
before_rows = []
for i in range(1, 5):
    d = load(before / f"p000-s{i:02d}.json")
    before_rows.append(sum(len(m["events"]) for m in d["measures"]))
check("archived 600-dpi direct outputs have 4 systems with 173 total events",
      before_rows == [30, 34, 48, 61] and sum(before_rows) == 173, before_rows)

after288 = AFTER / "s1-probe-dpi288-results"
rows = []
for i in range(1, 8):
    d = load(after288 / f"p000-s{i:02d}.json")
    rows.append({
        "system_id": f"p000-s{i:02d}",
        "measures": len(d["measures"]),
        "events": sum(len(m["events"]) for m in d["measures"]),
    })
check("same-detector 288-dpi real local-detect returns seven systems with event counts 30/0/34/0/48/0/61",
      [r["events"] for r in rows] == [30, 0, 34, 0, 48, 0, 61]
      and sum(r["events"] for r in rows) == 173, rows)
d5 = load(after288 / "p000-s05.json")
ev5 = [e for m in d5["measures"] for e in m["events"]]
n005 = next(e for e in ev5 if e["id"] == "n005")
check("p000-s05/n005 is D6 conf 0.618 with type/duration/onset null and voice unassigned",
      (n005["step"], n005["octave"], n005["confidence"], n005["type"], n005["duration"], n005["onset"], n005["voice"])
      == ("D", 6, 0.618, None, None, None, "unassigned"), n005)
null_type = sum(e["type"] is None for e in ev5)
null_duration = sum(e["duration"] is None for e in ev5)
null_onset = sum(e["onset"] is None for e in ev5)
check("p000-s05 has six null type/duration events and 24 null onsets",
      (len(ev5), null_type, null_duration, null_onset) == (48, 6, 6, 24),
      {"events": len(ev5), "null_type": null_type, "null_duration": null_duration, "null_onset": null_onset})

detect_stdout = load(AFTER / "logs/local-detect-dpi288.stdout")
check("local-detect stdout is bound to current identity and all seven systems",
      detect_stdout["source_sha256"] == host["source_sha256"]
      and detect_stdout["systems_recognized"] == 7
      and detect_stdout["cache_size"] == 7
      and [s["system_id"] for s in detect_stdout["systems"]] == [f"p000-s{i:02d}" for i in range(1, 8)])
check("local-detect probe exited 0; the blocker is App synthesis refusal, not detector crash",
      (AFTER / "logs/local-detect-dpi288.exit").read_text().strip() == "0"
      and (AFTER / "logs/local-detect-dpi288.stderr").stat().st_size == 0)

post_rows = (AFTER / "post-failure-documents.tsv").read_text().splitlines()
library_rows = [r for r in post_rows if r.startswith("Documents/Library/")]
check("failed first-page recognition wrote no new proof or whole-book MusicXML",
      len([r for r in library_rows if r.startswith("Documents/Library/rqp-")]) == 2
      and len([r for r in library_rows if r.startswith("Documents/Library/mx-book-")]) == 1
      and all("a6e7cf60922a8f95" in r or "9b595584d4560e93" in r for r in library_rows),
      library_rows)
check("no page2..15 result is claimed; test stopped on page 1",
      "D053R145 PREFLIGHT page=2" not in ui_log and "D053R145 READY page=" not in ui_log)

passed = sum(c["pass"] for c in checks)
report = {
    "schema": "d053.final-entry-blocker-r145-audit/1.0",
    "date": "2026-12-23",
    "slice": "after-slice54",
    "checks_total": len(checks),
    "checks_passed": passed,
    "all_pass": passed == len(checks),
    "acceptance_claimed": False,
    "D053_closed": False,
    "D108_registered": True,
    "GA_G_B_claimed": False,
    "observed": {
        "app_candidate": "ios/build/GuitarScore-debug.app",
        "app_binary_sha256": sha(candidate),
        "real_installed_clone_binary_sha256": sha(installed),
        "host_source_sha256": host["source_sha256"],
        "original_pdf_sha256": pdf_sha,
        "app_ui_detector_rows_on_page1": 7,
        "app_ui_first_failing_event": "p000-s05/n005",
        "app_ui_error": "新识别事件 p000-s05/n005 缺少可解析时值，拒绝合成占位谱",
        "ui_test_elapsed_seconds": 104.262,
        "s1_600dpi_systems": [s["system_id"] for s in m600["systems"]],
        "s1_288dpi_systems": [s["system_id"] for s in m288["systems"]],
        "s1_288dpi_detected_event_counts": [r["events"] for r in rows],
        "p000_s05_n005": n005,
        "pages_attempted": [1],
        "pages_saved": [],
        "whole_book_generated": False,
    },
    "checks": checks,
}
out = AFTER / "audit-r145-final-entry-blocker.json"
out.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({k: report[k] for k in ("checks_total", "checks_passed", "all_pass")}, ensure_ascii=False))
sys.exit(0 if report["all_pass"] else 1)
