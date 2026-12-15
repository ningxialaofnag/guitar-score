#!/usr/bin/env bash
# T-0601 鸿蒙兼容层测试：APK 静态检查 + 设备冷启动探针。
#
# 背景：HarmonyOS 2–4.x（含 4.1，Android 兼容层约为 Android 10–12）可用 APK；
# HarmonyOS NEXT 已移除安卓兼容层，不在这个卡的范围里。真机验收需要一台运行
# 传统鸿蒙的设备；本脚本不把 Android 模拟器的结果冒充鸿蒙真机。
#
# 用法：
#   bash android/compat/harmony_compat_probe.sh static [apk]
#   bash android/compat/harmony_compat_probe.sh device <adb-serial> [apk]
#
# 设备模式只自动做「安装 → 冷启动 → 进程存活 → 取环境/截图/错误日志」。
# 曲库、整页看谱、识别导入、保存到曲库、听音、演奏模式由 docs/handoff/harmony-compat.md
# 的人工验收表逐项勾选；把输出目录一起留档。
set -uo pipefail

cd "$(dirname "$0")/../.." || exit 2
ROOT=$(pwd)
DEFAULT_APK="$ROOT/android/app/build/outputs/apk/debug/androidApp-debug.apk"
PKG="com.guitarscore.app"
ACTIVITY="$PKG/com.guitarscore.app.android.MainActivity"

fail() { echo "✗ $*" >&2; exit 1; }

find_aapt2() {
  local sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
  local aapt
  aapt=$(ls "$sdk"/build-tools/*/aapt2 2>/dev/null | sort -V | tail -1)
  [ -x "$aapt" ] || fail "找不到 aapt2（ANDROID_SDK_ROOT=${sdk}）"
  printf '%s\n' "$aapt"
}

find_adb() {
  if [ -n "${ADB:-}" ] && [ -x "${ADB}" ]; then
    printf '%s\n' "$ADB"
    return
  fi
  if command -v adb >/dev/null 2>&1; then
    command -v adb
    return
  fi
  local sdk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/Library/Android/sdk}}"
  if [ -x "$sdk/platform-tools/adb" ]; then
    printf '%s\n' "$sdk/platform-tools/adb"
    return
  fi
  fail "找不到 adb；传统鸿蒙兼容层验收需要打开 USB 调试并接入设备"
}

static_check() {
  local apk="${1:-$DEFAULT_APK}"
  [ -f "$apk" ] || fail "APK 不存在：${apk}（先跑 ./gradlew :android:androidApp:assembleDebug）"
  local aapt badging
  aapt=$(find_aapt2)
  badging=$("$aapt" dump badging "$apk" 2>/dev/null) || fail "aapt2 无法解析 APK：$apk"

  local pkg min target native_line
  pkg=$(printf '%s\n' "$badging" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1)
  min=$(printf '%s\n' "$badging" | sed -n "s/^minSdkVersion:'\([^']*\)'.*/\1/p" | head -1)
  target=$(printf '%s\n' "$badging" | sed -n "s/^targetSdkVersion:'\([^']*\)'.*/\1/p" | head -1)
  native_line=$(printf '%s\n' "$badging" | grep '^native-code:' | head -1)

  echo "== APK =="
  echo "path=$apk"
  echo "bytes=$(wc -c < "$apk" | tr -d ' ')"
  echo "sha256=$(shasum -a 256 "$apk" | awk '{print $1}')"
  echo "package=$pkg"
  echo "minSdk=$min targetSdk=$target"
  echo "$native_line"
  echo '-- permissions --'
  printf '%s\n' "$badging" | grep '^uses-permission:' || true

  local problems=0
  [ -n "$min" ] && [ "$min" -le 29 ] || { echo "✗ minSdk 高于传统鸿蒙最低基线 API 29"; problems=1; }
  case "$native_line" in
    *arm64-v8a*) echo "✓ APK 含 arm64-v8a 原生库（传统鸿蒙平板/手机为 ARM64）" ;;
    *) echo "✗ APK 不含 arm64-v8a"; problems=1 ;;
  esac

  local dex
  dex=$(mktemp -d -t hm-dex)
  unzip -oq "$apk" 'classes*.dex' -d "$dex" >/dev/null 2>&1 || true
  if strings "$dex"/classes*.dex 2>/dev/null | grep -q 'com/google/android/gms'; then
    echo "✗ APK 引用了 Google Play services（gms）；传统鸿蒙通常没有 GMS，需要再看降级路径"
    problems=1
  else
    echo "✓ DEX 未引用 com.google.android.gms"
  fi
  rm -rf "$dex"

  echo '-- 注意 --'
  echo "本检查只覆盖包格式/依赖静态事实；targetSdk=$target 高于兼容层 API 不代表装不上，"
  echo "但 HarmonyOS 的安装策略、文件选择器、权限与后台限制必须在真机验。"
  if [ "$problems" -ne 0 ]; then
    return 1
  fi
  return 0
}

