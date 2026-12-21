#!/usr/bin/env python3
"""Build the R213 p04/p05 print-literal comparison overlay, without editing
the canonical full MusicXML truth. Both inputs are retained verbatim:
  * arbiter-p04.json: independent image-only read of p04;
  * arbiter-p05.json: independent image-only read of p05;
  * the frozen blind r5 prediction is used only to supply the seven p05 lists
    explicitly restored by root pixel-grid review, recorded below.
The overlay is for the pitch-multiset observation prototype only.
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4]
prediction = json.loads((ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r5-paired-hollow-guard/prediction.json").read_text())
p04 = json.loads((HERE / "arbiter-p04.json").read_text())
p05 = json.loads((HERE / "arbiter-p05.json").read_text())
pred = {(r["page"], int(r["measure"])): list(r["predicted"]) for r in prediction["records"]}

# Root image-grid review of disagreements between the independent p05 read,
# the canonical PDMX event truth, and the frozen blind output. Each entry
# points to the specific visible discrepancy. These are not tuned candidates:
# the blind prediction was already frozen before this review.
RESTORED_FROM_PREDICTION = {
    70: "arbiter omitted the separate white A4 notehead (single white contour 38x29, rms .0676; old truth also has A4)",
    72: "hollow note centre is staff position 4 (B4), not A4; canonical truth also B4",
    78: "first white note is on the top line (F5, key F# -> F#5), not E5; canonical truth also F#5",
    80: "first white note centre is staff position 4 (B4), not A4; canonical truth also B4",
    84: "explicit sharp is printed on the D5 staff position -> D#5, twice; arbiter dropped sharp",
    85: "second sextuplet visibly has sharps at D4, B4 and D5; A5 near ledger above has no sharp; first note is printed C4",
    86: "first white head is on bottom space F4 -> F#4 (key signature); B heads have explicit sharp -> B#5; arbiter misread both",
}
physical = {}
for m in p04["measures"]:
    physical[str(m["measure"])] = list(m["pitches"])
for m in p05["measures"]:
    no = int(m["measure"])
    physical[str(no)] = pred[("p05", no)] if no in RESTORED_FROM_PREDICTION else list(m["pitches"])

# Event-role denominator: printed head once per voice role. PDMX has a second
# sustained voice duplicating already-printed first/bass heads in m84-86;
# only those documented role duplicates are added on top of physical heads.
EVENT_ROLE_DUPLICATES = {
    "84": ["F#3", "A3"],
    "85": ["C4", "D#4"],
    "86": ["F#4"],
}
event = {}
for k, v in physical.items():
    event[k] = list(v) + (EVENT_ROLE_DUPLICATES.get(k, []) if int(k) >= 63 else [])

overlay = {
    "date": "2026-12-22",
    "scope": "R213 p04/p05 printed pitched-notehead pitch multiset; written pitch and spelling; no duration/voice/onset acceptance",
    "status": "Print-literal comparison overlay; canonical truth.musicxml and page-map.json are NOT edited. Full event/duration/voice truth revision remains a separate decision.",
    "page_boundary_finding": {
        "canonical_page_map_claims": {"p04": "m50-61 (12)", "p05": "m62-86 (25)"},
        "image_barlines_and_printed_labels": {"p04": "m50-62 (13)", "p05": "m63-86 (24)"},
        "root_cause": "old page-map boundary was one measure early on p04; the canonical MusicXML still had 150 measures because m62 already existed in XML",
    },
    "inputs": {
        "arbiter-p04.json": __import__("hashlib").sha256((HERE / "arbiter-p04.json").read_bytes()).hexdigest(),
        "arbiter-p05.json": __import__("hashlib").sha256((HERE / "arbiter-p05.json").read_bytes()).hexdigest(),
        "frozen_r5_prediction": __import__("hashlib").sha256((ROOT / "docs/quality/evidence/R213/observation-first-adjacent-p04p05-r5-paired-hollow-guard/prediction.json").read_bytes()).hexdigest(),
    },
    "root_reconciliation_p05": RESTORED_FROM_PREDICTION,
    "event_role_duplicate_basis": EVENT_ROLE_DUPLICATES,
    "physical_by_measure": physical,
    "event_by_measure": event,
    "counts": {"p04_physical": sum(len(physical[str(i)]) for i in range(50, 63)), "p05_physical": sum(len(physical[str(i)]) for i in range(63, 87)), "physical_total": sum(map(len, physical.values())), "event_total": sum(map(len, event.values()))},
    "notes": "p04 lists are arbiter-p04 verbatim. p05 lists use arbiter-p05 except the seven explicitly recorded root image-grid reconciliations. The physical total is 304+191=495; event-role total adds five shared/duplicate voice roles (m84 x2,m85 x2,m86 x1).",
}
# Correct self-description after summing above in code (no hand-maintained metric).
overlay["notes"] = f"p04 lists are arbiter-p04 verbatim. p05 lists use arbiter-p05 except the seven explicitly recorded root image-grid reconciliations. physical total is {overlay['counts']['physical_total']}; event-role total is {overlay['counts']['event_total']}."
(HERE / "print-literal-p04p05.json").write_text(json.dumps(overlay, ensure_ascii=False, indent=1), encoding="utf-8")
print(json.dumps(overlay["counts"], ensure_ascii=False))
