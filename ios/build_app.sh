#!/usr/bin/env bash
# 组装 iPad 应用包（T-0303）：不依赖 Xcode 工程，直接 swiftc 链接 Kotlin 静态 framework。
# 与渲染 spike 的组装方式一致（/tmp/render-spike/ios/build_app.sh → docs/handoff/render-spike.md §2.1）。
#
# 用法：
#   bash ios/build_app.sh                # 模拟器 debug 包 → ios/build/GuitarScore-debug.app
#   MODE=release bash ios/build_app.sh   # 模拟器 release 包
#   xcrun simctl install booted ios/build/GuitarScore-debug.app
#   xcrun simctl launch booted com.guitarscore.app
#
# 说明：
#   - 只做模拟器（iosSimulatorArm64）。真机 .app 还需要 Apple 开发者签名，
#     那是 T-0603 打包签名的事，这里不伪造签名。
#   - 应用包内容：可执行文件 + Info.plist + Bravura.otf（字体）+ Scores/（曲库 MusicXML）。
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)
MODE=${MODE:-debug}
case "$MODE" in
  debug)   GRADLE_TASK=:ios:app:linkDebugFrameworkIosSimulatorArm64 ;;
  release) GRADLE_TASK=:ios:app:linkReleaseFrameworkIosSimulatorArm64 ;;
  *) echo "MODE 只能是 debug 或 release：$MODE" >&2; exit 2 ;;
esac

APP_NAME=GuitarScore
FW_DIR="$ROOT/ios/app/build/bin/iosSimulatorArm64/${MODE}Framework"
APP="$ROOT/ios/build/$APP_NAME-$MODE.app"

export JAVA_HOME=${JAVA_HOME:-$(bash _ci/jdk-home.sh)}
./gradlew --console=plain -q "$GRADLE_TASK"

if [ ! -d "$FW_DIR/GuitarScoreApp.framework" ]; then
  echo "缺少 framework：$FW_DIR/GuitarScoreApp.framework（先跑 $GRADLE_TASK）" >&2
  exit 1
fi

SDK=$(xcrun --sdk iphonesimulator --show-sdk-path)
rm -rf "$APP"
mkdir -p "$APP/Scores"

cp "$ROOT/ios/host/Info.plist" "$APP/Info.plist"
cp "$ROOT/ui/src/commonMain/resources/Bravura.otf" "$APP/Bravura.otf"
cp "$ROOT"/core-test/golden/scores/*.musicxml "$APP/Scores/"

xcrun --sdk iphonesimulator swiftc \
  -target arm64-apple-ios18.0-simulator \
  -sdk "$SDK" \
  -F "$FW_DIR" \
  -framework GuitarScoreApp \
  -o "$APP/$APP_NAME" \
  "$ROOT/ios/host/main.swift"

# 模拟器安装不验真签名，但 ad-hoc 签名能让 simctl 更省事（与 Xcode 的 "Sign to Run Locally" 同义）
codesign --force --sign - "$APP" >/dev/null 2>&1 || true

echo "--- built ---"
ls -la "$APP"
echo
echo "安装并启动："
echo "  xcrun simctl install booted \"$APP\""
echo "  xcrun simctl launch booted com.guitarscore.app"