device_smoke() {
  local serial="${1:-}"
  [ -n "$serial" ] || fail "device 模式要传 adb 序列号"
  local apk="${2:-$DEFAULT_APK}"
  [ -f "$apk" ] || fail "APK 不存在：$apk"
  local adb
  adb=$(find_adb)

  local out
  out="$ROOT/build/compat/harmony-$(printf '%s' "$serial" | tr -c 'A-Za-z0-9._-' '_')-$(date +%Y%m%d-%H%M%S)"
  mkdir -p "$out"
  echo "输出目录：$out"

  "$adb" -s "$serial" get-state >/dev/null 2>&1 || fail "adb 看不到设备 ${serial}（adb devices）"
  "$adb" -s "$serial" shell getprop > "$out/device-props.txt" 2>/dev/null || true
  {
    echo "serial=$serial"
    for key in ro.product.model ro.product.manufacturer ro.build.version.release \
      ro.build.version.sdk ro.build.fingerprint ro.build.display.id ro.product.cpu.abi \
      ro.build.version.emui ro.build.version.harmony ro.huawei.build.version \
      hw_sc.build.platform.version; do
      printf '%s=%s\n' "$key" "$("$adb" -s "$serial" shell getprop "$key" 2>/dev/null | tr -d '\r')"
    done
  } > "$out/environment.txt"
  grep -i -E 'harmony|emui|ohos|huawei|magic' "$out/device-props.txt" > "$out/harmony-props.txt" 2>/dev/null || true

  "$adb" -s "$serial" install -r "$apk" > "$out/install.txt" 2>&1
  cat "$out/install.txt"

  "$adb" -s "$serial" logcat -c >/dev/null 2>&1 || true
  "$adb" -s "$serial" shell am force-stop "$PKG" >/dev/null 2>&1 || true
  "$adb" -s "$serial" shell am start -W -n "$ACTIVITY" > "$out/launch.txt" 2>&1
  cat "$out/launch.txt"
  sleep 8

  "$adb" -s "$serial" exec-out screencap -p > "$out/screen.png" 2>/dev/null || true
  [ -s "$out/screen.png" ] || fail "截图失败（设备可能拒绝截屏；输出目录：${out}）"
  local pid
  pid=$("$adb" -s "$serial" shell pidof "$PKG" 2>/dev/null | tr -d '\r')
  "$adb" -s "$serial" logcat -d -s AndroidRuntime:E > "$out/androidruntime-errors.txt" 2>/dev/null || true
  [ -n "$pid" ] || fail "冷启动后进程不存在（输出目录：${out}）"
  if grep -q 'FATAL EXCEPTION' "$out/androidruntime-errors.txt" 2>/dev/null; then
    fail "冷启动出现 FATAL EXCEPTION（输出目录：${out}）"
  fi
  echo "✓ 安装 + 冷启动通过，pid=${pid}，截图：$out/screen.png"
  echo "注意：这只证明能安装/启动/进程存活；曲库/看谱/识别/听音按 harmony-compat.md 人工验收表继续。"
}

cmd="${1:-}"
case "$cmd" in
  static) static_check "${2:-$DEFAULT_APK}" ;;
  device) shift; device_smoke "${1:-}" "${2:-$DEFAULT_APK}" ;;
  *) echo "用法：$0 static [apk] | device <adb-serial> [apk]" >&2; exit 2 ;;
esac
