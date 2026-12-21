#!/usr/bin/env python3
"""R213 data-dispute adjudication: apply source-verified D-024/D-025 corrections to p01.

This is the ONLY script that changes the frozen truth. It archives the R206 revision with
its hash, applies the arbiter-confirmed corrections, records old/new hashes, and updates
provenance. It never reads a machine-OMR result as a truth source: m3/4/6 are minimal edits
to the PDMX text; m20/23/24/25 use the print-literal event transcription independently
confirmed by r213-arbiter-p01 and the R212 600dpi source re-read.
"""
from __future__ import annotations
import copy, hashlib, json, shutil
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[5]
TRUTH = ROOT / "docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml"
PROV = TRUTH.parent / "provenance.json"
HISTORY = TRUTH.parent / "history/truth-r206.musicxml"
CANDIDATE = ROOT / "docs/quality/evidence/R212/round4/p01-reread.musicxml"
OLD_SHA = "f4fa74ccd0260c03e89bc7c2e450069f66949b7f340e330a7679bf9091fc9176"


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> None:
    before = sha(TRUTH)
    assert before == OLD_SHA, f"unexpected starting truth hash {before}"
    HISTORY.parent.mkdir(parents=True, exist_ok=True)
    if not HISTORY.exists():
        shutil.copy2(TRUTH, HISTORY)
    assert sha(HISTORY) == OLD_SHA
    root = ET.parse(TRUTH).getroot()
    part = root.find("part")
    ms = part.findall("measure")
    assert len(ms) == 150
    changes: list[dict] = []

    # D-024 m3: no B5 grace/slide on the print; keep the four ordinary quarters.
    m = ms[2]
    for n in list(m.findall("note")):
        if n.find("grace") is not None:
            m.remove(n)
            changes.append({"measure": 3, "what": "remove grace B5 asserted by PDMX"})
            continue
        for nt in n.findall("notations"):
            sl = nt.findall("slide")
            for s in sl:
                nt.remove(s)
                changes.append({"measure": 3, "what": "remove slide not visible on print"})
            if len(nt) == 0:
                n.remove(nt)

    # D-024 m4: D6/C6 are plain quarters, no dots, no fermatas on either voice.
    m = ms[3]
    for n in m.findall("note"):
        p = n.find("pitch")
        if p is None:
            continue
        step, octv = p.findtext("step"), p.findtext("octave")
        dur = n.findtext("duration")
        if step == "D" and octv == "6" and dur == "36":
            n.find("duration").text = "24"; n.find("type").text = "quarter"
            for d in list(n.findall("dot")):
                n.remove(d)
            changes.append({"measure": 4, "what": "D6 dotted quarter -> quarter"})
        elif step == "C" and octv == "6" and dur == "12":
            n.find("duration").text = "24"; n.find("type").text = "quarter"
            changes.append({"measure": 4, "what": "C6 eighth -> quarter"})
        for nt in list(n.findall("notations")):
            for f in list(nt.findall("fermata")):
                nt.remove(f)
                changes.append({"measure": 4, "what": "remove fermata absent from print"})
            if len(nt) == 0:
                n.remove(nt)
    # m4 begins 2/2 cut-time; the original truth has half-note lower chord + half rest.
    # Remove any remaining dot in m4 (C6 was not dotted, D6 handled above).
    for n in m.findall("note"):
        if n.findtext("type") == "quarter":
            for d in list(n.findall("dot")):
                n.remove(d)

    # D-025 m6: the three diamond heads are D5, not D4.
    m = ms[5]
    cnt = 0
    for n in m.findall("note"):
        p = n.find("pitch")
        if p is not None and p.findtext("step") == "D" and p.findtext("octave") == "4" and n.findtext("duration") == "24":
            p.find("octave").text = "5"; cnt += 1
            if n.find("notehead") is None:
                # MusicXML order: notehead belongs after type/dot/time-modification/accidental.
                nh = ET.SubElement(n, "notehead"); nh.text = "diamond"
            else:
                n.find("notehead").text = "diamond"
    assert cnt == 3
    changes.append({"measure": 6, "what": "three D4 diamond quarter notes -> D5 (diamond)"})

    # D-025 m20: replace by independently confirmed print-literal vocal/rest events.
    # D-025 m23/m24/m25: replace by print-literal events confirmed by the independent arbiter.
    cand_measures = ET.parse(CANDIDATE).getroot().find("part").findall("measure")
    for no in (20, 23, 24, 25):
        old = ms[no - 1]
        new = copy.deepcopy(cand_measures[no - 1])
        assert new.get("number") == str(no)
        pos = list(part).index(old)
        part.remove(old); part.insert(pos, new)
        changes.append({"measure": no, "what": "replace with source-adjudicated print-literal events"})
        # keep the updated reference for subsequent measures
        ms = part.findall("measure")
    ET.indent(root, space="  ")
    ET.ElementTree(root).write(TRUTH, encoding="utf-8", xml_declaration=True)
    after = sha(TRUTH)
    prov = json.loads(PROV.read_text())
    prov.setdefault("truth_revisions", [])
    prov["truth_revisions"].append({
        "from_version": "R206", "to_version": "R213",
        "old_sha256": OLD_SHA, "new_sha256": after,
        "archived_old_at": str(HISTORY.relative_to(ROOT)),
        "adjudication": "docs/quality/disputes/D-024-D-025.md",
        "independent_arbiter_report": "docs/quality/evidence/R213/truth-dispute/arbitration-report.md",
        "changes": changes,
    })
    prov["truth_musicxml_sha256"] = after
    prov["notes"].update({"pitched_events": None, "rests": None, "grace_events": None, "tie_marks": None, "slurs": None})
    PROV.write_text(json.dumps(prov, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"old_sha256": OLD_SHA, "new_sha256": after, "changes": len(changes)}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
