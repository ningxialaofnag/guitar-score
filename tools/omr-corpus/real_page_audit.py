#!/usr/bin/env python3
"""真实老扫描评测（T-0008 第 21 批语料）的页边界真值审计与更正。

背景（第 38 批，见 docs/handoff/omr-public-real.md §8）：

10 页真实老扫描里低分的 3 页（都是 CC0 / liebharc/sheet-music-photos）不是识别
把音高听错，而是上游 `page.musicxml` 的分页与扫描页的印刷小节对不上：

- Mister Gallagher p1：真值把重复记号前的一个 2/4 小节（四分音符和弦 + 八分休止 +
  八分音符）拆成「1.5 拍」和「0.5 拍」两个 `<measure>`；印刷页只有一个小节，
  OMR 也读成一个小节。合并第 4、5 小节（1-based）即可。
- Mister Gallagher p2：真值有 18 小节，但这一页只印了 17 小节；多出的最后一小节
  （16 个音符、2 拍）实际印在下一页 p3 的最前面。
- Mister Gallagher p3：真值只有 16 小节，缺的正是 p3 第一个印刷小节——就是 p2
  多出的那一小节。

本脚本只做这两类结构修正，不改任何音符的音高、时值、指法或小节内的相对位置：

1. p1 的第 4、5 小节在所有 part 里依次拼接（原第 5 小节没有任何 `<attributes>`，
   拼接后正好补成 2/4 拍）。
2. p2 的最后一小节（各 part）移到 p3 的第一小节之前；p3 原第一小节的
   `<attributes>`（divisions/key/time/clef）跟着放到新第一小节，原第一小节保留其余内容。
   p2/p3 的 divisions、key、time、clef 已核对一致（10080、fifths=1、2/4、G2+F4），
   因此移动不会改变任何时值或音高口径。

用法（需要已构建 omr-corpus 可执行文件；JDK 由 _ci/jdk-home.sh 查找）：

  ~/.cache/homr-venv/bin/python tools/omr-corpus/real_page_audit.py \
      --out /tmp/omr-public-real --omr /tmp/omr-public-real/omr-b37

输出：
  <out>/audited/*.musicxml      审计后的 3 份 MusicXML
  <out>/truth-audited/*.tsv     3 份审计真值 + 其余 7 页原样复制
  <out>/report-audited/         compare.py 报告（若给出 --omr，默认 <out>/omr）
原始 <out>/truth/ 与 <out>/report/ 保持不变，方便同口径对照。
"""
import argparse
import os
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

GALLAGHER = "own-mister-gallagher-and-mister-shean"
PAGES = [f"{GALLAGHER}-p1", f"{GALLAGHER}-p2", f"{GALLAGHER}-p3"]


def java_env(root: Path):
    env = os.environ.copy()
    if env.get("JAVA_HOME"):
        return env
    jdk_home = subprocess.run(
        ["bash", str(root / "_ci" / "jdk-home.sh")],
        capture_output=True, text=True, check=False,
    ).stdout.strip()
    if not jdk_home:
        raise SystemExit("找不到 JDK；请设置 JAVA_HOME（或让 _ci/jdk-home.sh 能找到 JDK 17+）")
    env["JAVA_HOME"] = jdk_home
    env["PATH"] = f"{jdk_home}/bin{os.pathsep}{env.get('PATH', '')}"
    return env


def load(path: Path) -> ET.Element:
    return ET.parse(path).getroot()


