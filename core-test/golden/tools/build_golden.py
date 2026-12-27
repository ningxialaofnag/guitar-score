#!/usr/bin/env python3
"""生成黄金集五首曲子的 MusicXML 与标注 JSON。

这是**标注的构建工具**，不是校验器。校验请跑 ../check_golden.py。

设计取舍
--------
* 音乐数据用「琴弦 + 品位 + 左手手指」的紧凑表写，生成器负责把同一份表同时
  展开成 MusicXML 和 `fingering-result.schema.json` 对齐的标注 JSON。这样
  「谱面音高」与「标注弦品」不会各写一遍、各错一处。
* 权威副本是生成出来的 `*.annotation.json`：专家复核请直接改 JSON，然后跑
  check_golden.py。重新跑本脚本会覆盖 JSON，所以**复核之后不要再跑**，除非
  你确认把 JSON 里的改动同步回了这里。
* 五首都是手工转录/教学改编版，不是校勘版。来源与不确定性见 scores/README.md
  和每首标注里的 `piece.transcription`。

用法：
    python3 core-test/golden/tools/build_golden.py
"""

from __future__ import annotations

import hashlib
import json
import re
from dataclasses import dataclass, field, replace
from pathlib import Path
from typing import Iterable

HERE = Path(__file__).resolve().parent
GOLDEN = HERE.parent
SCORES = GOLDEN / "scores"

# ── 基础乐理（标准定弦，1 弦 = 高音 E） ──────────────────────────────────────

STEP_PC = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
OPEN_MIDI = {1: 64, 2: 59, 3: 55, 4: 50, 5: 45, 6: 40}  # E4 B3 G3 D3 A2 E2
TICKS_PER_QUARTER = 480
DIVISIONS = 4          # 每四分音符 4 个 division；1 division = 1 个十六分音符
UNITS_PER_QUARTER = 4  # 时值统一用十六分音符计数
MAX_FRET = 19

PITCH_RE = re.compile(r"^([A-G])([#b]?)(-?\d+)$")


def pitch_midi(name: str) -> int:
    m = PITCH_RE.match(name)
    if not m:
        raise ValueError(f"非法音名: {name!r}")
    step, accidental, octave = m.group(1), m.group(2), int(m.group(3))
    alter = {"": 0, "#": 1, "b": -1}[accidental]
    return (octave + 1) * 12 + STEP_PC[step] + alter


def midi_name(midi: int) -> str:
    names = ["C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B"]
    return f"{names[midi % 12]}{midi // 12 - 1}"


# ── 数据结构 ─────────────────────────────────────────────────────────────────

@dataclass(frozen=True)
class N:
    """一个音。pitch 是**发声音高**；MusicXML 里写高一个八度。"""

    pitch: str
    string: int
    fret: int
    lh: int | None = None
    barre: str | None = None
    tie: str | None = None          # "start" / "stop"
    tie_group: str | None = None
    slur: str | None = None         # 连音标签
    slur_kind: str | None = None    # hammer_on / pull_off / slide
    slur_role: str | None = None    # "start" / "stop"
    is_slide: bool = False
    pos: int | None = None          # 手型覆盖；None 表示按规则算
    rh: str | None = field(default=None, compare=False)


@dataclass(frozen=True)
class Onset:
    dur: int              # 十六分音符数
    notes: tuple[N, ...]  # 同时发声（和弦）
    rest: bool = False


@dataclass(frozen=True)
class Barre:
    id: str
    finger: int
    fret: int
    from_string: int
    to_string: int
    is_partial: bool


@dataclass
class Piece:
    slug: str
    title: str
    composer: str
    birth: int
    death: int
    key_name: str
    time_beats: int
    time_beat_type: int
    tempo_bpm: int
    tempo_text: str
    key_fifths: int
    key_mode: str
    bars: list[list[Onset]]
    barres: list[Barre] = field(default_factory=list)
    key_changes: dict[int, tuple[int, str]] = field(default_factory=dict)  # measure_index -> (fifths, mode)
    transcription_kind: str = "hand_transcription"
    transcription_note: str = ""
    source_note: str = ""
    uncertainty: list[str] = field(default_factory=list)
    coverage_look_for: list[str] = field(default_factory=list)


# ── 记谱辅助 ─────────────────────────────────────────────────────────────────

def default_rh(string: int) -> str:
    if string >= 4:
        return "p"
    return {3: "i", 2: "m", 1: "a"}[string]


def make_onset(dur: int, notes: Iterable[N], *, rest: bool = False,
               pos: int | None = None) -> Onset:
    out: list[N] = []
    for note in notes:
        rh = default_rh(note.string)
        if note.tie == "stop":
            rh = None
        if note.slur_role == "stop" and note.slur_kind in ("hammer_on", "pull_off", "slide"):
            rh = None
        if note.is_slide and note.slur_role == "stop":
            rh = None
        out.append(replace(note, rh=rh, pos=pos if pos is not None else note.pos))
    return Onset(dur, tuple(out), rest=rest)


def rest(dur: int) -> Onset:
    return Onset(dur, (), rest=True)


def one(dur: int, note: N, **kw) -> Onset:
    return make_onset(dur, [note], **kw)


def chord(dur: int, notes: list[N], **kw) -> Onset:
    if len(notes) > 4:
        raise ValueError(f"和弦最多 4 个音（当前 {len(notes)}）：{[n.pitch for n in notes]}")
    # 同一和弦内 i/m/a 不得重复；p 可重复（拇指跨弦）
    used = [n.rh for n in make_onset(dur, notes).notes if n.rh in ("i", "m", "a")]
    if len(used) != len(set(used)):
        raise ValueError(f"和弦内 i/m/a 重复：{[n.pitch for n in notes]}")
    return make_onset(dur, notes, **kw)


def arp(shape: list[N], order: list[int], dur: int = 4) -> list[Onset]:
    return [one(dur, shape[i]) for i in order]


# ── 曲目 1：Sor Op.60 No.1（C 大调，16 小节） ────────────────────────────────

C = [N("C3", 5, 3, 3), N("G3", 3, 0, None), N("C4", 2, 1, 1), N("E4", 1, 0, None)]
G7 = [N("G2", 6, 3, 3), N("D3", 4, 0, None), N("B3", 2, 0, None), N("F4", 1, 1, 1)]
AM = [N("A2", 5, 0, None), N("E3", 4, 2, 2), N("A3", 3, 2, 3), N("C4", 2, 1, 1)]
F3 = [N("F3", 4, 3, 3), N("A3", 3, 2, 2), N("C4", 2, 1, 1)]

