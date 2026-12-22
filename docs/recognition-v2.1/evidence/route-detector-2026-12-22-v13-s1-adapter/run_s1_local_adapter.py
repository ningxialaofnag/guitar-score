#!/usr/bin/env python3
"""S1 PageManifest/crops -> 2380px local-detector input -> frozen LineResult.

This is the first executable S1-to-local-detector adapter and remains a
research-host adapter, not a calibrated product S2 recognizer.

Inputs are the actual output layout of:
  recognition-cli prepare --input ... --all-pages --output-dir <s1-dir>

The v12 local detector expects the pixel scale of its research-only 2380px
wide system crops.  Feeding it S1's raw 600dpi crops directly changed the
detections (page 1: matched 165/173, recall 95.376%, precision 100%, 0 review),
so this adapter creates a 2380px-wide INTER_AREA copy for detection only.
The frozen LineResult still binds the ORIGINAL S1 crop SHA-256 and uses
normalized crop coordinates, which are invariant under this resize.

The output is a strict pitch-only milestone: clef/key/time and the single
measure bucket are explicit placeholders, rhythm/voice/text fields are null,
and review flags become per-event uncertainties.  It must not be reported as
full-field recognition, a calibrated correctness probability, or K1-K6.
"""
from __future__ import annotations

import argparse
import hashlib
import itertools
import json
import shutil
import subprocess
import sys
from pathlib import Path

import cv2
import numpy as np


LINE_RESULT_SCHEMA = "recognition.line_result/1.0"
MODEL_ID = "copisteria/copista-28m+v12-geometry"
MODEL_VERSION = "v12"
PROMPT_VERSION = "no-llm-prompt/v2.3-v12-s1-adapter"
DETECTOR_WIDTH = 2380
SYSTEM_WARNINGS = [
    "milestone_pitch_only",
    "pipeline_v2.3_v12_s1_adapter",
    "treble_only",
    "key_time_clef_placeholders_not_claims",
]


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def png_size(path: Path) -> tuple[int, int]:
    with path.open("rb") as fh:
        head = fh.read(24)
    if len(head) != 24 or head[:8] != b"\x89PNG\r\n\x1a\n" or head[12:16] != b"IHDR":
        raise ValueError(f"not a PNG: {path}")
    import struct

    w, h = struct.unpack(">II", head[16:24])
    if w <= 0 or h <= 0:
        raise ValueError(f"invalid PNG size {w}x{h}: {path}")
    return w, h


def pitch_parts(token: str) -> tuple[str, int, int]:
    import re

    m = re.fullmatch(r"([A-G])([#b]?)([0-9])", token)
    if not m:
        raise ValueError(f"not a printed pitch token: {token!r}")
    step, acc, octv = m.groups()
    return step, {"": 0, "#": 1, "b": -1}[acc], int(octv)


def blank_note() -> dict:
    return {
        "id": "", "kind": "note", "step": None, "alter": None, "octave": None,
        "duration": None, "type": None, "dots": 0, "rest": False, "grace": False,
        "voice": "unspecified", "staff": 1, "onset": None, "tie": None,
        "slur": None, "tuplet": None, "notehead": None, "finger_left": None,
        "finger_right": None, "tech": None, "bbox": [0, 0, 0, 0], "confidence": 0,
    }


def confidence_of(candidate: dict) -> float:
    raw = candidate.get("det_conf")
    if raw is None:
        # Morphology-only candidates have no detector score.  Do not invent one.
        return 0.0
    v = float(raw)
    if not (0.0 <= v <= 1.0):
        raise ValueError(f"detector confidence outside [0,1]: {raw!r}")
    return v


def normalized_bbox(raw_bbox: list[float], width: int, height: int) -> list[float]:
    if len(raw_bbox) != 4:
        raise ValueError(f"bbox must have four numbers: {raw_bbox!r}")
    x0, y0, x1, y1 = (float(v) for v in raw_bbox)
    if not all(np.isfinite([x0, y0, x1, y1])):
        raise ValueError(f"non-finite bbox: {raw_bbox!r}")
    # Detector boxes can touch or slightly cross a crop edge (D-047: three
    # note boxes on Leyenda s01 extend below the 136px detector crop). The
    # frozen schema only represents the visible crop [0,1], so clamp to the
    # image intersection, never extrapolate outside it or invent a box.
    vx0, vy0 = max(0.0, x0), max(0.0, y0)
    vx1, vy1 = min(float(width), x1), min(float(height), y1)
    if not (vx0 < vx1 and vy0 < vy1):
        raise ValueError(f"bbox {raw_bbox!r} does not intersect detector crop {width}x{height}")
    out = [
        round(vx0 / width, 6), round(vy0 / height, 6),
        round(vx1 / width, 6), round(vy1 / height, 6),
    ]
    if not (0 <= out[0] < out[2] <= 1 and 0 <= out[1] < out[3] <= 1):
        raise ValueError(f"invalid normalized bbox: {out!r}")
    return out


