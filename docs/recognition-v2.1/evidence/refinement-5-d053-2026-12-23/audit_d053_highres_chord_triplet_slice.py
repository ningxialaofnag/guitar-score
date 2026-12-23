#!/usr/bin/env python3
"""Independent audit for D-053 slice 45 (p002-s03 highres chord triplets).

This audit does not import the semantic producer. It independently reads the
archived real raw detector rows, the real candidate-group slice, normalized
grayscale pixels, previous and current real LineResult files, real-run logs,
strict schema, JUnit XML, and the identity locks. It makes no D-053 acceptance,
full-score accuracy, G-A or G-B claim.
"""
from __future__ import annotations

from collections import Counter, defaultdict
from fractions import Fraction
import glob
import hashlib
import json
import math
from pathlib import Path
import xml.etree.ElementTree as ET

import jsonschema
from PIL import Image


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice45"
PREV = HERE / "artifacts/after-slice44/results"
RAW = AFTER / "raw-evidence"
OLD = "f5482e83dd10b197e9ef9bde1650ad6245afa10bfa77a4bc4ede69c722fbdf3b"
NEW = "26464a0913ddff8accbb1e23003a4b381844e59c293b256133dd052141150343"
WEIGHTS = "0d62838efdc9d1c82d16dd97c7bcacb04968dc803f9bb4165b830e5e913822cd"
PARAMS = "20a813f4d606ea92807ab942a21a67f3484aef46efd374780aee37cf2b329b55"
CHORD_WARNING = (
    "beamed_chord_triplet_durations_reconciled_from_printed_3_and_unique_three_column_beams"
)
SIBLING_WARNING = (
    "beamed_chord_triplets_and_missing_members_recovered_from_same_column_sibling_"
    "and_pixel_verified_three_bar_beams_with_printed_3"
)
DERIVED_WARNING = (
    "time_signature_derived_from_uniform_detected_durations_not_printed"
)
MISSING_IDS = {"n011", "n029", "n035", "n041", "n047", "n078", "n084", "n096"}
CHANGED_FIELDS = {"type", "duration", "onset", "voice", "tuplet"}


checks: list[dict[str, object]] = []


def check(name: str, condition: bool, detail=None) -> None:
    checks.append({"name": name, "pass": bool(condition), "detail": detail})


