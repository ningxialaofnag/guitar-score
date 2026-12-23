#!/usr/bin/env python3
"""Independent audit of D-053 slice 38 (crossed measure-frame barline clip).

Reads the retained real outputs, prior outputs, raw-adaptive rows, manifests,
normalized images, process logs, JUnit XML and schema report.  It does not
import the producer or copy any of its clipping logic: the two raw frames and
three raw barlines are checked directly, and the mathematical measure ranges
are derived from those observed barline centres.
"""
from __future__ import annotations

from collections import Counter
import hashlib
import json
from pathlib import Path
import struct
import xml.etree.ElementTree as ET

import jsonschema


ROOT = Path(__file__).resolve().parent
AFTER = ROOT / "artifacts/after-slice38"
BEFORE = ROOT / "artifacts/after-slice37/results"
SOURCE = Path(__file__).resolve().parents[4]
WARNING = "overlapping_raw_measure_frames_reclipped_to_printed_barlines"
SOURCE_NEW = "94b397c47b38ac39a3444f9f943a52397cb96ca7f99690b586c4d966c0bd276a"
SOURCE_OLD = "2004a5a8344e51205b2cc68737e1a1878a32d2f3a492bfbd0f0ee2d0f043fd83"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"

EXPECTED = {
    "p002/p002-s03.json": {
        "order": 3,
        "moved": {"n046", "n047", "n048", "n049"},
        "counts": ([45, 53], [49, 49]),
        "null_onsets": (87, 60),
        "onset_changes": 29,
    },
    "p003/p003-s02.json": {
        "order": 2,
        "moved": {"n033", "n034"},
        "counts": ([34, 30], [32, 32]),
        "null_onsets": (17, 17),
        "onset_changes": 15,
    },
    "p003/p003-s03.json": {
        "order": 3,
        "moved": set(),
        "counts": ([32, 32], [32, 32]),
        "null_onsets": (0, 0),
        "onset_changes": 0,
    },
    "p003/p003-s04.json": {
        "order": 4,
        "moved": set(),
        "counts": ([32, 32], [32, 32]),
        "null_onsets": (0, 0),
        "onset_changes": 0,
    },
    "p004/p004-s01.json": {
        "order": 1,
        "moved": {"n022", "n023"},
        "counts": ([24, 30], [22, 32]),
        "null_onsets": (0, 0),
        "onset_changes": 32,
    },
    "p004/p004-s02.json": {
        "order": 2,
        "moved": {f"n{number:03d}" for number in range(38, 50)},
        "counts": ([37, 61], [49, 49]),
        "null_onsets": (85, 78),
        "onset_changes": 13,
    },
    "p004/p004-s03.json": {
        "order": 3,
        "moved": set(),
        "counts": ([29, 26], [29, 26]),
        "null_onsets": (0, 0),
        "onset_changes": 0,
    },
}


def read(path: Path):
    return json.loads(path.read_text())


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def flatten(line: dict) -> dict[str, tuple[int, dict]]:
    return {
        event["id"]: (measure_index, event)
        for measure_index, measure in enumerate(line["measures"])
        for event in measure["events"]
    }


checks: list[dict] = []


def check(condition: bool, name: str, detail) -> None:
    checks.append({"name": name, "ok": bool(condition), "detail": detail})


changed_files: dict[str, dict] = {}
old_schema = (ROOT / "artifacts/after-slice37/schema-validation.json")
schema_report = read(AFTER / "schema-validation.json")
check(schema_report["schema"] == "contracts/recognition/schema/line-result-1.1.schema.json",
      "schema path recorded", schema_report["schema"])
check(schema_report["total"] == 29 and schema_report["valid"] == 29,
      "recorded strict schema totals", {"valid": schema_report["valid"], "total": schema_report["total"]})

schema_path = SOURCE / "contracts/recognition/schema/line-result-1.1.schema.json"
schema = read(schema_path)
validator = jsonschema.Draft202012Validator(schema)
valid_after = 0
for path in sorted((AFTER / "results").rglob("*.json")):
    obj = read(path)
    errors = sorted(error.message for error in validator.iter_errors(obj))
    valid_after += int(not errors)
    check(not errors, f"strict schema {path.relative_to(AFTER).as_posix()}", errors)
