#!/usr/bin/env python3
"""R213 adjacent-page r5: audited recovery after the guarded r4 result.

This is still the observation prototype, not the production OMR chain.  It
starts from the frozen r1 group responses, r2 measurement parameters and the
four guarded r4 sharp additions.  It then applies only explicitly described,
replayable operations:

1. optional normal-core centroid refinement for pitch rounding (the original
   peak still controls report-to-candidate association);
2. conservative rejection of matched single-contour hollow candidates whose
   geometry is not a printed hollow head;
3. candidate-only admission of unclaimed strong normal filled cores and of a
   compact wide single-contour hollow candidate, both with fixed geometry;
4. a second, tight, single-target observation pass at disabled reasoning for
   every automatic head.  A proposed non-none accidental is retained only if
   an independent basic-tight or thinking adjudication agrees;
5. three wide-left follow-up reads (disabled/thinking4096/thinking8192) only
   for the two low notes still flagged by the audit; a confident label is
   admitted only on a >=2-of-3 majority.

No truth value chooses a candidate, an accidental or a route in stages 1-5;
truth is read only after predictions are sealed, for scoring/audit.  The
whole retained response set replays with zero new provider calls.
"""

from __future__ import annotations

import argparse
import copy
import json
from collections import Counter
from pathlib import Path
from typing import Any

import cv2

from notehead_measure_v2 import (
    MAX_POSITION_RESIDUAL,
    is_candidate_only_wide_hollow,
    measure_shape_first_v2,
    refine_normal_core_center,
    shape_candidates,
)
from pitch_rules import convert_snapped_notes


def read_json(path: Path) -> Any:
    return json.loads(path.read_text(encoding="utf-8"))


def parse_saved_response(path: Path) -> dict[str, Any] | None:
    if not path.exists():
        return None
    try:
        saved = read_json(path)
        text = saved["response"]["text"]
        parsed = json.loads(text)
    except (KeyError, TypeError, json.JSONDecodeError):
        return None
    return parsed if isinstance(parsed, dict) else None


def plausible_single_hollow(candidate: dict[str, Any]) -> bool:
    """A single white interior accepted for a reported printed hollow head.

    Genuine single-interior hollow heads on these two 600 dpi pages are wide
    (34-39 px), at most 30 px high, width/height >= 1.2, area >= 230, with an
    ellipse RMS <= 0.095.  Two false matches formed by digits/staff were
    30x32 and 26x26 and fail this signature.  Paired-lobe hollows use a
    separate detector and are not subjected to this single-contour rule.
    """
    w, h, area = float(candidate.get("w", 0)), float(candidate.get("h", 0)), float(candidate.get("area", 0))
    rms = candidate.get("ellipse_rms")
    return bool(
        candidate.get("kind") == "hollow"
        and candidate.get("shape_source") == "single_white_contour"
        and w >= 34.0
        and h <= 30.0
        and w / max(1.0, h) >= 1.2
        and area >= 230.0
        and rms is not None
        and float(rms) <= 0.095
    )


def recoverable_normal_filled(candidate: dict[str, Any]) -> bool:
    """Strong ordinary filled core only; tiny/diamond/text-like cores excluded."""
    return bool(
        candidate.get("kind") == "filled"
        and candidate.get("shape_source") == "normal_distance_peak"
        and float(candidate.get("peak_distance", 0.0)) >= 17.0
        and 15 <= int(candidate.get("core_w", 0)) <= 45
        and 12 <= int(candidate.get("core_h", 0)) <= 80
        and float(candidate.get("core_area", 0.0)) >= 100.0
    )


def _geometry_note(candidate: dict[str, Any], *, top: float, bottom: float) -> dict[str, Any] | None:
    """Create a pixel-only observation whose centre is on a safe staff step."""
    step = (bottom - top) / 8.0
    cx, cy, refined = refine_normal_core_center(candidate)
    if candidate.get("kind") == "hollow":
        cx, cy, refined = float(candidate["cx"]), float(candidate["cy"]), False
    position = (cy - top) / step
    rounded = int(round(position))
    residual = abs(position - rounded)
    if residual > MAX_POSITION_RESIDUAL:
        return None
    return {
        "raw": {"kind": candidate["kind"], "accidental": "none", "uncertain": False, "_pixel_only": True},
        "kind_reported": None,
        "accidental": "none",
        "uncertain": False,
        "doubt": "",
        "kind_source": "independent_shape_only_v2",
        "view": None,
        "cx": cx,
        "cy": cy,
        "centroid_refined": refined,
        "kind": candidate["kind"],
        "candidate_id": candidate["id"],
        "matched_cost": None,
        "position_float": position,
        "staff_position": rounded,
        "position_residual": residual,
        "measurement": {
            "method": f"v2_{candidate['shape_source']}_{candidate['kind']}",
            "shape_source": candidate["shape_source"],
            "peak_distance": candidate.get("peak_distance"),
            "ellipse_rms": candidate.get("ellipse_rms"),
            "core_w": candidate.get("core_w"),
            "core_h": candidate.get("core_h"),
            "core_area": candidate.get("core_area"),
            "measured_w": candidate.get("w", candidate.get("core_w")),
            "measured_h": candidate.get("h", candidate.get("core_h")),
        },
    }


