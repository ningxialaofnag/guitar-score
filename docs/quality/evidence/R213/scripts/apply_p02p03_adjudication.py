#!/usr/bin/env python3
"""R213 D-027: replace PDMX tremolo shorthand in p02–p03 by print-literal events.

The event source is the independent arbiter tables (measure-events.tsv / sustained.tsv),
not a machine-OMR result. p01 adjudication stays untouched. Archives the intermediate
R213-p01 truth byte-for-byte and records both hashes in provenance.
"""
from __future__ import annotations
import csv, hashlib, json, re, shutil
from pathlib import Path
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[5]
TRUTH = ROOT / "docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml"
PROV = TRUTH.parent / "provenance.json"
HIST = TRUTH.parent / "history/truth-r213-p01.musicxml"
BASE = ROOT / "docs/quality/evidence/R213/truth-dispute-p02p03"
EVENTS = BASE / "measure-events.tsv"
SUSTAINED = BASE / "sustained.tsv"


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def pitch(text: str) -> tuple[str, int, int]:
    m = re.fullmatch(r"([A-G])([#b]?)(\d+)", text.strip())
    if not m:
        raise ValueError("bad pitch " + text)
    return m.group(1), {"": 0, "#": 1, "b": -1}[m.group(2)], int(m.group(3))


def note(p: str, duration: int, voice: str, typ: str, *, chord: bool = False, dot: bool = False) -> ET.Element:
    step, alter, octv = pitch(p)
    n = ET.Element("note")
    if chord:
        ET.SubElement(n, "chord")
    pe = ET.SubElement(n, "pitch")
    ET.SubElement(pe, "step").text = step
    if alter:
        ET.SubElement(pe, "alter").text = str(alter)
    ET.SubElement(pe, "octave").text = str(octv)
    ET.SubElement(n, "duration").text = str(duration)
    ET.SubElement(n, "voice").text = voice
    ET.SubElement(n, "type").text = typ
    if dot:
        ET.SubElement(n, "dot")
    return n


def rest(duration: int, voice: str, typ: str, *, dot: bool = False) -> ET.Element:
    n = ET.Element("note")
    ET.SubElement(n, "rest")
    ET.SubElement(n, "duration").text = str(duration)
    ET.SubElement(n, "voice").text = voice
    ET.SubElement(n, "type").text = typ
    if dot:
        ET.SubElement(n, "dot")
    return n


def build_measure(old: ET.Element, number: int, groups: list[dict], sustained: dict) -> ET.Element:
    children = list(old)
    ni = [i for i, c in enumerate(children) if c.tag == "note"]
    first, last = (ni[0], ni[-1]) if ni else (len(children), len(children) - 1)
    head = [c for c in children[:first] if c.tag not in {"backup", "forward"}]
    tail = [c for c in children[last + 1:] if c.tag not in {"backup", "forward"}]
    m = ET.Element("measure", {"number": str(number)})
    for c in head:
        m.append(c)

    # voice 1: six groups of four written 32nds. group onset = (g-1)*0.5 quarter;
    # first written event is the shared first pitch, then three repeated high pitches.
    for g in groups:
        gi = int(g["group_index"])
        for k in range(4):
            p = g["shared_first_pitch"] if k == 0 else g["repeated_high_pitch"]
            m.append(note(p, 3, "1", "32nd"))
    bak = ET.SubElement(m, "backup"); ET.SubElement(bak, "duration").text = "72"

    if number in (41, 42, 49):
        # No sustained bass: all six shared first pitches form a six-eighth lower voice.
        for g in groups:
            m.append(note(g["shared_first_pitch"], 12, "2", "eighth"))
    elif number in (46, 47, 48):
        # Group-1 low E4 is a dotted quarter; then a dotted-quarter rest; g2..g6 are inner eighths.
        m.append(note(sustained["bass_pitch"], 36, "2", "quarter", dot=True))
        m.append(rest(36, "2", "quarter", dot=True))
        bak2 = ET.SubElement(m, "backup"); ET.SubElement(bak2, "duration").text = "72"
        fwd = ET.SubElement(m, "forward"); ET.SubElement(fwd, "duration").text = "12"; ET.SubElement(fwd, "voice").text = "3"
        for p in sustained["inner_eighths"]:
            m.append(note(p, 12, "3", "eighth"))
    else:
        # Standard 18 measures: dotted-half sustained bass + five inner eighth notes.
        m.append(note(sustained["bass_pitch"], 72, "2", "half", dot=True))
        bak2 = ET.SubElement(m, "backup"); ET.SubElement(bak2, "duration").text = "72"
        fwd = ET.SubElement(m, "forward"); ET.SubElement(fwd, "duration").text = "12"; ET.SubElement(fwd, "voice").text = "3"
        for p in sustained["inner_eighths"]:
            m.append(note(p, 12, "3", "eighth"))
    for c in tail:
        m.append(c)
    return m


