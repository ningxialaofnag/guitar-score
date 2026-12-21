#!/usr/bin/env python3
"""R213 p01 round 12: conservative consensus over three specialist repeats.

The round-6/10/11 files are three independent runs of the same local
accidental-only task on the same untouched source strips.  This replay uses
their cached votes without new model calls.  A different accidental is
accepted only when at least two of three confident reads agree AND the
proposed correction is one of two low-risk pitch repairs:

* withdraw an existing accidental to ``none`` (3/3 here); or
* add ``sharp`` to a note that had no printed accidental in the baseline (2/3).

Majority proposals to add a natural or flat are deliberately not admitted:
the repeats showed handwriting digits being repeatedly mislabelled as those
glyphs, and their agreement does not establish a printed accidental.  Raw
votes and every proposed-but-rejected change remain in the audit.  Pitch is
recomputed by the same deterministic key-signature/measure-scope rules.
"""

from __future__ import annotations

import argparse
import copy
import json
from collections import Counter, defaultdict
from pathlib import Path
from typing import Any

from pitch_rules import convert_snapped_notes
from run_p01 import KEY_FIFTHS, P01_LAYOUT, sha256_file, truth_by_measure
from run_p01_round2 import physical_truth_by_measure, score
from run_p01_round3 import summarize


ALLOWED_REPAIRS = {"none", "sharp"}


