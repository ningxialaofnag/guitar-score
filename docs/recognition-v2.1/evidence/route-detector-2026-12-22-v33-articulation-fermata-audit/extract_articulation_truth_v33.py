#!/usr/bin/env python3
"""Extract independent PDF glyph/vector truth for raw articulation/fermata classes.

Reads only the six-page Sor PDF and committed v22 system staff bands. It never
reads a raw detector row. Output is geometry/glyph evidence, not a LineResult.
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
SCHEMA = "guitar-score.recognition.v33.articulation-vector-truth/1"
MUSIC_FONTS = {"T4", "T5", "T6"}


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r4(x: float) -> float:
    return round(float(x), 4)


def r4box(box) -> list[float]:
    return [r4(v) for v in box]


def nearest_system(systems: list[dict], y: float) -> dict:
    """Assign an annotation anywhere around a staff to its nearest staff band."""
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
                        "char": str(ch["c"]),
                        "font": font,
                        "origin_pt": [r4(ch["origin"][0]), r4(ch["origin"][1])],
                        "bbox_pt": r4box(ch["bbox"]),
                    })
    return out


def circle_parts(drawing) -> list[dict]:
    """Return runs of exactly two cubic items that form a closed loop."""
    if drawing.get("type") != "s" or abs(float(drawing.get("width") or 0.0) - 0.5) > 1e-6:
        return []
    dashes = str(drawing.get("dashes") or "").strip()
    if dashes not in ("", "[] 0"):
        return []
    items = drawing.get("items", [])
    out = []
    i = 0
    while i < len(items):
        j = i
        while j < len(items) and items[j][0] == "c":
            j += 1
        if j - i == 2:
            parts = items[i:j]
            start = parts[0][1]
            end = parts[-1][-1]
            if math.hypot(start.x - end.x, start.y - end.y) <= 0.05:
                pts = []
                for it in parts:
                    pts.extend(
                        (float(p.x), float(p.y))
                        for p in (it[1], it[2], it[3], it[4])
                    )
                xs = [p[0] for p in pts]
                ys = [p[1] for p in pts]
                out.append({
                    "item_indices": [i, j - 1],
                    "bbox_pt": [r4(min(xs)), r4(min(ys)), r4(max(xs)), r4(max(ys))],
                    "center_pt": [r4((min(xs) + max(xs)) / 2.0),
                                  r4((min(ys) + max(ys)) / 2.0)],
                    "items_pt": [
                        [[r4(it[1].x), r4(it[1].y)], [r4(it[2].x), r4(it[2].y)],
                         [r4(it[3].x), r4(it[3].y)], [r4(it[4].x), r4(it[4].y)]]
                        for it in parts
                    ],
                })
        i = max(j, i + 1)
    return out


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--pdf", type=Path, default=Path("/tmp/v12-sor-final-src.pdf"))
    ap.add_argument("--v22-truth", type=Path, default=V22_TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "sor-articulation-vector-truth-v33.json")
    args = ap.parse_args()
    v22 = json.loads(args.v22_truth.read_text())
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 truth schema")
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

    accents = []
    ones = []
    obliques = []
    circles = []
    for pi, page in enumerate(pdf):
        page_no = pi + 1
        chars = music_chars(page, page_no)
        for ch in chars:
            s = nearest_system(systems_by_page[page_no], ch["origin_pt"][1])
            rec = {
                "page": page_no,
                "system": int(s["system"]),
                "glyph_char": ch["char"],
                "font": ch["font"],
                "origin_pt": ch["origin_pt"],
                "glyph_font_bbox_pt": ch["bbox_pt"],
            }
            if ch["char"] == ">":
                accents.append(rec)
            elif ch["char"] == "1":
                ones.append(rec)
        for di, drawing in enumerate(page.get_drawings()):
            items = drawing.get("items", [])
            for ii, item in enumerate(items):
                if item[0] != "l":
                    continue
                if drawing.get("type") != "s" or abs(float(drawing.get("width") or 0.0) - 0.5) > 1e-6:
                    continue
                if str(drawing.get("dashes") or "").strip() not in ("", "[] 0"):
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
                s = nearest_system(systems_by_page[page_no], mid_y)
                obliques.append({
                    "page": page_no,
                    "system": int(s["system"]),
                    "drawing_index": di,
                    "item_index": ii,
                    "endpoints_pt": [[r4(a.x), r4(a.y)], [r4(b.x), r4(b.y)]],
                    "bbox_pt": [r4(min(a.x, b.x)), r4(min(a.y, b.y)),
                                r4(max(a.x, b.x)), r4(max(a.y, b.y))],
                    "stroke_width_pt": 0.5,
                    "length_pt": r4(length),
                    "absolute_slope": r4(slope),
                    "signed_angle_deg": r4(math.degrees(math.atan2(b.y - a.y, b.x - a.x))),
                })
            for cp in circle_parts(drawing):
                center = cp["center_pt"]
                cy = center[1]
                s = nearest_system(systems_by_page[page_no], cy)
                inside = [
                    ch for ch in chars
                    if ch["char"] in "0123456789"
                    and cp["bbox_pt"][0] <= ch["origin_pt"][0] <= cp["bbox_pt"][2]
                    and cp["bbox_pt"][1] <= ch["origin_pt"][1] <= cp["bbox_pt"][3]
                ]
                if len(inside) != 1:
                    raise SystemExit(
                        f"expected one contained digit in circle p{page_no} #{di}, got {len(inside)}"
                    )
                circles.append({
                    "page": page_no,
                    "system": int(s["system"]),
                    "drawing_index": di,
                    "item_indices": cp["item_indices"],
                    "bbox_pt": cp["bbox_pt"],
                    "center_pt": cp["center_pt"],
                    "stroke_width_pt": 0.5,
                    "contained_digit": inside[0],
                    "items_pt": cp["items_pt"],
                })

    accents.sort(key=lambda x: (x["page"], x["system"], x["origin_pt"][1], x["origin_pt"][0]))
    ones.sort(key=lambda x: (x["page"], x["system"], x["origin_pt"][1], x["origin_pt"][0]))
    obliques.sort(key=lambda x: (x["page"], x["system"], x["bbox_pt"][1], x["bbox_pt"][0], x["drawing_index"], x["item_index"]))
    circles.sort(key=lambda x: (x["page"], x["system"], x["bbox_pt"][1], x["bbox_pt"][0], x["drawing_index"]))
    ac = collections.Counter()
    oc = collections.Counter()
    cc = collections.Counter()
    for x in accents:
        k = (x["page"], x["system"]); ac[k] += 1
        x["accent_id"] = f"p{x['page']:03d}-s{x['system']:02d}-accent-{ac[k]:02d}"
    for x in ones:
        k = (x["page"], x["system"]); oc[k] += 1
        x["digit_one_id"] = f"p{x['page']:03d}-s{x['system']:02d}-digit-one-{oc[k]:02d}"
    for x in obliques:
        k = (x["page"], x["system"]); cc[k] += 1
        x["oblique_segment_id"] = f"p{x['page']:03d}-s{x['system']:02d}-short-oblique-{cc[k]:02d}"
    cc.clear()
    for x in circles:
        k = (x["page"], x["system"]); cc[k] += 1
        x["circle_digit_id"] = f"p{x['page']:03d}-s{x['system']:02d}-circle-digit-{cc[k]:02d}"
    counts = {
        "systems": len(v22["systems"]),
        "music_font_accent_greater_than_glyphs": len(accents),
        "music_font_digit_one_glyphs": len(ones),
        "short_oblique_straight_segments": len(obliques),
        "circle_digit_annotations": len(circles),
        "circle_digit_histogram": dict(sorted(collections.Counter(
            x["contained_digit"]["char"] for x in circles
        ).items())),
    }
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only independent PDF Type3 glyph/vector extraction on the six "
            "already-seen Sor pages for v33 articulation/fermata candidate audit; "
            "not a LineResult, score or semantics of every unrelated mark."
        ),
        "inputs": {
            "pdf": str(args.pdf), "pdf_sha256": sha(args.pdf),
            "v22_truth": str(args.v22_truth.resolve()), "v22_truth_sha256": sha(args.v22_truth),
        },
        "method": {
            "accent": "Every Type3 music-font character '>' (T4/T5/T6); glyph origin retained; no raw rows read.",
            "digit_one": "Every Type3 music-font character '1'; these are printed numeral-one glyphs; the file does not assign a left-hand/right-hand semantic to every occurrence.",
            "short_oblique_segment": (
                "Straight line item in a non-dashed 0.5-pt stroke-only vector path, length 3..15 pt, "
                "nonzero dx and absolute dy/dx in 0.02..0.6. Geometry only; no tenuto or other semantic assigned."
            ),
            "circle_digit": (
                "A non-dashed 0.5-pt stroke-only path with a closed run of two cubic Bezier items; "
                "bbox/center from its four control points; exactly one music-font digit origin inside. Geometry only."
            ),
            "system_attribution": "Nearest v22 staff band on same page; ties rejected.",
        },
        "counts": counts,
        "accent_glyphs": accents,
        "digit_one_glyphs": ones,
        "short_oblique_segments": obliques,
        "circle_digit_annotations": circles,
        "limits": [
            "Six already-seen Sor pages only; no blind/whole-book/product accuracy claim.",
            "PDF extraction does not read raw rows; v22 staff bands only attribute page/system.",
            "digit_one inventory is a typographic glyph inventory, not a claim that all 1s are a particular hand/finger semantics.",
            "Circle-digit annotation is geometric glyph evidence; whether every circle is a string number is not asserted by the file.",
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
