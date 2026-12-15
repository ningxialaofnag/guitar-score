#!/usr/bin/env python3
"""T-0507 第 31 批：GAPS 20 页的**印刷左手指法（未圈 0–4）**通道评估。

数据来自 gaps_real.py 生成的 /tmp/omr-gaps-real（GAPS，MIT，固定提交）：20 首真实古典吉他
独奏谱的 P1 五线谱页（OSMD 渲染）。每页做三件事：
  1. `omr-corpus truth` 重新导出带指法列的真值（第 31 批给 truth 加了
     left_finger / right_finger / string_id 三列）；
  2. `omr-corpus homr-kotlin --guitar-8vb --dump-fingerings` 重新识别并导出 U 通道
     （未圈左手数字 0–4）的候选与挂接；
  3. 把 OMR 输出的 MusicXML 再交给 `truth` 得到 OMR note_id → (小节, 音高) 的对应，
     再按 compare.py 的 (小节, 发声音高) 多重集贪心与真值对齐，最后看真值有 1–4 指法的音
     是否被 U 通道挂上且值相等。

口径与限制：
- 契约 left_finger 只存 1–4（0=空弦只提示不写入），所以主指标只评 1–4；0 的候选/挂接另
  从真值 XML 的原始 <fingering>0</fingering> 判对错（第 32 批起），写进附加精度（含空弦 0）。
- 音符对齐不看 onset/voice（与 compare.py 一致）；和弦里同音高的重复音可能错配，
  此时按出现顺序配对。
- U 候选（candidate）里包含未挂上音符的，也有挂到音符上的（match）。真值里指法印在
  哪个音上**是**知道的，所以本评估同时给：
  - 条件召回：真值有指法且音符被正确识别的音中，U 值挂对的比例；
  - 总体召回：全部真值 1–4 指法中挂对的比例（用命中/真值总数）；
  - 附加精度：U match 落到（对齐过的）真值音上的，值对 / 值错 / 真值无指法（误挂）；
  - 还有挂不到已对齐音符的 U match（OMR 多出的音或对齐不了的音）。
- 页面与数据不进仓库。用法：
  ~/.cache/homr-venv/bin/python tools/omr-corpus/gaps_fingering.py \
      --corpus /tmp/omr-gaps-real --work /tmp/omr-gaps-fing
"""
import argparse
import json
import re
import sys
import xml.etree.ElementTree as ET
from collections import Counter, defaultdict
from pathlib import Path


def parse_truth(path: Path):
    """真值/OMR-notes TSV（11 列；旧 8 列也能读，指法列当空）。"""
    rows = []
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("#") or line.startswith("measure_index"):
            continue
        c = line.split("\t")

        def col(i):
            return c[i] if len(c) > i and c[i] != "" else ""

        rows.append({
            "measure": int(c[0]),
            "order": int(c[1]),
            "onset": int(c[2]),
            "quarter": float(c[4]),
            "midi": int(c[5]),
            "name": c[6],
            "note_id": col(7),
            "left_finger": int(c[8]) if col(8).isdigit() else None,
            "right_finger": col(9),
            "string_id": int(c[10]) if col(10).isdigit() else None,
        })
    return rows


def parse_dump(path: Path):
    """homr-kotlin --dump-fingerings 的 U 行（未圈左手 0–4）。"""
    cands, matches, conflicts = [], [], 0
    by_note = defaultdict(list)
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("kind\t"):
            continue
        c = line.split("\t")
        if c[0] != "U":
            continue
        if c[1] == "candidate":
            cands.append({"finger": int(c[2]), "cx": float(c[3]), "cy": float(c[4]),
                          "confidence": float(c[5])})
        elif c[1] == "match":
            m = {"finger": int(c[2]), "cx": float(c[3]), "cy": float(c[4]),
                 "confidence": float(c[5]), "voice": c[6], "token": c[7], "note_id": c[8]}
            matches.append(m)
            by_note[m["note_id"]].append(m)
    out = {}
    for note_id, ms in by_note.items():
        if len(ms) > 1:
            conflicts += 1
        out[note_id] = ms[0]
    return cands, matches, out, conflicts


