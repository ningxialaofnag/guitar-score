#!/usr/bin/env python3
"""Freeze the independent p10 print-literal overlay without editing truth.

Two isolated readers examined only the 600 dpi image inputs.  Both returned
the same twelve physical measures (printed system starts 135/137/139/141/143/
145, each system two measures) and the same per-measure written-pitch lists:
24 printed pitched heads in m135-145 and 8 in the final m146, 272 total.

The canonical truth XML/page-map is not modified.  Its p10 allocation
(m135-150, sixteen measures) conflicts with the printed page and is recorded
as a separate data-boundary defect for later adjudication.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4]
R1 = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p10-r1/prediction.json"
)
R2 = (
    ROOT
    / "docs/quality/evidence/R213/"
    "observation-first-adjacent-p10-r2-key-aware-replay/prediction.json"
)


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> None:
    paths = {name: HERE / f"arbiter-p10-{name}.json" for name in ("a", "b")}
    arbiters = {
        name: json.loads(path.read_text(encoding="utf-8"))
        for name, path in paths.items()
    }
    expected_numbers = list(range(135, 147))
    expected_counts = [24] * 11 + [8]
    a, b = arbiters["a"], arbiters["b"]
    for name, arbiter in arbiters.items():
        if arbiter["page"] != "p10" or arbiter["pdf_page"] != 10:
            raise AssertionError((name, "wrong page"))
        if arbiter["uncertainties"]:
            raise AssertionError((name, "non-empty uncertainties"))
        got_numbers = [int(m["measure"]) for m in arbiter["measures"]]
        got_counts = [int(m["count"]) for m in arbiter["measures"]]
        if got_numbers != expected_numbers or got_counts != expected_counts:
            raise AssertionError((name, got_numbers, got_counts))
        if any(len(m["pitches"]) != int(m["count"]) for m in arbiter["measures"]):
            raise AssertionError((name, "pitches/count mismatch"))
        if arbiter["total_noteheads"] != 272:
            raise AssertionError((name, arbiter["total_noteheads"]))
        key_values = list(arbiter["key_signature_by_system"].values())
        if len(key_values) != 6 or any("一个升号" not in value for value in key_values):
            raise AssertionError((name, arbiter["key_signature_by_system"]))
    for ma, mb in zip(a["measures"], b["measures"]):
        if ma["pitches"] != mb["pitches"]:
            raise AssertionError((ma["measure"], "independent readers disagree"))

    physical = {
        str(int(m["measure"])): list(m["pitches"]) for m in a["measures"]
    }
    overlay = {
        "date": "2026-12-22",
        "scope": (
            "R213 p10 printed pitched-notehead pitch multiset; written pitch "
            "and spelling; no duration/voice/onset/order acceptance"
        ),
        "status": (
            "Two-reader unanimous image-only first-read comparison overlay. "
            "Canonical truth.musicxml/page-map, frozen r1 responses and r2 "
            "replay are NOT edited. Event roles are not adjudicated; "
            "event_by_measure mirrors unique physical heads only."
        ),
        "page_boundary_finding": {
            "p10_printed_starts": [135, 137, 139, 141, 143, 145],
            "p10_physical": "m135-146, 12 measures; m135-145 24 heads each and final m146 8 heads",
            "per_system_measure_counts": [2, 2, 2, 2, 2, 2],
            "auto_layout_measure_count": 12,
            "auto_layout_matches_print": True,
            "d038_false_interior_bar_on_p10": False,
            "canonical_allocation_conflict": (
                "canonical page-map claims p10=m135-150 (16 measures); the "
                "printed page has only m135-146 (12 measures), and the next "
                "PDF page is a different work. Canonical truth XML has extra "
                "continuation measures and is not used as the printed-head "
                "denominator in this overlay."
            ),
        },
        "inputs": {
            **{path.name: sha256(path) for path in paths.values()},
            "frozen_r1_raw": sha256(R1),
            "frozen_r2_key_replay": sha256(R2),
        },
        "physical_by_measure": physical,
        "event_by_measure": {k: list(v) for k, v in physical.items()},
        "counts": {
            "p10_physical": 272,
            "physical_total": 272,
            "event_total": "not adjudicated; mirrors unique physical heads only",
            "per_measure": {"135-145": 24, "146": 8},
        },
        "notes": (
            "Both isolated readers read only input-raw.png and the six system "
            "preprocess images, and returned exact-equal pitch lists for all "
            "12 physical measures. Each printed three-head beam group was "
            "counted as three printed heads. The final printed chord has "
            "eight pitched heads. Canonical truth/page-map were not consulted "
            "by either arbiter and remain unchanged."
        ),
    }
    (HERE / "print-literal-p10.json").write_text(
        json.dumps(overlay, ensure_ascii=False, indent=1), encoding="utf-8"
    )
    print(
        json.dumps(
            {
                "physical_total": 272,
                "measures": len(physical),
                "per_measure": [len(physical[str(i)]) for i in expected_numbers],
                "independent_pitch_lists_exact_equal": True,
            },
            ensure_ascii=False,
        )
    )


if __name__ == "__main__":
    main()
