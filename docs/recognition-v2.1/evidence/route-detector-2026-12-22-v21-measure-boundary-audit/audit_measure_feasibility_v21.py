#!/usr/bin/env python3
"""Compare raw local-detector barlines to independent vector-stroke truth.

Python standard library only.  Reads the committed v20 raw-field snapshot,
v12 predictions/truth-details, and the v21 vector-barline truth JSON.
This is a research feasibility audit (V21-203 prerequisite), not an S3/S5
integration and not a product recognition result.  It writes no LineResult.
"""
from __future__ import annotations

import argparse
import collections
import difflib
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
SNAP = EV / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-snapshot.json"
PRED = EV / "route-detector-2026-12-22-v12/sor-final/predictions.json"
TRUTH_DETAILS = EV / "route-detector-2026-12-22-v12/sor-final/truth-details.json"
TRUTH_JSON = EV / "route-detector-2026-12-22-v12/sor-final/truth.json"
MEASURE_TRUTH = HERE / "sor-measure-truth.json"
AUDIT_SCHEMA = "guitar-score.recognition.v21.measure-feasibility-audit/1"
BOUNDARY_GROUP_GAP_PT = 8.0
BOUNDARY_MATCH_TOL_PT = 8.0
THRESHOLD_SWEEP = (0.0, 0.3, 0.4, 0.5, 0.6)


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def groups(values: list[float], gap: float) -> list[list[float]]:
    out: list[list[float]] = []
    for x in sorted(values):
        if out and x - out[-1][-1] <= gap:
            out[-1].append(float(x))
        else:
            out.append([float(x)])
    return out


def boundary_representatives(groups_: list[list[float]]) -> list[float]:
    # The leftmost vertical stroke is the conventional barline edge.  All
    # members of a repeat/double-bar group are kept in the audit detail.
    return [min(g) for g in groups_]


def nearest_match(truth: list[float], raw: list[float], tol: float) -> tuple[int, int, int, list[tuple[float, float]]]:
    used: set[int] = set()
    pairs: list[tuple[float, float]] = []
    for t in truth:
        cand = [i for i, x in enumerate(raw) if i not in used and abs(x - t) <= tol]
        if cand:
            i = min(cand, key=lambda j: abs(raw[j] - t))
            used.add(i)
            pairs.append((t, raw[i]))
    matched = len(pairs)
    return matched, len(truth) - matched, len(raw) - matched, pairs


