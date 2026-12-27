#!/usr/bin/env python3
"""生成吉他谱务的 App 图标与启动品牌图（R11）。

设计：六线谱上的金色吉他拨片/共鸣箱音符。金色主体中央挖出圆形音孔，
谱线从孔中穿过，符干与符尾向上；暖墨底延续应用里的暖纸/棕金配色；
不放文字，缩到主屏幕 60 pt 仍能读。

这个脚本是唯一生成源，使用 macOS 自带宋体与黑体；
修改后重跑：python3 ios/brand/build_brand_assets.py
依赖 Pillow、numpy（仓库的开发环境自带）。
"""
from __future__ import annotations

import math
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent
REPO = ROOT.parent.parent
ASSETS = REPO / "ios" / "Assets.xcassets"
ANDROID_RES = REPO / "android" / "app" / "src" / "main" / "res"
ANDROID_ICON_DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

SS = 4  # 超采样，最后 LANCZOS 缩回真实尺寸
SIZE = 1024
W = SIZE * SS

SONGTI = "/System/Library/Fonts/Supplemental/Songti.ttc"
HEITI = "/System/Library/Fonts/STHeiti Medium.ttc"


def c(hexstr: str, a: int = 255):
    h = hexstr.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def mix(a, b, t):
    """线性混合两个 (r,g,b) 元组；t 可以是 numpy 数组。"""
    return tuple((1 - t) * a[i] + t * b[i] for i in range(3))


def gradient_field(w: int, h: int):
    """暖墨底：左上略亮、右下深，加一团很轻的中心暖光与轻微颗粒。"""
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    x = xx / (w - 1)
    y = yy / (h - 1)
    t = np.clip(0.24 * x + 0.76 * y, 0, 1)
    top = np.array([49, 40, 31], dtype=np.float32)    # #31281F
    bottom = np.array([22, 18, 14], dtype=np.float32) # #16120E
    rgb = top[None, None, :] * (1 - t[..., None]) + bottom[None, None, :] * t[..., None]
    glow = np.exp(-(((x - 0.32) / 0.55) ** 2 + ((y - 0.17) / 0.52) ** 2))
    glow = (glow * 0.20)[..., None]
    warm = np.array([121, 82, 45], dtype=np.float32)  # #79522D
    rgb = rgb * (1 - glow) + warm[None, None, :] * glow
    # 轻微暗角，让中央聚光
    d = np.sqrt((x - 0.5) ** 2 + (y - 0.45) ** 2)
    vig = np.clip(1.0 - 0.14 * d ** 1.7 * 2.2, 0.0, 1.0)[..., None]
    rgb *= vig
    # 固定种子的极轻噪点，防大色块出现色带；不改变整体观感
    rng = np.random.default_rng(1107)
    rgb += rng.normal(0, 0.75, (h, w, 1)).astype(np.float32)
    rgb = np.clip(rgb, 0, 255).astype(np.uint8)
    return Image.fromarray(np.dstack([rgb, np.full((h, w), 255, np.uint8)]), "RGBA")


def cubic(p0, p1, p2, p3, n=44):
    out = []
    for i in range(n + 1):
        t = i / n
        mt = 1 - t
        x = mt**3*p0[0] + 3*mt*mt*t*p1[0] + 3*mt*t*t*p2[0] + t**3*p3[0]
        y = mt**3*p0[1] + 3*mt*mt*t*p1[1] + 3*mt*t*t*p2[1] + t**3*p3[1]
        out.append((x, y))
    return out


def pick_points(cx, cy, angle_deg, scale=1.0):
    """吉他拨片：上缘圆阔、两肩下收、底部尖圆。局部坐标 300×340。"""
    pts = []
    pts += cubic((0, -160), (92, -160), (148, -108), (148, -44), 26)
    pts += cubic((148, -44), (148, 52), (76, 138), (0, 178), 26)
    pts += cubic((0, 178), (-76, 138), (-148, 52), (-148, -44), 26)
    pts += cubic((-148, -44), (-148, -108), (-92, -160), (0, -160), 26)
    a = math.radians(angle_deg)
    ca, sa = math.cos(a), math.sin(a)
    out = []
    for x, y in pts[:-1]:
        xr = (x * ca - y * sa) * scale + cx
        yr = (x * sa + y * ca) * scale + cy
        out.append((xr, yr))
    return out


