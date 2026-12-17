#!/usr/bin/env python3
"""R11 品牌资产自检：源图尺寸/透明通道，以及构建后 App 包里的真实落盘。

用法：
  python3 ios/brand/check_brand_assets.py
  python3 ios/brand/check_brand_assets.py ios/build/GuitarScore-release.app

第一个形态检查 Assets.xcassets 与 Info.plist；给 App 路径时再检查 actool 产出的
Assets.car、iPad 图标 PNG 与合并后的 Info.plist。退出码非 0 即任一条失败。
"""
from __future__ import annotations

import json
import plistlib
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

from PIL import Image, ImageChops

ROOT = Path(__file__).resolve().parents[2]
IOS = ROOT / "ios"
ASSETS = IOS / "Assets.xcassets"
INFO = IOS / "host" / "Info.plist"
ANDROID_MAIN = ROOT / "android" / "app" / "src" / "main"
ANDROID_RES = ANDROID_MAIN / "res"
ANDROID_NS = "{http://schemas.android.com/apk/res/android}"
ANDROID_DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

failures = 0


def check(ok: bool, label: str) -> None:
    global failures
    print(("  ✓ " if ok else "  ✗ ") + label)
    if not ok:
        failures += 1


def png(path: Path):
    with Image.open(path) as im:
        return im.copy()


def check_sources() -> None:
    print("品牌源资产")
    icon_dir = ASSETS / "AppIcon.appiconset"
    manifest = json.loads((icon_dir / "Contents.json").read_text())
    universal = [i for i in manifest["images"] if i.get("idiom") == "universal" and i.get("size") == "1024x1024"]
    check(len(universal) == 1 and "filename" in universal[0], "AppIcon 声明一张 1024 通用图标")
    icon = png(icon_dir / universal[0]["filename"])
    check(icon.size == (1024, 1024), "AppIcon-1024.png 实测 1024×1024")
    check(icon.mode == "RGB", "AppIcon 无 alpha 通道（App Store 要求，系统负责圆角遮罩）")
    check((icon.getpixel((0, 0)) != icon.getpixel((512, 512))), "图标中心与边角不同色（不是空占位）")

    logo_dir = ASSETS / "LaunchLogo.imageset"
    logos = json.loads((logo_dir / "Contents.json").read_text())["images"]
    check(len(logos) == 6, "LaunchLogo 有 3 倍图 × 浅/深 2 套")
    for item in logos:
        img = png(logo_dir / item["filename"])
        scale = int(item["scale"].rstrip("x"))
        ok = img.size == (360 * scale, 400 * scale) and img.mode == "RGBA"
        check(ok, f"{item['filename']} {360*scale}×{400*scale} RGBA")
        w, h = img.size
        corners = [img.getpixel(pt)[3] for pt in ((0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1))]
        check(all(a == 0 for a in corners), f"{item['filename']} 四角透明，不盖住启动底色")

    # 明暗两版必须真的不同；不能只复制同一个文件
    light = png(logo_dir / "LaunchLogo@1x.png")
    dark = png(logo_dir / "LaunchLogo-dark@1x.png")
    check(ImageChops.difference(light.convert("RGB"), dark.convert("RGB")).getbbox() is not None,
          "浅色与深色启动字标的像素不同")

    color = json.loads((ASSETS / "LaunchBackground.colorset" / "Contents.json").read_text())["colors"]
    check(len(color) == 2 and any(c.get("appearances") for c in color), "LaunchBackground 有浅/深两个 appearances")

    info = plistlib.loads(INFO.read_bytes())
    launch = info.get("UILaunchScreen") or {}
    check(launch.get("UIColorName") == "LaunchBackground", "Info.plist UILaunchScreen 引用底色资产")
    check(launch.get("UIImageName") == "LaunchLogo", "Info.plist UILaunchScreen 引用字标资产")