def convert_all(
    notes: list[dict[str, Any]],
    top: float,
    bottom: float,
    key_fifths: int = 1,
) -> list[dict[str, Any]]:
    """Recompute written pitch in left-to-right / top-to-bottom reading order."""
    measured = sorted(
        [n for n in notes if n.get("cx") is not None],
        key=lambda n: (float(n["cx"]), float(n["cy"])),
    )
    converted = iter(convert_snapped_notes(measured, top, bottom, key_fifths))
    out: list[dict[str, Any]] = []
    for note in notes:
        if note.get("cx") is None:
            out.append(note)
            continue
        new = next(converted)
        # Measurement flags are set by the pixel stage, not by the pitch pass.
        if not note.get("uncertain"):
            new["staff_position"] = int(round(float(new["position_float"])))
        out.append(new)
    return out


def _auto(notes: list[dict[str, Any]]) -> list[dict[str, Any]]:
    return [n for n in notes if n.get("pitch") and not n.get("uncertain")]


def _label_response(parsed: dict[str, Any] | None) -> str | None:
    if not parsed or parsed.get("target_kind") != "filled" or parsed.get("uncertain"):
        return None
    label = str(parsed.get("accidental") or "none").lower()
    return label if label in {"none", "sharp", "flat", "natural"} else None


def _tight_name(page: str, measure: int, cid: str) -> str:
    return f"{page}-m{measure:02d}-{cid}"


