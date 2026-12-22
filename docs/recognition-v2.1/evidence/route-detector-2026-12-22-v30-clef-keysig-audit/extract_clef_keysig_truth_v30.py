#!/usr/bin/env python3
"""Extract independent PDF clef and key-signature glyph groups for v30.

Reads the six-page Sor PDF only, plus committed v22 staff bands and v21
barline truth.  No raw detector rows are read.  It writes a JSON truth file
for a downstream standard-library audit.
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
from pathlib import Path

import fitz

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
V22_TRUTH = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
V21_TRUTH = EV / "route-detector-2026-12-22-v21-measure-boundary-audit/sor-measure-truth.json"
SCHEMA = "guitar-score.recognition.v30.clef-key-truth/1"
KEY_OFFSETS = [0.0, 7.5, -2.5, 5.0]
KEY_STEP = 7.19


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r4(x: float) -> float:
    return round(float(x), 4)


def all_music_chars(page) -> list[dict]:
    out = []
    for block in page.get_text("rawdict")["blocks"]:
        for line in block.get("lines", []):
            for span in line.get("spans", []):
                font = str(span.get("font", ""))
                if not font.startswith("T") or font.startswith("Times"):
                    continue
                for ch in span["chars"]:
                    out.append({
                        "char": str(ch["c"]),
                        "font": font,
                        "font_size": float(span["size"]),
                        "origin_pt": [r4(ch["origin"][0]), r4(ch["origin"][1])],
                        "bbox_pt": [r4(v) for v in ch["bbox"]],
                    })
    return out


def union_bbox(chars: list[dict]) -> list[float]:
    return [
        min(c["bbox_pt"][0] for c in chars),
        min(c["bbox_pt"][1] for c in chars),
        max(c["bbox_pt"][2] for c in chars),
        max(c["bbox_pt"][3] for c in chars),
    ]


def chain_from(start: dict, chars: list[dict], staff_top: float) -> list[dict]:
    """Follow the known sharp-key y slots with 7.19 pt x spacing."""
    seq = [start]
    used = {id(start)}
    for slot in range(1, len(KEY_OFFSETS)):
        target_x = start["origin_pt"][0] + KEY_STEP * slot
        target_y = staff_top + KEY_OFFSETS[slot]
        candidates = [
            c for c in chars
            if id(c) not in used
            and c["char"] in ("#", "n")
            and abs(c["origin_pt"][0] - target_x) <= 0.35
            and abs(c["origin_pt"][1] - target_y) <= 0.35
        ]
        if not candidates:
            break
        c = min(candidates, key=lambda x: (
            abs(x["origin_pt"][0] - target_x) + abs(x["origin_pt"][1] - target_y)
        ))
        used.add(id(c))
        seq.append(c)
    return seq


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--pdf", type=Path, default=Path("/tmp/v12-sor-final-src.pdf"))
    ap.add_argument("--v22-truth", type=Path, default=V22_TRUTH)
    ap.add_argument("--v21-truth", type=Path, default=V21_TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "sor-clef-keysig-truth-v30.json")
    args = ap.parse_args()

    v22 = json.loads(args.v22_truth.read_text())
    v21 = json.loads(args.v21_truth.read_text())
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 truth schema")
    doc = fitz.open(args.pdf)
    if len(doc) != 6:
        raise SystemExit("expected six-page Sor PDF")

    v21_by = {
        (int(p["page"]), int(s["system"])): s
        for p in v21["pages"] for s in p["systems"]
    }
    v22_by = {
        (int(s["page"]), int(s["system"])): s
        for s in v22["systems"]
    }
    if set(v21_by) != set(v22_by):
        raise SystemExit("v21/v22 system sets differ")
    chars_by_page = {i + 1: all_music_chars(doc[i]) for i in range(6)}
    systems_out = []
    totals = collections.Counter()
    for key in sorted(v22_by):
        page_no, sysno = key
        s22 = v22_by[key]
        s21 = v21_by[key]
        top, bottom = float(s22["staff_top_pt"]), float(s22["staff_bottom_pt"])
        first_note_x = min(float(n["x_pt"]) for n in s22["noteheads"])
        band = [
            c for c in chars_by_page[page_no]
            if top - 25.0 <= c["origin_pt"][1] <= bottom + 25.0
        ]
        # Independent clef glyph: the Type3 '&' at the system header.
        clefs = [
            c for c in band
            if c["char"] == "&"
            and c["origin_pt"][0] >= 40.0
            and c["origin_pt"][0] < first_note_x
            and float(s21["barline_vertical_stroke_x_pt"][0]) > c["origin_pt"][0]
            and top - 10.0 <= c["origin_pt"][1] <= bottom + 10.0
        ]
        if len(clefs) != 1:
            raise SystemExit(f"expected one clef, got {len(clefs)} at {key}")
        clef = clefs[0]
        clef_out = {
            "clef_id": f"p{page_no:03d}-s{sysno:02d}-clef-01",
            "glyph_char": clef["char"],
            "font": clef["font"],
            "font_size": clef["font_size"],
            "origin_pt": clef["origin_pt"],
            "bbox_pt": clef["bbox_pt"],
            "role_reading": "treble (G2) clef glyph at system header",
        }

        # Key signature groups: start from key-slot first sharp y==staff_top.
        key_chars = [
            c for c in band
            if c["char"] in ("#", "n")
            and abs(c["origin_pt"][1] - top) <= 0.35
        ]
        header_candidates = [
            c for c in key_chars
            if clef["bbox_pt"][2] + 2.0 < c["origin_pt"][0] < first_note_x - 2.0
        ]
        bar_xs = sorted(float(x) for x in s21["barline_vertical_stroke_x_pt"])
        last_bar_x = bar_xs[-1]
        trailing_candidates = [
            c for c in key_chars if c["origin_pt"][0] > last_bar_x + 4.0
        ]
        groups = []
        if header_candidates:
            start = min(header_candidates, key=lambda c: c["origin_pt"][0])
            seq = chain_from(start, band, top)
            groups.append((start["origin_pt"][0], "header_after_clef", seq))
        if trailing_candidates:
            start = min(trailing_candidates, key=lambda c: c["origin_pt"][0])
            seq = chain_from(start, band, top)
            groups.append((start["origin_pt"][0], "trailing_after_last_barline", seq))

        # Check for any key-like chain starting close after an interior barline;
        # a key signature at a measure start would start near staff_top.
        for bx in bar_xs:
            cs = [
                c for c in key_chars
                if bx + 2.0 < c["origin_pt"][0] <= last_bar_x - 0.01
            ]
            if not cs:
                continue
            # Only starts just after the barline (within 20 pt) count as
            # possible key-signature slots; ordinary note accidentals can also
            # start near staff_top, so report such candidates for the audit.
            near = [c for c in cs if c["origin_pt"][0] <= bx + 20.0]
            if near:
                st = min(near, key=lambda c: c["origin_pt"][0])
                seq = chain_from(st, band, top)
                if len(seq) >= 2:
                    groups.append((st["origin_pt"][0], "after_interior_barline_candidate", seq))
        groups.sort(key=lambda x: x[0])
        next_header_active = None
        next_key = (page_no, sysno + 1)
        if next_key in v22_by:
            n22 = v22_by[next_key]
            ntop = float(n22["staff_top_pt"])
            nfirst = min(float(n["x_pt"]) for n in n22["noteheads"])
            nband = [
                c for c in chars_by_page[page_no]
                if ntop - 25.0 <= c["origin_pt"][1] <= float(n22["staff_bottom_pt"]) + 25.0
            ]
            nc = [
                c for c in nband
                if c["char"] == "&"
                and float(v21_by[next_key]["barline_vertical_stroke_x_pt"][0]) > c["origin_pt"][0]
                and c["origin_pt"][0] < nfirst
                and ntop - 10.0 <= c["origin_pt"][1] <= float(n22["staff_bottom_pt"]) + 10.0
            ]
            if len(nc) == 1:
                hs = [
                    c for c in nband
                    if c["char"] == "#" and abs(c["origin_pt"][1] - ntop) <= 0.35
                    and nc[0]["bbox_pt"][2] + 2.0 < c["origin_pt"][0] < nfirst
                ]
                if hs:
                    next_header_active = len(chain_from(min(hs, key=lambda c: c["origin_pt"][0]), nband, ntop))

        key_out = []
        for gi, (x0, placement, seq) in enumerate(groups, 1):
            glyphs = []
            for ch in seq:
                glyphs.append({
                    "glyph_char": ch["char"],
                    "font": ch["font"],
                    "font_size": ch["font_size"],
                    "origin_pt": ch["origin_pt"],
                    "bbox_pt": ch["bbox_pt"],
                })
            seqchars = "".join(g["glyph_char"] for g in glyphs)
            active = sum(1 for g in glyphs if g["glyph_char"] == "#")
            item = {
                "key_signature_group_id": f"p{page_no:03d}-s{sysno:02d}-keysig-{gi:02d}",
                "placement": placement,
                "glyph_sequence": seqchars,
                "glyphs": glyphs,
                "active_sharp_count": active,
                "bbox_pt": union_bbox(seq),
                "next_system_header_active_sharp_count": next_header_active if placement == "trailing_after_last_barline" else None,
                "trailing_matches_next_header": (
                    active == next_header_active if placement == "trailing_after_last_barline" else None
                ),
                "notes_after_group_x": sum(
                    1 for n in s22["noteheads"] if float(n["x_pt"]) > x0
                ),
            }
            key_out.append(item)
            totals[f"keysig_{placement}"] += 1
            totals[f"keysig_active_{active}"] += 1
            totals["key_glyph_sharps"] += seqchars.count("#")
            totals["key_glyph_natural_like_n"] += seqchars.count("n")
        totals["systems"] += 1
        totals["clefs"] += 1
        totals["key_groups"] += len(key_out)
        systems_out.append({
            "page": page_no,
            "system": sysno,
            "staff_top_pt": top,
            "staff_bottom_pt": bottom,
            "first_note_x_pt": first_note_x,
            "clef": clef_out,
            "key_signatures": key_out,
        })

    if totals["systems"] != 35 or totals["clefs"] != 35:
        raise SystemExit(f"unexpected system/clef counts: {totals}")
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only independent PDF Type3 glyph extraction for system-header "
            "clefs and key-signature groups on the six already-seen Sor pages; "
            "not a key/mode/tick or product accuracy truth."
        ),
        "inputs": {
            "pdf": str(args.pdf),
            "pdf_sha256": sha(args.pdf),
            "v22_truth": str(args.v22_truth),
            "v22_truth_sha256": sha(args.v22_truth),
            "v21_truth": str(args.v21_truth),
            "v21_truth_sha256": sha(args.v21_truth),
        },
        "method": {
            "clef": "Type3 music-font '&' glyph in the header before first note; one per system.",
            "key_signature": (
                "Type3 music-font '#' (sharp) and 'n' glyphs at the observed "
                "sharp-key vertical slots [0,7.5,-2.5,5] pt relative staff top, "
                "with 7.19 pt x spacing. Header group starts after clef and "
                "before first note; trailing group starts after the last v21 "
                "vector barline. active_sharp_count counts '#' glyphs only; 'n' "
                "is retained as its printed glyph char and not counted as a sharp."
            ),
        },
        "counts": dict(sorted(totals.items())),
        "systems": systems_out,
        "limits": [
            "Six already-seen Sor pages only; no blind/full-book/product accuracy claim.",
            "PDF glyph extraction is independent of raw detector rows; it uses v22 staff bands and v21 barline geometry only for attribution.",
            "n is a printed key-slot glyph distinct from #; this evidence does not assign a key name/mode or a musical meter/tick.",
            "This is glyph evidence only; not a LineResult, Score, MusicXML, AcceptedPage or recognition evidence pack.",
        ],
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps({"out": str(args.out), "counts": result["counts"]}, ensure_ascii=False))


if __name__ == "__main__":
    main()
