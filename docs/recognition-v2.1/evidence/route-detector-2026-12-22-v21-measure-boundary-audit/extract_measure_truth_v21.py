#!/usr/bin/env python3
"""Extract PDF-vector barline coordinates for the v12 Sor six-page slice.

This is an independent *measure-boundary coordinate* truth for the research
audit, not a MusicXML score and not rhythm/voice truth.  It reuses only the
v12 vector-truth helpers find_staves() and find_barlines(); it does not read
detector output.  The resulting JSON records PDF-point x positions so the
stdlib audit can compare raw detector boxes after the recorded 4x scale.

Run with an interpreter that has PyMuPDF:
  /tmp/r210-candidates/venv-oemer/bin/python extract_measure_truth_v21.py \
    --pdf /tmp/v12-sor-final-src.pdf --out sor-measure-truth.json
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


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--pdf", type=Path, required=True)
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--raw-page-width-px", type=float, default=2380.0)
    args = ap.parse_args()
    data = args.pdf.read_bytes()
    doc = fitz.open(args.pdf)
    pages = []
    for page_index in range(len(doc)):
        page = doc[page_index]
        staves = vector_truth.find_staves(page)
        scale = args.raw_page_width_px / float(page.rect.width)
        systems = []
        for number, staff in enumerate(staves, 1):
            bars = [float(x) for x in vector_truth.find_barlines(page, staff)]
            systems.append({
                "system": number,
                "staff_top_pt": round(float(staff[2][0]), 3),
                "staff_bottom_pt": round(float(staff[2][-1]), 3),
                "barline_vertical_stroke_x_pt": [round(x, 3) for x in bars],
            })
        pages.append({
            "page": page_index + 1,
            "pdf_width_pt": round(float(page.rect.width), 3),
            "pdf_height_pt": round(float(page.rect.height), 3),
            "raw_page_width_px": args.raw_page_width_px,
            "raw_px_per_pdf_pt": round(scale, 6),
            "systems": systems,
        })
    result = {
        "schema": "guitar-score.recognition.v21.measure-truth/1",
        "scope": (
            "Independent vector-stroke barline x coordinates only. "
            "Not a full score, not note-duration/voice truth."
        ),
        "source_pdf_sha256": hashlib.sha256(data).hexdigest(),
        "page_count": len(pages),
        "system_count": sum(len(p["systems"]) for p in pages),
        "method": (
            "v12 extract_sor_vector_truth_v12.find_staves/find_barlines on the "
            "original six-page sliced PDF; page raster in v12 prep is 2380 px wide; "
            "raw system image x = pdf x * raw_px_per_pdf_pt."
        ),
        "pages": pages,
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
    print(f"pages={len(pages)} systems={result['system_count']} "
          f"vector_barlines={sum(len(s['barline_vertical_stroke_x_pt']) for p in pages for s in p['systems'])}")


if __name__ == "__main__":
    main()
