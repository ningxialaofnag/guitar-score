#!/usr/bin/env python3
"""T-0008 20 页自建语料：裁剪 + 生成「老教材扫描件」退化样式。

输入：:ui:preview 渲染出的 render/pXX/render-page-1.png（白底、1240x1754，内容集中在顶部）。
输出：corpus/<set>/<id>.png 与 manifest.tsv。

- clear  ：裁剪掉页面空白（保留 40 px 边距）后的清晰印刷页 p01–p10；
- oldbook：p11–p20 在裁剪后叠加老教材扫描件退化：轻微旋转、黄色纸面与污点、
  高斯模糊、高斯噪声、降低分辨率与 JPEG 压缩。**这是合成退化，不是真实旧书扫描件**。

用法：
  <python-with-pillow> tools/omr-corpus/prepare_corpus.py \
      --render /tmp/omr-corpus/render --out /tmp/omr-corpus/corpus
"""
import argparse
import io
import math
import random
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter, ImageOps


CLEAR_IDS = [f"p{i:02d}" for i in range(1, 11)]
OLDBOOK_IDS = [f"p{i:02d}" for i in range(11, 21)]


def crop_content(img: Image.Image, pad: int = 40) -> Image.Image:
    gray = np.asarray(ImageOps.grayscale(img))
    mask = gray < 245
    ys, xs = np.where(mask)
    if len(xs) == 0:
        return img
    left = max(0, int(xs.min()) - pad)
    top = max(0, int(ys.min()) - pad)
    right = min(img.width, int(xs.max()) + pad + 1)
    bottom = min(img.height, int(ys.max()) + pad + 1)
    return img.crop((left, top, right, bottom))


def age_page(img: Image.Image, seed: int) -> Image.Image:
    """把清晰页退化成「老教材扫描件」样式（确定性，同一 seed 同图）。"""
    rng = random.Random(seed)
    np_rng = np.random.default_rng(seed)

    # 1) 轻微旋转，纸面为底色（老书页不一定与扫描仪平行）
    angle = rng.uniform(-1.6, 1.6)
    paper_color = (238, 226, 196)
    rotated = img.convert("RGB").rotate(angle, resample=Image.BICUBIC, expand=True, fillcolor=paper_color)
    content_gray = np.asarray(ImageOps.grayscale(rotated)).astype(np.float32) / 255.0

    # 2) 做旧纸面：底色 + 不均匀光照 + 低频污渍 + 细颗粒
    h, w = content_gray.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    base = np.empty((h, w, 3), dtype=np.float32)
    base[..., 0] = 240.0
    base[..., 1] = 229.0
    base[..., 2] = 201.0
    # 对角光照差（拍照/扫描阴影）
    light = 1.0 - 0.16 * (xx / max(1, w - 1)) - 0.10 * (yy / max(1, h - 1)) + 0.06
    # 低频污渍：几组正弦叠加
    stain = np.zeros((h, w), dtype=np.float32)
    for _ in range(6):
        fx = rng.uniform(0.002, 0.012)
        fy = rng.uniform(0.002, 0.012)
        phase = rng.uniform(0, math.tau)
        stain += np.sin(xx * fx + yy * fy + phase)
    stain = (stain / 6.0) * 0.06
    # 纸张细颗粒
    grain = np_rng.normal(0.0, 0.015, size=(h, w)).astype(np.float32)
    illum = np.clip(light + stain + grain, 0.55, 1.10)[..., None]
    paper = np.clip(base * illum, 0, 255)

    # 3) 油墨：灰度内容压到纸面上（0=黑墨，255=纸）
    ink = np.clip(content_gray, 0.0, 1.0)[..., None]
    composed = paper * ink

    # 4) 轻微失焦 + 扫描噪声
    out = Image.fromarray(np.clip(composed, 0, 255).astype(np.uint8))
    out = out.filter(ImageFilter.GaussianBlur(radius=rng.uniform(0.35, 0.75)))
    arr = np.asarray(out).astype(np.float32)
    arr += np_rng.normal(0.0, rng.uniform(3.0, 7.0), size=arr.shape)
    out = Image.fromarray(np.clip(arr, 0, 255).astype(np.uint8))

    # 5) 降低分辨率（老教材翻拍/低 DPI）+ JPEG 压缩
    scale = rng.uniform(0.78, 0.90)
    small = out.resize((max(1, int(w * scale)), max(1, int(h * scale))), Image.BICUBIC)
    buf = io.BytesIO()
    small.save(buf, format="JPEG", quality=rng.randint(55, 75))
    buf.seek(0)
    return Image.open(buf).convert("RGB")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--render", required=True, help="render/pXX/render-page-1.png 所在目录")
    parser.add_argument("--out", required=True, help="语料输出目录")
    args = parser.parse_args()
    render = Path(args.render)
    out = Path(args.out)
    manifest_rows = []
    for set_name, ids, degrade in (("clear", CLEAR_IDS, False), ("oldbook", OLDBOOK_IDS, True)):
        dest = out / set_name
        dest.mkdir(parents=True, exist_ok=True)
        for idx, page_id in enumerate(ids):
            src = render / page_id / "render-page-1.png"
            if not src.is_file():
                raise SystemExit(f"缺少渲染页：{src}")
            img = crop_content(Image.open(src).convert("RGB"))
            if degrade:
                img = age_page(img, seed=1000 + idx * 7 + 13)
            target = dest / f"{page_id}.png"
            img.save(target)
            manifest_rows.append(
                f"{page_id}\t{set_name}\t{src}\t{target}\t{img.width}x{img.height}"
            )
            print(f"{page_id} {set_name} {img.width}x{img.height} -> {target}")
    (out / "manifest.tsv").write_text(
        "page_id\tset\tsource_render\tpage\tsize\n" + "\n".join(manifest_rows) + "\n",
        encoding="utf-8",
    )


if __name__ == "__main__":
    main()
