#!/usr/bin/env python3
"""把 homr 输出的 MusicXML 转成 tools/omr-corpus/compare.py 读取的 TSV 口径。

与 `omr-corpus recognize` 输出同一列格式（PAGE + NOTE），便于「同一口径」与 Kotlin 链对比：
- 小节号按各 part 内的 measure 顺序从 0 开始（与真值 TSV 的 measure_index 一致）；
- 音高为 MusicXML `<pitch>` 的 MIDI（step + alter + octave）。实测 homr 1.0.0 对带
  `clef-octave-change` 的谱号**已经把八度折进 `<pitch>`**（8vb 谱号下它输出的是发声音高，
  但同时又保留 8vb 谱号）；直接交给按「MusicXML `<pitch>` 是书写音高」解析的现有解析器会
  再降一个八度。所以这里先按谱号把音高还原成标准书写音高（`octave - clef-octave-change`），
  再按 `--transpose-semitones`/`--source-score` 降回发声音高（吉他 8vb = -12）。
  `--normalized-xml` 可把修正后的标准 MusicXML 落盘。
- 时值只映射 whole/half/quarter → WHOLE/HALF/QUARTER，其余（八分及更短）记 UNKNOWN，
  与 compare.py 的时值判定口径一致；
- 多个 part 时按小节序合并（homr 对多声部页面可能输出多个 part）；空 part 会被跳过。

用法：
  homr_musicxml_to_tsv.py --xml page.musicxml --out page.tsv [--elapsed-ms N] [--id page]
"""
import argparse
import xml.etree.ElementTree as ET
from pathlib import Path

STEP_PC = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
TYPE_MAP = {"whole": "WHOLE", "half": "HALF", "quarter": "QUARTER"}


def normalize_clef_octaves(root: ET.Element) -> int:
    """把 homr 已折进音高的 clef-octave-change 还原成标准 MusicXML 书写音高。

    homr 1.0.0 在 8vb 谱号下读到的书写音高 C4 会输出 `<pitch>C3</pitch>`（已降八度），
    但仍写 `<clef-octave-change>-1</clef-octave-change>`；标准 MusicXML 的 `<pitch>` 是书写
    音高，因此需要 octave - (-1) = octave + 1。按文档顺序跟踪每个 staff 当前的谱号八度。
    返回修正的音符数。
    """
    changed = 0

    def walk(part: ET.Element) -> None:
        nonlocal changed
        shifts: dict[str, int] = {}

        def visit(el: ET.Element) -> None:
            nonlocal changed
            if el.tag == "clef":
                staff = el.get("number") or "1"
                oc = el.find("clef-octave-change")
                shifts[staff] = int(oc.text) if oc is not None and oc.text else 0
            elif el.tag == "note":
                pitch = el.find("pitch")
                if pitch is not None:
                    staff_el = el.find("staff")
                    staff = (staff_el.text or "1").strip() if staff_el is not None else "1"
                    delta = shifts.get(staff, 0)
                    octave_el = pitch.find("octave")
                    if delta and octave_el is not None and octave_el.text:
                        octave_el.text = str(int(octave_el.text) - delta)
                        changed += 1
            for child in list(el):
                visit(child)

        visit(part)

    for part in root.findall("part"):
        walk(part)
    return changed


