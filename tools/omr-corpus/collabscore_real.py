#!/usr/bin/env python3
"""T-0008 真实老扫描补充集：CollabScore 1900 年代法国初版扫描 + 人工校订 MusicXML。

数据源：https://github.com/collabscore/dataset（固定提交见 COMMIT）
- 页面图来自 Gallica/BnF IIIF，是该作品 1900 年前后的初版扫描（公版原书）；
- `ground_truth/<score>.musicxml` 是项目对照原书人工校订的参考谱；
- `iiif/<score>_annot.json` 的 `page` 注释把每一页对应到参考谱的小节和原图 URL。

这里只取每首的 **p1**（从第 1 小节开始），这样真值小节号与 OMR 的页内小节号都从 1 起；
从第 1 页取也就不会遇到起始属性（调号/拍号/谱号）在被裁掉的小节里的问题。
只保留页面注释列出的那些小节，另存为页级 MusicXML 真值。

**许可证**：CollabScore 数据集是 CC BY-NC-SA 4.0，仅用于内部准确率评测；
本脚本不把页面图或真值写进仓库，需要显式传 `--accept-noncommercial` 才运行。
结果表只含统计数字与来源 URL。

用法：
  ~/.cache/homr-venv/bin/python tools/omr-corpus/collabscore_real.py \
      --out /tmp/omr-public-real --append --accept-noncommercial

推荐先跑 `public_real.py`（7 页 CC0），再用本脚本 `--append` 追加 3 页并重算合并报告。
"""
import argparse
import json
import os
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image


DATASET = "collabscore/dataset"
# 钉住数据集提交：以后上游改页或改真值不会让本次数字悄悄变化。
COMMIT = "f6f2330be765ddffcbe15941d8ce0c10eeb6e327"
RAW = f"https://raw.githubusercontent.com/{DATASET}/{COMMIT}"
PAGES = [
    ("C006_0", "p1"),  # Saint-Saëns, Dans les coins bleus（1900 年代 Durand 版）
    ("C010_0", "p1"),  # Saint-Saëns, God save the King（Durand 1914）
    ("C141_0", "p1"),  # Saint-Saëns, Guitare
]


def run(cmd, *, env=None):
    print("+", " ".join(str(c) for c in cmd), flush=True)
    subprocess.run([str(c) for c in cmd], check=True, env=env)


def validate_image(path: Path):
    with Image.open(path) as image:
        image.verify()


def validate_json(path: Path):
    json.loads(path.read_text(encoding="utf-8"))


def validate_xml(path: Path):
    ET.parse(path)


def download(url, target: Path, *, validate=None, max_time=180, attempts=5):
    if target.is_file() and target.stat().st_size > 0:
        if validate is None:
            return
        try:
            validate(target)
            return
        except Exception:
            target.unlink()
    target.parent.mkdir(parents=True, exist_ok=True)
    part = target.with_suffix(target.suffix + ".part")
    for attempt in range(1, attempts + 1):
        part.unlink(missing_ok=True)
        run(["curl", "-sSL", "--retry", "2", "--max-time", str(max_time), "-o", part, url])
        if part.is_file() and part.stat().st_size > 0:
            if validate is None:
                os.replace(part, target)
                return
            try:
                validate(part)
            except Exception as error:
                print(f"下载内容校验失败（第 {attempt}/{attempts} 次）：{url}：{error}", flush=True)
            else:
                os.replace(part, target)
                return
        else:
            print(f"下载失败（第 {attempt}/{attempts} 次）：{url}", flush=True)
        if attempt < attempts:
            # BnF 的 IIIF 偶尔返回 502 JSON；稍等再试。
            time.sleep(5 * attempt)
    part.unlink(missing_ok=True)
    raise SystemExit(f"下载失败：{url}")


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


def page_annotation(annotations: list, page_id: str) -> dict:
    for item in annotations:
        if item.get("annotation_concept") == "page" and item.get("id") == page_id:
            return item
    raise SystemExit(f"找不到页面注释 {page_id}")


def page_measures(annotation: dict) -> list[str]:
    values = annotation["target"]["resource"]["selector"]["value"]
    numbers = []
    for value in values:
        if not (isinstance(value, str) and value.startswith("m") and value[1:].isdigit()):
            raise SystemExit(f"页面注释里出现非小节 id：{value!r}")
        numbers.append(str(int(value[1:])))
    expected = [str(i) for i in range(1, len(numbers) + 1)]
    if numbers != expected:
        # 本脚本只处理从第 1 小节起、连续编号的 p1；不连续说明页面裁剪假设不成立。
        raise SystemExit(f"页面小节号不是从 1 连续开始：{numbers}")
    return numbers