def check_android_sources() -> None:
    print("Android 启动器图标")
    manifest = ET.parse(ANDROID_MAIN / "AndroidManifest.xml").getroot()
    application = manifest.find("application")
    check(application is not None and application.get(ANDROID_NS + "icon") == "@mipmap/ic_launcher",
          "AndroidManifest 的 application 指向 @mipmap/ic_launcher")

    adaptive = ET.parse(ANDROID_RES / "mipmap-anydpi-v26" / "ic_launcher.xml").getroot()
    check(adaptive.tag == "adaptive-icon", "API 26 ic_launcher 是 adaptive-icon")
    for layer in ("background", "foreground", "monochrome"):
        el = adaptive.find(layer)
        check(el is not None and el.get(ANDROID_NS + "drawable") == f"@drawable/ic_launcher_{layer}",
              f"自适应图标声明 {layer} → @drawable/ic_launcher_{layer}")

    for density, px in ANDROID_DENSITIES.items():
        f = ANDROID_RES / f"mipmap-{density}" / "ic_launcher.png"
        img = png(f)
        check(img.size == (px, px) and img.mode == "RGB", f"传统 mipmap {density}：{px}×{px} RGB")

    drawable = ANDROID_RES / "drawable-xxxhdpi"
    fg = png(drawable / "ic_launcher_foreground.png")
    check(fg.size == (432, 432) and fg.mode == "RGBA", "自适应前景 432×432 RGBA")
    alpha = fg.getchannel("A")
    corners = [alpha.getpixel(pt) for pt in ((0, 0), (431, 0), (0, 431), (431, 431))]
    check(all(a == 0 for a in corners), "自适应前景四角透明，背景层能透出")
    ap = alpha.load()
    farthest = 0.0
    for y in range(432):
        for x in range(432):
            if ap[x, y] > 16:
                farthest = max(farthest, ((x - 215.5) ** 2 + (y - 215.5) ** 2) ** 0.5)
    check(0 < farthest <= 132.0, f"前景墨迹落在 66dp 安全圆内（最远 {farthest:.1f}px ≤ 132px）")

    bg = png(drawable / "ic_launcher_background.png")
    check(bg.size == (432, 432) and bg.mode == "RGB", "自适应背景 432×432 RGB")
    check(bg.getpixel((0, 0)) != bg.getpixel((216, 216)), "自适应背景是暖墨渐变而非纯色占位")
    mono = png(drawable / "ic_launcher_monochrome.png")
    check(mono.size == (432, 432) and mono.mode == "RGBA", "主题图标单色层 432×432 RGBA")
    hist = mono.getchannel("A").histogram()
    mono_values = {i for i, count in enumerate(hist) if count}
    check(mono_values == {0, 255}, "主题图标层 alpha 只有透明/实色，系统着色不出现半透明灰线")


def check_built_app(app: Path) -> None:
    print(f"构建产物 {app}")
    info = plistlib.loads((app / "Info.plist").read_bytes())
    ipad = info.get("CFBundleIcons~ipad", {}).get("CFBundlePrimaryIcon", {})
    check(ipad.get("CFBundleIconName") == "AppIcon", "合并进 Info.plist 的 CFBundleIconName = AppIcon")
    files = ipad.get("CFBundleIconFiles") or []
    matched = []
    for base in files:
        variants = sorted(app.glob(base + "*.png"))
        matched.append(variants[0].name if variants else "")
    check(len(files) >= 2 and all(matched), f"iPad 图标文件均存在：{', '.join(matched)}")
    check((app / "Assets.car").stat().st_size > 100_000, "Assets.car 已生成且非空")

    raw = subprocess.run(["xcrun", "assetutil", "--info", str(app / "Assets.car")],
                         check=True, capture_output=True, text=True).stdout
    entries = json.loads(raw)
    icons = [e for e in entries if e.get("AssetType") == "Icon Image" and e.get("Name") == "AppIcon"
             and e.get("PixelWidth") == 1024 and e.get("PixelHeight") == 1024]
    check(len(icons) == 1, "Assets.car 内有 pad/1024 的 AppIcon 图标项")
    logos = [e for e in entries if e.get("AssetType") == "Image" and e.get("Name") == "LaunchLogo"]
    check(len(logos) == 6, "Assets.car 内有 LaunchLogo 的 6 个切片（浅/深 × 1x/2x/3x）")
    dark_logos = [e for e in logos if e.get("Appearance") == "UIAppearanceDark"]
    check(len(dark_logos) == 3, "Assets.car 里深色 LaunchLogo 走 UIAppearanceDark 变体")
    colors = [e for e in entries if e.get("Name") == "LaunchBackground"]
    check(len(colors) == 2 and any(e.get("Appearance") == "UIAppearanceDark" for e in colors),
          "Assets.car 里 LaunchBackground 有普通+深色变体")


def main() -> int:
    check_sources()
    check_android_sources()
    if len(sys.argv) > 1:
        check_built_app(Path(sys.argv[1]))
    print("PASS" if failures == 0 else f"FAIL: {failures} 项")
    return 0 if failures == 0 else 1


if __name__ == "__main__":
    raise SystemExit(main())
