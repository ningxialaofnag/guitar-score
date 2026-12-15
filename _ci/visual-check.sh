#!/usr/bin/env bash
# T-0306 视觉回归：渲染十五个关键用例 → 与 core-test/visual/baseline 逐像素比 → 超阈值非零退出。
#
#   bash _ci/visual-check.sh                 正常检查（G0 默认调用）
#   VISUAL_SKIP=1 bash _ci/visual-check.sh   跳过（渲染没改时用；G0 会显示「已跳过」）
#   VISUAL_UPDATE=1 bash _ci/visual-check.sh 重新生成基线（人工看过图再执行）
#
# 退出码：0 = 通过/跳过；1 = 有用例超阈值或基线缺失；2 = 没有 JDK 17+ 或 gradlew（未验证）。
set -uo pipefail
cd "$(dirname "$0")/.." || exit 2

if [ "${VISUAL_SKIP:-0}" = "1" ]; then
  echo "视觉回归：已跳过（VISUAL_SKIP=1）"
  exit 0
fi

if [ ! -x ./gradlew ]; then
  echo "视觉回归：没有 gradlew，无法运行（未验证）"
  exit 2
fi

JDK=$(bash _ci/jdk-home.sh) || { echo "视觉回归：本机没有 JDK 17+（未验证）"; exit 2; }
export JAVA_HOME="$JDK"

BASELINE=core-test/visual/baseline
shopt -s nullglob
files=("$BASELINE"/*.png)
# 不再在这里硬编码基线条数：用例与基线逐个对应由 VisualMain 检查（缺哪个用例的基线
# 就会失败，多出的旧基线不影响本次判定）。这里只保证目录非空与体积预算。
if [ ${#files[@]} -eq 0 ]; then
  echo "视觉回归：基线目录为空（$BASELINE）"
  exit 1
fi

# 基线预算是仓库体积的一部分：单张 ≤200 KB，十五张合计 ≤2.8 MB（脚本只硬拦单张）。
total=0
for f in "${files[@]}"; do
  size=$(wc -c < "$f" | tr -d ' ')
  total=$((total + size))
  if [ "$size" -gt 204800 ]; then
    echo "视觉回归：基线 $f 超过 200 KB（$size 字节）"
    exit 1
  fi
done
echo "视觉回归：基线 ${#files[@]} 张，合计 $((total / 1024)) KB（单张 ≤200 KB）"

TASK=visualCheck
if [ "${VISUAL_UPDATE:-0}" = "1" ]; then
  TASK=visualBaseline
  echo "视觉回归：VISUAL_UPDATE=1 → 重新生成基线（请人工看图确认后再提交）"
fi

./gradlew --console=plain -q -I core-test/visual/visual.init.gradle ":ui:preview:$TASK"
RC=$?
if [ "$RC" -ne 0 ] && [ "${VISUAL_UPDATE:-0}" != "1" ]; then
  echo "视觉回归失败（退出码 ${RC}）；差异图：build/visual/diff/"
fi
exit "${RC}"