PIECE_SOR_C = Piece(
    slug="sor-op60-no1-c-major",
    title="Estudio en Do mayor (Op. 60 No. 1)",
    composer="Fernando Sor",
    birth=1778,
    death=1839,
    key_name="C major",
    time_beats=4,
    time_beat_type=4,
    tempo_bpm=76,
    tempo_text="Moderato",
    key_fifths=0,
    key_mode="major",
    bars=[
        arp(C, [0, 1, 2, 3]),
        arp(G7, [0, 1, 2, 3]),
        arp(AM, [0, 1, 2, 3]),
        arp(F3, [0, 1, 2, 1]),
        arp(C, [0, 2, 1, 3]),
        arp(G7, [0, 1, 3, 2]),
        arp(C, [0, 3, 2, 1]),
        arp(G7, [0, 1, 2, 3]),
        arp(F3, [0, 1, 2, 1]),
        arp(C, [0, 1, 2, 3]),
        arp(AM, [0, 2, 3, 1]),
        arp(G7, [0, 1, 2, 3]),
        arp(C, [0, 1, 2, 3]),
        arp(F3, [0, 2, 1, 2]),
        arp(G7, [0, 1, 2, 3]),
        arp(C, [0, 1, 2, 3]),
    ],
    transcription_note=(
        "手工转录（教学简化版）。原曲为 Sor《25 Leçons progressives》Op. 60 No. 1，"
        "C 大调、4/4、16 小节、单一旋律线、无横按；本文件据此用开放把位分解和弦重写，"
        "不是原版逐音复制。"
    ),
    source_note="原作品为公有领域（Sor 逝于 1839 年）。本转录为项目原创。",
    uncertainty=[
        "原曲的具体音高走向未与初版校勘；本文件是教学化改写，不能作为演奏版。",
        "第 4/9/14 小节的 F 和弦去掉了高音 F4，以避免引入横按（原曲标注为无横按）。",
    ],
    coverage_look_for=["open_strings", "right_hand_pima"],
)

# ── 曲目 2：Giuliani Op.1 No.1（C 大调右手琶音，16 小节） ────────────────────

FB = [
    N("F3", 4, 3, 3),
    N("A3", 3, 2, 2),
    N("C4", 2, 1, 1, barre="F1p"),
    N("F4", 1, 1, 1, barre="F1p"),
]
DM = [N("D3", 4, 0, None), N("A3", 3, 2, 3), N("D4", 2, 3, 2), N("F4", 1, 1, 1)]

PIECE_GIULIANI = Piece(
    slug="giuliani-op1-no1-c-major",
    title="Estudio de arpegios en Do mayor (Op. 1, Parte I, No. 1)",
    composer="Mauro Giuliani",
    birth=1781,
    death=1829,
    key_name="C major",
    time_beats=4,
    time_beat_type=4,
    tempo_bpm=88,
    tempo_text="Allegretto",
    key_fifths=0,
    key_mode="major",
    barres=[
        Barre("F1p", 1, 1, 1, 2, True),
    ],
    bars=[
        arp(C, [0, 1, 2, 3]),
        arp(G7, [0, 1, 2, 3]),
        arp(C, [0, 2, 1, 3]),
        arp(G7, [0, 2, 1, 3]),
        arp(AM, [0, 1, 2, 3]),
        arp(FB, [0, 1, 2, 3]),
        arp(C, [0, 3, 2, 1]),
        arp(G7, [0, 1, 2, 3]),
        arp(C, [0, 2, 3, 1]),
        arp(G7, [0, 1, 2, 3]),
        arp(C, [0, 1, 3, 2]),
        arp(G7, [0, 2, 3, 1]),
        arp(DM, [0, 1, 2, 3]),
        arp(G7, [0, 1, 2, 3]),
        arp(C, [0, 1, 2, 3]),
        arp(C, [0, 1, 2, 3]),
    ],
    transcription_note=(
        "手工转录（教学简化版）。Giuliani Op. 1 第一部分是 120 条右手琶音练习，"
        "固定 I–V7–I 和声；本文件取 C 大调，用 16 小节、四条 p/i/m/a 组合重写，"
        "不是 120 条中的某一条的逐音复制。"
    ),
    source_note="原作品为公有领域（Giuliani 逝于 1829 年）。本转录为项目原创。",
    uncertainty=[
        "原书 120 条练习的具体音型未逐条核对；本文件是按同一和声骨架编写的教学练习。",
        "F 和弦用 2 弦小横按（第 1 品，1–2 弦），属本项目的教学选择，不是原书标注。",
    ],
    coverage_look_for=["open_strings", "partial_barre", "right_hand_pima"],
)

# ── 曲目 3：Tárrega《Lágrima》教学改编（E 大调 → e 小调，16 小节） ───────────

