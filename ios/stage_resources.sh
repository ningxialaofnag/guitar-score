#!/usr/bin/env bash
# 把随包资源放进已存在的 .app 目录：字体、曲库、许可、homr 模型、可选测试页。
# build_app.sh（swiftc 直出）与 Xcode 工程（签名真机包）共用同一份，避免两套资源清单漂移。
#
# 用法：bash ios/stage_resources.sh <app 目录>
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)
APP=${1:?用法：stage_resources.sh <app 目录>}
[ -d "$APP" ] || { echo "目标 app 目录不存在：$APP" >&2; exit 1; }

HOMR_SRC=${HOMR_MODELS_DIR:-$HOME/.cache/homr-venv/lib/python3.12/site-packages/homr}

mkdir -p "$APP/Scores" "$APP/Models" "$APP/Licenses" "$APP/TestPages"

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

# ONNX Runtime 是静态 framework（NuGet 包内为 .a），已链进可执行文件，不需要随包拷贝；
# 只需附上许可与第三方声明。
cp "$ROOT/ios/third_party/onnxruntime/LICENSE" "$APP/Licenses/ONNX-Runtime-LICENSE.txt"
cp "$ROOT/ios/third_party/onnxruntime/ThirdPartyNotices.txt" "$APP/Licenses/ONNX-Runtime-ThirdPartyNotices.txt"
# homr 许可原文（ADR-003 / ADR-030）：仓库 core/omr/ 保留原文，应用包 Licenses/ 随附同一份。
cp "$ROOT/core/omr/LICENSE-HOMR.md" "$APP/Licenses/LICENSE-HOMR.md"
cp "$ROOT/core/omr/LICENSE-AGPL-3.0.txt" "$APP/Licenses/LICENSE-AGPL-3.0.txt"
# homr 模型（6 个 ONNX，官方原样未修改）与许可声明；不入仓库。
# 复制模型：目录里同时有 fp16 与 fp32 时只取 fp32（Kotlin 侧按 fp32 读取），
# 并要求恰好命中 1 个源文件，避免同名变体让 cp 把第二个当目标目录。
copy_one_model() {
  local dest="$1"
  shift
  local matches=()
  local f
  for f in "$@"; do
    [ -f "$f" ] || continue
    case "$f" in
      *_fp16.onnx) continue ;;
    esac
    matches+=("$f")
  done
  if [ "${#matches[@]}" -ne 1 ]; then
    echo "模型 $dest 需要恰好 1 个 fp32 源文件，实际 ${#matches[@]}：${matches[*]:-（无）}" >&2
    return 1
  fi
  cp "${matches[0]}" "$dest"
}

if [ -d "$HOMR_SRC" ]; then
  copy_one_model "$APP/Models/segnet.onnx" "$HOMR_SRC"/segmentation/segnet_308-*.onnx
  copy_one_model "$APP/Models/encoder.onnx" "$HOMR_SRC"/transformer/encoder_pytorch_model_617-*.onnx
  copy_one_model "$APP/Models/decoder.onnx" "$HOMR_SRC"/transformer/decoder_pytorch_model_617-*.onnx
  copy_one_model "$APP/Models/staff_relations.onnx" "$HOMR_SRC"/staff_relations/staff_relations_pdmx2-*.onnx
  copy_one_model "$APP/Models/staff_pieces.onnx" "$HOMR_SRC"/staff_relations/staff_pieces_h1-*.onnx
  copy_one_model "$APP/Models/numbers.onnx" "$HOMR_SRC"/number_recognition/numbers_v1.onnx
  cp "$ROOT/core/omr/LICENSE-HOMR.md" "$APP/Licenses/homr-LICENSE.md"
  echo "homr 模型已随包：$APP/Models"
else
  echo "警告：未找到 homr 模型目录（$HOMR_SRC），App 内识别将提示缺少模型" >&2
fi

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
