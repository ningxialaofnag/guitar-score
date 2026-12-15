#!/usr/bin/env bash
# T-0303 / T-0007 / T-0603：用 Xcode 自动签名，把真机包安装到已连接的 iPad。
#
# 前提（一次性，需要用户本人在 Xcode 里完成，本脚本不碰密码）：
#   1. Xcode → Settings → Accounts → "+" → 登录 Apple ID（生成 Personal Team，免费，签名 7 天有效）。
#   2. iPad 用能传数据的 USB 线连本机，解锁并「信任此电脑」。
#   3. iPad「设置 → 隐私与安全性 → 开发者模式」打开并重启（iOS 16+）。
# 用法：
#   bash ios/sign_and_install.sh                  # 自动取 Team ID 与唯一已连接真机
#   TEAM_ID=XXXXXXXXXX bash ios/sign_and_install.sh
#   bash ios/sign_and_install.sh <设备 UDID>
# Team ID 取环境变量 → ~/.config/guitar-score/team_id → 本机唯一的「Apple Development」证书。
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)

TEAM_ID=${TEAM_ID:-$(cat "$HOME/.config/guitar-score/team_id" 2>/dev/null || true)}
if [ -z "$TEAM_ID" ]; then
  # 证书 Common Name 形如 "Apple Development: name (TEAMID)"；多于一个时让用户显式给。
  ids=$(security find-identity -v -p codesigning 2>/dev/null | grep -c "Apple Development" || true)
  if [ "${ids:-0}" = "1" ]; then
    TEAM_ID=$(security find-identity -v -p codesigning 2>/dev/null | grep "Apple Development" \
      | sed -E 's/.*\(([A-Z0-9]+)\)".*/\1/' | head -1)
  fi
fi
if [ -z "$TEAM_ID" ]; then
  echo "没有可用的 Apple Development 签名身份。请先在 Xcode → Settings → Accounts 登录 Apple ID。" >&2
  echo "（已有多个证书时请显式传 TEAM_ID=<10 位 Team ID>）" >&2
  exit 2
fi

UDID=${1:-${DEVICE_UDID:-}}
if [ -z "$UDID" ]; then
  # 只认真机：simulated 条目来自模拟器，不能当安装目标。
  UDID=$(xcrun devicectl list devices --json-output /tmp/guitarscore-devices.json >/dev/null 2>&1 || true
    python3 - <<'PY'
import json
try:
    d = json.load(open('/tmp/guitarscore-devices.json'))
except Exception:
    print('')
    raise SystemExit
phys = []
for x in d.get('result', {}).get('devices', []):
    p = x.get('properties', {})
    h = p.get('hardware', {})
    c = p.get('connection', {})
    if h.get('reality') == 'simulated':
        continue
    if c.get('pairingState') != 'paired':
        continue
    phys.append(x.get('identifier', ''))
print(phys[0] if len(phys) == 1 else '')
PY
  )
fi
if [ -z "$UDID" ]; then
  echo "没有找到唯一已连接并被信任的 iPad。请插上 USB、解锁、点「信任此电脑」，再列出设备：" >&2
  echo "  xcrun devicectl list devices" >&2
  exit 2
fi

echo "Team ID：$TEAM_ID"
echo "设备 UDID：$UDID"
BUNDLE_ID=${BUNDLE_ID:-com.guitarscore.app}
echo "Bundle ID：${BUNDLE_ID}（免费 Team 若报标识符不可用，可 BUNDLE_ID=com.<你的名字>.guitarscore 重跑）"
echo "开始签名构建（Xcode 自动创建/更新免费描述文件；首次会编译 Kotlin framework，几分钟）…"

set +e
xcodebuild -project ios/xcode/GuitarScore.xcodeproj \
  -scheme GuitarScore -configuration Release \
  -destination "platform=iOS,id=$UDID" \
  -derivedDataPath "$HOME/Library/Developer/Xcode/DerivedData/GuitarScore-xcode" \
  -allowProvisioningUpdates -allowProvisioningDeviceRegistration \
  DEVELOPMENT_TEAM="$TEAM_ID" PRODUCT_BUNDLE_IDENTIFIER="$BUNDLE_ID" \
  build > ios/build/sign-and-install.log 2>&1
status=$?
set -e
if [ $status -ne 0 ]; then
  echo "xcodebuild 失败，末尾日志：" >&2
  tail -25 ios/build/sign-and-install.log >&2
  echo "完整日志：ios/build/sign-and-install.log" >&2
  exit $status
fi

APP="$HOME/Library/Developer/Xcode/DerivedData/GuitarScore-xcode/Build/Products/Release-iphoneos/GuitarScore.app"
[ -d "$APP" ] || { echo "构建成功但找不到 $APP" >&2; exit 1; }

echo "安装到 iPad…"
xcrun devicectl device install app --device "$UDID" "$APP"
echo "启动 GuitarScore…"
launch_log=/tmp/guitarscore-launch.log
if xcrun devicectl device process launch --device "$UDID" "$BUNDLE_ID" >"$launch_log" 2>&1; then
  echo "完成。真机上的构建已签名，免费账号 7 天后需重新运行本脚本。"
else
  if grep -q "profile has not been explicitly trusted" "$launch_log"; then
    # 免费 Personal Team 的首次安装：系统要求用户在设备上手动信任开发者证书，
    # Mac 侧无法代劳（不是签名或安装失败）。
    echo "已安装，但首次启动被 iOS 拦下：开发者证书尚未信任。"
    echo "请在 iPad 上：设置 → 通用 → VPN 与设备管理 → \"Apple Development: …\" → 信任，"
    echo "然后从主屏幕打开 GuitarScore。之后每次重装 7 天内无需重复信任。"
    exit 0
  fi
  echo "已安装，但启动失败，日志：" >&2
  tail -15 "$launch_log" >&2
  exit 1
fi