def find_five_staff_lines(gray: np.ndarray, spacing_hint: float) -> tuple[float, float]:
    """Find the five continuous staff-line bands in an upright S1 crop.

    S1 crops are already deskewed.  The five actual staff lines are the long
    dark bands that span almost the entire crop.  Beams and ledger-line stacks
    can also span a row, so accept a five-row combination only when its mean
    gap is close to the manifest lineSpacingPx; this failed for a naive
    top-five pick on p000-s04, which shifted every pitch by four semitones.

    S1 adds a horizontal page/clef indent before the staff starts.  On pages
    rasterized at the local detector's 2380px width that indent is a larger
    share of the crop than on the original 4885px research crops, so even a
    real staff line can cover slightly less than 95% of the whole crop.  The
    strict full-width threshold remains the primary rule.  Only when it yields
    no five-line grid, and the strongest row still spans at least 90% of the
    crop, also admit rows close to that strongest band.  The spacing/fit gates
    below still decide whether those rows are a staff.

    A page that is re-rasterized after an A4 PDF round-trip can have one
    anti-aliased staff line whose pixels are mostly 160..180 rather than
    <160 (D-100: the fifth line still spans 97.2% of the crop).  Only after
    both ordinary passes fail, retry once with that anti-alias ink band, using
    the same coverage, spacing, fit and score gates.

    In a real scan one outer staff line can be slightly weaker than the
    strongest line, so the 96.5% relative cut can omit it even though it still
    meets the absolute 90% coverage floor (D-050: four lower lines fit the
    spacing hint, the top line peaks at 90.7%).  If that relative pass finds no
    grid, retry at the absolute floor; the spacing, fit and score gates remain
    unchanged, and rows below 90% are never promoted.
    """
    h, w = gray.shape

    def fit_at_ink_limit(ink_limit: int) -> tuple[tuple[float, tuple[float, ...]] | None, list[float]]:
        row_dark = (gray < ink_limit).sum(axis=1).astype(np.float64) / float(w)

        def dark_band_centers(threshold: float) -> list[float]:
            strong = np.where(row_dark > threshold)[0]
            groups: list[list[int]] = []
            for y in strong:
                if groups and y - groups[-1][-1] <= 1:
                    groups[-1].append(int(y))
                else:
                    groups.append([int(y)])
            return [float(np.mean(g)) for g in groups]

        def best_grid(centers: list[float]) -> tuple[float, tuple[float, ...]] | None:
            candidates = []
            for c in itertools.combinations(centers, 5):
                gaps = [c[i + 1] - c[i] for i in range(4)]
                mean_gap = sum(gaps) / 4.0
                score = (
                    sum(abs(g - spacing_hint) for g in gaps)
                    + abs(mean_gap - spacing_hint) * 4.0
                )
                if abs(mean_gap - spacing_hint) <= 2.5 and max(abs(g - spacing_hint) for g in gaps) <= 7.0:
                    candidates.append((score, c))
            return min(candidates, key=lambda item: item[0]) if candidates else None

        centers = dark_band_centers(0.95)
        fitted = best_grid(centers)
        if fitted is None:
            strongest = float(row_dark.max()) if row_dark.size else 0.0
            if strongest >= 0.90:
                # Close to the strongest long-dark row, but never admit a page whose
                # best row covers less than 90% of the crop.
                adaptive = max(0.90, strongest * 0.965)
                if adaptive < 0.95:
                    centers = dark_band_centers(adaptive)
                    fitted = best_grid(centers)
                if fitted is None and adaptive > 0.90:
                    absolute = dark_band_centers(0.90)
                    candidate = best_grid(absolute)
                    if candidate is not None:
                        fitted, centers = candidate, absolute
        return fitted, centers

    fitted, centers = fit_at_ink_limit(160)
    if fitted is None:
        fitted, _ = fit_at_ink_limit(180)
    if fitted is None:
        raise ValueError(
            f"cannot find five regularly spaced staff lines; hint={spacing_hint}, "
            f"long-dark-row centers={centers}"
        )
    score, best = fitted
    if score > 24.0:
        raise ValueError(f"staff-line grid fit too poor: score={score:.2f}, centers={best}")
    return round(best[0], 3), round(best[-1], 3)


