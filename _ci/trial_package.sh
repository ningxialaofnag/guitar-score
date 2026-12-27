#!/usr/bin/env bash
# 打试用包（T-0603）：模拟器 release 包 + 真机未签名 IPA + manifest + sha256。
#
#   bash _ci/trial_package.sh               # 重建两个 release 包后打包（工作区须干净）
#   ALLOW_DIRTY=1 bash _ci/trial_package.sh # 允许携带未提交改动（manifest 会记 dirty=true）
#   SKIP_BUILD=1 bash _ci/trial_package.sh  # 复用 ios/build 下已建好的 release .app
#
# 产物在 dist/trial/（.gitignore 忽略二进制）：
#   GuitarScore-<ver>-trial-<short>-simulator.zip           模拟器包（已 ad-hoc 签名）
#   GuitarScore-<ver>-trial-<short>-device-unsigned.ipa     真机 arm64 包（**未签名**，需 Apple 开发者证书重签）
#   GuitarScore-<ver>-trial-<short>.manifest.json           提交/哈希/检查结果
#   LATEST.json                                             指向本次 manifest（rollback_drill.sh 用）
#
# 没有任何 Apple 开发者证书时**不会伪造签名**：真机包只产出未签名 IPA，分发方式见 docs/handoff/trial.md。
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)
export JAVA_HOME=${JAVA_HOME:-$(bash _ci/jdk-home.sh)}

if [ "${ALLOW_DIRTY:-0}" != "1" ]; then
  if [ -n "$(git status --porcelain)" ]; then
    echo "✗ 工作区不干净：试用包必须能追到某个提交。先提交，或 ALLOW_DIRTY=1。" >&2
    git status --short >&2
    exit 1
  fi
fi

if [ "${SKIP_BUILD:-0}" != "1" ]; then
  echo "── 构建模拟器 release 包"
  MODE=release bash ios/build_app.sh >/dev/null
  echo "── 构建真机 arm64 release 包（未签名）"
  MODE=release DEVICE=1 bash ios/build_app.sh >/dev/null
fi

python3 - "$ROOT" <<'PY'
import datetime
import hashlib
import json
import os
import plistlib
import shutil
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(sys.argv[1])
SIM_APP = ROOT / "ios/build/GuitarScore-release.app"
DEV_APP = ROOT / "ios/build/GuitarScore-release-device.app"
OUT = ROOT / "dist/trial"
LIMIT = 120_000_000  # N-29：安装包 ≤120 MB


def git(*args):
    r = subprocess.run(["git", "-C", str(ROOT), *args], capture_output=True, text=True)
    if r.returncode != 0:
        raise SystemExit(f"git {' '.join(args)} 失败：{r.stderr.strip()}")
    return r.stdout.strip()


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def run(*args):
    r = subprocess.run(args, capture_output=True, text=True)
    return r.returncode, (r.stdout + r.stderr).strip()


for app in (SIM_APP, DEV_APP):
    if not app.is_dir():
        raise SystemExit(f"缺少 {app}：先跑 MODE=release [DEVICE=1] bash ios/build_app.sh")

commit = git("rev-parse", "HEAD")
branch = git("rev-parse", "--abbrev-ref", "HEAD")
dirty = bool(git("status", "--porcelain"))
short = commit[:7]
sim_plist = plistlib.loads((SIM_APP / "Info.plist").read_bytes())
dev_plist = plistlib.loads((DEV_APP / "Info.plist").read_bytes())
version = sim_plist.get("CFBundleShortVersionString", "0.0.0")
bundle_id = sim_plist.get("CFBundleIdentifier", "?")
name = f"GuitarScore-{version}-trial-{short}"

OUT.mkdir(parents=True, exist_ok=True)

# ── 真机包静态检查 ───────────────────────────────────────────
dev_bin = DEV_APP / "GuitarScore"
rc_arch, arch_out = run("lipo", "-archs", str(dev_bin))
if rc_arch != 0 or arch_out.strip() != "arm64":
    raise SystemExit(f"真机二进制架构不对：{arch_out}")

if dev_plist.get("CFBundleSupportedPlatforms") != ["iPhoneOS"] or dev_plist.get("DTPlatformName") != "iphoneos":
    raise SystemExit("真机 Info.plist 平台字段不对（应为 iPhoneOS/iphoneos）")
if sim_plist.get("CFBundleSupportedPlatforms") != ["iPhoneSimulator"]:
    raise SystemExit("模拟器 Info.plist 平台字段不对（应为 iPhoneSimulator）")

rc_link, link_out = run("otool", "-L", str(dev_bin))
allowed_prefix = ("/usr/lib/", "/System/Library/")
foreign = []
for line in link_out.splitlines()[1:]:
    lib = line.strip().split(" (", 1)[0]
    if lib and not lib.startswith(allowed_prefix):
        foreign.append(lib)
if foreign:
    raise SystemExit(f"真机二进制引用了非系统动态库（会装不上）：{foreign}")

rc_sig, sig_out = run("codesign", "-dv", "--verbose=2", str(DEV_APP))
device_signed = rc_sig == 0
if device_signed:
    raise SystemExit("真机包不应带签名：本机没有 Apple 开发者证书，脚本不代签。")

