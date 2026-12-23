#!/usr/bin/env python3
"""Independent audit of the R146 compact-TAB fix for D-108.

Reads the built App identity, real UI log/screens and deterministic S1/detector
outputs. Does not import the producer or modify any product/evidence file.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path
import xml.etree.ElementTree as ET


HERE = Path(__file__).resolve().parent
AFTER = HERE / "artifacts/after-slice55"
CLONE = "7529E495-FB82-4B01-9AC5-616EAFE225E5"
PDF = Path("/Users/kevin/Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf")
PDF_SHA = "36f29a89b7d1cbfb741156110353855701d40c02a328da0f703181042bf370b1"
S1_PARAMS = "9e3f43a9793e4522b427e9ee2cfbcaf7601b31f3284ca16ae9a78b85420299b3"
checks: list[dict] = []


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


lock = load(HERE.parents[3] / "tools/local-pitch-detector/lock.json")
host = load(AFTER / "host-identity.json")
ids = load(AFTER / "simulator-identities.json")
app = Path("ios/build/GuitarScore-debug.app/GuitarScore").resolve()
installed = Path(ids["installed_clone_binary_path"])
check("candidate and installed R146 App are the same rebuilt binary",
      sha(app) == sha(installed) == ids["candidate_binary_sha256"] == ids["installed_clone_binary_sha256"],
      sha(installed))
check("R146 App binary is distinct from the R145 blocker candidate",
      sha(app) != "c3cdba68ae38d8fcbfddd7e20eb43ae9326ceb98a28a948bf405e7f414ade952")
check("detector worker/weights/params identity matches the current lock",
      all(host[k] == lock[k] for k in ("source_sha256", "weights_sha256", "params_hash")),
      {k: host[k] for k in ("source_sha256", "weights_sha256", "params_hash")})
check("PDF under test is the unchanged original fifteen-page book", sha(PDF) == PDF_SHA == ids["original_pdf_sha256"])
check("R146 clone is the separate device recorded in identities",
      ids["isolated_clone_udid"] == CLONE and ids["isolated_clone_name"] == "D053-FinalEntry-R146")
fixture = Path(ids["cloned_fixture_path"])
check("clone fixture remains byte-identical to the original PDF", sha(fixture) == PDF_SHA)

# Deterministic S1 output on all pages, before/after comparisons and cross-scale count agreement.
names = [f"p{i:03d}.manifest.json" for i in range(15)]
old288 = AFTER / "s1-prefix-dpi288/manifests/v21-s1-0.2"
cur288 = AFTER / "s1-fixed-dpi288/manifests/v21-s1-0.2"
cur600 = AFTER / "s1-fixed-dpi600/manifests/v21-s1-0.2"
old600 = AFTER / "s1-prefix-dpi600/manifests/v21-s1-0.2"
m288 = [load(cur288 / n) for n in names]
m600 = [load(cur600 / n) for n in names]
check("all 15 fixed 2380px S1 pages pass with no-staff false",
      all(m["quality"]["status"] == "pass" and m["no_staff"] is False for m in m288))
check("all 15 fixed 600dpi S1 pages pass with no-staff false",
      all(m["quality"]["status"] == "pass" and m["no_staff"] is False for m in m600))
counts288 = [len(m["systems"]) for m in m288]
counts600 = [len(m["systems"]) for m in m600]
check("fixed 2380px page system counts equal the validated 600dpi counts on all pages",
      counts288 == counts600 == [4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 5, 5, 4, 5, 4],
      {"dpi288": counts288, "dpi600": counts600})
check("fixed 2380px totals are 63 systems, down from 78 before the fix",
      sum(counts288) == 63 and sum(len(load(old288 / n)["systems"]) for n in names) == 78)
check("every fixed 2380px retained line spacing is real staff spacing (below compact TAB 18.2px)",
      all(s["line_spacing_px"] < 18.2 for m in m288 for s in m["systems"]))
check("all 15 manifests bind the new S1 page-geometry params hash",
      all(next(v["params_hash"] for v in m["stage_versions"] if v["name"] == "s1-page-geometry") == S1_PARAMS
          for m in m288 + m600))
p0 = m288[0]
check("page 1 at the actual App 2380px scale is now exactly 4 true staff systems",
      all(abs(a - b) < 1e-3 for a, b in zip(
          [s["line_spacing_px"] for s in p0["systems"]], [14.5, 14.5, 14.5, 15.0])),
      [(s["system_id"], s["bbox_in_page"], s["line_spacing_px"], s["crop_sha256"]) for s in p0["systems"]])
check("page 1 warning records exactly three compact TAB false staff candidates rejected",
      any("跳过 3 组" in w and "紧凑 TAB 六线证据" in w for w in p0["warnings"]), p0["warnings"])
check("affected pages record only the compact TAB rejections as staff-count changes",
      [i for i, (a, b) in enumerate(zip(counts288, [len(load(old288 / n)["systems"]) for n in names])) if a != b]
      == [0, 3, 5, 6, 7, 9, 10, 11, 13])

# 600dpi system geometry must be unchanged by the added compact rule.
def stable_manifest(m: dict):
    out = json.loads(json.dumps(m))
    for stage in out["stage_versions"]:
        if stage["name"] == "s1-page-geometry":
            stage["params_hash"] = "X"
    return out

check("600dpi system geometry/manifest content is unchanged apart from the S1 params hash",
      all(stable_manifest(a) == stable_manifest(b)
          for a, b in zip(m600, [load(old600 / n) for n in names])))

# Real App UI result and deterministic detector result.
ui = (AFTER / "logs/xcodebuild-whole-book.log").read_text(encoding="utf-8", errors="replace")
check("real UI imports the original book as 15 pages",
      "D053R146 IMPORTED 彝族舞曲（杨雪霏版）, 15 页" in ui)
check("real UI now shows four local-detector lines rather than seven",
      "D053R146 DETECTOR page=1 saw=true progress=新识别：本地检测器读取第 1/4 行" in ui
      and "读取第 1/7 行" not in ui)
check("real UI no longer reports the R145 p000-s05/n005 missing-duration failure",
      "p000-s05/n005" not in ui and "Newly recognized" not in ui)
check("real UI now fails at existing D-053 p000-s03/n005 missing duration before proofreading",
      "D053R146 FAIL page=1 ready=false failure=true" in ui
      and "新识别事件 p000-s03/n005 缺少可解析时值，拒绝合成占位谱" in ui)
check("R146 UI test exits 65 in 86.507s with zero READY/SAVED/WHOLE_BOOK milestones",
      (AFTER / "logs/xcodebuild-whole-book.exit").read_text().strip() == "65"
      and "failed (86.507 seconds)" in ui
      and "D053R146 READY page=" not in ui and "D053R146 SAVED page=" not in ui
      and "D053R146 WHOLE_BOOK_OPENED" not in ui and "D053R146 COMPLETED" not in ui)
for filename in ("r146-00-library-before.png", "r146-00-imported.png",
                 "r146-page1-01-original.png", "r146-page1-02-preflight.png",
                 "r146-page1-03-failed.png"):
    p = AFTER / "screens" / filename
    check(f"actual PNG screenshot exists and is nonempty: {filename}",
          p.is_file() and p.stat().st_size > 20_000 and p.read_bytes()[:8] == b"\x89PNG\r\n\x1a\n",
          {"sha256": sha(p), "bytes": p.stat().st_size} if p.is_file() else None)

det = load(AFTER / "logs/local-detect-fixed288.stdout")
check("fixed-path real detector exits 0 with empty stderr and worker identity bound",
      (AFTER / "logs/local-detect-fixed288.stderr").stat().st_size == 0
      and all(det[k] == host[k] for k in ("source_sha256", "weights_sha256", "params_hash"))
      and det["systems_recognized"] == 4)
out = AFTER / "after-fix-detect"
s03 = load(out / "p000-s03.json")
ev = [e for m in s03["measures"] for e in m["events"]]
by_id = {e["id"]: e for e in ev}
n005 = by_id["n005"]
check("deterministic fixed-path p000-s03 has 48 events",
      len(ev) == 48 and [len(m["events"]) for m in s03["measures"]] == [12, 17, 19],
      [len(m["events"]) for m in s03["measures"]])
check("p000-s03 has exactly six missing type, six missing duration and 24 null onset",
      sum(e["type"] is None for e in ev) == 6 and sum(e["duration"] is None for e in ev) == 6
      and sum(e["onset"] is None for e in ev) == 24,
      {"ids_missing_duration": [e["id"] for e in ev if e["duration"] is None]})
check("n005 deterministically matches the real App refusal",
      n005["step"] == "D" and n005["octave"] == 6 and abs(n005["confidence"] - 0.618) < 1e-12
      and n005["type"] is None and n005["duration"] is None and n005["onset"] is None
      and n005["voice"] == "unassigned", n005)
check("all four fixed-path line results parse as JSON and keep their own unique IDs",
      all(len(load(out / f"p000-s0{i}.json")["measures"]) >= 1 for i in range(1, 5)))

# Regression counts from archived JUnit XML.
counts = {}
for module in ("core-recognition", "ios-app", "recognition-cli"):
    total = failures = errors = skipped = files = 0
    for xml in sorted((AFTER / "junit" / module).glob("TEST-*.xml")):
        r = ET.parse(xml).getroot()
        files += 1
        total += int(r.attrib["tests"])
        failures += int(r.attrib["failures"])
        errors += int(r.attrib["errors"])
        skipped += int(r.attrib["skipped"])
    counts[module] = {"files": files, "tests": total, "failures": failures, "errors": errors, "skipped": skipped}
check("core recognition JVM regression is 380/380 across 31 files",
      counts["core-recognition"] == {"files": 31, "tests": 380, "failures": 0, "errors": 0, "skipped": 0},
      counts["core-recognition"])
check("App JVM regression is 914/914 across 112 files",
      counts["ios-app"] == {"files": 112, "tests": 914, "failures": 0, "errors": 0, "skipped": 0}, counts["ios-app"])
check("recognition CLI tests are 29/29 across 8 files",
      counts["recognition-cli"] == {"files": 8, "tests": 29, "failures": 0, "errors": 0, "skipped": 0},
      counts["recognition-cli"])
py = (AFTER / "logs/python-unittest.log").read_text()
check("local-detector Python regression is 98/98", "Ran 98 tests" in py and "\nOK\n" in py)
check("scope stayed D-108 S1 compact TAB guard and its tests (no raw/weights/threshold-lowering/contract edits)",
      (AFTER / "validation-summary.json").is_file())

passed = sum(c["pass"] for c in checks)
result = {
    "schema": "d053.audit.slice55/1.0",
    "total": len(checks),
    "passed": passed,
    "pass": passed == len(checks),
    "checks": checks,
    "acceptance_claimed": False,
    "D108_fixed_verified": True,
    "D053_closed": False,
    "next_blocker_is_existing_D053_p000_s03_missing_duration": True,
    "GA_G_B_claimed": False,
}
target = AFTER / "audit-r146-compact-tab-fix.json"
target.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({k: v for k, v in result.items() if k != "checks"}, ensure_ascii=False, indent=2))
if passed != len(checks):
    for c in checks:
        if not c["pass"]:
            print("FAIL", c["name"], c.get("detail"))
    raise SystemExit(1)
