#!/usr/bin/env python3
"""Extract PDF-vector/glyph truth for the v22 rhythm-candidate audit.

This is an independent truth for a bounded subset of rhythm-adjacent marks:
filled notehead glyphs, augmentation-dot glyphs, vertical stem segments and
beam segments.  It does not use the local detector, its raw rows or its
labels.  It is not a full Score/MusicXML truth: rests, ties/slurs, tuplets,
voice identity and unflagged eighth-vs-quarter are not established here.

Run with an interpreter that has PyMuPDF:
  /tmp/r210-candidates/venv-oemer/bin/python extract_rhythm_truth_v22.py \
    --pdf /tmp/v12-sor-final-src.pdf \
    --out sor-rhythm-truth-v22.json
"""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
V12 = REPO / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v12"
sys.path.insert(0, str(V12))

import extract_sor_vector_truth_v12 as vector_truth  # noqa: E402
import fitz  # noqa: E402

SCHEMA = "guitar-score.recognition.v22.rhythm-truth/1"
EXPECTED_PDF_SHA256 = "e416dca7b0ebb0f4fa2fab84a9fd82d1178bf651c4a5c1ba95e4876b81788507"
RAW_PAGE_WIDTH_PX = 2380.0


def ash(x: float, y: float) -> tuple[float, float]:
    return round(float(x), 2), round(float(y), 2)


def nearest_staff(y: float, staves: list) -> int:
    return min(
        range(len(staves)),
        key=lambda i: abs(y - (staves[i][2][0] + staves[i][2][-1]) / 2.0),
    ) + 1