def raw_bar_centers(raw_rows: list[dict], conf_min: float, px_per_pt: float) -> list[float]:
    kept: list[float] = []
    seen: list[float] = []
    for d in raw_rows:
        if not str(d["cls"]).startswith("barLine") or float(d["conf"]) < conf_min:
            continue
        x0, y0, x1, y1 = d["xyxy"]
        cx = (x0 + x1) / 2.0
        if y1 - y0 > 20 and not any(abs(cx - old) < 3 for old in seen):
            seen.append(cx)
            kept.append(cx / px_per_pt)
    return sorted(kept)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--snapshot", type=Path, default=SNAP)
    ap.add_argument("--measure-truth", type=Path, default=MEASURE_TRUTH)
    ap.add_argument("--out", type=Path, default=HERE / "measure-feasibility-audit.json")
    args = ap.parse_args()

    snap = json.loads(args.snapshot.read_text())
    mt = json.loads(args.measure_truth.read_text())
    pred = json.loads(PRED.read_text())
    details = json.loads(TRUTH_DETAILS.read_text())
    truth_flat = json.loads(TRUTH_JSON.read_text())
    if mt["schema"] != "guitar-score.recognition.v21.measure-truth/1":
        raise SystemExit("wrong measure-truth schema")
    if snap["schema"] != "guitar-score.recognition.v20.raw-field-snapshot/1":
        raise SystemExit("wrong raw snapshot schema")

    truth_by_key = {
        (int(page["page"]), int(sys["system"])): (page, sys)
        for page in mt["pages"] for sys in page["systems"]
    }
    snap_by_key = {(int(s["page"]), int(s["system"])): s for s in snap["systems"]}
    if set(truth_by_key) != set(snap_by_key):
        raise SystemExit("truth/snapshot system sets differ")

    # Baseline: all raw barLine rows (v12 style, no confidence gate).
    base_boundary_total = base_matched = base_fp = base_fn = 0
    base_index_total = base_index_ok = 0
    per_system = []
    mismatch_details = []
    for key in sorted(truth_by_key):
        page, ts = truth_by_key[key]
        rs = snap_by_key[key]
        pg, si = key
        scale = float(page["raw_px_per_pdf_pt"])
        tgroups = groups([float(x) for x in ts["barline_vertical_stroke_x_pt"]], BOUNDARY_GROUP_GAP_PT)
        tbound = boundary_representatives(tgroups)
        raw_points = raw_bar_centers(rs["detections"], 0.0, scale)
        rgroups = groups(raw_points, BOUNDARY_GROUP_GAP_PT)
        rbound = boundary_representatives(rgroups)
        matched, fn, fp, pairs = nearest_match(tbound, rbound, BOUNDARY_MATCH_TOL_PT)
        base_boundary_total += len(tbound)
        base_matched += matched
        base_fn += fn
        base_fp += fp

        tn = [n for n in details[str(pg)] if int(n["sys"]) == si]
        ps = [c for c in pred["pages"][str(pg)]["candidates"] if int(c["system"]) == si]
        sm = difflib.SequenceMatcher(None, [n["pitch"] for n in tn], [p["pitch"] for p in ps], autojunk=False)
        sys_total = sys_ok = 0
        for a, b, n in sm.get_matching_blocks():
            for k in range(n):
                t = tn[a + k]
                p = ps[b + k]
                sys_total += 1
                base_index_total += 1
                truth_bucket = sum(1 for c in tbound if c < float(t["x"]))
                pred_bucket = sum(1 for c in rbound if c < float(p["x"]) / scale)
                if truth_bucket == pred_bucket:
                    sys_ok += 1
                    base_index_ok += 1
                else:
                    mismatch_details.append({
                        "page": pg, "system": si,
                        "truth_note_index_within_system": a + k,
                        "pred_note_index_within_system": b + k,
                        "pitch": t["pitch"],
                        "truth_bucket": truth_bucket, "pred_bucket": pred_bucket,
                    })
        per_system.append({
            "page": pg, "system": si, "system_id": f"p{pg - 1:03d}-s{si:02d}",
            "truth_vector_barlines": len(ts["barline_vertical_stroke_x_pt"]),
            "truth_boundary_groups": len(tbound),
            "truth_boundary_group_min_x_pt": [round(x, 3) for x in tbound],
            "raw_barline_centers_pt_all": [round(x, 3) for x in raw_points],
            "raw_boundary_groups_all": len(rbound),
            "baseline_boundary_matched": matched,
            "baseline_boundary_fn": fn, "baseline_boundary_fp": fp,
            "matched_pitch_pairs": sys_total,
            "matched_pitch_pairs_with_same_measure_index": sys_ok,
            "truth_note_inside_group_stroke_span": sum(
                1 for t in tn for g in tgroups if min(g) < float(t["x"]) < max(g)
            ),
        })
    if base_index_total != 1100:
        raise SystemExit(f"unexpected exact-pitch aligned pairs: {base_index_total}")

    sweep = []
    for threshold in THRESHOLD_SWEEP:
        total_truth = matched_b = fp = fn = idx_total = idx_ok = buckets_total = 0
        empty_buckets = 0
        after_last = 0
        bad_systems = []
        for key in sorted(truth_by_key):
            page, ts = truth_by_key[key]
            rs = snap_by_key[key]
            pg, si = key
            scale = float(page["raw_px_per_pdf_pt"])
            tb = boundary_representatives(groups([float(x) for x in ts["barline_vertical_stroke_x_pt"]], BOUNDARY_GROUP_GAP_PT))
            raw_points = raw_bar_centers(rs["detections"], threshold, scale)
            rb = boundary_representatives(groups(raw_points, BOUNDARY_GROUP_GAP_PT))
            m, f_n, f_p, _ = nearest_match(tb, rb, BOUNDARY_MATCH_TOL_PT)
            total_truth += len(tb)
            matched_b += m
            fn += f_n
            fp += f_p
            buckets_total += len(rb)
            ps = [c for c in pred["pages"][str(pg)]["candidates"] if int(c["system"]) == si]
            seg = [0] * len(rb)
            for p in ps:
                k = sum(1 for c in rb if c < float(p["x"]) / scale)
                if k >= len(rb):
                    after_last += 1
                else:
                    seg[k] += 1
            empty_buckets += sum(1 for n in seg if n == 0)
            tn = [n for n in details[str(pg)] if int(n["sys"]) == si]
            sm = difflib.SequenceMatcher(None, [n["pitch"] for n in tn], [p["pitch"] for p in ps], autojunk=False)
            st = so = 0
            for a, b, n in sm.get_matching_blocks():
                for k in range(n):
                    t = tn[a + k]
                    p = ps[b + k]
                    ti = sum(1 for c in tb if c < float(t["x"]))
                    pi = sum(1 for c in rb if c < float(p["x"]) / scale)
                    st += 1
                    so += int(ti == pi)
            idx_total += st
            idx_ok += so
            if so != st or f_p or f_n:
                bad_systems.append({
                    "page": pg, "system": si,
                    "boundary_matched": m, "boundary_fp": f_p, "boundary_fn": f_n,
                    "matched_pitch_pairs": st, "same_measure_index": so,
                    "raw_groups": len(rb), "truth_groups": len(tb),
                    "empty_buckets": sum(1 for z in seg if z == 0),
                })
        sweep.append({
            "raw_barline_conf_min": threshold,
            "truth_boundaries": total_truth,
            "raw_boundary_groups": sum(len(groups(raw_bar_centers(snap_by_key[k]["detections"], threshold, float(truth_by_key[k][0]["raw_px_per_pdf_pt"])), BOUNDARY_GROUP_GAP_PT)) for k in sorted(truth_by_key)),
            "boundary_matched": matched_b, "boundary_fp": fp, "boundary_fn": fn,
            "raw_measure_buckets": buckets_total,
            "empty_raw_buckets_for_final_pitch_events": empty_buckets,
            "final_pitch_events_after_last_boundary": after_last,
            "matched_pitch_pairs": idx_total,
            "matched_pitch_pairs_same_measure_index": idx_ok,
            "matched_pitch_pair_same_measure_index_pct": round(100.0 * idx_ok / idx_total, 3) if idx_total else None,
            "systems_with_boundary_or_bucket_difference": bad_systems,
        })

    baseline = next(x for x in sweep if x["raw_barline_conf_min"] == 0.0)
    candidate = next(x for x in sweep if x["raw_barline_conf_min"] == 0.5)
    result = {
        "schema": AUDIT_SCHEMA,
        "scope": (
            "Research feasibility audit for V21-203 measure-boundary candidates only. "
            "No LineResult/Score/MusicXML/evidence is written. No accuracy claim for rhythm, voice, rests or K1-K6."
        ),
        "inputs": {
            "raw_snapshot": str(args.snapshot.relative_to(REPO)),
            "raw_snapshot_sha256": sha(args.snapshot),
            "measure_truth": str(args.measure_truth.relative_to(REPO)),
            "measure_truth_sha256": sha(args.measure_truth),
            "source_pdf_sha256": mt["source_pdf_sha256"],
            "predictions_sha256": sha(PRED),
            "truth_details_sha256": sha(TRUTH_DETAILS),
            "truth_sha256": sha(TRUTH_JSON),
        },
        "method": {
            "coordinate_alignment": "raw system x / raw_px_per_pdf_pt = PDF points; v12 prep raster width is 2380 px",
            "truth_boundary_group_gap_pt": BOUNDARY_GROUP_GAP_PT,
            "boundary_match_tolerance_pt": BOUNDARY_MATCH_TOL_PT,
            "group_representative": "leftmost vertical stroke of group",
            "raw_barline_filter": "barLine* class; adaptive box height >20 px; dedupe centers within 3 px; conf_min sweep",
            "pitch_alignment": "difflib.SequenceMatcher exact pitch blocks per system; 1100 pairs equal v12 matched count",
            "measure_index": "number of boundary group representatives with x < event x; 0-based",
        },
        "summary": {
            "systems": len(per_system),
            "truth_vector_barlines": sum(len(s["barline_vertical_stroke_x_pt"]) for p in mt["pages"] for s in p["systems"]),
            "truth_boundary_groups_all": sum(x["truth_boundary_groups"] for x in per_system),
            "final_pitch_events": sum(int(v["candidate_count"]) for v in pred["pages"].values()),
            "pitch_truth_events": sum(len(v) for v in truth_flat.values()),
            "matched_pitch_pairs": base_index_total,
            "baseline_all_barline_conf_no_filter": baseline,
            "candidate_existing_0_5_conf_gate": candidate,
            "baseline_measure_index_errors": mismatch_details,
        },
        "threshold_sweep": sweep,
        "per_system": per_system,
        "limits": [
            "The six pages are already-seen Sor validation pages, not a fresh blind set or a full book.",
            "Vector-stroke truth is independent of detector pixels but covers barline x only; no durations, voices, rests or tuplets were verified.",
            "The 0.5 gate is an existing convention already used in v12 for accidentals/key signatures; the sweep is diagnostic, not a tuned product threshold or a fix.",
            "Only 1100 of 1108 final pitch events align to the 1107 truth pitches; 8 events/buckets are not compared by this metric.",
            "Empty raw buckets count reaches 8 even in the matched-boundary case; this audit does not claim those measures are absent.",
            "No frozen contract, detector/v12 bridge, product code, S1-S5 implementation, Score, AcceptedPage or RecognitionEvidence was changed or produced.",
        ],
    }
    args.out.write_text(json.dumps(result, ensure_ascii=False, sort_keys=True, indent=2) + "\n")
    print(f"systems={len(per_system)} truth_barlines={result['summary']['truth_vector_barlines']} "
          f"truth_groups={result['summary']['truth_boundary_groups_all']} matched_pairs={base_index_total}")
    print("baseline", {k: baseline[k] for k in ("boundary_matched", "boundary_fp", "boundary_fn", "matched_pitch_pairs_same_measure_index")})
    print("conf0.5", {k: candidate[k] for k in ("boundary_matched", "boundary_fp", "boundary_fn", "matched_pitch_pairs_same_measure_index", "empty_raw_buckets_for_final_pitch_events")})


if __name__ == "__main__":
    main()
