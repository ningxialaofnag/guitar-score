#!/usr/bin/env bash
# 回滚演练（T-0603）：在已启动的 iPad 模拟器上依次
#   安装「上一版」基线包 → 验证启动/二进制哈希
#   → 安装当前试用包（候选）→ 验证启动/二进制哈希
#   → 回滚到基线包 → 再验证二进制哈希与进程存活
# 证据写入 docs/handoff/trial-rollback.json 与 docs/handoff/assets/trial-*.png。
#
#   bash _ci/rollback_drill.sh
#   PREVIOUS_ZIP=dist/mvd/xxx.zip PREVIOUS_SHA256=<binary sha> bash _ci/rollback_drill.sh
#   SKIP_BUILD=1 bash _ci/rollback_drill.sh   # 不重新打候选包，复用 dist/trial/LATEST.json
#
# 需要一个已启动的模拟器（xcrun simctl list devices booted 非空）和一个已有基线包：
# 默认用 dist/mvd/manifest.json 里的模拟器包（T-0404 的 MVD 包）；如果不存在，先跑
#   ALLOW_DIRTY=1 bash _ci/mvd_package.sh
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)
export JAVA_HOME=${JAVA_HOME:-$(bash _ci/jdk-home.sh)}

if [ "${SKIP_BUILD:-0}" != "1" ]; then
  bash _ci/trial_package.sh
fi

if [ ! -f dist/trial/LATEST.json ]; then
  echo "缺少 dist/trial/LATEST.json：先跑 bash _ci/trial_package.sh" >&2
  exit 1
fi

python3 - "$ROOT" <<'PY'
import datetime
import hashlib
import json
import os
import plistlib
import re
import shutil
import subprocess
import sys
import tempfile
import time
import zipfile
from pathlib import Path

ROOT = Path(sys.argv[1])
BUNDLE = "com.guitarscore.app"
OPEN_ARG = "--open"
OPEN_SCORE = "sor-op60-no1-c-major"


def run(cmd, check=False):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if check and r.returncode != 0:
        raise SystemExit(f"命令失败：{' '.join(cmd)}\n{r.stdout}\n{r.stderr}")
    return r.returncode, (r.stdout + r.stderr).strip()


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def booted_device():
    rc, out = run(["xcrun", "simctl", "list", "devices", "booted"])
    for line in out.splitlines():
        m = re.match(r"\s*(.+?) \(([0-9A-F-]{36})\) \(Booted\)", line)
        if m:
            return m.group(2), m.group(1)
    raise SystemExit("没有已启动的模拟器：先 `xcrun simctl boot '<iPad 名称>'` 并等它启动完成")


# ── 选基线包与候选包 ─────────────────────────────────────────
latest = json.loads((ROOT / "dist/trial/LATEST.json").read_text(encoding="utf-8"))
cand_manifest_path = ROOT / latest["manifest"]
cand = json.loads(cand_manifest_path.read_text(encoding="utf-8"))
cand_zip = ROOT / cand["simulator"]["archive"]["path"]
cand_bin_sha = cand["simulator"]["binary_sha256"]

prev_zip_env = os.environ.get("PREVIOUS_ZIP")
prev_sha_env = os.environ.get("PREVIOUS_SHA256")
if prev_zip_env:
    prev_zip = Path(prev_zip_env)
    if not prev_zip.is_absolute():
        prev_zip = ROOT / prev_zip
    if not prev_sha_env:
        raise SystemExit("指定了 PREVIOUS_ZIP 时必须同时给 PREVIOUS_SHA256（基线应用二进制哈希）")
    prev_bin_sha = prev_sha_env
    prev_label = prev_zip.name
else:
    mvd = ROOT / "dist/mvd/manifest.json"
    if not mvd.exists():
        raise SystemExit("没有基线包：先跑 ALLOW_DIRTY=1 bash _ci/mvd_package.sh，或设置 PREVIOUS_ZIP/PREVIOUS_SHA256")
    m = json.loads(mvd.read_text(encoding="utf-8"))
    prev_zip = ROOT / m["archive"]["path"]
    prev_bin_sha = m["app"]["sha256_of_binary"]
    prev_label = f"mvd:{m['git']['commit'][:7]}"

if not prev_zip.exists():
    raise SystemExit(f"基线包不存在：{prev_zip}")
if cand_zip.resolve() == prev_zip.resolve():
    raise SystemExit("候选包与基线包是同一个文件，回滚演练无意义")
if cand_bin_sha == prev_bin_sha:
    raise SystemExit("候选与基线二进制哈希相同，回滚演练无意义（重新构建候选包）")

udid, device_name = booted_device()
print(f"模拟器：{device_name} ({udid})")


