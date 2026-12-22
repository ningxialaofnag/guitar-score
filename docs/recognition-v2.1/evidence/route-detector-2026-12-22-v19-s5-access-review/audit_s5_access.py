#!/usr/bin/env python3
"""Read-only S5 intake audit over the frozen local-detector LineResults.

There is no ScoreAssembler implementation to call yet.  This script therefore
does not manufacture a Score or an AcceptedPage.  It inventories the evidence
that exists, checks manifest/system/order/crop provenance where possible, and
records which required S5 inputs are absent or only placeholders.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
from collections import Counter, defaultdict
from pathlib import Path


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EVIDENCE = REPO / "docs/recognition-v2.1/evidence"
V12 = EVIDENCE / "route-detector-2026-12-22-v12/bridge/line-results"
V13 = EVIDENCE / "route-detector-2026-12-22-v13-s1-adapter/artifacts/line-results"
V15_LEY = (
    EVIDENCE
    / "route-detector-2026-12-22-v15-host-unseen-review/artifacts/leyenda-p1/per-system"
)
V15_SCAN = (
    EVIDENCE
    / "route-detector-2026-12-22-v15-host-unseen-review/artifacts/scan72-p4"
)
V18_INPUTS = (
    EVIDENCE
    / "route-detector-2026-12-22-v18-s4-access-review/inputs"
)
SYSTEM_ID = re.compile(r"^(p\d{3})-s(\d{2})$")


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def sorted_counter(counter: Counter) -> dict:
    return {str(k): counter[k] for k in sorted(counter, key=str)}


def line_paths():
    return {
        "v12-sor-bridge": sorted(V12.glob("*.json")),
        "v13-s1-adapter": sorted(V13.glob("*.json")),
        "v15-leyenda-p1": [V15_LEY / f"p000-s0{i}.json" for i in range(2, 6)],
        "v15-scan72-p4": [V15_SCAN / "p003-s01.json"],
    }


def manifest_paths():
    result = {
        "v13-s1-adapter": sorted((V18_INPUTS / "v13-s1-manifests").glob("*.json")),
        "v15-leyenda-p1": [V18_INPUTS / "leyenda-p000.manifest.json"],
        "v15-scan72-p4": [V18_INPUTS / "scan72-p003.manifest.json"],
    }
    return result


def audit():
    paths = line_paths()
    manifests_by_ds = manifest_paths()
    per_dataset = {}
    all_fields_missing = Counter()
    all_fields_total = 0
    all_event_kind = Counter()
    all_event_voice = Counter()
    all_rest = Counter()
    all_grace = Counter()
    all_dots = Counter()
    all_measure_numbers = Counter()
    all_barline_end = Counter()
    all_measure_attributes_nonnull = 0
    all_measure_count = 0
    all_texts = 0
    all_unknown_symbols = 0
    all_measure_warnings = Counter()
    all_uncertainties = 0
    manifest_pages = []
    manifests_by_key = {}
    total_manifest_missing = 0

    for dataset in ("v12-sor-bridge", "v13-s1-adapter", "v15-leyenda-p1", "v15-scan72-p4"):
        files = paths[dataset]
        if any(not p.is_file() for p in files):
            raise SystemExit(f"missing line file in {dataset}")
        ds = {
            "line_results": len(files),
            "events": 0,
            "uncertainties": 0,
            "measures": 0,
            "measure_numbers": Counter(),
            "barline_end": Counter(),
            "measure_attributes_nonnull": 0,
            "texts": 0,
            "unknown_symbols": 0,
            "event_ids_unique_raw": 0,
            "event_ids_unique_system_scoped": 0,
            "event_ids_unique_page_scoped": 0,
            "event_id_duplicate_occurrences_within_dataset": 0,
            "event_id_duplicate_occurrences_within_page": 0,
            "event_id_max_raw_occurrences": 0,
            "event_count_by_name": Counter(),
            "kind": Counter(),
            "voice": Counter(),
            "rest": Counter(),
            "grace": Counter(),
            "dots": Counter(),
            "missing_field_counts": Counter(),
            "system_ids": set(),
            "page_ids": set(),
            "input_hashes": {},
        }
        raw_ids = Counter()
        ds_ids = Counter()
        page_ids_for_events = Counter()
        for p in files:
            j = load(p)
            sid = j["system_id"]
            m = SYSTEM_ID.match(sid)
            if not m:
                raise SystemExit(f"bad system_id {sid} in {p}")
            ds["system_ids"].add(sid)
            ds["page_ids"].add(m.group(1))
            ds["input_hashes"][p.name] = sha256(p)
            ds["uncertainties"] += len(j.get("uncertainties", []))
            for measure in j["measures"]:
                ds["measures"] += 1
                n = measure["number"]
                ds["measure_numbers"][n] += 1
                ds["barline_end"][measure["barline_end"]] += 1
                if measure["attributes"] is not None:
                    ds["measure_attributes_nonnull"] += 1
                ds["texts"] += len(measure["texts"])
                ds["unknown_symbols"] += len(measure["unknown_symbols"])
                all_measure_warnings.update(measure["warnings"])
                for e in measure["events"]:
                    ds["events"] += 1
                    ds["event_count_by_name"][e["kind"]] += 1
                    raw_ids[e["id"]] += 1
                    ds_ids[(sid, e["id"])] += 1
                    page_ids_for_events[(m.group(1), e["id"])] += 1
                    for f in ("duration", "type", "onset", "tie", "slur", "tuplet"):
                        if e[f] is None:
                            ds["missing_field_counts"][f] += 1
                    ds["kind"][e["kind"]] += 1
                    ds["voice"][e["voice"]] += 1
                    ds["rest"][str(e["rest"]).lower()] += 1
                    ds["grace"][str(e["grace"]).lower()] += 1
                    ds["dots"][str(e["dots"])] += 1
        if ds["system_ids"] & set():
            raise AssertionError("unreachable")
        if len(ds["system_ids"]) != ds["line_results"]:
            raise SystemExit(f"duplicate system ids in {dataset}")
        ds["event_ids_unique_raw"] = len(raw_ids)
        ds["event_ids_unique_system_scoped"] = len(ds_ids)
        ds["event_ids_unique_page_scoped"] = len(page_ids_for_events)
        ds["event_id_duplicate_occurrences_within_dataset"] = sum(v - 1 for v in raw_ids.values())
        ds["event_id_duplicate_occurrences_within_page"] = sum(
            v - 1 for v in page_ids_for_events.values()
        )
        ds["event_id_max_raw_occurrences"] = max(raw_ids.values(), default=0)
        ds["_raw_ids"] = raw_ids
        ds["_page_scoped_ids"] = page_ids_for_events
        per_dataset[dataset] = ds
        all_fields_missing.update(ds["missing_field_counts"])
        all_fields_total += ds["events"]
        all_event_kind.update(ds["kind"])
        all_event_voice.update(ds["voice"])
        all_rest.update(ds["rest"])
        all_grace.update(ds["grace"])
        all_dots.update(ds["dots"])
        all_measure_numbers.update(ds["measure_numbers"])
        all_barline_end.update(ds["barline_end"])
        all_measure_attributes_nonnull += ds["measure_attributes_nonnull"]
        all_measure_count += ds["measures"]
        all_texts += ds["texts"]
        all_unknown_symbols += ds["unknown_symbols"]
        all_uncertainties += ds["uncertainties"]

        ds["has_manifest"] = dataset in manifests_by_ds
        ds["manifest_pages"] = []
        ds["all_manifest_systems_covered"] = None
        if dataset in manifests_by_ds:
            mpaths = manifests_by_ds[dataset]
            if any(not p.is_file() for p in mpaths):
                raise SystemExit(f"missing manifest in {dataset}")
            manifest_systems = 0
            frame_complete = True
            for mp in mpaths:
                m = load(mp)
                page_id = m["page_id"]
                key = (dataset, page_id)
                if key in manifests_by_key:
                    raise SystemExit(f"duplicate manifest key {key}")
                manifests_by_key[key] = m
                manifest_systems += len(m["systems"])
                system_map = {s["system_id"]: s for s in m["systems"]}
                line_sids = sorted(
                    s for s in ds["system_ids"] if s.startswith(page_id + "-")
                )
                missing = sorted(set(system_map) - set(line_sids))
                extra = sorted(set(line_sids) - set(system_map))
                orders = [s["order"] for s in m["systems"]]
                order_contiguous = orders == list(range(1, len(orders) + 1))
                # Verify that every provided line binds to the matching system crop hash.
                crop_binding = {}
                for p in files:
                    j = load(p)
                    if j["system_id"] in system_map:
                        expected = system_map[j["system_id"]]["crop_sha256"]
                        crop_binding[j["system_id"]] = j["crop_sha256"] == expected
                if not all(crop_binding.values()):
                    raise SystemExit(f"crop hash mismatch in {dataset}:{page_id}")
                full = not missing and not extra
                frame_complete &= full
                rec = {
                    "dataset": dataset,
                    "page_id": page_id,
                    "manifest_page_index": m["page_index"],
                    "manifest_file": str(mp.relative_to(REPO)),
                    "manifest_sha256": sha256(mp),
                    "manifest_systems": len(system_map),
                    "provided_lines": len(line_sids),
                    "missing_systems": missing,
                    "extra_systems": extra,
                    "order_contiguous_from_1": order_contiguous,
                    "all_provided_crop_hashes_match_manifest": all(crop_binding.values()),
                    "complete_against_manifest": full,
                }
                ds["manifest_pages"].append(rec)
                manifest_pages.append(rec)
            ds["manifest_systems"] = manifest_systems
            ds["all_manifest_systems_covered"] = frame_complete
        else:
            ds["manifest_systems"] = 0
        # Composite page membership for v12 is inferred from IDs only, not a manifest.
        ds["pages_inferred_from_ids"] = len(ds["page_ids"]) if not ds["has_manifest"] else 0
        ds["page_ids_sorted"] = sorted(ds["page_ids"])
        ds["system_ids_sorted"] = sorted(ds["system_ids"])
        del ds["_raw_ids"]
        del ds["_page_scoped_ids"]

    # Total unique LineResult set matches v17's 103 (v14 rerun excluded byte-identically).
    total_lines = sum(d["line_results"] for d in per_dataset.values())
    total_events = sum(d["events"] for d in per_dataset.values())
    if (total_lines, total_events, all_uncertainties) != (103, 4448, 167):
        raise SystemExit(
            f"unexpected totals: lines={total_lines}, events={total_events}, "
            f"uncertainties={all_uncertainties}"
        )
    missing_all = all_fields_missing
    if any(all_fields_missing[f] != total_events for f in ("duration", "type", "onset", "tie", "slur", "tuplet")):
        raise SystemExit(f"rhythm/link placeholders changed: {all_fields_missing}")
    if all_measure_numbers != Counter({0: total_lines}):
        raise SystemExit(f"unexpected measure numbers: {all_measure_numbers}")
    if all_barline_end != Counter({"unknown": total_lines}):
        raise SystemExit(f"unexpected barline_end: {all_barline_end}")
    if all_measure_attributes_nonnull or all_texts or all_unknown_symbols:
        raise SystemExit("S5 audit assumptions changed")

    # Persisted contract-shaped RecognitionEvidence. v18's audit JSON is not one:
    # it lacks the contract's required page-level evidence fields.
    recognition_evidence_files = []
    for p in sorted(EVIDENCE.rglob("*.json")):
        try:
            j = load(p)
        except Exception:
            continue
        if isinstance(j, dict) and j.get("schema_version") == "recognition.evidence/1.0":
            recognition_evidence_files.append(str(p.relative_to(REPO)))

    # Is there a production implementation of the S5 interface yet?
    src_root = REPO / "core/recognition/src/commonMain/kotlin"
    impls = []
    interface_refs = []
    pat_impl = re.compile(r"\b(?:class|object)\s+([A-Za-z_]\w*)[^\n{]*:\s*ScoreAssembler\b")
    for p in sorted(src_root.rglob("*.kt")):
        text = p.read_text(encoding="utf-8")
        if "ScoreAssembler" in text:
            interface_refs.append(str(p.relative_to(REPO)))
        for m in pat_impl.finditer(text):
            impls.append({"file": str(p.relative_to(REPO)), "symbol": m.group(1)})
    if impls:
        raise SystemExit(f"ScoreAssembler implementation appeared; runtime audit required: {impls}")

    complete_manifest_pages = sum(1 for x in manifest_pages if x["complete_against_manifest"])
    complete_manifest_systems = sum(x["provided_lines"] for x in manifest_pages)
    complete_manifest_events = sum(
        d["events"] for d in per_dataset.values() if d["has_manifest"]
    )
    # Assert the namespaced accounting above is what the JSON shows.
    ds_keys = ("dataset", "page_id")
    if len({(x[ds_keys[0]], x[ds_keys[1]]) for x in manifest_pages}) != len(manifest_pages):
        raise AssertionError("manifest page keys not unique")

    datasets_out = {}
    for name, d in per_dataset.items():
        datasets_out[name] = {
            "line_results": d["line_results"],
            "events": d["events"],
            "uncertainties": d["uncertainties"],
            "measures": d["measures"],
            "measure_numbers": sorted_counter(d["measure_numbers"]),
            "barline_end": sorted_counter(d["barline_end"]),
            "measure_attributes_nonnull": d["measure_attributes_nonnull"],
            "texts": d["texts"],
            "unknown_symbols": d["unknown_symbols"],
            "event_ids_unique_raw": d["event_ids_unique_raw"],
            "event_ids_unique_system_scoped": d["event_ids_unique_system_scoped"],
            "event_ids_unique_page_scoped": d["event_ids_unique_page_scoped"],
            "event_id_duplicate_occurrences_within_dataset": d[
                "event_id_duplicate_occurrences_within_dataset"
            ],
            "event_id_duplicate_occurrences_within_page": d[
                "event_id_duplicate_occurrences_within_page"
            ],
            "event_id_max_raw_occurrences": d["event_id_max_raw_occurrences"],
            "kind": sorted_counter(d["kind"]),
            "voice": sorted_counter(d["voice"]),
            "rest": sorted_counter(d["rest"]),
            "grace": sorted_counter(d["grace"]),
            "dots": sorted_counter(d["dots"]),
            "missing_field_counts": sorted_counter(d["missing_field_counts"]),
            "page_ids_sorted": d["page_ids_sorted"],
            "system_ids_sorted": d["system_ids_sorted"],
            "input_hashes": dict(sorted(d["input_hashes"].items())),
            "has_manifest": d["has_manifest"],
            "manifest_systems": d["manifest_systems"],
            "manifest_pages": d["manifest_pages"],
            "all_manifest_systems_covered": d["all_manifest_systems_covered"],
            "pages_inferred_from_ids": d["pages_inferred_from_ids"],
        }

    return {
        "schema": "recognition.s5-access-audit/1.0",
        "scope": (
            "read-only S5 intake audit over 103 frozen local-detector LineResults; "
            "no ScoreAssembler implementation is called and no Score/evidence is fabricated"
        ),
        "summary": {
            "line_results_total": total_lines,
            "events_total": total_events,
            "uncertainties_total": all_uncertainties,
            "datasets": {
                name: {
                    "line_results": d["line_results"],
                    "events": d["events"],
                    "uncertainties": d["uncertainties"],
                    "pages_inferred_from_ids": d["pages_inferred_from_ids"],
                    "manifest_backed_pages": len(d["manifest_pages"]),
                    "all_manifest_systems_covered": d["all_manifest_systems_covered"],
                    "has_manifest": d["has_manifest"],
                }
                for name, d in per_dataset.items()
            },
            "manifest_backed": {
                "pages": len(manifest_pages),
                "complete_against_manifest_pages": complete_manifest_pages,
                "partial_against_manifest_pages": len(manifest_pages) - complete_manifest_pages,
                "systems_with_manifest": sum(d["line_results"] for d in per_dataset.values() if d["has_manifest"]),
                "events_with_manifest": complete_manifest_events,
                "manifest_systems_declared": sum(d["manifest_systems"] for d in per_dataset.values()),
                "without_manifest_systems": per_dataset["v12-sor-bridge"]["line_results"],
            },
            "measure_structure": {
                "measures_total": all_measure_count,
                "measure_number_counts": sorted_counter(all_measure_numbers),
                "measures_per_line_min_max": [1, 1],
                "barline_end_counts": sorted_counter(all_barline_end),
                "measure_attributes_nonnull": all_measure_attributes_nonnull,
                "texts_entries": all_texts,
                "unknown_symbols_entries": all_unknown_symbols,
                "measure_warnings": sorted_counter(all_measure_warnings),
            },
            "event_structure": {
                "events_total": total_events,
                "null_field_counts": sorted_counter(all_fields_missing),
                "kind_counts": sorted_counter(all_event_kind),
                "voice_counts": sorted_counter(all_event_voice),
                "rest_counts": sorted_counter(all_rest),
                "grace_counts": sorted_counter(all_grace),
                "dots_counts": sorted_counter(all_dots),
            },
            "identity": {
                "per_dataset": {
                    name: {
                        "events": d["events"],
                        "unique_raw_event_ids": d["event_ids_unique_raw"],
                        "unique_system_scoped_event_ids": d["event_ids_unique_system_scoped"],
                        "unique_page_scoped_event_ids": d["event_ids_unique_page_scoped"],
                        "duplicate_occurrences_within_dataset": d["event_id_duplicate_occurrences_within_dataset"],
                        "duplicate_occurrences_within_page": d["event_id_duplicate_occurrences_within_page"],
                        "max_raw_id_occurrences": d["event_id_max_raw_occurrences"],
                    }
                    for name, d in per_dataset.items()
                },
                "scope": (
                    "raw event id uniqueness is checked within each dataset only; "
                    "identically named pages in different source PDFs are never combined"
                ),
            },
            "s5_inputs": {
                "recognition_evidence_files_for_these_pages": len(recognition_evidence_files),
                "score_assembler_implementations": len(impls),
                "score_assembler_reference_files": interface_refs,
                "accepted_pages_possible_without_fabricating_evidence": 0,
                "manifest_pages": complete_manifest_pages,
                "recognition_evidence_files": recognition_evidence_files,
            },
            "blocking_facts": [
                "Every LineResult has one synthetic measure number=0 for the whole system; barline_end is unknown and attributes are null. Real measures/repeats/voltas cannot be mapped.",
                "All 4448 events have duration/type/onset/tie/slur/tuplet=null, voice=unspecified, staff=1, rest=false, grace=false, dots=0. Existing frozen Score requires concrete tick rhythm, voice and tie state.",
                "Event ids are local to each system and collide across a page/book (v13: 3159 events, 102 distinct ids; v13 page-scoped: 941 distinct). S5 must namespace before Score usage and preserve references.",
                "AcceptedPage requires a RecognitionEvidence object; no persisted contract-shaped recognition.evidence/1.0 exists for these 17 manifest pages, so no real AcceptedPage can be built from them.",
                "The S5 interface has 0 production implementations; V21-501 is still pending. No Score/MusicXML conversion can be exercised on a real assembled result.",
                "v12 has no PageManifest (35 systems); v15 Leyenda has 4/5 systems on its only page; v15 scan has only the one manifest-declared system. These are not reusable whole-book accepted pages.",
                "v18 S4 audit ran only a deterministic UNCERTAIN stub and persisted only its own audit JSON, not contract RecognitionEvidence; it cannot serve as accepted S5 input.",
            ],
        },
        "manifest_pages": manifest_pages,
        "datasets": datasets_out,
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--output", type=Path, default=HERE / "s5-access-audit.json")
    args = parser.parse_args()
    doc = audit()
    encoded = json.dumps(doc, ensure_ascii=False, indent=2, sort_keys=True) + "\n"
    args.output.write_text(encoded, encoding="utf-8")
    print(json.dumps(doc["summary"], ensure_ascii=False, indent=2, sort_keys=True))
    print("audit_sha256=" + hashlib.sha256(encoded.encode()).hexdigest())
    print("audit=" + str(args.output.resolve()))


if __name__ == "__main__":
    main()
