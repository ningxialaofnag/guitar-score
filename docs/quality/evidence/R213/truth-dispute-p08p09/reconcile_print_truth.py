#!/usr/bin/env python3
"""Build the p08/p09 print-literal overlay and reindex frozen r2 predictions.

Canonical truth.musicxml/page-map, frozen r1 responses and the r2 key-aware
replay are not modified.  D-038 recurred on these two pages:

* p08 auto-record old116+117 are two halves of physical m116 (false bar at
  x~3505 is a stem); afterward old118..123 map to physical117..122;
* p09 old124 is physical123; old125+126 are two halves of physical124 (false
  bar at x~2804 is a stem); old127..136 map to physical125..134.

Physical numbering comes from printed system-start labels 111/113/.../121 and
123/125/.../133 and actual full-height barlines, never from model or old truth.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path
from typing import Any


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4]
BASE = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p08p09-r2-key-aware-replay/prediction.json"
)
R1 = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p08p09-r1/prediction.json"
)


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> None:
    arbiter_paths = {p: HERE / f"arbiter-{p}.json" for p in ("p08", "p09")}
    arbiters = {
        p: json.loads(path.read_text(encoding="utf-8"))
        for p, path in arbiter_paths.items()
    }
    physical: dict[str, list[str]] = {}
    for page, arbiter in arbiters.items():
        expected = list(range(111, 123)) if page == "p08" else list(range(123, 135))
        got = [int(m["measure"]) for m in arbiter["measures"]]
        if got != expected:
            raise AssertionError(f"{page}: range {got}")
        for m in arbiter["measures"]:
            number = int(m["measure"])
            pitches = list(m["pitches"])
            if len(pitches) != int(m["count"]):
                raise AssertionError((page, number, "count mismatch"))
            if str(number) in physical:
                raise AssertionError(f"duplicate physical {number}")
            physical[str(number)] = pitches
        if arbiter["total_noteheads"] != 288:
            raise AssertionError((page, arbiter["total_noteheads"]))
        if arbiter.get("uncertainties"):
            raise AssertionError((page, "non-empty uncertainties"))
    if sorted(map(int, physical)) != list(range(111, 135)):
        raise AssertionError("physical range is not m111-134")
    if sum(len(v) for v in physical.values()) != 576:
        raise AssertionError("expected 288+288 print heads")

    overlay = {
        "date": "2026-12-22",
        "scope": (
            "R213 p08/p09 printed pitched-notehead pitch multiset; written "
            "pitch and spelling; no duration/voice/onset/order acceptance"
        ),
        "status": (
            "Image-only first-read comparison overlay. Canonical "
            "truth.musicxml/page-map, frozen r1 responses and r2 replay are "
            "NOT edited. Event roles are not adjudicated; event_by_measure "
            "mirrors unique physical heads only."
        ),
        "page_boundary_finding": {
            "p08_printed_starts": [111, 113, 115, 117, 119, 121],
            "p09_printed_starts": [123, 125, 127, 129, 131, 133],
            "p08_physical": "m111-122, 12 measures",
            "p09_physical": "m123-134, 12 measures",
            "p08_false_bar": (
                "system3 x~3505 is a stem inside physical m116; old r1/r2 "
                "split old116+117. Printed next-system label is117, so "
                "s3 has two measures not three."
            ),
            "p09_false_bar": (
                "system1 x~2804 is a stem inside physical m124; old r1/r2 "
                "split old125+126. Printed next-system label is125, so s1 "
                "has two measures not three."
            ),
        },
        "inputs": {
            **{path.name: sha256(path) for path in arbiter_paths.values()},
            "frozen_r2_replay": sha256(BASE),
            "frozen_r1_raw": sha256(R1),
        },
        "physical_by_measure": {str(i): physical[str(i)] for i in range(111, 135)},
        "event_by_measure": {str(i): list(physical[str(i)]) for i in range(111, 135)},
        "counts": {
            "p08_physical": sum(len(physical[str(i)]) for i in range(111, 123)),
            "p09_physical": sum(len(physical[str(i)]) for i in range(123, 135)),
            "physical_total": sum(len(v) for v in physical.values()),
            "event_total": "not adjudicated; mirrors unique physical heads only",
        },
        "notes": (
            "No root reconciliation was made to either independent p08/p09 "
            "pitch list. Both arbiters read only original 600dpi images and "
            "corrected the physical page ranges before delivery."
        ),
    }

    base = json.loads(BASE.read_text(encoding="utf-8"))
    by = {(r["page"], int(r["measure"])): r for r in base["records"]}
    p08_map: dict[int, list[int]] = {
        111: [111], 112: [112], 113: [113], 114: [114], 115: [115],
        116: [116, 117],
    }
    for physical_m, old in zip(range(117, 123), range(118, 124)):
        p08_map[physical_m] = [old]
    p09_map: dict[int, list[int]] = {123: [124], 124: [125, 126]}
    for physical_m, old in zip(range(125, 135), range(127, 137)):
        p09_map[physical_m] = [old]

    records: list[dict[str, Any]] = []
    for page, mapping in (("p08", p08_map), ("p09", p09_map)):
        for physical_m, old_nums in mapping.items():
            predicted = [p for old in old_nums for p in by[(page, old)]["predicted"]]
            records.append(
                {
                    "page": page,
                    "measure": physical_m,
                    "automatic": len(predicted),
                    "predicted": predicted,
                    "source_measures_r2": old_nums,
                }
            )
    reindexed = {
        "purpose": (
            "Frozen r2 key-aware predicted pitch lists re-indexed to physical "
            "image measures because D-038 recurred on p08 system3 and p09 "
            "system1."
        ),
        "source": str(BASE.relative_to(ROOT)),
        "source_sha256": sha256(BASE),
        "unchanged_frozen_prediction": True,
        "predicted_total": sum(len(r["predicted"]) for r in records),
        "records": records,
    }
    if reindexed["predicted_total"] != 549:
        raise AssertionError("reindexing changed auto total")
    (HERE / "print-literal-p08p09.json").write_text(
        json.dumps(overlay, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    (HERE / "prediction-physical-measures.json").write_text(
        json.dumps(reindexed, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(
        json.dumps(
            {
                "truth": overlay["counts"]["physical_total"],
                "predicted": reindexed["predicted_total"],
                "p08": overlay["counts"]["p08_physical"],
                "p09": overlay["counts"]["p09_physical"],
            },
            ensure_ascii=False,
        )
    )


if __name__ == "__main__":
    main()
