#!/usr/bin/env python3
"""黄金集校验器（T-0003，A7）。

只使用 Python 标准库。它独立于 `core/theory` 的 Kotlin 实现，按
`FretboardTableTest.kt` 里同一张 120 位期望表重算指板，再逐首检查：

  1. 标注 JSON 的结构/字段（以 `contracts/schema/fingering-result.schema.json` 的
     required 列表为准；契约改了这里会红）；
  2. MusicXML 能被独立解析，小节、拍号、谱号八度、音高与标注一致；
  3. 每个「需要发声」的线性事件恰好一条 assignment；休止与纯延音终点没有；
  4. `弦 + 品 → 音高` 与谱面音高一致（120 位指板表逐点交叉验证）；
  5. 同一时刻同一弦冲突 = 0；同一弦上时间重叠 = 0；左手手指 ≤4、同指不同品 = 0；
  6. 把位 / 手型跨度 ≤4 品 / 横按组 / 换把次数 / 最大伸展 / 延音保持；
  7. 击勾弦与滑音的方向、同弦、右手为空、把位一致（击勾）；
  8. 覆盖度：五首并集必须出现横按、部分横按、换把、空弦、高把位、击勾弦、滑音、
     连音（延音）、和弦、p/i/m/a。

用法：
    python3 core-test/golden/check_golden.py
    python3 core-test/golden/check_golden.py --verbose
    python3 core-test/golden/check_golden.py --piece sor-b-minor-study
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any, Iterable

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
FINGERING_SCHEMA = ROOT / "contracts" / "schema" / "fingering-result.schema.json"
CURRENT_YEAR = 2026

# 标准定弦：1 弦 = 高音 E4，6 弦 = 低音 E2
OPEN_MIDI = {1: 64, 2: 59, 3: 55, 4: 50, 5: 45, 6: 40}
STEP_PC = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
MAX_FRET = 19
TICKS_PER_QUARTER = 480
DIVISIONS = 4

# FretboardTableTest.kt 里的手写 120 位期望表（MIDI，弦 1→6，品 0→19）。
# 这是与 Kotlin 侧交叉验证的锚点；不是从本项目的 Python 逻辑推导出来的。
EXPECTED_120 = {
    1: [64, 65, 66, 67, 68, 69, 70, 71, 72, 73, 74, 75, 76, 77, 78, 79, 80, 81, 82, 83],
    2: [59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72, 73, 74, 75, 76, 77, 78],
    3: [55, 56, 57, 58, 59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72, 73, 74],
    4: [50, 51, 52, 53, 54, 55, 56, 57, 58, 59, 60, 61, 62, 63, 64, 65, 66, 67, 68, 69],
    5: [45, 46, 47, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57, 58, 59, 60, 61, 62, 63, 64],
    6: [40, 41, 42, 43, 44, 45, 46, 47, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57, 58, 59],
}

REQUIRED_GLOBAL_COVERAGE = {
    "open_strings", "partial_barre", "full_barre", "position_shift",
    "high_position", "hammer_on", "pull_off", "slide", "tie", "chord",
    "right_hand_pima",
}
KNOWN_COVERAGE = REQUIRED_GLOBAL_COVERAGE | {"rest"}

WRAPPER_KEYS = {"schema", "piece", "musicxml", "tuning", "barres",
                "coverage_claim", "annotation", "fingering_result"}


# ── 结果收集 ─────────────────────────────────────────────────────────────────

class Checker:
    def __init__(self, verbose: bool = False) -> None:
        self.verbose = verbose
        self.errors: list[str] = []
        self.notes: list[str] = []

    def fail(self, message: str) -> None:
        self.errors.append(message)

    def note(self, message: str) -> None:
        if self.verbose:
            self.notes.append(message)


@dataclass
class PieceReport:
    slug: str
    errors: list[str] = field(default_factory=list)
    stats: dict[str, Any] = field(default_factory=dict)

    @property
    def ok(self) -> bool:
        return not self.errors


# ── 指板表 ───────────────────────────────────────────────────────────────────

def midi_name(midi: int) -> str:
    names = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    return f"{names[midi % 12]}{midi // 12 - 1}"


def build_fretboard() -> dict[int, list[int]]:
    return {s: [OPEN_MIDI[s] + f for f in range(MAX_FRET + 1)] for s in range(1, 7)}


def cross_check_fretboard() -> list[str]:
    """独立重算 120 位，并与 Kotlin 测试的期望表逐点对比。"""
    errors: list[str] = []
    table = build_fretboard()
    if set(table) != set(EXPECTED_120):
        errors.append("指板表弦号集合与期望表不一致")
    checked = 0
    for string in range(1, 7):
        for fret in range(0, MAX_FRET + 1):
            got = table[string][fret]
            want = EXPECTED_120[string][fret]
            if got != want:
                errors.append(
                    f"指板表 {string} 弦 {fret} 品：重算 {got}（{midi_name(got)}）"
                    f" 与 FretboardTableTest 期望 {want}（{midi_name(want)}）不一致"
                )
            checked += 1
    # 契约 KnowledgeBase 的两个锚点
    if table[1][0] != 64:
        errors.append("fretPitch(1, 0) 必须为 64（E4）")
    if table[6][0] != 40:
        errors.append("fretPitch(6, 0) 必须为 40（E2）")
    if checked != 120:
        errors.append(f"指板表检查了 {checked} 位，不是 120 位")
    return errors


KOTLIN_FRETBOARD_TEST = (
    ROOT / "core/theory/src/commonTest/kotlin/com/guitarscore/core/theory/FretboardTableTest.kt"
)


def cross_check_kotlin_source() -> list[str]:
    """把嵌入的期望表与 Kotlin 测试源码里的 120 条 Expected 逐条对齐。

    这不是「跑 Kotlin」，而是防止 Python 侧的期望表悄悄漂移：如果 A2 改了
    FretboardTableTest.kt 的 120 位而黄金集没跟上，这里会红。
    """
    errors: list[str] = []
    if not KOTLIN_FRETBOARD_TEST.exists():
        return errors  # 源码不在时跳过（不算失败；main 会打印说明）
    source = KOTLIN_FRETBOARD_TEST.read_text(encoding="utf-8")
    found = re.findall(r'Expected\((\d+),\s*"([A-G][#b]?-?\d+)"\)', source)
    if len(found) != 120:
        errors.append(
            f"FretboardTableTest.kt 里 Expected(...) 有 {len(found)} 条，期望 120 条"
        )
        return errors
    flat_expected = [midi for s in range(1, 7) for midi in EXPECTED_120[s]]
    for i, (midi_s, name) in enumerate(found):
        midi = int(midi_s)
        if midi != flat_expected[i]:
            errors.append(
                f"第 {i + 1} 条 Expected：源码 {midi}（{name}），"
                f"嵌入表 {flat_expected[i]}（{midi_name(flat_expected[i])}）"
            )
        if midi_name(midi) != name:
            errors.append(f"第 {i + 1} 条 Expected：MIDI {midi} 的音名是 {midi_name(midi)}，源码写 {name}")
    return errors


# ── MusicXML 解析（独立于 Kotlin 实现） ─────────────────────────────────────

def local(tag: str) -> str:
    return tag.rsplit("}", 1)[-1]


def child(el: ET.Element, name: str) -> ET.Element | None:
    for c in el:
        if local(c.tag) == name:
            return c
    return None


def children(el: ET.Element, name: str) -> list[ET.Element]:
    return [c for c in el if local(c.tag) == name]


def text(el: ET.Element | None) -> str | None:
    if el is None or el.text is None:
        return None
    return el.text.strip()


def int_text(el: ET.Element | None, default: int | None = None) -> int | None:
    raw = text(el)
    if raw is None or raw == "":
        return default
    try:
        return int(raw)
    except ValueError:
        return default


@dataclass
class Event:
    measure: int
    seq: int
    note_id: str
    onset: int             # 小节内，十六分音符单位
    abs_onset: int         # 全曲，十六分音符单位
    duration: int
    voice: int
    is_rest: bool
    pitch: int | None
    tie_start: bool
    tie_stop: bool
    chord_group: int       # 同和弦共享
    chord_size: int
    slur_starts: list[tuple[str, str]] = field(default_factory=list)
    slur_stops: list[tuple[str, str]] = field(default_factory=list)
    linear_index: int = -1
    held_end: int = -1     # 延音链末端（含），-1 表示未算

    @property
    def is_pure_tie_stop(self) -> bool:
        return self.tie_stop and not self.tie_start

    @property
    def needs_assignment(self) -> bool:
        return (not self.is_rest) and (not self.is_pure_tie_stop)


@dataclass
class ParsedScore:
    path: Path
    measures: int
    divisions: int
    ticks_per_quarter: int
    beats: int
    beat_type: int
    clef_octave_shift: int
    events: list[Event]                    # 已按播放顺序（线性）排列
    events_by_id: dict[str, list[Event]]
    slurs: list[tuple[str, str, str]]      # from_note_id, to_note_id, kind
    tie_errors: list[str]


def parse_musicxml(path: Path) -> ParsedScore:
    errors: list[str] = []
    root = ET.fromstring(path.read_bytes())
    if local(root.tag) != "score-partwise":
        raise ValueError(f"{path}: 根元素不是 score-partwise，而是 {local(root.tag)}")
    parts = children(root, "part")
    if len(parts) != 1:
        raise ValueError(f"{path}: 黄金集第一版只支持单 part，实际 {len(parts)} 个")
    part = parts[0]
    measures = children(part, "measure")
    divisions = None
    ticks_per_quarter = None
    beats = beat_type = None
    clef_shift = 0
    clef_seen = False

    all_events: list[Event] = []
    events_by_measure: list[list[Event]] = []
    abs_cursor = 0
    chord_group_seq = 0
    for m_idx, measure in enumerate(measures):
        onset = 0
        last_onset = 0
        last_group: int | None = None
        measure_events: list[Event] = []
        seq = 0
        for el in measure:
            tag = local(el.tag)
            if tag == "attributes":
                d = int_text(child(el, "divisions"))
                if d is not None:
                    divisions = d
                t = int_text(child(el, "ticks-per-quarter"))  # 非标准，仅兜底
                if t is not None:
                    ticks_per_quarter = t
                time_el = child(el, "time")
                if time_el is not None:
                    b = int_text(child(time_el, "beats"))
                    bt = int_text(child(time_el, "beat-type"))
                    if b and bt:
                        beats, beat_type = b, bt
                key_el = child(el, "key")
                if key_el is not None and child(key_el, "fifths") is None:
                    errors.append(f"{path}: 第 {m_idx + 1} 小节 key 缺 fifths")
                for clef in children(el, "clef"):
                    shift = int_text(child(clef, "clef-octave-change"), 0) or 0
                    if clef_seen and shift != clef_shift:
                        errors.append(
                            f"{path}: 第 {m_idx + 1} 小节出现不同的谱号八度位移，"
                            "黄金集第一版不支持中途换谱号"
                        )
                    clef_shift = shift
                    clef_seen = True
            elif tag == "backup":
                onset -= int_text(child(el, "duration"), 0) or 0
                if onset < 0:
                    errors.append(f"{path}: 第 {m_idx + 1} 小节 backup 越过小节起点")
                    onset = 0
            elif tag == "forward":
                onset += int_text(child(el, "duration"), 0) or 0
            elif tag == "note":
                seq += 1
                if child(el, "grace") is not None:
                    errors.append(
                        f"{path}: 第 {m_idx + 1} 小节含装饰音；首批黄金集不支持（H14）"
                    )
                is_chord = child(el, "chord") is not None
                is_rest = child(el, "rest") is not None
                dur = int_text(child(el, "duration"), 0) or 0
                if is_chord:
                    if last_group is None:
                        errors.append(f"{path}: 第 {m_idx + 1} 小节 chord 音符没有前一个音")
                    note_onset = last_onset
                    group = last_group if last_group is not None else -1
                else:
                    note_onset = onset
                    last_onset = onset
                    chord_group_seq += 1
                    group = chord_group_seq
                    last_group = group
                    onset += dur
                voice_raw = text(child(el, "voice")) or "1"
                voice = int(voice_raw) - 1 if voice_raw.isdigit() else 0
                pitch = None
                if not is_rest:
                    p = child(el, "pitch")
                    if p is None:
                        errors.append(f"{path}: 第 {m_idx + 1} 小节 note 既非 rest 也非 pitch")
                    else:
                        step = text(child(p, "step"))
                        alter = int_text(child(p, "alter"), 0) or 0
                        octave = int_text(child(p, "octave"))
                        if step not in STEP_PC or octave is None:
                            errors.append(f"{path}: 第 {m_idx + 1} 小节音高缺 step/octave")
                        else:
                            written = (octave + 1) * 12 + STEP_PC[step] + alter
                            pitch = written + 12 * clef_shift
                tie_start = tie_stop = False
                for tie_el in children(el, "tie"):
                    role = tie_el.get("type")
                    if role == "start":
                        tie_start = True
                    elif role == "stop":
                        tie_stop = True
                    elif role == "continue":
                        tie_start = tie_stop = True
                for notations in children(el, "notations"):
                    for tied in children(notations, "tied"):
                        role = tied.get("type")
                        if role == "start":
                            tie_start = True
                        elif role == "stop":
                            tie_stop = True
                        elif role == "continue":
                            tie_start = tie_stop = True
                starts: list[tuple[str, str]] = []
                stops: list[tuple[str, str]] = []
                for notations in children(el, "notations"):
                    for slur in children(notations, "slur"):
                        number = slur.get("number") or "1"
                        role = slur.get("type")
                        key = f"slur:{number}"
                        if role == "start":
                            starts.append((key, "legato"))
                        elif role == "stop":
                            stops.append((key, "legato"))
                    for technical in children(notations, "technical"):
                        for tech in technical:
                            tag_kind = local(tech.tag)
                            if tag_kind not in ("hammer-on", "pull-off", "slide"):
                                continue
                            kind = tag_kind.replace("-", "_")
                            number = tech.get("number") or "1"
                            role = tech.get("type")
                            key = f"tech:{kind}:{number}"
                            if role == "start":
                                starts.append((key, kind))
                            elif role == "stop":
                                stops.append((key, kind))
                ev = Event(
                    measure=m_idx,
                    seq=seq,
                    note_id=f"n1-{m_idx}-{seq}",
                    onset=note_onset,
                    abs_onset=abs_cursor + note_onset,
                    duration=dur,
                    voice=voice,
                    is_rest=is_rest,
                    pitch=pitch,
                    tie_start=tie_start,
                    tie_stop=tie_stop,
                    chord_group=group,
                    chord_size=0,
                    slur_starts=starts,
                    slur_stops=stops,
                )
                measure_events.append(ev)
            elif tag in ("direction", "sound", "barline", "print", "harmony", "figured-bass"):
                continue
            else:
                # 未知元素不阻断：core/musicxml 也会把它放进 unparsed_nodes
                continue
        # 和弦组大小
        sizes: dict[int, int] = {}
        for ev in measure_events:
            sizes[ev.chord_group] = sizes.get(ev.chord_group, 0) + 1
        for ev in measure_events:
            ev.chord_size = sizes[ev.chord_group]
        events_by_measure.append(measure_events)
        # 小节时值检查：每个 onset 组只按第一个音推进时间
        meter_units = beats * (16 // beat_type) if beats and beat_type else None
        if meter_units:
            content = 0
            seen_groups: set[int] = set()
            for ev in measure_events:
                if ev.chord_group in seen_groups:
                    continue
                seen_groups.add(ev.chord_group)
                group = [x for x in measure_events if x.chord_group == ev.chord_group]
                content += min(group, key=lambda x: x.seq).duration
            if content != meter_units:
                errors.append(
                    f"{path}: 第 {m_idx + 1} 小节内容 {content} 个十六分音符，"
                    f"与拍号 {beats}/{beat_type}（{meter_units}）不符"
                )
            abs_cursor += meter_units
        all_events.extend(measure_events)

    # 全局线性顺序：逐小节，按 (onset, voice, note_id) 排
    ordered: list[Event] = []
    for m_idx, measure_events in enumerate(events_by_measure):
        for ev in sorted(measure_events, key=lambda e: (e.onset, e.voice, e.note_id)):
            ev.linear_index = len(ordered)
            ordered.append(ev)
    by_id: dict[str, list[Event]] = {}
    for ev in ordered:
        by_id.setdefault(ev.note_id, []).append(ev)

    if divisions is None:
        raise ValueError(f"{path}: 缺 <divisions>")
    if ticks_per_quarter is None:
        ticks_per_quarter = divisions * 120
    if beats is None or beat_type is None:
        raise ValueError(f"{path}: 缺 <time>")

    # 连音（slur/technical）配对
    spans: dict[tuple[str, str], list[str]] = {}
    stacks: dict[str, list[str]] = {}
    for ev in all_events:  # 文档顺序足够
        for key, kind in ev.slur_starts:
            stacks.setdefault(key, []).append(ev.note_id)
        for key, kind in ev.slur_stops:
            stack = stacks.get(key)
            if not stack:
                errors.append(f"{path}: {ev.note_id} 的 {key} stop 没有 start")
                continue
            from_id = stack.pop()
            spans.setdefault((from_id, ev.note_id), []).append(kind)
    for key, stack in stacks.items():
        if stack:
            errors.append(f"{path}: 连音 {key} 有未闭合的 start：{stack}")
    slurs: list[tuple[str, str, str]] = []
    for (from_id, to_id), kinds in spans.items():
        technical = [k for k in kinds if k != "legato"]
        kind = technical[0] if technical else "legato"
        if len(set(technical)) > 1:
            errors.append(f"{path}: {from_id}→{to_id} 同时有多个 technical 连音：{technical}")
        slurs.append((from_id, to_id, kind))

    # 延音配对 + 保持终点
    tie_errors: list[str] = []
    open_ties: dict[int, list[Event]] = {}
    for ev in all_events:
        if ev.is_rest:
            continue
        if ev.tie_start and not ev.tie_stop:
            open_ties.setdefault(ev.pitch or 0, []).append(ev)
        elif ev.tie_stop and not ev.tie_start:
            stack = open_ties.get(ev.pitch or 0)
            if not stack:
                tie_errors.append(f"{path}: {ev.note_id} 的延音 stop 没有 start（音高 {ev.pitch}）")
                continue
            start = stack.pop()
            start.held_end = (ev.abs_onset + ev.duration) * (ticks_per_quarter // divisions)
    for pitch, stack in open_ties.items():
        for ev in stack:
            tie_errors.append(f"{path}: {ev.note_id} 的延音 start 没有 stop（音高 {pitch}）")
    for ev in ordered:
        if ev.held_end < 0:
            ev.held_end = (ev.abs_onset + ev.duration) * (ticks_per_quarter // divisions)
        else:
            pass
    # onset/duration 换成 tick 便于比较
    for ev in ordered:
        ev.abs_onset = ev.abs_onset * (ticks_per_quarter // divisions)
        ev.duration = ev.duration * (ticks_per_quarter // divisions)
        ev.held_end = ev.held_end

    return ParsedScore(
        path=path,
        measures=len(measures),
        divisions=divisions,
        ticks_per_quarter=ticks_per_quarter,
        beats=beats,
        beat_type=beat_type,
        clef_octave_shift=clef_shift,
        events=ordered,
        events_by_id=by_id,
        slurs=slurs,
        tie_errors=tie_errors + errors,
    )


# ── 标注结构校验 ─────────────────────────────────────────────────────────────

def load_contract_schema() -> dict[str, Any]:
    if not FINGERING_SCHEMA.exists():
        raise SystemExit(f"找不到契约 schema：{FINGERING_SCHEMA}")
    return json.loads(FINGERING_SCHEMA.read_text(encoding="utf-8"))


def exact_keys(obj: Any, required: Iterable[str], where: str, errors: list[str]) -> None:
    if not isinstance(obj, dict):
        errors.append(f"{where}: 必须是 JSON 对象")
        return
    req = set(required)
    got = set(obj)
    missing = req - got
    extra = got - req
    if missing:
        errors.append(f"{where}: 缺字段 {sorted(missing)}")
    if extra:
        errors.append(f"{where}: 多余字段 {sorted(extra)}（schema 为 additionalProperties=false）")


def is_number(value: Any) -> bool:
    return isinstance(value, (int, float)) and not isinstance(value, bool)


def validate_fingering_shape(fr: dict[str, Any], schema: dict[str, Any],
                             where: str, errors: list[str]) -> None:
    requires = {
        "result": set(schema["required"]),
        "candidate": set(schema["$defs"]["fingering_solution"]["required"]),
        "assignment": set(schema["$defs"]["fingering_assignment"]["required"]),
        "cost": set(schema["$defs"]["cost_breakdown"]["required"]),
        "detail": set(schema["$defs"]["cost_detail"]["required"]),
    }
    exact_keys(fr, requires["result"], where, errors)
    if not isinstance(fr.get("candidates"), list):
        errors.append(f"{where}.candidates 必须是数组")
        return
    count = fr.get("candidate_count")
    if count != len(fr["candidates"]):
        errors.append(f"{where}: candidate_count={count} 但 candidates 有 {len(fr['candidates'])} 条")
    if not (isinstance(count, int) and 0 <= count <= 3):
        errors.append(f"{where}: candidate_count 越界")
    if fr.get("selected_candidate_rank") != 1 and count:
        errors.append(f"{where}: 黄金集默认候选必须是 rank 1")
    if fr.get("unsolvable"):
        errors.append(f"{where}: 黄金集不应有 unsolvable")
    if fr.get("locked_note_ids"):
        errors.append(f"{where}: 黄金集不应预置 locked_note_ids")
    ranks = set()
    for ci, cand in enumerate(fr["candidates"]):
        cw = f"{where}.candidates[{ci}]"
        exact_keys(cand, requires["candidate"], cw, errors)
        rank = cand.get("candidate_rank")
        if rank in ranks:
            errors.append(f"{cw}: 重复 candidate_rank {rank}")
        ranks.add(rank)
        if not (isinstance(rank, int) and 1 <= rank <= 3):
            errors.append(f"{cw}: candidate_rank 越界")
        if cand.get("label") not in ("least_effort", "fewest_moves", "classic_positions"):
            errors.append(f"{cw}: label 非法")
        for k in ("total_cost",):
            if not is_number(cand.get(k)) or cand.get(k, -1) < 0:
                errors.append(f"{cw}.{k} 必须是非负数")
        for k in ("move_count", "max_span", "barre_count", "hold_break_count"):
            if not (isinstance(cand.get(k), int) and cand.get(k, -1) >= 0):
                errors.append(f"{cw}.{k} 必须是非负整数")
        if cand.get("hold_break_count") != 0:
            errors.append(f"{cw}: 黄金集的 hold_break_count 必须为 0")
        if not isinstance(cand.get("assignments"), list):
            errors.append(f"{cw}.assignments 必须是数组")
            continue
        for ai, a in enumerate(cand["assignments"]):
            aw = f"{cw}.assignments[{ai}]"
            exact_keys(a, requires["assignment"], aw, errors)
            if a.get("candidate_rank") != rank:
                errors.append(f"{aw}: candidate_rank 与所属候选不一致")
            if a.get("algo_version") != fr.get("algo_version"):
                errors.append(f"{aw}: algo_version 与结果不一致")
            if a.get("user_modified") is not False:
                errors.append(f"{aw}: 黄金集 user_modified 必须为 false")
            if a.get("rule_violations"):
                errors.append(f"{aw}: 黄金集不应有 rule_violations")
            cb = a.get("cost_breakdown")
            exact_keys(cb, requires["cost"], f"{aw}.cost_breakdown", errors)
            if isinstance(cb, dict):
                for k in ("move", "stretch", "hold", "melody", "righthand", "barre", "position"):
                    if not is_number(cb.get(k)) or cb.get(k, -1) < 0:
                        errors.append(f"{aw}.cost_breakdown.{k} 必须是非负数")
                if not isinstance(cb.get("details"), list):
                    errors.append(f"{aw}.cost_breakdown.details 必须是数组")
                else:
                    for di, d in enumerate(cb["details"]):
                        exact_keys(d, requires["detail"], f"{aw}.cost_breakdown.details[{di}]", errors)


# ── 单首校验 ─────────────────────────────────────────────────────────────────

def check_piece(ann_path: Path, doc: dict[str, Any], schema: dict[str, Any],
                checker: Checker) -> PieceReport:
    slug = ann_path.name[:-len(".annotation.json")]
    rep = PieceReport(slug=slug)
    err = rep.errors

    # ---- 外层结构 ----
    exact_keys(doc, WRAPPER_KEYS, slug, err)
    if err:
        return rep
    if doc["schema"] != "golden-annotation/1.0.0":
        err.append(f"{slug}: 未知 annotation schema {doc['schema']!r}")

    piece_keys = {"id", "title", "composer", "composer_birth_year", "composer_death_year",
                  "public_domain_basis", "key", "time_signature", "tempo_bpm",
                  "measure_count", "tuning_id", "capo", "score_revision",
                  "transcription", "source", "uncertainty"}
    piece = doc["piece"]
    exact_keys(piece, piece_keys, f"{slug}.piece", err)
    if piece.get("id") != slug:
        err.append(f"{slug}: piece.id 必须等于文件名")
    death = piece.get("composer_death_year")
    if not isinstance(death, int) or death + 70 > CURRENT_YEAR:
        err.append(f"{slug}: 作者逝世年 {death} 不满足公有领域（+70 ≤ {CURRENT_YEAR}）")
    if piece.get("tuning_id") != "standard":
        err.append(f"{slug}: 黄金集第一版只支持 standard 定弦")
    if piece.get("capo") != 0:
        err.append(f"{slug}: 黄金集第一版只支持 capo=0")
    transcription = piece.get("transcription")
    if isinstance(transcription, dict):
        exact_keys(transcription, {"kind", "status", "note"}, f"{slug}.piece.transcription", err)
    else:
        err.append(f"{slug}: piece.transcription 必须是对象")
    source = piece.get("source")
    if isinstance(source, dict):
        exact_keys(source, {"note", "license"}, f"{slug}.piece.source", err)
    else:
        err.append(f"{slug}: piece.source 必须是对象")
    if not isinstance(piece.get("uncertainty"), list):
        err.append(f"{slug}: piece.uncertainty 必须是数组")
    review = doc["annotation"]
    review_keys = {"status", "annotator", "reviewer", "reviewed_at", "rules_version",
                   "note", "disputes"}
    exact_keys(review, review_keys, f"{slug}.annotation", err)
    if review.get("status") not in ("pending_expert_review", "reviewed", "disputed"):
        err.append(f"{slug}: annotation.status 非法")
    if review.get("status") == "reviewed" and not review.get("reviewer"):
        err.append(f"{slug}: 声称 reviewed 却没有 reviewer（不得伪造双人复核）")
    if review.get("status") == "pending_expert_review" and review.get("reviewer"):
        err.append(f"{slug}: pending 状态却写了 reviewer")

    # ---- MusicXML ----
    mx = doc["musicxml"]
    exact_keys(mx, {"path", "sha256", "measures", "divisions", "ticks_per_quarter"},
               f"{slug}.musicxml", err)
    xml_rel = mx.get("path")
    if not isinstance(xml_rel, str) or not xml_rel.startswith("scores/"):
        err.append(f"{slug}: musicxml.path 必须是 scores/ 下的相对路径")
        return rep
    xml_path = (HERE / xml_rel).resolve()
    if HERE not in xml_path.parents:
        err.append(f"{slug}: musicxml.path 越出 golden 目录")
        return rep
    if not xml_path.exists():
        err.append(f"{slug}: MusicXML 不存在：{xml_path}")
        return rep
    raw = xml_path.read_bytes()
    digest = hashlib.sha256(raw).hexdigest()
    if digest != mx.get("sha256"):
        err.append(f"{slug}: MusicXML sha256 与标注不一致")
    if mx.get("measures") != piece.get("measure_count"):
        err.append(f"{slug}: musicxml.measures 与 piece.measure_count 不一致")
    if mx.get("divisions") != DIVISIONS:
        err.append(f"{slug}: divisions 必须为 {DIVISIONS}")
    if mx.get("ticks_per_quarter") != TICKS_PER_QUARTER:
        err.append(f"{slug}: ticks_per_quarter 必须为 {TICKS_PER_QUARTER}")

    try:
        parsed = parse_musicxml(xml_path)
    except Exception as exc:  # noqa: BLE001 - 解析失败就是数据错误
        err.append(f"{slug}: MusicXML 解析失败：{exc}")
        return rep
    err.extend(f"{slug}: {e}" for e in parsed.tie_errors)
    if parsed.measures != piece.get("measure_count"):
        err.append(f"{slug}: MusicXML 有 {parsed.measures} 小节，标注称 {piece.get('measure_count')}")
    if parsed.divisions != DIVISIONS:
        err.append(f"{slug}: MusicXML divisions={parsed.divisions}，期望 {DIVISIONS}")
    if parsed.ticks_per_quarter != TICKS_PER_QUARTER:
        err.append(f"{slug}: MusicXML 换算 ticks_per_quarter={parsed.ticks_per_quarter}，"
                   f"期望 {TICKS_PER_QUARTER}")
    if parsed.clef_octave_shift != -1:
        err.append(f"{slug}: 古典吉他谱的 clef-octave-change 必须是 -1")
    want_time = piece.get("time_signature")
    if want_time != f"{parsed.beats}/{parsed.beat_type}":
        err.append(f"{slug}: 拍号 {parsed.beats}/{parsed.beat_type} 与标注 {want_time} 不一致")

    # 定弦
    tuning = doc["tuning"]
    exact_keys(tuning, {"id", "name", "strings"}, f"{slug}.tuning", err)
    if tuning.get("id") != "standard" or len(tuning.get("strings", [])) != 6:
        err.append(f"{slug}: tuning 必须是 6 弦 standard")
    else:
        for s in tuning["strings"]:
            exact_keys(s, {"string_id", "open_pitch_midi", "open_pitch_name"},
                       f"{slug}.tuning.strings", err)
            sid = s.get("string_id")
            if sid not in OPEN_MIDI or s.get("open_pitch_midi") != OPEN_MIDI[sid]:
                err.append(f"{slug}: tuning 第 {sid} 弦空弦音高与 core/theory 不一致")

    # ---- fingering_result 结构 ----
    fr = doc["fingering_result"]
    validate_fingering_shape(fr, schema, f"{slug}.fingering_result", err)
    if err:
        return rep

    # ---- barres ----
    barres: dict[str, dict[str, Any]] = {}
    for b in doc["barres"]:
        exact_keys(b, {"barre_group_id", "finger", "fret", "from_string",
                       "to_string", "is_partial"}, f"{slug}.barres", err)
        bid = b.get("barre_group_id")
        if not isinstance(bid, str) or not bid:
            err.append(f"{slug}.barres: barre_group_id 必须是非空字符串")
            continue
        if bid in barres:
            err.append(f"{slug}.barres: 重复的横按组 {bid}")
        barres[bid] = b
        if not (isinstance(b.get("finger"), int) and 1 <= b["finger"] <= 4):
            err.append(f"{slug}.barres[{bid}]: finger 越界")
        if not (isinstance(b.get("fret"), int) and 1 <= b["fret"] <= MAX_FRET):
            err.append(f"{slug}.barres[{bid}]: fret 必须在 1..19（0 品不能横按）")
        fs, ts = b.get("from_string"), b.get("to_string")
        if not (isinstance(fs, int) and isinstance(ts, int) and 1 <= fs <= ts <= 6):
            err.append(f"{slug}.barres[{bid}]: 弦范围非法（必须 1 ≤ from ≤ to ≤ 6）")
            continue
        if ts - fs + 1 < 2:
            err.append(f"{slug}.barres[{bid}]: 横按必须跨至少 2 根弦")
        want_partial = (ts - fs + 1) <= 3
        if b.get("is_partial") != want_partial:
            err.append(
                f"{slug}.barres[{bid}]: is_partial={b.get('is_partial')} 与弦跨度 "
                f"{fs}..{ts} 不一致（≤3 弦算部分横按）"
            )

    # ---- 逐候选 ----
    events = parsed.events
    expected_events = [e for e in events if e.needs_assignment]
    first_group_positions: list[int] = []
    total_assignments = 0
    candidate_signatures: dict[tuple, int] = {}
    for cand in fr["candidates"]:
        rank = cand["candidate_rank"]
        cw = f"{slug}.candidate[{rank}]"
        assignments = cand["assignments"]
        total_assignments = max(total_assignments, len(assignments))

        by_linear: dict[int, dict[str, Any]] = {}
        by_note: dict[str, list[dict[str, Any]]] = {}
        for a in assignments:
            li = a.get("linear_index")
            if not isinstance(li, int) or li < 0 or li >= len(events):
                err.append(f"{cw}: linear_index {li} 越界")
                continue
            if li in by_linear:
                err.append(f"{cw}: 重复 linear_index {li}")
            by_linear[li] = a
            by_note.setdefault(a.get("note_id"), []).append(a)

        # 1) 一一对应
        for ev in expected_events:
            if ev.linear_index not in by_linear:
                err.append(f"{cw}: 缺 assignment：{ev.note_id}（linear {ev.linear_index}）")
        for li, a in by_linear.items():
            ev = events[li]
            if a.get("note_id") != ev.note_id:
                err.append(f"{cw}: linear {li} 的 note_id {a.get('note_id')} 与 MusicXML {ev.note_id} 不一致")
            if not ev.needs_assignment:
                err.append(f"{cw}: 休止/纯延音终点 {ev.note_id} 不应有 assignment")

        # 2) chord_id / 音高 / 左右手
        def expected_chord_id(ev: Event) -> str | None:
            if ev.chord_size <= 1:
                return None
            group = [x for x in events if x.measure == ev.measure and x.chord_group == ev.chord_group]
            return min(group, key=lambda x: x.seq).note_id

        for li, a in by_linear.items():
            ev = events[li]
            if ev.is_rest:
                continue
            if a.get("chord_id") != expected_chord_id(ev):
                err.append(f"{cw}: {ev.note_id} 的 chord_id={a.get('chord_id')}，"
                           f"期望 {expected_chord_id(ev)}")
            sid = a.get("string_id")
            fret = a.get("fret")
            if not (isinstance(sid, int) and 1 <= sid <= 6):
                err.append(f"{cw}: {ev.note_id} string_id 越界")
                continue
            if not (isinstance(fret, int) and 0 <= fret <= MAX_FRET):
                err.append(f"{cw}: {ev.note_id} fret 越界")
                continue
            want = OPEN_MIDI[sid] + fret
            if ev.pitch is None or want != ev.pitch:
                err.append(
                    f"{cw}: {ev.note_id} 标为 {sid} 弦 {fret} 品（{midi_name(want)}），"
                    f"谱面发声是 {midi_name(ev.pitch) if ev.pitch is not None else None}"
                )
            lh = a.get("left_finger")
            if fret == 0:
                if lh is not None:
                    err.append(f"{cw}: {ev.note_id} 空弦必须是 left_finger=null")
            else:
                if not (isinstance(lh, int) and 1 <= lh <= 4):
                    err.append(f"{cw}: {ev.note_id} 按弦音 left_finger 必须在 1..4")
            rh = a.get("right_finger")
            if rh is not None and rh not in ("p", "i", "m", "a"):
                err.append(f"{cw}: {ev.note_id} right_finger 非法：{rh!r}")
            if not isinstance(a.get("hand_shape_id"), str) or not a.get("hand_shape_id"):
                err.append(f"{cw}: {ev.note_id} hand_shape_id 必须是非空字符串")
            if a.get("candidate_rank") != rank:
                err.append(f"{cw}: {ev.note_id} candidate_rank 与所属候选不一致")
            if a.get("algo_version") != fr.get("algo_version"):
                err.append(f"{cw}: {ev.note_id} algo_version 与结果不一致")
            if a.get("user_modified") is not False:
                err.append(f"{cw}: {ev.note_id} user_modified 必须为 false")

        # 3) onset 组
        groups: dict[tuple[int, int], list[dict[str, Any]]] = {}
        for li, a in by_linear.items():
            ev = events[li]
            groups.setdefault((ev.measure, ev.abs_onset), []).append(a)
        ordered_keys = sorted(groups, key=lambda k: (k[0], k[1]))

        group_positions: list[int] = []
        computed_span = 0
        for key in ordered_keys:
            group = groups[key]
            if len(group) > 4:
                err.append(f"{cw}: onset {key} 有 {len(group)} 个音，超过 4（H13）")
            strings = [a["string_id"] for a in group]
            if len(strings) != len(set(strings)):
                err.append(f"{cw}: onset {key} 同一弦冲突：{strings}")
            # 右手：同一和弦内 i/m/a 不得重复（p 可重复，H12）
            rhs = [a.get("right_finger") for a in group if a.get("right_finger") in ("i", "m", "a")]
            if len(rhs) != len(set(rhs)):
                err.append(f"{cw}: onset {key} 右手 i/m/a 重复：{rhs}")
            # 左手：同指不同品 / 同指跨弦必须是同一横按 / ≤4 指
            by_finger: dict[int, set[int]] = {}
            finger_notes: dict[int, list[dict[str, Any]]] = {}
            for a in group:
                if a.get("fret", 0) > 0:
                    by_finger.setdefault(a["left_finger"], set()).add(a["fret"])
                    finger_notes.setdefault(a["left_finger"], []).append(a)
            for finger, frets in by_finger.items():
                if len(frets) > 1:
                    err.append(f"{cw}: onset {key} 左手 {finger} 指同时按多个品 {sorted(frets)}")
                notes = finger_notes[finger]
                if len({a["string_id"] for a in notes}) > 1:
                    barre_ids = {a.get("barre_group_id") for a in notes}
                    if len(barre_ids) != 1 or None in barre_ids:
                        err.append(
                            f"{cw}: onset {key} 左手 {finger} 指跨多弦但不在同一横按组"
                        )
            if len(by_finger) > 4:
                err.append(f"{cw}: onset {key} 左手手指超过 4")
            # hand_shape_id 一致
            hss = {a.get("hand_shape_id") for a in group}
            if len(hss) > 1:
                err.append(f"{cw}: onset {key} 的 hand_shape_id 不一致 {hss}")
            # 把位
            positions = {a.get("position") for a in group}
            if len(positions) > 1:
                err.append(f"{cw}: onset {key} 同一手型出现多个 position {sorted(positions)}")
            fretted = [a for a in group if a.get("fret", 0) > 0]
            if fretted:
                pos = group[0].get("position")
                if not isinstance(pos, int) or not (0 <= pos <= MAX_FRET):
                    err.append(f"{cw}: onset {key} position 越界")
                else:
                    if pos == 0:
                        if max(a["fret"] for a in fretted) > 4:
                            err.append(f"{cw}: onset {key} 开放把位出现 5 品以上")
                    else:
                        for a in fretted:
                            if not (pos <= a["fret"] <= pos + 4):
                                err.append(
                                    f"{cw}: onset {key} 把位 {pos} 装不下 "
                                    f"{a['note_id']}（{a['fret']} 品）"
                                )
                        f1 = [a for a in fretted if a.get("left_finger") == 1]
                        if f1 and any(a["fret"] != pos for a in f1):
                            err.append(f"{cw}: onset {key} 1 指不在把位 {pos}")
                    span = max(a["fret"] for a in fretted) - min(a["fret"] for a in fretted)
                    if span > 4:
                        err.append(f"{cw}: onset {key} 手型跨度 {span} > 4 品")
                group_positions.append(pos)
                computed_span = max(
                    computed_span,
                    max(a["fret"] for a in fretted) - min(a["fret"] for a in fretted),
                )
            # 横按：只检查本 onset 活跃的组
            active_barres = {a.get("barre_group_id") for a in group if a.get("barre_group_id")}
            for a in group:
                bid = a.get("barre_group_id")
                if bid is None:
                    continue
                if bid not in barres:
                    err.append(f"{cw}: {a['note_id']} 引用了未定义的横按组 {bid}")
                    continue
                b = barres[bid]
                if a.get("fret") != b.get("fret") or a.get("left_finger") != b.get("finger"):
                    err.append(f"{cw}: {a['note_id']} 与横按组 {bid} 的品/手指不一致")
                if not (b["from_string"] <= a["string_id"] <= b["to_string"]):
                    err.append(f"{cw}: {a['note_id']} 不在横按组 {bid} 的弦范围内")
                if a.get("position") != b.get("fret"):
                    err.append(f"{cw}: {a['note_id']} 横按音的 position 必须等于横按品")
            for a in group:
                for bid in active_barres:
                    b = barres[bid]
                    if (a.get("fret") == b.get("fret") and
                            b["from_string"] <= a.get("string_id", 0) <= b["to_string"] and
                            a.get("barre_group_id") != bid):
                        err.append(
                            f"{cw}: {a['note_id']} 在横按 {bid} 的弦范围内同品，"
                            "却没有挂该横按组"
                        )

        # 4) 同一弦时间重叠（含延音延长）
        for sid in range(1, 7):
            intervals = []
            for li, a in by_linear.items():
                if a["string_id"] != sid:
                    continue
                ev = events[li]
                end = max(ev.held_end, ev.abs_onset + ev.duration)
                intervals.append((ev.abs_onset, end, ev.note_id))
            intervals.sort()
            prev_end = -1
            prev_id = None
            for start, end, nid in intervals:
                if start < prev_end:
                    err.append(f"{cw}: {sid} 弦上 {prev_id} 与 {nid} 时间重叠"
                               f"（{start} < {prev_end} tick）")
                if end > prev_end:
                    prev_end = end
                    prev_id = nid

        # 5) 统计字段
        computed_move = sum(1 for a, b in zip(group_positions, group_positions[1:]) if a != b)
        if cand["move_count"] != computed_move:
            err.append(f"{cw}: move_count={cand['move_count']}，重算为 {computed_move}")
        if cand["max_span"] != computed_span:
            err.append(f"{cw}: max_span={cand['max_span']}，重算为 {computed_span}")
        used_barres = {a["barre_group_id"] for a in assignments if a.get("barre_group_id")}
        if cand["barre_count"] != len(used_barres):
            err.append(f"{cw}: barre_count={cand['barre_count']}，实际用到 {len(used_barres)} 组")
        unused = set(barres) - used_barres
        if unused:
            err.append(f"{cw}: 定义了但未使用的横按组 {sorted(unused)}")
        for bid in used_barres:
            if bid not in barres:
                continue
            covered = {a["string_id"] for a in assignments if a.get("barre_group_id") == bid}
            if len(covered) < 2:
                err.append(f"{cw}: 横按组 {bid} 只覆盖 {covered}，不是横按")

        # 6) 延音
        for ev in events:
            if ev.tie_start and not ev.tie_stop:
                a = by_linear.get(ev.linear_index)
                if a is None:
                    err.append(f"{cw}: 延音起点 {ev.note_id} 没有 assignment")
                elif a.get("is_hold") is not True:
                    err.append(f"{cw}: 延音起点 {ev.note_id} 必须 is_hold=true")
            if ev.is_pure_tie_stop and ev.linear_index in by_linear:
                err.append(f"{cw}: 纯延音终点 {ev.note_id} 不应有 assignment")
        for li, a in by_linear.items():
            ev = events[li]
            if not (ev.tie_start and not ev.tie_stop) and a.get("is_hold") is True:
                err.append(f"{cw}: {ev.note_id} 不是延音起点却 is_hold=true")

        # 7) 连音
        if len(parsed.slurs) != len({(f, t) for f, t, _ in parsed.slurs}):
            err.append(f"{cw}: MusicXML 有重复的连音端点对")
        target_counts: dict[str, int] = {}
        slide_endpoints: set[str] = set()
        for from_id, to_id, kind in parsed.slurs:
            target_counts[to_id] = target_counts.get(to_id, 0) + 1
            if kind == "slide":
                slide_endpoints.add(from_id)
                slide_endpoints.add(to_id)
        for nid, cnt in target_counts.items():
            if cnt > 1:
                err.append(f"{cw}: {nid} 是多个连音的目标")
        slur_targets = set(target_counts)
        for li, a in by_linear.items():
            ev = events[li]
            rh = a.get("right_finger")
            if ev.note_id in slur_targets and rh is not None:
                err.append(f"{cw}: 连音目标 {ev.note_id} 的 right_finger 必须为 null")
            if ev.note_id not in slur_targets and rh is None:
                err.append(f"{cw}: {ev.note_id} 不是连音目标，right_finger 不能为 null")
            if a.get("is_slide") != (ev.note_id in slide_endpoints):
                err.append(
                    f"{cw}: {ev.note_id} 的 is_slide={a.get('is_slide')} 与 MusicXML 滑音不一致"
                )
        for from_id, to_id, kind in parsed.slurs:
            fl = by_note.get(from_id, [])
            tl = by_note.get(to_id, [])
            if len(fl) != 1 or len(tl) != 1:
                err.append(f"{cw}: 连音 {from_id}→{to_id} 的端点找不到唯一 assignment")
                continue
            fa, ta = fl[0], tl[0]
            f_ev = events[fa["linear_index"]]
            t_ev = events[ta["linear_index"]]
            if f_ev.linear_index >= t_ev.linear_index:
                err.append(f"{cw}: 连音 {from_id}→{to_id} 的端点顺序不对")
            if fa["string_id"] != ta["string_id"]:
                err.append(f"{cw}: 连音 {from_id}→{to_id} 两端不同弦")
            if kind in ("hammer_on", "pull_off"):
                if fa["right_finger"] is None:
                    err.append(f"{cw}: 击勾弦源音 {from_id} 必须由右手拨响")
                if ta["right_finger"] is not None:
                    err.append(f"{cw}: 击勾弦目标 {to_id} 右手必须为空")
                if fa["position"] != ta["position"]:
                    err.append(f"{cw}: 击勾弦 {from_id}→{to_id} 两端把位必须相同")
                if kind == "hammer_on" and not (ta["fret"] > fa["fret"]):
                    err.append(f"{cw}: 击弦 {from_id}→{to_id} 目标品必须更高")
                if kind == "pull_off" and not (ta["fret"] < fa["fret"]):
                    err.append(f"{cw}: 勾弦 {from_id}→{to_id} 目标品必须更低")
            elif kind == "slide":
                if fa["right_finger"] is None:
                    err.append(f"{cw}: 滑音源音 {from_id} 必须由右手拨响")
                if ta["right_finger"] is not None:
                    err.append(f"{cw}: 滑音目标 {to_id} 右手必须为空")
                if fa["fret"] == ta["fret"]:
                    err.append(f"{cw}: 滑音 {from_id}→{to_id} 两端同品")
                if not (fa["is_slide"] and ta["is_slide"]):
                    err.append(f"{cw}: 滑音 {from_id}→{to_id} 两端 is_slide 必须为 true")
            elif kind == "legato":
                if ta["right_finger"] is not None:
                    err.append(f"{cw}: 圆滑线目标 {to_id} 右手必须为空")

        signature = tuple(
            (a.get("note_id"), a.get("string_id"), a.get("fret"),
             a.get("left_finger"), a.get("right_finger"))
            for a in sorted(assignments, key=lambda x: x.get("linear_index", -1))
        )
        if signature in candidate_signatures:
            err.append(
                f"{cw}: 与 candidate[{candidate_signatures[signature]}] 逐音相同；"
                "候选之间必须真的不同"
            )
        else:
            candidate_signatures[signature] = rank

        if rank == 1:
            first_group_positions = list(group_positions)

    # ---- 覆盖度（用 rank 1 的推荐指法重算）----
    computed: set[str] = set()
    first = fr["candidates"][0]
    if any(a.get("fret") == 0 for a in first["assignments"]):
        computed.add("open_strings")
    if any(b.get("is_partial") for b in barres.values()):
        computed.add("partial_barre")
    if any(not b.get("is_partial") for b in barres.values()):
        computed.add("full_barre")
    if any(abs(a - b) >= 2 for a, b in zip(first_group_positions, first_group_positions[1:])):
        computed.add("position_shift")
    if any(a.get("position", 0) >= 5 for a in first["assignments"]):
        computed.add("high_position")
    kinds = {k for _, _, k in parsed.slurs}
    if "hammer_on" in kinds:
        computed.add("hammer_on")
    if "pull_off" in kinds:
        computed.add("pull_off")
    if "slide" in kinds:
        computed.add("slide")
    if any(e.tie_start and not e.tie_stop for e in events):
        computed.add("tie")
    if any(e.is_rest for e in events):
        computed.add("rest")
    if any(e.chord_size >= 3 for e in events):
        computed.add("chord")
    rhs = {a.get("right_finger") for a in first["assignments"]}
    if {"p", "i", "m", "a"} <= rhs:
        computed.add("right_hand_pima")

    claim = doc.get("coverage_claim")
    if not isinstance(claim, list) or not all(isinstance(x, str) for x in claim):
        err.append(f"{slug}: coverage_claim 必须是字符串数组")
    else:
        unknown = set(claim) - KNOWN_COVERAGE
        if unknown:
            err.append(f"{slug}: coverage_claim 有未知标签 {sorted(unknown)}")
        missing = set(claim) - computed
        if missing:
            err.append(f"{slug}: coverage_claim 声称有但实际没有：{sorted(missing)}")

    rep.stats = {
        "measures": parsed.measures,
        "events": len(events),
        "sounding": len(expected_events),
        "rests": sum(1 for e in events if e.is_rest),
        "assignments": total_assignments,
        "slurs": parsed.slurs,
        "ties": sum(1 for e in events if e.tie_start and not e.tie_stop),
        "barres": barres,
        "coverage": computed,
        "move_count": first["move_count"],
        "max_span": first["max_span"],
    }
    return rep


def main() -> int:
    global HERE
    parser = argparse.ArgumentParser(description="黄金集校验器（A7 / T-0003）")
    parser.add_argument("--verbose", "-v", action="store_true", help="打印每项通过的检查")
    parser.add_argument("--piece", help="只校验某一首（slug）")
    parser.add_argument("--golden-dir", type=Path, default=HERE, help="golden 目录")
    args = parser.parse_args()

    HERE = args.golden_dir.resolve()

    print("=" * 78)
    print("黄金集校验（T-0003）")
    print(f"golden 目录：{HERE}")
    print("=" * 78)

    print("\n[0] 指板表 120 位交叉验证（对照 core/theory FretboardTableTest.kt 期望表）")
    fb_errors = cross_check_fretboard()
    if fb_errors:
        for e in fb_errors:
            print(f"  ✗ {e}")
        print("\n指板表交叉验证失败，停止。")
        return 1
    print("  ✓ 6 弦 × 20 品 = 120 位 MIDI 全部与 Kotlin 期望表一致")
    print("  ✓ 锚点：1 弦空弦 = E4(64)，6 弦空弦 = E2(40)")
    kotlin_errors = cross_check_kotlin_source()
    if kotlin_errors:
        for e in kotlin_errors:
            print(f"  ✗ {e}")
        print("\n指板表与 Kotlin 测试源码交叉验证失败，停止。")
        return 1
    if KOTLIN_FRETBOARD_TEST.exists():
        print("  ✓ 与 FretboardTableTest.kt 源码里的 120 条 Expected 逐条一致")
    else:
        print(f"  · 跳过 Kotlin 源码交叉验证（找不到 {KOTLIN_FRETBOARD_TEST}）")

    schema = load_contract_schema()
    wrapper_schema_path = HERE / "schema" / "golden-annotation.schema.json"
    if wrapper_schema_path.exists():
        try:
            wrapper_schema = json.loads(wrapper_schema_path.read_text(encoding="utf-8"))
            if set(wrapper_schema.get("required", [])) != WRAPPER_KEYS:
                print(f"  ✗ wrapper schema 的 required 与校验器不一致：{wrapper_schema.get('required')}")
                return 1
            if wrapper_schema.get("additionalProperties") is not False:
                print("  ✗ wrapper schema 必须 additionalProperties=false")
                return 1
            print("  ✓ wrapper schema 与校验器字段表一致")
        except json.JSONDecodeError as exc:
            print(f"  ✗ wrapper schema 不是合法 JSON：{exc}")
            return 1
    else:
        print("  · 没有 wrapper schema（schema/golden-annotation.schema.json），跳过")
    ann_paths = sorted(HERE.glob("scores/*.annotation.json"))
    if args.piece:
        ann_paths = [p for p in ann_paths if p.name.startswith(args.piece)]
    if not ann_paths:
        print(f"\n✗ 在 {HERE / 'scores'} 下找不到 *.annotation.json")
        return 1

    reports: list[PieceReport] = []
    total_errors = 0
    global_coverage: set[str] = set()
    for i, ann_path in enumerate(ann_paths, 1):
        try:
            doc = json.loads(ann_path.read_text(encoding="utf-8"))
        except json.JSONDecodeError as exc:
            print(f"\n[{i}/{len(ann_paths)}] {ann_path.name}: JSON 解析失败：{exc}")
            total_errors += 1
            continue
        checker = Checker(verbose=args.verbose)
        rep = check_piece(ann_path, doc, schema, checker)
        reports.append(rep)
        total_errors += len(rep.errors)
        global_coverage |= rep.stats.get("coverage", set()) if rep.ok else set()
        title = doc.get("piece", {}).get("title", "")
        print(f"\n[{i}/{len(ann_paths)}] {rep.slug}")
        print(f"  {title}")
        if rep.ok:
            st = rep.stats
            print(f"  小节 {st.get('measures')} · 事件 {st.get('events')} "
                  f"(发声 {st.get('sounding')} / 休止 {st.get('rests')}) · "
                  f"标注 assignment {st.get('assignments')}")
            print(f"  ✓ JSON 结构 / 字段（对齐 fingering-result.schema.json）")
            print(f"  ✓ note_id ↔ linear_index ↔ 谱面事件")
            print(f"  ✓ 弦+品 → 音高（{st.get('assignments')}/{st.get('assignments')}）")
            print(f"  ✓ 同一时刻同弦冲突 0 · 同弦时间重叠 0 · 左手 ≤4 指")
            print(f"  ✓ 把位/跨度（move={st.get('move_count')} span={st.get('max_span')}）")
            barre_desc = ", ".join(
                f"{b['barre_group_id']}({b['finger']}指 {b['fret']}品 "
                f"{b['from_string']}–{b['to_string']}弦"
                f"{' 部分' if b['is_partial'] else ' 全'}横按)"
                for b in st.get("barres", {}).values()
            ) or "无"
            print(f"  ✓ 横按：{barre_desc}")
            slur_desc = ", ".join(f"{a}→{b}({k})" for a, b, k in st.get("slurs", [])) or "无"
            print(f"  ✓ 连音：{slur_desc}")
            print(f"  ✓ 延音 start={st.get('ties')}（终点无 assignment，is_hold=true）")
            print(f"  覆盖：{', '.join(sorted(st.get('coverage', set())))}")
        else:
            print(f"  ✗ {len(rep.errors)} 个错误")
            for e in rep.errors:
                print(f"    - {e}")
            if args.verbose:
                for n in checker.notes:
                    print(f"    · {n}")

    print("\n" + "=" * 78)
    print("总覆盖度（五首并集）")
    missing = REQUIRED_GLOBAL_COVERAGE - global_coverage
    labels = {
        "open_strings": "空弦", "partial_barre": "部分横按", "full_barre": "全横按",
        "position_shift": "换把（≥2 品）", "high_position": "高把位（≥5 把）",
        "hammer_on": "击弦", "pull_off": "勾弦", "slide": "滑音",
        "tie": "延音", "chord": "和弦", "right_hand_pima": "p/i/m/a",
        "rest": "休止",
    }
    for tag in sorted(REQUIRED_GLOBAL_COVERAGE):
        mark = "✓" if tag in global_coverage else "✗"
        print(f"  {mark} {labels.get(tag, tag)}")
    if missing:
        print(f"\n✗ 缺少必需覆盖：{sorted(missing)}")
        total_errors += 1

    print("\n" + "=" * 78)
    if total_errors == 0:
        print(f"全部通过：{len(reports)} 首，{sum(r.stats.get('assignments', 0) for r in reports)} 个标注音")
        print("=" * 78)
        return 0
    print(f"未通过：{total_errors} 个错误")
    print("=" * 78)
    return 1


if __name__ == "__main__":
    sys.exit(main())