def draw_mark(size: int, mode: str):
    """画六线谱 + 带圆形音孔的金色吉他音符，返回 RGBA。mode: icon / light / dark。

    坐标系始终是 1024 设计稿，再按 size 缩放。
    """
    s = size / SIZE
    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)

    if mode == "icon":
        line_col = c("#F4E7D1", 205)
        line_col2 = c("#F4E7D1", 140)
        pick_top, pick_bottom = (241, 183, 107), (187, 126, 64)
        stem_col = (230, 167, 91)
    elif mode == "light":
        line_col = c("#6F5A45", 155)
        line_col2 = c("#6F5A45", 110)
        pick_top, pick_bottom = (193, 132, 64), (131, 81, 33)
        stem_col = (147, 95, 41)
    else:
        line_col = c("#F1E5D2", 135)
        line_col2 = c("#F1E5D2", 95)
        pick_top, pick_bottom = (235, 178, 105), (184, 125, 65)
        stem_col = (216, 157, 86)

    # 六线谱：六根等距的圆头线；中间两根略淡，避免抢符头
    x0, x1 = 98 * s, 926 * s
    for i in range(6):
        y = (356 + i * 71) * s
        thick = 22 * s
        col = line_col if i in (0, 5) else line_col2
        d.rounded_rectangle([x0, y - thick / 2, x1, y + thick / 2], radius=thick / 2, fill=col)

    # 高光/阴影只用色阶；金色拨片用竖向渐变贴进拨片蒙版
    cx, cy = 392 * s, 610 * s
    # 金色主体正中的圆形音孔：从蒙版挖空后，背后六线谱仍穿过孔内，
    # 既保留“谱线”的识别，又让它读成吉他的音孔而不是实心拨片。
    hole_x, hole_y, hole_r = 392, 602, 82
    pts = [(x * s, y * s) for x, y in pick_points(392, 610, -18, 1.0)]
    mask = Image.new("L", (size, size), 0)
    mask_draw = ImageDraw.Draw(mask)
    mask_draw.polygon(pts, fill=255)
    mask_draw.ellipse(
        [
            (hole_x - hole_r) * s, (hole_y - hole_r) * s,
            (hole_x + hole_r) * s, (hole_y + hole_r) * s,
        ],
        fill=0,
    )

    # 拨片渐变：从左上受光到右下深一档
    y0p, y1p = 424 * s, 790 * s
    yy = np.arange(size, dtype=np.float32)
    t = np.clip((yy - y0p) / max(1.0, (y1p - y0p)), 0, 1)[:, None]
    grad = np.zeros((size, size, 4), dtype=np.uint8)
    for i in range(3):
        grad[:, :, i] = (pick_top[i] * (1 - t) + pick_bottom[i] * t).astype(np.uint8)
    grad[:, :, 3] = 255
    pick_layer = Image.fromarray(grad, "RGBA")
    layer.paste(pick_layer, (0, 0), mask)
    d = ImageDraw.Draw(layer)
    ring_col = {
        "icon": c("#FFE5B5", 235),
        "light": c("#7A542E", 225),
        "dark": c("#F6D8A7", 220),
    }[mode]
    ring_w = max(1, int(round(12 * s)))
    d.ellipse(
        [
            (hole_x - hole_r) * s, (hole_y - hole_r) * s,
            (hole_x + hole_r) * s, (hole_y + hole_r) * s,
        ],
        outline=ring_col,
        width=ring_w,
    )

    # 符干：从拨片右肩向上伸出
    stem_x = 533 * s
    stem_w = 30 * s
    d.rounded_rectangle([stem_x - stem_w/2, 232 * s, stem_x + stem_w/2, 548 * s],
                        radius=stem_w/2, fill=stem_col + (255,))

    # 符尾：从符干顶端向右下方回卷的一笔，圆头；由粗到细
    flag_pts = cubic((533, 247), (646, 272), (722, 350), (705, 462), 40)
    # 主笔画 + 两处圆头；再叠一条细的柔和过渡让曲线不显机械
    fp = [(x * s, y * s) for x, y in flag_pts]
    d.line(fp, fill=stem_col + (255,), width=int(41 * s), joint="curve")
    for p in (fp[0], fp[-1]):
        r = 20.5 * s
        d.ellipse([p[0]-r, p[1]-r, p[0]+r, p[1]+r], fill=stem_col + (255,))
    # 符尾末端收细：一小段渐变（接近与主笔画同色，不影响轮廓）
    tail = fp[-1]
    d.ellipse([tail[0]-15*s, tail[1]-15*s, tail[0]+15*s, tail[1]+15*s], fill=stem_col + (255,))
    return layer


