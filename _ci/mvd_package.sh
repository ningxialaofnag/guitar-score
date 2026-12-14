#!/usr/bin/env bash
# 打 MVD 包（T-0404）：模拟器 release 包 → dist/mvd/*.zip + sha256 + manifest。
#
#   bash _ci/mvd_package.sh              # 要求工作区干净（干净树才可复现）
#   ALLOW_DIRTY=1 bash _ci/mvd_package.sh
#   SKIP_BUILD=1 bash _ci/mvd_package.sh # 复用 ios/build/GuitarScore-release.app
#
# 只做模拟器包（iosSimulatorArm64）。真机签名/归档是 T-0603 的活，这里不伪造。
# 检查 N-29：安装包 ≤120 MB、单曲 ≤2 MB；超预算直接失败（不写 manifest）。
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)
export JAVA_HOME=${JAVA_HOME:-$(bash _ci/jdk-home.sh)}

if [ "${ALLOW_DIRTY:-0}" != "1" ]; then
  if [ -n "$(git status --porcelain)" ]; then
    echo "✗ 工作区不干净：MVD 包必须能追到某个提交。先提交，或 ALLOW_DIRTY=1。" >&2
    git status --short >&2
    exit 1
  fi
fi

if [ "${SKIP_BUILD:-0}" != "1" ]; then
  echo "── 构建模拟器 release 包（MODE=release bash ios/build_app.sh）"
  MODE=release bash ios/build_app.sh
fi

python3 - "$ROOT" <<'PY'
import datetime
import hashlib
import json
import os
import plistlib
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(sys.argv[1])
APP = ROOT / "ios/build/GuitarScore-release.app"
OUT = ROOT / "dist/mvd"
LIMIT_PACKAGE = 120_000_000  # N-29：安装包 ≤120 MB
LIMIT_SCORE = 2_000_000      # N-29：单曲 ≤2 MB


def git(*args):
    r = subprocess.run(["git", "-C", str(ROOT), *args], capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit(f"git {' '.join(args)} 失败：{r.stderr.strip()}")
    return r.stdout.strip()


if not APP.is_dir():
    raise SystemExit(f"缺少 {APP}：先跑 MODE=release bash ios/build_app.sh")

plist = plistlib.loads((APP / "Info.plist").read_bytes())
version = plist.get("CFBundleShortVersionString", "0.0.0")
bundle_id = plist.get("CFBundleIdentifier", "?")
commit = git("rev-parse", "HEAD")
branch = git("rev-parse", "--abbrev-ref", "HEAD")
dirty = bool(git("status", "--porcelain"))
short = commit[:7]

files = []
total = 0
for dp, dns, fn in os.walk(APP):
    dns.sort()
    for f in sorted(fn):
        p = Path(dp) / f
        files.append(p)
        total += p.stat().st_size

scores = []
for p in sorted((ROOT / "core-test/golden/scores").glob("*.musicxml")):
    b = p.stat().st_size
    scores.append({"id": p.stem, "file": p.name, "bytes": b})
    if b > LIMIT_SCORE:
        raise SystemExit(f"单曲超过 2 MB：{p.name} = {b} B（N-29）")

if total > LIMIT_PACKAGE:
    raise SystemExit(f"安装包超过 120 MB：{total} B（N-29）")

OUT.mkdir(parents=True, exist_ok=True)
archive = OUT / f"GuitarScore-{version}-mvd-{short}.zip"
if archive.exists():
    archive.unlink()

# 用 Python zipfile 打包，保留可执行位（ditto 会带 AppleDouble 元数据）
with zipfile.ZipFile(archive, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as zf:
    for p in files:
        arc = f"{APP.name}/{p.relative_to(APP).as_posix()}"
        zf.write(p, arc)


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


archive_bytes = archive.stat().st_size
if archive_bytes > LIMIT_PACKAGE:
    raise SystemExit(f"压缩包超过 120 MB：{archive_bytes} B（N-29）")

manifest = {
    "schema": "guitar-score/mvd-package/1",
    "name": "GuitarScore",
    "version": version,
    "bundle_id": bundle_id,
    "platform": "ios-simulator-arm64 (iPad)",
    "mode": "release",
    "git": {"commit": commit, "branch": branch, "dirty": dirty},
    "built_at": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "app": {
        "path": str(APP.relative_to(ROOT)),
        "bytes": total,
        "files": len(files),
        "sha256_of_binary": sha256(APP / "GuitarScore"),
    },
    "archive": {
        "path": str(archive.relative_to(ROOT)),
        "bytes": archive_bytes,
        "sha256": sha256(archive),
    },
    "scores": scores,
    "features": [
        "library",
        "musicxml-import",
        "reader",
        "fingering-edit-with-lock",
        "playback-with-cursor",
        "performance-mode",
        "annotation",
    ],
    "limitations": [
        "模拟器 arm64 包；真机安装需要 Apple 开发者签名（T-0603）",
        "没有安卓/鸿蒙外壳（T-0601 等）",
        "性能数字来自本机 JVM/模拟器，目标真机未复核",
    ],
    "performance_report": "docs/handoff/mvd.md",
    "budgets": {
        "install_package_max_bytes": LIMIT_PACKAGE,
        "single_score_max_bytes": LIMIT_SCORE,
    },
}
manifest_path = OUT / "manifest.json"
manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
(OUT / (archive.name + ".sha256")).write_text(f"{manifest['archive']['sha256']}  {archive.name}\n", encoding="utf-8")

print()
print("── MVD 包")
print(f"  提交      {commit}（{branch}，dirty={dirty}）")
print(f"  应用      {APP.relative_to(ROOT)}：{total / 1e6:.1f} MB / {len(files)} 个文件")
print(f"  压缩包    {archive.relative_to(ROOT)}：{archive_bytes / 1e6:.1f} MB")
print(f"  sha256    {manifest['archive']['sha256']}")
print(f"  manifest  {manifest_path.relative_to(ROOT)}")
print()
print("安装到已启动的模拟器：")
print(f"  xcrun simctl install booted \"{APP}\"")
print("  xcrun simctl launch booted com.guitarscore.app --open sor-op60-no1-c-major")
PY
