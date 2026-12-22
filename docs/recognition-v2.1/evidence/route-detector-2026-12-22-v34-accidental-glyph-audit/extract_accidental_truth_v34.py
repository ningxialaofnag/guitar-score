#!/usr/bin/env python3
"""Extract independent PDF accidental-like glyphs and nearby vector inventories.

No raw detector row is read.  The six-page Sor PDF is read together with v22
staff bands and v30 key-signature truth (to separate system key-glyph groups
from note-area/inline accidentals).
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
import math
from pathlib import Path

import fitz

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
V22_TRUTH = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
V30_TRUTH = EV / "route-detector-2026-12-22-v30-clef-keysig-audit/sor-clef-keysig-truth-v30.json"
SCHEMA = "guitar-score.recognition.v34.accidental-glyph-truth/1"
MUSIC_FONTS = {"T4", "T5", "T6"}
ACC_CHARS = {
    "#": ("sharp", "numbersign"),
    "n": ("natural", "n"),
    "å": ("flat", "aring"),
    "¿": ("double_sharp_x", "questiondown"),
}
DIGIT_CHARS = set("0123456789")


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r4(x: float) -> float:
    return round(float(x), 4)


def r4box(box) -> list[float]:
    return [r4(v) for v in box]


def nearest_system(systems: list[dict], y: float) -> dict:
    def distance(s: dict) -> float:
        if s["staff_top_pt"] <= y <= s["staff_bottom_pt"]:
            return 0.0
        return min(abs(y - s["staff_top_pt"]), abs(y - s["staff_bottom_pt"]))
    ordered = sorted(systems, key=distance)
    if len(ordered) > 1 and abs(distance(ordered[0]) - distance(ordered[1])) < 1e-9:
        raise SystemExit(f"system attribution tie at y={y}: {ordered[0]} / {ordered[1]}")
    return ordered[0]


def music_chars(page, page_no: int) -> list[dict]:
    out = []
    for block in page.get_text("rawdict")["blocks"]:
        for line in block.get("lines", []):
            for span in line.get("spans", []):
                font = str(span.get("font", ""))
                if font not in MUSIC_FONTS:
                    continue
                for ch in span["chars"]:
                    out.append({
                        "char": str(ch["c"]), "font": font,
                        "origin_pt": [r4(ch["origin"][0]), r4(ch["origin"][1])],
                        "bbox_pt": r4box(ch["bbox"]),
                    })
    return out


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--pdf", type=Path, default=Path("/tmp/v12-sor-final-src.pdf"))
    ap.add_argument("--v22-truth", type=Path, default=V22_TRUTH)
    ap.add_argument("--v30-truth", type=Path, default=V30_TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "sor-accidental-glyph-truth-v34.json")
    args = ap.parse_args()
    v22 = json.loads(args.v22_truth.read_text())
    v30 = json.loads(args.v30_truth.read_text())
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 truth schema")
    if v30.get("schema") != "guitar-score.recognition.v30.clef-key-truth/1":
        raise SystemExit("wrong v30 truth schema")
    pdf = fitz.open(args.pdf)
    if len(pdf) != 6:
        raise SystemExit("expected six-page Sor PDF")
    systems_by_page = collections.defaultdict(list)
    for s in v22["systems"]:
        systems_by_page[int(s["page"])].append({
            "system": int(s["system"]),
            "staff_top_pt": float(s["staff_top_pt"]),
            "staff_bottom_pt": float(s["staff_bottom_pt"]),
        })
    # v30 key-signature glyph origins are removed from the inline set.
    key_context = {}
    for s in v30["systems"]:
        for g in s["key_signatures"]:
            for glyph in g["glyphs"]:
                k = (int(s["page"]), int(s["system"]), glyph["font"],
                     r4(glyph["origin_pt"][0]), r4(glyph["origin_pt"][1]))
                key_context[k] = g["key_signature_group_id"]

    accidental_glyphs = []
    numeral_glyphs = []
    short_obliques = []
    curved_arcs = []
    for pi, page in enumerate(pdf):
        page_no = pi + 1
        chars = music_chars(page, page_no)
        for ch in chars:
            sys = nearest_system(systems_by_page[page_no], ch["origin_pt"][1])
            base = {
                "page": page_no, "system": int(sys["system"]),
                "glyph_char": ch["char"], "font": ch["font"],
                "origin_pt": ch["origin_pt"], "font_bbox_pt": ch["bbox_pt"],
            }
            if ch["char"] in ACC_CHARS:
                kind, glyph_name = ACC_CHARS[ch["char"]]
                k = (page_no, int(sys["system"]), ch["font"],
                     r4(ch["origin_pt"][0]), r4(ch["origin_pt"][1]))
                group_id = key_context.get(k)
                if group_id is not None:
                    context = "key_signature_group_glyph"
                else:
                    context = "inline_note_area_glyph"
                accidental_glyphs.append({
                    **base, "glyph_kind": kind, "glyph_name": glyph_name,
                    "context": context, "key_signature_group_id": group_id,
                })
            elif ch["char"] in DIGIT_CHARS:
                numeral_glyphs.append({**base, "glyph_kind": "numeral_digit"})
        for di, drawing in enumerate(page.get_drawings()):
            items = drawing.get("items", [])
            rect = drawing["rect"]
            if drawing.get("type") == "fs" and len(items) == 3 and all(it[0] == "c" for it in items):
                mid_y = (float(rect.y0) + float(rect.y1)) / 2.0
                sys = nearest_system(systems_by_page[page_no], mid_y)
                curved_arcs.append({
                    "page": page_no, "system": int(sys["system"]),
                    "drawing_index": di, "bbox_pt": r4box(rect),
                    "stroke_width_pt": r4(drawing.get("width") or 0.0),
                    "item_count": len(items), "item_types": [it[0] for it in items],
                })
            if drawing.get("type") != "s" or abs(float(drawing.get("width") or 0.0) - 0.5) > 1e-6:
                continue
            if str(drawing.get("dashes") or "").strip() not in ("", "[] 0"):
                continue
            for ii, item in enumerate(items):
                if item[0] != "l":
                    continue
                a, b = item[1], item[2]
                dx = abs(float(a.x - b.x))
                dy = abs(float(a.y - b.y))
                length = math.hypot(dx, dy)
                if dx <= 0 or not (3.0 <= length <= 15.0):
                    continue
                slope = dy / dx
                if not (0.02 <= slope <= 0.6):
                    continue
                mid_y = (float(a.y) + float(b.y)) / 2.0
                sys = nearest_system(systems_by_page[page_no], mid_y)
                short_obliques.append({
                    "page": page_no, "system": int(sys["system"]),
                    "drawing_index": di, "item_index": ii,
                    "endpoints_pt": [[r4(a.x), r4(a.y)], [r4(b.x), r4(b.y)]],
                    "bbox_pt": [r4(min(a.x, b.x)), r4(min(a.y, b.y)),
                                r4(max(a.x, b.x)), r4(max(a.y, b.y))],
                    "length_pt": r4(length), "absolute_slope": r4(slope),
                    "stroke_width_pt": 0.5,
                })

    accidental_glyphs.sort(key=lambda x: (x["page"], x["system"], x["context"], x["origin_pt"][1], x["origin_pt"][0]))
    numeral_glyphs.sort(key=lambda x: (x["page"], x["system"], x["origin_pt"][1], x["origin_pt"][0]))
    short_obliques.sort(key=lambda x: (x["page"], x["system"], x["bbox_pt"][1], x["bbox_pt"][0], x["drawing_index"], x["item_index"]))
    curved_arcs.sort(key=lambda x: (x["page"], x["system"], x["bbox_pt"][1], x["bbox_pt"][0], x["drawing_index"]))
    cnt = collections.Counter()
    for x in accidental_glyphs:
        k = (x["page"], x["system"], x["context"], x["glyph_kind"])
        cnt[k] += 1
        x["accidental_glyph_id"] = (
            f"p{x['page']:03d}-s{x['system']:02d}-"
            f"{'key' if x['context'].startswith('key') else 'inline'}-{x['glyph_kind']}-{cnt[k]:02d}"
        )
    nc = collections.Counter()
    for x in numeral_glyphs:
        k = (x["page"], x["system"]); nc[k] += 1
        x["numeral_glyph_id"] = f"p{x['page']:03d}-s{x['system']:02d}-numeral-{nc[k]:03d}"
    sc = collections.Counter()
    for x in short_obliques:
        k = (x["page"], x["system"]); sc[k] += 1
        x["short_oblique_id"] = f"p{x['page']:03d}-s{x['system']:02d}-short-oblique-{sc[k]:02d}"
    ac = collections.Counter()
    for x in curved_arcs:
        k = (x["page"], x["system"]); ac[k] += 1
        x["curved_arc_id"] = f"p{x['page']:03d}-s{x['system']:02d}-curved-arc-{ac[k]:02d}"

    inline = [x for x in accidental_glyphs if x["context"] == "inline_note_area_glyph"]
    key = [x for x in accidental_glyphs if x["context"] == "key_signature_group_glyph"]
    inline_kind = collections.Counter(x["glyph_kind"] for x in inline)
    key_kind = collections.Counter(x["glyph_kind"] for x in key)
    counts = {
        "systems": len(v22["systems"]),
        "accidental_like_music_font_glyphs_total": len(accidental_glyphs),
        "accidental_like_glyphs_by_kind": dict(sorted(collections.Counter(
            x["glyph_kind"] for x in accidental_glyphs).items())),
        "key_signature_group_glyphs_total": len(key),
        "key_signature_glyphs_by_kind": dict(sorted(key_kind.items())),
        "inline_note_area_glyphs_total": len(inline),
        "inline_glyphs_by_kind": dict(sorted(inline_kind.items())),
        "music_font_numeral_glyphs_total": len(numeral_glyphs),
        "short_oblique_straight_segments": len(short_obliques),
        "filled_stroked_three_cubic_curved_arcs": len(curved_arcs),
    }
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only independent PDF Type3 accidental-like glyph/vector extraction "
            "for the six already-seen Sor pages, separating v30 key-signature group "
            "glyphs from inline note-area glyphs. Not pitch/Score/product accuracy."
        ),
        "inputs": {
            "pdf": str(args.pdf), "pdf_sha256": sha(args.pdf),
            "v22_truth": str(args.v22_truth.resolve()), "v22_truth_sha256": sha(args.v22_truth),
            "v30_truth": str(args.v30_truth.resolve()), "v30_truth_sha256": sha(args.v30_truth),
        },
        "method": {
            "glyph_identity": (
                "Type3 music-font chars: '#' /numbersign=sharp, 'å' /aring=flat-shaped glyph, "
                "'n' /n=natural, '¿' /questiondown=x-shaped double-sharp glyph. "
                "Names and appearance are geometry/typography; no pitch alteration is solved."
            ),
            "key_separation": (
                "Any glyph origin matching a v30 key_signatures[].glyphs entry of same "
                "page/system/font is context=key_signature_group_glyph; others inline_note_area_glyph."
            ),
            "numeral_inventory": "All Type3 music-font chars '0'..'9' with origin retained; not semantic fingering truth.",
            "short_oblique_inventory": "Non-dashed 0.5-pt stroke line item, length3..15pt, dx>0, |dy/dx| .02...6.",
            "curved_arc_inventory": "Type 'fs' black fill+0.5pt stroke path with exactly three cubic items; geometry only, no tie/slur semantic.",
            "system_attribution": "Nearest v22 staff band on same page; ties rejected.",
        },
        "counts": counts,
        "accidental_like_glyphs": accidental_glyphs,
        "numeral_glyphs": numeral_glyphs,
        "short_oblique_segments": short_obliques,
        "curved_arc_paths": curved_arcs,
        "limits": [
            "Six already-seen Sor pages only; no blind/full-book/product accuracy claim.",
            "PDF extraction does not read raw rows; v22 staff bands and v30 key-signature groups only partition glyphs.",
            "Glyph identity/context is typography and geometry, not a resolved pitch/alteration, duration, voice or Score.",
            "Numeral and curved-arc inventories are typographic/geometric, not a claim of all fingering/slur/tie semantics.",
            "No LineResult, Score, MusicXML, AcceptedPage, evidence pack, threshold, bridge, contract or product code is written.",
        ],
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"out": str(args.out), "counts": counts}, ensure_ascii=False))


if __name__ == "__main__":
    main()
