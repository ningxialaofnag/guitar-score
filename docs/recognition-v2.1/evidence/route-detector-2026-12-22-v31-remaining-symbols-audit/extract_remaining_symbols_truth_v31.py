#!/usr/bin/env python3
"""Extract independent PDF geometry for remaining raw symbol classes (v31).

Only the six-page Sor PDF and committed v22 system staff bands are read.
No raw detector row is read here.  The output is read-only PDF geometry:
barre strokes, small tuplet brackets, volta brackets and printed ending
labels.  It is not a LineResult, Score or acceptance truth.
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
import re
from pathlib import Path

import fitz

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
V22_TRUTH = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
SCHEMA = "guitar-score.recognition.v31.remaining-symbol-truth/1"
MUSIC_FONTS = {"T4", "T5", "T6"}
ROMAN_RE = re.compile(r"[IVX]+")
ENDING_RE = re.compile(r"[12]\.")
OCTAVE_TEXT_RE = re.compile(r"(?i)(?<![A-Za-z0-9])(8va|8vb|8a|8b|ottava|loco)(?![A-Za-z0-9])")


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def r4(x: float) -> float:
    return round(float(x), 4)


def r4box(box) -> list[float]:
    return [r4(v) for v in box]


def text_spans(page, page_no: int) -> list[dict]:
    out = []
    for block in page.get_text("dict")["blocks"]:
        for line in block.get("lines", []):
            for span in line.get("spans", []):
                out.append({
                    "page": page_no,
                    "font": str(span["font"]),
                    "text": str(span["text"]),
                    "bbox_pt": r4box(span["bbox"]),
                    "origin_pt": [r4(span["origin"][0]), r4(span["origin"][1])],
                })
    return out


def music_chars(page, page_no: int) -> list[dict]:
    """Chars from the Type3 music fonts only, retaining char origin/bbox."""
    out = []
    for block in page.get_text("rawdict")["blocks"]:
        for line in block.get("lines", []):
            for span in line.get("spans", []):
                if str(span.get("font", "")) not in MUSIC_FONTS:
                    continue
                for ch in span["chars"]:
                    out.append({
                        "page": page_no,
                        "char": str(ch["c"]),
                        "font": str(span["font"]),
                        "origin_pt": [r4(ch["origin"][0]), r4(ch["origin"][1])],
                        "bbox_pt": r4box(ch["bbox"]),
                    })
    return out


def hline(item) -> tuple[float, float, float] | None:
    if item[0] != "l":
        return None
    a, b = item[1], item[2]
    if abs(a.y - b.y) > 0.01 or abs(a.x - b.x) <= 0.01:
        return None
    return min(a.x, b.x), max(a.x, b.x), a.y


def vline(item) -> tuple[float, float, float] | None:
    if item[0] != "l":
        return None
    a, b = item[1], item[2]
    if abs(a.x - b.x) > 0.01 or abs(a.y - b.y) <= 0.01:
        return None
    return a.x, min(a.y, b.y), max(a.y, b.y)


def line_items(drawing) -> list[tuple]:
    return [tuple(item) for item in drawing.get("items", []) if item[0] == "l"]


def assign_system(systems_by_page: dict[int, list[dict]], page: int, anchor_y: float) -> dict:
    candidates = [
        s for s in systems_by_page[page]
        if s["staff_top_pt"] - 55.0 <= anchor_y <= s["staff_bottom_pt"] + 15.0
    ]
    if len(candidates) != 1:
        raise SystemExit(
            f"system attribution not unique for page {page}, y={anchor_y}: "
            f"{[(s['system'], s['staff_top_pt']) for s in candidates]}"
        )
    return candidates[0]


def extracted_dashed_spans(page, page_no: int, systems_by_page) -> list[dict]:
    """Split dashed vector drawings into individual horizontal barre strokes."""
    raw_spans = []
    for di, drawing in enumerate(page.get_drawings()):
        dashes = str(drawing.get("dashes") or "").strip()
        if not dashes or dashes == "[] 0":
            continue
        items = line_items(drawing)
        if not items:
            raise SystemExit(f"dashed non-line drawing p{page_no} #{di}")
        for ii, item in enumerate(items):
            h = hline(item)
            if h is None:
                continue
            x0, x1, y = h
            hook = None
            hook_item_index = None
            if ii + 1 < len(items):
                v = vline(items[ii + 1])
                if v is not None:
                    vx, vy0, vy1 = v
                    # The hook starts at the right end of its preceding horizontal.
                    # One PDF hook slightly overhangs its horizontal by 0.5 pt.
                    if abs(vx - x1) <= 0.05 and abs(vy0 - y) <= 0.75 and vy1 > y:
                        hook = {"x": r4(vx), "y_start": r4(vy0), "y_end": r4(vy1)}
                        hook_item_index = ii + 1
            s = assign_system(systems_by_page, page_no, y)
            raw_spans.append({
                "page": page_no,
                "system": int(s["system"]),
                "drawing_index": di,
                "horizontal_item_index": ii,
                "hook_item_index": hook_item_index,
                "dashes": dashes,
                "stroke_width_pt": r4(drawing.get("width") or 0.0),
                "horizontal_line_pt": [[r4(x0), r4(y)], [r4(x1), r4(y)]],
                "line_length_pt": r4(x1 - x0),
                "right_hook_pt": (
                    [[r4(hook["x"]), r4(hook["y_start"])],
                     [r4(hook["x"]), r4(hook["y_end"])]]
                    if hook else None
                ),
                "bbox_pt": [
                    r4(x0), r4(y), r4(x1),
                    r4(hook["y_end"] if hook else y),
                ],
            })
    return raw_spans


def attach_barre_labels(barre_spans: list[dict], spans_by_page: dict[int, list[dict]]) -> None:
    for bspan in barre_spans:
        page = bspan["page"]
        x0, y = map(float, bspan["horizontal_line_pt"][0])
        x1 = float(bspan["horizontal_line_pt"][1][0])
        options = []
        for sp in spans_by_page[page]:
            if sp["font"] in MUSIC_FONTS:
                continue
            text = sp["text"].strip()
            if not ROMAN_RE.fullmatch(text):
                continue
            bx0, by0, bx1, by1 = sp["bbox_pt"]
            if not (bx0 < x0 and -1.5 <= x0 - bx1 <= 12.0):
                continue
            if not (by0 - 2.0 <= y <= by1 + 2.0):
                continue
            # A barre label must also lie within this line's system band.
            label_y = (by0 + by1) / 2.0
            if not (bspan["_staff_top_pt"] - 55.0 <= label_y
                    <= bspan["_staff_bottom_pt"] + 15.0):
                continue
            options.append((abs(x0 - bx1), sp))
        if len(options) > 1:
            options.sort(key=lambda x: x[0])
            if abs(options[0][0] - options[1][0]) <= 1.5:
                raise SystemExit(f"ambiguous barre label at p{page} x={x0}")
        if options:
            sp = options[0][1]
            bspan["roman_label"] = {
                "text": sp["text"].strip(),
                "font": sp["font"],
                "bbox_pt": sp["bbox_pt"],
                "origin_pt": sp["origin_pt"],
                "horizontal_gap_pt": r4(x0 - sp["bbox_pt"][2]),
            }
            bspan["label_status"] = "printed_roman_numeral_at_start"
        else:
            bspan["roman_label"] = None
            bspan["label_status"] = "no_local_roman_label_on_this_system"


def extracted_tuplet_brackets(page, page_no: int, systems_by_page, chars) -> list[dict]:
    out = []
    for di, drawing in enumerate(page.get_drawings()):
        items = drawing.get("items", [])
        if len(items) != 4 or not all(it[0] == "l" for it in items):
            continue
        if abs(float(drawing.get("width") or 0.0) - 0.25) > 1e-6:
            continue
        if str(drawing.get("dashes") or "").strip() not in ("", "[] 0"):
            continue
        first_v = vline(items[0])
        last_v = vline(items[-1])
        if first_v is None or last_v is None:
            continue
        lx, ly0, ly1 = first_v
        rx, ry0, ry1 = last_v
        if rx <= lx:
            continue
        # Left stroke rises from its bottom to top; right stroke descends.
        if not (items[0][1].y > items[0][2].y and items[-1][1].y < items[-1][2].y):
            continue
        # The two middle segments are the sloped top stroke; neither is vertical.
        if not all(vline(it) is None for it in items[1:-1]):
            continue
        y_min = min(float(drawing["rect"].y0), ly1, ry1)
        y_max = max(float(drawing["rect"].y1), ly0, ry0)
        s = assign_system(systems_by_page, page_no, (y_min + y_max) / 2.0)
        # Independent visible tuplet numeral(s) 3 inside this bracket's x range.
        nums = [
            c for c in chars
            if c["char"] == "£"
            and lx - 1.0 <= c["origin_pt"][0] <= rx + 1.0
            and y_min - 2.0 <= c["origin_pt"][1] <= y_max + 2.0
        ]
        if len(nums) != 1:
            raise SystemExit(
                f"expected one tuplet numeral in bracket p{page_no} #{di}, got {len(nums)}"
            )
        out.append({
            "page": page_no,
            "system": int(s["system"]),
            "drawing_index": di,
            "stroke_width_pt": 0.25,
            "bbox_pt": r4box(drawing["rect"]),
            "items_pt": [
                [[r4(it[1].x), r4(it[1].y)], [r4(it[2].x), r4(it[2].y)]]
                for it in items
            ],
            "nearby_tuplet_numeral": {
                "glyph_char": "£ (Type3 sterling = printed tuplet numeral 3)",
                "font": nums[0]["font"],
                "origin_pt": nums[0]["origin_pt"],
            },
        })
    return out


def extracted_ending_labels(page, page_no: int, systems_by_page) -> list[dict]:
    out = []
    for sp in text_spans(page, page_no):
        if sp["font"] in MUSIC_FONTS:
            continue
        text = sp["text"].strip()
        if not ENDING_RE.fullmatch(text):
            continue
        cx = (sp["bbox_pt"][0] + sp["bbox_pt"][2]) / 2.0
        cy = (sp["bbox_pt"][1] + sp["bbox_pt"][3]) / 2.0
        s = assign_system(systems_by_page, page_no, cy)
        out.append({
            "page": page_no,
            "system": int(s["system"]),
            "text": text,
            "number": int(text[0]),
            "font": sp["font"],
            "span_bbox_pt": sp["bbox_pt"],
            "origin_pt": sp["origin_pt"],
        })
    return out


def extracted_volta_brackets(page, page_no: int, systems_by_page, ending_labels: list[dict]) -> list[dict]:
    """Find the solid bracket above each printed '1.' / '2.' ending label."""
    out = []
    drawings = page.get_drawings()
    for label in ending_labels:
        label_x0, label_y0 = float(label["span_bbox_pt"][0]), float(label["span_bbox_pt"][1])
        hits = []
        for di, drawing in enumerate(drawings):
            if str(drawing.get("dashes") or "").strip() not in ("", "[] 0"):
                continue
            if abs(float(drawing.get("width") or 0.0) - 0.5) > 1e-6:
                continue
            items = drawing.get("items", [])
            if not all(it[0] == "l" for it in items):
                continue
            for ii, item in enumerate(items):
                h = hline(item)
                if h is None:
                    continue
                x0, x1, y = h
                if not (x0 <= label_x0 <= x1 and x1 - x0 >= 30.0):
                    continue
                if not (label_y0 - 5.0 <= y <= label_y0 + 1.0):
                    continue
                left = None
                right = None
                for jj, other in enumerate(items):
                    v = vline(other)
                    if v is None:
                        continue
                    vx, vy0, vy1 = v
                    if abs(vy0 - y) > 0.1 or vy1 <= y + 3.0:
                        continue
                    if abs(vx - x0) <= 1.0:
                        left = {"item_index": jj, "x": r4(vx), "y_start": r4(vy0), "y_end": r4(vy1)}
                    if abs(vx - x1) <= 1.0:
                        right = {"item_index": jj, "x": r4(vx), "y_start": r4(vy0), "y_end": r4(vy1)}
                if left is None or right is None:
                    continue
                hits.append({
                    "drawing_index": di,
                    "horizontal_item_index": ii,
                    "horizontal_line_pt": [[r4(x0), r4(y)], [r4(x1), r4(y)]],
                    "left_vertical": left,
                    "right_vertical": right,
                })
        if len(hits) != 1:
            raise SystemExit(
                f"expected one volta bracket for ending label {label['text']} p{page_no}, "
                f"got {len(hits)}"
            )
        hit = hits[0]
        x0, y0 = hit["horizontal_line_pt"][0]
        x1 = hit["horizontal_line_pt"][1][0]
        lv, rv = hit["left_vertical"], hit["right_vertical"]
        hit.update({
            "page": page_no,
            "system": int(label["system"]),
            "stroke_width_pt": 0.5,
            "bbox_pt": [r4(min(x0, lv["x"])), r4(y0), r4(max(x1, rv["x"])),
                        r4(max(lv["y_end"], rv["y_end"]))],
            "ending_label_text": label["text"],
            "ending_number": int(label["number"]),
        })
        out.append(hit)
    return out


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--pdf", type=Path, default=Path("/tmp/v12-sor-final-src.pdf"))
    ap.add_argument("--v22-truth", type=Path, default=V22_TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "sor-remaining-symbols-truth-v31.json")
    args = ap.parse_args()

    v22 = json.loads(args.v22_truth.read_text())
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 truth schema")
    doc = fitz.open(args.pdf)
    if len(doc) != 6:
        raise SystemExit("expected six-page Sor PDF")
    systems_by_page = collections.defaultdict(list)
    for s in v22["systems"]:
        systems_by_page[int(s["page"])].append({
            "system": int(s["system"]),
            "staff_top_pt": float(s["staff_top_pt"]),
            "staff_bottom_pt": float(s["staff_bottom_pt"]),
        })
    for vals in systems_by_page.values():
        vals.sort(key=lambda s: s["system"])

    spans_by_page = {}
    chars_by_page = {}
    barre_spans = []
    tuplet_brackets = []
    ending_labels = []
    volta_brackets = []
    octave_text_hits = []
    for pi, page in enumerate(doc):
        page_no = pi + 1
        spans_by_page[page_no] = text_spans(page, page_no)
        chars_by_page[page_no] = music_chars(page, page_no)
        got_barres = extracted_dashed_spans(page, page_no, systems_by_page)
        # store the assigned staff bounds for label same-system sanity check
        for b in got_barres:
            s = next(x for x in systems_by_page[page_no] if x["system"] == b["system"])
            b["_staff_top_pt"] = s["staff_top_pt"]
            b["_staff_bottom_pt"] = s["staff_bottom_pt"]
        barre_spans.extend(got_barres)
        ending = extracted_ending_labels(page, page_no, systems_by_page)
        ending_labels.extend(ending)
        tuplet_brackets.extend(extracted_tuplet_brackets(
            page, page_no, systems_by_page, chars_by_page[page_no]
        ))
        volta_brackets.extend(extracted_volta_brackets(
            page, page_no, systems_by_page, ending
        ))
        for sp in spans_by_page[page_no]:
            if sp["font"] in MUSIC_FONTS:
                continue
            if OCTAVE_TEXT_RE.search(sp["text"]):
                octave_text_hits.append(sp)

    if len(barre_spans) != 24 or len(tuplet_brackets) != 3 or len(ending_labels) != 2 or len(volta_brackets) != 2:
        raise SystemExit(
            "unexpected truth counts: "
            f"barres={len(barre_spans)}, tuplets={len(tuplet_brackets)}, "
            f"endings={len(ending_labels)}, volta={len(volta_brackets)}"
        )
    attach_barre_labels(barre_spans, spans_by_page)

    # Canonical per-system ids.
    def sort_key(x):
        box = x.get("bbox_pt") or x.get("span_bbox_pt")
        return (x["page"], x["system"], box[0], box[1], x.get("drawing_index", -1))

    counters = collections.Counter()
    for b in sorted(barre_spans, key=sort_key):
        k = (b["page"], b["system"])
        counters[k] += 1
        b["barre_id"] = f"p{b['page']:03d}-s{b['system']:02d}-barr-{counters[k]:02d}"
        b.pop("_staff_top_pt", None)
        b.pop("_staff_bottom_pt", None)
    counters.clear()
    for t in sorted(tuplet_brackets, key=sort_key):
        k = (t["page"], t["system"])
        counters[k] += 1
        t["tuplet_bracket_id"] = f"p{t['page']:03d}-s{t['system']:02d}-tuplet-bracket-{counters[k]:02d}"
    counters.clear()
    for v in sorted(volta_brackets, key=sort_key):
        k = (v["page"], v["system"])
        counters[k] += 1
        v["volta_bracket_id"] = f"p{v['page']:03d}-s{v['system']:02d}-volta-bracket-{counters[k]:02d}"
    counters.clear()
    for e in sorted(ending_labels, key=sort_key):
        k = (e["page"], e["system"])
        counters[k] += 1
        e["ending_label_id"] = f"p{e['page']:03d}-s{e['system']:02d}-ending-label-{counters[k]:02d}"

    # Link ending labels and brackets.
    for e in ending_labels:
        match = [
            v for v in volta_brackets
            if v["page"] == e["page"] and v["system"] == e["system"]
            and v["ending_number"] == e["number"]
        ]
        if len(match) != 1:
            raise SystemExit("ending label / volta bracket link not unique")
        e["parent_volta_bracket_id"] = match[0]["volta_bracket_id"]
        e["parent_drawing_index"] = match[0]["drawing_index"]
        match[0]["ending_label_id"] = e["ending_label_id"]

    # One independent truth endpoint per visible attached vertical hook.
    hook_endpoints = []
    for b in sorted(barre_spans, key=sort_key):
        h = b["right_hook_pt"]
        if h is None:
            continue
        hook_endpoints.append({
            "parent_type": "barre_span",
            "parent_id": b["barre_id"],
            "side": "right",
            "page": b["page"],
            "system": b["system"],
            "drawing_index": b["drawing_index"],
            "item_index": b["hook_item_index"],
            "vertical_line_pt": h,
            "stroke_width_pt": b["stroke_width_pt"],
        })
    for t in sorted(tuplet_brackets, key=sort_key):
        items = t["items_pt"]
        for side, item in (("left", items[0]), ("right", items[-1])):
            hook_endpoints.append({
                "parent_type": "tuplet_bracket",
                "parent_id": t["tuplet_bracket_id"],
                "side": side,
                "page": t["page"],
                "system": t["system"],
                "drawing_index": t["drawing_index"],
                "item_index": 0 if side == "left" else 3,
                "vertical_line_pt": item,
                "stroke_width_pt": t["stroke_width_pt"],
            })
    for v in sorted(volta_brackets, key=sort_key):
        for side, item in (("left", v["left_vertical"]), ("right", v["right_vertical"])):
            hook_endpoints.append({
                "parent_type": "volta_ending_bracket",
                "parent_id": v["volta_bracket_id"],
                "side": side,
                "page": v["page"],
                "system": v["system"],
                "drawing_index": v["drawing_index"],
                "item_index": int(item["item_index"]),
                "vertical_line_pt": [[item["x"], item["y_start"]], [item["x"], item["y_end"]]],
                "stroke_width_pt": v["stroke_width_pt"],
            })
    hook_endpoints.sort(key=lambda h: (h["page"], h["system"], h["vertical_line_pt"][0][0], h["parent_type"]))
    ep_counters = collections.Counter()
    for h in hook_endpoints:
        k = (h["page"], h["system"])
        ep_counters[k] += 1
        h["hook_endpoint_id"] = f"p{h['page']:03d}-s{h['system']:02d}-hook-{ep_counters[k]:02d}"

    by_parent = collections.Counter(h["parent_type"] for h in hook_endpoints)
    label_status = collections.Counter(b["label_status"] for b in barre_spans)
    counts = {
        "systems": len(v22["systems"]),
        "barre_spans_total": len(barre_spans),
        "barre_spans_with_right_hook": sum(b["right_hook_pt"] is not None for b in barre_spans),
        "barre_label_status": dict(sorted(label_status.items())),
        "tuplet_brackets_total": len(tuplet_brackets),
        "volta_ending_brackets_total": len(volta_brackets),
        "ending_labels_total": len(ending_labels),
        "hook_endpoints_total": len(hook_endpoints),
        "hook_endpoints_by_parent": dict(sorted(by_parent.items())),
        "octave_abbreviation_text_spans": len(octave_text_hits),
    }
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only independent PDF vector/text geometry for the remaining raw "
            "symbol classes on six already-seen Sor pages. Not a LineResult, Score, "
            "MusicXML or product accuracy truth."
        ),
        "inputs": {
            "pdf": str(args.pdf),
            "pdf_sha256": sha(args.pdf),
            "v22_truth": str(args.v22_truth.resolve()),
            "v22_truth_sha256": sha(args.v22_truth),
        },
        "method": {
            "system_attribution": (
                "Nearest v22 staff band on the same page; every extracted object lies "
                "within 55 pt above staff_top and the band below; uniqueness is asserted."
            ),
            "barre_spans": (
                "Vector paths with an explicit non-empty dash style. Each horizontal "
                "line segment is one span; an immediately attached downward vertical at "
                "its right end is its hook. Roman-numeral Times text just left of the "
                "line start and in the same system is recorded as a local label."
            ),
            "tuplet_brackets": (
                "Non-dashed 0.25-pt-wide four-line paths with a rising left vertical, "
                "two sloped top segments, and a descending right vertical; each contains "
                "exactly one Type3 sterling glyph used as a printed tuplet numeral 3."
            ),
            "volta_brackets_and_endings": (
                "Printed Times text '1.'/'2.' labels; for each, exactly one solid "
                "0.5-pt-wide horizontal top stroke 30+ pt long directly above with "
                "attached downward verticals at both ends. The two brackets share one "
                "drawing path but are separate span geometries."
            ),
            "hook_endpoints": (
                "Vertical attached stroke at a barre right end, both ends of each tuplet "
                "bracket, and both ends of each volta bracket. These are geometric "
                "endpoints, not semantic ties/slurs or group durations."
            ),
            "octave_text_search": (
                "Non-Type3 text spans searched case-insensitively for whole tokens "
                "8va, 8vb, 8a, 8b, ottava or loco. Zero hits means no such text token, "
                "not a proof about every possible graphical octave convention."
            ),
        },
        "counts": counts,
        "barre_spans": sorted(barre_spans, key=sort_key),
        "tuplet_brackets": sorted(tuplet_brackets, key=sort_key),
        "volta_brackets": sorted(volta_brackets, key=sort_key),
        "ending_labels": sorted(ending_labels, key=sort_key),
        "hook_endpoints": hook_endpoints,
        "octave_abbreviation_text_hits": octave_text_hits,
        "limits": [
            "Six already-seen Sor pages only; no blind/full-book/product accuracy claim.",
            "PDF geometry extraction is independent of raw detector rows; v22 staff bands only attribute page/system.",
            "A dashed horizontal stroke with a Roman fret-position label is a guitar barre indication; raw octave_8a is not accepted as an octave label by this file.",
            "Three unlabelled barre strokes have no local Roman numeral on that system; this file does not inherit a fret number across systems.",
            "Volta brackets and printed 1./2. labels establish visible ending notation only; playback route, repeat count and DS/DC interpretation are not decoded.",
            "Tuplet bracket endpoints do not establish tuplet ratio, group onset/duration or tick; barre strokes do not establish voice/duration.",
            "No LineResult, Score, MusicXML, AcceptedPage, recognition evidence pack, threshold, bridge, contract or product code is written.",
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