def save(root: ET.Element, path: Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    ET.ElementTree(root).write(path, encoding="utf-8", xml_declaration=True)


def measures(part: ET.Element) -> list[ET.Element]:
    return part.findall("measure")


def renumber(root: ET.Element) -> None:
    for part in root.findall("part"):
        for index, measure in enumerate(measures(part), start=1):
            measure.set("number", str(index))


def audit_p1(root: ET.Element) -> None:
    """Merge the 1.5-beat and 0.5-beat truth measures into the one printed bar."""
    for part in root.findall("part"):
        ms = measures(part)
        assert len(ms) == 23, f"p1 期望 23 个真值小节，实际 {len(ms)}"
        a, b = ms[3], ms[4]
        assert a.find("barline") is None and b.find("barline") is None
        assert b.find("attributes") is None, "p1 第 5 小节不应带 attributes"
        for child in list(b):
            if child.tag in ("note", "backup", "forward"):
                a.append(child)
        part.remove(b)
    renumber(root)


def audit_p2_p3(p2: ET.Element, p3: ET.Element) -> None:
    """Move p2's extra last measure to the front of p3 (same printed bar)."""
    parts2 = p2.findall("part")
    parts3 = p3.findall("part")
    assert len(parts2) == len(parts3) == 3
    for part in parts2:
        assert len(measures(part)) == 18, f"p2 期望 18 个真值小节，实际 {len(measures(part))}"
        last = measures(part)[-1]
        assert last.find("attributes") is None, "p2 最后一小节不应带 attributes"
    for part2, part3 in zip(parts2, parts3):
        ms2 = measures(part2)
        moved = ms2[-1]
        part2.remove(moved)
        ms3 = measures(part3)
        assert len(ms3) == 16, f"p3 期望 16 个真值小节，实际 {len(ms3)}"
        first = ms3[0]
        attrs = first.find("attributes")
        assert attrs is not None, "p3 第一小节应带 attributes"
        first.remove(attrs)
        moved.insert(0, attrs)
        part3.insert(list(part3).index(first), moved)
    renumber(p2)
    renumber(p3)


def audit(out: Path, audited_xml: Path) -> list[str]:
    p1 = load(out / PAGES[0] / "page.musicxml")
    p2 = load(out / PAGES[1] / "page.musicxml")
    p3 = load(out / PAGES[2] / "page.musicxml")
    audit_p1(p1)
    audit_p2_p3(p2, p3)
    audited_xml.mkdir(parents=True, exist_ok=True)
    save(p1, audited_xml / f"{PAGES[0]}.musicxml")
    save(p2, audited_xml / f"{PAGES[1]}.musicxml")
    save(p3, audited_xml / f"{PAGES[2]}.musicxml")
    return PAGES


def run(cmd: list[str], **kwargs) -> None:
    print("+", " ".join(str(c) for c in cmd), flush=True)
    subprocess.run([str(c) for c in cmd], check=True, **kwargs)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__,
                                     formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--out", type=Path, default=Path("/tmp/omr-public-real"))
    parser.add_argument("--omr", type=Path, default=None,
                        help="OMR TSV 目录（默认 <out>/omr）")
    parser.add_argument("--bin", type=Path, default=None,
                        help="omr-corpus 可执行文件；默认 tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus")
    parser.add_argument("--skip-report", action="store_true")
    args = parser.parse_args()

    root = Path(__file__).resolve().parents[2]
    binary = args.bin or root / "tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus"
    if not binary.is_file():
        raise SystemExit(f"找不到 {binary}；先运行 ./gradlew :tools:omr-corpus:installDist")
    out = args.out
    omr = args.omr or (out / "omr")
    audited_xml = out / "audited"
    fixed_pages = audit(out, audited_xml)

    truth_fixed = out / "truth-audited"
    if truth_fixed.exists():
        shutil.rmtree(truth_fixed)
    truth_fixed.mkdir(parents=True)
    env = java_env(root)
    for page in sorted((out / "truth").glob("*.tsv")):
        if page.stem in fixed_pages:
            run([binary, "truth", "--score", audited_xml / f"{page.stem}.musicxml",
                 "--out", truth_fixed / page.name], env=env)
        else:
            shutil.copyfile(page, truth_fixed / page.name)

    # 结构断言：修正后三页与印刷小节数一致（22/17/17），不会再靠对齐才吸收错位。
    def measure_count(path: Path) -> int:
        for line in path.read_text(encoding="utf-8").splitlines():
            if line.startswith("# score_id="):
                return int(line.split("measures=")[1].split()[0])
        raise AssertionError(f"{path} 缺少 measures= 头")
    counts = {page: measure_count(truth_fixed / f"{page}.tsv") for page in fixed_pages}
    assert counts[PAGES[0]] == 22, counts
    assert counts[PAGES[1]] == 17, counts
    assert counts[PAGES[2]] == 17, counts
    print(f"审计真值小节数：{counts}")

    if not args.skip_report:
        run([sys.executable, root / "tools/omr-corpus/compare.py",
             "--corpus", out / "corpus", "--truth", truth_fixed,
             "--omr", omr, "--out", out / "report-audited"])
        import json
        report = json.loads((out / "report-audited" / "report.json").read_text(encoding="utf-8"))
        total = report["all"]
        print(
            "审计后真实老扫描 10 页：真值 {truth_notes}、OMR {omr_notes}、命中 {tp}、"
            "F1 {f1:.4f}、对齐 F1 {aligned_f1:.4f}、小节 {measure_ok}/{measure_total}、"
            "命中时值 {duration_ok}/{duration_checked}".format(**total)
        )
    return 0


if __name__ == "__main__":
    sys.exit(main())