def app_icon():
    base = gradient_field(W, W)
    mark = draw_mark(W, "icon")
    base.alpha_composite(mark)
    icon = base.resize((SIZE, SIZE), Image.Resampling.LANCZOS).convert("RGB")
    out = ASSETS / "AppIcon.appiconset"
    out.mkdir(parents=True, exist_ok=True)
    icon.save(out / "AppIcon-1024.png", optimize=True)
    (out / "Contents.json").write_text(
        '{\n  "images" : [\n    {\n      "filename" : "AppIcon-1024.png",\n'
        '      "idiom" : "universal",\n      "platform" : "ios",\n      "size" : "1024x1024"\n    }\n  ],\n'
        '  "info" : {\n    "author" : "xcode",\n    "version" : 1\n  }\n}\n', encoding="utf-8")


def android_icon():
    """同一枚六线谱拨片图标落到 Android：传统密度图 + API 26 自适应图标。

    自适应图标的 108dp 画布只有中央 66dp 是各厂商遮罩的安全区。直接把 1024
    方图缩进去会被圆形/圆角遮罩切掉弦线，所以前景从同一枚 `draw_mark` 的透明
    墨迹裁出来，按安全圆半径收小后居中；背景单独生成暖墨渐变，让系统自己做
    视差与遮罩。单色层给 Android 13 的主题图标用，系统只取 alpha 再着色，因此
    把半透明的谱线提成实色，避免主题图标里谱线发灰。
    """
    icon_dir = ASSETS / "AppIcon.appiconset"
    with Image.open(icon_dir / "AppIcon-1024.png") as source:
        legacy = source.convert("RGB")

    # API 26 以下/个别启动器读的传统图标（minSdk 26，尺寸表仍保持全套）
    for density, px in ANDROID_ICON_DENSITIES.items():
        out = ANDROID_RES / f"mipmap-{density}"
        out.mkdir(parents=True, exist_ok=True)
        legacy.resize((px, px), Image.Resampling.LANCZOS).save(
            out / "ic_launcher.png", optimize=True
        )

    # 自适应前景：与 iOS 图标同一枚墨迹，缩到 66dp 安全圆内（留 6px 边）
    mark = draw_mark(SIZE, "icon")
    bbox = mark.getchannel("A").getbbox()
    if bbox is None:
        raise RuntimeError("brand mark is empty")
    mark = mark.crop(bbox)
    safe_radius = 126.0
    # draw_mark 的墨迹最远点约为 bbox 宽度的 0.562 倍（实测 464.9 / 829）
    width = int(safe_radius / 0.562)
    height = round(mark.height * width / mark.width)
    mark = mark.resize((width, height), Image.Resampling.LANCZOS)
    foreground = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
    foreground.alpha_composite(mark, ((432 - width) // 2, (432 - height) // 2))

    drawable = ANDROID_RES / "drawable-xxxhdpi"
    drawable.mkdir(parents=True, exist_ok=True)
    foreground.save(drawable / "ic_launcher_foreground.png", optimize=True)

    # 自适应背景：和 iOS 同一个暖墨渐变；铺满 108dp 视口
    gradient_field(432, 432).convert("RGB").save(
        drawable / "ic_launcher_background.png", optimize=True
    )

    # 主题图标（Android 13+）：只使用 alpha，把半透明谱线提成实色
    alpha = foreground.getchannel("A").point(lambda a: 255 if a > 16 else 0)
    monochrome = Image.new("RGBA", foreground.size, (255, 255, 255, 0))
    monochrome.putalpha(alpha)
    monochrome.save(drawable / "ic_launcher_monochrome.png", optimize=True)

    v26 = ANDROID_RES / "mipmap-anydpi-v26"
    v26.mkdir(parents=True, exist_ok=True)
    (v26 / "ic_launcher.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@drawable/ic_launcher_background" />\n'
        '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
        '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n'
        '</adaptive-icon>\n',
        encoding="utf-8",
    )


def launch_logo(mode: str):
    """启动品牌：拨片音符 + 宋体字标 + Avenir 小字。1x/2x/3x 分开渲染。

    最终点尺寸：360 × 400 pt。所有输出保持 alpha 透明，背景由 LaunchBackground
    颜色资产提供（浅/深两套）。副标题保持中文，不放英文宣传词。
    """
    pw, ph = 360, 400
    for scale in (1, 2, 3):
        w, h = pw * scale, ph * scale
        # 超采样绘制，再缩放
        sf = 2
        ww, hh = w * sf, h * sf
        img = Image.new("RGBA", (ww, hh), (0, 0, 0, 0))
        # 上方标记：在 1024 坐标系里裁出实际内容框 (x 98..926, y 232..780)
        msize = 228 * scale * sf
        m = draw_mark(msize, mode)
        # 标记设计稿的满幅宽 1024，但真正的墨迹成比例缩到约 228pt；居中
        img.alpha_composite(m, ((ww - m.width)//2, int(18 * scale * sf)))
        d = ImageDraw.Draw(img)
        ink = (43, 42, 38, 255) if mode == "light" else (237, 230, 216, 255)
        caption = (116, 103, 84, 255) if mode == "light" else (164, 154, 136, 255)
        # 宋体字标，字距 6 px（设计点）
        font = ImageFont.truetype(SONGTI, 64 * scale * sf, index=0)
        text = "吉他谱务"
        gap = 5.5 * scale * sf
        widths = [d.textlength(ch, font=font) for ch in text]
        total = sum(widths) + gap * (len(text) - 1)
        x = (ww - total) / 2
        ty = 256 * scale * sf
        for ch, tw in zip(text, widths):
            d.text((x, ty), ch, font=font, fill=ink)
            x += tw + gap
        # 中文小副标题，宽字距；不引入英文翻译（用户要求英文版整体成型前保持中文）
        cap = ImageFont.truetype(HEITI, 17 * scale * sf, index=1)  # Heiti SC Medium
        cap_text = "读谱 · 记谱 · 练琴"
        cgap = 3.2 * scale * sf
        cw = [d.textlength(ch, font=cap) for ch in cap_text]
        ctotal = sum(cw) + cgap * (len(cap_text) - 1)
        cx = (ww - ctotal) / 2
        cy = 346 * scale * sf
        for ch, tw in zip(cap_text, cw):
            d.text((cx, cy), ch, font=cap, fill=caption)
            cx += tw + cgap
        final = img.resize((w, h), Image.Resampling.LANCZOS)
        out = ASSETS / "LaunchLogo.imageset"
        out.mkdir(parents=True, exist_ok=True)
        suffix = "" if mode == "light" else "-dark"
        final.save(out / f"LaunchLogo{suffix}@{scale}x.png", optimize=True)


def write_contents():
    root = ASSETS / "Contents.json"
    root.write_text('{\n  "info" : {\n    "author" : "xcode",\n    "version" : 1\n  }\n}\n', encoding="utf-8")

    # 启动底色：浅 = 暖纸，深 = 页面底色
    out = ASSETS / "LaunchBackground.colorset"
    out.mkdir(parents=True, exist_ok=True)
    (out / "Contents.json").write_text('''{
  "colors" : [
    {
      "color" : {
        "color-space" : "srgb",
        "components" : { "alpha" : "1.000", "blue" : "0xF0", "green" : "0xF7", "red" : "0xFA" }
      },
      "idiom" : "universal"
    },
    {
      "appearances" : [ { "appearance" : "luminosity", "value" : "dark" } ],
      "color" : {
        "color-space" : "srgb",
        "components" : { "alpha" : "1.000", "blue" : "0x14", "green" : "0x16", "red" : "0x17" }
      },
      "idiom" : "universal"
    }
  ],
  "info" : { "author" : "xcode", "version" : 1 }
}
''', encoding="utf-8")

    # imageset 描述：1x/2x/3x + dark 变体
    (ASSETS / "LaunchLogo.imageset").mkdir(parents=True, exist_ok=True)
    imgs = []
    for scale in (1, 2, 3):
        imgs.append(f'''    {{
      "filename" : "LaunchLogo@{scale}x.png",
      "idiom" : "universal",
      "scale" : "{scale}x"
    }}''')
    for scale in (1, 2, 3):
        imgs.append(f'''    {{
      "appearances" : [ {{ "appearance" : "luminosity", "value" : "dark" }} ],
      "filename" : "LaunchLogo-dark@{scale}x.png",
      "idiom" : "universal",
      "scale" : "{scale}x"
    }}''')
    (ASSETS / "LaunchLogo.imageset" / "Contents.json").write_text(
        '{\n  "images" : [\n' + ',\n'.join(imgs) + '\n  ],\n  "info" : { "author" : "xcode", "version" : 1 }\n}\n',
        encoding="utf-8")


def main():
    ASSETS.mkdir(parents=True, exist_ok=True)
    write_contents()
    app_icon()
    android_icon()
    launch_logo("light")
    launch_logo("dark")
    print("wrote", ASSETS, "and", ANDROID_RES)


if __name__ == "__main__":
    main()
