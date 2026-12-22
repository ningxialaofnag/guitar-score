#!/usr/bin/env python3
"""Extract v24 PDF geometry for arc tips, tuplet groups and single flags.

This is a read-only V21-203 research extraction.  It reads the six-page
seen Sor PDF and the already-frozen v22/v23 truth records; it never reads
detector raw rows, changes a threshold/contract/product file, or writes a
LineResult/Score/MusicXML/AcceptedPage/RecognitionEvidence.

New independent observations:
* first-cubic start/end are the two actual crescent tips; v23's start_pt and
  end_pt both name the path-closure point and are left untouched;
* music-font j is an up-stem flag and J is a down-stem flag;
* thin stroke brackets with end hooks, in combination with beam-connected
  stems, delimit 17 beam-only and 3 bracket-plus-inner-beam numeral-3 groups.

PyMuPDF must be installed in the Python used to run this file (the frozen
v23 truth-extraction environment has it).  Coordinates are PDF points.
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import importlib.util
import json
import statistics
from pathlib import Path

import pymupdf

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
V22_DIR = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit"
V23_DIR = EV / "route-detector-2026-12-22-v23-notation-marks-audit"
V22_TRUTH = V22_DIR / "sor-rhythm-truth-v22.json"
V23_TRUTH = V23_DIR / "sor-notation-marks-truth-v23.json"
V22_AUDIT = V22_DIR / "audit_rhythm_fields_v22.py"
PDF_SHA = "e416dca7b0ebb0f4fa2fab84a9fd82d1178bf651c4a5c1ba95e4876b81788507"
SCHEMA = "guitar-score.recognition.v24.notation-structure-truth/1"
STEM_TOUCH_PT = 4.0
STEM_ANCHOR_TOL_PT = 0.6
BRACKET_WIDTH_RANGE_PT = (0.2, 0.3)
REST_ALIGN_TOL_PT = 10.0


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_v22_helper():
    spec = importlib.util.spec_from_file_location("v22_rhythm_audit", V22_AUDIT)
    if spec is None or spec.loader is None:
        raise SystemExit("cannot load v22 audit helper")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def nearest_system(systems: list[dict], y: float) -> dict:
    return min(
        systems,
        key=lambda s: abs(
            y - (float(s["staff_top_pt"]) + float(s["staff_bottom_pt"])) / 2.0
        ),
    )


def note_key(note: dict) -> tuple[float, float, str]:
    return (round(float(note["x_pt"]), 2), round(float(note["y_pt"]), 2), note["glyph"])


def stem_key(stem: dict) -> tuple[float, float, float]:
    return (
        round(float(stem["x_pt"]), 3),
        round(float(stem["y0_pt"]), 3),
        round(float(stem["y1_pt"]), 3),
    )


def pt(value) -> list[float]:
    return [round(float(value.x), 3), round(float(value.y), 3)]


def black(value) -> bool:
    return value is not None and all(abs(float(x)) <= 1e-9 for x in value)


def glyph_provenance(doc) -> dict:
    """Hash actual music Type3 CharProcs and record their visible roles."""
    roles = {
        "oe": "normal filled pitched notehead",
        "adieresis": "small filled grace notehead",
        "j": "single flag on an up-stem",
        "J": "single flag on a down-stem",
    }
    found: dict[int, dict] = {}
    for page_no, page in enumerate(doc, 1):
        for font in page.get_fonts(full=True):
            xref, subtype, font_name = int(font[0]), str(font[2]), str(font[3])
            if subtype != "Type3":
                continue
            entry = found.setdefault(
                xref,
                {
                    "font_xref": xref,
                    "font_name": font_name,
                    "pages": [],
                    "glyphs": {},
                },
            )
            if page_no not in entry["pages"]:
                entry["pages"].append(page_no)
            charprocs_key = doc.xref_get_key(xref, "CharProcs")
            if charprocs_key[0] != "xref":
                raise SystemExit(f"font {xref} has no CharProcs reference")
            charprocs_xref = int(charprocs_key[1].split()[0])
            entry["charprocs_xref"] = charprocs_xref
            names = doc.xref_get_keys(charprocs_xref)
            for name, role in roles.items():
                if name not in names:
                    continue
                stream_xref = int(doc.xref_get_key(charprocs_xref, name)[1].split()[0])
                stream = doc.xref_stream(stream_xref)
                lines = {line.strip() for line in stream.replace(b"\r", b"\n").split(b"\n")}
                entry["glyphs"][name] = {
                    "role": role,
                    "stream_xref": stream_xref,
                    "stream_bytes": len(stream),
                    "stream_sha256": hashlib.sha256(stream).hexdigest(),
                    "has_fill_operator": b"f" in lines,
                    "has_close_path_operator": b"h" in lines,
                }
    by_glyph = collections.defaultdict(list)
    for font in found.values():
        for name, item in font["glyphs"].items():
            by_glyph[name].append(
                {
                    "font_xref": font["font_xref"],
                    "pages": font["pages"],
                    "stream_sha256": item["stream_sha256"],
                    "has_fill_operator": item["has_fill_operator"],
                    "has_close_path_operator": item["has_close_path_operator"],
                }
            )
    return {
        "method": (
            "Read the six Type3 music font resources and their PDF CharProcs "
            "streams directly.  oe/adieresis are closed filled notehead outlines "
            "with fill operator f; j/J are closed filled flag outlines.  Roles "
            "were also checked in original-page crops; this script does not "
            "derive them from detector classes."
        ),
        "fonts": sorted(found.values(), key=lambda x: x["font_xref"]),
        "by_glyph_name": dict(sorted(by_glyph.items())),
        "notehead_proof": (
            "All six pages use the same SHA-256 for oe; every zero-beam "
            "notehead in v23 is that filled glyph.  No hollow-notehead glyph "
            "is present in the six-page PDF music-font inventory."
        ),
    }


def extract_arcs(doc, systems: list[dict], out_by_key: dict) -> None:
    drawings_by_page = {p: doc[p - 1].get_drawings() for p in range(1, len(doc) + 1)}
    for row in systems:
        page, sys_no = int(row["page"]), int(row["system"])
        drawings = drawings_by_page[page]
        for arc in row["crescent_arcs"]:
            drawing = drawings[int(arc["drawing_index"])]
            items = drawing["items"]
            if not (
                drawing["type"] == "fs"
                and len(items) == 3
                and all(item[0] == "c" for item in items)
            ):
                raise SystemExit(f"unexpected path for {arc['arc_id']}")
            p0, p1, p2, p3 = items[0][1], items[0][-1], items[1][-1], items[2][-1]
            gap = max(abs(float(p3.x) - float(p0.x)), abs(float(p3.y) - float(p0.y)))
            joins_ok = (
                max(abs(float(p1.x) - float(items[1][1].x)),
                    abs(float(p1.y) - float(items[1][1].y))) <= 0.01
                and max(abs(float(p2.x) - float(items[2][1].x)),
                        abs(float(p2.y) - float(items[2][1].y))) <= 0.01
            )
            if gap > 0.01 or not joins_ok:
                raise SystemExit(f"arc path is not three joined cubics: {arc['arc_id']}")
            out_by_key[(page, sys_no)]["arcs"].append(
                {
                    "arc_id": arc["arc_id"],
                    "drawing_index": int(arc["drawing_index"]),
                    "bbox_pt": arc["bbox_pt"],
                    "path_segment_count": 3,
                    "all_segments_cubic": True,
                    "tips_pt": [pt(p0), pt(p1)],
                    "inner_join_pt": pt(p2),
                    "path_closure_pt": pt(p3),
                    "closure_equals_first_tip": True,
                    "v23_start_pt": arc["start_pt"],
                    "v23_end_pt": arc["end_pt"],
                    "method": (
                        "First cubic start/end are the two sharp crescent tips; "
                        "the third cubic closes back onto the first tip. v23's "
                        "start_pt/end_pt are both that closure point."
                    ),
                }
            )


def build_components(
    system: dict,
    note_to_stem: dict,
    stem_beam_counts: dict,
    prefix: str,
) -> list[dict]:
    beams, stems = system["beam_segments"], system["stems"]
    beams = sorted(
        beams,
        key=lambda b: (b["x0_pt"], b["y0_pt"], b["x1_pt"], b["y1_pt"], b["item_count"]),
    )
    touching: list[list[int]] = []
    for beam in beams:
        ids = []
        for i, stem in enumerate(stems):
            if (
                beam["x0_pt"] - 0.6 <= stem["x_pt"] <= beam["x1_pt"] + 0.6
                and beam["y0_pt"] <= stem["y1_pt"] + 3.0
                and beam["y1_pt"] >= stem["y0_pt"] - 3.0
            ):
                ids.append(i)
        touching.append(ids)

    parent = list(range(len(beams)))

    def find(a: int) -> int:
        while parent[a] != a:
            parent[a] = parent[parent[a]]
            a = parent[a]
        return a

    for i in range(len(beams)):
        for j in range(i):
            if set(touching[i]) & set(touching[j]):
                a, b = find(i), find(j)
                if a != b:
                    parent[b] = a
    groups: dict[int, list[int]] = collections.defaultdict(list)
    for i in range(len(beams)):
        groups[find(i)].append(i)

    components = []
    for ids in groups.values():
        members = [beams[i] for i in ids]
        stem_keys = sorted({stem_key(stems[i]) for j in ids for i in touching[j]})
        stem_key_set = set(stem_keys)
        keys = sorted(k for k, sk in note_to_stem.items() if sk in stem_key_set)
        columns = []
        for x in sorted({k[0] for k in keys}):
            columns.append(
                {
                    "column_x_pt": x,
                    "noteheads": [
                        {"x_pt": k[0], "y_pt": k[1], "glyph": k[2]}
                        for k in keys
                        if k[0] == x
                    ],
                }
            )
        components.append(
            {
                "beam_component_id": "",
                "bbox_pt": [
                    round(min(b["x0_pt"] for b in members), 3),
                    round(min(b["y0_pt"] for b in members), 3),
                    round(max(b["x1_pt"] for b in members), 3),
                    round(max(b["y1_pt"] for b in members), 3),
                ],
                "member_beam_segments": len(members),
                "member_stem_keys_pt": [list(k) for k in stem_keys],
                "member_stem_count": len(stem_keys),
                "beam_layer_counts_per_stem": sorted(
                    {stem_beam_counts[k] for k in stem_keys}
                ),
                "note_columns": columns,
                "position_count": len(columns),
                "part_of_bracket_id": None,
            }
        )
    components.sort(key=lambda c: tuple(c["bbox_pt"]))
    for i, component in enumerate(components, 1):
        component["beam_component_id"] = f"{prefix}-beam-component-{i:03d}"
    return components


def extract_flags(
    page_no: int,
    page_chars: list[dict],
    row: dict,
    cols: list[dict],
    music_font_names: set[str],
    all_page_systems: list[dict],
) -> list[dict]:
    sys_no = int(row["system"])
    stem_by_key = {stem_key(st): st for st in row["stems"]}
    col_stem_beam = {
        stem_key(st): int(st["beam_count"])
        for col in cols
        for st in col["stems"]
    }
    col_by_stem = {
        stem_key(st): col
        for col in cols
        for st in col["stems"]
    }
    flags = []
    for ch in page_chars:
        if ch["c"] not in ("j", "J") or ch["font"] not in music_font_names:
            continue
        x, y = float(ch["origin"][0]), float(ch["origin"][1])
        if nearest_system(all_page_systems, y)["system"] != sys_no:
            continue
        candidates = []
        for sk, st in stem_by_key.items():
            if abs(float(st["x_pt"]) - x) > 0.1:
                continue
            anchor = float(st["y0_pt"]) if ch["c"] == "j" else float(st["y1_pt"])
            delta = abs(anchor - y)
            if delta <= STEM_ANCHOR_TOL_PT:
                candidates.append((delta, sk, st))
        if len(candidates) != 1:
            raise SystemExit(
                f"flag does not uniquely anchor to one stem: p{page_no}-s{sys_no} {ch}"
            )
        delta, sk, stem = candidates[0]
        if sk not in col_by_stem:
            raise SystemExit(f"flag stem has no attached note column: {sk}")
        col = col_by_stem[sk]
        beam_count = col_stem_beam[sk]
        if beam_count != 0:
            raise SystemExit(f"flagged stem has beams: {sk}")
        members = [
            note
            for note in col["members"]
            if note["glyph"] == "œ"
            and float(stem["y0_pt"]) - STEM_TOUCH_PT
            <= float(note["y_pt"])
            <= float(stem["y1_pt"]) + STEM_TOUCH_PT
        ]
        if not members:
            raise SystemExit(f"flag stem touches no normal notehead: {sk}")
        flags.append(
            {
                "flag_id": "",
                "page": page_no,
                "system": sys_no,
                "char": ch["c"],
                "font": ch["font"],
                "role": "up-stem single flag" if ch["c"] == "j" else "down-stem single flag",
                "origin_pt": [round(x, 3), round(y, 3)],
                "stem_key_pt": list(sk),
                "stem_anchor_delta_pt": round(delta, 3),
                "bridge_anchor": "stem y0 (up-stem j)" if ch["c"] == "j" else "stem y1 (down-stem J)",
                "column_x_pt": round(float(col["x"]), 3),
                "beam_count_at_stem": beam_count,
                "noteheads": [
                    {"x_pt": note["x_pt"], "y_pt": note["y_pt"], "glyph": note["glyph"]}
                    for note in sorted(members, key=lambda n: (n["y_pt"], n["x_pt"]))
                ],
            }
        )
    flags.sort(key=lambda f: (f["origin_pt"][0], f["origin_pt"][1], f["char"]))
    for i, flag in enumerate(flags, 1):
        flag["flag_id"] = f"p{page_no - 1:03d}-s{sys_no:02d}-flag-{i:02d}"
    return flags


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--pdf", type=Path, required=True)
    parser.add_argument("--v22-truth", type=Path, default=V22_TRUTH)
    parser.add_argument("--v23-truth", type=Path, default=V23_TRUTH)
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()

    pdf_sha = sha(args.pdf)
    if pdf_sha != PDF_SHA:
        raise SystemExit(f"unexpected PDF SHA-256: {pdf_sha}")
    v22 = json.loads(args.v22_truth.read_text())
    v23 = json.loads(args.v23_truth.read_text())
    if v22.get("schema") != "guitar-score.recognition.v22.rhythm-truth/1":
        raise SystemExit("wrong v22 truth schema")
    if v23.get("schema") != "guitar-score.recognition.v23.notation-marks-truth/1":
        raise SystemExit("wrong v23 truth schema")
    if v22.get("source_pdf_sha256") != pdf_sha or v23.get("source_pdf_sha256") != pdf_sha:
        raise SystemExit("truth PDF hash mismatch")
    v22_helper = load_v22_helper()
    doc = pymupdf.open(args.pdf)

    v22_by_key = {(int(s["page"]), int(s["system"])): s for s in v22["systems"]}
    v23_by_key = {(int(s["page"]), int(s["system"])): s for s in v23["systems"]}
    out_by_key = {
        key: {
            "page": key[0],
            "system": key[1],
            "music_font_names": [
                str(f[3])
                for f in doc[key[0] - 1].get_fonts(full=True)
                if str(f[2]) == "Type3"
            ],
            "arcs": [],
            "flags": [],
            "beam_components": [],
            "tuplet_brackets": [],
            "tuplet_groups": [],
        }
        for key in sorted(v22_by_key)
    }
    for key, row in out_by_key.items():
        row["_all_page_systems"] = [
            s for z, s in v22_by_key.items() if z[0] == key[0]
        ]
    extract_arcs(doc, v23["systems"], out_by_key)

    page_chars = {}
    for page_no, page in enumerate(doc, 1):
        chars = []
        for block in page.get_text("rawdict")["blocks"]:
            for line in block.get("lines", []):
                for span in line.get("spans", []):
                    if str(span.get("font", "")) in {
                        name
                        for key, row in out_by_key.items()
                        if key[0] == page_no
                        for name in row["music_font_names"]
                    }:
                        for ch in span["chars"]:
                            chars.append(
                                {
                                    "c": ch["c"],
                                    "font": span["font"],
                                    "origin": ch["origin"],
                                    "bbox": ch["bbox"],
                                }
                            )
        page_chars[page_no] = chars

    cols_by_key: dict[tuple[int, int], list[dict]] = {}
    comps_by_key: dict[tuple[int, int], list[dict]] = {}
    for key, rhythm_system in sorted(v22_by_key.items()):
        out = out_by_key[key]
        cols = v22_helper.columns_truth(rhythm_system)
        v22_helper.attach_stems_and_beams(rhythm_system, cols)
        cols_by_key[key] = cols
        note_to_stem = {}
        for col in cols:
            for note in col["members"]:
                touch = [
                    st
                    for st in col["stems"]
                    if float(st["y0_pt"]) - STEM_TOUCH_PT
                    <= float(note["y_pt"])
                    <= float(st["y1_pt"]) + STEM_TOUCH_PT
                ]
                if note["glyph"] == "œ" and len(touch) == 1:
                    note_to_stem[note_key(note)] = stem_key(touch[0])
        stem_beam_counts = {
            stem_key(st): int(st["beam_count"])
            for col in cols
            for st in col["stems"]
        }
        prefix = f"p{key[0] - 1:03d}-s{key[1]:02d}"
        comps = build_components(
            rhythm_system,
            note_to_stem,
            stem_beam_counts,
            prefix,
        )
        comps_by_key[key] = comps
        out["beam_components"] = comps
        flags = extract_flags(
            key[0],
            page_chars[key[0]],
            rhythm_system,
            cols,
            set(out["music_font_names"]),
            out["_all_page_systems"],
        )
        out["flags"] = flags

    # Brackets: thin black stroke paths with multiple line items and end hooks.
    for page_no, page in enumerate(doc, 1):
        systems_on_page = [s for z, s in v22_by_key.items() if z[0] == page_no]
        per_system: dict[int, list[dict]] = collections.defaultdict(list)
        for drawing_index, drawing in enumerate(page.get_drawings()):
            rect, width, items = drawing["rect"], drawing.get("width") or 0.0, drawing["items"]
            if not (
                drawing["type"] == "s"
                and BRACKET_WIDTH_RANGE_PT[0] <= float(width) <= BRACKET_WIDTH_RANGE_PT[1]
                and black(drawing.get("color"))
                and float(rect.width) >= 8.0
                and float(rect.height) <= 8.0
                and len(items) >= 3
                and all(item[0] == "l" for item in items)
            ):
                continue
            sys_row = nearest_system(systems_on_page, float(rect.y0 + rect.y1) / 2.0)
            sys_no = int(sys_row["system"])
            per_system[sys_no].append(
                {
                    "tuplet_bracket_id": "",
                    "page": page_no,
                    "system": sys_no,
                    "drawing_index": drawing_index,
                    "bbox_pt": [
                        round(float(rect.x0), 3),
                        round(float(rect.y0), 3),
                        round(float(rect.x1), 3),
                        round(float(rect.y1), 3),
                    ],
                    "stroke_width_pt": round(float(width), 3),
                    "line_item_count": len(items),
                    "inner_beam_component_ids": [],
                    "member_note_columns": [],
                    "rests": [],
                }
            )
        for sys_no, brackets in per_system.items():
            key = (page_no, sys_no)
            brackets.sort(key=lambda b: tuple(b["bbox_pt"]))
            for i, bracket in enumerate(brackets, 1):
                bracket["tuplet_bracket_id"] = f"p{page_no - 1:03d}-s{sys_no:02d}-bracket-{i:02d}"
                x0, y0, x1, y1 = bracket["bbox_pt"]
                inner = [
                    comp
                    for comp in comps_by_key[key]
                    if comp["bbox_pt"][0] >= x0 - 1.0 and comp["bbox_pt"][2] <= x1 + 1.0
                ]
                if len(inner) != 1:
                    raise SystemExit(
                        f"bracket does not contain one beam component: {bracket['tuplet_bracket_id']} n={len(inner)}"
                    )
                for comp in inner:
                    if comp["part_of_bracket_id"] is not None:
                        raise SystemExit("beam component belongs to two brackets")
                    comp["part_of_bracket_id"] = bracket["tuplet_bracket_id"]
                bracket["inner_beam_component_ids"] = [c["beam_component_id"] for c in inner]
                notes = [n for c in inner for col in c["note_columns"] for n in col["noteheads"]]
                bracket["member_note_columns"] = [
                    col for c in inner for col in c["note_columns"]
                ]
                if not notes:
                    raise SystemExit("bracket has no inner notes")
                med_y = statistics.median(float(n["y_pt"]) for n in notes)
                rests = [
                    {
                        "mark_id": m["mark_id"],
                        "kind": m["kind"],
                        "glyph_name": m["glyph_name"],
                        "x_pt": m["x_pt"],
                        "y_pt": m["y_pt"],
                    }
                    for m in v23_by_key[key]["marks"]
                    if str(m["kind"]).startswith("rest_")
                    and x0 - 1.0 <= float(m["x_pt"]) <= x1 + 1.0
                    and abs(float(m["y_pt"]) - med_y) <= REST_ALIGN_TOL_PT
                ]
                if len(rests) != 1:
                    raise SystemExit(
                        f"bracket needs one aligned rest: {bracket['tuplet_bracket_id']} n={len(rests)}"
                    )
                bracket["rests"] = rests
            out_by_key[key]["tuplet_brackets"] = brackets

    # Candidate extents and unique minimum-gap association to each numeral-3.
    for key, out in sorted(out_by_key.items()):
        candidates = []
        for comp in out["beam_components"]:
            if comp["part_of_bracket_id"] is not None:
                continue
            candidates.append(
                {
                    "extent_kind": "beam_only",
                    "extent_bbox_pt": comp["bbox_pt"],
                    "bracket_id": None,
                    "beam_component_ids": [comp["beam_component_id"]],
                    "beam_layer_counts": comp["beam_layer_counts_per_stem"],
                    "note_columns": comp["note_columns"],
                    "rests": [],
                }
            )
        for bracket in out["tuplet_brackets"]:
            inner = [
                comp for comp in out["beam_components"]
                if comp["beam_component_id"] in bracket["inner_beam_component_ids"]
            ]
            candidates.append(
                {
                    "extent_kind": "bracket_with_inner_beam",
                    "extent_bbox_pt": bracket["bbox_pt"],
                    "bracket_id": bracket["tuplet_bracket_id"],
                    "beam_component_ids": bracket["inner_beam_component_ids"],
                    "beam_layer_counts": sorted(
                        {z for c in inner for z in c["beam_layer_counts_per_stem"]}
                    ),
                    "note_columns": bracket["member_note_columns"],
                    "rests": bracket["rests"],
                }
            )
        for numeral in v23_by_key[key]["marks"]:
            if numeral["kind"] != "tuplet_numeral_3":
                continue
            x, y = float(numeral["x_pt"]), float(numeral["y_pt"])
            rated = []
            for candidate in candidates:
                x0, y0, x1, y1 = candidate["extent_bbox_pt"]
                if not (x0 - 1.0 <= x <= x1 + 1.0):
                    continue
                gap = max(y0 - y, 0.0, y - y1)
                rated.append((gap, abs(x - (x0 + x1) / 2.0), candidate))
            rated.sort(key=lambda z: (z[0], z[1]))
            if not rated or (len(rated) > 1 and rated[1][0] - rated[0][0] <= 1e-9):
                raise SystemExit(f"no unique minimum-gap tuplet extent for {numeral['mark_id']}")
            gap, midpoint_delta, chosen = rated[0]
            note_columns = chosen["note_columns"]
            rests = chosen["rests"]
            out["tuplet_groups"].append(
                {
                    "tuplet_group_id": numeral["mark_id"].replace("tuplet_numeral_3", "group"),
                    "numeral_mark_id": numeral["mark_id"],
                    "numeral_origin_pt": [numeral["x_pt"], numeral["y_pt"]],
                    "extent_kind": chosen["extent_kind"],
                    "extent_bbox_pt": chosen["extent_bbox_pt"],
                    "bracket_id": chosen["bracket_id"],
                    "beam_component_ids": chosen["beam_component_ids"],
                    "beam_layer_counts": chosen["beam_layer_counts"],
                    "vertical_gap_pt": round(gap, 3),
                    "runner_up_gap_pt": round(rated[1][0], 3) if len(rated) > 1 else None,
                    "ambiguity_margin_pt": round(rated[1][0] - gap, 3) if len(rated) > 1 else None,
                    "horizontal_midpoint_delta_pt": round(midpoint_delta, 3),
                    "note_columns": note_columns,
                    "rests": rests,
                    "position_count": len(note_columns) + len(rests),
                    "semantic_status": "candidate_extent_only_ratio_timing_unresolved",
                }
            )

    # Drop transient context before deterministic serialisation.
    for out in out_by_key.values():
        del out["_all_page_systems"]

    systems = [out_by_key[key] for key in sorted(out_by_key)]
    flag_count = sum(len(s["flags"]) for s in systems)
    flag_notes = [
        (s["page"], s["system"], round(n["x_pt"], 2), round(n["y_pt"], 2), n["glyph"])
        for s in systems
        for f in s["flags"]
        for n in f["noteheads"]
    ]
    groups = [g for s in systems for g in s["tuplet_groups"]]
    result = {
        "schema": SCHEMA,
        "scope": (
            "Independent six-page Sor PDF geometry for crescent tips, beam/bracket "
            "tuplet candidates and single flag glyph attachment. Not a Score, "
            "complete rhythm, voice, tie/slur or tick-duration truth."
        ),
        "source_pdf_sha256": pdf_sha,
        "inputs": {
            "v22_rhythm_truth_sha256": sha(args.v22_truth),
            "v23_notation_truth_sha256": sha(args.v23_truth),
            "v22_audit_helper_sha256": sha(V22_AUDIT),
        },
        "counts": {
            "systems": len(systems),
            "crescent_arcs": sum(len(s["arcs"]) for s in systems),
            "crescent_tips": sum(len(s["arcs"]) for s in systems) * 2,
            "beam_components": sum(len(s["beam_components"]) for s in systems),
            "tuplet_brackets": sum(len(s["tuplet_brackets"]) for s in systems),
            "tuplet_groups": len(groups),
            "tuplet_group_extent_kinds": dict(
                sorted(collections.Counter(g["extent_kind"] for g in groups).items())
            ),
            "tuplet_group_note_columns": sum(len(g["note_columns"]) for g in groups),
            "tuplet_group_noteheads": sum(
                len(col["noteheads"]) for g in groups for col in g["note_columns"]
            ),
            "tuplet_group_rests": sum(len(g["rests"]) for g in groups),
            "tuplet_group_positions": sum(g["position_count"] for g in groups),
            "flag_glyphs": flag_count,
            "flag_glyphs_by_char": dict(
                sorted(collections.Counter(
                    f["char"] for s in systems for f in s["flags"]
                ).items())
            ),
            "flag_columns": sum(len({f["column_x_pt"] for f in s["flags"]}) for s in systems),
            "flagged_noteheads": len(flag_notes),
        },
        "glyph_provenance": glyph_provenance(doc),
        "method": (
            "Read-only PDF geometry.  Arc tips are the start/end of the first "
            "of three joined cubic path segments.  Beam components are the "
            "connected components of v22 black beam shapes sharing stems; "
            "tuplet brackets are thin black stroked polylines with two end "
            "hooks; bracket candidates join their one wholly enclosed beam "
            "component and aligned printed rest.  Each numeral-3 is assigned "
            "to the sole minimum vertical-gap extent whose horizontal span "
            "contains it.  Flags are Type3 j/J anchored at the stem y0/y1 and "
            "mapped through that stem to normal noteheads.  No raw detector "
            "candidate or class is read."
        ),
        "limits": [
            "Six already-seen Sor pages only; no blind or general-accuracy claim.",
            "v23 start_pt/end_pt are the same closure point; v24 tips come from the first cubic segment and v23 is unchanged.",
            "Arc tip to note-column projection is geometry only; tie vs slur, voice and onset/duration are not inferred.",
            "All 20 tuplet extents are candidate geometry only. Ratio, onset, tick duration and voice are not inferred from a numeral or beam count.",
            "The flag inventory is complete only for Type3 j/J in these six pages. j is up-stem and J is down-stem.",
            "No hollow-notehead glyph occurs in the six-page PDF music-font inventory; all zero-beam noteheads here use filled oe.",
        ],
        "systems": systems,
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
    print(
        f"arcs={result['counts']['crescent_arcs']} "
        f"groups={result['counts']['tuplet_groups']} "
        f"flags={flag_count} flagged_notes={len(flag_notes)} "
        f"beam_components={result['counts']['beam_components']}"
    )


if __name__ == "__main__":
    main()
