#!/usr/bin/env python3
"""T-0507 清晰现代印刷谱补充：GAPS 真实古典吉他谱 20 页（MIT）。

数据源：https://huggingface.co/datasets/xavriley/GAPS
- 300 首古典吉他独奏演奏的 MusicXML + MIDI + 录音对齐数据集，许可 MIT；
- MusicXML 由 Soundslice 导出，P1 是五线谱（+左手指法 `<fingering>` 与少量右手
  `<words>p/i/m/a`），P2 是同一内容的 TAB；页面是真实的吉他记谱（8vb 谱号、多声部、
  和弦、延音线、装饰音、个别连音）。
- 本脚本只取 P1 五线谱；TAB 部分不用（项目红线：TAB 不识别、只由算法生成）。

规范化（只动记谱结构，不改音高）：
1. 只留 P1，删掉 P2 与它的 score-part；
2. GAPS 用 `<transpose><chromatic>-12</chromatic></transpose>` 表示吉他实音低八度。
   项目口径用 `G2 + <clef-octave-change>-1</clef-octave-change>`，这里把 -12 折到谱号上
   并删掉 transpose（书写音高、页面内容与发声音高都不变）；
3. 每首最多取前 [max_measures] 小节（默认 20）作为一页：长曲截断、短曲全取。
   页面由 OSMD（render_osmd.js --cancel-octave-clef-display）按 1160 CSS px 宽清晰排版，
   裁掉空白边距（prepare_corpus.crop_content，40 px）。

用法（需要 Pillow/numpy 的 Python）：
  CHROME_EXECUTABLE=<chromium> PLAYWRIGHT_CORE=<playwright-core> \\
  OSMD_BUNDLE=<opensheetmusicdisplay.min.js> \\
  ~/.cache/homr-venv/bin/python tools/omr-corpus/gaps_real.py --out /tmp/omr-gaps-real

流程：下载（钉 revision + 逐文件 sha256）→ 规范化 → OSMD 渲染 → 裁边 →
omr-corpus truth → omr-corpus homr-kotlin --guitar-8vb → compare.py。

限制：页面来自 MusicXML 渲染，不是扫描件；与老扫描集（public_real.py / CollabScore）
分开报告。P2 的 TAB 系统没有渲染进页面，混合页（五线谱 + TAB 同页）仍不是这 20 页的内容。
"""
import argparse
import hashlib
import json
import os
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image

DATASET = "xavriley/GAPS"
# 钉住本次评测的数据集提交：上游改动不会让历史数字漂移。
REVISION = "b4c89a33a639c7ae903e74102dfbb3e147e1417f"
DEFAULT_ENDPOINT = "https://hf-mirror.com"
DEFAULT_MAX_MEASURES = 20

# 20 首（按文件名排序后每隔约 1/20 取一首，大小 150–650 KB，避免超长曲与极短片段），
# 每项 = (仓库内路径, 该文件在固定 revision 下的 SHA-256)。
PIECES = [
    ("musicxml/002_XSswc.xml", "ef519f9abd8a6f196df4bce44045f31c6277b7e20aaabeb2d364180b079ce577"),
    ("musicxml/020_Mpswc.xml", "e43f7f072f0f2606d8336e648dcf51260e4969dbb4e0a9fc3902c82fa4e2baf0"),
    ("musicxml/038_Vc1wc.xml", "fa8dff2147338314c6cff0da7cb2543829944ae576007b54d247f8c39485295d"),
    ("musicxml/066_LV1wc.xml", "e3fd629831067826f5e5abe8ae7d49ea05af3066819511af04afcfd0e411aad1"),
    ("musicxml/081_cf1wc.xml", "3a5b578f13dde6d4d3ad15ebc42ddaf0c5a65b463b80853b4843df1a6f2e4494"),
    ("musicxml/101_jf1wc.xml", "b978c4bcbfa2193572b7fddbe27839af937a2d76f53e3dae7910e70be84b98f3"),
    ("musicxml/119_fD1wc.xml", "84904de926243d977b4a5a9b2a9559733ce608ce1ff5dbedde00c7b371a8974e"),
    ("musicxml/138_nD1wc.xml", "21b37509e3e0a18b2e93d4d0e2c0ee1ebb7f22a50d4d96cf005ce0636324533b"),
    ("musicxml/156_RM1wc.xml", "dad4e3e6fe1ac72c1bfc46cca9bbe1c3bdcca72ed2fa4b1a3413a4cf022859e9"),
    ("musicxml/179_pM1wc.xml", "43c36f20321a586988a87557195a9fa7180ba6cb098a58f76f2e5a46937091a7"),
    ("musicxml/198_Kk1wc.xml", "379364edf3c17937a8bff37bbc4a204ec8889a3d6d9184ec06d1d26563d2e56b"),
    ("musicxml/218_T41wc.xml", "e79be2dc81a9ec617f534fc968259e17662eb19d5889dbe3bb578e7a038dbc2f"),
    ("musicxml/240_Yy1wc.xml", "589843ce1d96a924b02a8688e94540ecb941969c0db521a674f729767b01f721"),
    ("musicxml/260_hy1wc.xml", "be88b0f2cde107b9d1f2cb3774d0b61191df92347dc584c8ac901cb2d2f179d4"),
    ("musicxml/279_xw1wc.xml", "73f98d30b4201c3829510d7642ce8f99f8b47ac55ba7029a44731a5dacc4c585"),
    ("musicxml/297_2pswc.xml", "6ede622a9fcaa493de07e5cef2c6ee4e03b8fe13b47329138154d1965c793aff"),
    ("musicxml/310_2V1wc.xml", "6bc5ddf0bdd59cac9feda143b7c7fb2024ac6f40da55e4b173fb98022910a440"),
    ("musicxml/326_-f1wc.xml", "b1c6a4774df56cfc3cf4ad8b9a10dc8e862d660056932dac5422cbce8211b15c"),
    ("musicxml/341_1M1wc.xml", "69d4d3793c1791970b1a81c9d8e3f3523fcce42070ac02c771a6c14a3e6ab896"),
    ("musicxml/361_141wc.xml", "036aa59b8356db679cbb3467adefdf83458ec500ace56aaf626f781f73f25f70"),
]


