#!/usr/bin/env python3
"""Independent read-only audit of D-053 slice 33.

Does not import the semantic producer or resolver.  Re-reads the real
LineResults, prior outputs, raw detector rows and normalized grayscale PNGs,
counts visible beam bars, and checks the app test logs.
"""
from __future__ import annotations

import argparse
from collections import Counter
from fractions import Fraction
import hashlib
import json
from pathlib import Path
import xml.etree.ElementTree as ET

from PIL import Image

ROOT = Path(__file__).resolve().parents[4]
BASE = Path(__file__).resolve().parent / "artifacts" / "after-slice33"
NEW_ID = "dafa3953f99921523a33fec3182a95eb5c5edab6806784f8748119e7b562d02a"
OLD_ID = "e7c9eb6047d399cd7b025eb08b2ecfed5dd9d935194fe720f56d6253c69759da"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def events(doc):
    return {e["id"]: e for m in doc["measures"] for e in m["events"]}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--output", type=Path, required=True)
    args = ap.parse_args()
    checks = []

    def check(name, condition, detail=None):
        checks.append({
            "name": name,
            "pass": bool(condition),
            "detail": detail,
        })

    old = BASE / "before"
    new = BASE / "results"
    old_prior = {
        str(p.relative_to(old)): p for p in old.rglob("*.json")
        if p.name.startswith("p") and "p006/" not in str(p.relative_to(old))
    }
    all_old = {str(p.relative_to(old)): p for p in old.rglob("*.json") if p.name.startswith("p")}
    all_new = {str(p.relative_to(new)): p for p in new.rglob("*.json") if p.name.startswith("p")}
    check("twenty-five prior real outputs are present in before", len(old_prior) == 25, len(old_prior))
    check("twenty-nine final real outputs are present", len(all_new) == 29, len(all_new))
    check("the four new page-six systems are the only new paths",
          sorted(set(all_new) - set(old_prior)) == [f"p006/p006-s0{i}.json" for i in range(1, 5)],
          sorted(set(all_new) - set(old_prior)))
    unchanged = sorted(k for k in old_prior if all_new[k].read_bytes() == old_prior[k].read_bytes())
    changed = sorted(k for k in old_prior if all_new[k].read_bytes() != old_prior[k].read_bytes())
    check("twenty-two of the prior twenty-five outputs stay byte-identical", len(unchanged) == 22, len(unchanged))
    check("exactly three prior outputs change",
          changed == ["p002/p002-s01.json", "p004/p004-s04.json", "p005/p005-s04.json"], changed)

    outputs = {k: load(v) for k, v in all_new.items()}
    check("every final result declares LineResult 1.1",
          all(d.get("schema_version") == "recognition.line_result/1.1" for d in outputs.values()),
          len(outputs))
    for rel in ["p006/p006-s02.json", "p006/p006-s03.json", "p006/p006-s04.json"]:
        check(f"{rel} is structurally unchanged from its pre-slice real output",
              outputs[rel] == load(all_old[rel]))

    # Target p005-s04: two visible beam bars at n026's stem-adjacent column.
    raw5 = load(BASE / "raw-evidence/p005-s04.raw-adaptive.json")
    img5_path = BASE / "raw-evidence/p005-s04.normalized.png"
    with Image.open(img5_path) as opened:
        img5 = opened.convert("L")
        w5, h5 = img5.size
        pix5 = img5.tobytes()
    check("p005-s04 normalized image is 2380x293", (w5, h5) == (2380, 293), [w5, h5])
    o5, n5 = load(BASE / "before/p005/p005-s04.json"), outputs["p005/p005-s04.json"]
    of5, nf5 = events(o5), events(n5)
    check("p005-s04 keeps 29 events, 4 measures and 4 uncertainties",
          sum(len(m["events"]) for m in n5["measures"]) == 29 and len(n5["measures"]) == 4 and
          len(n5["uncertainties"]) == 4)
    changed5 = []
    for eid in sorted(of5):
        fields = {k for k in set(of5[eid]) | set(nf5[eid]) if of5[eid].get(k) != nf5[eid].get(k)}
        if fields:
            changed5.append((eid, sorted(fields)))
    check("p005-s04 only changes type/duration/onset of n026..n029",
          changed5 == [
              ("n026", ["duration", "type"]),
              ("n027", ["onset"]),
              ("n028", ["onset"]),
              ("n029", ["onset"]),
          ], changed5)
    expected5 = {
        "n026": ("16th", "1/4", "1/2"),
        "n027": ("16th", "1/4", "3/4"),
        "n028": ("eighth", "1/2", "1"),
        "n029": ("eighth", "1/2", "3/2"),
    }
    check("p005-s04 corrected upper voice is contiguous through the last A5",
          all((nf5[i]["type"], nf5[i]["duration"], nf5[i]["onset"]) == v for i, v in expected5.items()),
          {i: [nf5[i]["type"], nf5[i]["duration"], nf5[i]["onset"]] for i in expected5})
    check("p005-s04 last A5 now ends exactly at 2 quarter-note clocks",
          Fraction(nf5["n029"]["onset"]) + Fraction(nf5["n029"]["duration"]) == Fraction(2))
    check("p005-s04 pitch/voice/bbox/confidence/tie/slur are unchanged for every event",
          all(
              all(of5[i].get(k) == nf5[i].get(k) for k in
                  ("step", "alter", "octave", "voice", "bbox", "confidence", "tie", "slur"))
              for i in of5
          ))
    check("p005-s04 warning says two pixel beam layers reconciled raw 32nd",
          "short_note_duration_reconciled_from_two_pixel_beam_layers_not_raw_32nd" in n5["measures"][3]["warnings"],
          n5["measures"][3]["warnings"])
    u5 = {u["id"]: u for u in n5["uncertainties"]}
    check("p005-s04 open high arc is still unresolved, not asserted as tie/slur",
          nf5["n029"]["tie"] is None and nf5["n029"]["slur"] is None and
          u5["sem-curve-unresolved-002"]["event_id"] == "n029" and
          "immediately below this notehead" in u5["sem-curve-unresolved-002"]["reason"] and
          "leaves the system at the right boundary" in u5["sem-curve-unresolved-002"]["reason"] and
          "open-ended curve remains unprojected" in u5["sem-curve-unresolved-002"]["reason"])

    def beam_runs_for(rows, image_path, eid, doc):
        """Independent count of visible dark horizontal beam runs at stem side."""
        with Image.open(image_path) as opened:
            im = opened.convert("L")
            w, h = im.size
            pix = im.tobytes()
        ev = events(doc)[eid]
        b = ev["bbox"]
        note = [b[0] * w, b[1] * h, b[2] * w, b[3] * h]
        raw = next(
            (r for r in rows if r["cls"] == "note_32nd" and all(
                abs(a - c) <= 0.3 for a, c in zip(r["xyxy"], note))),
            None,
        )
        if raw is None:
            return {"error": "raw note not found", "note_px": note}
        stem = raw.get("attrs", {}).get("stem_dir")
        x = int(round(note[2])) - 2 if stem == "up" else int(round(note[0])) + 2
        beams = [r for r in rows if r["cls"] == "beam" and float(r.get("conf", 0)) >= 0.5 and
                 r["xyxy"][0] <= x <= r["xyxy"][2] and r["xyxy"][3] < note[1]]
        if len(beams) != 1:
            return {"error": "beam count", "beams": beams, "x": x}
        beam = beams[0]["xyxy"]
        flags = []
        for y in range(int(beam[1]) - 1, int(beam[3]) + 2):
            dark = sum(1 for xx in range(x - 2, x + 3) if pix[y * w + xx] < 128) >= 3
            flags.append(dark)
        runs, cur = [], 0
        for flag in flags:
            if flag:
                cur += 1
            elif cur:
                runs.append(cur)
                cur = 0
        if cur:
            runs.append(cur)
        return {"raw_class": raw["cls"], "raw_conf": raw["conf"], "x": x,
                "beam_xyxy": beam, "runs": runs}

    runs = {}
    for key, raw_path, img_path, eid, before_path in [
        ("p005-s04/n026", BASE / "raw-evidence/p005-s04.raw-adaptive.json", img5_path, "n026", BASE / "before/p005/p005-s04.json"),
        ("p002-s01/n019", BASE / "raw-evidence/p002-s01.raw-adaptive.json", BASE / "raw-evidence/p002-s01.normalized.png", "n019", BASE / "before/p002/p002-s01.json"),
        ("p002-s01/n041", BASE / "raw-evidence/p002-s01.raw-adaptive.json", BASE / "raw-evidence/p002-s01.normalized.png", "n041", BASE / "before/p002/p002-s01.json"),
        ("p004-s04/n008", BASE / "raw-evidence/p004-s04.raw-adaptive.json", BASE / "raw-evidence/p004-s04.normalized.png", "n008", BASE / "before/p004/p004-s04.json"),
    ]:
        final_rel = str(before_path.relative_to(BASE / "before"))
        runs[key] = beam_runs_for(load(raw_path), img_path, eid, outputs[final_rel])
        check(f"{key}: stem-side grayscale scan has exactly two beam bars",
              "runs" in runs[key] and len(runs[key]["runs"]) == 2 and
              all(n >= 2 for n in runs[key]["runs"]), runs[key])
        check(f"{key}: raw row is note_32nd", runs[key].get("raw_class") == "note_32nd", runs[key])

    # p002/p004 are the same generic two-bar correction, not silent unrelated diffs.
    o2, n2 = load(BASE / "before/p002/p002-s01.json"), outputs["p002/p002-s01.json"]
    check("p002-s01 remains 45 events and 4 measures",
          sum(len(m["events"]) for m in n2["measures"]) == 45 and len(n2["measures"]) == 4)
    of2, nf2 = events(o2), events(n2)
    changed2 = [(i, sorted(k for k in set(of2[i]) | set(nf2[i]) if of2[i].get(k) != nf2[i].get(k)))
                for i in sorted(of2) if of2[i] != nf2[i]]
    check("p002-s01 changes only n019/n041 rhythm and following onsets",
          [i for i, _ in changed2] == ["n019", "n020", "n021", "n022", "n041", "n042", "n043", "n044", "n045"], changed2)
    check("p002-s01 n019 and n041 become 16th/1/4",
          all((nf2[i]["type"], nf2[i]["duration"]) == ("16th", "1/4") for i in ("n019", "n041")) and
          all(of2[i]["type"] == "32nd" for i in ("n019", "n041")))
    check("p002-s01 n020/n042 starts move to 3/2 and 5/4",
          nf2["n020"]["onset"] == "3/2" and nf2["n042"]["onset"] == "5/4")
    check("p002-s01 pitch/voice/tie/slur unchanged",
          all(all(of2[i].get(k) == nf2[i].get(k) for k in ("step", "alter", "octave", "voice", "tie", "slur")) for i in of2))

    o4, n4 = load(BASE / "before/p004/p004-s04.json"), outputs["p004/p004-s04.json"]
    check("p004-s04 remains 46 events and 4 measures",
          sum(len(m["events"]) for m in n4["measures"]) == 46 and len(n4["measures"]) == 4)
    of4, nf4 = events(o4), events(n4)
    changed4 = [i for i in sorted(of4) if of4[i] != nf4[i]]
    check("p004-s04 changes only n008..n012 rhythm/onsets",
          changed4 == ["n008", "n009", "n010", "n011", "n012"], changed4)
    check("p004-s04 n008 becomes 16th/1/4 with following onsets shifted",
          (nf4["n008"]["type"], nf4["n008"]["duration"], nf4["n009"]["onset"]) == ("16th", "1/4", "5/4"))
    check("p004-s04 no longer asserts derived 15/32; meter is fallback 4/4",
          n4["time"] == {"beats": 4, "beat_type": 4} and
          any(u["id"] == "sem-time-fallback-001" for u in n4["uncertainties"]) and
          not any(u["id"] == "sem-time-derived-001" for u in n4["uncertainties"]))
    check("p004-s04 pitch/voice/tie/slur unchanged",
          all(all(of4[i].get(k) == nf4[i].get(k) for k in ("step", "alter", "octave", "voice", "tie", "slur")) for i in of4))

    # p006-s01 incoming half of the cross-page pair.
    n6 = outputs["p006/p006-s01.json"]
    u6 = {u["id"]: u for u in n6["uncertainties"]}
    check("p006-s01 has 40 events, 4 measures, 4 uncertainties",
          sum(len(m["events"]) for m in n6["measures"]) == 40 and len(n6["measures"]) == 4 and
          len(n6["uncertainties"]) == 4)
    ev6 = events(n6)
    check("p006-s01 n001 is A5 quarter voice 2 at onset 0, not yet tied",
          (ev6["n001"]["step"], ev6["n001"]["octave"], ev6["n001"]["type"], ev6["n001"]["voice"],
           ev6["n001"]["onset"], ev6["n001"]["tie"]) == ("A", 5, "quarter", "2", "0", None))
    check("p006-s01 named incoming high notehead-above curve names n001",
          u6["sem-curve-unresolved-001"]["event_id"] == "n001" and
          "immediately above this notehead" in u6["sem-curve-unresolved-001"]["reason"] and
          "enters the first measure from the left" in u6["sem-curve-unresolved-001"]["reason"])
    raw6 = load(BASE / "raw-evidence/p006-s01.raw-adaptive.json")
    with Image.open(BASE / "raw-evidence/p006-s01.normalized.png") as opened:
        w6, h6 = opened.size
    curve6 = next(r for r in raw6 if r["cls"] == "curve" and r["conf"] > 0.99 and r["xyxy"][3] < 120)
    b6 = ev6["n001"]["bbox"]
    note_top6 = b6[1] * h6
    check("p006 normalized image is 2380x291", (w6, h6) == (2380, 291), [w6, h6])
    check("p006 incoming curve is immediately above n001 and enters from left",
          0 <= note_top6 - curve6["xyxy"][3] <= 8 and
          curve6["xyxy"][0] < b6[0] * w6 and curve6["xyxy"][2] <= b6[2] * w6 + 12,
          {"curve": curve6["xyxy"], "note_top": note_top6,
           "gap": note_top6 - curve6["xyxy"][3]})
    check("p005 outgoing A5 and p006 incoming A5 are the same written pitch",
          (nf5["n029"]["step"], nf5["n029"]["alter"], nf5["n029"]["octave"]) ==
          (ev6["n001"]["step"], ev6["n001"]["alter"], ev6["n001"]["octave"]) == ("A", 0, 5))
    check("cross-page source voice tokens differ (1 vs 2)",
          nf5["n029"]["voice"] == "1" and ev6["n001"]["voice"] == "2")

    # Identity, schema and test logs.
    lock = load(ROOT / "tools/local-pitch-detector/lock.json")
    check("lock source identity is the measured new identity", lock["source_sha256"] == NEW_ID, lock["source_sha256"])
    check("weights and params identities are byte-identical to the prior slice",
          lock["weights_sha256"] == WEIGHTS and lock["params_hash"] == PARAMS)
    for name, path in {
        "p000": BASE / "logs/p000.stdout", "r5-p001": BASE / "logs/r5-p001.stdout",
        "p002": BASE / "logs/p002.stdout", "p003": BASE / "logs/p003.stdout",
        "p004": BASE / "logs/p004.stdout", "p005": BASE / "logs/p005.stdout",
        "p006": BASE / "logs/p006.stdout", "d050": BASE / "logs/d050.stdout",
    }.items():
        out = load(path)
        systems = out.get("systems") or []
        check(f"{name} stdout binds new identity, weights/params",
              out.get("source_sha256") == NEW_ID and out.get("weights_sha256") == WEIGHTS and
              out.get("params_hash") == PARAMS and out.get("system_count", len(systems)) == len(systems))
        for s in systems:
            result_path = new / name / f"{s['system_id']}.json"
            present = result_path.is_file()
            if present and "result_sha256" in s:
                check(f"{name}/{s['system_id']} stdout SHA matches file", sha(result_path) == s["result_sha256"])
                check(f"{name}/{s['system_id']} stderr file is empty", (BASE / f"logs/{name}.stderr").stat().st_size == 0)

    app_xml = sorted((ROOT / "ios/app/build/test-results/jvmTest").glob("TEST-*.xml"))
    app_counts = Counter()
    success_names = set()
    for p in app_xml:
        r = ET.parse(p).getroot()
        app_counts.update({"files": 1})
        for k in ("tests", "failures", "errors", "skipped"):
            app_counts[k] += int(r.attrib.get(k, 0))
        for t in r.findall(".//testcase"):
            if not list(t):
                success_names.add(t.attrib["name"])
    check("App JVM suite is 112 files / 901 tests / 0 failures/errors/skipped",
          dict(app_counts) == {"files": 112, "tests": 901, "failures": 0, "errors": 0, "skipped": 0}, dict(app_counts))
    cli_counts = Counter()
    for p in (ROOT / "tools/recognition-cli/build/test-results/test").glob("TEST-*.xml"):
        r = ET.parse(p).getroot()
        cli_counts.update({"files": 1})
        for k in ("tests", "failures", "errors", "skipped"):
            cli_counts[k] += int(r.attrib.get(k, 0))
    check("CLI suite is 8 files / 29 tests / 0 failures/errors/skipped",
          dict(cli_counts) == {"files": 8, "tests": 29, "failures": 0, "errors": 0, "skipped": 0}, dict(cli_counts))
    py_log = (BASE / "logs/python-unittest.log").read_text()
    check("Python detector suite reports 81 tests OK", "Ran 81 tests" in py_log and "\nOK" in py_log)
    gradle_log = (BASE / "logs/gradle-app-cli-ios.log").read_text()
    check("iOS simulator target compile is BUILD SUCCESSFUL", "BUILD SUCCESSFUL" in gradle_log)
    check("new common opposite-side resolver test passed",
          any("oppositeNoteheadSidesAllowCrossPageTieAcrossLocalVoiceTokenFlip" in n for n in success_names))
    check("new real p005-to-p006 Tie regression passed",
          any("realP005S04HighA5OutgoingPairsWithP006S01IncomingAcrossPageBoundary" in n for n in success_names))
    check("earlier same-page boundary regression still passed",
          any("realP005FourSystemsPairTwoSamePageBoundaryTiesWithoutLeakingInnerHints" in n for n in success_names))

    report = {
        "scope": (
            "D-053 slice 33 independent read-only audit: two pixel-verified beam bars "
            "fix p005-s04 n026 and the same pattern in p002/p004; p005-s04 last A5 "
            "becomes a named outgoing evidence half, p006-s01 first A5 is its named "
            "incoming half across a page turn, app writes one tie only under narrow "
            "opposite-side unique-boundary rule. Not D-053 acceptance."
        ),
        "acceptance_claimed": False,
        "checks_total": len(checks),
        "checks_passed": sum(1 for c in checks if c["pass"]),
        "expectations_pass": all(c["pass"] for c in checks),
        "checks": checks,
        "changed_prior_outputs": changed,
        "unchanged_prior_outputs": unchanged,
        "beam_runs": runs,
        "new_identity": NEW_ID,
        "prior_identity": OLD_ID,
    }
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"checks_total": report["checks_total"], "checks_passed": report["checks_passed"],
                      "expectations_pass": report["expectations_pass"]}, ensure_ascii=False))
    raise SystemExit(0 if report["expectations_pass"] else 1)


if __name__ == "__main__":
    main()
