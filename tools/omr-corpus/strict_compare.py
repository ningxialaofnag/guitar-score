#!/usr/bin/env python3
"""R206 逐音严格对比：不再用「小节内音高多重集」代替逐音评测。

口径（完整说明见 docs/quality/TRUTH.md）：

- 以印出事件为单位，休止符也独立成事件；解析 `<backup>/<forward>` 得到真实 onset，
  以 quarter-beat（四分音符=1）的 Fraction 保存，不用浮点容差。
- 发音音高同时保留写谱音高（step/alter/octave）和折过 8vb/transpose 的发声音高。
- 主指标 `strict_note_accuracy` 要求同一小节内的同一事件同时命中：发声音高、写谱拼写、
  onset、时值、tuplet 比值、倚音身份和延音线标记。声部/和弦分组另报，不混进逐音主指标。
- 配对用小节内保序 DP：成对代价 < 删除+插入才配成「错识」，否则分别是漏识/多识。
  错识再按字段分类；漏识=真值没配上，多识=识别结果没配上。配对是诊断口径，
  「全对」从来只看严格全字段相等的数量。
- 另报谱表/调号/拍号的有效状态、小节数、休止符、连音线/延音线。小节按页内下标严格对齐，
  不做跨小节跳过的「对齐 F1」美化。
"""

from __future__ import annotations

import argparse
import json
import re
from dataclasses import dataclass
from fractions import Fraction
from pathlib import Path
import xml.etree.ElementTree as ET

PC = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
NOTE_FIELDS = ("pitch", "spelling", "onset", "duration", "tuplet", "grace", "tie")
STRUCTURE_FIELDS = ("voice", "staff", "chord_group")


@dataclass(frozen=True)
class Event:
    measure: int
    order: int
    onset: Fraction
    duration: Fraction
    is_rest: bool
    sounding: int | None
    written: int | None
    step: str | None
    alter: int | None
    octave: int | None
    voice: str
    staff: str
    grace: bool
    tie: tuple[str, ...]
    timemod: tuple[int, int] | None
    chord: bool
    chord_group: tuple[tuple[int, int | None, int | None], ...]


@dataclass
class MeasureState:
    events: list[Event]
    time_sig: tuple[int, int] | None
    key_fifths: int | None
    clef: tuple[str, str, int] | None
    quarter_length: Fraction


@dataclass
class ParsedScore:
    measures: list[MeasureState]
    slurs: list[tuple[int, Fraction, int | None, int, Fraction, int | None, str]]


def _fraction(text: str | None) -> Fraction:
    return Fraction(text or "0")


def _pitch(step: str, alter: int, octave: int) -> int:
    return (octave + 1) * 12 + PC[step] + alter


def _read_measure_attributes(measure: ET.Element, state: dict) -> None:
    """把 measure 里出现的 attributes 按文档顺序作用于 state（只需要第一谱表）。"""
    for child in list(measure):
        if child.tag == "attributes":
            divisions = child.findtext("divisions")
            if divisions:
                state["divisions"] = int(divisions)
            key = child.find("key")
            if key is not None:
                fifths = key.findtext("fifths")
                if fifths is not None:
                    state["key"] = int(fifths)
            time = child.find("time")
            if time is not None:
                beats = time.findtext("beats")
                beat_type = time.findtext("beat-type")
                if beats and beat_type:
                    state["time"] = (int(beats), int(beat_type))
            for clef in child.findall("clef"):
                number = clef.get("number", "1")
                state["clefs"][number] = (
                    (clef.findtext("sign") or "").upper(),
                    clef.findtext("line") or "",
                    int(clef.findtext("clef-octave-change") or "0"),
                )
            for transpose in child.findall("transpose"):
                chromatic = transpose.findtext("chromatic")
                state["transpose"] = int(chromatic or "0")


