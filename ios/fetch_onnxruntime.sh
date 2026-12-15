#!/usr/bin/env bash
# 获取 iOS ONNX Runtime 1.20.0（官方 NuGet 包内的 xcframework，含 arm64 真机与 arm64/x86_64 模拟器）。
# 二进制不进仓库；构建前先跑本脚本（ios/build_app.sh 会自动调用）。
# 许可：MIT（ONNX Runtime）；包内 ThirdPartyNotices.txt 一并解出，随应用包附上。
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)
DEST="$ROOT/ios/third_party/onnxruntime"
VERSION=${ORT_IOS_VERSION:-1.20.0}
URL="https://api.nuget.org/v3-flatcontainer/microsoft.ml.onnxruntime/${VERSION}/microsoft.ml.onnxruntime.${VERSION}.nupkg"
EXPECTED_SHA256="36dbafacb1bc532e92d02371bd70582a61105872561fc9982314854d1c7ebf72" # Microsoft.ML.OnnxRuntime 1.20.0 nupkg

if [ -d "$DEST/onnxruntime.xcframework" ] && [ -f "$DEST/onnxruntime.xcframework/Info.plist" ]; then
  echo "onnxruntime.xcframework 已存在：$DEST"
  exit 0
fi

TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
echo "下载 ONNX Runtime ${VERSION}（NuGet，约 108 MB）…"
curl -fL --retry 3 --connect-timeout 20 -o "$TMP/ort.nupkg" "$URL"
ACTUAL=$(shasum -a 256 "$TMP/ort.nupkg" | awk '{print $1}')
if [ "$ACTUAL" != "$EXPECTED_SHA256" ]; then
  echo "SHA-256 不匹配：$ACTUAL（期望 $EXPECTED_SHA256）" >&2
  exit 1
fi
mkdir -p "$DEST"
unzip -q "$TMP/ort.nupkg" 'runtimes/ios/native/onnxruntime.xcframework.zip' 'LICENSE' 'ThirdPartyNotices.txt' -d "$TMP/x"
unzip -q "$TMP/x/runtimes/ios/native/onnxruntime.xcframework.zip" -d "$TMP/fw"
rm -rf "$DEST/onnxruntime.xcframework"
mv "$TMP/fw/onnxruntime.xcframework" "$DEST/onnxruntime.xcframework"
cp "$TMP/x/LICENSE" "$DEST/LICENSE"
cp "$TMP/x/ThirdPartyNotices.txt" "$DEST/ThirdPartyNotices.txt"
echo "已解出：$DEST"
