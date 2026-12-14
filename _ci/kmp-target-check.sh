#!/usr/bin/env bash
# KMP 目标编译门（T-0004）：默认编译 core/model 的 jvm 与 iosArm64 两个目标。
# 任一失败即非零退出；工具链缺失时退出 2，由调用方决定 skip 还是报错。
#
# 用法：
#   bash _ci/kmp-target-check.sh                 # :core:model，jvm + iosArm64
#   bash _ci/kmp-target-check.sh :core:model     # 指定模块
#   KMP_MODULE=all bash _ci/kmp-target-check.sh  # 九模块全部编一遍
#
# 退出码：0 两个目标都编过；1 至少一个目标编译失败；2 找不到 JDK 17+ 或 wrapper。
#
# 注意：compileKotlinIosArm64 只产出 klib，不需要 Xcode；要验证真机框架/链接，
# 跑 ./gradlew :core:model:linkDebugFrameworkIosArm64（需要完整 Xcode）。
set -uo pipefail

cd "$(dirname "$0")/.." || exit 2

MODULE=${1:-${KMP_MODULE:-:core:model}}
[ "$MODULE" = "all" ] && MODULE=""

JVM_TASK="compileKotlinJvm"
IOS_TASK="compileKotlinIosArm64"
if [ -n "$MODULE" ]; then
  JVM_TASK="$MODULE:compileKotlinJvm"
  IOS_TASK="$MODULE:compileKotlinIosArm64"
fi

if [ ! -x ./gradlew ]; then
  echo "✗ 没有可执行的 ./gradlew：Gradle Wrapper 缺失，无法验证 KMP 目标" >&2
  exit 2
fi

# ── 找 JDK 17+ ─────────────────────────────────────────────────
# 本机 java 不在 PATH 上，具体查找顺序见 _ci/jdk-home.sh。
if ! TOOLCHAIN_JAVA=$(bash _ci/jdk-home.sh); then
  echo "✗ 找不到 JDK 17+（Gradle 9 需要 Java 17 及以上）。" >&2
  echo "  装一个 Temurin 17/21，或设置 JAVA_HOME 后重跑；iOS 目标另需完整 Xcode。" >&2
  exit 2
fi
export JAVA_HOME="$TOOLCHAIN_JAVA"

echo "KMP 目标编译门　模块=${MODULE:-全部}　JAVA_HOME=$JAVA_HOME"
"$JAVA_HOME/bin/java" -version 2>&1 | sed 's/^/  /'
if command -v xcodebuild >/dev/null 2>&1; then
  echo "  $(xcodebuild -version 2>/dev/null | head -1)（compileKotlinIosArm64 不需要它；链接 framework 才需要）"
else
  echo "  · 未检测到 xcodebuild：iosArm64 仍可编 klib，但无法链接 framework/跑模拟器"
fi

FAIL=0

run_target() {
  local label="$1" task="$2"
  echo
  echo "── ${label}：./gradlew ${task}"
  if ./gradlew --console=plain "$task"; then
    return 0
  else
    return 1
  fi
}

if ! run_target "jvm" "$JVM_TASK"; then
  FAIL=1
fi

if ! run_target "iosArm64" "$IOS_TASK"; then
  FAIL=1
fi

echo
if [ "$FAIL" -ne 0 ]; then
  echo "✗ KMP 目标编译未过（jvm / iosArm64 至少一个失败）" >&2
  exit 1
fi

echo "✓ KMP 目标编译通过（${MODULE:-九模块全部} 的 jvm + iosArm64）"