def parse_musicxml(path: Path) -> ParsedScore:
    root = ET.parse(str(path)).getroot()
    parts = root.findall("part")
    if not parts:
        raise ValueError(f"{path}: 没有 part")
    # 这套质量语料是独奏谱；多 part 扩展前显式拒绝，避免把钢琴误塞进一个声部。
    if len(parts) != 1:
        raise ValueError(f"{path}: strict_compare 目前只接受单 part 谱（实际 {len(parts)}）")
    part = parts[0]
    state: dict = {
        "divisions": 1,
        "key": None,
        "time": None,
        "clefs": {},
        "transpose": 0,
    }
    measures: list[MeasureState] = []
    slur_starts: dict[tuple[str, str], list[tuple[int, Fraction, int | None]]] = {}
    slurs: list[tuple[int, Fraction, int | None, int, Fraction, int | None, str]] = []

    for measure_index, measure in enumerate(part.findall("measure")):
        _read_measure_attributes(measure, state)
        divisions = int(state["divisions"])
        cursor = Fraction(0)
        last_onset = Fraction(0)
        last_pitch_for_chord: int | None = None
        measure_events: list[Event] = []
        order = 0
        for child in list(measure):
            tag = child.tag
            if tag == "backup":
                cursor -= _fraction(child.findtext("duration")) / divisions
                continue
            if tag == "forward":
                cursor += _fraction(child.findtext("duration")) / divisions
                continue
            if tag != "note":
                continue
            is_grace = child.find("grace") is not None
            is_frame = child.find("rest") is not None
            chord = child.find("chord") is not None
            if chord:
                onset = last_onset
            else:
                onset = cursor
                last_onset = onset
            dur_ticks = _fraction(child.findtext("duration"))
            duration = Fraction(0) if is_grace else dur_ticks / divisions

            step = octave = None
            alter = 0
            written = sounding = None
            if not is_frame:
                pitch = child.find("pitch")
                if pitch is None:
                    raise ValueError(f"{path}: 第 {measure_index + 1} 小节音符没有 pitch/rest")
                step = pitch.findtext("step")
                alter = int(pitch.findtext("alter") or "0")
                octave = int(pitch.findtext("octave"))
                written = _pitch(step, alter, octave)
                clef_no = child.findtext("staff") or "1"
                sign, _line, octave_change = state["clefs"].get(clef_no, ("G", "2", 0))
                sounding = written + 12 * octave_change + state["transpose"] if sign else written

            tm = child.find("time-modification")
            timemod = None
            if tm is not None and tm.findtext("actual-notes") and tm.findtext("normal-notes"):
                timemod = (int(tm.findtext("actual-notes")), int(tm.findtext("normal-notes")))
            ties = {t.get("type") for t in child.findall("tie") if t.get("type")}
            ties |= {t.get("type") for t in child.findall("./notations/tied") if t.get("type")}

            voice = child.findtext("voice") or "1"
            staff = child.findtext("staff") or "1"
            # 连音线：以 (number, voice) 成对；找不到起点的孤立 stop 留作不完整线。
            for slur in child.findall("./notations/slur"):
                kind = slur.get("type") or ""
                number = slur.get("number") or "1"
                key = (number, voice)
                if kind == "start":
                    slur_starts.setdefault(key, []).append((measure_index, onset, sounding))
                elif kind == "stop" and slur_starts.get(key):
                    sm, so, sp = slur_starts[key].pop()
                    slurs.append((sm, so, sp, measure_index, onset, sounding, "slur"))

            measure_events.append(
                Event(
                    measure=measure_index,
                    order=order,
                    onset=onset,
                    duration=duration,
                    is_rest=is_frame,
                    sounding=sounding,
                    written=written,
                    step=step,
                    alter=alter if not is_frame else None,
                    octave=octave,
                    voice=voice,
                    staff=staff,
                    grace=is_grace,
                    tie=tuple(sorted(ties)),
                    timemod=timemod,
                    chord=chord,
                    chord_group=(),
                )
            )
            order += 1
            if not chord and not is_grace:
                cursor += dur_ticks / divisions
            last_pitch_for_chord = sounding

        # chord_group 是比较声部/和弦关系用的、与 note_id 无关的内容签名。
        groups: dict[tuple[Fraction, str, str], list[Event]] = {}
        for e in measure_events:
            groups.setdefault((e.onset, e.voice, e.staff), []).append(e)
        built: list[Event] = []
        for e in measure_events:
            members = groups[(e.onset, e.voice, e.staff)]
            signature = tuple(sorted(
                (m.sounding if m.sounding is not None else -1, m.written, m.octave)
                for m in members
            ))
            built.append(Event(**{**e.__dict__, "chord_group": signature}))

        # 小节长度：首选拍号名义值；无拍号时退回本小节实际用到的最大位置。
        nominal = None
        if state["time"] is not None:
            beats, beat_type = state["time"]
            nominal = Fraction(beats * 4, beat_type)
        measure_end = max(
            [cursor] + [e.onset + e.duration for e in built if not e.grace and not e.is_rest],
            default=Fraction(0),
        )
        measures.append(
            MeasureState(
                events=built,
                time_sig=state["time"],
                key_fifths=state["key"],
                clef=state["clefs"].get("1"),
                quarter_length=nominal if nominal is not None else measure_end,
            )
        )
    return ParsedScore(measures=measures, slurs=slurs)