def extract_app(zip_path):
    tmp = Path(tempfile.mkdtemp(prefix="trial-drill-"))
    with zipfile.ZipFile(zip_path) as zf:
        zf.extractall(tmp)
    apps = list(tmp.rglob("*.app"))
    if not apps:
        raise SystemExit(f"{zip_path} 里没有 .app")
    return tmp, apps[0]


def install_and_verify(zip_path, expected_sha, label, screenshot=None):
    """安装 → 启动 → 等 3 秒 → 校验进程存活与安装后二进制哈希。"""
    tmp, app = extract_app(zip_path)
    try:
        run(["xcrun", "simctl", "terminate", udid, BUNDLE])
        run(["xcrun", "simctl", "uninstall", udid, BUNDLE])
        rc, out = run(["xcrun", "simctl", "install", udid, str(app)])
        if rc != 0:
            raise SystemExit(f"安装失败（{label}）：{out}")
        rc, out = run(["xcrun", "simctl", "launch", udid, BUNDLE, OPEN_ARG, OPEN_SCORE])
        if rc != 0:
            raise SystemExit(f"启动失败（{label}）：{out}")
        m = re.search(r":\s*(\d+)\s*$", out)
        pid = int(m.group(1)) if m else None
        time.sleep(3)
        alive = False
        if pid:
            try:
                os.kill(pid, 0)
                rc_ps, ps_out = run(["ps", "-p", str(pid), "-o", "comm="])
                alive = rc_ps == 0 and "GuitarScore" in ps_out
            except OSError:
                alive = False
        rc_c, container = run(["xcrun", "simctl", "get_app_container", udid, BUNDLE])
        if rc_c != 0:
            raise SystemExit(f"取不到安装容器（{label}）：{container}")
        container = container.strip().splitlines()[-1]
        installed_bin = Path(container) / "GuitarScore"
        installed_sha = sha256(installed_bin)
        plist = plistlib.loads((Path(container) / "Info.plist").read_bytes())
        shot_rel = None
        if screenshot:
            shot = ROOT / "docs/handoff/assets" / screenshot
            shot.parent.mkdir(parents=True, exist_ok=True)
            rc_s, s_out = run(["xcrun", "simctl", "io", udid, "screenshot", str(shot)])
            if rc_s != 0:
                raise SystemExit(f"截图失败：{s_out}")
            shot_rel = str(shot.relative_to(ROOT))
        ok = alive and installed_sha == expected_sha
        step = {
            "label": label,
            "package": str(zip_path.relative_to(ROOT)) if zip_path.is_relative_to(ROOT) else str(zip_path),
            "package_sha256": sha256(zip_path),
            "expected_binary_sha256": expected_sha,
            "installed_binary_sha256": installed_sha,
            "binary_matches": installed_sha == expected_sha,
            "launch_pid": pid,
            "process_alive_after_3s": alive,
            "version": plist.get("CFBundleShortVersionString"),
            "screenshot": shot_rel,
            "ok": ok,
        }
        print(f"  [{label}] 哈希一致={step['binary_matches']} 进程存活={alive} 版本={step['version']}")
        if not ok:
            raise SystemExit(f"步骤失败（{label}）：{json.dumps(step, ensure_ascii=False)}")
        return step
    finally:
        shutil.rmtree(tmp, ignore_errors=True)


steps = []
steps.append(install_and_verify(prev_zip, prev_bin_sha, f"baseline({prev_label})"))
steps.append(install_and_verify(cand_zip, cand_bin_sha, "candidate", "trial-candidate.png"))
steps.append(install_and_verify(prev_zip, prev_bin_sha, "rolled_back", "trial-rollback.png"))

report = {
    "schema": "guitar-score/rollback-drill/1",
    "performed_at": datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "device": {"name": device_name, "udid": udid, "platform": "ios-simulator-arm64"},
    "baseline": {
        "label": prev_label,
        "git": cand.get("git") if prev_label.startswith("trial") else None,
        "package": str(prev_zip.relative_to(ROOT)),
        "binary_sha256": prev_bin_sha,
    },
    "candidate": {
        "git": cand.get("git"),
        "package": str(cand_zip.relative_to(ROOT)),
        "binary_sha256": cand_bin_sha,
    },
    "steps": steps,
    "result": "pass" if all(s["ok"] for s in steps) else "fail",
    "note": "回滚 = 卸载候选包后重装基线包，校验安装后的二进制 SHA-256 与启动进程存活；真机流程相同但需重新签名。",
}
out_path = ROOT / "docs/handoff/trial-rollback.json"
out_path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(f"── 回滚演练 PASS → {out_path.relative_to(ROOT)}")
PY