def read(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def events(doc):
    return [event for measure in doc["measures"] for event in measure["events"]]


def by_id(doc):
    return {event["id"]: event for event in events(doc)}


def global_counts(results: Path):
    total = null_type = null_duration = null_onset = 0
    for path in sorted(results.rglob("*.json")):
        doc = read(path)
        for measure in doc["measures"]:
            for event in measure["events"]:
                total += 1
                null_type += event.get("type") is None
                null_duration += event.get("duration") is None
                null_onset += event.get("onset") is None
    return total, null_type, null_duration, null_onset


# ---------------------------------------------------------------------------
# Previous/current outputs, strict schema, and exact change accounting.
# ---------------------------------------------------------------------------
old_files = sorted(p.relative_to(PREV).as_posix() for p in PREV.rglob("*.json"))
new_results = AFTER / "results"
new_files = sorted(p.relative_to(new_results).as_posix() for p in new_results.rglob("*.json"))
check("29_old_and_29_new_real_outputs_present", len(old_files) == 29 and len(new_files) == 29,
      {"old": len(old_files), "new": len(new_files)})
identical = sorted(
    rel for rel in new_files
    if rel in old_files and (PREV / rel).read_bytes() == (new_results / rel).read_bytes()
)
changed = sorted(set(new_files) - set(identical))
check("28_of_29_real_outputs_byte_identical_only_p002_s03_changed",
      len(identical) == 28 and changed == ["p002/p002-s03.json"],
      {"byte_identical": len(identical), "changed": changed})

schema_path = ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"
schema = read(schema_path)
validator = jsonschema.Draft202012Validator(schema)
schema_errors = {}
for rel in new_files:
    errors = list(validator.iter_errors(read(new_results / rel)))
    if errors:
        schema_errors[rel] = [error.message for error in errors]
check("29_of_29_real_outputs_pass_strict_line_result_1_1_schema",
      not schema_errors and len(new_files) == 29,
      {"valid": len(new_files) - len(schema_errors), "total": len(new_files)})
check("schema_sha256_is_the_reviewed_frozen_schema_digest",
      sha(schema_path) == "da81a1940e9b5a4948085c6f6e91237c0267e25cff0127f5bd6da353b1255c0e")

old_p2 = read(PREV / "p002/p002-s03.json")
new_p2 = read(new_results / "p002/p002-s03.json")
old_events, new_events = events(old_p2), events(new_p2)
old_by_id, new_by_id = by_id(old_p2), by_id(new_p2)
check("changed_system_keeps_the_same_98_event_ids_reordered_by_actual_onsets",
      {e["id"] for e in old_events} == {e["id"] for e in new_events}
      and len(new_events) == 98
      and [e["id"] for e in old_events] != [e["id"] for e in new_events])

field_changes = Counter()
for eid in old_by_id:
    for field in set(old_by_id[eid]) | set(new_by_id[eid]):
        if old_by_id[eid].get(field) != new_by_id[eid].get(field):
            field_changes[field] += 1
check("p002_s03_changes_only_five_rhythmic_fields_with_exact_counts",
      dict(field_changes) == {"type": 9, "duration": 98, "onset": 92, "voice": 8, "tuplet": 98},
      dict(field_changes))
non_rhythm_equal = all(
    {k: v for k, v in old_by_id[eid].items() if k not in CHANGED_FIELDS}
    == {k: v for k, v in new_by_id[eid].items() if k not in CHANGED_FIELDS}
    for eid in old_by_id
)
check("p002_s03_pitch_bbox_confidence_dots_grace_and_relationships_unchanged",
      non_rhythm_equal)

current_counts = (len(new_events), sum(e.get("type") is None for e in new_events),
                  sum(e.get("duration") is None for e in new_events),
                  sum(e.get("onset") is None for e in new_events))
old_p2_counts = (len(old_events), sum(e.get("type") is None for e in old_events),
                 sum(e.get("duration") is None for e in old_events),
                 sum(e.get("onset") is None for e in old_events))
check("p002_s03_null_type_8_to_0_null_duration_8_to_0_null_onset_60_to_0",
      old_p2_counts == (98, 8, 8, 60) and current_counts == (98, 0, 0, 0),
      {"old": old_p2_counts, "new": current_counts})
global_old, global_new = global_counts(PREV), global_counts(new_results)
check("global_events_remain_1543_and_nulls_drop_by_exact_8_8_60",
      global_old == (1543, 13, 13, 138) and global_new == (1543, 5, 5, 78),
      {"old_total_type_duration_onset": global_old,
       "new_total_type_duration_onset": global_new})
null_field_systems = sorted(
    path.relative_to(new_results).as_posix()
    for path in new_results.rglob("*.json")
    if any(e.get("type") is None or e.get("duration") is None or e.get("onset") is None
           for m in read(path)["measures"] for e in m["events"])
)
check("p004_s02_remains_the_only_system_with_null_fields",
      null_field_systems == ["p004/p004-s02.json"], null_field_systems)

all_new = events(new_p2)
check("all_98_p002_s03_events_now_have_the_pixel_proven_32nd_triplet_fields",
      all(
          e["type"] == "32nd" and e["duration"] == "1/12" and e["voice"] == "1"
          and e.get("tuplet") == {"actual": 3, "normal": 2}
          and isinstance(e.get("onset"), str) and e.get("dots") == 0
          and e.get("grace") is False and e.get("rest") is False
          for e in all_new
      ))
check("the_eight_missing_raw_row_events_are_exactly_the_old_null_type_ids",
      {e["id"] for e in old_events if e.get("type") is None} == MISSING_IDS)
check("old_raw_64th_n076_now_follows_the_three_bar_pixel_beam_as_32nd",
      old_by_id["n076"]["type"] == "64th" and new_by_id["n076"]["type"] == "32nd"
      and new_by_id["n076"]["duration"] == "1/12")

measure_summaries = []
for mi, measure in enumerate(new_p2["measures"], 1):
    items = measure["events"]
    onsets = sorted({Fraction(e["onset"]) for e in items})
    expected = [Fraction(i, 12) for i in range(24)]
    ends = [Fraction(e["onset"]) + Fraction(e["duration"]) for e in items]
    onset_members = Counter(e["onset"] for e in items)
    measure_summaries.append({
        "measure": mi, "events": len(items), "distinct_onsets": len(onsets),
        "max_end": str(max(ends)), "first_onset_members": onset_members.get("0"),
    })
    check(f"p002_s03_measure_{mi}_has_49_events_24_twelfth_onsets_and_ends_at_two",
          len(items) == 49 and onsets == expected and min(ends) >= 0
          and max(ends) == Fraction(2) and onset_members.get("0") == 3
          and all(onset_members[str(o)] == 2 for o in expected[1:]))
    check(f"p002_s03_measure_{mi}_keeps_chord_and_sibling_warnings_and_derives_two_four",
          CHORD_WARNING in measure["warnings"] and SIBLING_WARNING in measure["warnings"]
          and DERIVED_WARNING in measure["warnings"]
          and "time_signature_not_observed_in_this_crop_retained_line_default"
          not in measure["warnings"])
check("p002_s03_top_level_time_is_explicitly_derived_2_4_not_printed_meter",
      new_p2["time"] == {"beats": 2, "beat_type": 4})

old_unc = [u["id"] for u in old_p2["uncertainties"]]
new_unc = [u["id"] for u in new_p2["uncertainties"]]
check("p002_s03_uncertainties_keep_8_missing_rows_and_key_fallback_and_switch_time_state",
      len(old_unc) == len(new_unc) == 10
      and [u["id"] for u in new_p2["uncertainties"] if u["id"].startswith("sem-missing-")]
      == [f"sem-missing-{i:03d}" for i in range(1, 9)]
      and "sem-time-derived-001" in new_unc and "sem-time-fallback-001" not in new_unc
      and "sem-key-fallback-001" in new_unc)
missing_by_id = {u["event_id"]: u for u in new_p2["uncertainties"]
                 if u["id"].startswith("sem-missing-")}
check("all_8_missing_raw_rows_stay_visible_with_sibling_and_pixel_beam_reason",
      set(missing_by_id) == MISSING_IDS
      and all("pixel-verified three-bar beam groups" in u["reason"]
              and "same-column raw-backed chord sibling" in u["reason"]
              for u in missing_by_id.values()))

# ---------------------------------------------------------------------------
# Real runs, identity locks, tests.
# ---------------------------------------------------------------------------
run_dirs = {"p000": "p000", "p001": "p001", "p002": "p002", "p003": "p003",
            "p004": "p004", "p005": "p005", "p006": "p006", "d050": "d050"}
bound_records = 0
run_ok = True
for name, subdir in run_dirs.items():
    run_ok = run_ok and (AFTER / "logs" / f"{name}.exit").read_text().strip() == "0"
    run_ok = run_ok and (AFTER / "logs" / f"{name}.stderr").stat().st_size == 0
    run = read(AFTER / "logs" / f"{name}.stdout")
    run_ok = run_ok and run["source_sha256"] == NEW
    run_ok = run_ok and run["weights_sha256"] == WEIGHTS
    run_ok = run_ok and run["params_hash"] == PARAMS
    run_ok = run_ok and run["systems_recognized"] == len(run["systems"])
    for record in run["systems"]:
        path = AFTER / "results" / subdir / f"{record['system_id']}.json"
        doc = read(path)
        run_ok = run_ok and sha(path) == record["result_sha256"]
        run_ok = run_ok and record["events"] == len(events(doc))
        run_ok = run_ok and record["measures"] == len(doc["measures"])
        run_ok = run_ok and record["uncertainties"] == len(doc["uncertainties"])
        bound_records += 1
check("eight_real_local_detect_runs_exit_0_stderr_empty_and_bind_29_systems",
      run_ok and bound_records == 29, {"bound_systems": bound_records})

lock = read(ROOT / "tools/local-pitch-detector/lock.json")
host_text = (ROOT / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
             "LocalRecognitionHost.kt").read_text(encoding="utf-8")
identity = read(AFTER / "lock-identity.json")
check("worker_reported_identity_lock_and_app_constant_all_equal_new_source",
      lock["source_sha256"] == NEW and f'sourceSha256 = "{NEW}"' in host_text
      and identity["source_sha256"] == NEW
      and identity["weights_sha256"] == WEIGHTS and identity["params_hash"] == PARAMS)
check("lock_weights_and_params_unchanged", lock["weights_sha256"] == WEIGHTS
      and lock["params_hash"] == PARAMS)

python_log = (AFTER / "logs/python-unittest.log").read_text(encoding="utf-8")
check("python_unittest_ran_94_tests_and_passed",
      "Ran 94 tests" in python_log and python_log.rstrip().endswith("OK")
      and "FAILED" not in python_log and "ERROR" not in python_log)

app_total = app_fail = app_err = app_skip = 0
app_files = sorted(glob.glob(str(ROOT / "ios/app/build/test-results/jvmTest/*.xml")))
for path in app_files:
    r = ET.parse(path).getroot()
    app_total += int(r.attrib.get("tests", 0))
    app_fail += int(r.attrib.get("failures", 0))
    app_err += int(r.attrib.get("errors", 0))
    app_skip += int(r.attrib.get("skipped", 0))
cli_total = cli_fail = cli_err = cli_skip = 0
cli_files = sorted(glob.glob(str(ROOT / "tools/recognition-cli/build/test-results/test/*.xml")))
for path in cli_files:
    r = ET.parse(path).getroot()
    cli_total += int(r.attrib.get("tests", 0))
    cli_fail += int(r.attrib.get("failures", 0))
    cli_err += int(r.attrib.get("errors", 0))
    cli_skip += int(r.attrib.get("skipped", 0))
check("app_jvm_has_911_tests_in_112_files_with_zero_failures_or_skips",
      (len(app_files), app_total, app_fail, app_err, app_skip) == (112, 911, 0, 0, 0),
      {"files": len(app_files), "tests": app_total, "fail": app_fail,
       "error": app_err, "skip": app_skip})
check("cli_has_29_tests_in_8_files_with_zero_failures_or_skips",
      (len(cli_files), cli_total, cli_fail, cli_err, cli_skip) == (8, 29, 0, 0, 0),
      {"files": len(cli_files), "tests": cli_total, "fail": cli_fail,
       "error": cli_err, "skip": cli_skip})
gradle_log = (AFTER / "logs/gradle-app-cli-ios.log").read_text(encoding="utf-8")
check("gradle_log_shows_ios_target_compiled_and_build_successful",
      "> Task :ios:app:compileKotlinIosSimulatorArm64" in gradle_log
      and "BUILD SUCCESSFUL" in gradle_log and "FAILED" not in gradle_log)

score = read(AFTER / "field-score-p003-s01-rhythm-voice.json")
system_score = score["system"]
check("frozen_p003_s01_rhythm_voice_truth_still_scores_51_of_51_without_acceptance_claim",
      system_score["actual_note_events_total"] == 51
      and system_score["matched_expected_events"] == 51
      and system_score["missing_expected_events"] == 0
      and system_score["extra_actual_events"] == 0
      and system_score["all_adjudicated_fields_exact"] == 51
      and score["acceptance_claimed"] is False)

# ---------------------------------------------------------------------------
# Independent raw/candidate/pixel evidence for p002-s03.
# ---------------------------------------------------------------------------
raw_rows = read(RAW / "p002-s03.raw-adaptive.json")
candidate_doc = read(RAW / "p002-s03.candidates-sys3.json")
candidates = candidate_doc["candidates"]
image = Image.open(RAW / "p002-s03.normalized.png").convert("L")
image_width, image_height = image.size
pixels = image.tobytes()
check("real_normalized_image_is_2380_by_292_grayscale",
      (image_width, image_height) == (2380, 292) and len(pixels) == 2380 * 292)
check("raw_rows_are_183_with_91_note_rows_24_beams_16_labels_and_3_barlines",
      len(raw_rows) == 183
      and Counter(r["cls"] for r in raw_rows if r["cls"].startswith("note_")) ==
          {"note_32nd": 90, "note_64th": 1}
      and sum(r["cls"] == "beam" for r in raw_rows) == 24
      and sum(r["cls"] == "tupletNum" and r["conf"] >= 0.5 for r in raw_rows) == 16
      and sum(r["cls"] == "barLine_single" for r in raw_rows) == 3)
check("candidate_slice_has_98_candidates_90_base_and_8_highres_only",
      len(candidates) == 98 and Counter(c["source"] for c in candidates) == {"base": 90, "hi": 8}
      and candidate_doc["candidate_count"] == 98
      and all("highres_only" in (c.get("flags") or []) for c in candidates
              if c["source"] == "hi"))

manifest = read(RAW / "p002.manifest.json")
manifest_system = next(s for s in manifest["systems"] if s["system_id"] == "p002-s03")
check("result_crop_sha256_is_bound_to_the_archived_real_manifest",
      new_p2["crop_sha256"] == manifest_system["crop_sha256"]
      and candidate_doc["crop_sha256"] == manifest_system["crop_sha256"])

# Map every candidate to a unique accepted event by its absolute centre.
def event_center(e):
    b = e["bbox"]
    return ((b[0] + b[2]) * 0.5 * image_width, (b[1] + b[3]) * 0.5 * image_height)


event_by_candidate_index = {}
for c in candidates:
    hits = [e for e in new_events
            if math.hypot(event_center(e)[0] - c["x"], event_center(e)[1] - c["y"]) <= 3.0]
    if len(hits) == 1:
        event_by_candidate_index[c["index"]] = hits[0]
check("all_98_candidates_map_one_to_one_to_the_98_accepted_events",
      len(event_by_candidate_index) == 98
      and len({e["id"] for e in event_by_candidate_index.values()}) == 98)

raw_notes = []
for row in raw_rows:
    if row["cls"].startswith("note_"):
        b = row["xyxy"]
        raw_notes.append((row, ((b[0] + b[2]) * 0.5, (b[1] + b[3]) * 0.5)))

highres = [c for c in candidates if c["source"] == "hi"]
highres_evidence = []
for c in highres:
    b = c["bbox"]
    events_for_c = event_by_candidate_index.get(c["index"])
    votes = c.get("votes") or {}
    only_s = set(votes) == {"S", "G", "A", "R", "T", "C"} and [
        k for k in ("S", "G", "A", "R", "T", "C") if votes.get(k) is not None
    ] == ["S"]
    raw_same_center = [r for r, (cx, cy) in raw_notes
                       if math.hypot(cx - c["x"], cy - c["y"]) <= 3.0]
    dark = sum(
        pixels[y * image_width + x] < 128
        for y in range(max(0, int(math.floor(b[1]))), min(image_height, int(math.ceil(b[3]))))
        for x in range(max(0, int(math.floor(b[0]))), min(image_width, int(math.ceil(b[2]))))
    )
    group_peers = [p for p in candidates if p is not c and p.get("group") == c.get("group")]
    sibling = group_peers[0] if len(group_peers) == 1 else None
    sibling_raw = []
    if sibling is not None:
        sibling_raw = [r for r, (cx, cy) in raw_notes
                       if math.hypot(cx - sibling["x"], cy - sibling["y"]) <= 3.0]
        sb = sibling["bbox"]
        overlap = max(0.0, min(b[2], sb[2]) - max(b[0], sb[0]))
        narrower = min(b[2] - b[0], sb[2] - sb[0])
        vertically_separate = b[3] <= sb[1] or sb[3] <= b[1]
        same_pitch = c["pitch"] == sibling["pitch"]
        geometry_ok = overlap > 0 and narrower > 0 and overlap / narrower >= 0.8 and vertically_separate
    else:
        geometry_ok = same_pitch = False
    highres_evidence.append({
        "candidate_index": c["index"], "event_id": events_for_c["id"] if events_for_c else None,
        "pitch": c["pitch"], "det_conf": c["det_conf"], "bbox": [round(v, 1) for v in b],
        "group": c.get("group"), "group_size": c.get("group_size"),
        "source_hi": c["source"] == "hi", "highres_only": "highres_only" in (c.get("flags") or []),
        "only_S_vote": only_s, "in_staff_none": c.get("in_staff") is None,
        "no_same_center_raw_note": not raw_same_center,
        "dark_pixels": dark,
        "sibling_one_raw_backed": sibling is not None and len(sibling_raw) == 1,
        "sibling_same_column_distinct_pitch_vertical_separate": geometry_ok and not same_pitch,
    })
    check(f"highres_candidate_{c['index']}_is_only_S_highres_only_no_raw_row_with_ink_and_raw_sibling",
          c["source"] == "hi" and "highres_only" in (c.get("flags") or [])
          and only_s and c.get("in_staff") is None and not raw_same_center and dark >= 200
          and sibling is not None and len(sibling_raw) == 1
          and geometry_ok and not same_pitch and events_for_c is not None)
check("the_8_highres_candidates_are_exactly_the_8_missing_row_event_ids",
      {item["event_id"] for item in highres_evidence} == MISSING_IDS)
check("each_highres_candidate_has_group_size_2",
      all(item["group_size"] == 2 for item in highres_evidence))

raw_64 = [row for row in raw_rows if row["cls"] == "note_64th"]
raw_64_center = None
raw_64_event = None
if len(raw_64) == 1:
    b = raw_64[0]["xyxy"]
    raw_64_center = ((b[0] + b[2]) * 0.5, (b[1] + b[3]) * 0.5)
    for event in new_events:
        ec = event_center(event)
        if math.hypot(ec[0] - raw_64_center[0], ec[1] - raw_64_center[1]) <= 3.0:
            raw_64_event = event
check("the_only_raw_64th_maps_to_n076_which_the_pixel_three_bar_gate_reconciles",
      len(raw_64) == 1 and raw_64_event is not None and raw_64_event["id"] == "n076"
      and new_by_id["n076"]["type"] == "32nd"
      and old_by_id["n076"]["type"] == "64th")

bars = sorted((r["xyxy"][0] + r["xyxy"][2]) * 0.5 for r in raw_rows
              if r["cls"] == "barLine_single")
left, middle, right = bars
columns = defaultdict(list)
for c in candidates:
    columns[c["group"]].append(c)
centers = {g: sum(c["x"] for c in members) / len(members) for g, members in columns.items()}
ordered = sorted(columns, key=lambda g: (centers[g], g))
check("48_columns_24_per_measure_with_the_first_column_of_each_measure_having_3_members",
      len(ordered) == 48 and len(centers) == 48
      and [len(columns[g]) for g in ordered] == [3] + [2] * 23 + [3] + [2] * 23
      and [len(columns[g]) for g in ordered[:24]] == [3] + [2] * 23
      and [len(columns[g]) for g in ordered[24:]] == [3] + [2] * 23)


def bar_runs(box):
    x0 = max(0, int(math.floor(box[0])))
    x1 = min(image_width - 1, int(math.ceil(box[2])))
    y0 = max(0, int(math.floor(box[1])))
    y1 = min(image_height - 1, int(math.ceil(box[3])))
    span = x1 - x0 + 1
    runs = []
    start = None
    for y in range(y0, y1 + 1):
        longest = 0
        run = 0
        base = y * image_width
        for x in range(x0, x1 + 1):
            if pixels[base + x] < 128:
                run += 1
                longest = max(longest, run)
            else:
                run = 0
        if longest >= 0.85 * span:
            if start is None:
                start = y
        elif start is not None:
            runs.append((start, y - 1))
            start = None
    if start is not None:
        runs.append((start, y1))
    return runs


verified_beams = []
for row in raw_rows:
    if row["cls"] != "beam":
        continue
    box = row["xyxy"]
    runs = bar_runs(box)
    if len(runs) == 3 and all(3 <= b - a + 1 <= 12 for a, b in runs) and all(
        runs[i + 1][0] - runs[i][1] - 1 >= 3 for i in range(2)
    ):
        verified_beams.append((row, box, runs))
check("16_real_raw_beam_boxes_each_show_exactly_three_separated_pixel_bars", len(verified_beams) == 16)

for mi, (mleft, mright) in enumerate(((left, middle), (middle, right)), 1):
    local_groups = [g for g in ordered if mleft <= centers[g] <= mright]
    local_columns = {g: columns[g] for g in local_groups}
    mevents = new_p2["measures"][mi - 1]["events"]
    event_ids_by_group = {
        g: {event_by_candidate_index[c["index"]]["id"] for c in local_columns[g]}
        for g in local_groups
    }
    onsets_ok = all(
        len({new_by_id[eid]["onset"] for eid in ids}) == 1
        for ids in event_ids_by_group.values()
    )
    expected_groups = ordered[(mi - 1) * 24: mi * 24]
    check(f"measure_{mi}_has_24_ordered_columns_all_members_share_their_column_onset",
          local_groups == expected_groups and len(local_groups) == 24 and onsets_ok)

    beam_boxes = [(box, runs) for _, box, runs in verified_beams
                  if mleft <= (box[0] + box[2]) * 0.5 <= mright]
    claimed = []
    beam_hits = []
    for box, runs in beam_boxes:
        hits = [gi for gi, g in enumerate(local_groups)
                if box[0] - 16.0 <= centers[g] <= box[2] + 16.0]
        beam_hits.append(hits)
        claimed.extend(hits)
        consecutive = len(hits) == 3 and max(hits) - min(hits) == 2
        check(f"measure_{mi}_beam_{[round(x, 1) for x in box]}_spans_three_consecutive_columns",
              consecutive)
    check(f"measure_{mi}_eight_pixel_three_bar_beams_cover_all_24_columns_exactly_once",
          len(beam_boxes) == 8 and sorted(claimed) == list(range(24)))

    labels = [r for r in raw_rows
              if r["cls"] == "tupletNum" and r["conf"] >= 0.5
              and mleft <= (r["xyxy"][0] + r["xyxy"][2]) * 0.5 <= mright]
    label_claims = []
    for box, _ in beam_boxes:
        inside = []
        for r in labels:
            cx = (r["xyxy"][0] + r["xyxy"][2]) * 0.5
            if not (box[0] <= cx <= box[2]):
                continue
            if r["xyxy"][3] < box[1] and box[1] - r["xyxy"][3] <= 120:
                inside.append(r)
            elif r["xyxy"][1] > box[3] and r["xyxy"][1] - box[3] <= 120:
                inside.append(r)
        label_claims.append(inside)
    check(f"measure_{mi}_has_8_high_confidence_printed_3_labels_one_for_each_beam",
          len(labels) == 8 and len(beam_boxes) == 8
          and all(len(inside) == 1 for inside in label_claims)
          and all(any(r in inside for inside in label_claims) for r in labels))

# Every first-column third member is raw-backed; no lower-voice event is invented.
first_columns = [ordered[0], ordered[24]]
low_member_rows = []
for g in first_columns:
    for event_id in {event_by_candidate_index[c["index"]]["id"] for c in columns[g]}:
        event = new_by_id[event_id]
        if event.get("step") == "A" and event.get("octave") == 3:
            low_member_rows.append(event_id)
check("first_column_low_A3_members_are_present_in_both_measures_but_no_voice2_event_was_invented",
      low_member_rows == ["n003", "n052"]
      and sum(event.get("voice") == "2" for event in new_events) == 0)

report = {
    "scope": (
        "D-053 slice 45 independent audit of p002-s03 highres-only chord members, "
        "24 columns per measure and eight pixel-verified three-bar chord triplets"
    ),
    "new_source_sha256": NEW,
    "old_source_sha256": OLD,
    "acceptance_claimed": False,
    "passed": sum(1 for item in checks if item["pass"]),
    "total": len(checks),
    "measure_summaries": measure_summaries,
    "highres_evidence": highres_evidence,
    "counts": {
        "events": len(new_events), "measures": len(new_p2["measures"]),
        "columns_per_measure": 24, "columns_total": 48,
        "high_confidence_tuplet_labels": 16, "pixel_three_bar_beams": len(verified_beams),
        "old_global": global_old, "new_global": global_new,
        "old_p002_s03": old_p2_counts, "new_p002_s03_events": len(new_events),
    },
    "checks": checks,
}
out_path = AFTER / "audit-highres-chord-triplet-slice.json"
out_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(json.dumps({"passed": report["passed"], "total": report["total"], "report": str(out_path)}))
raise SystemExit(0 if report["passed"] == report["total"] else 1)
