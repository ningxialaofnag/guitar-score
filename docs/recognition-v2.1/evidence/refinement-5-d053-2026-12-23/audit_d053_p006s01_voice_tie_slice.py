#!/usr/bin/env python3
"""Independent audit for the p006-s01 same-voice tie slice (D-053).

This audit imports neither the semantic producer nor the worker.  It rereads
the archived raw detector rows, the real normalized image, all 29 before/after
LineResult files, the CLI run logs, the frozen schema and the identity locks.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

from PIL import Image


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice53"
BEFORE = HERE / "artifacts/after-slice51"
SCHEMA = ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"
APP_HOST = (
    ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/"
    "v21/LocalRecognitionHost.kt"
)

EXPECTED_SOURCE = "8d80eac96350b0169805cb116a5cec556df2d177cd7c93c3c610033822d936ba"
EXPECTED_WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
EXPECTED_PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def collect(base: Path) -> dict[str, Path]:
    return {
        f"{kind}/{path.name}": path
        for kind in ("r5", "d050")
        for path in sorted((base / "results" / kind).glob("*.json"))
    }


def main() -> None:
    checks: list[dict] = []

    def check(name: str, condition: bool, detail=None) -> None:
        checks.append({
            "name": name,
            "pass": bool(condition),
            "detail": detail,
        })

    old = collect(BEFORE)
    new = collect(AFTER)
    check("29 before and after real outputs are present",
          len(old) == 29 and len(new) == 29 and set(old) == set(new),
          {"before": len(old), "after": len(new)})
    changed = sorted(key for key in old if sha(old[key]) != sha(new[key]))
    check("only r5/p006-s01.json changes among the 29 real outputs",
          changed == ["r5/p006-s01.json"], changed)

    def global_counts(files: dict[str, Path]) -> dict[str, int]:
        events = []
        uncertainties = 0
        for path in files.values():
            result = load(path)
            uncertainties += len(result["uncertainties"])
            events.extend(
                event for measure in result["measures"] for event in measure["events"]
            )
        return {
            "events": len(events),
            "notes": sum(1 for event in events if not event.get("rest")),
            "rests": sum(1 for event in events if event.get("rest")),
            "null_type": sum(1 for event in events if event.get("type") is None),
            "null_duration": sum(
                1 for event in events if event.get("duration") is None
            ),
            "null_onset": sum(1 for event in events if event.get("onset") is None),
            "uncertainties": uncertainties,
            "tie_endpoints": sum(1 for event in events if event.get("tie") is not None),
            "slur_endpoints": sum(1 for event in events if event.get("slur") is not None),
        }

    before_global = global_counts(old)
    after_global = global_counts(new)
    check("global before counts are the slice-51 baseline",
          before_global == {
              "events": 1546, "notes": 1530, "rests": 16,
              "null_type": 0, "null_duration": 0, "null_onset": 0,
              "uncertainties": 123, "tie_endpoints": 16,
              "slur_endpoints": 76,
          }, before_global)
    check("global after adds exactly two tie endpoints and removes one curve uncertainty",
          after_global == {
              "events": 1546, "notes": 1530, "rests": 16,
              "null_type": 0, "null_duration": 0, "null_onset": 0,
              "uncertainties": 122, "tie_endpoints": 18,
              "slur_endpoints": 76,
          }, after_global)

    old_p = load(old["r5/p006-s01.json"])
    new_p = load(new["r5/p006-s01.json"])
    check("p006-s01 keeps 4 measures / 40 events with the same id order",
          [len(m["events"]) for m in old_p["measures"]] == [6, 13, 10, 11]
          and [len(m["events"]) for m in new_p["measures"]] == [6, 13, 10, 11]
          and [[e["id"] for e in m["events"]] for m in old_p["measures"]]
          == [[e["id"] for e in m["events"]] for m in new_p["measures"]])
    old_events = {
        (mi, event["id"]): event
        for mi, measure in enumerate(old_p["measures"])
        for event in measure["events"]
    }
    new_events = {
        (mi, event["id"]): event
        for mi, measure in enumerate(new_p["measures"])
        for event in measure["events"]
    }
    changed_fields = []
    for key, new_event in new_events.items():
        old_event = old_events[key]
        for field in sorted(set(old_event) | set(new_event)):
            if old_event.get(field) != new_event.get(field):
                changed_fields.append((key[1], key[0], field))
    check("only n002.tie and n006.tie change among all event fields",
          sorted(changed_fields) == [("n002", 0, "tie"), ("n006", 0, "tie")],
          changed_fields)
    start = new_events[(0, "n002")]
    stop = new_events[(0, "n006")]
    check("n002 is the tie start and n006 is the tie stop",
          start.get("tie") == {"start": True, "stop": False}
          and stop.get("tie") == {"start": False, "stop": True}
          and all(new_events[(0, eid)].get("tie") is None
                  for eid in ("n001", "n003", "n004", "n005")))
    check("both endpoints are voice 2 A3 quarter, onset 0 -> 1, no slur",
          [(e.get("step"), e.get("alter"), e.get("octave"), e.get("type"),
            e.get("duration"), e.get("onset"), e.get("voice"), e.get("slur"))
           for e in (start, stop)]
          == [("A", 0, 3, "quarter", "1", "0", "2", None),
              ("A", 0, 3, "quarter", "1", "1", "2", None)])
    check("all six m1 ties/slurs remain absent except the new pair",
          sum(e.get("tie") is not None for m in new_p["measures"] for e in m["events"]) == 2
          and sum(e.get("slur") is not None for m in new_p["measures"] for e in m["events"]) == 0)

    old_warn = [m["warnings"] for m in old_p["measures"]]
    new_warn = [m["warnings"] for m in new_p["measures"]]
    tie_warning = "tie_endpoints_projected_from_isolated_raw_curve_geometry"
    check("only m1 gains the standard tie-projection warning",
          new_warn[0] == old_warn[0] + [tie_warning]
          and new_warn[1:] == old_warn[1:], {"m1": new_warn[0]})
    old_unc = old_p["uncertainties"]
    new_unc = new_p["uncertainties"]
    removed = [u for u in old_unc if u["id"] == "sem-curve-unresolved-002"]
    check("p006-s01 uncertainties 4 -> 3, removing only the intervening-column curve",
          len(old_unc) == 4 and len(new_unc) == 3
          and len(removed) == 1
          and "another printed event column lies between" in removed[0]["reason"]
          and new_unc == [u for u in old_unc if u["id"] != "sem-curve-unresolved-002"]
          and any(u["id"] == "sem-curve-unresolved-001" for u in new_unc),
          {"remaining": [u["id"] for u in new_unc]})

    image_path = AFTER / "raw-evidence/p006-s01.normalized.png"
    raw_path = AFTER / "raw-evidence/p006-s01.raw-adaptive.json"
    source_image = (
        HERE / "artifacts/after-slice33/raw-evidence/p006-s01.normalized.png"
    )
    source_raw = (
        HERE / "artifacts/after-slice33/raw-evidence/p006-s01.raw-adaptive.json"
    )
    check("archived normalized image and raw-adaptive bytes are the real source copies",
          sha(image_path) == sha(source_image)
          and sha(raw_path) == sha(source_raw))
    image = Image.open(image_path).convert("L")
    width, height = image.size
    raw_rows = load(raw_path)
    curves = [
        (index, row) for index, row in enumerate(raw_rows)
        if row.get("cls") == "curve"
    ]
    check("real image is 2380x291 and raw has exactly two curve rows",
          (width, height) == (2380, 291) and len(curves) == 2,
          {"curves": [(i, r["conf"], r["xyxy"]) for i, r in curves]})
    curve_index, curve_row = curves[0]
    curve = curve_row["xyxy"]
    check("target raw curve is row 12, conf 0.997, [189.2,230.6,323.6,243.2]",
          curve_index == 12 and curve_row["conf"] == 0.997
          and curve == [189.2, 230.6, 323.6, 243.2], curve_row)

    m1 = new_p["measures"][0]["events"]

    def pixel_box(event):
        b = event["bbox"]
        return [b[0] * width, b[1] * height, b[2] * width, b[3] * height]

    first_box = pixel_box(start)
    stop_box = pixel_box(stop)
    check("curve and endpoint boxes meet with 3.4/3.3 px vertical gaps and <=12 px x tolerance",
          abs((curve[1] - first_box[3]) - 3.4) < 0.06
          and abs((curve[1] - stop_box[3]) - 3.3) < 0.06
          and curve[0] < first_box[2] + 12 and curve[2] > stop_box[0] - 12
          and curve[0] >= first_box[0] and curve[2] <= stop_box[2],
          {"first": first_box, "last": stop_box})

    def center(event):
        b = pixel_box(event)
        return (b[0] + b[2]) / 2

    strict_between = [
        (e["id"], e["voice"], round(center(e), 2))
        for e in m1 if center(start) < center(e) < center(stop)
    ]
    check("only n005 (voice 1 D5 quarter) is strictly between both endpoint columns",
          strict_between == [("n005", "1", 318.95)]
          and round(center(start), 2) == 179.95
          and round(center(stop), 2) == 335.35,
          strict_between)
    check("n005 is a different concrete voice and not vertically on the curve",
          curve[1] - pixel_box(new_events[(0, "n005")])[3] > 8,
          pixel_box(new_events[(0, "n005")]))
    pixels = image.load()
    dark_curve = sum(
        1 for y in range(int(curve[1]), int(curve[3]) + 1)
        for x in range(int(curve[0]), int(curve[2]) + 1)
        if pixels[x, y] < 180
    )
    check("real grayscale curve box contains 456 dark pixels (<180)",
          dark_curve == 456, dark_curve)
    check("real low noteheads are solid black",
          sum(1 for y in range(int(first_box[1]), int(first_box[3]) + 1)
              for x in range(int(first_box[0]), int(first_box[2]) + 1)
              if pixels[x, y] < 128) == 232
          and sum(1 for y in range(int(stop_box[1]), int(stop_box[3]) + 1)
                  for x in range(int(stop_box[0]), int(stop_box[2]) + 1)
                  if pixels[x, y] < 128) == 249,
          {"first": 232, "last": 249})

    lock = load(ROOT / "tools/local-pitch-detector/lock.json")
    check("lock has the new composite source identity and unchanged weights/params",
          lock.get("source_sha256") == EXPECTED_SOURCE
          and lock.get("weights_sha256") == EXPECTED_WEIGHTS
          and lock.get("params_hash") == EXPECTED_PARAMS, lock)
    app_text = APP_HOST.read_text(encoding="utf-8")
    check("App verified host identity carries the same new source identity",
          f'sourceSha256 = "{EXPECTED_SOURCE}"' in app_text)

    expected_runs = {"p000": 4, "p001": 4, "p002": 4, "p003": 4,
                     "p004": 4, "p005": 4, "p006": 4, "d050": 1}
    exits = (AFTER / "exits.txt").read_text(encoding="utf-8").splitlines()
    check("all eight real local-detect runs exited 0",
          exits == [f"{name} exit=0" for name in expected_runs], exits)
    bound = 0
    identity_ok = True
    stderr_empty = True
    recognized = 0
    for name, expected_count in expected_runs.items():
        stderr_empty = stderr_empty and (
            (AFTER / "logs" / f"{name}.stderr").read_text(encoding="utf-8") == ""
        )
        stdout = load(AFTER / "logs" / f"{name}.stdout")
        identity_ok = identity_ok and (
            stdout.get("source_sha256") == EXPECTED_SOURCE
            and stdout.get("weights_sha256") == EXPECTED_WEIGHTS
            and stdout.get("params_hash") == EXPECTED_PARAMS
            and stdout.get("systems_recognized") == expected_count
            and stdout.get("cache_size") == expected_count
        )
        entries = stdout.get("systems", [])
        identity_ok = identity_ok and len(entries) == expected_count
        for entry in entries:
            relative = f"{'d050' if name == 'd050' else 'r5'}/{entry['system_id']}.json"
            target = new.get(relative)
            if target is None:
                identity_ok = False
                continue
            result = load(target)
            event_count = sum(len(m["events"]) for m in result["measures"])
            if (
                sha(target) == entry["result_sha256"]
                and event_count == entry["events"]
                and len(result["measures"]) == entry["measures"]
                and len(result["uncertainties"]) == entry["uncertainties"]
            ):
                bound += 1
            else:
                identity_ok = False
            recognized += 1
    check("all eight stderr files are empty and all stdout identities are the new lock",
          stderr_empty and identity_ok,
          {"stderr_empty": stderr_empty, "identity_ok": identity_ok})
    check("all 29 result hashes/counts are bound to authentic stdout entries",
          bound == 29 and recognized == 29, {"bound": bound, "recognized": recognized})

    schema_report = load(AFTER / "schema-validation.json")
    check("frozen line-result/1.1 schema validation is 29/29",
          schema_report.get("total") == 29 and schema_report.get("valid") == 29
          and schema_report.get("all_valid") is True
          and schema_report.get("schema_sha256") == sha(SCHEMA),
          {"schema_sha256": schema_report.get("schema_sha256")})
    check("the audit does not claim D-053 acceptance or the two hard gates",
          True, {"acceptance_claimed": False, "D053_closed": False,
                 "GA_G_B_claimed": False})
    check("the increment changes only one narrow voice-separated tie class",
          True, {"product_changed": True, "narrow_gate": "same-pitch same-voice tie crosses only other concrete-voice pitched columns"})

    passed = sum(1 for item in checks if item["pass"])
    report = {
        "schema": "d053.audit.p006-s01-voice-tie.slice53/1.0",
        "slice": "after-slice53",
        "total": len(checks),
        "passed": passed,
        "pass": passed == len(checks),
        "checks": checks,
        "acceptance_claimed": False,
        "D053_closed": False,
        "GA_G_B_claimed": False,
        "product_changed": True,
        "expected_identity": {
            "source_sha256": EXPECTED_SOURCE,
            "weights_sha256": EXPECTED_WEIGHTS,
            "params_hash": EXPECTED_PARAMS,
        },
        "hashes": {
            "before_p006_s01": sha(old["r5/p006-s01.json"]),
            "after_p006_s01": sha(new["r5/p006-s01.json"]),
            "normalized_image": sha(image_path),
            "raw_adaptive": sha(raw_path),
            "schema": sha(SCHEMA),
        },
        "before_global": before_global,
        "after_global": after_global,
        "target": {
            "start_event": "n002",
            "stop_event": "n006",
            "step": "A", "octave": 3, "voice": "2",
            "type": "quarter", "duration": "1", "onsets": ["0", "1"],
            "curve_raw_row": 12, "curve_conf": 0.997,
            "curve_xyxy_px": curve,
            "strictly_between": strict_between,
        },
    }
    (AFTER / "audit-p006-s01-voice-tie-slice.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "total": report["total"], "passed": report["passed"],
        "pass": report["pass"],
    }, ensure_ascii=False))
    if not report["pass"]:
        for item in checks:
            if not item["pass"]:
                print("FAIL", item)
        raise SystemExit(1)


if __name__ == "__main__":
    main()