def main() -> None:
    root = Path(__file__).resolve().parents[3]
    evidence_root = root / "docs/quality/evidence/R213"
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--base-out",
        type=Path,
        default=evidence_root / "observation-first-p01-off-r9",
    )
    parser.add_argument(
        "--truth",
        type=Path,
        default=evidence_root / "truth/truth-r213-p01.musicxml",
    )
    parser.add_argument(
        "--out",
        type=Path,
        default=evidence_root / "observation-first-p01-off-r12",
    )
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    run_dirs = [
        evidence_root / "observation-first-p01-off-r6",
        evidence_root / "observation-first-p01-off-r10",
        evidence_root / "observation-first-p01-off-r11",
    ]
    votes: dict[tuple[int, str], dict[str, str]] = defaultdict(dict)
    run_inputs: list[dict[str, Any]] = []
    for run_dir in run_dirs:
        obs_path = run_dir / "recheck-observations.json"
        observations = json.loads(obs_path.read_text(encoding="utf-8"))
        run_inputs.append(
            {
                "run": run_dir.name,
                "observations_sha256": sha256_file(obs_path),
            }
        )
        for view in observations["views"]:
            measure = int(view["measure"])
            target_ids = set(view["target_candidate_ids"])
            for mapped in view["mapped"]:
                candidate_id = mapped["candidate_id"]
                local = mapped["models_local"]
                label = str(local.get("accidental") or "none").lower()
                if (
                    candidate_id in target_ids
                    and not local.get("uncertain")
                    and label in {"none", "sharp", "flat", "natural"}
                ):
                    votes[(measure, candidate_id)][run_dir.name] = label

    base = json.loads((args.base_out / "prediction.json").read_text(encoding="utf-8"))
    previous = json.loads((args.base_out / "summary.json").read_text(encoding="utf-8"))
    truth_xml = truth_by_measure(args.truth)
    truth_phys = physical_truth_by_measure(args.truth)

    rows: list[dict[str, Any]] = []
    audits: list[dict[str, Any]] = []
    totals_xml: Counter[str] = Counter()
    totals_phys: Counter[str] = Counter()
    for original in base["records"]:
        row = copy.deepcopy(original)
        measure = int(row["measure"])
        changed = False
        for note in row["notes"]:
            candidate_id = note.get("candidate_id")
            if candidate_id is None:
                continue
            vote_map = votes.get((measure, str(candidate_id)), {})
            if not vote_map:
                continue
            old = str(note.get("accidental") or "none").lower()
            counts = Counter(vote_map.values())
            label, count = counts.most_common(1)[0]
            majority = count >= 2
            eligible = majority and label in ALLOWED_REPAIRS and label != old
            if majority or label != old:
                audits.append(
                    {
                        "measure": measure,
                        "candidate_id": candidate_id,
                        "old_accidental": old,
                        "old_pitch": note.get("pitch"),
                        "votes": vote_map,
                        "counts": dict(counts),
                        "majority_label": label if majority else None,
                        "decision": (
                            "admit"
                            if eligible
                            else "unchanged_confirmed"
                            if majority and label == old
                            else "reject_or_unchanged"
                        ),
                        "reason": (
                            "majority low-risk repair"
                            if eligible
                            else "majority is not an allowed high-risk addition"
                            if majority and label != old
                            else "majority agrees with baseline"
                            if majority
                            else "no majority"
                        ),
                    }
                )
            if not eligible:
                continue
            note.setdefault("accidental_consensus_history", []).append(
                {"before": old, "after": label, "votes": vote_map}
            )
            note["accidental"] = label
            changed = True
        if changed:
            system = int(row["system"])
            left, top, right, bottom = map(int, row["source_rect"])
            del left, right  # only geometry of the staff is needed for conversion
            staff_top = float(P01_LAYOUT[system][0] - top)
            staff_bottom = float(P01_LAYOUT[system][1] - top)
            pending = [n for n in row["notes"] if n.get("cx") is None]
            measured = sorted(
                [n for n in row["notes"] if n.get("cx") is not None],
                key=lambda n: (float(n["cx"]), float(n["cy"])),
            )
            converted = convert_snapped_notes(
                measured, staff_top, staff_bottom, KEY_FIFTHS
            )
            row["notes"] = pending + converted
            row["predicted"] = [
                n["pitch"]
                for n in converted
                if n.get("pitch") and not n.get("uncertain")
            ]
            row["r12_mode"] = "round9_plus_three_repeat_specialist_consensus"
        row["score_xml"] = score(row["predicted"], truth_xml[measure])
        row["score_physical"] = score(row["predicted"], truth_phys[measure])
        totals_xml.update(row["score_xml"])
        totals_phys.update(row["score_physical"])
        rows.append(row)

    phys = summarize(totals_phys)
    xml = summarize(totals_xml)
    admitted = [
        a for a in audits if a["decision"] == "admit"
    ]
    summary = {
        "run": "R213 observation-first p01 round12 specialist consensus",
        "scope": "printed pitched noteheads only; coverage + written pitch; no durations/voices",
        "measurement_version": "shape_first_v2_1_recovered_hollows_strong_core_resolution_specialist_consensus",
        "model": "deepseek-flash",
        "thinking": "disabled",
        "network_calls": 0,
        "base_r9_prediction_sha256": sha256_file(args.base_out / "prediction.json"),
        "truth_source_sha256": sha256_file(args.truth),
        "consensus_inputs": run_inputs,
        "decision_rule": "at least 2 of 3 confident local votes agree on a different accidental, and the admitted label is only none (withdrawal) or sharp (missing explicit sharp); natural/flat additions rejected",
        "admitted_changes": admitted,
        "all_disagreements": audits,
        "baseline_physical_summary": previous["physical_unique_truth_summary"],
        "physical_unique_truth_summary": phys,
        "baseline_xml_summary": previous["xml_truth_summary"],
        "xml_truth_summary": xml,
        "delta_physical_vs_r9": {
            k: phys[k] - previous["physical_unique_truth_summary"][k]
            for k in ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
        },
        "delta_xml_vs_r9": {
            k: xml[k] - previous["xml_truth_summary"][k]
            for k in ("exact_matches", "predicted", "wrong_automatic_or_extra", "unmatched_truth")
        },
        "changed_measures_vs_r9": sorted(
            {a["measure"] for a in admitted}
        ),
        "per_measure": [
            {
                "measure": r["measure"],
                "predicted": r["predicted"],
                "score_physical": r["score_physical"],
                "score_xml": r["score_xml"],
            }
            for r in rows
        ],
    }
    (args.out / "summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (args.out / "prediction.json").write_text(
        json.dumps({"summary": summary, "records": rows}, ensure_ascii=False, indent=1),
        encoding="utf-8",
    )
    print(
        json.dumps(
            {
                "admitted_changes": admitted,
                "physical": phys,
                "xml": xml,
                "delta_physical": summary["delta_physical_vs_r9"],
            },
            ensure_ascii=False,
            indent=1,
        )
    )


if __name__ == "__main__":
    main()