def tarrega_lagrima() -> Piece:
    bars: list[list[Onset]] = []
    # A 段：E 大调，高把位下行旋律；伴奏用空弦 E2 / B3 / E4
    melody_a = [
        ("E5", 1, 12), ("D#5", 1, 11), ("C#5", 1, 9), ("B4", 1, 7),
        ("A4", 1, 5), ("G#4", 1, 4), ("F#4", 1, 2), ("E4", 1, 0),
    ]
    for i, (pitch, string, fret) in enumerate(melody_a):
        lh = None if fret == 0 else 1
        bass = N("A2", 5, 0, None) if i == 4 else N("E2", 6, 0, None)
        beat2 = chord(4, [N("B3", 2, 0, None), N("E4", 1, 0, None)])
        if i == 6:  # 第 7 小节：F# 低音 + 小横按
            bass = N("F#2", 6, 2, 1)
            beat2 = chord(4, [N("B3", 3, 4, 3), N("D4", 2, 3, 2)])
        beat3 = one(4, N(pitch, string, fret, lh))
        bars.append([one(4, bass), beat2, beat3])

    # B 段：e 小调，从 12 品下行；第 5 小节整小节 A 小调横按；
    # 第 2 小节有 D5→C5 滑音；第 7 小节有 G4→F#4 勾弦（pull-off）。
    melody_b = [
        ("E5", 1, 12), ("D5", 1, 10), ("C5", 1, 8), ("B4", 1, 7),
        ("A4", 1, 5), ("G4", 1, 3), ("G4", 1, 3), ("E4", 1, 0),
    ]
    for i, (pitch, string, fret) in enumerate(melody_b):
        bass = N("E2", 6, 0, None)
        beat2 = chord(4, [N("B3", 2, 0, None), N("E4", 1, 0, None)])
        if i == 4:  # 第 13 小节：A 小调全横按（5 品），低音 A2 跨拍延音
            bass = N("A2", 6, 5, 1, barre="LagB5", tie="start", tie_group="lag13")
            beat2 = chord(4, [
                N("A2", 6, 5, 1, barre="LagB5", tie="stop", tie_group="lag13"),
                N("E3", 5, 7, 3),
                N("C4", 3, 5, 1, barre="LagB5"),
                N("E4", 2, 5, 1, barre="LagB5"),
            ])
        beat3_onsets: list[Onset]
        if i == 1:  # D5 → C5 滑音
            beat3_onsets = [
                one(2, N("D5", 1, 10, 1, slur="lag_slide", slur_kind="slide",
                         slur_role="start", is_slide=True)),
                one(2, N("C5", 1, 8, 1, slur="lag_slide", slur_kind="slide",
                         slur_role="stop", is_slide=True)),
            ]
        elif i == 6:  # G4 → F#4 勾弦
            beat3_onsets = [
                one(2, N("G4", 1, 3, 2, slur="lag_pull", slur_kind="pull_off",
                         slur_role="start")),
                one(2, N("F#4", 1, 2, 1, slur="lag_pull", slur_kind="pull_off",
                         slur_role="stop")),
            ]
        else:
            lh = None if fret == 0 else 1
            barre = "LagB5" if i == 4 and fret else None
            beat3_onsets = [one(4, N(pitch, string, fret, lh, barre=barre))]
        bars.append([one(4, bass), beat2, *beat3_onsets])

    # 末小节改成终止和弦
    bars[-1] = [
        one(4, N("E2", 6, 0, None)),
        chord(4, [N("B3", 2, 0, None), N("E4", 1, 0, None)]),
        chord(4, [N("G3", 3, 0, None), N("B3", 2, 0, None), N("E4", 1, 0, None)]),
    ]

    return Piece(
        slug="tarrega-lagrima-e",
        title="Lágrima (Preludio) — 教学改编",
        composer="Francisco Tárrega",
        birth=1852,
        death=1909,
        key_name="E major / E minor",
        time_beats=3,
        time_beat_type=4,
        tempo_bpm=60,
        tempo_text="Andante",
        key_fifths=4,
        key_mode="major",
        key_changes={8: (1, "minor")},
        bars=bars,
        barres=[
            Barre("LagB5", 1, 5, 1, 6, False),
        ],
        transcription_note=(
            "手工教学改编（didactic arrangement）。原曲 3/4、16 小节、A–B–A 单三部，"
            "A 段 E 大调、B 段 e 小调；本文件保留这个调性布局与「高把位下行旋律 + "
            "空弦伴奏」的语汇，但旋律与伴奏是改写过的，不是原谱复刻。"
        ),
        transcription_kind="didactic_arrangement",
        source_note="原作品为公有领域（Tárrega 逝于 1909 年）。本改编为项目原创。",
        uncertainty=[
            "旋律音高未与原版逐音校勘；这是按原曲调性/织体重写的 16 小节教学版。",
            "第 7 小节 F# 低音 + 第 13 小节 A 小调横按的位置是标注者的选择，存在其他合理指法。",
            "第 10 小节 D5→C5 滑音与第 15 小节 G4→F#4 勾弦属编辑性连音（原版是否如此未核）。",
        ],
        coverage_look_for=[
            "open_strings", "full_barre", "position_shift", "high_position",
            "slide", "pull_off", "tie", "right_hand_pima", "chord",
        ],
    )


# ── 曲目 4：Tárrega《Adelita》教学改编（e 小调 → E 大调，16 小节） ──────────

EM = [N("G3", 3, 0, None), N("B3", 2, 0, None), N("E4", 1, 0, None)]
AM_OPEN = [N("E3", 4, 2, 2), N("A3", 3, 2, 3), N("C4", 2, 1, 1)]
B_FULL = [
    N("B2", 5, 2, 1, barre="AdB2"),
    N("B3", 3, 4, 4),
    N("D#4", 2, 4, 2),         # 大三度，保证是 B 大调而不是 B5
    N("F#4", 1, 2, 1, barre="AdB2"),
]
B7 = [N("D#3", 4, 1, 1), N("A3", 3, 2, 3), N("B3", 2, 0, None)]
E_MAJ = [N("G#3", 3, 1, 1), N("B3", 2, 0, None), N("E4", 1, 0, None)]
A_FULL = [
    N("E3", 4, 2, 1, barre="AdA2"),
    N("A3", 3, 2, 1, barre="AdA2"),
    N("C#4", 2, 2, 1, barre="AdA2"),
]


def tarrega_adelita() -> Piece:
    bars: list[list[Onset]] = []

    def a_bar(bass: N, mid: list[N], melody: N) -> None:
        bars.append([one(4, bass), chord(4, mid), one(4, melody)])

    # A 段 e 小调：Em | Am | B | B7 | Am | B7 | Em | B7
    a_bar(N("E2", 6, 0, None), EM, N("B4", 1, 7, 1))
    a_bar(N("A2", 5, 0, None), AM_OPEN, N("A4", 1, 5, 1))
    a_bar(N("B2", 5, 2, 1, barre="AdB2"), B_FULL, N("D#4", 2, 4, 2, pos=2))
    a_bar(N("B2", 5, 2, 2), B7, N("A4", 1, 5, 1))
    a_bar(N("A2", 5, 0, None), AM_OPEN, N("G4", 1, 3, 1))
    a_bar(N("B2", 5, 2, 2), B7, N("F#4", 1, 2, 1))
    a_bar(N("E2", 6, 0, None), EM, N("E4", 1, 0, None))
    a_bar(N("B2", 5, 2, 2), B7, N("B4", 1, 7, 1))

    # B 段 E 大调：E | A | E | B7 | E | A | B7 | E
    a_bar(N("E2", 6, 0, None), E_MAJ, N("G#4", 1, 4, 1))
    a_bar(N("A2", 5, 0, None), A_FULL, N("A4", 1, 5, 3, pos=2))
    a_bar(N("E2", 6, 0, None), E_MAJ, N("B4", 1, 7, 4))
    a_bar(N("B2", 5, 2, 2), B7, N("G#4", 1, 4, 1))
    # 第 13 小节：F#4 → G#4 滑音（两个八分音符占第 3 拍）
    bars.append([
        one(4, N("E2", 6, 0, None)),
        chord(4, E_MAJ),
        one(2, N("F#4", 1, 2, 1, slur="ad_slide", slur_kind="slide",
                 slur_role="start", is_slide=True)),
        one(2, N("G#4", 1, 4, 1, slur="ad_slide", slur_kind="slide",
                 slur_role="stop", is_slide=True)),
    ])
    a_bar(N("A2", 5, 0, None), A_FULL, N("E4", 1, 0, None))
    a_bar(N("B2", 5, 2, 2), B7, N("D#4", 2, 4, 4, pos=1))
    a_bar(N("E2", 6, 0, None), E_MAJ, N("E4", 1, 0, None))

    # 末小节第 3 拍改成 3 音终止和弦（E 大调）
    bars[-1] = [
        one(4, N("E2", 6, 0, None)),
        chord(4, E_MAJ),
        chord(4, E_MAJ),
    ]

    return Piece(
        slug="tarrega-adelita-e-minor",
        title="Adelita (Mazurca) — 教学改编",
        composer="Francisco Tárrega",
        birth=1852,
        death=1909,
        key_name="E minor / E major",
        time_beats=3,
        time_beat_type=4,
        tempo_bpm=75,
        tempo_text="Mazurka",
        key_fifths=1,
        key_mode="minor",
        key_changes={8: (4, "major")},
        bars=bars,
        barres=[
            Barre("AdB2", 1, 2, 1, 5, False),
            Barre("AdA2", 1, 2, 2, 4, True),
        ],
        transcription_note=(
            "手工教学改编。原曲是 3/4 玛祖卡，A 段 e 小调、B 段 E 大调；"
            "本文件保留「每小节一个和弦 + 高声部旋律」的织体与调性布局，"
            "旋律/低音为改写，不是原谱复刻。"
        ),
        transcription_kind="didactic_arrangement",
        source_note="原作品为公有领域（Tárrega 逝于 1909 年）。本改编为项目原创。",
        uncertainty=[
            "A 段和声骨架（Em–Am–B–B7–Am–B7–Em–B7）来自公开分析，但具体声部走向未与原版校勘。",
            "第 3 小节 B 大调 5 弦横按、第 10/14 小节 A 大调 3 弦小横按是标注者的选择。",
            "第 13 小节 F#4→G#4 滑音属编辑性连音，原版是否如此未核。",
        ],
        coverage_look_for=[
            "open_strings", "full_barre", "partial_barre", "position_shift",
            "high_position", "slide", "right_hand_pima", "chord",
        ],
    )