def _pair_cost(t: Event, p: Event) -> int | None:
    """返回配对代价；None 表示这两事件不再同一类（音/休止）。"""
    if t.is_rest != p.is_rest:
        return None
    cost = 0
    if t.onset != p.onset:
        cost += 4
    if t.duration != p.duration:
        cost += 2
    if t.sounding != p.sounding:
        cost += 3
    if (t.step, t.alter, t.octave) != (p.step, p.alter, p.octave):
        cost += 1
    if t.timemod != p.timemod:
        cost += 2
    if t.grace != p.grace:
        cost += 4
    if t.tie != p.tie:
        cost += 2
    # 声部/和弦只用于诊断错配，不决定严格音符是否成立。
    if t.voice != p.voice:
        cost += 1
    if t.staff != p.staff:
        cost += 1
    if t.chord_group != p.chord_group:
        cost += 1
    return cost


def align_events(truth: list[Event], pred: list[Event], *, max_pair_cost: int = 12):
    """小节内保序 DP。返回 (pairs, truth_unmatched, pred_unmatched)。

    删除或插入任一侧代价为 10；只有成对代价 < 20 才可能成为错识。把 max_pair_cost
    做得小于 20，是为了不把毫无共同点的两个事件硬凑成「错识」。
    """
    t_sorted = sorted(truth, key=lambda e: (e.onset, e.grace, e.sounding or -1, e.order))
    p_sorted = sorted(pred, key=lambda e: (e.onset, e.grace, e.sounding or -1, e.order))
    nt, np = len(t_sorted), len(p_sorted)
    gap = 10
    dp = [[0] * (np + 1) for _ in range(nt + 1)]
    back = [[""] * (np + 1) for _ in range(nt + 1)]
    for i in range(1, nt + 1):
        dp[i][0] = i * gap
        back[i][0] = "del"
    for j in range(1, np + 1):
        dp[0][j] = j * gap
        back[0][j] = "ins"
    for i in range(1, nt + 1):
        for j in range(1, np + 1):
            best = dp[i - 1][j] + gap
            choice = "del"
            if dp[i][j - 1] + gap < best:
                best = dp[i][j - 1] + gap
                choice = "ins"
            c = _pair_cost(t_sorted[i - 1], p_sorted[j - 1])
            if c is not None and c <= max_pair_cost and dp[i - 1][j - 1] + c < best:
                best = dp[i - 1][j - 1] + c
                choice = "pair"
            dp[i][j] = best
            back[i][j] = choice
    pairs: list[tuple[Event, Event, list[str]]] = []
    t_un: list[Event] = []
    p_un: list[Event] = []
    i, j = nt, np
    while i > 0 or j > 0:
        if i > 0 and j > 0 and back[i][j] == "pair":
            t, p = t_sorted[i - 1], p_sorted[j - 1]
            diffs = []
            if t.sounding != p.sounding:
                diffs.append("pitch")
            if (t.step, t.alter, t.octave) != (p.step, p.alter, p.octave):
                diffs.append("spelling")
            if t.onset != p.onset:
                diffs.append("onset")
            if t.duration != p.duration:
                diffs.append("duration")
            if t.timemod != p.timemod:
                diffs.append("tuplet")
            if t.grace != p.grace:
                diffs.append("grace")
            if t.tie != p.tie:
                diffs.append("tie")
            if t.voice != p.voice:
                diffs.append("voice")
            if t.staff != p.staff:
                diffs.append("staff")
            if t.chord_group != p.chord_group:
                diffs.append("chord_group")
            pairs.append((t, p, diffs))
            i -= 1
            j -= 1
        elif i > 0 and (j == 0 or back[i][j] == "del"):
            t_un.append(t_sorted[i - 1])
            i -= 1
        else:
            p_un.append(p_sorted[j - 1])
            j -= 1
    return pairs, t_un, p_un


def _state_list(parsed: ParsedScore) -> list[tuple]:
    return [(m.time_sig, m.key_fifths, m.clef) for m in parsed.measures]