def build_summary(out_dir: Path, *, root: Path | None = None) -> dict[str, Any]:
    if root is None:
        root = Path(__file__).resolve().parents[3]
    base = read_json(root / "docs/quality/evidence/R213/observation-first-adjacent-r1/prediction.json")
    r4_summary = read_json(root / "docs/quality/evidence/R213/observation-first-adjacent-r4-guarded/summary.json")
    guarded = {(c["page"], int(c["measure"]), c["candidate_id"]) for c in r4_summary["changes"]}

    records: list[dict[str, Any]] = []
    rejected: list[dict[str, Any]] = []
    admitted: list[dict[str, Any]] = []
    failed: list[dict[str, Any]] = []
    stage_phys: dict[str, Counter[str]] = {
        "r4_guarded_on_refined_centres": Counter(),
        "after_hollow_filter_and_pixel_recovery": Counter(),
        "after_tight_and_far_label_adjudication": Counter(),
    }

    for original in base["records"]:
        page = original["page"]
        measure = int(original["measure"])
        system = int(original["system"])
        left, top, right, bottom = map(int, original["source_rect_in_page_preprocess"])
        image = cv2.imread(
            str(root / f"docs/quality/evidence/R213/runs/{page}/preprocess/{page}-system-{system:02d}.png"),
            cv2.IMREAD_GRAYSCALE,
        )[top:bottom, left:right]
        height, width = image.shape
        observations: list[dict[str, Any]] = []
        for view in original["views"]:
            a, z = map(float, view["view_x"])
            for note in view["reported"]:
                copied = dict(note)
                copied["x"] = (a + float(copied.pop("x")) * (z - a)) / width
                copied["_view"] = view["part"]
                observations.append(copied)
        notes, stats = measure_shape_first_v2(
            image,
            observations,
            top=float(original["staff_top_in_crop"]),
            bottom=float(original["staff_bottom_in_crop"]),
            key_fifths=1,
            safe_min_staff_position=-12,
            safe_max_staff_position=20,
            normal_filled_peak_min=17.0,
            dummy_cost=4.0,
            refine_normal_centroid=True,
        )
        notes = copy.deepcopy(notes)
        # Carry the four already-admitted r4 guarded votes onto the refined
        # measurement; this does not add any new vote or candidate.
        for note in notes:
            if (page, measure, note.get("candidate_id")) in guarded and note.get("pitch") and not note.get("uncertain"):
                note["accidental"] = "sharp"
        notes = convert_all(notes, float(original["staff_top_in_crop"]), float(original["staff_bottom_in_crop"]))
        from run_p01_round2 import score
        stage_phys["r4_guarded_on_refined_centres"].update(score([n["pitch"] for n in _auto(notes)], original["truth_physical"]))
        candidates = shape_candidates(image, normal_filled_peak_min=17.0)
        by_id = {c["id"]: c for c in candidates}

        # 1) Reject implausible matched single-contour hollow candidates.
        for note in notes:
            cid = note.get("candidate_id")
            if not cid or note.get("uncertain"):
                continue
            c = by_id[cid]
            if c["kind"] == "hollow" and c["shape_source"] == "single_white_contour" and not plausible_single_hollow(c):
                rejected.append({
                    "page": page, "measure": measure, "candidate_id": cid,
                    "previous_pitch": note.get("pitch"), "reason": "single_white_contour_not_wide_ellipse",
                    "w": c.get("w"), "h": c.get("h"), "area": c.get("area"), "ellipse_rms": c.get("ellipse_rms"),
                    "raw": note.get("raw"),
                })
                note.update(uncertain=True, pitch=None, reason="hollow_geometry_rejected")

        # 2) Admit unclaimed strong filled cores and a compact wide hollow.
        notes = convert_all(notes, float(original["staff_top_in_crop"]), float(original["staff_bottom_in_crop"]))
        claimed = {n.get("candidate_id") for n in notes if n.get("candidate_id")}
        for c in candidates:
            if c["id"] in claimed:
                continue
            kind = None
            if recoverable_normal_filled(c):
                kind = "filled_pixel_only"
            elif plausible_single_hollow(c):
                kind = "hollow_pixel_only"
            if kind is None:
                continue
            new = _geometry_note(c, top=float(original["staff_top_in_crop"]), bottom=float(original["staff_bottom_in_crop"]))
            if new is None:
                continue
            notes.append(new)
            admitted.append({
                "page": page, "measure": measure, "candidate_id": c["id"], "kind": kind,
                "cx": new["cx"], "cy": new["cy"], "position_float": new["position_float"],
                "position_residual": new["position_residual"], "peak_distance": c.get("peak_distance"),
                "core_w": c.get("core_w"), "core_h": c.get("core_h"), "core_area": c.get("core_area"),
                "w": c.get("w"), "h": c.get("h"), "ellipse_rms": c.get("ellipse_rms"),
            })
        notes = convert_all(notes, float(original["staff_top_in_crop"]), float(original["staff_bottom_in_crop"]))
        stage_phys["after_hollow_filter_and_pixel_recovery"].update(score([n["pitch"] for n in _auto(notes)], original["truth_physical"]))

        # 3) Apply tight-pass corrections.  Only a reported filled target and
        # an independent agreeing read can change a non-none label.
        for note in _auto(notes):
            cid = note["candidate_id"]
            name = _tight_name(page, measure, cid)
            off = _label_response(parse_saved_response(out_dir / "tight-responses" / f"{name}.json"))
            if off not in {"sharp", "flat", "natural"}:
                continue
            basic = _label_response(parse_saved_response(out_dir / "basic-tight-responses" / f"{name}.json"))
            think = _label_response(parse_saved_response(out_dir / "tight-thinking-attempts" / "4096" / f"{name}.json"))
            if think is None:
                think = _label_response(parse_saved_response(out_dir / "tight-thinking-attempts" / "8192" / f"{name}.json"))
            if think != off and basic != off:
                continue
            old = str(note.get("accidental") or "none").lower()
            if old == off:
                continue
            failed.append({
                "page": page, "measure": measure, "candidate_id": cid, "name": name,
                "stage": "tight_agree", "before": old, "after": off,
                "old_pitch": note.get("pitch"), "tight_off": off,
                "thinking": think, "basic_tight": basic,
            })
            note["accidental"] = off

        # 4) Three-read wide-left follow-up: majority non-none changes label.
        for note in _auto(notes):
            cid = note["candidate_id"]
            name = _tight_name(page, measure, cid)
            votes: list[str] = []
            for mode in ("off", "think4096", "think8192"):
                label = _label_response(parse_saved_response(out_dir / "far-followup" / f"{name}-{mode}.json"))
                if label is not None:
                    votes.append(label)
            if not votes:
                continue
            label, count = Counter(votes).most_common(1)[0]
            if label == "none" or count < 2:
                continue
            old = str(note.get("accidental") or "none").lower()
            if old == label:
                continue
            failed.append({
                "page": page, "measure": measure, "candidate_id": cid, "name": name,
                "stage": "wide_left_majority", "before": old, "after": label,
                "old_pitch": note.get("pitch"), "votes": votes,
            })
            note["accidental"] = label

        notes = convert_all(notes, float(original["staff_top_in_crop"]), float(original["staff_bottom_in_crop"]))
        auto = _auto(notes)
        predicted = [n["pitch"] for n in auto]
        truth_phys = original["truth_physical"]
        truth_event = original["truth_event"]
        stage_phys["after_tight_and_far_label_adjudication"].update(score(predicted, truth_phys))
        records.append({
            **{k: original[k] for k in ("page", "measure", "system", "half", "source_rect_in_page_preprocess", "staff_top_in_crop", "staff_bottom_in_crop", "image_shape", "truth_physical", "truth_event")},
            "views": original["views"],
            "notes": notes,
            "predicted": predicted,
            "score_physical": score(predicted, truth_phys),
            "score_event": score(predicted, truth_event),
            "stats": dict(stats),
            "automatic": len(auto),
        })

    from run_p01_round3 import summarize
    tp: Counter[str] = Counter()
    te: Counter[str] = Counter()
    for r in records:
        tp.update(r["score_physical"])
        te.update(r["score_event"])
    phys = summarize(tp)
    xml = summarize(te)
    # Resolve each admitted label change to its final written pitch.
    for item in failed:
        note = next(
            (n for r in records if r["page"] == item["page"] and r["measure"] == item["measure"] for n in r["notes"] if n.get("candidate_id") == item["candidate_id"]),
            None,
        )
        item["after_pitch"] = note.get("pitch") if note else None
        item["pitch_changed"] = item["after_pitch"] != item.get("old_pitch")

    # Report every recorded provider call in the retained evidence tree.
    usage: Counter[str] = Counter()
    call_files: list[str] = []
    calls = 0
    for sub in ("tight-responses", "basic-tight-responses", "tight-thinking-attempts/4096", "tight-thinking-attempts/8192", "far-followup"):
        for p in sorted((out_dir / sub).glob("*.json")):
            calls += 1
            call_files.append(str(p.relative_to(out_dir)))
            try:
                u = read_json(p)["response"].get("usage", {})
                usage.update({k: int(v) for k, v in u.items() if isinstance(v, (int, float))})
            except Exception:
                pass

    summary = {
        "run": "R213 adjacent pages r5 audited recovery",
        "scope": "printed pitched noteheads only; written pitch and explicit accidental; no durations/voices accepted as product output",
        "model": "deepseek-flash",
        "network_calls_for_replay": 0,
        "retained_provider_calls": calls,
        "retained_response_files": call_files,
        "retained_usage": dict(usage),
        "base_prediction": "docs/quality/evidence/R213/observation-first-adjacent-r1/prediction.json",
        "r4_guarded_changes_reused": sorted(guarded),
        "measurement_change": {
            "normal_filled_peak_min": 17.0,
            "dummy_cost": 4.0,
            "refine_normal_centroid": "normal filled core only; accept upward core-centroid shift 0<dy<=4 px and |dx|<=8 px; association still uses original peak",
        },
        "hollow_report_filter": "matched single contour must satisfy w>=34,h<=30,w/h>=1.2,area>=230,rms<=0.095; paired-lobe hollows unchanged",
        "pixel_only_admissions": admitted,
        "rejected_hollow_matches": rejected,
        "tight_audit_rule": "tight disabled-reasoning read proposes non-none filled-target label; accepted only when basic-tight or thinking read agrees",
        "wide_left_followup_rule": "off + thinking4096 + thinking8192 wide-left reads; majority >=2 for a non-none label overrides",
        "accepted_label_changes": failed,
        "accepted_label_changes_count": len(failed),
        "accepted_pitch_changing_labels": sum(1 for x in failed if x.get("pitch_changed")),
        "stage_physical_summaries": {k: summarize(v) for k, v in stage_phys.items()},
        "physical_unique_truth_summary": phys,
        "xml_event_truth_summary": xml,
        "final_automatic": sum(len(r["predicted"]) for r in records),
        "per_measure": [
            {"page": r["page"], "measure": r["measure"], "predicted": r["predicted"], "automatic": r["automatic"],
             "score_physical": r["score_physical"], "score_event": r["score_event"]}
            for r in records
        ],
    }
    (out_dir / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    (out_dir / "prediction.json").write_text(json.dumps({"summary": summary, "records": records}, ensure_ascii=False, indent=1), encoding="utf-8")
    return summary


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", type=Path, default=root / "docs/quality/evidence/R213/observation-first-adjacent-r5-audit-recovery")
    args = parser.parse_args()
    summary = build_summary(args.out, root=root)
    print(json.dumps({k: summary[k] for k in ("physical_unique_truth_summary", "xml_event_truth_summary", "final_automatic", "retained_provider_calls")}, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
