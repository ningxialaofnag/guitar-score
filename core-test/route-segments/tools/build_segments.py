#!/usr/bin/env python3
"""生成技术路线 §8.1 的十段固定回归乐谱（T-0003/T-0203 后续）。

用法：python3 core-test/route-segments/tools/build_segments.py

设计取舍
--------
* 十段每段独立存放（`slug.musicxml` + `slug.annotation.json`），不混入 `core-test/golden/scores`，
  避免改变黄金集五首的统计基线。
* 1–4、6 段是项目原创的技术练习；5、7、8、9、10 段从现有黄金集乐器改写/节选，
  标注直接复用原黄金集生成器（同一份「弦+品+手指」表同时生成 MusicXML 与 annotation）。
* 9 段为《Lágrima》第 10、15 小节拼接，用于同时覆盖滑音与勾弦。
* 生成器只是构建工具；校验用 `core-test/golden/check_golden.py --golden-dir core-test/route-segments`
  和 `score-lint route-metrics --dir core-test/route-segments/scores`。
"""
from __future__ import annotations

import json
import sys
from dataclasses import replace
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
SCORES = ROOT / "scores"

sys.path.insert(0, str(ROOT.parent / "golden" / "tools"))
import build_golden as bg  # noqa: E402

N = bg.N
Barre = bg.Barre
Piece = bg.Piece
one = bg.one
chord = bg.chord
rest = bg.rest


ANON = dict(
    composer="Anonymous",
    birth=1800,
    death=1900,
    transcription_kind="didactic_arrangement",
    source_note=(
        "本项目原创技术练习，无第三方作品；按匿名公有领域练习登记，"
        "随仓库以 Apache-2.0 发布。"
    ),
    uncertainty=[
        "本段是为技术路线 §8.1 回归集编写的工程练习，不是历史作品。",
        "Anonymous/1800/1900 是满足现行黄金集格式的匿名占位元数据，不主张任何历史作者。",
        "标注由 A7（agent）给出，尚未经演奏者复核。",
    ],
)


def custom(slug: str, title: str, *, bars, time_beats: int, time_beat_type: int,
           tempo_bpm: int, key_name: str, key_fifths: int, key_mode: str,
           note: str, barres=None) -> Piece:
    return Piece(
        slug=slug,
        title=title,
        key_name=key_name,
        time_beats=time_beats,
        time_beat_type=time_beat_type,
        tempo_bpm=tempo_bpm,
        tempo_text="Exercise",
        key_fifths=key_fifths,
        key_mode=key_mode,
        bars=bars,
        barres=barres or [],
        transcription_note=note,
        **ANON,
    )


def excerpt(src: Piece, indices: list[int], slug: str, title: str, note: str,
            *, key_name: str, key_fifths: int, key_mode: str) -> Piece:
    bars = [src.bars[i] for i in indices]
    used = {n.barre for bar in bars for onset in bar for n in onset.notes if n.barre}
    return Piece(
        slug=slug,
        title=title,
        composer=src.composer,
        birth=src.birth,
        death=src.death,
        key_name=key_name,
        time_beats=src.time_beats,
        time_beat_type=src.time_beat_type,
        tempo_bpm=src.tempo_bpm,
        tempo_text=src.tempo_text,
        key_fifths=key_fifths,
        key_mode=key_mode,
        bars=bars,
        barres=[b for b in src.barres if b.id in used],
        key_changes={},
        transcription_kind=src.transcription_kind,
        transcription_note=note,
        source_note=src.source_note,
        uncertainty=[
            f"节选/改写自黄金集 `{src.slug}`，不是完整作品；指法标注沿用原黄金集。",
            "节选造成了上下文缺失；原黄金集的专家复核仍未完成。",
        ],
    )


def pitch(string: int, fret: int) -> str:
    return bg.midi_name(bg.OPEN_MIDI[string] + fret)


def chord_notes(spec: list[tuple[int, int, int | None]], pos: int | None = None) -> list[N]:
    return [N(pitch(s, f), s, f, lh, pos=pos) for s, f, lh in spec]


