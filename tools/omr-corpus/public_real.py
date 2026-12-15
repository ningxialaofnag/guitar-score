#!/usr/bin/env python3
"""T-0008 真实老扫描子集：liebharc/sheet-music-photos 里人工核验过的公版页。

数据源：https://github.com/liebharc/sheet-music-photos
- 扫描件为 1805–1929 年印刷品的公版/CC0 扫描；
- `page.musicxml` 是人工对照原页核验过的转写（不是 homr 自己生成的 reference）；
- 只取带 `page.musicxml` 的 7 页，按 200 dpi 光栅化，与页面一起保存来源与许可信息。

用法（需要 homr venv 的 Python，因为要 pypdfium2）：
  ~/.cache/homr-venv/bin/python tools/omr-corpus/public_real.py \
      --out /tmp/omr-public-real

流程：下载 7 页 → 校验 meta 里的 page.pdf sha256 → 200 dpi 渲染 →
omr-corpus truth → omr-corpus homr-kotlin → compare.py。
识别结果用 core 的标准 homr 语义（不开启吉他省写 8vb），因为这些是声乐/钢琴页，
不是吉他谱；吉他 App 的 8vb 规则由 App 入口显式开启。
"""
import argparse
import hashlib
import json
import os
import subprocess
import sys
from pathlib import Path

import pypdfium2 as pdfium


DATASET = "liebharc/sheet-music-photos"
# 钉住本次评测的数据集提交，避免上游新增/纠正页让历史数字不可复现。
COMMIT = "e03314bddbdb7ce7714ee529b8543e94e9f16b73"
RAW = f"https://raw.githubusercontent.com/{DATASET}/{COMMIT}/scans"
VERIFIED_PAGES = [
    "own-mister-gallagher-and-mister-shean-p1",
    "own-mister-gallagher-and-mister-shean-p2",
    "own-mister-gallagher-and-mister-shean-p3",
    "own-taint-so-honey-taint-so-p1",
    "own-taint-so-honey-taint-so-p2",
    "own-taint-so-honey-taint-so-p3",
    "own-taint-so-honey-taint-so-p4",
]
PAGE_DPI = 200


def run(cmd, *, env=None, cwd=None):
    print("+", " ".join(str(c) for c in cmd), flush=True)
    subprocess.run([str(c) for c in cmd], check=True, env=env, cwd=cwd)


def download(url, target: Path):
    if target.is_file() and target.stat().st_size > 0:
        return
    target.parent.mkdir(parents=True, exist_ok=True)
    run(["curl", "-sSL", "--retry", "2", "--max-time", "180", "-o", target, url])


def render_pdf(pdf: Path, png: Path):
    if png.is_file() and png.stat().st_size > 0:
        return
    doc = pdfium.PdfDocument(str(pdf))
    try:
        if len(doc) == 0:
            raise RuntimeError(f"{pdf} has no pages")
        image = doc[0].render(scale=PAGE_DPI / 72, grayscale=True).to_pil()
        image.save(png)
    finally:
        doc.close()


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


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=Path("/tmp/omr-public-real"))
    parser.add_argument("--bin", type=Path, default=None,
                        help="omr-corpus 可执行文件；默认 tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus")
    parser.add_argument("--force", action="store_true", help="已有识别结果也重跑")
    args = parser.parse_args()

    root = Path(__file__).resolve().parents[2]
    binary = args.bin or root / "tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus"
    if not binary.is_file():
        raise SystemExit(f"找不到 {binary}；先运行 ./gradlew :tools:omr-corpus:installDist")
    env = java_env(root)
    out = args.out
    corpus = out / "corpus"
    truth_dir = out / "truth"
    omr_dir = out / "omr"
    for directory in (corpus, truth_dir, omr_dir):
        directory.mkdir(parents=True, exist_ok=True)

    manifest = ["page_id\tset\tsource\tpage\tsize"]
    for page_id in VERIFIED_PAGES:
        raw = out / page_id
        for name in ("page.pdf", "page.musicxml", "meta.json"):
            download(f"{RAW}/{page_id}/{name}", raw / name)

        meta = json.loads((raw / "meta.json").read_text(encoding="utf-8"))
        license_name = str(meta.get("source", {}).get("license", ""))
        if not (license_name.upper().startswith(("CC0", "PDM")) or "PUBLIC" in license_name.upper()):
            raise SystemExit(f"{page_id} 许可不是 CC0/公版：{license_name!r}")
        expected = meta.get("files", {}).get("page.pdf")
        if expected:
            actual = hashlib.sha256((raw / "page.pdf").read_bytes()).hexdigest()
            if actual != expected:
                raise SystemExit(f"{page_id} page.pdf SHA-256 不匹配：{actual} != {expected}")

        png = raw / "page-200dpi.png"
        render_pdf(raw / "page.pdf", png)
        truth = truth_dir / f"{page_id}.tsv"
        if not truth.is_file():
            run([binary, "truth", "--score", raw / "page.musicxml", "--out", truth], env=env)
        omr = omr_dir / f"{page_id}.tsv"
        if args.force or not omr.is_file():
            run([
                binary, "homr-kotlin", "--page", png,
                "--out", omr_dir / f"{page_id}.musicxml",
                "--id", page_id, "--tsv", omr,
            ], env=env)
        from PIL import Image
        with Image.open(png) as image:
            size = f"{image.width}x{image.height}"
        manifest.append(f"{page_id}\treal\tpublic-cc0\t{png}\t{size}")

    manifest_path = corpus / "manifest.tsv"
    manifest_path.write_text("\n".join(manifest) + "\n", encoding="utf-8")
    report = out / "report"
    run([
        sys.executable, root / "tools/omr-corpus/compare.py",
        "--corpus", corpus, "--truth", truth_dir, "--omr", omr_dir, "--out", report,
    ])
    print(f"\n报告：{report / 'report.md'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
