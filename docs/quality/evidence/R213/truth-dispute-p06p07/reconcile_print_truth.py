#!/usr/bin/env python3
"""Reconcile the independent p06/p07 image arbitrations with root pixel checks.

The canonical truth.musicxml/page-map and the frozen blind r10 prediction are
never edited.  Outputs in this directory:

* print-literal-p06p07.json: image-only pitch-multiset comparison overlay;
* prediction-physical-measures.json: the frozen r10 predicted lists with the
  p07 false barline split undone and physical measure numbers restored.

The only changes to the two independent arbiter files are two p06 low-note
disagreements resolved by root pixel-grid inspection; both are explained in
ROOT_RECONCILIATION_P06 below and retained verbatim in the input hashes.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path
from typing import Any


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4]
R10 = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p06p07-r10-paired-hollow-guard/prediction.json"
)

# Both entries were differences between the independent first read and the
# frozen blind prediction.  Root review enlarged the actual printed head and
# compared its centre against the detected staff rows, not against the
# prediction's pitch label.
ROOT_RECONCILIATION_P06 = {
    97: {
        "arbiter_value": "C4",
        "corrected_value": "Bb3",
        "basis": (
            "m97 opening hollow head: system-06 staff bottom line E4 centre "
            "y=519.5, line spacing 38.25 px; white-head centre y=575.9 is "
            "56.4 px (1.47 spaces) below E4, i.e. the B3 space under the "
            "C4 ledger line. The horizontal stroke across the top of the "
            "hole is that ledger line, not the head centre. With the two-flat "
            "key signature this is Bb3; the frozen prediction's H2=Bb3 and "
            "canonical truth agree. The arbiter's C4 used the ledger line "
            "instead of the oval centre."
        ),
    },
    98: {
        "arbiter_value": "E4",
        "corrected_value": "Eb4",
        "basis": (
            "m98 opening hollow head sits on the bottom E4 line with no "
            "printed natural; system 6 has two flats (Bb, Eb). Enlarged "
            "root view p06-m98-start shows only the fingering 1 and dot to "
            "its left/right. Thus the key-signature spelling is Eb4; the "
            "frozen prediction's H0=Eb4 and canonical truth agree."
        ),
    },
}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> None:
    p06_path = HERE / "arbiter-p06.json"
    p07_path = HERE / "arbiter-p07.json"
    p06 = json.loads(p06_path.read_text(encoding="utf-8"))
    p07 = json.loads(p07_path.read_text(encoding="utf-8"))
    r10 = json.loads(R10.read_text(encoding="utf-8"))

    physical: dict[str, list[str]] = {}
    corrections: dict[str, dict[str, Any]] = {}
    for arbiter in (p06, p07):
        for row in arbiter["measures"]:
            number = int(row["measure"])
            pitches = list(row["pitches"])
            if len(pitches) != int(row["count"]):
                raise AssertionError(f"m{number}: count != len(pitches)")
            if arbiter is p06 and number in ROOT_RECONCILIATION_P06:
                fix = ROOT_RECONCILIATION_P06[number]
                old, new = fix["arbiter_value"], fix["corrected_value"]
                if pitches.count(old) != 1:
                    raise AssertionError(
                        f"m{number}: expected exactly one {old} from arbiter, got {pitches}"
                    )
                pitches[pitches.index(old)] = new
                corrections[str(number)] = {
                    "arbiter_pitches_sha256": hashlib.sha256(
                        json.dumps(row["pitches"]).encode()
                    ).hexdigest(),
                    **fix,
                }
            key = str(number)
            if key in physical:
                raise AssertionError(f"duplicate physical measure {number}")
            physical[key] = pitches

    expected = list(range(87, 111))
    actual = sorted(int(k) for k in physical)
    if actual != expected:
        raise AssertionError(f"physical measure coverage mismatch: {actual}")
    if p06["total_noteheads"] != 259 or p07["total_noteheads"] != 288:
        raise AssertionError("arbiter totals changed")
    if len(physical["97"]) != 24 or len(physical["98"]) != 24:
        raise AssertionError("p06 low-note correction changed a count")

    overlay = {
        "date": "2026-12-22",
        "scope": (
            "R213 p06/p07 printed pitched-notehead pitch multiset; written "
            "pitch and spelling; no duration/voice/onset/order acceptance"
        ),
        "status": (
            "Image-only print-literal comparison overlay. Canonical "
            "truth.musicxml, page-map.json and the frozen r10 prediction are "
            "NOT edited. Only the unique printed-head denominator is "
            "adjudicated here; event roles remain outside this round."
        ),
        "page_boundary_finding": {
            "p06_image_barlines_and_printed_labels": "m87-98, 12 measures",
            "p07_image_barlines_and_printed_labels": (
                "m99-110, 12 measures; system starts 99/101/103/105/107/109"
            ),
            "previous_p07_autolayout_error": (
                "old r1-r10 claimed m99-111 (13) because x~2886 in system 2, "
                "the stem of a low C5 within m102, passed the barline guard; "
                "printed measure 103 on the next system and the continuous "
                "beam groups prove m102 is one measure. See D-038."
            ),
            # Filled by p07_map below, before the overlay is written.
        },
        "inputs": {
            "arbiter-p06.json": sha256(p06_path),
            "arbiter-p07.json": sha256(p07_path),
            "frozen_r10_prediction": sha256(R10),
        },
        "root_reconciliation_p06": {
            str(k): {kk: vv for kk, vv in v.items() if kk != "arbiter_pitches_sha256"}
            for k, v in corrections.items()
        },
        "root_reconciliation_p07": {},
        "physical_by_measure": {str(i): physical[str(i)] for i in expected},
        "event_by_measure": {str(i): list(physical[str(i)]) for i in expected},
        "counts": {
            "p06_physical": sum(len(physical[str(i)]) for i in range(87, 99)),
            "p07_physical": sum(len(physical[str(i)]) for i in range(99, 111)),
            "physical_total": sum(len(v) for v in physical.values()),
            "event_total": "not adjudicated; event_by_measure mirrors unique physical heads only",
        },
        "notes": (
            "p06 lists use arbiter-p06 verbatim except m97 C4->Bb3 and "
            "m98 E4->Eb4, each justified by root pixel geometry/spelling. "
            "p07 lists use arbiter-p07 verbatim (already m99-110 after "
            "receiving the physical-bar correction). No prediction value "
            "was installed into truth; the two p06 corrected values happen "
            "to agree with independent prediction and canonical truth."
        ),
    }

    # Construct the p07 mapping from the frozen record ordinals, without
    # hand-writing an incomplete mapping above.
    p07_records = [r for r in r10["records"] if r["page"] == "p07"]
    if [r["measure"] for r in p07_records] != list(range(99, 112)):
        raise AssertionError("unexpected frozen p07 record ordinals")
    p07_map: dict[str, list[int]] = {
        "99": [99],
        "100": [100],
        "101": [101],
        "102": [102, 103],
    }
    for old in range(104, 112):
        p07_map[str(old - 1)] = [old]
    overlay["page_boundary_finding"]["p07_r10_record_mapping_to_physical"] = p07_map

    # Reindex only for scoring.  r10's prediction.json remains frozen.
    physical_records: list[dict[str, Any]] = []
    for r in r10["records"]:
        if r["page"] == "p06":
            physical_records.append(
                {
                    "page": "p06",
                    "measure": int(r["measure"]),
                    "automatic": len(r["predicted"]),
                    "predicted": list(r["predicted"]),
                    "source_measures_r10": [int(r["measure"])],
                }
            )
    by_no = {int(r["measure"]): r for r in p07_records}
    for new in range(99, 111):
        old_nums = p07_map[str(new)]
        predicted = [p for old in old_nums for p in by_no[old]["predicted"]]
        physical_records.append(
            {
                "page": "p07",
                "measure": new,
                "automatic": len(predicted),
                "predicted": predicted,
                "source_measures_r10": old_nums,
            }
        )
    reindexed = {
        "purpose": (
            "Frozen r10 predicted pitch lists re-indexed to physical image "
            "measures because D-038 showed a false p07 barline split at 2886."
        ),
        "source": str(R10.relative_to(ROOT)),
        "source_sha256": sha256(R10),
        "unchanged_frozen_prediction": True,
        "predicted_total": sum(len(r["predicted"]) for r in physical_records),
        "records": physical_records,
    }
    if reindexed["predicted_total"] != 543:
        raise AssertionError("reindexing changed the frozen predicted total")
    if sum(len(v) for v in physical.values()) != 547:
        raise AssertionError("print-literal total changed")

    (HERE / "print-literal-p06p07.json").write_text(
        json.dumps(overlay, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (HERE / "prediction-physical-measures.json").write_text(
        json.dumps(reindexed, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(
        json.dumps(
            {
                "truth_physical": sum(len(v) for v in physical.values()),
                "predicted": reindexed["predicted_total"],
                "p06": sum(len(physical[str(i)]) for i in range(87, 99)),
                "p07": sum(len(physical[str(i)]) for i in range(99, 111)),
            },
            ensure_ascii=False,
        )
    )


if __name__ == "__main__":
    main()