# ── 曲目 5：Sor B 小调练习曲（教学改编，16 小节） ───────────────────────────

B_FULL5 = [
    N("B2", 5, 2, 1, barre="S5Bm"),
    N("F#3", 4, 4, 3),
    N("D4", 2, 3, 2),          # 小三度，保证是 Bm 而不是 B5
    N("F#4", 1, 2, 1, barre="S5Bm"),
]
G_OPEN = [N("D3", 4, 0, None), N("G3", 3, 0, None), N("B3", 2, 0, None)]
D_OPEN = [N("A3", 3, 2, 3), N("D4", 2, 3, 2), N("F#4", 1, 2, 1)]
EM_OPEN = [N("G3", 3, 0, None), N("B3", 2, 0, None), N("E4", 1, 0, None)]
F7 = [N("A#3", 3, 3, 2), N("C#4", 2, 2, 1, barre="S5F7"), N("F#4", 1, 2, 1, barre="S5F7")]
A_OPEN5 = [N("E3", 4, 2, 2), N("A3", 3, 2, 3), N("C#4", 2, 2, 4)]


def sor_b_minor() -> Piece:
    bm_bass = N("B2", 5, 2, 1, barre="S5Bm")
    bars: list[list[Onset]] = []

    def bm_bar(melody: N) -> None:
        bars.append([
            one(8, bm_bass),
            chord(4, B_FULL5),
            one(4, melody),
        ])

    bm_bar(N("F#4", 1, 2, 1, barre="S5Bm"))       # 1
    bm_bar(N("B4", 1, 7, 4))                       # 2
    bars.append([                                  # 3 G
        one(8, N("G2", 6, 3, 3)),
        chord(4, G_OPEN),
        one(4, N("G4", 1, 3, 3)),
    ])
    bars.append([                                  # 4 D
        one(8, N("D3", 4, 0, None)),
        chord(4, D_OPEN),
        one(4, N("A4", 1, 5, 1)),
    ])
    # 5 Bm：低音 B2 跨拍延音（第 1、2 拍同音相连）
    bars.append([
        one(4, N("B2", 5, 2, 1, barre="S5Bm", tie="start", tie_group="s5b")),
        one(4, N("B2", 5, 2, 1, barre="S5Bm", tie="stop", tie_group="s5b")),
        chord(4, B_FULL5),
        one(4, N("B4", 1, 7, 4)),
    ])
    bars.append([                                  # 6 Em
        one(8, N("E2", 6, 0, None)),
        chord(4, EM_OPEN),
        one(4, N("E4", 1, 0, None)),
    ])
    bars.append([                                  # 7 F#7
        one(8, N("F#2", 6, 2, 1, barre="S5F7")),
        chord(4, F7),
        one(4, N("E4", 1, 0, None)),
    ])
    bm_bar(N("B4", 1, 7, 4))                       # 8
    bm_bar(N("F#4", 1, 2, 1, barre="S5Bm"))        # 9
    bars.append([                                  # 10 G
        one(8, N("G2", 6, 3, 3)),
        chord(4, G_OPEN),
        one(4, N("G4", 1, 3, 3)),
    ])
    bars.append([                                  # 11 D
        one(8, N("D3", 4, 0, None)),
        chord(4, D_OPEN),
        one(4, N("A4", 1, 5, 1)),
    ])
    bars.append([                                  # 12 A
        one(8, N("A2", 5, 0, None)),
        chord(4, A_OPEN5),
        one(4, N("E4", 1, 0, None)),
    ])
    bm_bar(N("B4", 1, 7, 4))                       # 13
    bars.append([                                  # 14 Em
        one(8, N("E2", 6, 0, None)),
        chord(4, EM_OPEN),
        one(4, N("E4", 1, 0, None)),
    ])
    # 15 F#7 + F#4→G4 击弦 + 末拍休止
    bars.append([
        one(4, N("F#2", 6, 2, 1, barre="S5F7")),
        chord(4, F7),
        one(2, N("F#4", 1, 2, 1, barre="S5F7",
                 slur="s5_hammer", slur_kind="hammer_on", slur_role="start")),
        one(2, N("G4", 1, 3, 2, slur="s5_hammer", slur_kind="hammer_on",
                 slur_role="stop", pos=2)),
        rest(4),
    ])
    bm_bar(N("F#4", 1, 2, 1, barre="S5Bm"))        # 16

    return Piece(
        slug="sor-b-minor-study",
        title="Estudio en Si menor (after Sor) — 教学改编",
        composer="Fernando Sor",
        birth=1778,
        death=1839,
        key_name="B minor",
        time_beats=4,
        time_beat_type=4,
        tempo_bpm=72,
        tempo_text="Andante",
        key_fifths=2,
        key_mode="minor",
        bars=bars,
        barres=[
            Barre("S5Bm", 1, 2, 1, 5, False),
            Barre("S5F7", 1, 2, 1, 6, False),
        ],
        transcription_note=(
            "手工教学改编（B 小调练习曲，after Sor）。和声骨架 Bm–G–D–A–Em–F#–Bm（第 7 小节旋律 E 构成 F#7），"
            "用 5 弦横按、开放把位与一次七品高把位旋律组成 16 小节练习；"
            "严格说这是按 Sor 语汇写的原创教学练习（style study），不是任何一首已知 Sor 作品的转录。"
        ),
        transcription_kind="didactic_arrangement",
        source_note="Sor 逝于 1839 年，其作品为公有领域。本改编为项目原创。",
        uncertainty=[
            "标题只写「Estudio en Si menor (after Sor)」，不冒充某个具体 Op. 编号；音高走向为项目原创。",
            "第 5 小节 B2 延音、第 15 小节 F#4→G4 击弦是编辑性写法。",
            "第 2/8/13 小节 B4（1 弦 7 品）用 4 指、把位记 4；也可用 1 指记 7 品，属可接受替代。",
        ],
        coverage_look_for=[
            "open_strings", "full_barre", "position_shift", "high_position",
            "hammer_on", "tie", "rest", "right_hand_pima", "chord",
        ],
    )


