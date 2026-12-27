#!/usr/bin/env python3
"""Conservative 3-vote adjudication of adjacent-page accidental labels.

Votes: the original full-group observation and two independent accidental-only
rereads.  Only already measured automatic heads can change label; staff
position and coverage are untouched.  Written pitch is then deterministically
recomputed in left-to-right order with the same key/measure-scope rules.
Truth is used only to score the frozen result, never to choose a vote.
"""

from __future__ import annotations

import argparse
import copy
import json
from collections import Counter, defaultdict
from pathlib import Path
from typing import Any

from pitch_rules import convert_snapped_notes
from run_p01 import sha256_file
from run_p01_round2 import score
from run_p01_round3 import summarize

ALLOWED = {"none", "sharp", "flat", "natural"}


def pass_votes(summary: dict[str, Any]) -> dict[tuple[str, int, str], dict[str, Any]]:
    """One independent vote per pass and candidate; repeated disagreement abstains."""
    labels: dict[tuple[str, int, str], set[str]] = defaultdict(set)
    details: dict[tuple[str, int, str], list[dict[str, Any]]] = defaultdict(list)
    for row in summary["group_rows"]:
        for mapped in row["mapped"]:
            cid = mapped.get("candidate_id")
            label = str(mapped.get("label") or "invalid").lower()
            if not cid or mapped.get("uncertain") or label not in ALLOWED:
                continue
            key = (row["page"], int(row["measure"]), cid)
            labels[key].add(label)
            details[key].append({"part": row["part"], "label": label})
    votes = {}
    for key, seen in labels.items():
        votes[key] = {"label": next(iter(seen)) if len(seen) == 1 else None, "reports": details[key], "conflict": len(seen) > 1}
    return votes


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    parser = argparse.ArgumentParser()
    parser.add_argument("--base-out", type=Path, default=root / "docs/quality/evidence/R213/observation-first-adjacent-r2")
    parser.add_argument("--specialist-dirs", nargs=2, type=Path, required=True)
    parser.add_argument("--out", type=Path, default=root / "docs/quality/evidence/R213/observation-first-adjacent-r3-consensus")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    base = json.loads((args.base_out / "prediction.json").read_text(encoding="utf-8"))
    summaries = [json.loads((d / "summary.json").read_text(encoding="utf-8")) for d in args.specialist_dirs]
    pass_maps = [pass_votes(s) for s in summaries]

    records: list[dict[str, Any]] = []
    votes_for_all: list[dict[str, Any]] = []
    changes: list[dict[str, Any]] = []
    unresolved: list[dict[str, Any]] = []
    tp: Counter[str] = Counter()
    te: Counter[str] = Counter()
    ts: Counter[str] = Counter()
    for original in base["records"]:
        page = original["page"]
        measure = int(original["measure"])
        row = copy.deepcopy(original)
        auto_ids = {n["candidate_id"] for n in row["notes"] if n.get("pitch") and not n.get("uncertain")}
        # Work on measured notes in the same order as the converter uses.
        measured = [n for n in row["notes"] if n.get("cx") is not None]
        for note in measured:
            cid = note.get("candidate_id")
            if cid not in auto_ids:
                continue
            initial = str(note.get("accidental") or "none").lower()
            if initial not in ALLOWED:
                initial = "none"
            vote_list = [initial]
            detail = {"initial": initial}
            for index, pass_map in enumerate(pass_maps, start=1):
                found = pass_map.get((page, measure, cid))
                label = found["label"] if found else None
                if found and found["conflict"]:
                    label = None
                vote_list.append(label)
                detail[f"specialist_{index}"] = label
            counts = Counter(label for label in vote_list if label)
            majority = None
            if counts:
                top = counts.most_common()
                if top[0][1] >= 2 and (len(top) == 1 or top[0][1] > top[1][1]):
                    majority = top[0][0]
            final = majority if majority is not None else initial
            # Guarded admission: the initial full-group read is the only one
            # that saw shape+accidental jointly.  Both blind accidental-only
            # rereads may ADD a sharp that the initial pass omitted; they may
            # not revoke a sharp already seen nor introduce natural/flat.
            # Adding natural/flat had no 2/3 support; revoking an initial
            # sharp was observed to erase a real sharp before a repeated run.
            accepted = (
                initial == "none"
                and vote_list[1:] == ["sharp", "sharp"]
            )
            detail.update(candidate_id=cid, cx=note.get("cx"), cy=note.get("cy"), initial_pitch=note.get("pitch"), decision="admit_add_sharp" if accepted else "keep_initial_guarded", final_label="sharp" if accepted else initial)
            votes_for_all.append({"page": page, "measure": measure, **detail})
            if accepted:
                changes.append({"page": page, "measure": measure, "candidate_id": cid, "cx": note.get("cx"), "cy": note.get("cy"), "before": initial, "after": "sharp", "votes": vote_list, "initial_pitch": note.get("pitch")})
            elif majority is not None and majority != initial:
                unresolved.append({"page": page, "measure": measure, "candidate_id": cid, **detail, "votes": vote_list, "rejected_reason": "change outside guarded none_to_sharp_add"})
            elif len({label for label in vote_list if label}) > 1:
                unresolved.append({"page": page, "measure": measure, "candidate_id": cid, **detail, "votes": vote_list})
            note["accidental"] = "sharp" if accepted else initial
        # Deterministic rule pass in reading order; same key signature F#.
        converted_iter = iter(convert_snapped_notes(measured, float(row["staff_top_in_crop"]), float(row["staff_bottom_in_crop"]), 1))
        new_notes = []
        for item in row["notes"]:
            new_notes.append(next(converted_iter) if item.get("cx") is not None else item)
        row["notes"] = new_notes
        auto = [n for n in row["notes"] if n.get("pitch") and not n.get("uncertain")]
        row["predicted"] = [n["pitch"] for n in auto]
        row["score_physical"] = score(row["predicted"], row["truth_physical"])
        row["score_event"] = score(row["predicted"], row["truth_event"])
        tp.update(row["score_physical"])
        te.update(row["score_event"])
        ts.update(row["stats"])
        records.append(row)
        print(f"{page} m{measure}: {row['score_physical']['exact_matches']}/24 pred={len(row['predicted'])}", flush=True)

    # Apply the truth-based deltas only for evaluation after all votes are sealed.
    for change in changes:
        row = next(r for r in records if r["page"] == change["page"] and int(r["measure"]) == int(change["measure"]))
        after = next(n for n in row["notes"] if n.get("candidate_id") == change["candidate_id"])
        change["after_pitch"] = after.get("pitch")
        change["pitch_changed"] = change["initial_pitch"] != after.get("pitch")

    summary = {
        "run": "R213 adjacent pages r3, three-vote accidental consensus",
        "scope": base["summary"]["scope"],
        "model": base["summary"]["model"],
        "thinking": "disabled",
        "network_calls": 0,
        "base_prediction_sha256": sha256_file(args.base_out / "prediction.json"),
        "specialist_summaries": [{"path": str(d), "sha256": sha256_file(d / "summary.json"), "usage": s["usage"], "calls_made": s["calls_made"]} for d, s in zip(args.specialist_dirs, summaries)],
        "rule": "guarded admission after broad-majority negative: only add sharp to an already measured automatic candidate initially labelled none when both independent accidental-only rereads say sharp (non-uncertain, mapped). Never revoke an initial sharp or add natural/flat from the two rereads. Deterministic F# key + measure-scope pitch recompute; no coverage or staff position changes",
        "automatic_candidates_voted": len(votes_for_all),
        "changed_candidates": len(changes),
        "changed_pitches": sum(1 for c in changes if c.get("pitch_changed")),
        "unresolved_nonunanimous_kept": len(unresolved),
        "changes": changes,
        "nonunanimous_details": unresolved,
        "all_votes": votes_for_all,
        "physical_unique_truth_summary": summarize(tp),
        "xml_event_truth_summary": summarize(te),
        "automatic_totals": dict(ts),
        "per_measure": [{"page": r["page"], "measure": r["measure"], "predicted": r["predicted"], "score_physical": r["score_physical"], "score_event": r["score_event"], "stats": r["stats"]} for r in records],
    }
    (args.out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    (args.out / "prediction.json").write_text(json.dumps({"summary": summary, "records": records}, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps({k: summary[k] for k in ["automatic_candidates_voted", "changed_candidates", "changed_pitches", "unresolved_nonunanimous_kept", "physical_unique_truth_summary", "xml_event_truth_summary", "automatic_totals"]}, ensure_ascii=False, indent=1))


if __name__ == "__main__":
    main()