def run(cmd, *, env=None):
    print("+", " ".join(str(c) for c in cmd), flush=True)
    subprocess.run([str(c) for c in cmd], check=True, env=env)


def download(endpoint: str, revision: str, path: str, expected_sha: str, target: Path):
    if target.is_file():
        actual = hashlib.sha256(target.read_bytes()).hexdigest()
        if actual == expected_sha:
            return
        target.unlink()
    target.parent.mkdir(parents=True, exist_ok=True)
    url = f"{endpoint}/datasets/{DATASET}/resolve/{revision}/{path}"
    run(["curl", "-sSL", "--retry", "3", "--max-time", "180", "-o", target, url])
    actual = hashlib.sha256(target.read_bytes()).hexdigest()
    if actual != expected_sha:
        raise SystemExit(f"{path} SHA-256 不匹配：{actual} != {expected_sha}")


def normalize_gaps(src: Path, dst: Path, max_measures: int) -> dict:
    """只留五线谱 part，transpose → 8vb 谱号，截到前 max_measures 小节。"""
    tree = ET.parse(src)
    root = tree.getroot()
    parts = root.findall("part")
    if not parts:
        raise SystemExit(f"{src} 没有 part")
    notation = None
    for part in parts:
        signs = {(c.findtext("sign") or "").upper() for c in part.findall(".//clef")}
        if "TAB" not in signs:
            notation = part
            break
    if notation is None:
        raise SystemExit(f"{src} 只有 TAB 声部，没有五线谱")
    pid = notation.get("id")
    part_list = root.find("part-list")
    if part_list is not None:
        for score_part in list(part_list.findall("score-part")):
            if score_part.get("id") != pid:
                part_list.remove(score_part)
    for part in parts:
        if part is not notation:
            root.remove(part)

    transpose = notation.find(".//transpose/chromatic")
    shift = int(transpose.text) if transpose is not None and transpose.text else 0
    if shift % 12 != 0:
        raise SystemExit(f"{src} 的 transpose chromatic={shift} 不是整八度，拒绝猜测")
    if shift:
        delta = shift // 12
        for clef in notation.findall(".//clef"):
            sign = (clef.findtext("sign") or "").upper()
            if sign not in ("G", "F", "C"):
                continue
            el = clef.find("clef-octave-change")
            if el is None:
                el = ET.SubElement(clef, "clef-octave-change")
                el.text = str(delta)
            else:
                el.text = str(int(el.text or "0") + delta)
    # 清掉所有 transpose（不只是在第一个 attributes 里）
    for parent in list(notation.iter()):
        for child in list(parent):
            if child.tag == "transpose":
                parent.remove(child)

    measures = notation.findall("measure")
    if not measures:
        raise SystemExit(f"{src} 没有小节")
    for measure in measures[max_measures:]:
        notation.remove(measure)

    ET.indent(tree, space="  ")
    dst.parent.mkdir(parents=True, exist_ok=True)
    tree.write(dst, encoding="UTF-8", xml_declaration=True)
    return {
        "source": src.name,
        "measures_total": len(measures),
        "measures_kept": min(len(measures), max_measures),
        "transpose": shift,
        "fingerings": len(notation.findall(".//fingering")),
        "pima_words": sum(
            1 for w in notation.findall(".//words") if (w.text or "").strip() in ("p", "i", "m", "a")
        ),
    }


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
    parser.add_argument("--out", type=Path, default=Path("/tmp/omr-gaps-real"))
    parser.add_argument("--bin", type=Path, default=None,
                        help="omr-corpus 可执行文件；默认 tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus")
    parser.add_argument("--endpoint", default=os.environ.get("HF_ENDPOINT", DEFAULT_ENDPOINT))
    parser.add_argument("--revision", default=REVISION)
    parser.add_argument("--max-measures", type=int, default=DEFAULT_MAX_MEASURES)
    parser.add_argument("--force", action="store_true", help="已有识别结果也重跑")
    args = parser.parse_args()
    if args.revision != REVISION:
        raise SystemExit("此脚本的 sha256 只对应固定 revision；换 revision 需同时更新 PIECES 的校验和")

    root = Path(__file__).resolve().parents[2]
    binary = args.bin or root / "tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus"
    if not binary.is_file():
        raise SystemExit(f"找不到 {binary}；先运行 ./gradlew :tools:omr-corpus:installDist")
    for var in ("CHROME_EXECUTABLE", "PLAYWRIGHT_CORE", "OSMD_BUNDLE"):
        if not os.environ.get(var):
            raise SystemExit(f"缺少环境变量 {var}（render_osmd.js 的渲染依赖，见脚本说明）")
    env = java_env(root)
    out = args.out
    raw_dir, norm_dir, render_dir = out / "raw", out / "normalized", out / "rendered"
    corpus, truth_dir, omr_dir = out / "corpus", out / "truth", out / "omr"
    for directory in (raw_dir, norm_dir, render_dir, corpus, truth_dir, omr_dir):
        directory.mkdir(parents=True, exist_ok=True)

    meta = []
    sources = []
    for index, (path, expected_sha) in enumerate(PIECES, 1):
        page_id = f"g{index:02d}"
        target = raw_dir / Path(path).name
        download(args.endpoint, args.revision, path, expected_sha, target)
        info = normalize_gaps(target, norm_dir / f"{page_id}.xml", args.max_measures)
        info.update(page_id=page_id, source_path=path, sha256=expected_sha)
        meta.append(info)
        sources.append(f"{page_id}\t{page_id}.xml")

    (norm_dir / "sources.tsv").write_text("\n".join(sources) + "\n", encoding="utf-8")
    missing_render = [f"g{i:02d}.png" for i in range(1, len(PIECES) + 1)
                      if args.force or not (render_dir / f"g{i:02d}.png").is_file()]
    if missing_render:
        render_env = os.environ.copy()
        run([
            "node", root / "tools/omr-corpus/render_osmd.js",
            "--sources", norm_dir / "sources.tsv",
            "--repo", norm_dir,
            "--out", render_dir,
            "--cancel-octave-clef-display",
        ], env=render_env)

    sys.path.insert(0, str(Path(__file__).resolve().parent))
    from prepare_corpus import crop_content

    manifest = ["page_id\tset\tsource\tpage\tsize"]
    for info in meta:
        page_id = info["page_id"]
        rendered = render_dir / f"{page_id}.png"
        if not rendered.is_file():
            raise SystemExit(f"OSMD 没有渲染出 {rendered}")
        with Image.open(rendered) as image:
            page = crop_content(image.convert("RGB"), pad=40)
        page_path = corpus / f"{page_id}.png"
        page.save(page_path)
        manifest.append(f"{page_id}\tclear\tgaps-mit\t{page_path}\t{page.width}x{page.height}")

        truth = truth_dir / f"{page_id}.tsv"
        if args.force or not truth.is_file():
            run([binary, "truth", "--score", norm_dir / f"{page_id}.xml", "--out", truth], env=env)
        omr = omr_dir / f"{page_id}.tsv"
        if args.force or not omr.is_file():
            run([
                binary, "homr-kotlin", "--page", page_path,
                "--out", omr_dir / f"{page_id}.musicxml",
                "--id", page_id, "--tsv", omr, "--guitar-8vb",
            ], env=env)
        print(
            f"{page_id} {info['source']}: {info['measures_kept']}/{info['measures_total']} 小节, "
            f"transpose={info['transpose']}, fingering={info['fingerings']}, pima={info['pima_words']}, "
            f"{page.width}x{page.height}",
            flush=True,
        )

    (corpus / "manifest.tsv").write_text("\n".join(manifest) + "\n", encoding="utf-8")
    (out / "meta.json").write_text(
        json.dumps(
            {"dataset": DATASET, "revision": args.revision, "max_measures": args.max_measures,
             "endpoint": args.endpoint, "pieces": meta},
            ensure_ascii=False, indent=2,
        ) + "\n",
        encoding="utf-8",
    )
    report = out / "report"
    run([
        sys.executable, root / "tools/omr-corpus/compare.py",
        "--corpus", corpus, "--truth", truth_dir, "--omr", omr_dir, "--out", report,
    ])
    print(f"\n报告：{report / 'report.md'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
