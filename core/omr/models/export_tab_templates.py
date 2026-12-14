#!/usr/bin/env python3
"""生成 TAB 字形模板 `TabGlyphTemplates.kt`（T-0507B 品位数字 / pima 识别）。

模板 = 10 个数字 + 4 个右手指法字母（p/i/m/a），每个标签 3 套字体（Arial Bold、
Times New Roman Bold、Courier New Bold），统一按「紧包围盒 → 中心对齐双线性缩放到
16×24 → 4bit 量化（0..15）」生成，与 Kotlin 侧 `TabGlyphTemplateClassifier` 的
归一化实现保持同一公式。

用法（macOS，需要 Pillow）：
    /usr/bin/python3 core/omr/models/export_tab_templates.py
输出覆盖 `core/omr/src/commonMain/kotlin/com/guitarscore/core/omr/TabGlyphTemplates.kt`。
仅在更换模板字体/尺寸时重跑；运行时不需要 Python 与字体文件。
"""
from __future__ import annotations

import math
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

WIDTH = 16
HEIGHT = 24
FONT_SIZE = 80
LABELS = [str(d) for d in range(10)] + ["p", "i", "m", "a"]
FONTS = [
    "/System/Library/Fonts/Supplemental/Arial Bold.ttf",
    "/System/Library/Fonts/Supplemental/Times New Roman Bold.ttf",
    "/System/Library/Fonts/Supplemental/Courier New Bold.ttf",
]
OUT_PATH = (
    Path(__file__).resolve().parent.parent
    / "src/commonMain/kotlin/com/guitarscore/core/omr/TabGlyphTemplates.kt"
)


def render_binary(label: str, font_path: str) -> Image.Image:
    """用指定字体渲染单个字形，二值化后裁出紧包围盒（与原图 0=黑/255=白 相反也没关系：
    掩码内部用 255=墨，相关性对整体反相不变；这里统一 255=墨）。"""
    font = ImageFont.truetype(font_path, FONT_SIZE)
    canvas = Image.new("L", (FONT_SIZE * 4, FONT_SIZE * 4), 0)
    ImageDraw.Draw(canvas).text((FONT_SIZE, FONT_SIZE), label, font=font, fill=255)
    binary = canvas.point(lambda p: 255 if p >= 100 else 0)
    bbox = binary.getbbox()
    if bbox is None:
        raise RuntimeError(f"字体 {font_path} 渲染不出 {label!r}")
    return binary.crop(bbox)


def resize_center_aligned(image: Image.Image) -> list[int]:
    """与 Kotlin `resizeGlyphFeatures` / `TabGlyphTemplateClassifier` 相同的
    像素中心对齐双线性缩放，输出 0..15 的 4bit 量化值。"""
    w, h = image.size
    src = [[image.getpixel((x, y)) for x in range(w)] for y in range(h)]
    out: list[int] = []
    scale_x = w / WIDTH
    scale_y = h / HEIGHT
    for y in range(HEIGHT):
        sy = max(0.0, min(h - 1.0, (y + 0.5) * scale_y - 0.5))
        y0 = int(math.floor(sy))
        y1 = min(y0 + 1, h - 1)
        ty = sy - y0
        for x in range(WIDTH):
            sx = max(0.0, min(w - 1.0, (x + 0.5) * scale_x - 0.5))
            x0 = int(math.floor(sx))
            x1 = min(x0 + 1, w - 1)
            tx = sx - x0
            top = src[y0][x0] * (1 - tx) + src[y0][x1] * tx
            bottom = src[y1][x0] * (1 - tx) + src[y1][x1] * tx
            value = top * (1 - ty) + bottom * ty
            out.append(int(round(value / 255.0 * 15.0)))
    return out


def hex_of(values: list[int]) -> str:
    return "".join(format(v, "x") for v in values)


def main() -> int:
    for font_path in FONTS:
        if not Path(font_path).exists():
            print(f"缺少字体：{font_path}", file=sys.stderr)
            return 1
    lines = []
    lines.append("package com.guitarscore.core.omr")
    lines.append("")
    lines.append("/**")
    lines.append(" * TAB 字形模板（T-0507B）：数字 0–9 与右手指法 p/i/m/a，每标签 3 套字体")
    lines.append(" * （Arial Bold / Times New Roman Bold / Courier New Bold），16×24 掩码 4bit 量化。")
    lines.append(" *")
    lines.append(" * **由 core/omr/models/export_tab_templates.py 生成，不要手改。** 重新生成：")
    lines.append(" * `/usr/bin/python3 core/omr/models/export_tab_templates.py`（需要 Pillow 与 macOS 系统字体）。")
    lines.append(" * 每个字符串按行优先存 16×24=384 个 4bit（0..15）值；相关性对整体反相不变。")
    lines.append(" */")
    lines.append("internal object TabGlyphTemplates {")
    lines.append(f"    const val WIDTH = {WIDTH}")
    lines.append(f"    const val HEIGHT = {HEIGHT}")
    lines.append("")
    lines.append("    /** 标签 → 各字体模板的 4bit 十六进制串（长度 WIDTH×HEIGHT）。 */")
    lines.append("    val BY_LABEL: Map<String, List<String>> = mapOf(")
    for label in LABELS:
        entries = []
        for font_path in FONTS:
            image = render_binary(label, font_path)
            values = resize_center_aligned(image)
            assert len(values) == WIDTH * HEIGHT
            entries.append(f'"{hex_of(values)}"')
        lines.append(f'        "{label}" to listOf(')
        for entry in entries:
            lines.append(f"            {entry},")
        lines.append("        ),")
    lines.append("    )")
    lines.append("}")
    lines.append("")
    OUT_PATH.write_text("\n".join(lines), encoding="utf-8")
    print(f"wrote {OUT_PATH}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