def align(truth, omr):
    """与 compare.py 相同：按 (小节, 音高) 多重集贪心，真值按 TSV 顺序取 OMR 同 key 的第一个。"""
    bucket = defaultdict(list)
    for n in omr:
        bucket[(n["measure"], n["midi"])].append(n)
    pairs = []
    for t in truth:
        b = bucket.get((t["measure"], t["midi"]))
        if b:
            pairs.append((t, b.pop(0)))
    return pairs


def parse_pima_dump(path: Path):
    """homr-kotlin --dump-fingerings 的 R 行（右手字母 p/i/m/a）。"""
    cands, matches = [], []
    by_note = defaultdict(list)
    for line in path.read_text(encoding="utf-8").splitlines():
        if not line or line.startswith("kind\t"):
            continue
        c = line.split("\t")
        if c[0] != "R":
            continue
        if c[1] == "candidate":
            cands.append({"letter": c[2], "cx": float(c[3]), "cy": float(c[4]),
                          "confidence": float(c[5])})
        elif c[1] == "match":
            m = {"letter": c[2], "cx": float(c[3]), "cy": float(c[4]),
                 "confidence": float(c[5]), "voice": c[6], "token": c[7], "note_id": c[8]}
            matches.append(m)
            by_note[m["note_id"]].append(m)
    return cands, matches, by_note


def pima_words_by_note_id(xml_path: Path):
    """真值 XML 里可见的右手字母 `<words>p/i/m/a</words>` → {truth note_id: letter}。

    第 33 批（GAPS 右手通道评估）：
    - GAPS P1 的右手字母是 `<direction><words>`（`<pluck>` 在 P2 TAB 或 OSMD 不渲染的
      位置，页面不可见），所以只把 `<words>` 单字母当可见真值；
    - OSMD 把单词排在 direction 所在拍的上方、归属该时刻的最高音（旋律音），所以按
      measure 内时间位置找同一时刻最高音的音符；
    - note_id 口径同 MusicXmlParser：按 part/mesure 内全部 `<note>`（含休止/倚音）顺序计数。
    限制：同一时刻多个可见方向的叠排、跨声部归属、direction 自带 `<offset>` 都未建模；
    GAPS 20 页实测都是每拍一个单字母、无 offset。
    """
    root = ET.parse(xml_path).getroot()
    part = root.find("part")
    if part is None:
        return {}
    out = {}
    steps = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
    for mi, measure in enumerate(part.findall("measure")):
        seqs = {}
        seq = 0
        for child in measure:
            if child.tag == "note":
                seq += 1
                seqs[id(child)] = f"n1-{mi}-{seq}"
        starts = {}
        pitches = {}
        words = []
        pos = 0
        last = 0
        for child in measure:
            if child.tag == "note":
                dur = child.find("duration")
                if child.find("chord") is not None:
                    s = last
                else:
                    s = pos
                    last = s
                    if dur is not None:
                        pos += int(dur.text)
                starts[id(child)] = s
                p = child.find("pitch")
                if p is not None:
                    pitches[id(child)] = 12 * (int(p.findtext("octave")) + 1) + \
                        steps[p.findtext("step")] + int(p.findtext("alter") or 0)
            elif child.tag == "backup":
                pos -= int(child.find("duration").text)
            elif child.tag == "forward":
                pos += int(child.find("duration").text)
            elif child.tag == "direction":
                w = child.find(".//words")
                if w is not None and (w.text or "").strip() in ("p", "i", "m", "a"):
                    words.append((pos, w.text.strip()))
        if not words:
            continue
        for wpos, letter in words:
            cands = [(pitches[el_id], nid) for el_id, nid in seqs.items()
                     if starts.get(el_id) == wpos and el_id in pitches]
            if not cands:
                continue
            _, nid = max(cands)
            out.setdefault(nid, letter)
    return out