def extract_measures(source: Path, target: Path, numbers: set[str]):
    tree = ET.parse(source)
    root = tree.getroot()
    parts = root.findall("part")
    if not parts:
        raise SystemExit(f"{source} 没有 part")
    for part in parts:
        measures = part.findall("measure")
        kept = [m for m in measures if m.get("number") in numbers]
        if len(kept) != len(numbers):
            missing = sorted(numbers - {m.get("number") for m in kept})
            raise SystemExit(f"{source} 缺少小节 {missing}")
        for measure in measures:
            if measure not in kept:
                part.remove(measure)
    # 去掉指向被裁掉位置的分页/分系统提示，避免真值里出现悬空的版面信息。
    for measure in root.iter("measure"):
        for pr in list(measure.findall("print")):
            if pr.get("new-page") or pr.get("new-system"):
                measure.remove(pr)
    ET.indent(tree, space="  ")
    target.parent.mkdir(parents=True, exist_ok=True)
    tree.write(target, encoding="UTF-8", xml_declaration=True)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=Path("/tmp/omr-collabscore-real"))
    parser.add_argument("--bin", type=Path, default=None,
                        help="omr-corpus 可执行文件；默认 tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus")
    parser.add_argument("--force", action="store_true", help="已有识别结果也重跑")
    parser.add_argument("--append", action="store_true",
                        help="把本子集追加到 --out/corpus/manifest.tsv（先跑 public_real.py）")
    parser.add_argument("--accept-noncommercial", action="store_true",
                        help="确认仅用于非商业内部评测（CollabScore 为 CC BY-NC-SA 4.0）")
    args = parser.parse_args()
    if not args.accept_noncommercial:
        raise SystemExit("CollabScore 数据集是 CC BY-NC-SA 4.0；确认仅内部非商业评测后加 --accept-noncommercial")

    root = Path(__file__).resolve().parents[2]
    binary = args.bin or root / "tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus"
    if not binary.is_file():
        raise SystemExit(f"找不到 {binary}；先运行 ./gradlew :tools:omr-corpus:installDist")
    env = java_env(root)
    out = args.out
    corpus = out / "corpus"
    truth_dir = out / "truth"
    omr_dir = out / "omr"
    for directory in (corpus, truth_dir, omr_dir, out / "images", out / "annotations", out / "ground_truth"):
        directory.mkdir(parents=True, exist_ok=True)

    rows = []
    manifest = corpus / "manifest.tsv"
    if args.append and manifest.is_file():
        rows = [line for line in manifest.read_text(encoding="utf-8").splitlines()[1:] if line]
    # 同一页重复运行时替换旧行，不积累重复项。
    done_ids = {f"{score}-{page}" for score, page in PAGES}
    rows = [row for row in rows if row.split("\t")[0] not in done_ids]

    for score, page in PAGES:
        page_id = f"{score}-{page}"
        annot_path = out / "annotations" / f"{score}.json"
        score_path = out / "ground_truth" / f"{score}.musicxml"
        download(f"{RAW}/iiif/{score}_annot.json", annot_path, validate=validate_json)
        download(f"{RAW}/ground_truth/{score}.musicxml", score_path, validate=validate_xml)
        annotation = page_annotation(json.loads(annot_path.read_text(encoding="utf-8")), page)
        numbers = page_measures(annotation)
        image_url = annotation["body"]["resource"]["source"]

        page_musicxml = corpus / f"{page_id}.musicxml"
        extract_measures(score_path, page_musicxml, set(numbers))
        image_path = out / "images" / f"{page_id}.jpg"
        download(image_url, image_path, validate=validate_image)
        with Image.open(image_path) as image:
            size = f"{image.width}x{image.height}"

        truth = truth_dir / f"{page_id}.tsv"
        if args.force or not truth.is_file():
            run([binary, "truth", "--score", page_musicxml, "--out", truth], env=env)
        omr = omr_dir / f"{page_id}.tsv"
        if args.force or not omr.is_file():
            run([
                binary, "homr-kotlin", "--page", image_path,
                "--out", omr_dir / f"{page_id}.musicxml",
                "--id", page_id, "--tsv", omr,
            ], env=env)
        rows.append(f"{page_id}\treal\tcollabscore-cc-by-nc-sa\t{image_path}\t{size}")

    manifest.write_text("\n".join(["page_id\tset\tsource\tpage\tsize", *rows]) + "\n", encoding="utf-8")
    report = out / "report"
    run([
        sys.executable, root / "tools/omr-corpus/compare.py",
        "--corpus", corpus, "--truth", truth_dir, "--omr", omr_dir, "--out", report,
    ])
    print(f"\n报告：{report / 'report.md'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
