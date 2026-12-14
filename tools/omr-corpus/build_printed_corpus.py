#!/usr/bin/env python3
"""把 render_osmd.js 的清晰印刷页做成「清晰 10 页 + 合成退化 10 页」评测语料。

- clear  ：p01–p10 裁剪内容边距；
- oldbook：p11–p20 复用 prepare_corpus.age_page 的合成退化（旋转/泛黄/污点/模糊/噪声/降分辨率/JPEG）。
  **仍是合成退化，不是真实旧书扫描件**；真实扫描件由用户提供后另跑。

用法：
  <python-with-pillow> tools/omr-corpus/build_printed_corpus.py \
      --printed /tmp/osmd-render/printed --out /tmp/osmd-corpus
"""
import argparse
import importlib.util
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("prepare_corpus", HERE / "prepare_corpus.py")
prep = importlib.util.module_from_spec(spec)
spec.loader.exec_module(prep)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--printed", required=True, help="render_osmd.js 输出目录（pXX.png）")
    ap.add_argument("--out", required=True)
    args = ap.parse_args()
    src = Path(args.printed)
    out = Path(args.out)
    rows = []
    for set_name, ids, degrade in (
        ("clear", [f"p{i:02d}" for i in range(1, 11)], False),
        ("oldbook", [f"p{i:02d}" for i in range(11, 21)], True),
    ):
        dest = out / set_name
        dest.mkdir(parents=True, exist_ok=True)
        for idx, pid in enumerate(ids):
            img = prep.crop_content(Image.open(src / f"{pid}.png").convert("RGB"), pad=40)
            if degrade:
                img = prep.age_page(img, seed=1000 + idx * 7 + 13)
            target = dest / f"{pid}.png"
            img.save(target)
            rows.append(f"{pid}\t{set_name}\t{src / (pid + '.png')}\t{target}\t{img.width}x{img.height}")
            print(f"{pid} {set_name} {img.width}x{img.height}")
    (out / "manifest.tsv").write_text(
        "page_id\tset\tsource_render\tpage\tsize\n" + "\n".join(rows) + "\n", encoding="utf-8"
    )


if __name__ == "__main__":
    main()