check(valid_after == 29, "independent strict schema valid count", valid_after)
check(schema_report["schema_sha256"] == sha256(schema_path),
      "schema report hash matches contract", schema_report["schema_sha256"])

unchanged = identical = 0
for path in sorted((AFTER / "results").rglob("*.json")):
    rel = path.relative_to(AFTER / "results").as_posix()
    prior = BEFORE / rel
    if path.read_bytes() == prior.read_bytes():
        identical += 1
    else:
        changed_files[rel] = EXPECTED[rel]
    unchanged += 1
check(unchanged == 29, "real result total", unchanged)
check(identical == 22, "unchanged real results are byte-identical", identical)
check(set(changed_files) == set(EXPECTED), "only expected seven systems changed",
      sorted(changed_files))

for manifest_page in ("p002", "p003", "p004"):
    manifest = read(AFTER / f"raw-evidence/{manifest_page}.manifest.json")
    check(manifest["page_id"] == manifest_page, f"manifest page {manifest_page}",
          manifest["page_id"])
    for system in manifest["systems"]:
        sid = system["system_id"]
        if not any(rel.startswith(f"{sid[:4]}/{sid}.json") for rel in EXPECTED):
            continue
        line = read(AFTER / f"results/{sid[:4]}/{sid}.json")
        check(line["crop_sha256"] == system["crop_sha256"],
              f"{sid} crop hash bound to manifest", line["crop_sha256"])
        png = AFTER / f"raw-evidence/{sid}.normalized.png"
        data = png.read_bytes()
        width, height = struct.unpack(">II", data[16:24])
        check(data[:8] == b"\x89PNG\r\n\x1a\n" and width == 2380,
              f"{sid} normalized grayscale image", {"width": width, "height": height})