def load_manifests(s1_dir: Path, page_filter: set[int] | None) -> list[tuple[Path, dict]]:
    found = []
    for path in sorted((s1_dir / "manifests").glob("*/*.json")):
        m = json.loads(path.read_text(encoding="utf-8"))
        page = int(m["page_index"])
        if page_filter is not None and page + 1 not in page_filter:
            continue
        found.append((path, m))
    if not found:
        raise ValueError(f"no S1 manifests found under {s1_dir / 'manifests'}")
    found.sort(key=lambda item: int(item[1]["page_index"]))
    seen = set()
    for _, m in found:
        p = int(m["page_index"])
        if p in seen:
            raise ValueError(f"duplicate S1 page_index {p}")
        seen.add(p)
    return found


def prepare_norm_inputs(
    s1_dir: Path,
    work_dir: Path,
    manifests: list[tuple[Path, dict]],
) -> tuple[dict, dict]:
    """Write detector-scale PNG copies + meta.json; never touch S1 crops."""
    norm_dir = work_dir / "normalized-systems"
    if norm_dir.exists():
        shutil.rmtree(norm_dir)
    norm_dir.mkdir(parents=True)
    meta: dict[str, list[dict]] = {}
    report: dict = {"input_crops": [], "by_s1_page": {}, "by_detector_page": {}}
    for det_page, (manifest_path, m) in enumerate(manifests, 1):
        s1_page = int(m["page_index"])
        page_id = str(m["page_id"])
        if m.get("quality", {}).get("status") != "pass":
            raise ValueError(f"{page_id}: S1 status is not pass: {m.get('quality', {}).get('status')}")
        if m.get("no_staff") or not m.get("systems"):
            raise ValueError(f"{page_id}: S1 has no staff systems")
        rows = []
        report["by_s1_page"][page_id] = det_page
        report["by_detector_page"][str(det_page)] = page_id
        for system in m["systems"]:
            order = int(system["order"])
            sid = str(system["system_id"])
            expected_sid = f"{page_id}-s{order:02d}"
            if sid != expected_sid:
                raise ValueError(f"system_id {sid} != {expected_sid}")
            crop = (s1_dir / system["crop_ref"]).resolve()
            if not str(crop).startswith(str(s1_dir.resolve()) + "/"):
                raise ValueError(f"{sid}: crop_ref escapes S1 directory")
            if not crop.is_file():
                raise FileNotFoundError(crop)
            w, h = png_size(crop)
            if [w, h] != [int(v) for v in system["crop_size_px"]]:
                raise ValueError(f"{sid}: crop PNG size {w}x{h} != {system['crop_size_px']}")
            digest = sha256_file(crop)
            if digest != system["crop_sha256"]:
                raise ValueError(f"{sid}: crop SHA-256 differs from S1 manifest")
            gray = cv2.imread(str(crop), cv2.IMREAD_GRAYSCALE)
            if gray is None or gray.shape != (h, w):
                raise ValueError(f"{sid}: OpenCV decode failed or shape mismatch")
            staff_top, staff_bottom = find_five_staff_lines(gray, float(system["line_spacing_px"]))
            new_h = int(round(h * DETECTOR_WIDTH / float(w)))
            resized = cv2.resize(gray, (DETECTOR_WIDTH, new_h), interpolation=cv2.INTER_AREA)
            out_png = norm_dir / f"page-{det_page:02d}-sys{order}.png"
            cv2.imwrite(str(out_png), resized)
            scale = DETECTOR_WIDTH / float(w)
            row = {
                "sys": order,
                "top": 0,
                "bottom": new_h,
                "staff_top": round(staff_top * scale, 3),
                "staff_bottom": round(staff_bottom * scale, 3),
            }
            rows.append(row)
            report["input_crops"].append({
                "system_id": sid,
                "detector_page": det_page,
                "system_order": order,
                "original_size": [w, h],
                "detector_size": [DETECTOR_WIDTH, new_h],
                "s1_crop_sha256": digest,
                "detector_crop_sha256": sha256_file(out_png),
                "original_staff_top": staff_top,
                "original_staff_bottom": staff_bottom,
                "detector_staff_top": row["staff_top"],
                "detector_staff_bottom": row["staff_bottom"],
                "resize": "cv2.INTER_AREA",
            })
        meta[str(det_page)] = rows
    (norm_dir / "meta.json").write_text(json.dumps(meta, indent=1) + "\n", encoding="utf-8")
    report["detector_width"] = DETECTOR_WIDTH
    report["systems"] = len(report["input_crops"])
    report["manifest_files"] = [str(p) for p, _ in manifests]
    return meta, report