def main() -> None:
    before = sha(TRUTH)
    HIST.parent.mkdir(parents=True, exist_ok=True)
    if not HIST.exists():
        shutil.copy2(TRUTH, HIST)
    assert sha(HIST) == before
    groups: dict[int, list[dict]] = {}
    with EVENTS.open(newline="") as f:
        for row in csv.DictReader(f, delimiter="\t"):
            groups.setdefault(int(row["measure"]), []).append(row)
    sustained: dict[int, dict] = {}
    with SUSTAINED.open(newline="") as f:
        for row in csv.DictReader(f, delimiter="\t"):
            raw = row["inner_eighths"]
            sustained[int(row["measure"])] = {
                "bass_pitch": row["bass_pitch"],
                "inner_eighths": [x for x in raw.split(",") if x and x != "NONE"],
            }
    assert set(groups) == set(range(26, 50)) and set(sustained) == set(range(26, 50))
    for n in range(26, 50):
        assert len(groups[n]) == 6 and [int(g["group_index"]) for g in groups[n]] == [1,2,3,4,5,6]
        if n in (41,42,49):
            assert sustained[n]["bass_pitch"] == "NONE" and len(sustained[n]["inner_eighths"]) == 6
        else:
            assert sustained[n]["bass_pitch"] != "NONE" and len(sustained[n]["inner_eighths"]) == 5
    root = ET.parse(TRUTH).getroot()
    measures = root.find("part").findall("measure")
    expected_sha = before
    changes = []
    for n in range(26, 50):
        old = measures[n - 1]
        new = build_measure(old, n, groups[n], sustained[n])
        pos = list(root.find("part")).index(old)
        root.find("part").remove(old); root.find("part").insert(pos, new)
        changes.append({"measure": n, "what": "replace PDMX tremolo shorthand with print-literal 32nd groups from independent arbiter tables"})
    ET.indent(root, space="  ")
    ET.ElementTree(root).write(TRUTH, encoding="utf-8", xml_declaration=True)
    after = sha(TRUTH)
    prov = json.loads(PROV.read_text())
    prov.setdefault("truth_revisions", []).append({
        "from_version": "R213-p01", "to_version": "R213-p02p03",
        "old_sha256": before, "new_sha256": after,
        "archived_old_at": str(HIST.relative_to(ROOT)),
        "adjudication": "docs/quality/disputes/D-027.md",
        "independent_arbiter_report": "docs/quality/evidence/R213/truth-dispute-p02p03/report.md",
        "arbiter_tables": ["docs/quality/evidence/R213/truth-dispute-p02p03/measure-events.tsv", "docs/quality/evidence/R213/truth-dispute-p02p03/sustained.tsv"],
        "changes": changes,
    })
    prov["truth_musicxml_sha256"] = after
    PROV.write_text(json.dumps(prov, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"old_sha256": before, "new_sha256": after, "replaced_measures": 24}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