PIECES = [
    PIECE_SOR_C,
    PIECE_GIULIANI,
    tarrega_lagrima(),
    tarrega_adelita(),
    sor_b_minor(),
]


# ── 时值 → MusicXML type/dot ─────────────────────────────────────────────────

TYPE_BY_UNITS = {
    16: ("whole", 0),
    12: ("half", 1),
    8: ("half", 0),
    6: ("quarter", 1),
    4: ("quarter", 0),
    2: ("eighth", 0),
    1: ("16th", 0),
    3: ("eighth", 1),
}


def type_and_dot(units: int) -> tuple[str, int]:
    if units not in TYPE_BY_UNITS:
        raise ValueError(f"不支持的时值（十六分音符数）：{units}")
    return TYPE_BY_UNITS[units]


# ── 校验与展开 ───────────────────────────────────────────────────────────────

def validate_piece(piece: Piece) -> None:
    meter_units = piece.time_beats * (16 // piece.time_beat_type)
    for i, bar in enumerate(piece.bars):
        total = sum(o.dur for o in bar)
        if total != meter_units:
            raise ValueError(
                f"{piece.slug} 第 {i + 1} 小节时值 {total} != {meter_units}（十六分音符）"
            )
        for onset in bar:
            if onset.rest:
                continue
            if len({n.string for n in onset.notes}) != len(onset.notes):
                raise ValueError(f"{piece.slug} 第 {i + 1} 小节同弦冲突：{[n.pitch for n in onset.notes]}")
            for n in onset.notes:
                if not (1 <= n.string <= 6 and 0 <= n.fret <= MAX_FRET):
                    raise ValueError(f"{piece.slug} 越界位置：{n}")
                expected = OPEN_MIDI[n.string] + n.fret
                if pitch_midi(n.pitch) != expected:
                    raise ValueError(
                        f"{piece.slug} 第 {i + 1} 小节 {n.pitch} 在 {n.string} 弦 {n.fret} 品 = "
                        f"{midi_name(expected)}，不匹配"
                    )
                if n.fret == 0 and n.lh is not None:
                    raise ValueError(f"{piece.slug} 空弦不应有左手手指：{n}")
                if n.fret > 0 and n.lh is None:
                    raise ValueError(f"{piece.slug} 按弦音缺左手手指：{n}")
    # 横按定义检查
    by_id = {b.id: b for b in piece.barres}
    for b in piece.barres:
        if not (1 <= b.finger <= 4):
            raise ValueError(f"{piece.slug} 横按手指非法：{b}")
        if not (1 <= b.from_string <= 6 and 1 <= b.to_string <= 6):
            raise ValueError(f"{piece.slug} 横按弦范围非法：{b}")
        if b.from_string > b.to_string:
            raise ValueError(f"{piece.slug} 横按 from > to：{b}")
        if (b.to_string - b.from_string + 1) < 2:
            raise ValueError(f"{piece.slug} 横按必须跨至少 2 根弦：{b}")
        if b.is_partial != ((b.to_string - b.from_string + 1) <= 3):
            raise ValueError(f"{piece.slug} 横按 is_partial 与弦数不一致：{b}")
    for bar_idx, bar in enumerate(piece.bars):
        for onset in bar:
            for n in onset.notes:
                if n.barre and n.barre not in by_id:
                    raise ValueError(f"{piece.slug} 未定义的横按组：{n.barre}")
                if n.barre and n.lh != by_id[n.barre].finger:
                    raise ValueError(f"{piece.slug} 横按音左手手指与横按定义不一致：{n}")
                if n.barre and n.fret != by_id[n.barre].fret:
                    raise ValueError(f"{piece.slug} 横按音品位与横按定义不一致：{n}")
    # 连音配对
    starts: dict[str, tuple[N, str]] = {}
    for bar in piece.bars:
        for onset in bar:
            for n in onset.notes:
                if n.slur:
                    if n.slur_role == "start":
                        starts[n.slur] = (n, n.slur_kind or "")
                    elif n.slur_role == "stop":
                        if n.slur not in starts:
                            raise ValueError(f"{piece.slug} 连音 stop 无 start：{n.slur}")
                        s, kind = starts.pop(n.slur)
                        if s.string != n.string:
                            raise ValueError(f"{piece.slug} 连音 {n.slur} 两端不同弦")
                        if kind in ("hammer_on", "pull_off") and s.fret == n.fret:
                            raise ValueError(f"{piece.slug} 连音 {n.slur} 两端同品")
    if starts:
        raise ValueError(f"{piece.slug} 有未闭合连音：{list(starts)}")
    # 延音配对
    tie_starts: dict[str, N] = {}
    for bar in piece.bars:
        for onset in bar:
            for n in onset.notes:
                if n.tie == "start":
                    if not n.tie_group:
                        raise ValueError(f"{piece.slug} tie start 缺 group")
                    tie_starts[n.tie_group] = n
                elif n.tie == "stop":
                    if not n.tie_group or n.tie_group not in tie_starts:
                        raise ValueError(f"{piece.slug} tie stop 无 start：{n.tie_group}")
                    s = tie_starts.pop(n.tie_group)
                    if s.pitch != n.pitch:
                        raise ValueError(f"{piece.slug} 延音两端音高不同：{s.pitch}/{n.pitch}")
    if tie_starts:
        raise ValueError(f"{piece.slug} 有未闭合延音：{list(tie_starts)}")


def bar_stats(piece: Piece) -> dict:
    """按 onset 组算 position / move_count / max_span / barre_count。"""
    fretted_positions: list[int] = []
    max_span = 0
    for bar in piece.bars:
        for onset in bar:
            if onset.rest:
                continue
            assignments = [n for n in onset.notes if n.tie != "stop"]
            if not assignments:
                continue
            barre_ids = {n.barre for n in assignments if n.barre}
            fretted = [n for n in assignments if n.fret > 0]
            if not fretted:
                continue
            override = next((n.pos for n in onset.notes if n.pos is not None), None)
            if override is not None:
                pos = override
            elif barre_ids:
                b = {x.id: x for x in piece.barres}[sorted(barre_ids)[0]]
                pos = b.fret
            elif max(n.fret for n in fretted) <= 4:
                pos = 0
            else:
                f1 = [n for n in fretted if n.lh == 1]
                if f1:
                    if len({n.fret for n in f1}) != 1:
                        raise ValueError(f"{piece.slug} 同一 onset 的 1 指在不同品")
                    pos = f1[0].fret
                else:
                    min_fret = min(n.fret for n in fretted)
                    min_lh = min(n.lh for n in fretted)
                    pos = max(0, min_fret - (min_lh - 1))
            # 手型范围
            if pos == 0:
                if max(n.fret for n in fretted) > 4:
                    raise ValueError(f"{piece.slug} 开放把位出现 5 品以上：{[n.pitch for n in fretted]}")
            else:
                for n in fretted:
                    if not (pos <= n.fret <= pos + 4):
                        raise ValueError(
                            f"{piece.slug} 把位 {pos} 装不下 {n.pitch}（{n.fret} 品）"
                        )
                f1 = [n for n in fretted if n.lh == 1]
                if f1 and any(n.fret != pos for n in f1):
                    raise ValueError(f"{piece.slug} 1 指不在把位 {pos}：{[n.fret for n in f1]}")
            span = max(n.fret for n in fretted) - min(n.fret for n in fretted)
            max_span = max(max_span, span)
            fretted_positions.append(pos)
    move_count = sum(
        1 for a, b in zip(fretted_positions, fretted_positions[1:]) if a != b
    )
    barre_count = len({n.barre for bar in piece.bars for o in bar for n in o.notes if n.barre})
    return {
        "move_count": move_count,
        "max_span": max_span,
        "barre_count": barre_count,
        "hold_break_count": 0,
        "fretted_positions": fretted_positions,
    }


# ── MusicXML 写出 ────────────────────────────────────────────────────────────

def xml_escape(text: str) -> str:
    return (text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace('"', "&quot;"))


def note_xml(n: N | None, dur: int, *, rest_note: bool = False,
             chord_flag: bool = False, voice: int = 1) -> str:
    typ, dots = type_and_dot(dur)
    lines: list[str] = ["      <note>"]
    if chord_flag:
        lines.append("        <chord/>")
    if rest_note:
        lines.append("        <rest/>")
    else:
        assert n is not None
        midi = pitch_midi(n.pitch)
        written_octave = midi // 12 - 1 + 1  # 发声音高 + 1 个八度 = 书写音高
        pc = midi % 12
        names = [("C", 0), ("C", 1), ("D", 0), ("D", 1), ("E", 0), ("F", 0),
                 ("F", 1), ("G", 0), ("G", 1), ("A", 0), ("A", 1), ("B", 0)]
        step, alter = names[pc]
        lines.append("        <pitch>")
        lines.append(f"          <step>{step}</step>")
        if alter:
            lines.append(f"          <alter>{alter}</alter>")
        lines.append(f"          <octave>{written_octave}</octave>")
        lines.append("        </pitch>")
    lines.append(f"        <duration>{dur}</duration>")
    lines.append(f"        <voice>{voice}</voice>")
    lines.append(f"        <type>{typ}</type>")
    for _ in range(dots):
        lines.append("        <dot/>")
    if n is not None and not rest_note:
        if n.tie == "start":
            lines.append('        <tie type="start"/>')
        elif n.tie == "stop":
            lines.append('        <tie type="stop"/>')
        if n.tie or n.slur:
            lines.append("        <notations>")
            if n.tie == "start":
                lines.append('          <tied type="start"/>')
            elif n.tie == "stop":
                lines.append('          <tied type="stop"/>')
            if n.slur:
                role = n.slur_role or "start"
                lines.append(f'          <slur number="1" type="{role}"/>')
                if n.slur_kind in ("hammer_on", "pull_off", "slide"):
                    tag = {"hammer_on": "hammer-on", "pull_off": "pull-off",
                           "slide": "slide"}[n.slur_kind]
                    lines.append("          <technical>")
                    lines.append(f'            <{tag} number="1" type="{role}"/>')
                    lines.append("          </technical>")
            lines.append("        </notations>")
    lines.append("      </note>")
    return "\n".join(lines)


def musicxml_text(piece: Piece) -> str:
    meter_units = piece.time_beats * (16 // piece.time_beat_type)
    lines: list[str] = [
        '<?xml version="1.0" encoding="UTF-8"?>',
        '<!DOCTYPE score-partwise PUBLIC "-//Recordare//DTD MusicXML 4.0 Partwise//EN" '
        '"http://www.musicxml.org/dtds/partwise.dtd">',
        "<!--",
        f"  {xml_escape(piece.title)}",
        f"  Composer: {xml_escape(piece.composer)} ({piece.birth}–{piece.death})",
        "  Public domain work; this MusicXML transcription is original project content.",
        "  See the sibling README and annotation JSON for source notes.",
        "-->",
        '<score-partwise version="4.0">',
        "  <work>",
        f"    <work-title>{xml_escape(piece.title)}</work-title>",
        "  </work>",
        "  <identification>",
        f'    <creator type="composer">{xml_escape(piece.composer)}</creator>',
        "    <rights>Public domain work; transcription Apache-2.0</rights>",
        "    <encoding>",
        "      <software>guitar-score golden transcription (hand-written)</software>",
        "    </encoding>",
        "  </identification>",
        "  <part-list>",
        '    <score-part id="P1">',
        "      <part-name>Guitar</part-name>",
        '      <score-instrument id="P1-I1">',
        "        <instrument-name>classical_guitar</instrument-name>",
        "      </score-instrument>",
        "    </score-part>",
        "  </part-list>",
        '  <part id="P1">',
    ]
    for m, bar in enumerate(piece.bars):
        lines.append(f'    <measure number="{m + 1}">')
        if m == 0:
            lines.append("      <attributes>")
            lines.append(f"        <divisions>{DIVISIONS}</divisions>")
            lines.append("        <key>")
            lines.append(f"          <fifths>{piece.key_fifths}</fifths>")
            lines.append(f"          <mode>{piece.key_mode}</mode>")
            lines.append("        </key>")
            lines.append("        <time>")
            lines.append(f"          <beats>{piece.time_beats}</beats>")
            lines.append(f"          <beat-type>{piece.time_beat_type}</beat-type>")
            lines.append("        </time>")
            lines.append("        <clef>")
            lines.append("          <sign>G</sign>")
            lines.append("          <line>2</line>")
            lines.append("          <clef-octave-change>-1</clef-octave-change>")
            lines.append("        </clef>")
            lines.append("      </attributes>")
            lines.append('      <direction placement="above">')
            lines.append("        <direction-type>")
            lines.append("          <metronome>")
            lines.append("            <beat-unit>quarter</beat-unit>")
            lines.append(f"            <per-minute>{piece.tempo_bpm}</per-minute>")
            lines.append("          </metronome>")
            lines.append(f"          <words>{xml_escape(piece.tempo_text)}</words>")
            lines.append("        </direction-type>")
            lines.append("      </direction>")
        if m in piece.key_changes:
            fifths, mode = piece.key_changes[m]
            lines.append("      <attributes>")
            lines.append("        <key>")
            lines.append(f"          <fifths>{fifths}</fifths>")
            lines.append(f"          <mode>{mode}</mode>")
            lines.append("        </key>")
            lines.append("      </attributes>")
        for o, onset in enumerate(bar):
            if onset.rest:
                lines.append(note_xml(None, onset.dur, rest_note=True))
                continue
            for k, n in enumerate(onset.notes):
                lines.append(note_xml(n, onset.dur, chord_flag=(k > 0)))
        lines.append("    </measure>")
    lines.append("  </part>")
    lines.append("</score-partwise>")
    lines.append("")
    return "\n".join(lines)


# ── 事件展开（与 core/semantic 的线性顺序一致） ─────────────────────────────

def expand_events(piece: Piece) -> list[dict]:
    """返回按播放顺序排列的事件；含休止与延音终点，linear_index 连续。"""
    events: list[dict] = []
    for m, bar in enumerate(piece.bars):
        onset_tick = 0
        for o, onset in enumerate(bar):
            # note_id 的 seq 是该小节内 <note> 元素的 1 起序号
            note_seq_start = sum(
                1 if prev.rest else len(prev.notes) for prev in bar[:o]
            )
            for k, n in enumerate(onset.notes if not onset.rest else [None]):
                seq = note_seq_start + k + 1
                events.append({
                    "measure": m,
                    "onset_tick": onset_tick,
                    "seq": seq,
                    "note_id": f"n1-{m}-{seq}",
                    "dur": onset.dur,
                    "rest": onset.rest,
                    "note": n,
                    "onset_index": o,
                    "chord_size": 0 if onset.rest else len(onset.notes),
                })
            onset_tick += onset.dur
    # 同一 measure 内按 (onset, note_id) 排；跨小节按谱面顺序
    ordered: list[dict] = []
    by_measure: dict[int, list[dict]] = {}
    for e in events:
        by_measure.setdefault(e["measure"], []).append(e)
    for m in sorted(by_measure):
        ordered.extend(sorted(by_measure[m], key=lambda e: (e["onset_tick"], e["note_id"])))
    for i, e in enumerate(ordered):
        e["linear_index"] = i
    return ordered


def position_of_onset(piece: Piece, events: list[dict], linear_index: int) -> int:
    """给一个 onset 组算把位；事件按线性顺序给出，取同 onset 同 group 的组。"""
    ev = events[linear_index]
    group = [
        x for x in events
        if x["measure"] == ev["measure"] and x["onset_tick"] == ev["onset_tick"]
    ]
    assignments = [x["note"] for x in group if x["note"] is not None and x["note"].tie != "stop"]
    if not assignments:
        return -1
    barre_ids = {n.barre for n in assignments if n.barre}
    fretted = [n for n in assignments if n.fret > 0]
    if not fretted:
        return -1
    override = next((n.pos for n in assignments if n.pos is not None), None)
    if override is not None:
        return override
    if barre_ids:
        return {b.id: b for b in piece.barres}[sorted(barre_ids)[0]].fret
    if max(n.fret for n in fretted) <= 4:
        return 0
    f1 = [n for n in fretted if n.lh == 1]
    if f1:
        return f1[0].fret
    min_fret = min(n.fret for n in fretted)
    min_lh = min(n.lh for n in fretted)
    return max(0, min_fret - (min_lh - 1))


def build_annotation(piece: Piece, musicxml_text_str: str) -> dict:
    events = expand_events(piece)
    stats = bar_stats(piece)

    # 把位：先算 fretted 组，再给全空弦组补（曲首看后面，中间沿用前一个）
    pos_by_group: dict[tuple[int, int], int] = {}
    for e in events:
        if e["note"] is not None and e["note"].tie != "stop":
            key = (e["measure"], e["onset_tick"])
            if key not in pos_by_group:
                pos_by_group[key] = position_of_onset(piece, events, e["linear_index"])
    fretted_keys = [k for k, v in pos_by_group.items() if v >= 0]
    last = None
    for e in events:
        key = (e["measure"], e["onset_tick"])
        if key in pos_by_group and pos_by_group[key] >= 0:
            last = pos_by_group[key]
            continue
        if key not in pos_by_group or pos_by_group[key] < 0:
            if last is None:
                later = [pos_by_group[k] for k in fretted_keys if k > key]
                pos_by_group[key] = later[0] if later else 0
            else:
                pos_by_group[key] = last
            if last is not None:
                last = pos_by_group[key]

    assignments = []
    for e in events:
        if e["rest"]:
            continue
        n: N = e["note"]
        if n.tie == "stop":
            continue
        key = (e["measure"], e["onset_tick"])
        pos = pos_by_group[key]
        group_events = [
            x for x in events
            if x["measure"] == e["measure"] and x["onset_tick"] == e["onset_tick"]
            and x["note"] is not None
        ]
        chord_id = group_events[0]["note_id"] if len(group_events) > 1 else None
        assignments.append({
            "note_id": e["note_id"],
            "linear_index": e["linear_index"],
            "chord_id": chord_id,
            "string_id": n.string,
            "fret": n.fret,
            "left_finger": n.lh,
            "right_finger": n.rh,
            "barre_group_id": n.barre,
            "hand_shape_id": f"hs-m{e['measure'] + 1}-t{e['onset_tick'] * (TICKS_PER_QUARTER // UNITS_PER_QUARTER)}",
            "position": pos,
            "is_hold": n.tie == "start",
            "is_slide": n.is_slide,
            "candidate_rank": 1,
            "total_cost": 0.0,
            "cost_breakdown": {
                "move": 0.0, "stretch": 0.0, "hold": 0.0, "melody": 0.0,
                "righthand": 0.0, "barre": 0.0, "position": 0.0, "details": [],
            },
            "rule_violations": [],
            "user_modified": False,
            "algo_version": "golden-annotation/1.0.0",
        })

    # 覆盖标签
    notes = [n for bar in piece.bars for o in bar for n in o.notes]
    kinds = {n.slur_kind for n in notes if n.slur_kind}
    coverage = []
    if any(n.fret == 0 for n in notes):
        coverage.append("open_strings")
    if any(b.is_partial for b in piece.barres):
        coverage.append("partial_barre")
    if any(not b.is_partial for b in piece.barres):
        coverage.append("full_barre")
    if any(abs(a - b) >= 2 for a, b in
           zip(stats["fretted_positions"], stats["fretted_positions"][1:])):
        coverage.append("position_shift")
    if any(a["position"] >= 5 for a in assignments):
        coverage.append("high_position")
    if "hammer_on" in kinds:
        coverage.append("hammer_on")
    if "pull_off" in kinds:
        coverage.append("pull_off")
    if "slide" in kinds:
        coverage.append("slide")
    if any(n.tie == "start" for n in notes):
        coverage.append("tie")
    if any(o.rest for bar in piece.bars for o in bar):
        coverage.append("rest")
    if any(len(o.notes) >= 3 for bar in piece.bars for o in bar if not o.rest):
        coverage.append("chord")
    if {n.rh for n in notes} >= {"p", "i", "m", "a"}:
        coverage.append("right_hand_pima")

    sha = hashlib.sha256(musicxml_text_str.encode("utf-8")).hexdigest()
    result = {
        "version": "1.0.0",
        "timeline_revision": 1,
        "algo_version": "golden-annotation/1.0.0",
        "locked_note_ids": [],
        "candidate_count": 1,
        "selected_candidate_rank": 1,
        "candidates": [{
            "candidate_rank": 1,
            "label": "least_effort",
            "total_cost": 0.0,
            "move_count": stats["move_count"],
            "max_span": stats["max_span"],
            "barre_count": stats["barre_count"],
            "hold_break_count": 0,
            "assignments": assignments,
        }],
        "unsolvable": [],
    }

    return {
        "schema": "golden-annotation/1.0.0",
        "piece": {
            "id": piece.slug,
            "title": piece.title,
            "composer": piece.composer,
            "composer_birth_year": piece.birth,
            "composer_death_year": piece.death,
            "public_domain_basis": (
                f"作者 {piece.composer} 逝于 {piece.death} 年；"
                f"{piece.death + 70} 年后作品进入公有领域（本文件 {2026} 年制作）。"
            ),
            "key": piece.key_name,
            "time_signature": f"{piece.time_beats}/{piece.time_beat_type}",
            "tempo_bpm": piece.tempo_bpm,
            "measure_count": len(piece.bars),
            "tuning_id": "standard",
            "capo": 0,
            "score_revision": 1,
            "transcription": {
                "kind": piece.transcription_kind,
                "status": "not_collated_with_primary_source",
                "note": piece.transcription_note,
            },
            "source": {
                "note": piece.source_note,
                "license": "原作品公有领域；MusicXML 转录与标注为项目原创，随仓库以 Apache-2.0 发布。",
            },
            "uncertainty": piece.uncertainty,
        },
        "musicxml": {
            "path": f"scores/{piece.slug}.musicxml",
            "sha256": sha,
            "measures": len(piece.bars),
            "divisions": DIVISIONS,
            "ticks_per_quarter": TICKS_PER_QUARTER,
        },
        "tuning": {
            "id": "standard",
            "name": "Standard E (E2 A2 D3 G3 B3 E4)",
            "strings": [
                {"string_id": 1, "open_pitch_midi": 64, "open_pitch_name": "E4"},
                {"string_id": 2, "open_pitch_midi": 59, "open_pitch_name": "B3"},
                {"string_id": 3, "open_pitch_midi": 55, "open_pitch_name": "G3"},
                {"string_id": 4, "open_pitch_midi": 50, "open_pitch_name": "D3"},
                {"string_id": 5, "open_pitch_midi": 45, "open_pitch_name": "A2"},
                {"string_id": 6, "open_pitch_midi": 40, "open_pitch_name": "E2"},
            ],
        },
        "barres": [
            {
                "barre_group_id": b.id,
                "finger": b.finger,
                "fret": b.fret,
                "from_string": b.from_string,
                "to_string": b.to_string,
                "is_partial": b.is_partial,
            }
            for b in piece.barres
        ],
        "coverage_claim": coverage,
        "annotation": {
            "status": "pending_expert_review",
            "annotator": "A7 (agent)",
            "reviewer": None,
            "reviewed_at": None,
            "rules_version": "1.0.0",
            "note": (
                "单标注者完成；尚未由演奏者双人复核。所有争议/不确定项见 piece.uncertainty "
                "和 ANNOTATION.md 的「待专家确认」。"
            ),
            "disputes": [],
        },
        "fingering_result": result,
    }


# ── 主流程 ───────────────────────────────────────────────────────────────────

def main() -> None:
    SCORES.mkdir(parents=True, exist_ok=True)
    for piece in PIECES:
        validate_piece(piece)
        stats = bar_stats(piece)
        xml = musicxml_text(piece)
        annotation = build_annotation(piece, xml)
        # 自检：生成的标注能通过自己的统计
        assert annotation["fingering_result"]["candidates"][0]["move_count"] == stats["move_count"]
        xml_path = SCORES / f"{piece.slug}.musicxml"
        json_path = SCORES / f"{piece.slug}.annotation.json"
        xml_path.write_text(xml, encoding="utf-8")
        json_path.write_text(json.dumps(annotation, ensure_ascii=False, indent=2) + "\n",
                             encoding="utf-8")
        measures = len(piece.bars)
        assignments = len(annotation["fingering_result"]["candidates"][0]["assignments"])
        print(f"  {piece.slug}: {measures} 小节, {assignments} 个标注音, "
              f"move={stats['move_count']} span={stats['max_span']} barre={stats['barre_count']} "
              f"coverage={','.join(annotation['coverage_claim'])}")


if __name__ == "__main__":
    main()