def evaluate_pima(page_id, truth, omr, pima_by_truth, dump_r):
    """R 通道评估：与 U 相同按 (小节, 音高) 对齐，再看真值可见字母是否挂上且值相等。"""
    cands, matches, by_note = dump_r
    pairs = align(truth, omr)
    matched_omr = {id(o): t for t, o in pairs}
    expected = {}
    for t, o in pairs:
        letter = pima_by_truth.get(t["note_id"])
        if letter is not None:
            expected[o["note_id"]] = letter
    attached = correct = wrong = 0
    wrong_pairs = Counter()
    for nid, letter in expected.items():
        ms = by_note.get(nid)
        if not ms:
            continue
        attached += 1
        if any(m["letter"] == letter for m in ms):
            correct += 1
        else:
            wrong += 1
            wrong_pairs[f"{letter}->{ms[0]['letter']}"] += 1
    omr_ids = {o["note_id"] for o in omr}
    ok = bad = spurious = other = unknown_id = 0
    for m in matches:
        nid = m["note_id"]
        if nid not in omr_ids:
            unknown_id += 1
            continue
        o = next((x for x in omr if x["note_id"] == nid), None)
        if o is None or id(o) not in matched_omr:
            other += 1
            continue
        t = matched_omr[id(o)]
        want = pima_by_truth.get(t["note_id"])
        if want is None:
            spurious += 1
        elif m["letter"] == want:
            ok += 1
        else:
            bad += 1
    return {
        "page": page_id,
        "truth_letters": sum(1 for t in truth if t["note_id"] in pima_by_truth),
        "truth_aligned": len(expected),
        "r_candidates": len(cands),
        "r_matches": len(matches),
        "r_attached": attached,
        "r_correct": correct,
        "r_wrong": wrong,
        "r_wrong_pairs": {k: v for k, v in sorted(wrong_pairs.items())},
        "r_judged_ok": ok,
        "r_judged_bad": bad,
        "r_spurious": spurious,
        "r_match_on_unaligned": other,
        "r_match_unknown_id": unknown_id,
    }


def raw_zero_count(xml_path: Path) -> int:
    return len(re.findall(r"<fingering>\s*0\s*</fingering>", xml_path.read_text(encoding="utf-8")))


def read_xml_fingers(xml_path: Path):
    """真值 XML 每个 note 的原始指法（含 0 空弦）。note_id 口径与 MusicXmlParser 一致：
    小节下标从 0 开始；seq 按文档中全部 <note>（含休止/倚音）顺序计数；按 part 编号 n{part+1}。"""
    text = xml_path.read_text(encoding="utf-8")
    out = {}
    for pi, part in enumerate(re.finditer(r"<part(?=[\s>/])[^>]*>(.*?)</part>", text, re.S)):
        for mi, m in enumerate(re.finditer(r"<measure[^>]*>(.*?)</measure>", part.group(1), re.S)):
            seq = 0
            for mm in re.finditer(r"<note[^>]*>(.*?)</note>", m.group(1), re.S):
                body = mm.group(0)
                seq += 1
                if "<rest" in body:
                    continue
                f = re.search(r"<fingering[^>]*>\s*(\d+)\s*</fingering>", body)
                out[f"n{pi + 1}-{mi}-{seq}"] = f.group(1) if f else ""
    return out