def pitch_midi(note: ET.Element):
    p = note.find("pitch")
    if p is None:
        return None
    step = p.findtext("step")
    octave = p.findtext("octave")
    if step not in STEP_PC or octave is None:
        return None
    alter = int(p.findtext("alter") or 0)
    return 12 * (int(octave) + 1) + STEP_PC[step] + alter, step, int(octave), alter


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--xml", required=True)
    ap.add_argument("--out", required=True)
    ap.add_argument("--id", default=None)
    ap.add_argument("--elapsed-ms", type=int, default=0)
    ap.add_argument("--width", type=int, default=0)
    ap.add_argument("--height", type=int, default=0)
    ap.add_argument("--clef-reading", default="")
    ap.add_argument(
        "--transpose-semitones",
        type=int,
        default=None,
        help="对 homr 书面音高施加的半音移调；缺省按源谱八度谱号自动判断（无源谱则 -12）",
    )
    ap.add_argument("--source-score", default=None, help="对应源 MusicXML，用于判断是否有 8vb 谱号")
    ap.add_argument("--normalized-xml", default=None, help="把修正为标准书写音高后的 MusicXML 写到这里")
    ap.add_argument("--no-clef-octave-normalize", action="store_true",
                    help="不做 homr 的 clef-octave-change 还原（默认做）")
    args = ap.parse_args()

    root = ET.parse(args.xml).getroot()
    if not args.no_clef_octave_normalize:
        normalize_clef_octaves(root)
    if args.normalized_xml:
        out_xml = Path(args.normalized_xml)
        out_xml.parent.mkdir(parents=True, exist_ok=True)
        ET.ElementTree(root).write(out_xml, encoding="utf-8", xml_declaration=True)
    parts = root.findall("part")
    if args.transpose_semitones is not None:
        transpose = args.transpose_semitones
    elif args.source_score:
        src_root = ET.parse(args.source_score).getroot()
        shifts = [abs(int(c.text)) for c in src_root.iter("clef-octave-change") if c.text not in (None, "0")]
        transpose = -12 * max(shifts) if shifts else 0
    else:
        transpose = -12
    page_id = args.id or Path(args.xml).stem
    notes = []
    measure_total = 0
    parts_with_notes = 0
    for part in parts:
        part_notes = []
        for mi, measure in enumerate(part.findall("measure")):
            for note in measure.findall("note"):
                if note.find("rest") is not None or note.find("unpitched") is not None:
                    continue
                if note.get("print-object") == "no":
                    continue
                got = pitch_midi(note)
                if got is None:
                    continue
                midi, step, octave, alter = got
                rhythm = TYPE_MAP.get((note.findtext("type") or "").lower(), "EIGHTH_OR_SHORTER")
                part_notes.append((mi, midi + transpose, step, octave, alter, rhythm, 0))
            measure_total = max(measure_total, mi + 1)
        if part_notes:
            parts_with_notes += 1
            notes.extend(part_notes)

    # 多个 part 时按小节、音高排序，保持确定性；单个 part 保持原顺序。
    if len(parts) > 1:
        notes.sort(key=lambda n: (n[0], n[1], n[2], n[3]))

    rhythm_counts = {}
    for n in notes:
        rhythm_counts[n[5]] = rhythm_counts.get(n[5], 0) + 1
    rhythm_text = "{" + ", ".join(f"{k}={v}" for k, v in sorted(rhythm_counts.items())) + "}"

    lines = []
    lines.append(
        "\t".join(
            [
                "PAGE",
                page_id,
                str(args.width),
                str(args.height),
                str(args.elapsed_ms),
                "0",
                "0",
                str(len(notes)),
                "0",
                "0",
                "0",
                "false",
                "0.000",
                f"homr parts={len(parts)} partsWithNotes={parts_with_notes} measures={measure_total}",
                args.clef_reading,
                rhythm_text,
                "{}",
                "{}",
            ]
        )
    )
    lines.append("NOTE\tpage\tindex\tmeasureIndex\tsoundingMidi\tstep\toctave\talter\trhythmValue\tsystemIndex")
    for i, (mi, midi, step, octave, alter, rhythm, system) in enumerate(notes):
        lines.append(
            "\t".join(
                ["NOTE", page_id, str(i), str(mi), str(midi), step, str(octave), str(alter), rhythm, str(system)]
            )
        )
    out = Path(args.out)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"{page_id}: parts={len(parts)} notes={len(notes)} measures={measure_total} transpose={transpose}")


if __name__ == "__main__":
    main()
