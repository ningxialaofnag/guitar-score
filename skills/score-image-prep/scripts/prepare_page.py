#!/usr/bin/env python3
"""S1 修图入口（V21-101）：PDF/PNG/JPEG -> PageManifest + 无损系统裁图。

真正的几何/质量/去斜/切行算法只有一份：:core:recognition 的 S1PagePreprocessor。
本脚本只定位 JVM 宿主并原样传递参数；不复制算法、不修改原文件。
"""
from __future__ import annotations

import argparse
import os
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
INSTALLED = ROOT / "tools" / "recognition-cli" / "build" / "install" / "recognition-cli" / "bin" / "recognition-cli"


def _jdk_env() -> dict[str, str]:
    env = dict(os.environ)
    if env.get("JAVA_HOME") and (Path(env["JAVA_HOME"]) / "bin" / "java").exists():
        return env
    candidates: list[Path] = []
    try:
        out = subprocess.run(["/usr/libexec/java_home"], capture_output=True, text=True)
        if out.returncode == 0 and out.stdout.strip():
            candidates.append(Path(out.stdout.strip()))
    except OSError:
        pass
    for pattern in ("tools/jdk*/Contents/Home", "Library/Java/JavaVirtualMachines/*/Contents/Home",
                    ".sdkman/candidates/java/current", "/opt/homebrew/opt/openjdk*/libexec/openjdk.jdk/Contents/Home"):
        candidates.extend(Path.home().glob(pattern) if not pattern.startswith("/") else Path("/").glob(pattern.lstrip("/")))
    for home in candidates:
        if (home / "bin" / "java").exists():
            env["JAVA_HOME"] = str(home)
            break
    return env


def _cli() -> Path:
    override = os.environ.get("RECOGNITION_CLI")
    if override:
        p = Path(override)
        if not p.exists():
            raise SystemExit(f"RECOGNITION_CLI 指向不存在的程序：{p}")
        return p
    if INSTALLED.exists():
        return INSTALLED
    gradlew = ROOT / "gradlew"
    if not gradlew.exists():
        raise SystemExit(f"找不到宿主 CLI，也找不到 {gradlew}。请安装 JDK 17+ 并运行 ./gradlew :tools:recognition-cli:installDist")
    print("首次运行：构建 recognition-cli（仅 JVM 宿主，不联网解码）…", file=sys.stderr)
    r = subprocess.run([str(gradlew), ":tools:recognition-cli:installDist", "--console=plain"], cwd=ROOT, env=_jdk_env())
    if r.returncode != 0 or not INSTALLED.exists():
        raise SystemExit("构建 recognition-cli 失败；请确认 JAVA_HOME 指向 JDK 17+")
    return INSTALLED


def main() -> int:
    ap = argparse.ArgumentParser(
        prog="prepare_page.py",
        description="v2.1 S1：PDF/PNG/JPEG 质量检查、去斜、切五线谱系统并写 PageManifest（不调模型、不改原图）。",
    )
    ap.add_argument("input_pos", nargs="?", help="输入 PDF / PNG / JPEG 路径（位置参数）")
    ap.add_argument("-i", "--input", dest="input_opt", help="输入 PDF / PNG / JPEG 路径")
    ap.add_argument("-o", "--output-dir", required=True, help="产物根目录；拒绝覆盖同版本旧产物")
    ap.add_argument("--page", type=int, default=None, help="PDF 页码（从 1 起，默认第 1 页）")
    ap.add_argument("--all-pages", action="store_true", help="处理 PDF 全部页（单张图片不接受）")
    ap.add_argument("--dpi", type=float, default=None, help="PDF 渲染 DPI（默认 600）；图片可显式指定预计 DPI")
    ns = ap.parse_args()
    if ns.input_pos and ns.input_opt:
        ap.error("输入路径只写一次（位置参数或 --input）")
    raw_input = ns.input_opt or ns.input_pos
    if not raw_input:
        ap.error("缺少输入路径（位置参数或 --input）")
    src = Path(raw_input).expanduser().resolve()
    if not src.is_file():
        ap.error(f"输入不存在或不是文件：{src}")
    if src.suffix.lower() not in {".pdf", ".png", ".jpg", ".jpeg"}:
        ap.error("仅支持 PDF / PNG / JPEG")
    if ns.page is not None and ns.page < 1:
        ap.error("--page 从 1 起")
    if ns.page is not None and ns.all_pages:
        ap.error("--page 与 --all-pages 只能选一个")
    if ns.dpi is not None and ns.dpi <= 0:
        ap.error("--dpi 必须为正数")
    cmd = [str(_cli()), "prepare", "--input", str(src), "--output-dir", str(Path(ns.output_dir).expanduser().resolve())]
    if ns.page is not None:
        cmd += ["--page", str(ns.page)]
    if ns.all_pages:
        cmd += ["--all-pages"]
    if ns.dpi is not None:
        cmd += ["--dpi", str(ns.dpi)]
    return subprocess.run(cmd, env=_jdk_env()).returncode


if __name__ == "__main__":
    raise SystemExit(main())