def evaluate_page(page_id, truth, omr, dump_rows, zeros, raw_fingers):
    cands, matches, by_note, conflicts = dump_rows
    pairs = align(truth, omr)
    matched_truth = {id(t): o for t, o in pairs}
    matched_omr = {id(o): t for t, o in pairs}
    omr_note_ids = {o["note_id"] for o in omr}

    # 已对齐音符上每个真值音的指法
    truth_fingers = [t for t in truth if t["left_finger"] in (1, 2, 3, 4)]
    matched_fingered = [t for t in truth_fingers if id(t) in matched_truth]

    correct = 0
    attached = 0
    wrong = Counter()
    for t in matched_fingered:
        o = matched_truth[id(t)]
        m = by_note.get(o["note_id"])
        if m is None:
            continue
        attached += 1
        if m["finger"] == t["left_finger"]:
            correct += 1
        else:
            wrong[(t["left_finger"], m["finger"])] += 1

    # U match 落到哪些音上：真值有 1–4 指法（对齐后）：对/错；真值是空弦 0（原始 XML）：对/错；
    # 真值音没有任何指法：误挂；不在对齐结果里的音（OMR 多出的音或无法对齐）：不可判
    judged_ok = judged_bad = zero_ok = zero_bad = spurious = other = unmatched_id = 0
    spurious_by_finger = Counter()
    for m in matches:
        nid = m["note_id"]
        if nid not in omr_note_ids:
            unmatched_id += 1
            continue
        o = next((x for x in omr if x["note_id"] == nid), None)
        if o is None or id(o) not in matched_omr:
            other += 1
            continue
        t = matched_omr[id(o)]
        if t["left_finger"] in (1, 2, 3, 4):
            if m["finger"] == t["left_finger"]:
                judged_ok += 1
            else:
                judged_bad += 1
        elif raw_fingers.get(t["note_id"]) == "0":
            # 真值是空弦 0：契约 left_finger 不存 0，但原始 XML 有标记，可判候选 0 的对错
            if m["finger"] == 0:
                zero_ok += 1
            else:
                zero_bad += 1
        else:
            # 真值这个音没有任何指法：误挂
            spurious += 1
            spurious_by_finger[m["finger"]] += 1

    row = {
        "page": page_id,
        "truth_notes": len(truth),
        "omr_notes": len(omr),
        "aligned_pairs": len(pairs),
        "truth_fingered_1_4": len(truth_fingers),
        "truth_fingered_matched_note": len(matched_fingered),
        "u_candidates": len(cands),
        "u_candidate_by_finger": dict(sorted(Counter(c["finger"] for c in cands).items())),
        "u_matches": len(matches),
        "u_matches_by_finger": dict(sorted(Counter(m["finger"] for m in matches).items())),
        "note_conflicts": conflicts,
        "attached": attached,
        "correct": correct,
        "wrong_pairs": {f"{a}->{b}": n for (a, b), n in sorted(wrong.items())},
        "judged_ok": judged_ok,
        "judged_bad": judged_bad,
        "zero_match_ok": zero_ok,
        "zero_match_bad": zero_bad,
        "spurious": spurious,
        "spurious_by_finger": dict(sorted(spurious_by_finger.items())),
        "match_on_unaligned_note": other,
        "match_on_unknown_note_id": unmatched_id,
        "truth_zero_marks": zeros,
        "u_candidates_zero": sum(1 for c in cands if c["finger"] == 0),
        "u_matches_zero": sum(1 for m in matches if m["finger"] == 0),
    }
    return row


def ratio(n, d):
    return f"{n / d:.3f}" if d else "—"


