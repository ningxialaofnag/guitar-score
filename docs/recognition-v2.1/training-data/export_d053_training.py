#!/usr/bin/env python3
"""Export the frozen D-053 truth into the v2 detector training data set.

v2 adds (over v1, which is preserved byte-for-byte in the committed history):
  * 15 full-page source images copied to the git-ignored archive + sha256;
  * one archive crop per marking truth item (page_bbox_px + 8 px context window);
  * system-crop -> page coordinate transform from the R203 app capture manifests,
    validated against full-page pixels and 607 in-crop marking truth boxes;
  * per-event page point coordinates where truth has a coordinate (page_bbox_px
    remains null: truth has no event bbox, and none is invented);
  * context patches for the 1017 events that have both page_x and page_y;
  * cases/d053-cases.jsonl (regression / active-rule casebook) with the same
    archive crop + sha256 convention;
  * --check: recompute everything in memory and compare against summary.json and
    every generated file; never writes, exits 1 with the exact difference.

Scope / ownership (2026-12-27, PARALLEL-LANES-2026-12-27.md):
  * READ-ONLY on all truth, lock, aggregate and marking summary files.
  * WRITES ONLY under docs/recognition-v2.1/training-data/.
  * Splits strictly by HELDOUT-LOCK-D053.json (53 train / 10 held-out).
  * held-out samples/cases are labelled HELDOUT-ONLY-NO-TRAIN; never use them
    for training or tuning.

Deterministic: no timestamps, sorted keys, fixed separators, UTF-8, LF, fixed
PNG settings. Rerunning on unchanged inputs produces byte-identical files.

Usage:
    /Users/kevin/zcore-tools/venv/bin/python3 \
        docs/recognition-v2.1/training-data/export_d053_training.py
    /Users/kevin/zcore-tools/venv/bin/python3 \
        docs/recognition-v2.1/training-data/export_d053_training.py --check
"""
from __future__ import annotations

import argparse
import copy
import glob
import hashlib
import io
import json
import re
import sys
from collections import Counter
from pathlib import Path

from PIL import Image, ImageChops, ImageStat

SCRIPT_PATH = Path(__file__).resolve()
REPO = SCRIPT_PATH.parents[3]                       # .../guitar-score
RECOGNITION_DIR = SCRIPT_PATH.parent.parent         # .../docs/recognition-v2.1
EVIDENCE = RECOGNITION_DIR / "evidence" / "refinement-5-d053-2026-12-23"
TRAINING_ROOT = SCRIPT_PATH.parent
OUT_ROOT = TRAINING_ROOT / "d053"
ARCHIVE_ROOT = TRAINING_ROOT / "archive" / "d053"
CASES_PATH = TRAINING_ROOT / "cases" / "d053-cases.jsonl"
LOCK_PATH = RECOGNITION_DIR / "HELDOUT-LOCK-D053.json"

R203_CAPTURE = EVIDENCE / "artifacts" / "after-slice142" / "app-request-capture-r203"
SOURCE_PAGE_MANIFEST = (
    EVIDENCE / "artifacts" / "after-slice153" / "source-page-manifest.json"
)
SOURCE_PAGES_DIR = EVIDENCE / "artifacts" / "after-slice153" / "source-pages"
AI_CAL_EVIDENCE = (
    EVIDENCE / "artifacts" / "ai-calibration-2026-12-27" / "evidence"
)

SYSTEM_SCHEMA = "d053.system-training-sample/2.0"
SUMMARY_SCHEMA = "d053.training-data-summary/2.0"
CASE_SCHEMA = "d053.regression-case/1.0"

CANONICAL_12_FIELDS = [
    "measure_ordinal",
    "kind",
    "type",
    "duration",
    "dots",
    "onset",
    "voice",
    "grace",
    "tuplet",
    "step",
    "alter",
    "octave",
]
PIXEL_FIELDS = ("x_pixel", "y_pixel", "x_center_a", "x_center_b")
MARKING_CROP_PAD_PX = 8
EVENT_PATCH_RADIUS_PX = 32


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def sha256_file(path: Path) -> str:
    return sha256_bytes(path.read_bytes())


def repo_rel(path: Path) -> str:
    return path.resolve().relative_to(REPO).as_posix()


def truth_path(path_str: str) -> Path:
    """Resolve a path stored in truth/manifest files (repo- or evidence-relative)."""
    path = Path(path_str)
    if path.is_absolute():
        return path
    candidate_repo = REPO / path
    if candidate_repo.exists():
        return candidate_repo
    return EVIDENCE / path


