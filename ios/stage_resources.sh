#!/usr/bin/env bash
# 把随包资源放进已存在的 .app 目录：字体、曲库、可选测试页。
# build_app.sh（swiftc 直出）与 Xcode 工程（签名真机包）共用同一份，避免两套资源清单漂移。
#
# 用法：bash ios/stage_resources.sh <app 目录>
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)
APP=${1:?用法：stage_resources.sh <app 目录>}
[ -d "$APP" ] || { echo "目标 app 目录不存在：$APP" >&2; exit 1; }

mkdir -p "$APP/Scores" "$APP/Licenses" "$APP/TestPages"
# R213：旧 homr 模型不再随包；删掉之前构建留在产物里的 Models。
rm -rf "$APP/Models"

cp "$ROOT/ui/src/commonMain/resources/Bravura.otf" "$APP/Bravura.otf"
# R110：随包五首示范曲已从产品移除（仅保留为 jvm 单测夹具）。每次重新建空目录，
# 避免上一次构建留下的 Scores/*.musicxml 被增量打包继续带进安装包。
rm -rf "$APP/Scores"
mkdir -p "$APP/Scores"
# 仅无头验收用：OMR_TEST_PAGE 指向一张本地扫描页，随包放进 TestPages/（不进仓库）。
# 未设置时必须删掉上一次构建留在产物目录里的旧页，否则「常规包」会悄悄带上它。
if [ -n "${OMR_TEST_PAGE:-}" ] && [ -f "$OMR_TEST_PAGE" ]; then
  cp "$OMR_TEST_PAGE" "$APP/TestPages/omr-page.png"
else
  rm -f "$APP/TestPages/omr-page.png"
fi
# 扫描原乐谱无头验收：SCAN_TEST_PHOTO 指向一张本地照片，随包放进 TestPages/（不进仓库）。
if [ -n "${SCAN_TEST_PHOTO:-}" ] && [ -f "$SCAN_TEST_PHOTO" ]; then
  cp "$SCAN_TEST_PHOTO" "$APP/TestPages/scan-photo.jpg"
else
  rm -f "$APP/TestPages/scan-photo.jpg"
fi

# R213：旧 OMR/ONNX Runtime 与 homr 许可不再打进应用包；清掉旧产物残留。
rm -f "$APP/Licenses/ONNX-Runtime-LICENSE.txt" "$APP/Licenses/ONNX-Runtime-ThirdPartyNotices.txt" \
  "$APP/Licenses/LICENSE-HOMR.md" "$APP/Licenses/LICENSE-AGPL-3.0.txt" "$APP/Licenses/homr-LICENSE.md"

# R11：App 主屏幕图标与品牌启动屏都在 ios/Assets.xcassets，由 actool 编成
# Assets.car（以及 iPad 需要的 AppIcon PNG），不依赖 Xcode 工程。
# build_app.sh 与 Xcode 的 postBuild 都走这里，避免两条构建链资源不一致。
ACTOOL_PLATFORM=${ASSET_PLATFORM:-${PLATFORM_NAME:-iphonesimulator}}
ACTOOL_PLIST=$(mktemp -t guitarscore-brand-info)
trap 'rm -f "$ACTOOL_PLIST"' EXIT
if ! xcrun actool "$ROOT/ios/Assets.xcassets" \
  --compile "$APP" \
  --platform "$ACTOOL_PLATFORM" \
  --minimum-deployment-target 17.0 \
  --target-device ipad \
  --app-icon AppIcon \
  --include-all-app-icons \
  --enable-on-demand-resources NO \
  --output-partial-info-plist "$ACTOOL_PLIST" >/dev/null; then
  echo "资源编目编译失败（actool）：$ACTOOL_PLIST" >&2
  exit 1
fi
# actool 只产出一份增量 Info.plist 键（CFBundleIcons / CFBundleIcons~ipad /
# CFBundleIconName）；合并到已经存在的主 Info.plist，不覆盖任何现有键。
if [ -f "$APP/Info.plist" ]; then
  python3 - "$APP/Info.plist" "$ACTOOL_PLIST" <<'PY'
import plistlib, sys
from pathlib import Path
info_path, partial_path = Path(sys.argv[1]), Path(sys.argv[2])
info = plistlib.loads(info_path.read_bytes())
partial = plistlib.loads(partial_path.read_bytes())
for key, value in partial.items():
    if key != "com.apple.actool.compilation-results":
        info[key] = value
info_path.write_bytes(plistlib.dumps(info))
PY
else
  echo "警告：$APP/Info.plist 不存在，无法合并 App 图标声明" >&2
fi