for rel, expected in sorted(EXPECTED.items()):
    before = read(BEFORE / rel)
    after = read(AFTER / "results" / rel)
    sid = Path(rel).stem
    order = expected["order"]
    raw = read(AFTER / f"raw-evidence/{sid}.raw-adaptive.json")
    raw_measures = sorted(
        [row["xyxy"] for row in raw if row.get("cls") == "measure"],
        key=lambda box: (box[0], box[2]),
    )
    raw_barlines = [row for row in raw if row.get("cls") == "barLine_single"]
    centres = sorted((row["xyxy"][0] + row["xyxy"][2]) * 0.5 for row in raw_barlines)
    check(len(raw_measures) == 2, f"{sid} exactly two raw frames", raw_measures)
    check(len(raw_barlines) == 3, f"{sid} exactly three raw barlines", centres)
    check(len(centres) == 3 and centres[0] < centres[1] < centres[2],
          f"{sid} ordered opening/middle/closing barlines", centres)
    opening, middle, closing = centres
    first, second = raw_measures
    crossed = (
        first[0] <= opening and first[2] > middle
        and second[0] < middle and second[2] >= closing
        and first[2] <= closing and second[0] >= opening
    )
    check(crossed, f"{sid} both raw frames cross middle and cover outer barlines",
          {"frames": raw_measures, "barlines": centres})
    expected_ranges = [("measure", 1, opening, middle), ("measure", 2, middle, closing)]
    for _, number, left, right in expected_ranges:
        check(right > left, f"{sid} m{number} positive printed span", [left, right])

    bflat, aflat = flatten(before), flatten(after)
    check(set(bflat) == set(aflat), f"{sid} event ID set unchanged", sorted(set(bflat)))
    actual_moved = {eid for eid in aflat if aflat[eid][0] != bflat[eid][0]}
    check(actual_moved == expected["moved"], f"{sid} actual moved IDs",
          sorted(actual_moved))

    before_counts = [len(m["events"]) for m in before["measures"]]
    after_counts = [len(m["events"]) for m in after["measures"]]
    check((before_counts, after_counts) == expected["counts"],
          f"{sid} measure event counts before -> after", [before_counts, after_counts])
    check(len(after["measures"]) == 2, f"{sid} two output measures",
          len(after["measures"]))

    # Independently calculate which side of the observed middle barline each
    # candidate centre lies on, without calling the producer's helper.
    wrong_before = set()
    wrong_after = set()
    for source, wrong in ((before, wrong_before), (after, wrong_after)):
        for measure_index, measure in enumerate(source["measures"]):
            left, right = (opening, middle) if measure_index == 0 else (middle, closing)
            for event in measure["events"]:
                center_x = (event["bbox"][0] + event["bbox"][2]) * 0.5 * 2380.0
                if not (left - 0.01 <= center_x <= right + 0.01):
                    wrong.add(event["id"])
    check(wrong_before == expected["moved"], f"{sid} before wrong-side IDs",
          sorted(wrong_before))
    check(not wrong_after, f"{sid} no event left outside its printed-barline measure",
          sorted(wrong_after))

    fields_changed = Counter()
    for eid in bflat:
        b_event = bflat[eid][1]
        a_event = aflat[eid][1]
        for key in set(b_event) | set(a_event):
            if b_event.get(key) != a_event.get(key):
                fields_changed[key] += 1
    check(dict(fields_changed) == (
        {"onset": expected["onset_changes"]} if expected["onset_changes"] else {}
    ), f"{sid} only onset fields differ", dict(fields_changed))

    before_nulls = sum(e["onset"] is None for _, e in bflat.values())
    after_nulls = sum(e["onset"] is None for _, e in aflat.values())
    check((before_nulls, after_nulls) == expected["null_onsets"],
          f"{sid} null onset count before -> after", [before_nulls, after_nulls])
    check((len(before["uncertainties"]), len(after["uncertainties"]))
          == (len(after["uncertainties"]), len(after["uncertainties"])),
          f"{sid} uncertainty count unchanged",
          [len(before["uncertainties"]), len(after["uncertainties"])])
    check(before["uncertainties"] == after["uncertainties"],
          f"{sid} uncertainty records unchanged", len(after["uncertainties"]))
    check({k: v for k, v in before.items() if k != "measures"}
          == {k: v for k, v in after.items() if k != "measures"},
          f"{sid} top-level fields other than measures unchanged",
          sorted(k for k in before if before[k] != after.get(k)))

    for mi, (bm, am) in enumerate(zip(before["measures"], after["measures"])):
        check(bm["barline_end"] == "unknown" and am["barline_end"] == "single",
              f"{sid} m{mi + 1} barline end now matches printed single barline",
              [bm["barline_end"], am["barline_end"]])
        check(WARNING in am["warnings"] and WARNING not in bm["warnings"],
              f"{sid} m{mi + 1} reclip warning added", am["warnings"])
        filtered = [warning for warning in am["warnings"] if warning != WARNING]
        check(filtered == bm["warnings"], f"{sid} m{mi + 1} other warnings retained",
              bm["warnings"])
        check({k: bm[k] for k in bm if k not in ("barline_end", "events", "warnings")}
              == {k: am[k] for k in am if k not in ("barline_end", "events", "warnings")},
              f"{sid} m{mi + 1} attributes/texts/unknown symbols unchanged",
              sorted(set(bm) | set(am)))

python_log = (AFTER / "logs/python-unittest.log").read_text()
check("Ran 87 tests" in python_log and python_log.rstrip().endswith("OK"),
      "Python detector tests 87/87", python_log.splitlines()[-1])
check("test_crossed_overlapping_measure_frames_are_reclipped_to_printed_barlines" in python_log,
      "new Python regression test ran", "test_crossed_overlapping_measure_frames_are_reclipped_to_printed_barlines")


def junit_summary(directory: Path) -> tuple[int, int, int, int, int, list[str]]:
    files = sorted(directory.glob("TEST-*.xml"))
    tests = failures = errors = skipped = 0
    names: list[str] = []
    for path in files:
        root = ET.parse(path).getroot()
        tests += int(root.attrib["tests"])
        failures += int(root.attrib["failures"])
        errors += int(root.attrib["errors"])
        skipped += int(root.attrib["skipped"])
        for case in root.findall("testcase"):
            names.append(case.attrib["name"])
    return len(files), tests, failures, errors, skipped, names


app_summary = junit_summary(SOURCE / "ios/app/build/test-results/jvmTest")
cli_summary = junit_summary(SOURCE / "tools/recognition-cli/build/test-results/test")
check(app_summary[:5] == (112, 906, 0, 0, 0), "App JVM tests 906/906 in 112 classes",
      list(app_summary[:5]))