def _page_truth(parsed: ParsedScore, start_measure: int, end_measure: int) -> list[MeasureState]:
    """取全书 1-based 闭区间的真值页，并把事件重新编号为 0-based 页内小节。"""
    result: list[MeasureState] = []
    for local, global_index in enumerate(range(start_measure - 1, end_measure)):
        m = parsed.measures[global_index]
        ev = [Event(**{**e.__dict__, "measure": local}) for e in m.events]
        result.append(MeasureState(ev, m.time_sig, m.key_fifths, m.clef, m.quarter_length))
    return result


def _summarize_page(
    truth: list[MeasureState],
    pred: ParsedScore,
    *,
    page_id: str,
    global_truth: list[MeasureState] | None = None,
) -> dict:
    """对一页比较；pred 的小节从 0 开始编号。"""
    tm = len(truth)
    pm = len(pred.measures)
    count = max(tm, pm)
    pairs: list[tuple[Event, Event, list[str]]] = []
    t_un: list[Event] = []
    p_un: list[Event] = []
    per_measure = []
    for mi in range(count):
        te = truth[mi].events if mi < tm else []
        pe = pred.measures[mi].events if mi < pm else []
        ps, tu, pu = align_events(te, pe)
        pairs += ps
        t_un += tu
        p_un += pu
        per_measure.append({
            "measure": mi + 1,
            "truth_events": len(te),
            "pred_events": len(pe),
            "paired": len(ps),
            "strict_core": sum(
                1 for _t, _p, d in ps
                if not any(k in NOTE_FIELDS for k in d)
            ),
            "strict_full": sum(1 for _t, _p, d in ps if not d),
            "wrong": sum(1 for _t, _p, d in ps if d),
            "miss": len(tu),
            "extra": len(pu),
        })

    # 结构字段、小节长度。
    time_mismatch = sum(1 for i in range(min(tm, pm)) if truth[i].time_sig != pred.measures[i].time_sig)
    key_mismatch = sum(1 for i in range(min(tm, pm)) if truth[i].key_fifths != pred.measures[i].key_fifths)
    clef_mismatch = sum(1 for i in range(min(tm, pm)) if truth[i].clef != pred.measures[i].clef)
    # 多出的谓词小节和真值小节按各自 length；仅用于显示。
    measure_ok = tm == pm

    def is_strict_all(t: Event, d: list[str]) -> bool:
        return not d

    t_pitched = [e for m in truth for e in m.events if not e.is_rest]
    t_rest = [e for m in truth for e in m.events if e.is_rest]
    p_pitched = [e for m in pred.measures for e in m.events if not e.is_rest]
    p_rest = [e for m in pred.measures for e in m.events if e.is_rest]
    pairs_pitched = [(t, p, d) for t, p, d in pairs if not t.is_rest]
    pairs_rest = [(t, p, d) for t, p, d in pairs if t.is_rest]
    strict_pitched = sum(1 for _t, _p, d in pairs_pitched if not any(k in NOTE_FIELDS for k in d))
    strict_rest = sum(1 for _t, _p, d in pairs_rest if not any(k in NOTE_FIELDS for k in d))
    strict_all = strict_pitched + strict_rest
    wrong_pitched = sum(1 for _t, _p, d in pairs_pitched if any(k in NOTE_FIELDS for k in d))
    wrong_rest = sum(1 for _t, _p, d in pairs_rest if any(k in NOTE_FIELDS for k in d))
    grouping_wrong = sum(
        1 for _t, _p, d in pairs
        if d and not any(k in NOTE_FIELDS for k in d)
    )
    miss_pitched = sum(1 for e in t_un if not e.is_rest)
    miss_rest = sum(1 for e in t_un if e.is_rest)
    extra_pitched = sum(1 for e in p_un if not e.is_rest)
    extra_rest = sum(1 for e in p_un if e.is_rest)
    # 节奏：只看事件是否以同样的小节/onset/时值/tuplet/倚音身份出现（pitch 可错）。
    rhythm_ok = sum(
        1 for t, _p, _d in pairs
        if not t.is_rest and all(k not in _d for k in ("onset", "duration", "tuplet", "grace"))
    )
    rest_rhythm_ok = sum(
        1 for t, _p, d in pairs
        if t.is_rest and all(k not in d for k in ("onset", "duration", "tuplet", "grace"))
    )
    field_counts = {k: 0 for k in NOTE_FIELDS + STRUCTURE_FIELDS}
    for _t, _p, d in pairs:
        for k in d:
            field_counts[k] = field_counts.get(k, 0) + 1
    # 严格全对要求声部和弦也对（主指标 strict_note 不含分组）。
    strict_full = sum(
        1 for t, _p, d in pairs
        if not d
    )

    def frac(num: int, den: int) -> float:
        return num / den if den else 0.0

    return {
        "page_id": page_id,
        "truth_measures": tm,
        "pred_measures": pm,
        "measure_count_ok": measure_ok,
        "time_mismatch_measures": time_mismatch,
        "key_mismatch_measures": key_mismatch,
        "clef_mismatch_measures": clef_mismatch,
        "truth_events": len(t_pitched) + len(t_rest),
        "pred_events": len(p_pitched) + len(p_rest),
        "truth_pitched": len(t_pitched),
        "pred_pitched": len(p_pitched),
        "truth_rests": len(t_rest),
        "pred_rests": len(p_rest),
        "truth_grace": sum(1 for e in t_pitched if e.grace),
        "pred_grace": sum(1 for e in p_pitched if e.grace),
        "truth_ties": sum(1 for e in t_pitched if e.tie),
        "pred_ties": sum(1 for e in p_pitched if e.tie),
        "truth_slurs": None,  # caller fills this from the full-book truth page slice
        "paired": len(pairs),
        "correct_strict_notes": strict_pitched,
        "wrong_notes": wrong_pitched,
        "grouping_wrong_notes": grouping_wrong,
        "miss_notes": miss_pitched,
        "extra_notes": extra_pitched,
        "strict_note_accuracy": frac(strict_pitched, len(t_pitched)),
        "strict_all_events": strict_all,
        "strict_all_event_accuracy": frac(strict_all, len(t_pitched) + len(t_rest)),
        "strict_full_events": strict_full,
        "strict_full_accuracy": frac(strict_full, len(t_pitched) + len(t_rest)),
        "rhythm_ok_notes": rhythm_ok,
        "rhythm_accuracy": frac(rhythm_ok, len(t_pitched)),
        "rest_strict_ok": strict_rest,
        "rest_strict_accuracy": frac(strict_rest, len(t_rest)),
        "rest_rhythm_ok": rest_rhythm_ok,
        "miss_rests": miss_rest,
        "extra_rests": extra_rest,
        "field_counts": field_counts,
        "page_zero_wrong": (
            wrong_pitched == 0 and wrong_rest == 0 and grouping_wrong == 0
            and extra_pitched == 0 and extra_rest == 0
            and time_mismatch == 0 and key_mismatch == 0 and clef_mismatch == 0
        ),
        "page_zero_miss": miss_pitched == 0 and miss_rest == 0,
        # 「全对」用含声部/和弦分组的全字段口径；另外保留不含分组的逐音核心口径。
        "page_core_perfect": (strict_all == len(t_pitched) + len(t_rest) and len(p_pitched) + len(p_rest) == len(t_pitched) + len(t_rest)
                              and tm == pm and time_mismatch == 0 and key_mismatch == 0 and clef_mismatch == 0),
        "page_perfect": (strict_full == len(t_pitched) + len(t_rest) and strict_full == strict_all
                         and len(p_pitched) + len(p_rest) == len(t_pitched) + len(t_rest)
                         and tm == pm and time_mismatch == 0 and key_mismatch == 0 and clef_mismatch == 0),
        "per_measure": per_measure,
    }


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--truth", required=True, help="全书真值 MusicXML")
    ap.add_argument("--truth-page-map", required=True, help="JSON: [{\"page\":\"p01\",\"first\":1,\"last\":25}, ...]")
    ap.add_argument("--omr-dir", required=True, help="按页 <page>.musicxml")
    ap.add_argument("--out", required=True, help="输出目录")
    args = ap.parse_args()
    out = Path(args.out)
    out.mkdir(parents=True, exist_ok=True)
    truth_book = parse_musicxml(Path(args.truth))
    page_map = json.loads(Path(args.truth_page_map).read_text())

    rows = []
    for item in page_map:
        page_id = item["page"]
        first, last = int(item["first"]), int(item["last"])
        truth = _page_truth(truth_book, first, last)
        pred = parse_musicxml(Path(args.omr_dir) / f"{page_id}.musicxml")
        # 真值连音线只保留本页区间内的弧。
        truth_slurs = [
            s for s in truth_book.slurs
            if first - 1 <= s[0] <= last - 1 and first - 1 <= s[3] <= last - 1
        ]
        row = _summarize_page(truth, pred, page_id=page_id)
        row["truth_slurs"] = len(truth_slurs)
        row["pred_slurs"] = len(pred.slurs)
        rows.append(row)

    total_keys = [
        "truth_events", "pred_events", "truth_pitched", "pred_pitched", "truth_rests",
        "pred_rests", "truth_grace", "pred_grace", "truth_ties", "pred_ties",
        "truth_slurs", "pred_slurs", "correct_strict_notes", "wrong_notes", "grouping_wrong_notes", "miss_notes",
        "extra_notes", "strict_all_events", "strict_full_events", "rhythm_ok_notes",
        "rest_strict_ok", "rest_rhythm_ok", "miss_rests", "extra_rests",
    ]
    total = {k: sum(int(r.get(k) or 0) for r in rows) for k in total_keys}
    total["time_mismatch_measures"] = sum(r["time_mismatch_measures"] for r in rows)
    total["key_mismatch_measures"] = sum(r["key_mismatch_measures"] for r in rows)
    total["clef_mismatch_measures"] = sum(r["clef_mismatch_measures"] for r in rows)
    total["field_counts"] = {
        k: sum(r["field_counts"].get(k, 0) for r in rows)
        for k in sorted({k for r in rows for k in r["field_counts"]})
    }
    total["strict_note_accuracy"] = total["correct_strict_notes"] / total["truth_pitched"] if total["truth_pitched"] else 0
    total["strict_all_event_accuracy"] = total["strict_all_events"] / total["truth_events"] if total["truth_events"] else 0
    total["strict_full_accuracy"] = total["strict_full_events"] / total["truth_events"] if total["truth_events"] else 0
    total["rhythm_accuracy"] = total["rhythm_ok_notes"] / total["truth_pitched"] if total["truth_pitched"] else 0
    total["rest_strict_accuracy"] = total["rest_strict_ok"] / total["truth_rests"] if total["truth_rests"] else 0
    total["page_perfect_count"] = sum(1 for r in rows if r["page_perfect"])
    total["whole_piece_perfect"] = (
        all(r["page_perfect"] for r in rows)
        and total["time_mismatch_measures"] == 0
        and total["key_mismatch_measures"] == 0
        and total["clef_mismatch_measures"] == 0
    )
    total["whole_piece_zero_wrong"] = (
        total["wrong_notes"] == 0 and total["grouping_wrong_notes"] == 0
        and total["extra_notes"] == 0 and total["extra_rests"] == 0
    )
    total["whole_piece_zero_miss"] = total["miss_notes"] == 0 and total["miss_rests"] == 0
    total["pages"] = rows
    (out / "strict-report.json").write_text(json.dumps(total, ensure_ascii=False, indent=2), encoding="utf-8")

    lines = [
        "# 逐音严格对比 report",
        "",
        "| 页 | 真值/识别音 | 严格正确 | 错识 | 漏音 | 多音 | 逐音严格正确率 | 节奏正确率 | 小节数 | 拍号错小节 | 调号错小节 | 逐页全对 |",
        "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---|",
    ]
    for r in rows:
        lines.append(
            f"| {r['page_id']} | {r['truth_pitched']}/{r['pred_pitched']} | {r['correct_strict_notes']} | "
            f"{r['wrong_notes']} | {r['miss_notes']} | {r['extra_notes']} | "
            f"{r['strict_note_accuracy']:.4f} | {r['rhythm_accuracy']:.4f} | "
            f"{r['truth_measures']}/{r['pred_measures']} | {r['time_mismatch_measures']} | "
            f"{r['key_mismatch_measures']} | {'是' if r['page_perfect'] else '否'} |"
        )
    lines += ["", f"整曲严格逐音正确率：{total['strict_note_accuracy']:.4%}；"
                  f"整曲全对：{'是' if total['whole_piece_perfect'] else '否'}；"
                  f"整曲零错：{'是' if total['whole_piece_zero_wrong'] else '否'}；"
                  f"整曲零漏：{'是' if total['whole_piece_zero_miss'] else '否'}。"]
    (out / "strict-report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("\n".join(lines))


if __name__ == "__main__":
    main()
