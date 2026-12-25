#!/usr/bin/env python3
"""Read-only audit of the user's expanded D-053 five-line marking scope.

Inputs are the frozen R204 HTTP responses (63 systems) and the saved R204
MusicXML files (16 files).  This script does not import the producer, call a
model, or modify any product/truth/contract file.  It distinguishes what the
current output carries from a first-pass visual inventory of the 15 source
pages; the visual inventory is audited separately and is not a substitute for
a complete independent ground truth.
"""
from __future__ import annotations

import collections
import hashlib
import json
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path.cwd()
EVIDENCE = ROOT / "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23"
ARTIFACTS = EVIDENCE / "artifacts"
R204 = ARTIFACTS / "after-slice145/app-request-capture-r204"
GENERATED = ARTIFACTS / "after-slice145/generated-r204"
OUT_DIR = ARTIFACTS / "after-slice152"
INVENTORY = OUT_DIR / "source-marking-inventory-15p.json"
AUDIT_OUT = OUT_DIR / "audit-marking-scope.json"
SUMMARY_OUT = OUT_DIR / "marking-scope-baseline.json"

SOURCE_PDF = Path("/Users/kevin/Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf")
SOURCE_PDF_SHA256 = "36f29a89b7d1cbfb741156110353855701d40c02a328da0f703181042bf370b1"
EXPECTED_SYSTEMS = 63
EXPECTED_EVENTS = 3356
EXPECTED_SYSTEM_PAGE_LAYOUT = [4, 4, 4, 4, 4, 4, 4, 4, 4, 4, 5, 5, 4, 5, 4]


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def local_name(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def main() -> int:
    checks: list[dict] = []

    def check(name: str, ok: bool, detail: object) -> None:
        checks.append({"name": name, "ok": bool(ok), "detail": detail})

    check("source_pdf_sha256", SOURCE_PDF.is_file() and sha256(SOURCE_PDF) == SOURCE_PDF_SHA256,
          {"path": str(SOURCE_PDF), "sha256": SOURCE_PDF_SHA256})

    responses = sorted(R204.glob("*.response.raw.json"))
    check("r204_response_count_63", len(responses) == EXPECTED_SYSTEMS, len(responses))

    events = 0
    systems = []
    per_page: dict[str, dict] = {}
    obs: collections.Counter[str] = collections.Counter()
    bars: collections.Counter[str] = collections.Counter()
    uncertainties: collections.Counter[str] = collections.Counter()
    texts = 0
    unknown_symbols = 0
    nonnull = {k: 0 for k in ("finger_left", "finger_right", "tech")}
    tie_starts = 0
    slur_starts = 0
    dots = 0
    graces = 0
    tuplets: collections.Counter[str] = collections.Counter()
    types: collections.Counter[str] = collections.Counter()
    all_response_sha_ok = True
    source_identity_ok = True
    for p in responses:
        raw = json.loads(p.read_text())
        raw_line = raw.get("line_result_json")
        if isinstance(raw_line, str):
            ok = hashlib.sha256(raw_line.encode()).hexdigest() == raw.get("line_result_sha256")
            all_response_sha_ok = all_response_sha_ok and ok
            lr = json.loads(raw_line)
        else:
            lr = raw_line
        sid = lr["system_id"]
        systems.append(sid)
        source_identity_ok = source_identity_ok and raw.get("identity", {}).get("source_sha256") == (
            "eeee3227df3d4657a234dba3543f7ad65754048a7b59d73f3e79ad5fba263d67"
        )
        page = str(int(sid[1:4]) + 1)
        pg = per_page.setdefault(page, {
            "systems": 0, "events": 0, "dots": 0, "graces": 0, "tie_starts": 0,
            "slur_starts": 0, "tuplet_events": 0, "fields": [],
        })
        pg["systems"] += 1
        for o in lr.get("observations", []) or []:
            obs[str(o.get("kind"))] += 1
        for m in lr.get("measures", []) or []:
            bars[str(m.get("barline_end"))] += 1
            texts += len(m.get("texts", []) or [])
            unknown_symbols += len(m.get("unknown_symbols", []) or [])
            for e in m.get("events", []) or []:
                events += 1
                pg["events"] += 1
                types[str(e.get("type"))] += 1
                for k in nonnull:
                    if e.get(k) is not None:
                        nonnull[k] += 1
                if e.get("dots"):
                    dots += 1
                    pg["dots"] += 1
                if e.get("grace"):
                    graces += 1
                    pg["graces"] += 1
                t = e.get("tie") or {}
                s = e.get("slur") or {}
                if t.get("start"):
                    tie_starts += 1
                    pg["tie_starts"] += 1
                if s.get("start"):
                    slur_starts += 1
                    pg["slur_starts"] += 1
                if e.get("tuplet"):
                    tuplets[f"{e['tuplet'].get('actual')}:{e['tuplet'].get('normal')}"] += 1
                    pg["tuplet_events"] += 1
                if e.get("dynamics") is not None:
                    pg["fields"].append("event.dynamics")
        for u in lr.get("uncertainties", []) or []:
            uncertainties[str(u.get("kind"))] += 1

    check("event_count_3356", events == EXPECTED_EVENTS, events)
    check("unique_system_count_63", len(set(systems)) == EXPECTED_SYSTEMS and len(systems) == EXPECTED_SYSTEMS,
          {"count": len(systems), "unique": len(set(systems))})
    per_page_counts = [per_page.get(str(i), {}).get("systems", 0) for i in range(1, 16)]
    check("page_system_layout", per_page_counts == EXPECTED_SYSTEM_PAGE_LAYOUT, per_page_counts)
    check("response_line_result_sha256_all_valid", all_response_sha_ok, all_response_sha_ok)
    check("response_source_identity", source_identity_ok, source_identity_ok)

    # R204-generated MusicXML tags; only real parsed tags, including self-closing nodes.
    xml_tags: collections.Counter[str] = collections.Counter()
    xml_files = sorted(GENERATED.glob("*.musicxml"))
    check("r204_musicxml_16_files", len(xml_files) == 16, len(xml_files))
    for f in xml_files:
        root = ET.parse(f).getroot()
        for node in root.iter():
            xml_tags[local_name(node.tag)] += 1

    # Fields the user's expanded acceptance scope requires; zero means absent from the
    # current output, not that the source has none.
    required_fields = [
        "rehearsal", "direction", "words", "sound", "dynamics", "wedge",
        "technical", "fingering", "pluck", "arpeggiate", "ornaments",
        "fermata", "repeat", "segno", "coda",
    ]
    missing_score_tags = {k: xml_tags[k] for k in required_fields if xml_tags[k] == 0}
    check("all_scope_fields_absent_from_saved_score", len(missing_score_tags) == len(required_fields),
          missing_score_tags)
    check("line_result_texts_zero", texts == 0, texts)
    check("line_result_unknown_symbols_zero", unknown_symbols == 0, unknown_symbols)
    check("line_result_finger_and_tech_fields_zero", all(v == 0 for v in nonnull.values()), nonnull)
    check("line_result_only_12_accidental_observations",
          dict(obs) == {"accidental": 12}, dict(obs))

    # Cross-check first-pass visual inventory coverage, not its accuracy.
    inv = json.loads(INVENTORY.read_text())
    inv_pages = sorted(int(p) for p in inv["pages"])
    check("visual_inventory_covers_all_15_pages", inv_pages == list(range(1, 16)), inv_pages)
    check("visual_inventory_is_explicitly_first_pass", inv.get("independent_double_blind") is False and
          inv.get("is_full_ground_truth") is False,
          {"independent_double_blind": inv.get("independent_double_blind"),
           "is_full_ground_truth": inv.get("is_full_ground_truth")})

    baseline = {
        "schema": "d053.marking-scope-baseline/1.0",
        "scope": "R204 final capture: 63 systems / 15 pages; LineResult 1.1 and 16 saved MusicXML files",
        "source": {
            "pdf_path": str(SOURCE_PDF),
            "pdf_sha256": SOURCE_PDF_SHA256,
            "pdf_pages": 15,
            "source_sha256_on_responses": "eeee3227df3d4657a234dba3543f7ad65754048a7b59d73f3e79ad5fba263d67",
        },
        "line_result": {
            "systems": len(systems), "events": events, "texts": texts,
            "unknown_symbols": unknown_symbols, "observations": dict(obs),
            "barline_end": dict(bars), "uncertainties": dict(uncertainties),
            "nonnull_finger_left": nonnull["finger_left"],
            "nonnull_finger_right": nonnull["finger_right"],
            "nonnull_tech": nonnull["tech"],
            "tie_start_events": tie_starts, "slur_start_events": slur_starts,
            "dot_events": dots, "grace_events": graces,
            "tuplet_events": dict(tuplets), "types": dict(types),
            "per_page": per_page,
        },
        "saved_musicxml": {
            "files": len(xml_files),
            "tags": dict(xml_tags),
            "required_scope_tags": required_fields,
            "missing_scope_tags": missing_score_tags,
        },
        "note": "Zero/missing means absent from the frozen R204 output, not absent from the printed score. "
                "The existing 12-field event comparison is not the expanded marking acceptance.",
    }
    check("baseline_says_not_full_acceptance",
          "not the expanded marking acceptance" in baseline["note"], True)

    audit = {
        "schema": "d053.marking-scope-audit/1.0",
        "checks_total": len(checks),
        "checks_passed": sum(1 for c in checks if c["ok"]),
        "all_pass": all(c["ok"] for c in checks),
        "checks": checks,
    }
    OUT_DIR.mkdir(parents=True, exist_ok=True)
    AUDIT_OUT.write_text(json.dumps(audit, ensure_ascii=False, indent=2) + "\n")
    SUMMARY_OUT.write_text(json.dumps(baseline, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({"checks_passed": audit["checks_passed"], "checks_total": audit["checks_total"],
                      "all_pass": audit["all_pass"], "audit": str(AUDIT_OUT),
                      "baseline": str(SUMMARY_OUT)}, ensure_ascii=False))
    return 0 if audit["all_pass"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
