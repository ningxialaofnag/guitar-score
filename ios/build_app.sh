#!/usr/bin/env bash
# 组装 iPad 应用包（T-0303）：不依赖 Xcode 工程，直接 swiftc 链接 Kotlin 静态 framework。
# 与渲染 spike 的组装方式一致（/tmp/render-spike/ios/build_app.sh → docs/handoff/render-spike.md §2.1）。
#
# 用法：
#   bash ios/build_app.sh                # 模拟器 debug 包 → ios/build/GuitarScore-debug.app
#   MODE=release bash ios/build_app.sh   # 模拟器 release 包
#   MODE=release DEVICE=1 bash ios/build_app.sh  # 真机包（iosArm64，未签名）→ GuitarScore-release-device.app
#   xcrun simctl install booted ios/build/GuitarScore-debug.app
#   xcrun simctl launch booted com.guitarscore.app
#
# 说明：
#   - 默认只做模拟器（iosSimulatorArm64）；DEVICE=1 组装 iosArm64 真机 .app，但**不签名**
#     （真机安装必须由持有 Apple 开发者证书的一方用 Xcode 归档或用工具重签，本脚本不伪造证书）。
#   - 真机 Info.plist 由模板改写 CFBundleSupportedPlatforms/DTPlatformName，其余键保持同源。
#   - 应用包内容：可执行文件 + Info.plist + Bravura.otf（字体）+ Scores/（曲库 MusicXML）。
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)
MODE=${MODE:-debug}
DEVICE=${DEVICE:-0}
if [ "$DEVICE" = "1" ]; then
  PLATFORM_TARGET=iosArm64
  TARGET_TRIPLE=arm64-apple-ios17.0
  SDK_NAME=iphoneos
  APP_SUFFIX=-device
  case "$MODE" in
    debug)   GRADLE_TASK=:ios:app:linkDebugFrameworkIosArm64 ;;
    release) GRADLE_TASK=:ios:app:linkReleaseFrameworkIosArm64 ;;
    *) echo "MODE 只能是 debug 或 release：$MODE" >&2; exit 2 ;;
  esac
else
  PLATFORM_TARGET=iosSimulatorArm64
  TARGET_TRIPLE=arm64-apple-ios18.0-simulator
  SDK_NAME=iphonesimulator
  APP_SUFFIX=
  case "$MODE" in
    debug)   GRADLE_TASK=:ios:app:linkDebugFrameworkIosSimulatorArm64 ;;
    release) GRADLE_TASK=:ios:app:linkReleaseFrameworkIosSimulatorArm64 ;;
    *) echo "MODE 只能是 debug 或 release：$MODE" >&2; exit 2 ;;
  esac
fi

APP_NAME=GuitarScore
FW_DIR="$ROOT/ios/app/build/bin/$PLATFORM_TARGET/${MODE}Framework"
APP="$ROOT/ios/build/$APP_NAME-$MODE$APP_SUFFIX.app"

# P2 M6：平台 ONNX Runtime（MIT，二进制不进仓库）与 homr 模型（CC BY-SA 4.0，不进仓库）。
# 模型来源：HOMR_MODELS_DIR，默认本机 homr 1.0.0 安装目录；缺模型时仍可构建，但 App 内识别
# 会明确提示「缺少模型」，不会崩溃。
bash "$ROOT/ios/fetch_onnxruntime.sh" >/dev/null
if [ "$DEVICE" = "1" ]; then
  ORT_SLICE=ios-arm64
else
  ORT_SLICE=ios-arm64_x86_64-simulator
fi
ORT_FW="$ROOT/ios/third_party/onnxruntime/onnxruntime.xcframework/$ORT_SLICE/onnxruntime.framework"

export JAVA_HOME=${JAVA_HOME:-$(bash _ci/jdk-home.sh)}
./gradlew --console=plain -q "$GRADLE_TASK"

if [ ! -d "$FW_DIR/GuitarScoreApp.framework" ]; then
  echo "缺少 framework：$FW_DIR/GuitarScoreApp.framework（先跑 $GRADLE_TASK）" >&2
  exit 1
fi

SDK=$(xcrun --sdk "$SDK_NAME" --show-sdk-path)
rm -rf "$APP"
mkdir -p "$APP"

cp "$ROOT/ios/host/Info.plist" "$APP/Info.plist"
python3 - "$APP/Info.plist" "$DEVICE" <<'PY'
import plistlib, sys
from pathlib import Path
p = Path(sys.argv[1])
d = plistlib.loads(p.read_bytes())
if sys.argv[2] == "1":
    d["CFBundleSupportedPlatforms"] = ["iPhoneOS"]
    d["DTPlatformName"] = "iphoneos"
else:
    d["CFBundleSupportedPlatforms"] = ["iPhoneSimulator"]
    d["DTPlatformName"] = "iphonesimulator"
d["MinimumOSVersion"] = "17.0"
p.write_bytes(plistlib.dumps(d))
PY
# 随包资源由共用脚本放置（Xcode 工程也用它）。资产编目要按目标平台编译。
if [ "$DEVICE" = "1" ]; then
  ASSET_PLATFORM=iphoneos bash "$ROOT/ios/stage_resources.sh" "$APP"
else
  ASSET_PLATFORM=iphonesimulator bash "$ROOT/ios/stage_resources.sh" "$APP"
fi

xcrun --sdk "$SDK_NAME" swiftc \
  -target "$TARGET_TRIPLE" \
  -sdk "$SDK" \
  -F "$FW_DIR" \
  -F "$ORT_FW/.." \
  -framework GuitarScoreApp \
  -framework onnxruntime \
  -o "$APP/$APP_NAME" \
  "$ROOT/ios/host/main.swift"

if [ "$DEVICE" = "1" ]; then
  # 真机包保持未签名：任何 codesign 都不能替用户伪造开发者证书。
  echo "真机包未签名（需 Apple 开发者证书重签后才能安装到 iPad）。"
else
  # 模拟器安装不验真签名，但 ad-hoc 签名能让 simctl 更省事（与 Xcode 的 "Sign to Run Locally" 同义）。
  codesign --force --sign - "$APP" >/dev/null 2>&1 || true
fi

echo "--- built ---"
ls -la "$APP"
if [ "$DEVICE" = "1" ]; then
  echo
  echo "真机安装前需要重签，见 docs/handoff/trial.md。"
else
  echo
  echo "安装并启动："
  echo "  xcrun simctl install booted \"$APP\""
  echo "  xcrun simctl launch booted com.guitarscore.app"
fi
