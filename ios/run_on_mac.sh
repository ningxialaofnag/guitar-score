#!/usr/bin/env bash
# T-0303 / T-0007：在 Apple 芯片 Mac 上按 "Designed for iPad" 方式运行同一个 iPad 应用。
#
# 前置（与真机签名共用，需要用户本人在 Xcode 里完成）：
#   Xcode → Settings → Accounts → 登录 Apple ID，生成 Team；
#   该 Team 必须能把本机 Mac 作为设备签发描述文件（由 -allowProvisioningDeviceRegistration 自动注册）。
# 用法：
#   bash ios/run_on_mac.sh
#   TEAM_ID=XXXXXXXXXX bash ios/run_on_mac.sh
# 说明：
#   - 目标 'platform=macOS,arch=arm64,variant=Designed for iPad' 产出的仍是 iphoneos arm64 包；
#     macOS 只启动带 Team 描述文件、包含本机 Mac 的包。未签名/ad-hoc 包直接 open 会报
#     「incorrect executable format」或 -10673（2026-12-15 实测，见 device-signing.md §6）。
#   - 外层按系统的 Designed-for-iPad 结构包装：
#     GuitarScore.app/Wrapper/GuitarScore.app + WrappedBundle 软链。
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)

TEAM_ID=${TEAM_ID:-$(cat "$HOME/.config/guitar-score/team_id" 2>/dev/null || true)}
if [ -z "$TEAM_ID" ]; then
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

BUNDLE_ID=${BUNDLE_ID:-com.guitarscore.app}
DERIVED=${DERIVED:-$HOME/Library/Developer/Xcode/DerivedData/GuitarScore-mac}
echo "Team ID：$TEAM_ID"
echo "Bundle ID：$BUNDLE_ID"
echo "构建 My Mac (Designed for iPad)…（Xcode 自动创建/更新描述文件，首次会编译 Kotlin framework）"

set +e
xcodebuild -project ios/xcode/GuitarScore.xcodeproj \
  -scheme GuitarScore -configuration Debug \
  -destination 'platform=macOS,arch=arm64,variant=Designed for iPad' \
  -derivedDataPath "$DERIVED" \
  -allowProvisioningUpdates -allowProvisioningDeviceRegistration \
  DEVELOPMENT_TEAM="$TEAM_ID" PRODUCT_BUNDLE_IDENTIFIER="$BUNDLE_ID" \
  build > ios/build/run-on-mac.log 2>&1
status=$?
set -e
if [ "$status" -ne 0 ]; then
  echo "xcodebuild 失败，末尾日志：" >&2
  tail -25 ios/build/run-on-mac.log >&2
  echo "完整日志：ios/build/run-on-mac.log" >&2
  exit "$status"
fi

APP="$DERIVED/Build/Products/Debug-iphoneos/GuitarScore.app"
[ -d "$APP" ] || { echo "构建成功但找不到 $APP" >&2; exit 1; }

# 系统要求的 Designed-for-iPad 外层；macOS 直接 open iphoneos 包会报不支持的格式。
OUT="$ROOT/ios/build/macos-ipad/GuitarScore.app"
rm -rf "$OUT"
mkdir -p "$OUT/Wrapper"
ditto "$APP" "$OUT/Wrapper/GuitarScore.app"
ln -s Wrapper/GuitarScore.app "$OUT/WrappedBundle"

echo "打开 $OUT …"
open "$OUT"
echo "完成。若 macOS 拒绝启动，请确认本机 Mac 已注册到 Team、描述文件包含它，且签名未过期。"