def build() -> list[Piece]:
    pieces: list[Piece] = []

    # 1) 单声部音阶（含 0→5 把位换把）
    scale_bar1 = [
        one(4, N("C3", 5, 3, 3, pos=0)),
        one(4, N("D3", 4, 0, None)),
        one(4, N("E3", 4, 2, 2, pos=0)),
        one(4, N("F3", 4, 3, 3, pos=0)),
    ]
    scale_bar2 = [
        one(4, N("G3", 4, 5, 1, pos=5)),
        one(4, N("A3", 4, 7, 3, pos=5)),
        one(4, N("B3", 4, 9, 4, pos=5)),
        one(4, N("C4", 3, 5, 1, pos=5)),
    ]
    pieces.append(custom(
        "01-single-line-scale",
        "单声部 C 大调音阶 C3–C4（含 0→5 把位换把）",
        bars=[scale_bar1, scale_bar2],
        time_beats=4, time_beat_type=4, tempo_bpm=80,
        key_name="C major", key_fifths=0, key_mode="major",
        note="C3–C4 单声部音阶；第 2 小节整体换到第 5 把位，用于回归乐句切分与换把趋势。",
    ))

    # 2) 分解和弦（低-高-中-高，阿尔贝蒂型）
    arp_bar1 = [
        one(4, N("C3", 5, 3, 3, pos=0)),
        one(4, N("C4", 2, 1, 1, pos=0)),
        one(4, N("G3", 3, 0, None)),
        one(4, N("C4", 2, 1, 1, pos=0)),
    ]
    arp_bar2 = [
        one(4, N("D3", 4, 0, None)),
        one(4, N("D4", 2, 3, 3, pos=0)),
        one(4, N("A3", 3, 2, 2, pos=0)),
        one(4, N("D4", 2, 3, 3, pos=0)),
    ]
    pieces.append(custom(
        "02-alberti-arpeggio",
        "分解和弦：阿尔贝蒂低音型",
        bars=[arp_bar1, arp_bar2],
        time_beats=4, time_beat_type=4, tempo_bpm=80,
        key_name="C major", key_fifths=0, key_mode="major",
        note="每拍一个音的低-高-中-高分解和弦；测试旋律代理与同弦连贯性指标。",
    ))

    # 3) 四音密集排列和弦（相邻四弦，手型跨度 2 品）
    cadd9 = chord_notes([(4, 2, 2), (3, 0, None), (2, 1, 1), (1, 3, 3)], pos=0)
    fmaj7 = chord_notes([(4, 3, 3), (3, 2, 2), (2, 1, 1), (1, 0, None)], pos=0)
    dense = [chord(8, cadd9, pos=0), chord(8, fmaj7, pos=0)]
    pieces.append(custom(
        "03-dense-four-note-chords",
        "四音和弦：密集排列（相邻四弦）",
        bars=[list(dense), list(dense)],
        time_beats=4, time_beat_type=4, tempo_bpm=60,
        key_name="C major", key_fifths=0, key_mode="major",
        note="Cadd9 与 Fmaj7 两个四音密集和弦交替；回归纵向避让与四音全标注。",
    ))

    # 4) 四音开放排列和弦（跨 6–1 弦，跳弦）
    g_open = chord_notes([(6, 3, 3), (4, 0, None), (2, 0, None), (1, 3, 4)], pos=0)
    em7 = chord_notes([(6, 0, None), (4, 2, 2), (2, 0, None), (1, 0, None)], pos=0)
    open_chords = [chord(8, g_open, pos=0), chord(8, em7, pos=0)]
    pieces.append(custom(
        "04-open-four-note-chords",
        "四音和弦：开放排列（跨 6–1 弦）",
        bars=[list(open_chords), list(open_chords)],
        time_beats=4, time_beat_type=4, tempo_bpm=60,
        key_name="C major", key_fifths=0, key_mode="major",
        note="G 与 Em7 的开放排列四音和弦；四个音分布在 6/4/2/1 弦，测试跳弦与纵向避让。",
    ))

    # 5) 旋律加低音（取自 Sor B 小调教学改编第 3–4 小节）
    sor_b = bg.sor_b_minor()
    pieces.append(excerpt(
        sor_b, [2, 3], "05-melody-and-bass",
        "旋律加低音（Sor B 小调 第3–4小节）",
        "原黄金集第 3–4 小节：低音 + 中声和弦 + 高声旋律，用作「旋律+低音」回归段。",
        key_name="B minor", key_fifths=2, key_mode="minor",
    ))

    # 6) 保留音跨小节（E2 从第 1 小节末拍延到第 2 小节首拍）
    tie_bar1 = [
        one(4, N("G4", 1, 3, 3, pos=0)),
        one(4, N("B3", 2, 0, None)),
        one(4, N("E2", 6, 0, None, tie="start", tie_group="cross1")),
    ]
    tie_bar2 = [
        one(4, N("E2", 6, 0, None, tie="stop", tie_group="cross1")),
        one(4, N("G4", 1, 3, 3, pos=0)),
        one(4, N("E4", 1, 0, None)),
    ]
    pieces.append(custom(
        "06-cross-measure-tie",
        "保留音跨小节（低音 E2）",
        bars=[tie_bar1, tie_bar2],
        time_beats=3, time_beat_type=4, tempo_bpm=60,
        key_name="C major", key_fifths=0, key_mode="major",
        note="第 1 小节第 3 拍 E2 延到第 2 小节第 1 拍；测试 H-05/保留音与跨小节延音。",
    ))

    # 7) 横按段落（部分横按；取自 Adelita 第 10–11 小节）
    adelita = bg.tarrega_adelita()
    pieces.append(excerpt(
        adelita, [9, 10], "07-partial-barre",
        "横按段落（Adelita 第10–11小节，3 弦部分横按）",
        "原黄金集第 10–11 小节：A 大调 3 弦小横按；回归部分横按与空弦混合。",
        key_name="E major", key_fifths=4, key_mode="major",
    ))

    # 8) 高把位段落（取自 Lágrima 第 1–4 小节，1 弦 9–12 品为主）
    lagrima = bg.tarrega_lagrima()
    pieces.append(excerpt(
        lagrima, [0, 1, 2, 3], "08-high-position",
        "高把位段落（Lágrima 第1–4小节）",
        "原黄金集第 1–4 小节：1 弦 12/11/9/7 品下行旋律 + 空弦伴奏；回归高把位与两位数品位。",
        key_name="E major", key_fifths=4, key_mode="major",
    ))

    # 9) 滑音与装饰音（Lágrima 第 10、15 小节拼接：滑音 + 勾弦）
    pieces.append(excerpt(
        lagrima, [9, 14], "09-slide-and-ornament",
        "滑音与装饰音（Lágrima 第10/15小节拼接）",
        "第 10 小节 D5→C5 滑音 + 第 15 小节 G4→F#4 勾弦；因两小节在曲中不相邻，本段为拼接回归段。",
        key_name="E minor", key_fifths=1, key_mode="minor",
    ))

    # 10) 真实曲目片段（Sor B 小调教学改编第 13–16 小节）
    pieces.append(excerpt(
        sor_b, [12, 13, 14, 15], "10-real-excerpt",
        "曲目片段（Sor B 小调 第13–16小节）",
        "原黄金集末尾四小节：5 弦横按、击弦、休止与四音和弦；作为真实曲目难点回归段。",
        key_name="B minor", key_fifths=2, key_mode="minor",
    ))

    return pieces


def main() -> None:
    SCORES.mkdir(parents=True, exist_ok=True)
    for piece in build():
        bg.validate_piece(piece)
        xml = bg.musicxml_text(piece)
        ann = bg.build_annotation(piece, xml)
        (SCORES / f"{piece.slug}.musicxml").write_text(xml, encoding="utf-8")
        (SCORES / f"{piece.slug}.annotation.json").write_text(
            json.dumps(ann, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
        print(f"{piece.slug}: {len(piece.bars)} 小节, {ann['fingering_result']['candidates'][0]['assignments'].__len__()} 音, "
              f"coverage={','.join(ann['coverage_claim'])}")


if __name__ == "__main__":
    main()