def pct(n, d):
    return f"{100.0 * n / d:.1f}%" if d else "—"


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--corpus", type=Path, default=Path("/tmp/omr-gaps-real"),
                    help="gaps_real.py 的输出目录（corpus/normalized/...）")
    ap.add_argument("--work", type=Path, default=Path("/tmp/omr-gaps-fing"))
    ap.add_argument("--bin", type=Path, default=None,
                    help="omr-corpus 可执行文件，默认 tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus")
    ap.add_argument("--skip-run", action="store_true", help="复用 work 里已有的 truth/dump，不重跑识别")
    ap.add_argument("--pages", default="", help="只跑这些页（逗号分隔，如 g01,g02）")
    args = ap.parse_args()

    root = Path(__file__).resolve().parents[2]
    binary = args.bin or root / "tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus"
    if not binary.is_file():
        raise SystemExit(f"找不到 {binary}；先运行 ./gradlew :tools:omr-corpus:installDist")
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    from gaps_real import java_env, run

    env = java_env(root)
    corpus = args.corpus
    norm_dir, corpus_dir = corpus / "normalized", corpus / "corpus"
    # g01_teaser.png 等预览图不是评测页（第 39 批：旧 glob 把预览页也当成页面，
    # 找不到 normalized/g01_teaser.xml 直接失败）；只收 gNN。
    pages = sorted(p.stem for p in corpus_dir.glob("g*.png") if re.fullmatch(r"g\d{2}", p.stem))
    if args.pages:
        wanted = {p.strip() for p in args.pages.split(",") if p.strip()}
        pages = [p for p in pages if p in wanted]
    if not pages:
        raise SystemExit(f"{corpus_dir} 里没有 g*.png；先跑 gaps_real.py")

    truth_dir, omr_dir, dump_dir, notes_dir = (
        args.work / "truth", args.work / "omr", args.work / "dump", args.work / "omr-notes")
    for d in (truth_dir, omr_dir, dump_dir, notes_dir):
        d.mkdir(parents=True, exist_ok=True)

    rows = []
    for page_id in pages:
        truth_file = truth_dir / f"{page_id}.tsv"
        musicxml = omr_dir / f"{page_id}.musicxml"
        dump_file = dump_dir / f"{page_id}.tsv"
        notes_file = notes_dir / f"{page_id}.tsv"
        if not args.skip_run or not truth_file.is_file():
            run([binary, "truth", "--score", norm_dir / f"{page_id}.xml", "--out", truth_file], env=env)
        if not args.skip_run or not musicxml.is_file() or not dump_file.is_file():
            run([
                binary, "homr-kotlin", "--page", corpus_dir / f"{page_id}.png",
                "--out", musicxml, "--tsv", omr_dir / f"{page_id}.tsv",
                "--id", page_id, "--dump-fingerings", dump_file, "--guitar-8vb",
            ], env=env)
        if not args.skip_run or not notes_file.is_file():
            run([binary, "truth", "--score", musicxml, "--out", notes_file], env=env)

        truth = parse_truth(truth_file)
        omr = parse_truth(notes_file)
        dump = parse_dump(dump_file)
        zeros = raw_zero_count(norm_dir / f"{page_id}.xml")
        raw_fingers = read_xml_fingers(norm_dir / f"{page_id}.xml")
        row = evaluate_page(page_id, truth, omr, dump, zeros, raw_fingers)
        # 第 33 批：右手 p/i/m/a 通道（GAPS 可见的 <words> 单字母；L/S 在本语料没有真值）
        pima_truth = pima_words_by_note_id(norm_dir / f"{page_id}.xml")
        row.update(
            evaluate_pima(page_id, truth, omr, pima_truth, parse_pima_dump(dump_file)),
        )
        rows.append(row)
        print(
            f"{page_id} 真值指法 {row['truth_fingered_1_4']:>3} 候选 {row['u_candidates']:>3} "
            f"挂接 {row['attached']:>3} 挂对 {row['correct']:>3} 误挂 {row['spurious']:>3}",
            flush=True,
        )

    def total(key):
        return sum(r[key] for r in rows)

    def total_dict(key):
        c = Counter()
        for r in rows:
            c.update(r[key])
        return dict(sorted(c.items()))

    wrong = Counter()
    for r in rows:
        for k, n in r["wrong_pairs"].items():
            a, b = k.split("->")
            wrong[(int(a), int(b))] += n
    summary = {
        "pages": len(rows),
        "truth_notes": total("truth_notes"),
        "omr_notes": total("omr_notes"),
        "aligned_pairs": total("aligned_pairs"),
        "truth_fingered_1_4": total("truth_fingered_1_4"),
        "truth_fingered_matched_note": total("truth_fingered_matched_note"),
        "u_candidates": total("u_candidates"),
        "u_candidate_by_finger": total_dict("u_candidate_by_finger"),
        "u_matches": total("u_matches"),
        "u_matches_by_finger": total_dict("u_matches_by_finger"),
        "attached": total("attached"),
        "correct": total("correct"),
        "wrong_pairs": {f"{a}->{b}": n for (a, b), n in sorted(wrong.items())},
        "judged_ok": total("judged_ok"),
        "judged_bad": total("judged_bad"),
        "zero_match_ok": total("zero_match_ok"),
        "zero_match_bad": total("zero_match_bad"),
        "spurious": total("spurious"),
        "spurious_by_finger": total_dict("spurious_by_finger"),
        "match_on_unaligned_note": total("match_on_unaligned_note"),
        "match_on_unknown_note_id": total("match_on_unknown_note_id"),
        "truth_zero_marks": total("truth_zero_marks"),
        "u_candidates_zero": total("u_candidates_zero"),
        "u_matches_zero": total("u_matches_zero"),
        "note_conflicts": total("note_conflicts"),
        # 第 33 批：右手 p/i/m/a 通道
        "pima_truth_letters": total("truth_letters"),
        "pima_truth_aligned": total("truth_aligned"),
        "r_candidates": total("r_candidates"),
        "r_matches": total("r_matches"),
        "r_attached": total("r_attached"),
        "r_correct": total("r_correct"),
        "r_wrong": total("r_wrong"),
        "r_judged_ok": total("r_judged_ok"),
        "r_judged_bad": total("r_judged_bad"),
        "r_spurious": total("r_spurious"),
        "r_match_on_unaligned": total("r_match_on_unaligned"),
        "r_match_unknown_id": total("r_match_unknown_id"),
    }
    r_wrong = Counter()
    for r in rows:
        for k, n in r["r_wrong_pairs"].items():
            a, b = k.split("->")
            r_wrong[(a, b)] += n
    summary["r_wrong_pairs"] = {f"{a}->{b}": n for (a, b), n in sorted(r_wrong.items())}

    lines = []
    lines.append("# GAPS 20 页印刷左手指法（未圈 0–4）通道评估\n")
    lines.append(f"页数 {summary['pages']}；真值印出音符 {summary['truth_notes']}、OMR {summary['omr_notes']}，"
                 f"按 (小节, 音高) 对齐 {summary['aligned_pairs']} 对。\n")
    lines.append("| 页 | 真值指法 1–4 | 真值音被对齐 | U candidate | U match | 挂接 | 挂对 | 误挂 | 0 真值/候选/挂接 |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|---:|---|")
    for r in rows:
        lines.append(f"| {r['page']} | {r['truth_fingered_1_4']} | {r['truth_fingered_matched_note']} | "
                     f"{r['u_candidates']} | {r['u_matches']} | {r['attached']} | {r['correct']} | "
                     f"{r['spurious']} | {r['truth_zero_marks']}/{r['u_candidates_zero']}/{r['u_matches_zero']} |")
    lines.append(f"| **合计** | **{summary['truth_fingered_1_4']}** | "
                 f"**{summary['truth_fingered_matched_note']}** | **{summary['u_candidates']}** | "
                 f"**{summary['u_matches']}** | **{summary['attached']}** | **{summary['correct']}** | "
                 f"**{summary['spurious']}** | **{summary['truth_zero_marks']}/"
                 f"{summary['u_candidates_zero']}/{summary['u_matches_zero']}** |")
    lines.append("")
    lines.append("## 关键比率\n")
    lines.append(f"- 条件召回（音符对齐且真值有 1–4 指法，U 挂上且值对）："
                 f"{summary['correct']}/{summary['truth_fingered_matched_note']} = "
                 f"{pct(summary['correct'], summary['truth_fingered_matched_note'])}")
    lines.append(f"- 总体召回（全部真值 1–4 指法）：{summary['correct']}/{summary['truth_fingered_1_4']} = "
                 f"{pct(summary['correct'], summary['truth_fingered_1_4'])}")
    precise_num = summary['judged_ok'] + summary['zero_match_ok']
    precise_den = (summary['judged_ok'] + summary['judged_bad'] + summary['zero_match_ok'] +
                   summary['zero_match_bad'] + summary['spurious'])
    lines.append(f"- 附加精度（按 U match 计，1–4 与空弦 0 都算值对）："
                 f"{precise_num}/{precise_den} = {pct(precise_num, precise_den)}"
                 f"（1–4 音上值对 {summary['judged_ok']}、值错 {summary['judged_bad']}；"
                 f"空弦 0 音上 {summary['zero_match_ok']} 对 / {summary['zero_match_bad']} 错；"
                 f"真值无任何指法的音上误挂 {summary['spurious']}）")
    lines.append(f"- 1–4 真值音上的附加精度：{summary['judged_ok']}/"
                 f"{summary['judged_ok'] + summary['judged_bad']} = "
                 f"{pct(summary['judged_ok'], summary['judged_ok'] + summary['judged_bad'])}")
    lines.append(f"- 挂接率（真值有指法的音中至少一条 U match）：{summary['attached']}/"
                 f"{summary['truth_fingered_matched_note']} = "
                 f"{pct(summary['attached'], summary['truth_fingered_matched_note'])}")
    lines.append(f"- 候选数：U candidate {summary['u_candidates']}（按值 {summary['u_candidate_by_finger']}）；"
                 f"U match {summary['u_matches']}（按值 {summary['u_matches_by_finger']}）；"
                 f"同一音多条挂接的冲突音 {summary['note_conflicts']} 个"
                 f"（条件召回/挂对的「挂上」按该音首条 match 判；附加精度按每条 match 判）")
    lines.append(f"- 误挂明细（真值该音没有任何指法）{summary['spurious']} 个，按候选取值 "
                 f"{summary['spurious_by_finger']}；"
                 f"其余 U match：落在未对齐 OMR 音 {summary['match_on_unaligned_note']} 个、"
                 f"note_id 在 OMR 里找不到 {summary['match_on_unknown_note_id']} 个")
    lines.append(f"- 值错明细（真值→识别）：{summary['wrong_pairs']}")
    lines.append(f"- 空弦 0：真值印出 {summary['truth_zero_marks']} 个；U 检出候选 "
                 f"{summary['u_candidates_zero']} 个、挂接 {summary['u_matches_zero']} 个；"
                 f"挂到真值空弦音上值=0 {summary['zero_match_ok']} 个、值≠0 {summary['zero_match_bad']} 个"
                 f"（契约 left_finger 只存 1–4，0 仍只作提示不写入）")
    lines.append("")
    lines.append("## 右手 p/i/m/a 通道（第 33 批）\n")
    lines.append("真值取真值 XML 里 OSMD 实际渲染的 `<words>p/i/m/a</words>`（`<pluck>` 页面不渲染、不计），"
                 "按 direction 的拍位归属该时刻最高音（旋律音）。GAPS 的 `<string>` 只在 P2 TAB 声部、"
                 "左手指法渲染成未圈数字，所以 L/S 通道在本语料没有真值，不在此评估。\n")
    lines.append("| 页 | 真值字母 | 真值音对齐 | R candidate | R match | 挂接 | 挂对 | 误挂 |")
    lines.append("|---|---:|---:|---:|---:|---:|---:|---:|")
    for r in rows:
        if r["truth_letters"] or r["r_candidates"] or r["r_matches"]:
            lines.append(f"| {r['page']} | {r['truth_letters']} | {r['truth_aligned']} | "
                         f"{r['r_candidates']} | {r['r_matches']} | {r['r_attached']} | "
                         f"{r['r_correct']} | {r['r_spurious']} |")
    lines.append(f"| **合计** | **{summary['pima_truth_letters']}** | **{summary['pima_truth_aligned']}** | "
                 f"**{summary['r_candidates']}** | **{summary['r_matches']}** | **{summary['r_attached']}** | "
                 f"**{summary['r_correct']}** | **{summary['r_spurious']}** |")
    lines.append("")
    lines.append(f"- 条件召回（真值字母且音符对齐，R 挂上且字母对）：{summary['r_correct']}/"
                 f"{summary['pima_truth_aligned']} = "
                 f"{pct(summary['r_correct'], summary['pima_truth_aligned'])}")
    lines.append(f"- 总体召回（全部可见真值字母）：{summary['r_correct']}/{summary['pima_truth_letters']} = "
                 f"{pct(summary['r_correct'], summary['pima_truth_letters'])}")
    lines.append(f"- 附加精度（按 R match 计）：{summary['r_judged_ok']}/"
                 f"{summary['r_judged_ok'] + summary['r_judged_bad'] + summary['r_spurious']} = "
                 f"{pct(summary['r_judged_ok'], summary['r_judged_ok'] + summary['r_judged_bad'] + summary['r_spurious'])}"
                 f"（真值有字母的音上值对 {summary['r_judged_ok']}、值错 {summary['r_judged_bad']}；"
                 f"真值无字母的音上误挂 {summary['r_spurious']}；"
                 f"落在未对齐 OMR 音 {summary['r_match_on_unaligned']}、note_id 找不到 "
                 f"{summary['r_match_unknown_id']}）")
    lines.append(f"- 值错明细（真值→识别）：{summary['r_wrong_pairs']}")
    lines.append("")

    report = args.work / "report"
    report.mkdir(parents=True, exist_ok=True)
    (report / "report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
    (report / "report.json").write_text(
        json.dumps({"summary": summary, "rows": rows}, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"\n报告：{report / 'report.md'}")
    print(
        f"合计：真值 1–4 指法 {summary['truth_fingered_1_4']}，候选 {summary['u_candidates']}，"
        f"挂接 {summary['attached']}，挂对 {summary['correct']}，"
        f"条件召回 {pct(summary['correct'], summary['truth_fingered_matched_note'])}，"
        f"总体召回 {pct(summary['correct'], summary['truth_fingered_1_4'])}"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