def load_json(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def dump_json_text(obj) -> str:
    return (
        json.dumps(obj, ensure_ascii=False, sort_keys=True, indent=2, separators=(",", ": "))
        + "\n"
    )


def dump_json_bytes(obj) -> bytes:
    return dump_json_text(obj).encode("utf-8")


def png_bytes(image: Image.Image) -> bytes:
    buf = io.BytesIO()
    image.save(buf, format="PNG", optimize=False, compress_level=9)
    return buf.getvalue()


def parse_pitch(pitch: str):
    match = re.fullmatch(r"([A-G])([#b]?)(-?\d+)", pitch)
    if not match:
        raise ValueError("unparseable pitch: %r" % pitch)
    accidental = {"": 0, "#": 1, "b": -1}[match.group(2)]
    return match.group(1), accidental, int(match.group(3))


def rounded_mean_diff(a: Image.Image, b: Image.Image) -> dict:
    assert a.size == b.size, (a.size, b.size)
    diff = ImageChops.difference(a, b)
    stat = ImageStat.Stat(diff)
    mean = sum(stat.mean) / 3.0
    max_channel = max(stat.extrema[c][1] for c in range(3))
    return {
        "mean_abs_diff": round(float(mean), 4),
        "max_channel_diff": int(max_channel),
    }


def source_entry(path: Path, role: str) -> dict:
    return {"path": repo_rel(path), "sha256": sha256_file(path), "role": role}


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(
        description="Deterministic D-053 training-data v2 exporter (read-only on truth)"
    )
    parser.add_argument(
        "--check",
        action="store_true",
        help="compute in memory only; compare with all files on disk, never write",
    )
    args = parser.parse_args(argv)
    check_only = bool(args.check)

    # ------------------------------------------------------------------
    # 1. Lock: status, split sizes, hash rule and totals.
    # ------------------------------------------------------------------
    lock = load_json(LOCK_PATH)
    assert lock.get("schema") == "d053.heldout-lock/1.0", lock.get("schema")
    assert lock.get("status") == "LOCKED", lock.get("status")
    assert lock["n_total_systems"] == 63
    assert lock["n_train_systems"] == 53
    assert lock["n_heldout_systems"] == 10
    lock_systems = {s["system_id"]: s for s in lock["systems"]}
    assert len(lock_systems) == 63
    heldout_ids = set(lock["heldout_system_ids"])
    assert len(heldout_ids) == 10
    train_ids = {sid for sid, row in lock_systems.items() if row["split"] == "train"}
    lock_heldout_ids = {sid for sid, row in lock_systems.items() if row["split"] == "heldout"}
    assert train_ids == set(lock_systems) - heldout_ids
    assert lock_heldout_ids == heldout_ids
    seed = lock["seed"]
    ranked = sorted(
        (hashlib.sha256(("%s|%s" % (seed, sid)).encode("utf-8")).hexdigest(), sid)
        for sid in lock_systems
    )
    assert {sid for _, sid in ranked[:10]} == heldout_ids, "lock hash rule mismatch"
    for sid, row in lock_systems.items():
        assert row["holdout_hash"] == hashlib.sha256(
            ("%s|%s" % (seed, sid)).encode("utf-8")
        ).hexdigest()
    assert sum(s["truth_events"] for s in lock["systems"]) == 3356
    assert sum(s["truth_events"] for s in lock["systems"] if s["split"] == "train") == 2863
    assert sum(s["truth_events"] for s in lock["systems"] if s["split"] == "heldout") == 493
    assert sum(s["marking_truth_items"] for s in lock["systems"]) == 936
    assert sum(s["marking_truth_items"] for s in lock["systems"] if s["split"] == "train") == 811
    assert sum(s["marking_truth_items"] for s in lock["systems"] if s["split"] == "heldout") == 125

    lock_sha = sha256_file(LOCK_PATH)

    # HELDOUT-LOCK-D053.json is immutable (frozen at 3356 events).  The current
    # truth adds 21 voice2 half rests after the lock; record each post-lock
    # count explicitly (AI-CAL-011/012/013, slice191/192).
    POST_LOCK_CURRENT_EVENTS = {
        "p001-s01": 68,   # AI-CAL-011 (slice191): +3
        "p001-s02": 74,   # AI-CAL-013 (slice192): +3
        "p001-s03": 74,   # AI-CAL-013 (slice192): +1
        "p001-s04": 61,   # AI-CAL-013 (slice192): +2
        "p013-s03": 84,   # AI-CAL-012 (slice192): +3
        "p013-s04": 75,   # AI-CAL-012 (slice192): +4
        "p013-s05": 69,   # AI-CAL-012 (slice192): +1
        "p014-s01": 56,   # AI-CAL-013 (slice192): +2
        "p014-s04": 33,   # AI-CAL-013 (slice192): +2
    }
    POST_LOCK_EVENT_NOTES = {
        "p001-s01": (
            "AI-CAL-011 (slice191) truth-p001-s01-visible-full.json revision 3: "
            "+3 voice2 half rests (m2 col2, m3 col2, m4 col1), 65->68 events; "
            "HELDOUT-LOCK-D053.json unchanged (locked count 65)."
        ),
        "p001-s02": "AI-CAL-013 (slice192): +3 voice2 half rests, 71->74 events; lock recorded 71 unchanged.",
        "p001-s03": "AI-CAL-013 (slice192): +1 voice2 half rest, 73->74 events; lock recorded 73 unchanged.",
        "p001-s04": "AI-CAL-013 (slice192): +2 voice2 half rests, 59->61 events; lock recorded 59 unchanged.",
        "p013-s03": "AI-CAL-012 (slice192): +3 voice2 half rests, 81->84 events; lock recorded 81 unchanged.",
        "p013-s04": "AI-CAL-012 (slice192): +4 voice2 half rests, 71->75 events; lock recorded 71 unchanged.",
        "p013-s05": "AI-CAL-012 (slice192): +1 voice2 half rest, 68->69 events; lock recorded 68 unchanged.",
        "p014-s01": "AI-CAL-013 (slice192): +2 voice2 half rests, 54->56 events; lock recorded 54 unchanged.",
        "p014-s04": "AI-CAL-013 (slice192): +2 voice2 half rests, 31->33 events; lock recorded 31 unchanged.",
    }

    # ------------------------------------------------------------------
    # 2. Aggregates: r203 is the required reconciliation target; r204 is
    #    the later record showing all 63 systems now have 12-field truth.
    # ------------------------------------------------------------------
    agg203_path = (
        EVIDENCE
        / "artifacts"
        / "final-acceptance-r203"
        / "aggregate-63-systems-visible-fields-r203.json"
    )
    agg204_path = (
        EVIDENCE
        / "artifacts"
        / "after-slice145"
        / "acceptance-r204"
        / "aggregate-63-systems-visible-fields-r204.json"
    )
    agg203 = load_json(agg203_path)
    agg204 = load_json(agg204_path)
    assert sha256_file(agg203_path) == lock["sources"]["aggregate_sha256"]
    agg203_by_system = {s["system_id"]: s for s in agg203["per_system"]}
    agg204_by_system = {s["system_id"]: s for s in agg204["per_system"]}
    assert len(agg203_by_system) == 63 and len(agg204_by_system) == 63
    assert set(agg203_by_system) == set(lock_systems) == set(agg204_by_system)
    for sid in lock_systems:
        assert agg203_by_system[sid]["truth_events"] == lock_systems[sid]["truth_events"]
        assert agg204_by_system[sid]["truth_events"] == lock_systems[sid]["truth_events"]
    assert sum(s["truth_events"] for s in agg203["per_system"]) == 3356
    assert sum(s["truth_events"] for s in agg204["per_system"]) == 3356
    assert sum(1 for s in agg204["per_system"] if s.get("all_12_fields_exact")) == 63

    # ------------------------------------------------------------------
    # 3. Marking truth: 15 page files -> 936 items -> per system.
    # ------------------------------------------------------------------
    marking_summary_path = (
        EVIDENCE
        / "artifacts"
        / "after-slice168"
        / "all-pages-marking-truth-summary.json"
    )
    marking_summary = load_json(marking_summary_path)
    marking_summary_sha = sha256_file(marking_summary_path)
    lock_marking_summary_sha = lock["sources"]["marking_truth_summary_sha256"]
    # The lock is immutable.  AI-CAL-009 (slice189) refreshed the marking truth
    # files p003/p005 and the all-pages summary after the lock was created, so the
    # current summary sha need not equal lock.sources.  Record both explicitly.
    assert marking_summary_sha
    assert marking_summary.get("confirmed_items_total") == 936
    pages = sorted(marking_summary["pages"], key=lambda p: p["page_number"])
    assert len(pages) == 15
    assert sum(p["items_total"] for p in pages) == 936

    marking_by_system = {sid: [] for sid in lock_systems}
    marking_sources_by_system = {sid: [] for sid in lock_systems}
    items_by_page = {}
    item_refs = {}
    all_marking_sources = []
    total_marking_items = 0
    for page in pages:
        page_rel = page["truth_file"]
        page_path = EVIDENCE / page_rel
        assert sha256_file(page_path) == page["truth_sha256"], page_rel
        page_truth = load_json(page_path)
        assert page_truth["page_number"] == page["page_number"]
        assert page_truth["app_page_id"] == page["app_page_id"]
        assert len(page_truth["items"]) == page["items_total"]
        ids = page_truth["app_system_ids"]
        assert len(ids) == len(set(ids)) > 0
        for sid in ids:
            assert sid in lock_systems
            assert lock_systems[sid]["page"] == page_truth["page_number"]
        cat_seen = Counter(item["category"] for item in page_truth["items"])
        assert dict(cat_seen) == page["counts_by_category"]
        assert dict(cat_seen) == page_truth["counts_by_category"]
        for index_in_page, original in enumerate(page_truth["items"]):
            ordinal = original["system"]  # 1-based page system ordinal from truth
            assert isinstance(ordinal, int) and 1 <= ordinal <= len(ids)
            sid = ids[ordinal - 1]
            item = copy.deepcopy(original)
            # Derived routing keys only; every original truth field is kept.
            item["system_id"] = sid
            item["page_number"] = page_truth["page_number"]
            item["app_page_id"] = page_truth["app_page_id"]
            marking_by_system[sid].append((page_truth["page_number"], index_in_page, item))
            items_by_page.setdefault(page_truth["page_number"], []).append(item)
            assert item["id"] not in item_refs, "duplicate marking id: %s" % item["id"]
            item_refs[item["id"]] = {
                "item": item,
                "system_id": sid,
                "page_number": page_truth["page_number"],
                "truth_file": repo_rel(page_path),
                "truth_sha256": page["truth_sha256"],
            }
            total_marking_items += 1
        entry = {
            "path": repo_rel(page_path),
            "sha256": page["truth_sha256"],
            "role": "marking_truth",
        }
        all_marking_sources.append(entry)
        for sid in ids:
            marking_sources_by_system[sid].append(entry)
    assert total_marking_items == 936

    for sid in lock_systems:
        marking_by_system[sid].sort(key=lambda row: (row[0], row[1]))
        marking_by_system[sid] = [row[2] for row in marking_by_system[sid]]
        assert len(marking_by_system[sid]) == lock_systems[sid]["marking_truth_items"], sid

    # ------------------------------------------------------------------
    # 4. Event truth: 59 visible-full files + 4 p000 pitch/rhythm merges.
    # ------------------------------------------------------------------
    visible_full = {}
    for path_str in sorted(glob.glob(str(EVIDENCE / "truth-*-visible-full.json"))):
        path = Path(path_str)
        match = re.fullmatch(r"truth-(p\d{3}-s\d{2})-visible-full\.json", path.name)
        assert match, "unexpected visible-full filename: %s" % path.name
        sid = match.group(1)
        data = load_json(path)
        assert data["system_id"] == sid
        assert sid not in visible_full
        visible_full[sid] = (path, data)
    expected_non_p000 = {sid for sid in lock_systems if not sid.startswith("p000-")}
    assert set(visible_full) == expected_non_p000, (
        sorted(set(visible_full) ^ expected_non_p000)
    )
    assert len(visible_full) == 59

    events_by_system = {}
    event_truth_meta = {}

    for sid in sorted(visible_full):
        path, data = visible_full[sid]
        events = copy.deepcopy(data["events"])
        assert len(events) == data.get("truth_event_total", len(events))
        # The held-out lock was frozen before AI-CAL-011/012/013 (3356 events).
        # Never change the lock: record the locked count and the current truth
        # count separately; POST_LOCK_CURRENT_EVENTS lists the post-lock adds.
        if len(events) != lock_systems[sid]["truth_events"]:
            assert POST_LOCK_CURRENT_EVENTS.get(sid) == len(events), (sid, len(events))
        for event in events:
            for field in CANONICAL_12_FIELDS:
                assert field in event, (sid, event.get("index"), field)
        sources = [
            {"path": repo_rel(path), "sha256": sha256_file(path), "role": "event_truth"}
        ]
        constituent = []
        # The 8 systems merged on 2026-12-25 after R203 carry explicit
        # pitch/rhythm constituent file paths and hashes; verify and record.
        for file_key, sha_key, role in (
            ("pitch_truth_file", "pitch_truth_sha256", "constituent_pitch_truth"),
            ("rhythm_voice_truth_file", "rhythm_voice_truth_sha256", "constituent_rhythm_voice_truth"),
        ):
            if file_key in data:
                constituent_path = EVIDENCE / data[file_key]
                actual = sha256_file(constituent_path)
                assert actual == data[sha_key], (sid, file_key)
                item = {
                    "path": repo_rel(constituent_path),
                    "sha256": actual,
                    "role": role,
                }
                sources.append(item)
                constituent.append(item)
        basis = "visible_full"
        if data.get("adjudication_kind") == (
            "merged_independent_rhythm_voice_truth_and_fresh_blind_pitch_truth"
        ):
            basis = "merged_visible_full_after_r203"
            assert len(constituent) == 2, sid
        event_truth_meta[sid] = {
            "basis": basis,
            "source_schema": data.get("schema"),
            "source_revision": data.get("revision"),
            "aggregate_r203_truth_class": agg203_by_system[sid].get("truth_class"),
            "aggregate_r204_truth_class": agg204_by_system[sid].get("truth_class"),
            "canonical_12_fields": CANONICAL_12_FIELDS,
            "declared_adjudicated_fields": data.get("adjudicated_fields") or [],
            "declared_not_adjudicated_fields": data.get("not_adjudicated_fields") or [],
            "sources": sources,
            "lock_recorded_events": lock_systems[sid]["truth_events"],
            "current_truth_events": len(events),
            "matches_lock_recorded_events": len(events) == lock_systems[sid]["truth_events"],
        }
        if sid in POST_LOCK_EVENT_NOTES:
            event_truth_meta[sid]["post_lock_update"] = POST_LOCK_EVENT_NOTES[sid]
        events_by_system[sid] = events

    # --- p000: pitch truth (truth-p000-fields.json) + rhythm truth per system.
    p000_fields_path = EVIDENCE / "truth-p000-fields.json"
    p000_fields = load_json(p000_fields_path)
    p000_systems = {s["system_id"]: s for s in p000_fields["systems"]}
    assert set(p000_systems) == {sid for sid in lock_systems if sid.startswith("p000-")}
    p000_fields_sha = sha256_file(p000_fields_path)
    for sid in sorted(p000_systems):
        pitch_sys = p000_systems[sid]
        rhythm_path = EVIDENCE / ("truth-%s-rhythm.json" % sid)
        rhythm_data = load_json(rhythm_path)
        rhythm_sha = sha256_file(rhythm_path)
        rhythm_sys = rhythm_data["systems"][0]
        assert rhythm_sys["system_id"] == sid
        pitch_by_index = {n["index"]: n for n in pitch_sys["notes"]}
        measure_by_index = {}
        for measure in rhythm_sys["measures"]:
            for index in measure["note_global_indices"]:
                assert index not in measure_by_index
                measure_by_index[index] = measure["ordinal"]
        # p000 rhythm truth has no printed-rest events in any of its measures.
        for measure in rhythm_sys["measures"]:
            assert not measure.get("printed_rest_events"), (sid, measure.get("ordinal"))
            assert not measure.get("visible_rest_events"), (sid, measure.get("ordinal"))
        assert set(measure_by_index) == set(pitch_by_index) == {
            n["index"] for n in rhythm_sys["notes"]
        }
        merged_events = []
        for note in rhythm_sys["notes"]:
            index = note["index"]
            pitch_note = pitch_by_index[index]
            assert pitch_note["pitch"] == note["pitch"], (sid, index)
            assert pitch_note["printed_measure"] == note["printed_measure"], (sid, index)
            step, alter, octave = parse_pitch(pitch_note["pitch"])
            event = copy.deepcopy(note)  # every rhythm-truth field kept
            event["measure_ordinal"] = measure_by_index[index]
            event["kind"] = "note"
            event["step"] = step
            event["alter"] = alter
            event["octave"] = octave
            merged_events.append(event)
        assert len(merged_events) == lock_systems[sid]["truth_events"], sid
        for event in merged_events:
            for field in CANONICAL_12_FIELDS:
                assert field in event, (sid, event.get("index"), field)
        events_by_system[sid] = merged_events
        sources = [
            {
                "path": repo_rel(p000_fields_path),
                "sha256": p000_fields_sha,
                "role": "p000_pitch_truth",
            },
            {
                "path": repo_rel(rhythm_path),
                "sha256": rhythm_sha,
                "role": "p000_rhythm_truth",
            },
        ]
        event_truth_meta[sid] = {
            "basis": "p000_pitch_plus_rhythm_merged",
            "source_schema": {
                "pitch_truth": p000_fields.get("schema"),
                "rhythm_truth": rhythm_data.get("schema"),
            },
            "source_revision": None,
            "aggregate_r203_truth_class": agg203_by_system[sid].get("truth_class"),
            "aggregate_r204_truth_class": agg204_by_system[sid].get("truth_class"),
            "canonical_12_fields": CANONICAL_12_FIELDS,
            "declared_adjudicated_fields": sorted(
                set(p000_fields.get("adjudicated_fields") or [])
                | set(rhythm_data.get("adjudicated_fields") or [])
            ),
            "declared_not_adjudicated_fields": sorted(
                set(p000_fields.get("not_adjudicated_fields") or [])
                | set(rhythm_data.get("not_adjudicated_fields") or [])
            ),
            "sources": sources,
            "merge_note": (
                "Events are the rhythm-truth notes (all fields kept) plus "
                "measure_ordinal from measures[].note_global_indices, kind='note', "
                "and step/alter/octave parsed from the pitch-truth pitch string. "
                "p000 truth declares no printed rest events; no geometry exists in either source."
            ),
            "lock_recorded_events": lock_systems[sid]["truth_events"],
            "current_truth_events": len(merged_events),
            "matches_lock_recorded_events": len(merged_events) == lock_systems[sid]["truth_events"],
        }

    assert set(events_by_system) == set(lock_systems)
    current_event_total = sum(len(v) for v in events_by_system.values())
    assert current_event_total == 3377, current_event_total
    event_count_mismatches = {
        sid: {
            "lock_recorded": lock_systems[sid]["truth_events"],
            "current_truth": len(events_by_system[sid]),
        }
        for sid in sorted(lock_systems)
        if len(events_by_system[sid]) != lock_systems[sid]["truth_events"]
    }
    assert event_count_mismatches == {
        sid: {
            "lock_recorded": lock_systems[sid]["truth_events"],
            "current_truth": n,
        }
        for sid, n in sorted(POST_LOCK_CURRENT_EVENTS.items())
    }, event_count_mismatches

    # ------------------------------------------------------------------
    # 5. Source page images and the R203 crop -> page transforms.
    # ------------------------------------------------------------------
    source_page_manifest = load_json(SOURCE_PAGE_MANIFEST)
    assert len(source_page_manifest["pages"]) == 15
    page_meta = {}
    for row in source_page_manifest["pages"]:
        page_number = row["page"]
        page_path = REPO / row["path"]
        assert page_path.exists(), page_path
        assert sha256_file(page_path) == row["sha256"], row["path"]
        if "bytes" in row:
            assert page_path.stat().st_size == row["bytes"], row["path"]
        with Image.open(page_path) as im:
            assert list(im.size) == [row["width"], row["height"]]
        page_meta[page_number] = {
            "page_number": page_number,
            "source_path": repo_rel(page_path),
            "source_sha256": row["sha256"],
            "archive_path": repo_rel(ARCHIVE_ROOT / "pages" / ("p%03d.png" % page_number)),
            "width_px": row["width"],
            "height_px": row["height"],
        }
    assert sorted(page_meta) == list(range(1, 16))

    # R203 manifests cover all 63 systems; each has identity-scale crop geometry.
    r203_manifests = sorted(R203_CAPTURE.glob("*.manifest.json"))
    assert len(r203_manifests) == 63
    transforms = {}
    for sid in sorted(lock_systems):
        candidates = [
            p for p in r203_manifests if p.name.endswith("-" + sid + ".manifest.json")
        ]
        assert len(candidates) == 1, (sid, candidates)
        manifest_path = candidates[0]
        manifest = load_json(manifest_path)
        page_number = lock_systems[sid]["page"]
        assert manifest["page_index"] + 1 == page_number
        row = next(r for r in manifest["systems"] if r["system_id"] == sid)
        tr = row["transform"]
        assert tr["offset_x"] == 16.0
        assert tr["scale_x"] == 1.0 and tr["scale_y"] == 1.0
        assert tr["rotation_deg"] == 0.0 and tr["perspective"] is None
        crop_path = manifest_path.with_name(
            manifest_path.name[: -len(".manifest.json")] + ".crop.png"
        )
        assert crop_path.exists(), crop_path
        assert sha256_file(crop_path) == row["crop_sha256"], sid
        with Image.open(crop_path) as im:
            assert list(im.size) == row["crop_size_px"], (sid, im.size, row["crop_size_px"])
        crop_w, crop_h = row["crop_size_px"]
        assert crop_w == 2364
        meta = page_meta[page_number]
        assert tr["offset_x"] + crop_w == meta["width_px"]
        assert tr["offset_y"] + crop_h <= meta["height_px"]
        expected_bbox = [
            tr["offset_x"],
            tr["offset_y"],
            tr["offset_x"] + crop_w,
            tr["offset_y"] + crop_h,
        ]
        assert all(abs(a - b) < 1e-6 for a, b in zip(expected_bbox, row["bbox_in_page"])), (
            sid,
            expected_bbox,
            row["bbox_in_page"],
        )
        transforms[sid] = {
            "manifest_path": repo_rel(manifest_path),
            "manifest_sha256": sha256_file(manifest_path),
            "crop_path": repo_rel(crop_path),
            "crop_sha256": row["crop_sha256"],
            "crop_size_px": [crop_w, crop_h],
            "offset_x": float(tr["offset_x"]),
            "offset_y": float(tr["offset_y"]),
            "scale_x": float(tr["scale_x"]),
            "scale_y": float(tr["scale_y"]),
            "rotation_deg": float(tr["rotation_deg"]),
            "perspective": tr["perspective"],
            "system_page_bbox_px": expected_bbox,
        }

    # The 51 visible-full truths whose source_image is a .crop.png must agree
    # with the R203 transform values (offset_y per system, scale 1).
    truth_manifest_matches = 0
    for sid in sorted(visible_full):
        data = visible_full[sid][1]
        source_image = data.get("source_image") or ""
        if not source_image.endswith(".crop.png"):
            continue
        source_crop = truth_path(source_image)
        source_manifest = source_crop.with_name(
            source_crop.name[: -len(".crop.png")] + ".manifest.json"
        )
        assert source_manifest.exists(), source_manifest
        sm = load_json(source_manifest)
        sr = next(r for r in sm["systems"] if r["system_id"] == sid)
        st = sr["transform"]
        for key in ("offset_x", "offset_y", "scale_x", "scale_y", "rotation_deg"):
            assert float(st[key]) == transforms[sid][key], (sid, key, st[key])
        assert st.get("perspective") is None
        truth_manifest_matches += 1
    assert truth_manifest_matches == 51, truth_manifest_matches
    # The 2 p013 systems with reader x-centres read from the R203 crop itself.
    for sid in ("p013-s01", "p013-s02"):
        data = visible_full[sid][1]
        neutral_meta = load_json(EVIDENCE / data["neutral_metadata"])
        assert sha256_file(truth_path(neutral_meta["source_crop"])) == neutral_meta["source_crop_sha256"]
        assert truth_path(neutral_meta["source_crop"]).resolve() == truth_path(transforms[sid]["crop_path"]).resolve()
        assert neutral_meta["source_crop_sha256"] == transforms[sid]["crop_sha256"]

    # ------------------------------------------------------------------
    # 6. Build archive images and attach geometry to samples (in memory).
    # ------------------------------------------------------------------
    archive_files = {}  # repo-relative path -> bytes
    page_image_archive_count = 0
    for page_number in sorted(page_meta):
        meta = page_meta[page_number]
        data = (REPO / meta["source_path"]).read_bytes()
        assert sha256_bytes(data) == meta["source_sha256"]
        archive_files[meta["archive_path"]] = data
        page_image_archive_count += 1

    systems_by_page = {}
    for sid in sorted(lock_systems):
        systems_by_page.setdefault(lock_systems[sid]["page"], []).append(sid)
    assert sorted(systems_by_page) == list(range(1, 16))

    registration_stats = []
    marking_box_mean_diffs = []
    marking_box_inside = 0
    marking_box_outside = 0
    marking_crop_count = 0
    event_patch_count = 0

    for page_number in sorted(systems_by_page):
        page_img = Image.open(REPO / page_meta[page_number]["source_path"]).convert("RGB")
        page_w, page_h = page_img.size
        for sid in systems_by_page[page_number]:
            tr = transforms[sid]
            crop_img = Image.open(REPO / tr["crop_path"]).convert("RGB")
            crop_w, crop_h = crop_img.size
            ox = int(round(tr["offset_x"]))
            oy = int(round(tr["offset_y"]))
            assert ox + crop_w <= page_w and oy + crop_h <= page_h, sid
            page_region = page_img.crop((ox, oy, ox + crop_w, oy + crop_h))
            reg_diff = rounded_mean_diff(crop_img, page_region)
            assert reg_diff["mean_abs_diff"] <= 1.0, (sid, reg_diff)
            assert reg_diff["max_channel_diff"] <= 4, (sid, reg_diff)
            tr["crop_vs_page_validation"] = reg_diff
            registration_stats.append((reg_diff["mean_abs_diff"], sid))

            # Marking truth: validate in-crop boxes and cut archive crops.
            for item in marking_by_system[sid]:
                x0, y0, x1, y1 = [int(v) for v in item["page_bbox_px"]]
                assert 0 <= x0 < x1 <= page_w and 0 <= y0 < y1 <= page_h, item["id"]
                cx0 = int(round((x0 - tr["offset_x"]) / tr["scale_x"]))
                cx1 = int(round((x1 - tr["offset_x"]) / tr["scale_x"]))
                cy0 = int(round((y0 - tr["offset_y"]) / tr["scale_y"]))
                cy1 = int(round((y1 - tr["offset_y"]) / tr["scale_y"]))
                box_validation = None
                if 0 <= cx0 < cx1 <= crop_w and 0 <= cy0 < cy1 <= crop_h:
                    box_diff = rounded_mean_diff(
                        crop_img.crop((cx0, cy0, cx1, cy1)),
                        page_img.crop((x0, y0, x1, y1)),
                    )
                    assert box_diff["mean_abs_diff"] <= 1.0, (item["id"], box_diff)
                    marking_box_inside += 1
                    marking_box_mean_diffs.append(box_diff["mean_abs_diff"])
                    box_validation = box_diff
                else:
                    marking_box_outside += 1

                pad = MARKING_CROP_PAD_PX
                wx0 = max(0, x0 - pad)
                wy0 = max(0, y0 - pad)
                wx1 = min(page_w, x1 + pad)
                wy1 = min(page_h, y1 + pad)
                assert 0 < wx1 - wx0 and 0 < wy1 - wy0, item["id"]
                crop_bytes = png_bytes(page_img.crop((wx0, wy0, wx1, wy1)))
                rel_archive = repo_rel(
                    ARCHIVE_ROOT / "marking" / sid / ("%s.png" % item["id"])
                )
                assert rel_archive not in archive_files
                archive_files[rel_archive] = crop_bytes
                archive_crop = {
                    "path": rel_archive,
                    "sha256": sha256_bytes(crop_bytes),
                    "size_px": [wx1 - wx0, wy1 - wy0],
                    "window_px": [wx0, wy0, wx1, wy1],
                    "padding_px": pad,
                    "coordinate_space": "page_px",
                    "source_page_sha256": page_meta[page_number]["source_sha256"],
                    "derivation": (
                        "page_bbox_px expanded by 8 px and clamped to the page; "
                        "context crop window, NOT a new truth label box"
                    ),
                }
                if box_validation is not None:
                    archive_crop["in_system_crop_transform_validation"] = box_validation
                else:
                    archive_crop["in_system_crop_transform_validation"] = None
                item["archive_crop"] = archive_crop
                marking_crop_count += 1

            # Events: page point coordinates where truth has them, never a box.
            seen_indices = set()
            for event in events_by_system[sid]:
                index = int(event["index"])
                assert index not in seen_indices, (sid, index)
                seen_indices.add(index)
                geo = {
                    "page_bbox_px": None,
                    "page_bbox_missing_reason": (
                        "truth has no event-level bbox/width/height; point coordinates "
                        "only, no box inferred"
                    ),
                }
                raw_x = event.get("x_pixel")
                center_a = event.get("x_center_a")
                center_b = event.get("x_center_b")
                if raw_x is not None:
                    page_x = round(tr["offset_x"] + tr["scale_x"] * float(raw_x), 2)
                    geo["page_x_source"] = "x_pixel"
                    geo["page_x_missing_reason"] = None
                elif center_a is not None or center_b is not None:
                    assert center_a is not None and center_b is not None, (sid, index)
                    px_a = round(tr["offset_x"] + tr["scale_x"] * float(center_a), 2)
                    px_b = round(tr["offset_x"] + tr["scale_x"] * float(center_b), 2)
                    geo["page_x_center_a"] = px_a
                    geo["page_x_center_b"] = px_b
                    page_x = round((px_a + px_b) / 2.0, 2)
                    geo["page_x_source"] = "mean(x_center_a,x_center_b)"
                    geo["page_x_missing_reason"] = None
                else:
                    page_x = None
                    geo["page_x_source"] = None
                    geo["page_x_missing_reason"] = (
                        "truth has no x_pixel or x_center_a/x_center_b"
                    )
                raw_y = event.get("y_pixel")
                if raw_y is not None:
                    page_y = round(tr["offset_y"] + tr["scale_y"] * float(raw_y), 2)
                    geo["page_y_source"] = "y_pixel"
                    geo["page_y_missing_reason"] = None
                else:
                    page_y = None
                    geo["page_y_source"] = None
                    geo["page_y_missing_reason"] = (
                        "truth has no y_pixel (only horizontal or no coordinates)"
                    )
                if page_x is not None:
                    assert 0.0 <= page_x <= page_w, (sid, index, page_x)
                if page_y is not None:
                    assert 0.0 <= page_y <= page_h, (sid, index, page_y)
                geo["page_x"] = page_x
                geo["page_y"] = page_y
                geo["context_patch"] = None
                if page_x is not None and page_y is not None:
                    cx = int(round(page_x))
                    cy = int(round(page_y))
                    radius = EVENT_PATCH_RADIUS_PX
                    wx0 = max(0, cx - radius)
                    wy0 = max(0, cy - radius)
                    wx1 = min(page_w, cx + radius)
                    wy1 = min(page_h, cy + radius)
                    assert wx1 > wx0 and wy1 > wy0
                    patch_bytes = png_bytes(page_img.crop((wx0, wy0, wx1, wy1)))
                    rel_patch = repo_rel(
                        ARCHIVE_ROOT / "events" / sid / ("%03d.png" % index)
                    )
                    assert rel_patch not in archive_files
                    archive_files[rel_patch] = patch_bytes
                    geo["context_patch"] = {
                        "path": rel_patch,
                        "sha256": sha256_bytes(patch_bytes),
                        "size_px": [wx1 - wx0, wy1 - wy0],
                        "window_px": [wx0, wy0, wx1, wy1],
                        "radius_px": radius,
                        "coordinate_space": "page_px",
                        "derivation": (
                            "context window centred on rounded page_x/page_y with "
                            "radius 32 px, clipped to page; NOT a truth bbox"
                        ),
                    }
                    event_patch_count += 1
                event["page_geometry"] = geo
            crop_img.close()
        page_img.close()

    assert marking_crop_count == 936, marking_crop_count
    assert event_patch_count == 1017, event_patch_count
    assert marking_box_inside == 607, marking_box_inside
    assert marking_box_outside == 329, marking_box_outside
    assert page_image_archive_count == 15

    # ------------------------------------------------------------------
    # 7. Per-system samples (v2) and summary file records.
    # ------------------------------------------------------------------
    expected_files = {}  # repo-relative path -> exact expected bytes
    summary_files = {"train": [], "heldout": []}
    totals = {
        "systems": 0,
        "train_systems": 0,
        "heldout_systems": 0,
        "events": 0,
        "train_events": 0,
        "heldout_events": 0,
        "marking_items": 0,
        "train_marking_items": 0,
        "heldout_marking_items": 0,
        "events_with_x_pixel": 0,
        "events_with_y_pixel": 0,
        "events_with_x_center": 0,
        "events_without_pixel_coordinate": 0,
        "marking_items_with_page_bbox_px": 0,
        "events_with_page_x": 0,
        "events_with_page_y": 0,
        "events_with_page_x_and_y": 0,
        "events_with_page_bbox": 0,
        "events_with_context_patch": 0,
        "marking_items_with_archive_crop": 0,
    }
    event_basis_counts = Counter()
    per_page = {}
    all_source_entries = {}

    def add_source(entry):
        existing = all_source_entries.get(entry["path"])
        if existing is None:
            all_source_entries[entry["path"]] = dict(entry)
        elif existing["sha256"] != entry["sha256"]:
            raise RuntimeError("sha256 conflict for %s" % entry["path"])

    add_source({"path": repo_rel(LOCK_PATH), "sha256": lock_sha, "role": "heldout_lock"})
    add_source(
        {
            "path": repo_rel(agg203_path),
            "sha256": sha256_file(agg203_path),
            "role": "aggregate_r203_required_reconciliation",
        }
    )
    add_source(
        {
            "path": repo_rel(agg204_path),
            "sha256": sha256_file(agg204_path),
            "role": "aggregate_r204_supporting_current_corpus",
        }
    )
    add_source(
        {
            "path": repo_rel(marking_summary_path),
            "sha256": sha256_file(marking_summary_path),
            "role": "marking_truth_summary",
        }
    )
    add_source(
        {
            "path": repo_rel(SOURCE_PAGE_MANIFEST),
            "sha256": sha256_file(SOURCE_PAGE_MANIFEST),
            "role": "source_page_manifest",
        }
    )
    for page_number in sorted(page_meta):
        meta = page_meta[page_number]
        add_source(
            {
                "path": meta["source_path"],
                "sha256": meta["source_sha256"],
                "role": "source_page_image",
            }
        )
    for sid in sorted(transforms):
        tr = transforms[sid]
        add_source(
            {
                "path": tr["manifest_path"],
                "sha256": tr["manifest_sha256"],
                "role": "r203_crop_manifest",
            }
        )
        add_source(
            {
                "path": tr["crop_path"],
                "sha256": tr["crop_sha256"],
                "role": "r203_crop_image",
            }
        )
    for entry in all_marking_sources:
        add_source(entry)
    for sid in sorted(event_truth_meta):
        for entry in event_truth_meta[sid]["sources"]:
            add_source(entry)

    for sid in sorted(lock_systems):
        lock_row = lock_systems[sid]
        split = lock_row["split"]
        assert split in ("train", "heldout")
        page_number = lock_row["page"]
        page_id = sid.split("-")[0]
        order_on_page = int(sid.rsplit("-s", 1)[1])
        events = events_by_system[sid]
        marking_items = marking_by_system[sid]

        geometry_counts = {
            "events_with_x_pixel": sum(1 for e in events if e.get("x_pixel") is not None),
            "events_with_y_pixel": sum(1 for e in events if e.get("y_pixel") is not None),
            "events_with_x_center": sum(
                1
                for e in events
                if e.get("x_center_a") is not None or e.get("x_center_b") is not None
            ),
            "events_without_pixel_coordinate": sum(
                1 for e in events if not any(e.get(k) is not None for k in PIXEL_FIELDS)
            ),
            "events_with_page_x": sum(
                1 for e in events if e["page_geometry"]["page_x"] is not None
            ),
            "events_with_page_y": sum(
                1 for e in events if e["page_geometry"]["page_y"] is not None
            ),
            "events_with_page_x_and_y": sum(
                1
                for e in events
                if e["page_geometry"]["page_x"] is not None
                and e["page_geometry"]["page_y"] is not None
            ),
            "events_with_page_bbox": sum(
                1 for e in events if e["page_geometry"]["page_bbox_px"] is not None
            ),
            "events_with_context_patch": sum(
                1 for e in events if e["page_geometry"]["context_patch"] is not None
            ),
        }
        marking_bbox_count = sum(
            1
            for item in marking_items
            if isinstance(item.get("page_bbox_px"), list) and len(item["page_bbox_px"]) == 4
        )
        marking_archive_crop_count = sum(
            1 for item in marking_items if item.get("archive_crop") is not None
        )
        counts = {
            "events": len(events),
            "marking_items": len(marking_items),
            "marking_items_with_page_bbox_px": marking_bbox_count,
            "marking_items_with_archive_crop": marking_archive_crop_count,
        }
        counts.update(geometry_counts)

        meta = page_meta[page_number]
        tr = transforms[sid]
        heldout = split == "heldout"
        sample = {
            "schema": SYSTEM_SCHEMA,
            "dataset_version": "v2",
            "system_id": sid,
            "split": split,
            "heldout_only_no_train": heldout,
            "heldout_policy": "HELDOUT-ONLY-NO-TRAIN" if heldout else "TRAIN",
            "page_number": page_number,
            "app_page_id": page_id,
            "order_on_page": order_on_page,
            "counts": counts,
            "page_image": {
                "page_number": page_number,
                "source_path": meta["source_path"],
                "source_sha256": meta["source_sha256"],
                "archive_path": meta["archive_path"],
                "archive_sha256": meta["source_sha256"],
                "width_px": meta["width_px"],
                "height_px": meta["height_px"],
            },
            "page_coordinate_transform": {
                "formula": "page_x = offset_x + scale_x * crop_x; page_y = offset_y + scale_y * crop_y",
                "coordinate_space": "truth system-crop pixels (R203 crop, width 2364) -> full-page pixels (2380x3368)",
                "manifest_path": tr["manifest_path"],
                "manifest_sha256": tr["manifest_sha256"],
                "crop_path": tr["crop_path"],
                "crop_sha256": tr["crop_sha256"],
                "crop_size_px": tr["crop_size_px"],
                "offset_x": tr["offset_x"],
                "offset_y": tr["offset_y"],
                "scale_x": tr["scale_x"],
                "scale_y": tr["scale_y"],
                "rotation_deg": tr["rotation_deg"],
                "perspective": tr["perspective"],
                "system_page_bbox_px": tr["system_page_bbox_px"],
                "crop_vs_page_validation": tr["crop_vs_page_validation"],
                "truth_source_manifests_equal_r203_for_51_visible_full": truth_manifest_matches,
            },
            "event_truth": event_truth_meta[sid],
            "marking_truth": {
                "sources": marking_sources_by_system[sid],
                "note": (
                    "Items are copied verbatim from truth-pNNN-marking.json items; "
                    "system_id/page_number/app_page_id are added routing fields derived "
                    "from app_system_ids + item.system (1-based page system ordinal); "
                    "archive_crop is a generated 8 px-padded context crop, page_bbox_px "
                    "remains the truth box."
                ),
            },
            "events": events,
            "marking_items": marking_items,
        }
        out_path = OUT_ROOT / split / ("%s.json" % sid)
        rel_out = repo_rel(out_path)
        data = dump_json_bytes(sample)
        assert rel_out not in expected_files
        expected_files[rel_out] = data

        summary_files[split].append(
            {
                "system_id": sid,
                "page_number": page_number,
                "split": split,
                "path": rel_out,
                "sha256": sha256_bytes(data),
                "events": len(events),
                "marking_items": len(marking_items),
            }
        )
        totals["systems"] += 1
        totals[split + "_systems"] += 1
        totals["events"] += len(events)
        totals[split + "_events"] += len(events)
        totals["marking_items"] += len(marking_items)
        totals[split + "_marking_items"] += len(marking_items)
        for key in (
            "events_with_x_pixel",
            "events_with_y_pixel",
            "events_with_x_center",
            "events_without_pixel_coordinate",
            "events_with_page_x",
            "events_with_page_y",
            "events_with_page_x_and_y",
            "events_with_page_bbox",
            "events_with_context_patch",
        ):
            totals[key] += geometry_counts[key]
        totals["marking_items_with_page_bbox_px"] += marking_bbox_count
        totals["marking_items_with_archive_crop"] += marking_archive_crop_count
        event_basis_counts[event_truth_meta[sid]["basis"]] += 1
        page = per_page.setdefault(
            page_number,
            {
                "page_number": page_number,
                "app_page_id": page_id,
                "systems": 0,
                "events": 0,
                "marking_items": 0,
                "heldout_systems": 0,
                "train_systems": 0,
            },
        )
        page["systems"] += 1
        page["events"] += len(events)
        page["marking_items"] += len(marking_items)
        page[split + "_systems"] += 1

    for split in ("train", "heldout"):
        summary_files[split].sort(key=lambda row: row["system_id"])

    assert totals == {
        "systems": 63,
        "train_systems": 53,
        "heldout_systems": 10,
        "events": 3377,
        "train_events": 2884,
        "heldout_events": 493,
        "marking_items": 936,
        "train_marking_items": 811,
        "heldout_marking_items": 125,
        "events_with_x_pixel": 2695,
        "events_with_y_pixel": 1017,
        "events_with_x_center": 179,
        "events_without_pixel_coordinate": 503,
        "marking_items_with_page_bbox_px": 936,
        "events_with_page_x": 2874,
        "events_with_page_y": 1017,
        "events_with_page_x_and_y": 1017,
        "events_with_page_bbox": 0,
        "events_with_context_patch": 1017,
        "marking_items_with_archive_crop": 936,
    }, totals

    # ------------------------------------------------------------------
    # 8. Casebook (cases/d053-cases.jsonl) - curated from reports, truth-linked.
    # ------------------------------------------------------------------
    case_crop_cache = {}

    def case_crop(filename: str) -> dict:
        if filename in case_crop_cache:
            return dict(case_crop_cache[filename])
        src = AI_CAL_EVIDENCE / filename
        if not src.exists():
            for sub in ("after-slice191", "after-slice192"):
                alt = EVIDENCE / "artifacts" / sub / "evidence" / filename
                if alt.exists():
                    src = alt
                    break
        if not src.exists():
            alt = EVIDENCE / "artifacts" / "after-slice193" / "probe-work" / filename
            if alt.exists():
                src = alt
        assert src.exists(), src
        data = src.read_bytes()
        rel_archive = repo_rel(ARCHIVE_ROOT / "cases" / filename)
        if rel_archive in archive_files:
            assert archive_files[rel_archive] == data
        else:
            archive_files[rel_archive] = data
        with Image.open(src) as im:
            size = list(im.size)
        entry = {
            "path": rel_archive,
            "sha256": sha256_bytes(data),
            "size_px": size,
            "source_path": repo_rel(src),
            "source_sha256": sha256_file(src),
        }
        add_source(
            {"path": repo_rel(src), "sha256": sha256_file(src), "role": "case_evidence_crop"}
        )
        case_crop_cache[filename] = entry
        return dict(entry)

    def compact_truth_item(ref: dict) -> dict:
        item = ref["item"]
        keys = (
            "id",
            "category",
            "printed_text",
            "detail",
            "page_bbox_px",
            "measure",
            "measure_end",
            "uncertainty",
            "system_id",
            "page_number",
        )
        return {key: copy.deepcopy(item[key]) for key in keys if key in item}

    def split_for_systems(system_ids):
        if not system_ids:
            return "generic", True, "TRAIN"
        if any(lock_systems[sid]["split"] == "heldout" for sid in system_ids):
            return "heldout", False, "HELDOUT-ONLY-NO-TRAIN"
        return "train", True, "TRAIN"

    def make_case(
        case_id,
        title,
        case_type,
        defect_ids,
        related_slices,
        rfc,
        category,
        status,
        status_detail,
        qa_status,
        generality,
        generality_reason,
        printed_fact,
        standard_answer_summary,
        model_error,
        fix_one_line,
        marking_ids=None,
        related_marking_ids=None,
        evidence_files=None,
        no_evidence_reason=None,
        report_refs=None,
        extra_system_ids=None,
        extra_truth_refs=None,
        extra_fields=None,
    ):
        marking_ids = list(marking_ids or [])
        related_marking_ids = list(related_marking_ids or [])
        evidence_files = list(evidence_files or [])
        report_refs = list(report_refs or [])
        refs = [item_refs[mid] for mid in marking_ids]
        truth_items = [compact_truth_item(ref) for ref in refs]
        sids = sorted({ref["system_id"] for ref in refs} | set(extra_system_ids or []))
        split, train_eligible, heldout_policy = split_for_systems(sids)
        truth_refs = []
        seen_truth = {}
        for ref in refs:
            seen_truth.setdefault(
                ref["truth_file"],
                {"path": ref["truth_file"], "sha256": ref["truth_sha256"]},
            )
        for extra in (extra_truth_refs or []):
            seen_truth.setdefault(extra["path"], dict(extra))
        truth_refs = [seen_truth[k] for k in sorted(seen_truth)]
        evidence = [case_crop(name) for name in evidence_files]
        result = {
            "schema": CASE_SCHEMA,
            "case_id": case_id,
            "title": title,
            "case_type": case_type,
            "defect_ids": list(defect_ids),
            "related_slices": list(related_slices),
            "rfc": rfc,
            "category": category,
            "status": status,
            "status_detail": status_detail,
            "qa_status": qa_status,
            "generality": generality,
            "generality_reason": generality_reason,
            "printed_fact": printed_fact,
            "standard_answer": {
                "summary": standard_answer_summary,
                "truth_items": truth_items,
            },
            "model_error": model_error,
            "fix_one_line": fix_one_line,
            "system_ids": sids,
            "page_numbers": sorted({ref["page_number"] for ref in refs}),
            "marking_ids": marking_ids,
            "related_marking_ids": related_marking_ids,
            "measures": sorted({item["measure"] for item in truth_items}),
            "split": split,
            "train_eligible": train_eligible,
            "heldout_policy": heldout_policy,
            "evidence_crops": evidence,
            "evidence_crop_paths": [e["path"] for e in evidence],
            "evidence_crop_missing_reason": no_evidence_reason,
            "truth_refs": truth_refs,
            "report_refs": report_refs,
        }
        if extra_fields:
            result.update(extra_fields)
        return result

    cases = []

    # --- D-111 (dev delivered + independent QA PASS, slice187)
    cases.append(
        make_case(
            "D053-CASE-001",
            "D-111 谱表下方的单和弦 accent `>` 被识别为短 diminuendo 发夹",
            "corpus_case",
            ["D-111"],
            ["slice184 baseline", "AI-CAL-002", "slice187 dev", "slice187 QA PASS", "2026-12-27"],
            "docs/recognition-v2.1/proposals/RFC-2026-025-below-staff-accent.md",
            "accent",
            "fixed-verified",
            "fixed-verified：slice187 独立 QA PASS，open P0/P1/P2=0（release b5905a8a1716f46832da11fa5221c929cbe7ce7d2f78d9d1809bf81e0065282b，source e6769030c77a42011a1c3f800a650157b7d2be40238112d7e854f8701c8c334e）；accent 10/10 full、hairpin 12/12 full、extra 0、full 925/936（98.8248%）、identity 928、missing 4、incomplete 4、wrong 3、predicted 932；Python 278/278、JVM 1995/1995；证据 README §196、artifacts/after-slice187/audit-qa/QA-REPORT-slice187.md、DEFECTS D-111 验收行",
            "pass",
            "A",
            "谱表下方 accent 缺失扫描是通用检测盲区，不依赖本谱页码/坐标。",
            "source p002 / app p001 系统3 m21：首拍单个和弦正下方有短 `>`（truth p002-T62，page x≈170–225、开口约21px，正对最低符头 x≈202.5）；其右 x≈240 起另有独立长渐强发夹（truth p002-T59，x 240→1010）。短 `>` 不接长楔形，是重音。",
            "truth 不改：p002-T62 category=accent，detail.kind=accent/detail.shape='>'/detail.target=(system 3, m21, x 202.5, y 1518.0)；同小节 hairpin 只有 p002-T59 crescendo。",
            "after-slice184/replay63（source 2c8b3d7e…、release 8519f510…）：p001-s03 不发 accent（p002-T62 missing，accent 9/10 full）；hairpins 多发 hairpin-001 diminuendo（x 0.065144→0.088832，conf 0.6913），hairpin truth 12 / predicted 13（extra 1）。",
            "accent 候选扫描 below-staff context；hairpin 排除贴单和弦的短 `>`，先裁决为 accent 再决定是否发发夹。",
            marking_ids=["p002-T62"],
            related_marking_ids=["p002-T59"],
            evidence_files=[
                "p002-T62-accent-context_x2.png",
                "p002-T62-accent-zoom_x6.png",
            ],
            report_refs=[
                "docs/DEFECTS.md#D-111",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §190.3",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §196",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice187/audit-qa/QA-REPORT-slice187.md",
                "docs/recognition-v2.1/proposals/RFC-2026-025-below-staff-accent.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/ai-calibration-2026-12-27/AI-CAL-002-008-DECISIONS.md AI-CAL-002",
            ],
        )
    )

    # --- D-112 (dev delivered + independent QA PASS, slice186; source p004 / app p003 systems 2-4)
    d112_specs = [
        ("D053-CASE-002", "p003-s02", 31, 15, 16, "p004-T16..T47", "measures 44–45", 0),
        ("D053-CASE-003", "p003-s03", 28, 14, 14, "p004-T50..T78", "measures 46–47", 23),
        ("D053-CASE-004", "p003-s04", 9, 5, 4, "p004-T81..T89", "measure 48", 7),
    ]
    for case_id, sid, expected_count, n_i, n_m, id_range, measure_range, dyn_extra in d112_specs:
        ids = [
            item["id"]
            for item in marking_by_system[sid]
            if item["category"] == "fingering_right"
        ]
        assert len(ids) == expected_count, (sid, len(ids), expected_count)
        finger_counts = Counter(
            item["detail"].get("finger")
            for item in marking_by_system[sid]
            if item["category"] == "fingering_right"
        )
        assert finger_counts == {"i": n_i, "m": n_m}, (sid, finger_counts)
        cases.append(
            make_case(
                case_id,
                "D-112 below-staff 斜体右手指法 i/m 被读成力度 f/fff（%s）" % sid,
                "corpus_case",
                ["D-112"],
                ["AI-CAL-003", "slice186 dev"],
                "docs/recognition-v2.1/proposals/RFC-2026-024-below-staff-right-finger.md",
                "fingering_right",
                "fixed-verified",
                "fixed-verified：slice186 独立 QA PASS，open P0/P1/P2=0（release 01833d54…f432，source 0dc95fd6…50fc）；证据 README §194、artifacts/after-slice186/audit-qa/QA-REPORT-slice186.md、DEFECTS D-112 验收行",
                "pass",
                "B",
                "古典吉他谱 below-staff 右手指法 i/m 可能通用，但目前只在本书 15 页验证；宽度/阈值/字形依赖本书排版。",
                "source p004 / app p003 系统2–4（%s）：staff↔TAB 间隙一行斜体小写 i m 成对右手指法字母，不是 f/fff 力度。truth 68 条 fingering_right=i 34 + m 34；本系统 %d 条（i %d + m %d，%s，%s），均绑 voice 1 音符头。"
                % (sid.split("-")[1], expected_count, n_i, n_m, id_range, measure_range),
                "truth 不改：%s 共 %d 条 category=fingering_right，i %d + m %d（%s）；本区域 truth 没有 dynamic 事件。"
                % (sid, expected_count, n_i, n_m, id_range),
                "R225 基线：truth finger_right 89 只匹配 21，漏 68；本系统漏 %d 条 finger_right%s。R225 dynamic truth 131 / predicted 161（extra 30 = p003-s03 23 + p003-s04 7）；本系统多出 %d 条 dynamic（i/m 行被读成 f/fff）。"
                % (
                    expected_count,
                    "，且多出 %d 条 dynamic extra" % dyn_extra if dyn_extra else "（dynamic extra 0）",
                    dyn_extra,
                ),
                "在 below-staff combined（crop+context）图上确认 i→m 行（同行 ≥2 对相邻 i→m），丢弃该行 dynamic 候选，并把确认行 glyph 用既有 finger_right 承载 i/m。",
                marking_ids=ids,
                evidence_files=[
                    "p004-fingering-row-context.png",
                    "p004-fingering-row-zoom_x3.png",
                ],
                report_refs=[
                    "docs/DEFECTS.md#D-112",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §190.3",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §193",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §194",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice186/DEV-REPORT.md",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice186/audit-qa/QA-REPORT-slice186.md",
                    "docs/recognition-v2.1/proposals/RFC-2026-024-below-staff-right-finger.md",
                ],
            )
        )

    # --- slice186 active rules (still in effect; dev delivered + independent QA PASS)
    rule_common_refs = [
        "docs/DEFECTS.md#D-112",
        "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §193",
        "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §194",
        "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice186/DEV-REPORT.md",
        "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice186/audit-qa/QA-REPORT-slice186.md",
        "docs/recognition-v2.1/proposals/RFC-2026-024-below-staff-right-finger.md",
    ]
    rule_system_ids = ["p003-s02", "p003-s03", "p003-s04"]
    cases.append(
        make_case(
            "D053-CASE-005",
            "slice186 生效规则 1/5：below-staff dynamic/finger_right 共用 180 墨迹首过",
            "active_rule",
            ["D-112"],
            ["slice186"],
            "docs/recognition-v2.1/proposals/RFC-2026-024-below-staff-right-finger.md",
            "fingering_right / dynamic",
            "fixed-verified",
            "fixed-verified：slice186 独立 QA PASS（open P0/P1/P2=0）；证据 README §194、artifacts/after-slice186/audit-qa/QA-REPORT-slice186.md；规则仍生效",
            "pass",
            "B",
            "按 sp 相对长度/高度/面积设阈值且无页码、坐标特判；仅当前 15 页验证过。",
            "180 墨迹阈值 8-连通域；先按行删除长度 ≥ max(24, 2×sp) 的长横线（pedal / P.M. / 符杠 / 小节线残段），再保留高度 ≥0.55 sp、面积 ≥12、宽 ≥2 的连通域；dynamic 与 finger_right 共用该 below-staff 首过。",
            "规则来自 RFC-2026-024 规则1 / DEV-REPORT §1；无单一 truth 标签增量，作为 v2 活跃规则登记，不改 truth。",
            "R225 之前 below-staff i/m 行被 dynamic producer 读成 f/fff（dynamic extra 30），finger_right 只扫 top finger band 漏 68；slice186 dev 实现后这两项进入同一首过。",
            "dynamic 与 right-finger 共用 180 墨迹/8-连通/删长横线/高度面积宽门槛的 below-staff 首过。",
            evidence_files=["p004-fingering-row-zoom_x3.png"],
            report_refs=rule_common_refs,
            extra_system_ids=rule_system_ids,
        )
    )
    cases.append(
        make_case(
            "D053-CASE-006",
            "slice186 生效规则 2/5：同行并字 + 按 sp 宽高分类 i / m，180 阈值防浅水印",
            "active_rule",
            ["D-112"],
            ["slice186"],
            "docs/recognition-v2.1/proposals/RFC-2026-024-below-staff-right-finger.md",
            "fingering_right",
            "fixed-verified",
            "fixed-verified：slice186 独立 QA PASS（open P0/P1/P2=0）；证据 README §194、artifacts/after-slice186/audit-qa/QA-REPORT-slice186.md；规则仍生效",
            "pass",
            "B",
            "相对 sp 的宽高带来自本书实测（i 宽 0.801..1.202 sp、m 宽 1.669..2.204 sp、高 1.469..1.603 sp）；其他谱/字体需复核。",
            "同行水平重叠且 y 重叠 >0.5 sp 的连通域并成同一字形；高必须 1.15..1.95 sp；宽 0.60..1.35 sp 判 i，宽 1.50..2.45 sp 判 m，其它形状不接收；180 阈值防浅水印（灰 ~210）把 m 框撑大。",
            "规则来自 RFC-2026-024 规则2 / DEV-REPORT §1；作为 v2 活跃规则登记，不改 truth。",
            "i 与真力度 f、m 与 fff 宽高重叠，单看形状分不开；slice186 dev 前 finger_right 漏 68 且 dynamic 多 30 extra。",
            "同行并字后按相对 sp 宽高分类 i/m，其余形状不接收；用 180 阈值排除浅水印。",
            evidence_files=["p004-fingering-row-zoom_x3.png"],
            report_refs=rule_common_refs,
            extra_system_ids=rule_system_ids,
        )
    )
    cases.append(
        make_case(
            "D053-CASE-007",
            "slice186 生效规则 3/5：同一行 ≥2 对相邻 i→m 才确认指法行",
            "active_rule",
            ["D-112"],
            ["slice186"],
            "docs/recognition-v2.1/proposals/RFC-2026-024-below-staff-right-finger.md",
            "fingering_right / dynamic",
            "fixed-verified",
            "fixed-verified：slice186 独立 QA PASS（open P0/P1/P2=0）；证据 README §194、artifacts/after-slice186/audit-qa/QA-REPORT-slice186.md；规则仍生效",
            "pass",
            "B",
            "≥2 对相邻 i→m 是在本 63 系统/15 页上采用的印刷邻接判据；63 系统真值没有单对 i→m 的反例，其他谱需验证。",
            "连通域按 y 中心聚行（±0.55 sp）；相邻 i→m 对要求 left.symbol=='i'、right.symbol=='m'、gap = right.x0 − left.x1 在 −0.35..0.35 sp；仅当 pair 数 ≥2 才确认该行为印刷右手指法行；单对、真力度 f/fff 宽间距（约 2.3 sp）不确认，维持 dynamic。",
            "规则来自 RFC-2026-024 规则3 / DEV-REPORT §1；作为 v2 活跃规则登记，不改 truth。",
            "单看字形 i 与 f、m 与 fff 宽高重叠；单个 i/m 或混排孤立字形不得恢复（63 系统真值无此形态）。",
            "同一行数相邻 i→m 对（gap −0.35..0.35 sp），pair≥2 才确认指法行；不足 2 对保持 dynamic。",
            evidence_files=["p004-fingering-row-context.png"],
            report_refs=rule_common_refs,
            extra_system_ids=rule_system_ids,
        )
    )
    cases.append(
        make_case(
            "D053-CASE-008",
            "slice186 生效规则 4/5：确认行 dynamic 让位；finger_right 只绑 voice1 唯一最近音符头",
            "active_rule",
            ["D-112"],
            ["slice186"],
            "docs/recognition-v2.1/proposals/RFC-2026-024-below-staff-right-finger.md",
            "fingering_right / dynamic",
            "fixed-verified",
            "fixed-verified：slice186 独立 QA PASS（open P0/P1/P2=0）；证据 README §194、artifacts/after-slice186/audit-qa/QA-REPORT-slice186.md；规则仍生效",
            "pass",
            "A",
            "沿用既有绑定契约，显式歧义 fail-closed（留空并记 uncertainty），不依赖本书页码/坐标。",
            "dynamic 候选与任一确认 finger row 的 y 区间重叠 > 候选框高 50% 时丢弃；finger_right 从同一 combined 图读确认行 glyph，沿用既有绑定：只绑 voice 1，最近音符头 ≤0.69 sp 且与次近差 ≥0.30 sp；歧义/冲突留空并记 uncertainty。worker 使用已有 combined 图路径，不新增请求字段。",
            "规则来自 RFC-2026-024 规则4–6 / DEV-REPORT §1；作为 v2 活跃规则登记，不改 truth。",
            "i/m 行跨 crop 底边 + context 前 21 行，单看 crop 或 context 都看不到整字，必须用 dynamic 同款 combined（crop+context）图；R225 dynamic 把该行读成 f/fff，finger_right 漏 68。",
            "确认行上的 dynamic 候选丢弃；finger_right 仅在 voice1 唯一最近音符头时绑定，歧义留空并记 uncertainty。",
            evidence_files=["p004-fingering-row-context.png"],
            report_refs=rule_common_refs,
            extra_system_ids=rule_system_ids,
        )
    )
    cases.append(
        make_case(
            "D053-CASE-009",
            "slice186 生效规则 5/5：无页码/系统 id/固定坐标硬编码；不新增请求字段或契约，复用既有 finger_right/dynamic",
            "active_rule",
            ["D-112"],
            ["slice186"],
            "docs/recognition-v2.1/proposals/RFC-2026-024-below-staff-right-finger.md",
            "fingering_right / dynamic",
            "fixed-verified",
            "fixed-verified：slice186 独立 QA PASS（open P0/P1/P2=0）；证据 README §194、artifacts/after-slice186/audit-qa/QA-REPORT-slice186.md；规则仍生效",
            "pass",
            "A",
            "通用工程边界：判据只用图像像素/相对 sp/印刷邻接关系；复用既有字段与契约。",
            "slice186 规则不依赖 truth/页码/system id/固定坐标；不新增请求字段，不改 crop、worker.py 逻辑、契约/Score/IDL/schema/snapshot、truth、权重/阈值/params；只改 semantic_producer.py 像素判据与 source identity。已知取舍：单对 i/m 或混排孤立字形不恢复。",
            "规则来自 RFC-2026-024「承载」「边界」「已知取舍」/ DEV-REPORT §1–2；作为 v2 活跃规则登记，不改 truth。",
            "不适用（规则约束，不是单条误识别）",
            "用相对 sp 的通用判据实现并用既有 finger_right/dynamic 字段承载，不做 ID/坐标硬编码，不新增契约。",
            evidence_files=[],
            no_evidence_reason="该条是工程/契约边界规则，无单一原图裁片；实际印刷示例见 D053-CASE-002..008 的裁片。",
            report_refs=rule_common_refs,
            extra_system_ids=rule_system_ids,
        )
    )

    # --- D-113 (slice188 QA PASS overturned by AI-CAL-010; D-117 registered)
    cases.append(
        make_case(
            "D053-CASE-010",
            "D-113 已被 AI-CAL-010 推翻：p002-T02 中间方块是 voice2 二分休止符，不是漏掉的和弦符头（D-117）",
            "corpus_case",
            ["D-113"],
            [
                "AI-CAL-004（superseded by AI-CAL-010）",
                "slice188 QA PASS（基于旧 truth 7，已失效）",
                "AI-CAL-010",
                "AI-CAL-011",
                "slice191",
                "2026-12-27",
            ],
            None,
            "tuplet",
            "registered",
            "registered：AI-CAL-010 推翻 AI-CAL-004——p002-T02 truth 6 个符头，首列 F4 与 A3 之间的方块是第二声部二分休止符（坐 C4 加线、与同列 TAB 方块休止符同形），不是符头；D-113 回填 n064 是误报（D-117）；slice188 QA PASS 基于旧 truth 7 已失效；待 D-117 修复。",
            None,
            "C",
            "扁平实心方块是本谱排印的第二声部二分休止符（与 TAB 同形）；把方块误作符头是特定字形陷阱，其他谱/其他方块需逐条核，不能泛化成通用符头规则。",
            "source p002 系统1 m16 三连音第一组：第一列只有 F4/A3 两个符头、后两列各 2 个，共 6 个符头；F4 与 A3 之间约 20×10 px 的扁平方块坐 C4 加线，与同列 TAB 方块休止符同形同位，是第二声部二分休止符，不是第三个符头（truth p002-T02 group_noteheads=6、noteheads_per_event=[2,2,2]、total_noteheads=6）。",
            "truth（AI-CAL-010 校准后）：p002-T02 category=tuplet，detail.group_noteheads=6、detail.noteheads_per_event=[2,2,2]、detail.total_noteheads=6；首列方块为 voice2 half rest，不计入 group_noteheads；事件级 truth 已由 AI-CAL-011 补该 voice2 二分休止符（p001-s01 65→68 events）。",
            "无产品漏符头错误（AI-CAL-004 已被 AI-CAL-010 推翻）：p002-T02 正确真值是 6 个符头；D-113 回填 n064（C4 16th voice1 tuplet）是误报，违反 truth；R229 同预测重评分 full 932→931、incomplete 0→1（assigned 7 vs expected 6），新缺口归 D-117（回退 n064 + 识别 3 个 voice2 half rest）。",
            "撤回 slice188/D-113 的 intermediate_block 符头回填（n064 是误报）；按 D-117 回退到 6 成员并补识别 3 个 voice2 二分休止符；不改 truth。",
            marking_ids=["p002-T02"],
            evidence_files=[
                "p002-T02-tuplet-chord3_x4.png",
                "p002-T02-staff-block-x6.png",
                "p002-TAB-rest-m16-x5.png",
                "p014-T63-same-glyph-x5.png",
            ],
            report_refs=[
                "docs/DEFECTS.md#D-113",
                "docs/DEFECTS.md#D-117",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §204",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice191/AI-CAL-010-ADJUDICATION.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice191/AI-CAL-010-p002-t02-truth-amendment.json",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice191/AI-CAL-011-p001-s01-event-truth-amendment.json",
            ],
            extra_truth_refs=[
                {
                    "path": repo_rel(EVIDENCE / "truth-p001-s01-visible-full.json"),
                    "sha256": sha256_file(EVIDENCE / "truth-p001-s01-visible-full.json"),
                }
            ],
            extra_fields={
                "superseded_by": "AI-CAL-010",
                "note": (
                    "AI-CAL-010 推翻 AI-CAL-004：p002-T02 首列 F4 与 A3 之间的方块是第二声部二分休止符，不是符头；"
                    "D-113 的 n064 回填是误报，slice191 已回退并由 D-117 闭环（D-117 独立 QA PASS，见 D053-CASE-017）。"
                    "本案例保持 registered：原 slice188 QA 基于旧 truth 7 已失效。"
                ),
            },
        )
    )

    # --- D-114 (3 registered cases; D053-CASE-013 is on a held-out system)
    d114_specs = [
        ("D053-CASE-011", "p003-T25", "p003-T25-system3-left_x2.png", ["p003-T25-system3-left_x2.png"]),
        (
            "D053-CASE-012",
            "p003-T34",
            "p003-T34-system3-left.png",
            ["p003-T34-system3-left.png", "p003-T34-tuplet_x4.png"],
        ),
        ("D053-CASE-013", "p005-T09", "p005-T09-system2-left_x2.png", ["p005-T09-system2-left_x2.png"]),
    ]
    for case_id, mark_id, primary_crop, crops in d114_specs:
        ref = item_refs[mark_id]
        sid = ref["system_id"]
        item = ref["item"]
        m = item["measure"]
        heldout_note = "；本系统属 held-out，仅审计/考试，不得训练" if lock_systems[sid]["split"] == "heldout" else ""
        cases.append(
            make_case(
                case_id,
                "D-114 AI-CAL-009：shared A3 符头计入三连音组（marking truth 6→7；非产品缺陷；%s）" % mark_id,
                "corpus_case",
                ["D-114"],
                ["AI-CAL-009（取代 AI-CAL-005）", "slice189", "slice189 QA PASS", "2026-12-27"],
                None,
                "tuplet",
                "fixed-verified",
                "fixed-verified：AI-CAL-009 裁定为非产品缺陷（marking truth 漏计 shared A3，计数 6→7）；非产品代码修复；slice189 独立 QA PASS 52/52；open P0/P1/P2=0；full 929/936（99.2521%）、tuplet 188/188 full、incomplete 0；证据 README §200/§201、artifacts/after-slice189/AI-CAL-009-ADJUDICATION.md、AI-CAL-009-d114-truth-amendment.json、artifacts/after-slice189/audit-qa/QA-REPORT-slice189.md、DEFECTS D-114 验收行"
                + heldout_note,
                "pass",
                "A",
                "共享符头在 tuplet 计数中按声部事件分别计入（同一 A3 符头：voice1 32nd 属组 + voice2 quarter 不属组）——通用 truth 标注口径教训，不依赖本谱坐标，不是产品识别规则。",
                "source %s 系统%d m%d：`3` 括号下 3 列；每列 2 个视觉符头共 6，但首列低音 A3 是 shared notehead：同一 A3 符头有向下符干（voice2 quarter，不属连音组）和向右上符干接入本组符梁（voice1 32nd，duration 1/12、onset 0、shared_notehead=true，属 3:2 组）。AI-CAL-009 校准后 truth %s：group_noteheads=7、noteheads_per_event=[3,2,2]、total_noteheads=7；首列 3 个符头（C6/E5/A3）、后两列各 2 个（C6/E5）。"
                % (sid.split("-")[0], int(sid.rsplit("-s", 1)[1]), m, mark_id),
                "truth（AI-CAL-009 校准后，事件级 truth 未改）：%s category=tuplet，detail.group_noteheads=7、detail.noteheads_per_event=[3,2,2]、detail.total_noteheads=7；原 marking truth 计数 6 漏计 shared A3。"
                % mark_id,
                "无产品错误：R228 预测与锁前 visible-full 事件真值全等（p002-s03 100/100、p004-s02 99/99，canonical 12 字段）；原 marking truth group_noteheads=6 漏计 shared A3（AI-CAL-005 裁定已被 AI-CAL-009 取代）。",
                "非产品代码修复：AI-CAL-009 校准 marking truth，计入首列 shared A3（group_noteheads 6→7、noteheads_per_event [3,2,2]、total_noteheads 7）后重评分 full 929/936、tuplet 188/188、incomplete 0；产品/schema/事件 truth 不改。",
                marking_ids=[mark_id],
                evidence_files=crops,
                report_refs=[
                    "docs/DEFECTS.md#D-114",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §200",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §201",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice189/AI-CAL-009-ADJUDICATION.md",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice189/AI-CAL-009-d114-truth-amendment.json",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice189/audit-qa/QA-REPORT-slice189.md",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/ai-calibration-2026-12-27/AI-CALIBRATION-RECORD.json AI-CAL-009",
                ],
            )
        )

    # --- D-115 (dev delivered + independent QA PASS, slice190)
    d115_specs = [
        ("D053-CASE-014", "p002-T32", "p002-T32-grace-zoom_x10.png"),
        ("D053-CASE-015", "p012-T50", "p012-T50-grace-zoom_x10.png"),
        ("D053-CASE-016", "p014-T85", "p014-T85-grace-zoom_x10.png"),
    ]
    for case_id, mark_id, crop_name in d115_specs:
        ref = item_refs[mark_id]
        item = ref["item"]
        cases.append(
            make_case(
                case_id,
                "D-115 带斜线小倚音被识别为无斜线（truth slash=true；%s）" % mark_id,
                "corpus_case",
                ["D-115"],
                ["AI-CAL-007", "slice190 dev", "slice190 QA PASS", "2026-12-27"],
                "docs/recognition-v2.1/proposals/RFC-2026-027-residual-grace-slash.md",
                "ornament",
                "fixed-verified",
                "fixed-verified：slice190 独立 QA PASS，open P0/P1/P2=0（QA190-INFO-01 为候选切换流程信息项、非产品缺陷）；release f8eb8d06eeedbd7d119d63e926122fa63ac71bac4d251df657b7d86a2bf050cd（50,986,976 B）、source 3491ad7dfeda8214e2a36268d962147531b454ec168082390a6f426033696748、truth 936 未变；ornament 35/35 full（wrong 0）、full 932/936（99.5726%）、identity 932、matched 932、missing 4（other_mark）、incomplete 0、wrong 0、extra 0、predicted 932；63 重放仅 p001-s02 n012 / p011-s05 n039 / p013-s05 n001 各 1 字段 grace_slash false→true；Python 297/297、JVM 1995/1995；证据 README §203、artifacts/after-slice190/audit-qa/QA-REPORT-slice190.md、DEFECTS D-115 验收行",
                "pass",
                "B",
                "斜线穿过符干的检测逻辑可能通用，但只在 3 个字形/当前分辨率验证；需其他谱/缩放验证。",
                "原图 10× 放大可见带斜线小倚音（斜线穿过符干），truth %s category=ornament、detail.slash/detail.style 明确带斜线。"
                % mark_id,
                "truth 不改：%s category=ornament，detail=%s。"
                % (mark_id, json.dumps(item["detail"], ensure_ascii=False)),
                "after-slice184/replay63 对相应 grace 事件发 grace_slash=false（ornament full 32/35，slash_wrong 3；其余 32 条 true 正确）。slice190 dev 修复后 ornament 35/35 full、wrong 0。",
                "按 RFC-2026-027 增加 grace_slash 残余几何证据门（斜线穿过符干的判据），使该字形输出 true；不改 truth。",
                marking_ids=[mark_id],
                evidence_files=[crop_name],
                report_refs=[
                    "docs/DEFECTS.md#D-115",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §190.3",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §203",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice190/audit-qa/QA-REPORT-slice190.md",
                    "docs/recognition-v2.1/proposals/RFC-2026-027-residual-grace-slash.md",
                    "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/ai-calibration-2026-12-27/AI-CAL-002-008-DECISIONS.md AI-CAL-007",
                ],
            )
        )

    # --- D-117 (dev delivered + independent QA PASS, slice191)
    cases.append(
        make_case(
            "D053-CASE-017",
            "D-117 AI-CAL-010/011：p002-T02 中间方块是 voice2 二分休止符（不是符头），回退 n064 误报并识别 3 个 rest_half",
            "corpus_case",
            ["D-117"],
            ["AI-CAL-010", "AI-CAL-011", "slice191 dev", "slice191 QA PASS", "2026-12-27"],
            "docs/recognition-v2.1/proposals/RFC-2026-028-voice2-ledger-half-rest.md",
            "rest_half / tuplet",
            "fixed-verified",
            "fixed-verified：slice191 独立 QA PASS，open P0/P1/P2=0（4 个信息项 lead 裁定非产品缺陷）；release 4b970a3b6c2562bdbf70ce573bad4779159bc5a1c28459b8a78ee34f491cb198（50,986,976 B）、source 9a26aa3219833c967914312fa41a149621dd88de77f6a05c90d6c65f7d6bbcdc、truth 936（p002-T02=6、truth-p001-s01 rev3 68 events、全系统事件 3359）；marking 932/936、tuplet 188/188 full、incomplete 0；事件级 p001-s01 68/68 full；63 重放 13/13 只 p001-s01 变（删 n064、加 r004/r005/r006，66→68）；真 App 15/15 READY/SAVED、63/63 HTTP200；Python 298/298、JVM 1995/1995；证据 README §206、artifacts/after-slice191/audit-qa/QA-REPORT-slice191.md、DEFECTS D-117 验收行",
            "pass",
            "C",
            "扁平方块形第二声部二分休止符的排印/TAB 同形证据来自本谱；AI-CAL-013 已把 21 处（9 系统）统一裁定（D-118，slice192 QA PASS），其他谱需验证。",
            "p001-s01 m2 列2 / m3 列2 / m4 列1 的三个扁平实心方块（约 20×10 px，坐 C4 加线）是第二声部二分休止符（voice2 half rest，onset 0、duration 2），不是符头；p002-T02 首列 F4/A3 之间同形方块同样是 voice2 half rest。AI-CAL-011 修订 truth-p001-s01-visible-full.json rev3：补 3 个 voice2 half rest，65→68 events、visible_rests 3→6、events_by_measure {1:4,2:18,3:21,4:25}、events_by_voice {1:64,2:4}。",
            "truth：p002-T02 category=tuplet，group_noteheads=6、noteheads_per_event=[2,2,2]、total=6（中间方块为 voice2 half rest，不是符头）；truth-p001-s01-visible-full.json rev3（68 events）已含 3 个 voice2 half rest（m2 列2 / m3 列2 / m4 列1，onset 0、duration 2）；事件级分母 3356→3359。",
            "slice191 前产品错误（已由 D-117 修复并 QA PASS）：slice188/D-113 的 `_recover_intermediate_block_chord_members` 把 p002-T02 方块回填为 note n064（C4、16th、1/6、voice1、tuplet 3:2）→ 误报；同处 3 个 voice2 half rest 预测器未输出；R229 同预测重评分 full 932→931（99.4658%）、incomplete 0→1（p002-T02 assigned 7 vs expected 6）。",
            "回退 `_recover_intermediate_block_chord_members` 的符头回填（去掉 n064），并按 p010-s04 既有 rest_half 通路识别 p001-s01 m2 列2 / m3 列2 / m4 列1 的 3 个 voice2 half rest；不改 truth。slice191 已实现并 QA PASS。",
            marking_ids=["p002-T02"],
            evidence_files=[
                "p002-T02-staff-block-x6.png",
                "p002-TAB-rest-m16-x5.png",
                "p002-TAB-rest-m14-x5.png",
                "p010-s04-known-voice2-half-rest-x8.png",
                "p014-T63-same-glyph-x5.png",
            ],
            report_refs=[
                "docs/DEFECTS.md#D-117",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §204",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §206",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice191/audit-qa/QA-REPORT-slice191.md",
                "docs/recognition-v2.1/proposals/RFC-2026-028-voice2-ledger-half-rest.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice191/AI-CAL-010-ADJUDICATION.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice191/AI-CAL-010-p002-t02-truth-amendment.json",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice191/AI-CAL-011-p001-s01-event-truth-amendment.json",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice191/readonly-p002-t02-half-rest-evidence.json",
            ],
            extra_truth_refs=[
                {
                    "path": repo_rel(EVIDENCE / "truth-p001-s01-visible-full.json"),
                    "sha256": sha256_file(EVIDENCE / "truth-p001-s01-visible-full.json"),
                }
            ],
        )
    )

    # --- D-118 (dev delivered + independent QA PASS, slice192; AI-CAL-012/013)
    d118_systems = [
        "p001-s01",
        "p001-s02",
        "p001-s03",
        "p001-s04",
        "p013-s03",
        "p013-s04",
        "p013-s05",
        "p014-s01",
        "p014-s04",
    ]
    cases.append(
        make_case(
            "D053-CASE-018",
            "D-118 AI-CAL-012/013：21 个扁平实心方块全为第二声部二分休止符（slice192 新增 18 个）",
            "corpus_case",
            ["D-118"],
            ["AI-CAL-012", "AI-CAL-013", "slice192 dev", "slice192 QA PASS", "2026-12-27"],
            "docs/recognition-v2.1/proposals/RFC-2026-028-voice2-ledger-half-rest.md",
            "rest_half",
            "fixed-verified",
            "fixed-verified：slice192 独立 QA PASS，open P0/P1/P2=0（4 个信息项 lead 裁定非产品缺陷）；release cb048dddef26e880b3b9c30bca46ca632ef6909873a1b5103502ba88bd0b7b51（50,986,976 B）、source ebb9b1c68d55111e89076a43c3aee3ee29ce5fb2a7ce4d168716b7729f9791d5、truth 3377 events（visible-full 3204 + p000 173）、marking 936；事件级 3377/3377 full、标记 932/936、tuplet 188/188 full、incomplete 0、missing 4（other_mark）；63 重放只 8 系统变、55 份逐字节同，+18 voice2 half rest；真 App D053-QA192 15/15 READY/SAVED、63/63 HTTP200；Python 302/302、JVM 1995/1995；证据 README §212、artifacts/after-slice192/audit-qa/QA-REPORT-slice192.md、DEFECTS D-118 验收行",
            "pass",
            "C",
            "扁平方块形第二声部二分休止符的排印/TAB 同形证据来自本谱；AI-CAL-013 统一 21 处（9 系统），跨谱需验证。",
            "9 系统 21 个扁平实心方块（坐 C4 加线，10 行或与椭圆相接的 8 行帽）为第二声部二分休止符（voice2 half rest，onset 0、duration 2）：p001-s01 3（slice191 已认）；slice192 新增 18 个 = p001-s02 3、p001-s03 1、p001-s04 2、p013-s03 3、p013-s04 4、p013-s05 1、p014-s01 2、p014-s04 2。AI-CAL-012（p013-s03/s04/s05 8 个）+ AI-CAL-013（其余 10 个）把 21 处全判真。",
            "truth：AI-CAL-012 p013-s03 81→84（+3）、p013-s04 71→75（+4）、p013-s05 68→69（+1）；AI-CAL-013 p001-s02 71→74（+3）、p001-s03 73→74（+1）、p001-s04 59→61（+2）、p014-s01 54→56（+2）、p014-s04 31→33（+2）；连同 AI-CAL-011 p001-s01 65→68（+3）共 21 个 voice2 half rest，事件 truth 3356→3377；slice192 QA 后 3377/3377 full。",
            "slice191 只认 p001-s01 3 个；R230 对其余 18 个 voice2 half rest 未输出（对 truth 3377 为 3359/3377 full，missing 18）。slice192 前 D-118 为 21 个未认/18 个未认的登记状态。",
            "扩展 `_recover_voice2_ledger_half_rests`：像素几何放宽（行数 ≥ max(7, round(0.45·sp))、末 6 行浅墨/强墨极差与均值、core≥0.5·light、紧邻加线）+ 块 x 与 onset-0 和弦 note bbox 相交 + 同谱位已有 D4 note 则拒（是符头不是 rest）+ 只接受 G2 高音谱号；删除「整行已有 voice2 half note」先例，raw rest 行不再否决；识别 21 个 voice2 half rest（slice192 新增 18）。",
            evidence_files=["d118-block-family-x4.png"],
            report_refs=[
                "docs/DEFECTS.md#D-118",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §208",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §210",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §211",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §212",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice192/audit-qa/QA-REPORT-slice192.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice192/DEV-REPORT.md",
                "docs/recognition-v2.1/proposals/RFC-2026-028-voice2-ledger-half-rest.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice191/AI-CAL-012-ADJUDICATION.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice191/AI-CAL-013-ADJUDICATION.md",
            ],
            extra_system_ids=d118_systems,
            extra_truth_refs=[
                {
                    "path": repo_rel(EVIDENCE / ("truth-%s-visible-full.json" % sid)),
                    "sha256": sha256_file(EVIDENCE / ("truth-%s-visible-full.json" % sid)),
                }
                for sid in d118_systems
            ],
            extra_fields={
                "page_numbers": sorted({lock_systems[sid]["page"] for sid in d118_systems})
            },
        )
    )

    # --- D-119 (dev delivered + independent QA PASS, slice193; other_mark glissando)
    d119_systems = ["p004-s04", "p005-s01", "p014-s01", "p014-s03"]
    cases.append(
        make_case(
            "D053-CASE-019",
            "D-119 slice193：other_mark 4 条滑音（glissando）漏报，中心弦像素回退补回（28→32/32）",
            "corpus_case",
            ["D-119"],
            ["slice193 dev", "slice193 QA PASS", "2026-12-27"],
            "docs/recognition-v2.1/proposals/RFC-2026-015-printed-glissando.md",
            "other_mark",
            "fixed-verified",
            "fixed-verified：slice193 独立 QA PASS，open P0/P1/P2=0（6 个信息项 lead 裁定非产品缺陷）；dev 交付 commit 6eaf23ffb、QA PASS 记账 commit 118a3b9ec（HEAD）；source ba164cdc87d671bbb9eabc8b78f286142277cc71e27da9b36321da9455708afd、release 101bbddad6b757831a6541f78f55bcdf3894e93dcd8f95ce50a0ed0698252e6f（50,986,976 B）；R233 事件级 3377/3377 full（visible-full 3204/3204、p000 173/173）、标记级 936/936 full（100%）、other_mark 32/32（28→32）、tuplet 188/188、ornament 35/35、barline 210/210、slur 62/62、tie 18/18；held-out 493/493 + 125/125、train 2884/2884 + 811/811；63 重放只 4 系统各 +1 glissando complete、59 份逐字节同、events 不变 3377；真 App D053-QA193 15/15 READY/SAVED、63/63 HTTP200、live=重放；Python 304/304、LOCK 2/2、JVM 1995/1995；证据 README §215、artifacts/after-slice193/audit-qa/QA-REPORT-slice193.md、DEFECTS D-119 验收行、RFC-2026-015",
            "pass",
            "A",
            "中心弦像素几何（两 notehead bbox 中心连线 + box 外 gap 0.5px 采样墨点覆盖率）是通用判据，不按 page/system/truth 坐标特判；只用于被 notehead bbox mask 截短的 complete 候选。",
            "4 条 other_mark glissando（五线谱侧两音头间的短细实直斜线，全部 descending）：p005-T55（p004-s04 / page 5 / m58，bbox [1840,2196,1856,2204]）、p006-T04（p005-s01 / page 6 / m60，bbox [690,233,708,244]）、p015-T09（p014-s01 / page 15 / m198，bbox [1528,165,1544,172]）、p015-T29（p014-s03 / page 15 / m204，bbox [456,1384,469,1394]）；协议无单独 glissando 类，按 other_mark 计。",
            "truth：以上 4 条 other_mark glissando 保持原判（冻结 marking truth 不变，936 条）；R232 预测 missing 4 全 other_mark（28/32）。slice193 R233 预测在 4 系统各新增 1 条 kind=glissando / attachment=complete（p004-s04 n033→n034、p005-s01 n010→n011、p014-s01 n042→n043、p014-s03 n008→n009），方向均 descending → other_mark 32/32 full、标记级 936/936（100.0000%）、missing/incomplete/wrong/extra 0；事件级 12 字段仍 3377/3377（glissando 属标记级，不在 events 12 字段里）。",
            "R232（slice192 QA）预测缺 4 条 other_mark glissando（全 train）：p005-T55、p006-T04、p015-T09、p015-T29 → 标记级 932/936（99.5726%）、other_mark 28/32、missing 4。4 条线在归一化检测图上被 notehead bbox 的矩形 mask 吃掉大半、残片 8–22px 且 sag>2.5（p014-s01 另被「短而浅」门拒），旧几何门未命中。",
            "detect_glissando_observations 新增 _centre_chord_support（旧几何门收口为 geometry_ok）：被 notehead bbox mask 截短的 complete 候选在旧门失败时走中心弦回退——两 notehead bbox 中心连线 chord 在 box 外 gap 按 0.5px 采样，需 chord |slope|∈[0.10,2.3]、残片 thick/sp∈[0.05,0.40]、采样点到最近墨点距离 ≤max(1.0,0.07·spacing) 的占比 ≥0.60；弧线（chord 空）与横线保持拒绝；observation.slope 取 chord 斜率。",
            marking_ids=["p005-T55", "p006-T04", "p015-T09", "p015-T29"],
            evidence_files=[
                "p005-T55_zoom.png",
                "p006-T04_zoom.png",
                "p015-T09_zoom.png",
                "p015-T29_zoom.png",
                "p005-T55_norm_mask_zoom.png",
                "p006-T04_norm_mask_zoom.png",
                "p015-T09_norm_mask_zoom.png",
                "p015-T29_norm_mask_zoom.png",
            ],
            report_refs=[
                "docs/DEFECTS.md#D-119",
                "docs/DEFECTS.md#D-120",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §213",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §214",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §215",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice193/audit-qa/QA-REPORT-slice193.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice193/DEV-REPORT.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice193/probe-work/probe-normalized-raw.txt",
                "docs/recognition-v2.1/proposals/RFC-2026-015-printed-glissando.md",
            ],
            extra_system_ids=d119_systems,
            extra_truth_refs=[
                {
                    "path": repo_rel(EVIDENCE / ("truth-%s-visible-full.json" % sid)),
                    "sha256": sha256_file(EVIDENCE / ("truth-%s-visible-full.json" % sid)),
                }
                for sid in d119_systems
            ],
            extra_fields={
                "page_numbers": sorted({lock_systems[sid]["page"] for sid in d119_systems})
            },
        )
    )

    # --- D-120 (slice194 dev delivered + independent QA PASS; glissando rule removal)
    cases.append(
        make_case(
            "D053-CASE-020",
            "D-120 slice194：glissando 检测的长竖/横线去除曾为 uint8 no-op；字形先遮 + bool 掩码 + 扁平细横线判据使其真生效（输出不变）",
            "active_rule",
            ["D-120"],
            ["slice194 dev", "slice194 QA PASS", "2026-12-27"],
            "docs/recognition-v2.1/proposals/RFC-2026-015-printed-glissando.md",
            "other_mark / glissando",
            "fixed-verified",
            "fixed-verified：slice194 独立 QA PASS，open P0/P1/P2=0（6 个信息项 lead 裁定非产品缺陷，含既有 QA194-INFO-06 → lead 登记 D-121）；dev 交付 commit 102c0e78c、QA PASS 记账 commit fcde8d1ac（HEAD）；source 919c31e77fc022af514e83f5b68c403ef1e31e7ca7bfcfc48d75327b49817f1b、release d7e6cb641e5b57960eb788c121f04e6b56710a5ae7b2d4fccdc077a200eb7ba7（50,986,976 B）；R234 与 R233 63/63 line_result_json 逐字节相同（changed_systems=[]）、glissando 33（31 complete + 2 open）、accidental 12、uncertainties 307、events 3377；D-120 真修对照：旧 mask[ext]=0 uint8 no-op 3,712px → 新 bool 247,346px（竖 193,417 63/63 + 扁平细横 53,929 51/63）、33 条 glissando bbox 被删 ink 0；事件级 3377/3377 full、标记级 936/936 full（other_mark 32/32）、held-out 493/493 + 125/125、train 2884/2884 + 811/811；Python 306/306、LOCK 2/2、JVM 1995/1995；真 App D053-QA194 15/15 READY/SAVED、63/63 HTTP200、live=重放=slice193 QA live 逐字节、保存 XML 16/16=slice193 QA、重开 1/28 页；清理 success；冻结 144/144；证据 README §218、artifacts/after-slice194/audit-qa/QA-REPORT-slice194.md、DEFECTS D-120 验收行、RFC-2026-015",
            "pass",
            "A",
            "纯归一化图像像素几何（相对 spacing 的 rect/kernel、墨边界极差 ≤1px、中位厚度/块高、连通域），无 page/system/坐标/truth 硬编码；63/63 重放与 R233 逐字节同，输出不变。",
            "D-120（既有缺陷，slice193 probe 发现，slice194 修复）：`detect_glissando_observations` 的长竖线/横线去除用 uint8 花式索引 `mask[ext]=0`，只清图像第 0/1 行（no-op，3,712 px），并未真正去除 stems/barlines/ledger/beam；浅斜楔形 glissando 自身的横 run 可达 2.764·spacing。",
            "truth 不改（事件 3377 / 标记 936）。修复后 R234 63/63 line_result_json 与 R233 逐字节相同（changed_systems=[]）、glissando 33（31 complete + 2 open）、accidental 12、uncertainties 307、events 3377；规则去除真实生效：旧 3,712 px → 新 247,346 px（竖 193,417 63/63 + 扁平细横 53,929 51/63）；33 条 glissando bbox 被删 ink 0；事件级 3377/3377、标记 936/936 full（other_mark 32/32）。",
            "修复前 `mask[ext]=0` 是 uint8 花式索引 no-op，只清第 0/1 行（3,712 px），长竖/横线实际未去除；直接改 bool 会误删字形桥接与浅斜楔形滑音自身的横 run：11 系统变、13 条既有 glissando 丢失（含 2 条 D-119）、0 条新 pair、8 对同 pair 斜率变化、open uncertainty 2→1。",
            "`detect_glissando_observations`：事件字形 bbox 先于规则去除；新增 `_flat_horizontal_rule` 与 `_long_rule_mask`（竖向 `rect(1, round(2.2·sp))` open 全保留；横向 `rect(round(1.3·sp),1)` open 仅保留整段上下墨边界极差 ≤1px 且中位厚度 ≤max(3,0.30·sp)、open 块高 ≤max(2,round(0.25·sp)) 的连通块再各扩 1px）；调用处 `mask[rule_pixels]=0` 真 bool 索引；+2 单测。",
            evidence_files=[],
            no_evidence_reason="该条是像素规则/工程判据（无单一 truth 标记变化；R234 63/63 与 R233 逐字节相同），无单一原图裁片；glissando 外观裁片见 D053-CASE-019。",
            report_refs=[
                "docs/DEFECTS.md#D-120",
                "docs/DEFECTS.md#D-121",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §216",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §217",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md §218",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice194/audit-qa/QA-REPORT-slice194.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice194/DEV-REPORT.md",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice194/audit-qa/d120-fix-probe-qa.json",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice194/probe-work/rule-removal-effect-slice194.json",
                "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice194/probe-work/bool-contrast-slice194.json",
                "docs/recognition-v2.1/proposals/RFC-2026-015-printed-glissando.md",
            ],
        )
    )

    assert len(cases) == 20, len(cases)
    case_status_counts = Counter(c["status"] for c in cases)
    assert case_status_counts == {"fixed-verified": 19, "registered": 1}, case_status_counts
    heldout_case_ids = sorted(c["case_id"] for c in cases if not c["train_eligible"])
    assert heldout_case_ids == ["D053-CASE-013"], heldout_case_ids
    for case in cases:
        assert case["evidence_crops"] or case["evidence_crop_missing_reason"], case["case_id"]
    cases_bytes = (
        "\n".join(
            json.dumps(case, ensure_ascii=False, sort_keys=True, separators=(",", ":"))
            for case in cases
        )
        + "\n"
    ).encode("utf-8")
    rel_cases = repo_rel(CASES_PATH)
    assert rel_cases not in expected_files
    expected_files[rel_cases] = cases_bytes

    # ------------------------------------------------------------------
    # 9. Summary with all counts, hashes, validation and coverage.
    # ------------------------------------------------------------------
    def coverage_entry(num, den):
        return {
            "numerator": num,
            "denominator": den,
            "pct": round(100.0 * num / den, 2) if den else None,
        }

    coverage = {
        "marking_items_with_page_image": coverage_entry(936, 936),
        "marking_items_with_page_bbox_px": coverage_entry(936, 936),
        "marking_items_with_archive_crop": coverage_entry(936, 936),
        "events_with_page_x": coverage_entry(totals["events_with_page_x"], totals["events"]),
        "events_with_page_y": coverage_entry(totals["events_with_page_y"], totals["events"]),
        "events_with_page_x_and_y": coverage_entry(totals["events_with_page_x_and_y"], totals["events"]),
        "events_with_page_bbox_px": coverage_entry(totals["events_with_page_bbox"], totals["events"]),
        "events_with_context_patch": coverage_entry(totals["events_with_context_patch"], totals["events"]),
        "events_without_any_pixel_coordinate": coverage_entry(
            totals["events_without_pixel_coordinate"], totals["events"]
        ),
        "pages_with_page_image_archive": coverage_entry(15, 15),
    }

    geometry_validation = {
        "transform_formula": "page_x = offset_x + scale_x * crop_x; page_y = offset_y + scale_y * crop_y",
        "coordinate_space": "truth event x_pixel/y_pixel/x_center_a/x_center_b -> R203 system crop pixels -> full page pixels (2380x3368)",
        "source": "R203 app capture manifests (all 63 systems: offset_x=16.0, scale_x=scale_y=1.0, rotation=0, perspective=null; offset_y per system)",
        "truth_source_manifests_equal_r203_for_51_visible_full": truth_manifest_matches,
        "p013_x_center_context": "p013-s01/p013-s02 reader x_center_a/x_center_b measured on the R203 crop (neutral source_crop sha verified); page_x is mean of mapped a/b, both mapped values kept.",
        "crop_vs_page_validation": {
            "systems_checked": len(registration_stats),
            "mean_abs_diff_max": max(x[0] for x in registration_stats),
            "max_channel_diff": max(tr["crop_vs_page_validation"]["max_channel_diff"] for tr in transforms.values()),
            "note": "63/63 R203 crop images vs same page-image region at manifest offset; residual is PNG/RGB rounding, no geometric shift.",
        },
        "marking_bbox_validation": {
            "marking_bboxes_total": 936,
            "inside_system_crop_checked": marking_box_inside,
            "outside_system_crop_not_checkable_by_transform": marking_box_outside,
            "inside_mean_abs_diff_max": max(marking_box_mean_diffs) if marking_box_mean_diffs else None,
            "note": "Mapped page_bbox_px inverse into the R203 crop and compared pixels with the page box; inside boxes match at same coordinates (residual RGB rounding); boxes outside the crop are still cropped from the full page with their truth page_bbox_px.",
        },
    }

    summary = {
        "schema": SUMMARY_SCHEMA,
        "dataset_version": "v2",
        "generator": repo_rel(SCRIPT_PATH),
        "generator_sha256": sha256_file(SCRIPT_PATH),
        "truth_source_root": repo_rel(EVIDENCE),
        "output_root": repo_rel(OUT_ROOT),
        "heldout_policy": (
            "HELDOUT-ONLY-NO-TRAIN: the 10 systems in d053/heldout/ must never be used "
            "for training or parameter tuning; final-exam reading only, per "
            "HELDOUT-LOCK-D053.json. Casebook entries with split=heldout "
            "(D053-CASE-013) are also train_eligible=false."
        ),
        "lock": {
            "path": repo_rel(LOCK_PATH),
            "sha256": lock_sha,
            "status": lock["status"],
            "seed": seed,
            "rule": lock["rule"],
            "created_at": lock["created_at"],
            "heldout_system_ids": sorted(heldout_ids),
        },
        "truth_update_notes": [
            "2026-12-27 AI-CAL-009 (slice189) amended marking truth: p003-T25/T34 and p005-T09 group_noteheads 6->7, noteheads_per_event [2,2,2]->[3,2,2], total_noteheads 6->7 (shared A3 notehead); after-slice156/158 truth files and the after-slice168 all-pages summary were refreshed after HELDOUT-LOCK-D053.json was created.",
            "2026-12-27 AI-CAL-010 (slice191) amended marking truth p002-T02: group_noteheads 7->6, noteheads_per_event [3,2,2]->[2,2,2], total_noteheads 7->6 (the mid block is a voice2 half rest, not a notehead); AI-CAL-004 superseded; D-113 product fix overturned and D-117 registered.",
            "2026-12-27 AI-CAL-011 (slice191) revised truth-p001-s01-visible-full.json to revision 3: +3 voice2 half rests (m2 col2, m3 col2, m4 col1), 65->68 events.",
            "2026-12-27 AI-CAL-012 (slice192) amended event truth p013-s03/s04/s05: +3/+4/+1 voice2 half rests -> 81->84 / 71->75 / 68->69 events; visible-full 3186->3194; total 3359->3367.",
            "2026-12-27 AI-CAL-013 (slice192) amended event truth p001-s02(+3), p001-s03(+1), p001-s04(+2), p014-s01(+2), p014-s04(+2): total 3367->3377; together AI-CAL-011/012/013 give 21 voice2 half rests across 9 systems; D-118 fixed-verified after slice192 QA PASS (release cb048ddde...b451, source ebb9b1c6...91d5); marking truth unchanged 936.",
            "HELDOUT-LOCK-D053.json is immutable and unchanged: its sources.marking_truth_summary_sha256 records the pre-AI-CAL-009 summary hash; validation.marking_summary_sha256 is the current hash (59ab1f1c...) and validation.marking_summary_matches_lock_recorded_sha is false by design. The lock also records 3356 events; current truth has 3377 (21 post-lock voice2 half rests: p001-s01 65->68 by AI-CAL-011; p013-s03 81->84, p013-s04 71->75, p013-s05 68->69 by AI-CAL-012; p001-s02 71->74, p001-s03 73->74, p001-s04 59->61, p014-s01 54->56, p014-s04 31->33 by AI-CAL-013).",
            "AI-CAL-009/010/011/012/013 are truth calibrations and did not change product code/thresholds/weights/contracts by themselves; slice192 delivered the D-118 product fix; held-out list unchanged (all 21 post-lock rest changes are in train systems).",
            "2026-12-27 slice193 / D-119 is a product fix (not a truth calibration): detect_glissando_observations gains the _centre_chord_support fallback and recovers 4 other_mark glissando markings (p005-T55, p006-T04, p015-T09, p015-T29; all train); marking truth unchanged 936, event truth unchanged 3377, other_mark 28->32/32, marking full 932->936/936; D-120 (uint8 mask no-op) was registered as unfixed at that point and is fixed later in slice194.",
            "2026-12-27 slice194 / D-120 is a product fix (not a truth calibration): detect_glissando_observations removes long vertical/horizontal rules with a real bool mask (glyph boxes occluded first; _long_rule_mask keeps all vertical rect(1, round(2.2*sp)) opens and only flat thin horizontal opens: boundary range <=1px, median thickness <=max(3,0.30*sp), block height <=max(2,round(0.25*sp)), each expanded 1px); old mask[ext]=0 was a uint8 fancy-index no-op (3,712 px, rows 0/1 only), new mask[rule_pixels]=0 removes 247,346 px (vertical 193,417 on 63/63 systems + flat thin horizontal 53,929 on 51/63); 33 glissando bboxes lose 0 ink. R234 63/63 line_result_json is byte-identical to R233 (changed_systems=[]); glissando 33 (31 complete + 2 open), accidental 12, uncertainties 307, events 3377; marking 936/936 full, other_mark 32/32; truth unchanged. D-120 is fixed-verified after slice194 QA PASS (D053-CASE-020, active_rule, generic). D-121 registered/unfixed: pre-existing reader FULL mode page-8 left_finger s0-g323 box right 1037.894 > page_width 1032.0, focus_out_of_page=1, ink_out_of_page=0 (same in slice190-193 QA baselines); no case.",
        ],
        "totals": totals,
        "coverage": coverage,
        "geometry_validation": geometry_validation,
        "event_basis_counts": dict(sorted(event_basis_counts.items())),
        "per_page": [per_page[n] for n in sorted(per_page)],
        "page_images": [page_meta[n] for n in sorted(page_meta)],
        "files": summary_files,
        "cases": {
            "path": rel_cases,
            "sha256": sha256_bytes(cases_bytes),
            "schema": CASE_SCHEMA,
            "count": len(cases),
            "by_status": {k: int(case_status_counts.get(k, 0)) for k in ("fixed-verified", "registered", "fixed-in-fix", "pending")},
            "by_generality": dict(sorted(Counter(c["generality"] for c in cases).items())),
            "by_split": dict(sorted(Counter(c["split"] for c in cases).items())),
            "train_eligible_count": sum(1 for c in cases if c["train_eligible"]),
            "heldout_case_ids": heldout_case_ids,
            "note": "Curated from docs/DEFECTS.md, README §190.3/§193/§194/§196/§198/§200/§201/§203/§204/§206/§208/§210/§211/§212/§213/§214/§215/§216/§217/§218, after-slice186/187/188/190/191/192/193/194 QA reports, after-slice189 QA + AI-CAL-009, after-slice191 AI-CAL-010/011, after-slice192 AI-CAL-012/013, RFC-2026-024/025/026/027/028 and RFC-2026-015, and AI-CAL decisions; D-111, D-112, D-114, D-115, D-117, D-118 (slice192 QA PASS), D-119 (slice193 QA PASS, other_mark 32/32, marking 936/936) and D-120 (slice194 QA PASS; glissando rule removal takes effect with no output change; R234 byte-identical to R233) are fixed-verified; D-113 (slice188 QA PASS based on superseded truth 7, overturned by AI-CAL-010; n064 misfill reverted in slice191 and closed through D-117) remains registered with superseded_by=AI-CAL-010; D-121 (pre-existing reader FULL mode page-8 focus_out_of_page=1 on a left_finger glyph box; QA194-INFO-06) is registered/unfixed and has no case. D053-CASE-013 remains held-out/train_eligible=false; D053-CASE-020 (D-120) is an active_rule with split=generic (no truth label increment, no held-out).",
        },
        "archive": {
            "root": repo_rel(ARCHIVE_ROOT),
            "ignored_by_git": True,
            "page_images": {"count": page_image_archive_count},
            "marking_crops": {"count": marking_crop_count},
            "event_context_patches": {"count": event_patch_count},
            "case_crops": {"count": len(case_crop_cache)},
            "note": "Images are not committed; every reference carries repo-relative path + sha256 in samples/cases. Rerun the exporter (or --check) to rebuild/verify archive from read-only truth.",
        },
        "sources": [all_source_entries[p] for p in sorted(all_source_entries)],
        "validation": {
            "lock_hash_rule_matches_heldout_ids": True,
            "heldout_list_unchanged": True,
            "aggregate_r203_ids_equal_lock": True,
            "aggregate_r203_event_total": 3356,
            "aggregate_r203_per_system_event_counts_equal_lock": True,
            "aggregate_r204_ids_equal_lock": True,
            "aggregate_r204_event_total": 3356,
            "aggregate_r204_per_system_event_counts_equal_lock": True,
            "aggregate_r204_all_12_fields_exact_systems": 63,
            "marking_summary_pages": 15,
            "marking_summary_items": 936,
            "marking_items_exported": total_marking_items,
            "marking_per_system_counts_equal_lock": True,
            "marking_page_category_counts_match_summary": True,
            "all_63_r203_transform_manifests_loaded": True,
            "all_63_page_images_sha_verified": True,
            "all_12_fields_present_in_all_events": True,
            "current_event_total": current_event_total,
            "lock_recorded_event_total": 3356,
            "event_counts_match_lock_recorded": False,
            "per_system_event_count_mismatches": event_count_mismatches,
            "truth_sha256_p001_s01_visible_full": sha256_file(EVIDENCE / "truth-p001-s01-visible-full.json"),
            "truth_sha256_p002_marking": sha256_file(EVIDENCE / "artifacts" / "after-slice155" / "truth-p002-marking.json"),
            "marking_summary_sha256": marking_summary_sha,
            "marking_summary_lock_recorded_sha256": lock_marking_summary_sha,
            "marking_summary_matches_lock_recorded_sha": marking_summary_sha == lock_marking_summary_sha,
        },
        "known_gaps": [
            "Event truth still has no page_bbox_px (0/3377). Page point x is available for 2874/3377=85.11% (2695 x_pixel, including 21 AI-CAL-011/012/013 rests, + 179 reader x_centres), page point y for 1017/3377=30.12%, both x+y for 1017 (30.12%). 503 events have no pixel coordinate at all (p000 4 systems 173 + p003-s01 51, p004-s02 99, p004-s03 55, p010-s03 27, p011-s04 57, p012-s01 41); p000 has no geometry in truth and none was synthesized.",
            "Event context patches (1017) are 64x64 px windows centred on truth page_x/page_y (radius 32 px) - they are context crops, NOT truth bboxes; page_bbox_px stays null for all events.",
            "p013-s01/p013-s02 have reader x_center_a/x_center_b only (179 events): page_x is the mean of the two mapped reader centres; both mapped centres are kept; no y and no box.",
            "Marking page_bbox_px is page pixel space (2380x3368). Event x_pixel/y_pixel are system-crop pixels; mapping uses R203 manifests offset_x=16.0, offset_y per system, scale 1.0, rotation 0; validated against full-page pixels and 607 in-crop marking boxes (max mean abs diff 0.7627/255, no geometric shift). 329 marking boxes lie outside the system crop but remain valid page boxes and are cropped from the full page.",
            "p000 event fields measure_ordinal/kind/step/alter/octave are derived from the two frozen p000 truth files as documented in event_truth.merge_note; geometry fields are null with reasons.",
            "Marking truth has 936 confirmed items; unresolved (2) and excluded observations (19) are not exported as labels.",
            "R203 aggregate classifies 8 systems as rhythm_voice_only; the later 2026-12-25 truth-*-visible-full.json merge and R204 aggregate provide independent 12-field truth for those systems and are exported here. R203 system ids and event counts still match exactly.",
            "Casebook: D-111 (slice187), D-112 (slice186), D-114 (slice189 AI-CAL-009 non-product truth calibration), D-115 (slice190), D-117 (slice191 QA PASS 13/13; open P0/P1/P2=0, 4 INFO non-defects), D-118 (slice192; 21 voice2 half rests, AI-CAL-012/013; QA PASS open P0/P1/P2=0, 4 INFO non-defects), D-119 (slice193; 4 other_mark glissando restored, other_mark 32/32, marking 936/936; QA PASS open P0/P1/P2=0, 6 INFO non-defects) and D-120 (slice194; long vertical/horizontal rule removal now real: bool mask + glyph-first + flat thin horizontal rule; R234 63/63 byte-identical to R233; QA PASS open P0/P1/P2=0, 6 INFO non-defects, one pre-existing QA194-INFO-06 registered as D-121) are fixed-verified; D-113 (slice188 QA PASS based on superseded truth 7, overturned by AI-CAL-010; n064 misfill reverted in slice191 and closed through D-117) remains registered with superseded_by=AI-CAL-010; D-121 (pre-existing reader FULL mode page-8 left_finger s0-g323 box right 1037.894 > page_width 1032.0, focus_out_of_page=1, ink_out_of_page=0; same in slice190-193 QA baselines) is registered/unfixed with no case. D053-CASE-013 uses held-out system p004-s02 and is marked train_eligible=false / HELDOUT-ONLY-NO-TRAIN. D053-CASE-018 (D-118) is train-only (9 train systems, no held-out); D053-CASE-019 (D-119) is train-only (4 train systems, 4 marking items, no held-out); D053-CASE-020 (D-120) is an active_rule with split=generic and no truth label change. Evidence: D-120 -> README §217/§218 + artifacts/after-slice194/audit-qa/QA-REPORT-slice194.md + RFC-2026-015; D-119 -> README §213/§214/§215 + artifacts/after-slice193/audit-qa/QA-REPORT-slice193.md + RFC-2026-015; D-117 -> README §206 + artifacts/after-slice191/audit-qa/QA-REPORT-slice191.md + RFC-2026-028; D-118 -> README §208/§210/§211/§212 + artifacts/after-slice192/audit-qa/QA-REPORT-slice192.md + RFC-2026-028; D-113 -> README §204 + AI-CAL-010 adjudication/amendments; D-111/D-112/D-114/D-115 evidence as previously recorded in README §194/§196/§198/§200/§201/§203.",
            "This export is still not a complete fine-tuning dataset for detection/end-to-end transcription: only one score, 15 pages / 63 systems; no event-level bbox truth; 503 events lack coordinates; marking crops have page boxes for 18 classes, but there is no multi-book validation set.",
        ],
    }
    summary_path = OUT_ROOT / "summary.json"
    rel_summary = repo_rel(summary_path)
    summary_bytes = dump_json_bytes(summary)
    assert rel_summary not in expected_files
    expected_files[rel_summary] = summary_bytes

    # total expected files = 63 samples + summary + cases + archive images
    total_expected = len(expected_files) + len(archive_files)
    assert total_expected == 63 + 1 + 1 + 15 + 936 + 1017 + len(case_crop_cache), (
        total_expected,
        63 + 1 + 1 + 15 + 936 + 1017 + len(case_crop_cache),
    )

    # ------------------------------------------------------------------
    # 10. --check: compare in memory vs disk, never write.
    # ------------------------------------------------------------------
    if check_only:
        return run_check(expected_files, archive_files, summary_bytes, rel_summary, len(cases))

    return run_write(expected_files, archive_files, totals, cases, coverage, rel_summary)


def _first_json_diff(a, b, path="$"):
    if type(a) is not type(b):
        return "%s: type expected %s got %s" % (path, type(a).__name__, type(b).__name__)
    if isinstance(a, dict):
        a_keys = set(a)
        b_keys = set(b)
        missing = sorted(a_keys - b_keys)
        extra = sorted(b_keys - a_keys)
        if missing:
            return "%s: missing key %r" % (path, missing[0])
        if extra:
            return "%s: unexpected key %r" % (path, extra[0])
        for key in sorted(a):
            diff = _first_json_diff(a[key], b[key], "%s.%s" % (path, key))
            if diff:
                return diff
        return None
    if isinstance(a, list):
        if len(a) != len(b):
            return "%s: list length expected %d got %d" % (path, len(a), len(b))
        for i, (x, y) in enumerate(zip(a, b)):
            diff = _first_json_diff(x, y, "%s[%d]" % (path, i))
            if diff:
                return diff
        return None
    if a != b:
        return "%s: expected %r got %r" % (path, a, b)
    return None


def describe_mismatch(rel, expected, actual):
    if actual is None:
        return "MISSING (expected sha256=%s)" % sha256_bytes(expected)
    if rel.endswith(".json"):
        try:
            diff = _first_json_diff(
                json.loads(expected.decode("utf-8")), json.loads(actual.decode("utf-8"))
            )
            if diff:
                return "JSON diff: " + diff
        except Exception as exc:  # noqa: BLE001
            return "JSON parse failed (%s); expected sha256=%s actual sha256=%s" % (
                exc,
                sha256_bytes(expected),
                sha256_bytes(actual),
            )
    if rel.endswith(".jsonl"):
        el = expected.decode("utf-8").splitlines()
        al = actual.decode("utf-8").splitlines()
        if len(el) != len(al):
            return "JSONL line count expected %d got %d; expected sha256=%s actual sha256=%s" % (
                len(el),
                len(al),
                sha256_bytes(expected),
                sha256_bytes(actual),
            )
        for i, (e, a) in enumerate(zip(el, al)):
            if e != a:
                try:
                    diff = _first_json_diff(json.loads(e), json.loads(a))
                except Exception:  # noqa: BLE001
                    diff = None
                return "JSONL line %d differs%s; expected sha256=%s actual sha256=%s" % (
                    i + 1,
                    (": " + diff) if diff else "",
                    sha256_bytes(expected),
                    sha256_bytes(actual),
                )
    return "sha256 expected %s actual %s (bytes expected %d got %d)" % (
        sha256_bytes(expected),
        sha256_bytes(actual),
        len(expected),
        len(actual),
    )


def run_check(expected_files, archive_files, summary_bytes, rel_summary, cases_count):
    mismatches = []
    expected = dict(expected_files)
    expected.update(archive_files)
    for rel in sorted(expected):
        path = REPO / rel
        if not path.exists():
            mismatches.append((rel, describe_mismatch(rel, expected[rel], None)))
            continue
        actual = path.read_bytes()
        if actual != expected[rel]:
            mismatches.append((rel, describe_mismatch(rel, expected[rel], actual)))

    # stale generated sample JSON and stale archive files are drift too.
    expected_set = set(expected)
    for split in ("train", "heldout"):
        directory = OUT_ROOT / split
        if directory.exists():
            for path in sorted(directory.glob("*.json")):
                rel = repo_rel(path)
                if rel not in expected_set:
                    mismatches.append((rel, "EXTRA unexpected generated file"))
    if ARCHIVE_ROOT.exists():
        for path in sorted(ARCHIVE_ROOT.rglob("*")):
            if path.is_file() and path.name != ".DS_Store":
                rel = repo_rel(path)
                if rel not in expected_set:
                    mismatches.append((rel, "EXTRA unexpected archive file"))

    if mismatches:
        print("CHECK FAILED: %d mismatch(es)" % len(mismatches))
        for rel, detail in mismatches[:80]:
            print("  MISMATCH %s: %s" % (rel, detail))
        if len(mismatches) > 80:
            print("  ... %d more" % (len(mismatches) - 80))
        return 1
    print("CHECK OK: recomputed v2 export matches disk byte-for-byte (no files written).")
    print(
        "checked_files=%d: system_samples=63 (train=53, heldout=10), cases=%d, summary=1, "
        "archive pages=15, marking_crops=936, event_context_patches=1017, case_crops=%d"
        % (len(expected), cases_count, len(expected) - (63 + 1 + 1 + 15 + 936 + 1017))
    )
    print("summary_sha256=" + sha256_bytes(summary_bytes))
    return 0


def run_write(expected_files, archive_files, totals, cases, coverage, rel_summary):
    expected = dict(expected_files)
    expected.update(archive_files)
    root = TRAINING_ROOT.resolve()

    def safe_path(rel):
        path = (REPO / rel).resolve()
        if root not in path.parents:
            raise RuntimeError("refusing to write outside training-data: %s" % path)
        return path

    # remove stale generated archive files first so the archive matches exactly
    if ARCHIVE_ROOT.exists():
        for path in sorted(ARCHIVE_ROOT.rglob("*")):
            if path.is_file() and path.name != ".DS_Store":
                rel = repo_rel(path)
                if rel not in expected:
                    path.unlink()

    for rel in sorted(expected):
        path = safe_path(rel)
        data = expected[rel]
        if path.exists() and path.read_bytes() == data:
            continue
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)

    # remove stale sample JSON files in train/heldout
    for split in ("train", "heldout"):
        directory = OUT_ROOT / split
        if directory.exists():
            for path in sorted(directory.glob("*.json")):
                rel = repo_rel(path)
                if rel not in expected_files:
                    path.unlink()

    summary_sha = sha256_bytes(expected[rel_summary])
    print(
        "exported v2: %d systems (%d train / %d heldout), %d events, %d marking items"
        % (
            totals["systems"],
            totals["train_systems"],
            totals["heldout_systems"],
            totals["events"],
            totals["marking_items"],
        )
    )
    print(
        "coverage: page_x=%d/%d (%.2f%%), page_y=%d/%d (%.2f%%), page_x+y=%d/%d (%.2f%%), event_bbox=%d/%d (%.2f%%), marking_archive_crops=%d/%d (%.2f%%)"
        % (
            totals["events_with_page_x"],
            totals["events"],
            coverage["events_with_page_x"]["pct"],
            totals["events_with_page_y"],
            totals["events"],
            coverage["events_with_page_y"]["pct"],
            totals["events_with_page_x_and_y"],
            totals["events"],
            coverage["events_with_page_x_and_y"]["pct"],
            totals["events_with_page_bbox"],
            totals["events"],
            coverage["events_with_page_bbox_px"]["pct"],
            totals["marking_items_with_archive_crop"],
            totals["marking_items"],
            coverage["marking_items_with_archive_crop"]["pct"],
        )
    )
    print(
        "cases: %d (fixed-verified=%d, registered=%d, pending=%d; train_eligible=%d; heldout=%s)"
        % (
            len(cases),
            sum(1 for c in cases if c["status"] == "fixed-verified"),
            sum(1 for c in cases if c["status"] == "registered"),
            sum(1 for c in cases if c["status"] == "pending"),
            sum(1 for c in cases if c["train_eligible"]),
            ",".join(c["case_id"] for c in cases if not c["train_eligible"]) or "none",
        )
    )
    print("archive files: pages=15, marking_crops=936, event_context_patches=1017")
    print("summary: %s sha256=%s" % (rel_summary, summary_sha))
    return 0


if __name__ == "__main__":
    sys.exit(main())