# ── 打包 ────────────────────────────────────────────────────
def zip_app(app, archive, arc_root):
    files = []
    total = 0
    for dp, dns, fn in os.walk(app):
        dns.sort()
        for f in sorted(fn):
            p = Path(dp) / f
            files.append(p)
            total += p.stat().st_size
    if total > LIMIT:
        raise SystemExit(f"应用超过 120 MB：{total} B（N-29）")
    if archive.exists():
        archive.unlink()
    with zipfile.ZipFile(archive, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as zf:
        for p in files:
            zf.write(p, f"{arc_root}/{p.relative_to(app).as_posix()}")
    return files, total


sim_zip = OUT / f"{name}-simulator.zip"
sim_files, sim_total = zip_app(SIM_APP, sim_zip, SIM_APP.name)
ipa = OUT / f"{name}-device-unsigned.ipa"
# IPA 规范：Payload/<App>.app，压缩时 app 目录名统一为 GuitarScore.app
dev_files = []
dev_total = 0
for dp, dns, fn in os.walk(DEV_APP):
    dns.sort()
    for f in sorted(fn):
        p = Path(dp) / f
        dev_files.append((p, p.relative_to(DEV_APP).as_posix()))
        dev_total += p.stat().st_size
if dev_total > LIMIT:
    raise SystemExit(f"真机应用超过 120 MB：{dev_total} B（N-29）")
if ipa.exists():
    ipa.unlink()
with zipfile.ZipFile(ipa, "w", compression=zipfile.ZIP_DEFLATED, compresslevel=6) as zf:
    for p, rel in dev_files:
        zf.write(p, f"Payload/GuitarScore.app/{rel}")


def archive_info(path, files, app_bytes):
    b = path.stat().st_size
    if b > LIMIT:
        raise SystemExit(f"压缩包超过 120 MB：{path.name} = {b} B（N-29）")
    checksum = sha256(path)
    (path.parent / (path.name + ".sha256")).write_text(f"{checksum}  {path.name}\n", encoding="utf-8")
    return {
        "path": str(path.relative_to(ROOT)),
        "bytes": b,
        "sha256": checksum,
        "app_bytes": app_bytes,
        "files": len(files),
    }


manifest = {
    "schema": "guitar-score/trial-package/1",
    "name": "GuitarScore",
    "version": version,
    "bundle_id": bundle_id,
    "git": {"commit": commit, "branch": branch, "dirty": dirty},
    "built_at": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "simulator": {
        "platform": "ios-simulator-arm64 (iPad)",
        "archive": archive_info(sim_zip, sim_files, sim_total),
        "binary_sha256": sha256(SIM_APP / "GuitarScore"),
        "signed": True,
    },
    "device": {
        "platform": "ios-arm64 (iPad), unsigned",
        "archive": archive_info(ipa, dev_files, dev_total),
        "binary_sha256": sha256(dev_bin),
        "signed": False,
        "signing_note": "未签名：需 Apple 开发者证书以 Xcode 归档或重签工具签名后才能安装。",
    },
    "checks": {
        "device_arch": arch_out.strip(),
        "device_plist_platform": "iPhoneOS",
        "device_non_system_dylibs": foreign,
        "device_codesign_rc": rc_sig,
        "package_limit_bytes": LIMIT,
        "package_limit_ok": True,
    },
    "rollback": {
        "previous_trial_manifest": "LATEST.json（安装新包前先保存；回滚用 install 旧包 + 旧二进制哈希核对）",
        "drill": "bash _ci/rollback_drill.sh",
        "instructions": "docs/handoff/trial.md",
    },
    "docs": "docs/handoff/trial.md",
}
manifest_path = OUT / f"{name}.manifest.json"
manifest_path.write_text(json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
latest_before = None
latest = OUT / "LATEST.json"
if latest.exists():
    latest_before = json.loads(latest.read_text(encoding="utf-8"))
    prev = latest_before.get("manifest")
    if prev:
        prev_path = OUT / Path(prev).name
        if prev_path.exists():
            shutil.copyfile(prev_path, OUT / "PREVIOUS.json")
latest.write_text(json.dumps({
    "manifest": str(manifest_path.relative_to(ROOT)),
    "written_at": manifest["built_at"],
    "previous": latest_before,
}, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

print()
print("── 试用包")
print(f"  提交      {commit}（{branch}，dirty={dirty}）")
print(f"  版本      {version}  {bundle_id}")
print(f"  模拟器包  {sim_zip.relative_to(ROOT)}：{sim_zip.stat().st_size / 1e6:.1f} MB  sha256 {sha256(sim_zip)}")
print(f"  真机 IPA  {ipa.relative_to(ROOT)}：{ipa.stat().st_size / 1e6:.1f} MB  sha256 {sha256(ipa)}（未签名）")
print(f"  manifest  {manifest_path.relative_to(ROOT)}")
print(f"  检查      架构=arm64 / 平台=iPhoneOS / 非系统动态库=0 / 未签名（codesign rc={rc_sig}）")
print()
print("下一步：")
print("  模拟器试装：bash _ci/rollback_drill.sh（会做一次安装→升级→回滚演练）")
print("  查看说明：  docs/handoff/trial.md")
PY
