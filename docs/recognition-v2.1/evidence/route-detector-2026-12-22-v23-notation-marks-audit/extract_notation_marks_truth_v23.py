#!/usr/bin/env python3
"""Extract independent PDF glyph/vector truth for rests, tuplets and arcs.

The six seen Sor slice pages expose these music-font marks:

* U+2030 PER MILLE SIGN, Type3 glyph /perthousand: one-hook eighth rest;
* U+2248 ALMOST EQUAL TO, Type3 glyph /approxequal: two-hook sixteenth rest;
* U+2211 N-ARY SUMMATION, Type3 glyph /summation: solid block rest;
* U+00A3 POUND SIGN, Type3 glyph /sterling: tuplet numeral 3;
* black filled three-cubic Bezier crescents: printed arc geometry.

The Type3 glyph names are misleading at Unicode level.  The bounded semantic
names above come from the actual outlines in the PDF CharProcs and from their
staff placement, not from detector classes.  A solid block rest is not given
whole-rest or measure-rest duration semantics here: these six pages contain
such blocks in measures that also contain pitched notes.

This is a read-only research truth.  It writes no LineResult/Score/XML/evidence
pack and does not read the local detector or its raw rows.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

import fitz

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
RHYTHM_TRUTH = (
    REPO
    / "docs/recognition-v2.1/evidence/"
    "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
)
EXPECTED_PDF_SHA256 = "e416dca7b0ebb0f4fa2fab84a9fd82d1178bf651c4a5c1ba95e4876b81788507"
SCHEMA = "guitar-score.recognition.v23.notation-marks-truth/1"

MARKS = {
    "‰": ("rest_eighth_one_hook", "perthousand"),
    "≈": ("rest_sixteenth_two_hooks", "approxequal"),
    "∑": ("rest_block_semantics_unclaimed", "summation"),
    "£": ("tuplet_numeral_3", "sterling"),
}


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def nearest_system(staves: list[dict], y: float) -> dict:
    return min(
        staves,
        key=lambda s: abs(
            y - (float(s["staff_top_pt"]) + float(s["staff_bottom_pt"])) / 2.0
        ),
    )


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--pdf", type=Path, required=True)
    ap.add_argument("--rhythm-truth", type=Path, default=RHYTHM_TRUTH)
    ap.add_argument("--out", type=Path, required=True)
    args = ap.parse_args()

    pdf_sha = sha(args.pdf)
    if pdf_sha != EXPECTED_PDF_SHA256:
        raise SystemExit(f"unexpected PDF SHA-256: {pdf_sha}")
    rhythm = json.loads(args.rhythm_truth.read_text())
    if rhythm.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 rhythm-truth schema")
    if rhythm.get("source_pdf_sha256") != pdf_sha:
        raise SystemExit("v22 rhythm truth belongs to a different PDF")

    staves_by_page: dict[int, list[dict]] = {}
    for s in rhythm["systems"]:
        staves_by_page.setdefault(int(s["page"]), []).append(s)
    for staves in staves_by_page.values():
        staves.sort(key=lambda s: int(s["system"]))

    out_systems: list[dict] = []
    all_marks: list[dict] = []
    all_arcs: list[dict] = []
    doc = fitz.open(args.pdf)
    for page_index, page in enumerate(doc, 1):
        page_no = page_index
        staves = staves_by_page[page_no]
        by_system: dict[int, dict] = {}
        for s in staves:
            row = {
                "page": page_no,
                "system": int(s["system"]),
                "staff_top_pt": float(s["staff_top_pt"]),
                "staff_bottom_pt": float(s["staff_bottom_pt"]),
                "marks": [],
                "crescent_arcs": [],
            }
            by_system[int(s["system"])] = row
            out_systems.append(row)

        for block in page.get_text("rawdict")["blocks"]:
            for line in block.get("lines", []):
                for span in line.get("spans", []):
                    font = str(span.get("font", ""))
                    if not (font.startswith("T") and not font.startswith("Times")):
                        continue
                    for ch in span["chars"]:
                        if ch["c"] not in MARKS:
                            continue
                        x, y = float(ch["origin"][0]), float(ch["origin"][1])
                        sys_row = nearest_system(staves, y)
                        mark_kind, glyph_name = MARKS[ch["c"]]
                        key = f"p{page_no - 1:03d}-s{int(sys_row['system']):02d}-{mark_kind}-{len(by_system[int(sys_row['system'])]['marks']) + 1:03d}"
                        mark = {
                            "mark_id": key,
                            "kind": mark_kind,
                            "glyph_name": glyph_name,
                            "font": font,
                            "char": ch["c"],
                            "x_pt": round(x, 3),
                            "y_pt": round(y, 3),
                        }
                        by_system[int(sys_row["system"])]["marks"].append(mark)
                        all_marks.append(mark)

        for drawing_index, drawing in enumerate(page.get_drawings()):
            rect = drawing["rect"]
            items = drawing["items"]
            if not (
                drawing["type"] == "fs"
                and drawing.get("fill") is not None
                and len(items) == 3
                and all(item[0] == "c" for item in items)
            ):
                continue
            mid_y = (float(rect.y0) + float(rect.y1)) / 2.0
            sys_row = nearest_system(staves, mid_y)
            sys_no = int(sys_row["system"])
            key = f"p{page_no - 1:03d}-s{sys_no:02d}-arc-{len(by_system[sys_no]['crescent_arcs']) + 1:03d}"
            start = items[0][1]
            end = items[-1][-1]
            arc = {
                "arc_id": key,
                "drawing_index": drawing_index,
                "bbox_pt": [
                    round(float(rect.x0), 3),
                    round(float(rect.y0), 3),
                    round(float(rect.x1), 3),
                    round(float(rect.y1), 3),
                ],
                "start_pt": [round(float(start.x), 3), round(float(start.y), 3)],
                "end_pt": [round(float(end.x), 3), round(float(end.y), 3)],
                "stroke_width_pt": drawing.get("width"),
                "fill_black": all(abs(float(v)) <= 1e-9 for v in drawing["fill"]),
            }
            by_system[sys_no]["crescent_arcs"].append(arc)
            all_arcs.append(arc)

    # Stable physical reading order: page, system, x, y, kind.
    for row in out_systems:
        row["marks"].sort(key=lambda m: (m["x_pt"], m["y_pt"], m["kind"]))
        row["crescent_arcs"].sort(key=lambda a: (a["bbox_pt"][0], a["bbox_pt"][1], a["arc_id"]))

    mark_counts: dict[str, int] = {}
    glyph_counts: dict[str, int] = {}
    for m in all_marks:
        mark_counts[m["kind"]] = mark_counts.get(m["kind"], 0) + 1
        glyph_counts[m["glyph_name"]] = glyph_counts.get(m["glyph_name"], 0) + 1

    result = {
        "schema": SCHEMA,
        "scope": (
            "Independent PDF music-font glyph and vector-curve geometry truth "
            "for the six already-seen Sor slice pages: rests, tuplet numeral-3 "
            "marks and filled crescent arcs. Not a Score, not voice/duration "
            "truth, and not a full rhythm or tie/slur semantic truth."
        ),
        "source_pdf_sha256": pdf_sha,
        "rhythm_truth_sha256": sha(args.rhythm_truth),
        "page_count": len(doc),
        "system_count": len(out_systems),
        "counts": {
            "marks": len(all_marks),
            "marks_by_kind": dict(sorted(mark_counts.items())),
            "marks_by_glyph_name": dict(sorted(glyph_counts.items())),
            "crescent_arcs": len(all_arcs),
        },
        "method": (
            "PyMuPDF rawdict Type3 music-font characters are classified by "
            "actual glyph outline/prog identity: perthousand=one-hook eighth "
            "rest, approxequal=two-hook sixteenth rest, summation=solid block "
            "rest, sterling=tuplet numeral 3. Black filled three-cubic-Bezier "
            "drawing objects are recorded as crescent-arc geometry only. "
            "Systems are assigned by nearest staff centre; no detector or raw "
            "candidate is read."
        ),
        "limits": [
            "Six already-seen Sor pages only; this is not a fresh blind test.",
            "No quarter-rest glyph occurs in this six-page music-font inventory.",
            "The block-rest glyph has no duration semantics assigned here; on these pages it coexists with pitched notes in the same measures.",
            "A tuplet numeral is a visible mark only; tuplet group extent, ratio and onset/duration are not established by the glyph alone.",
            "Crescent-arc outlines are geometry only. Tie vs slur and note attachment are intentionally not asserted.",
            "No stem, beam, dot, pitch, time-signature or full-measure rhythm truth is newly asserted here; v22 remains the source for those already extracted facts.",
        ],
        "systems": out_systems,
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
    print(
        f"systems={len(out_systems)} marks={len(all_marks)} "
        f"by_kind={dict(sorted(mark_counts.items()))} arcs={len(all_arcs)}"
    )


if __name__ == "__main__":
    main()