def is_black(fill) -> bool:
    return fill is not None and all(abs(float(v)) <= 1e-9 for v in fill)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--pdf", type=Path, required=True)
    ap.add_argument("--out", type=Path, required=True)
    args = ap.parse_args()

    pdf_bytes = args.pdf.read_bytes()
    pdf_sha = hashlib.sha256(pdf_bytes).hexdigest()
    if pdf_sha != EXPECTED_PDF_SHA256:
        raise SystemExit(f"unexpected PDF SHA-256: {pdf_sha}")

    doc = fitz.open(args.pdf)
    systems = []
    for page_index in range(len(doc)):
        page = doc[page_index]
        page_no = page_index + 1
        staves = vector_truth.find_staves(page)
        scale = RAW_PAGE_WIDTH_PX / float(page.rect.width)

        noteheads: set[tuple[int, float, float, str]] = set()
        dots: set[tuple[int, float, float]] = set()
        stems: set[tuple[int, float, float, float]] = set()
        beams: set[tuple[int, float, float, float, float, int]] = set()

        # Sibelius Type3 music glyphs.  œ is the filled/grace-notehead shape;
        # ä is the small grace-notehead shape.  Both are pitched noteheads in
        # the existing v12 vector truth.  Times text is excluded.
        for block in page.get_text("rawdict")["blocks"]:
            for line in block.get("lines", []):
                for span in line.get("spans", []):
                    font = str(span.get("font", ""))
                    if not font.startswith("T") or font.startswith("Times"):
                        continue
                    for ch in span["chars"]:
                        x, y = ash(ch["origin"][0], ch["origin"][1])
                        system = nearest_staff(y, staves)
                        if ch["c"] in "œä":
                            noteheads.add((system, x, y, ch["c"]))
                        elif ch["c"] == ".":
                            dots.add((system, x, y))

        for drawing in page.get_drawings():
            rect = drawing["rect"]
            width = float(drawing.get("width") or 0.0)
            # Stems can be individual vertical lines or line items bundled in
            # one multi-segment stroke.  Expand the items before assigning.
            if drawing["type"] == "s" and 0.4 <= width <= 0.7:
                for item in drawing["items"]:
                    if item[0] != "l":
                        continue
                    a, b = item[1], item[2]
                    y0, y1 = min(float(a.y), float(b.y)), max(float(a.y), float(b.y))
                    if abs(float(a.x) - float(b.x)) < 0.05 and 10.0 <= y1 - y0 <= 70.0:
                        system = nearest_staff((y0 + y1) / 2.0, staves)
                        stems.add((system, round(float(a.x), 3), round(y0, 3), round(y1, 3)))
            # Beams are black filled rectangles (1 line item) or polygons
            # (4 line items).  They are not staff lines or stroked slurs.
            if (
                drawing["type"] == "f"
                and is_black(drawing.get("fill"))
                and len(drawing["items"]) in (1, 4)
                and float(rect.width) >= 4.0
                and 1.5 <= float(rect.height) <= 15.0
            ):
                system = nearest_staff((float(rect.y0) + float(rect.y1)) / 2.0, staves)
                beams.add((
                    system,
                    round(float(rect.x0), 3),
                    round(float(rect.y0), 3),
                    round(float(rect.x1), 3),
                    round(float(rect.y1), 3),
                    len(drawing["items"]),
                ))

        for system in range(1, len(staves) + 1):
            ys = staves[system - 1][2]
            systems.append({
                "page": page_no,
                "system": system,
                "staff_top_pt": round(float(min(ys)), 3),
                "staff_bottom_pt": round(float(max(ys)), 3),
                "noteheads": [
                    {"glyph": glyph, "x_pt": x, "y_pt": y}
                    for s, x, y, glyph in sorted(
                        (z for z in noteheads if z[0] == system),
                        key=lambda z: (z[1], z[2], z[3]),
                    )
                ],
                "dots": [
                    {"x_pt": x, "y_pt": y}
                    for s, x, y in sorted(
                        (z for z in dots if z[0] == system), key=lambda z: (z[1], z[2])
                    )
                ],
                "stems": [
                    {"x_pt": x, "y0_pt": y0, "y1_pt": y1}
                    for s, x, y0, y1 in sorted(
                        (z for z in stems if z[0] == system), key=lambda z: (z[1], z[2], z[3])
                    )
                ],
                "beam_segments": [
                    {"x0_pt": x0, "y0_pt": y0, "x1_pt": x1, "y1_pt": y1, "item_count": n}
                    for s, x0, y0, x1, y1, n in sorted(
                        (z for z in beams if z[0] == system), key=lambda z: (z[1], z[2], z[3], z[4])
                    )
                ],
            })

    systems.sort(key=lambda s: (s["page"], s["system"]))
    by_glyph: dict[str, int] = {}
    for system in systems:
        for note in system["noteheads"]:
            by_glyph[note["glyph"]] = by_glyph.get(note["glyph"], 0) + 1

    result = {
        "schema": SCHEMA,
        "scope": (
            "Independent PDF glyph/vector truth for filled noteheads, dot glyphs, "
            "vertical stem segments and beam segments on the six seen Sor pages. "
            "Not a full score or complete rhythm/voice truth."
        ),
        "source_pdf_sha256": pdf_sha,
        "raw_page_width_px": RAW_PAGE_WIDTH_PX,
        "pdf_px_per_pt": 4.0,
        "page_count": len(doc),
        "system_count": len(systems),
        "counts": {
            "noteheads": sum(len(s["noteheads"]) for s in systems),
            "noteheads_by_glyph": dict(sorted(by_glyph.items())),
            "dots": sum(len(s["dots"]) for s in systems),
            "stems": sum(len(s["stems"]) for s in systems),
            "beam_segments": sum(len(s["beam_segments"]) for s in systems),
        },
        "method": (
            "PyMuPDF rawdict Type3 music glyphs (œ, ä, '.') and get_drawings: "
            "0.5-pt vertical stroke items 10–70 pt long are stems; black filled "
            "1-/4-item shapes at least 4 pt wide and 1.5–15 pt high are beam "
            "segments.  Systems are assigned by nearest staff centre in the "
            "original PDF; coordinates are PDF points.  No detector data is read."
        ),
        "limits": [
            "Only the six already-seen Sor slice pages are covered; this is not a fresh blind test.",
            "Coordinates and glyph extraction are independent of raw-adaptive detections, but use the same Sibelius PDF as the v12 pitch truth.",
            "Only filled notehead glyphs appear; no hollow-head glyph was found in these six pages.",
            "Stem direction and beam layer count are geometry observations, not asserted voice numbers.",
            "Dots are only attached in the audit; four PDF dot glyphs not attached to noteheads are left without rest-semantics claims.",
            "Rests, ties/slurs, tuplets and complete rhythm/voice truth are not extracted or claimed.",
        ],
        "systems": systems,
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
    print(
        f"pages={result['page_count']} systems={result['system_count']} "
        f"noteheads={result['counts']['noteheads']} dots={result['counts']['dots']} "
        f"stems={result['counts']['stems']} beam_segments={result['counts']['beam_segments']}"
    )


if __name__ == "__main__":
    main()