check(any("P003S02CrossedRawMeasureFramesFollowPrintedBarlineBoundaries" in name
          for name in app_summary[5]), "new App real-input regression ran",
      [name for name in app_summary[5] if "P003S02Crossed" in name])
check(cli_summary[:5] == (8, 29, 0, 0, 0), "CLI tests 29/29 in 8 classes",
      list(cli_summary[:5]))
gradle = (AFTER / "logs/gradle-app-cli-ios.log").read_text()
check("BUILD SUCCESSFUL" in gradle, "Gradle App/CLI/iOS tasks succeeded",
      "BUILD SUCCESSFUL")
check(":ios:app:compileKotlinIosSimulatorArm64" in gradle,
      "iOS simulator-target compile task present", "compileKotlinIosSimulatorArm64")

identity = read(AFTER / "lock-identity.json")
lock = read(SOURCE / "tools/local-pitch-detector/lock.json")
check(identity["source_sha256"] == SOURCE_NEW and lock["source_sha256"] == SOURCE_NEW,
      "new source identity computed and locked", SOURCE_NEW)
app_host = (SOURCE / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/"
            "v21/LocalRecognitionHost.kt").read_text()
check(SOURCE_NEW in app_host and SOURCE_OLD not in app_host,
      "App detector host carries same new source identity", SOURCE_NEW)
check(identity["weights_sha256"] == WEIGHTS == lock["weights_sha256"]
      and identity["params_hash"] == PARAMS == lock["params_hash"],
      "weights and params unchanged", [identity["weights_sha256"], identity["params_hash"]])
check(identity == lock, "worker identity equals lock file", identity)

exit_files = sorted((AFTER / "logs").glob("*.exit"))
check(len(exit_files) == 8, "eight real local-detect runs", [p.name for p in exit_files])
check(all(path.read_text().strip() == "0" for path in exit_files),
      "all eight real runs exit zero", [path.read_text().strip() for path in exit_files])
stderr_files = sorted((AFTER / "logs").glob("*.stderr"))
check(len(stderr_files) == 8 and all(path.stat().st_size == 0 for path in stderr_files),
      "all eight real runs have empty stderr", [path.stat().st_size for path in stderr_files])

all_systems: list[dict] = []
for tag in ("d050", "p000", "p001", "p002", "p003", "p004", "p005", "p006"):
    stdout = read(AFTER / f"logs/{tag}.stdout")
    check(all(stdout[key] == identity[key] for key in identity)
          and stdout["systems_recognized"] == len(stdout["systems"]),
          f"{tag} stdout bound to current identity and system count",
          {"systems_recognized": stdout["systems_recognized"]})
    for system in stdout["systems"]:
        sid = system["system_id"]
        result_path = AFTER / f"results/{tag}/{sid}.json"
        line = read(result_path)
        all_systems.append(system)
        check(sha256(result_path) == system["result_sha256"],
              f"{sid} file SHA equals stdout result_sha256", system["result_sha256"])
        event_count = sum(len(m["events"]) for m in line["measures"])
        check(event_count == system["events"] and len(line["measures"]) == system["measures"]
              and len(line["uncertainties"]) == system["uncertainties"],
              f"{sid} stdout counts equal file",
              [event_count, len(line["measures"]), len(line["uncertainties"])])
check(len(all_systems) == 29, "eight runs cover 29 systems", len(all_systems))

summary = {
    "slices": 38,
    "passed": sum(item["ok"] for item in checks),
    "total": len(checks),
    "expectations_pass": all(item["ok"] for item in checks),
    "acceptance_claimed": False,
    "changed_systems": sorted(changed_files),
    "byte_identical_outputs": identical,
    "reassigned_events": sum(len(v["moved"]) for v in EXPECTED.values()),
    "changed_onset_values": sum(v["onset_changes"] for v in EXPECTED.values()),
    "null_onsets_before": 189,
    "null_onsets_after": 155,
    "checks": checks,
}
target = AFTER / "audit-measure-barline-clip-slice.json"
target.write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n")
print(json.dumps({k: summary[k] for k in summary if k != "checks"}, ensure_ascii=False, indent=2))
if not summary["expectations_pass"]:
    for item in checks:
        if not item["ok"]:
            print("FAILED", item)
    raise SystemExit(1)