def run_detector(
    detector_runner: Path,
    norm_dir: Path,
    detector_out: Path,
    raw_dir: Path,
    pages: int,
    truth: Path | None,
    work_dir: Path,
) -> None:
    for path in (detector_out, raw_dir):
        if path.exists():
            shutil.rmtree(path)
    log_path = work_dir / "detector.log"
    # Passing a nonexistent --truth is deliberate: run_v12 only scores when
    # args.truth.exists(), so the adapter path never depends on ground truth.
    truth_arg = truth if truth is not None else (work_dir / "no-truth.json")
    cmd = [
        sys.executable, str(detector_runner),
        "--systems", str(norm_dir),
        "--out", str(detector_out),
        "--raw-dir", str(raw_dir),
        "--truth", str(truth_arg),
        "--pages", f"1-{pages}",
    ]
    with log_path.open("w", encoding="utf-8") as log:
        proc = subprocess.run(cmd, stdout=log, stderr=subprocess.STDOUT, text=True)
    if proc.returncode != 0:
        tail = log_path.read_text(encoding="utf-8", errors="replace")[-3000:]
        raise RuntimeError(f"detector runner failed ({proc.returncode}); log={log_path}\n{tail}")


def project_results(
    s1_dir: Path,
    out_dir: Path,
    manifests: list[tuple[Path, dict]],
    predictions: dict,
    meta: dict,
) -> dict:
    if predictions.get("schema") != "guitar-score.recognition.route-detector-v12.candidates/1":
        raise ValueError(f"unexpected detector predictions schema: {predictions.get('schema')!r}")
    line_dir = out_dir / "line-results"
    if line_dir.exists():
        shutil.rmtree(line_dir)
    line_dir.mkdir(parents=True)
    summaries: dict[str, dict] = {}
    for det_page, (_, m) in enumerate(manifests, 1):
        s1_page = int(m["page_index"])
        page_id = str(m["page_id"])
        pg = predictions["pages"].get(str(det_page))
        if pg is None:
            raise ValueError(f"detector output missing page {det_page}")
        expected_orders = [int(s["order"]) for s in m["systems"]]
        if [int(x) for x in pg["systems"]] != expected_orders:
            raise ValueError(f"{page_id}: detector systems {pg['systems']} != S1 {expected_orders}")
        for system in m["systems"]:
            order = int(system["order"])
            sid = str(system["system_id"])
            crop = s1_dir / system["crop_ref"]
            # The original 600dpi S1 crop is the identity anchor; the 2380px
            # detector copy is only a coordinate-identical normalized view.
            crop_sha = sha256_file(crop)
            if crop_sha != system["crop_sha256"]:
                raise ValueError(f"{sid}: S1 crop changed while adapting")
            w, h = [int(x) for x in system["crop_size_px"]]
            if png_size(crop) != (w, h):
                raise ValueError(f"{sid}: S1 crop dimensions changed")
            cands = [c for c in pg["candidates"] if int(c["system"]) == order]
            idx = [int(c["index"]) for c in cands]
            if idx != sorted(idx) or len(set(idx)) != len(idx):
                raise ValueError(f"{sid}: detector candidate indexes are not strictly increasing")
            det_page_h = next(row["bottom"] for row in meta[str(det_page)] if int(row["sys"]) == order)
            events = []
            uncertainties = []
            for i, c in enumerate(cands, 1):
                step, alter, octave = pitch_parts(c["pitch"])
                eid = f"n{i:03d}"
                det_page_w = DETECTOR_WIDTH
                # bbox from detector is in detector-resized pixel coordinates;
                # normalized coordinates are identical in the original crop.
                bbox = normalized_bbox(c["bbox"], det_page_w, det_page_h)
                event = blank_note()
                event.update({
                    "id": eid, "step": step, "alter": alter, "octave": octave,
                    "bbox": bbox, "confidence": confidence_of(c),
                })
                events.append(event)
                if c.get("review") is True:
                    flags = ",".join(c.get("flags", [])) or "unspecified"
                    uncertainties.append({
                        "id": f"u{i:03d}", "measure": 0, "event_id": eid,
                        "bbox": bbox, "reason": f"v12 review flag: {flags}",
                        "kind": "ambiguous",
                    })
            result = {
                "schema_version": LINE_RESULT_SCHEMA,
                "system_id": sid,
                "crop_sha256": crop_sha,
                "model_id": MODEL_ID,
                "model_version": MODEL_VERSION,
                "prompt_version": PROMPT_VERSION,
                "coordinate_space": "line_crop_normalized",
                "clef": {"sign": "G", "line": 2, "octave_change": 0},
                "key": {"fifths": 0, "mode": None},
                "time": {"beats": 4, "beat_type": 4},
                "measures": [{
                    "number": 0, "barline_end": "unknown", "attributes": None,
                    "events": events, "texts": [], "unknown_symbols": [],
                    "warnings": list(SYSTEM_WARNINGS),
                }],
                "uncertainties": uncertainties,
            }
            target = line_dir / f"{sid}.json"
            target.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
            summaries[sid] = {
                "page_index": s1_page,
                "detector_page": det_page,
                "events": len(events),
                "review_uncertainties": len(uncertainties),
                "crop_sha256": crop_sha,
                "detector_crop_size": [DETECTOR_WIDTH, det_page_h],
                "original_crop_size": [w, h],
            }
    return {"systems_written": len(summaries), "systems": summaries}


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--s1-dir", type=Path, required=True)
    ap.add_argument("--work-dir", type=Path, required=True)
    ap.add_argument("--out-dir", type=Path, required=True)
    ap.add_argument("--detector-runner", type=Path, required=True)
    ap.add_argument("--pages", default=None, help="1-based S1 PDF page filter, e.g. 1-15 or 1,3,5")
    ap.add_argument("--truth", type=Path, default=None)
    args = ap.parse_args()
    page_filter = None
    if args.pages:
        page_filter = set()
        for part in args.pages.split(","):
            if "-" in part:
                a, b = map(int, part.split("-", 1))
                page_filter.update(range(a, b + 1))
            else:
                page_filter.add(int(part))
    manifests = load_manifests(args.s1_dir, page_filter)
    args.work_dir.mkdir(parents=True, exist_ok=True)
    args.out_dir.mkdir(parents=True, exist_ok=True)
    _, norm_report = prepare_norm_inputs(args.s1_dir, args.work_dir, manifests)
    norm_dir = args.work_dir / "normalized-systems"
    detector_out = args.work_dir / "detector-out"
    raw_dir = args.work_dir / "detector-raw"
    run_detector(
        args.detector_runner, norm_dir, detector_out, raw_dir, len(manifests), args.truth, args.work_dir,
    )
    meta = json.loads((norm_dir / "meta.json").read_text(encoding="utf-8"))
    norm_report["meta"] = meta
    (args.out_dir / "normalization-report.json").write_text(
        json.dumps(norm_report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
    )
    predictions = json.loads((detector_out / "predictions.json").read_text(encoding="utf-8"))
    shutil.copy2(detector_out / "predictions.json", args.out_dir / "candidates.json")
    for name in ("summary.json", "timing.json"):
        if (detector_out / name).exists():
            shutil.copy2(detector_out / name, args.out_dir / name)
    projected = project_results(args.s1_dir, args.out_dir, manifests, predictions, meta)
    report = {
        "scope": (
            "S1 PageManifest/crop -> 2380px detector view -> v12 local pitch "
            "candidates -> frozen LineResult; research host adapter, pitch-only, "
            "not calibrated product S2 and not K1-K6"
        ),
        "s1_dir": str(args.s1_dir),
        "detector_input_width": DETECTOR_WIDTH,
        "systems_written": projected["systems_written"],
        "events_written": sum(v["events"] for v in projected["systems"].values()),
        "review_uncertainties": sum(v["review_uncertainties"] for v in projected["systems"].values()),
        "systems": projected["systems"],
        "limitations": [
            "confidence is detector-local det_conf, not calibrated correctness probability",
            "clef/key/time and measure number are explicit placeholders, not recognition claims",
            "rhythm/voice/text/tie/slur/tuplet/fingering/tech fields are explicit nulls/placeholders",
            "input is sharp printed score; scanned/skewed/shadowed/photographed pages not validated",
            "model weights and Copisteria runtime are external to this repository",
        ],
    }
    (args.out_dir / "adapter-report.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
    )
    print(json.dumps({
        "systems_written": report["systems_written"],
        "events_written": report["events_written"],
        "review_uncertainties": report["review_uncertainties"],
        "out_dir": str(args.out_dir),
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
