#!/bin/bash
# T-0008 语料第 1 步：把 sources.tsv 里的 20 份 MusicXML 各渲染成一页 PNG（:ui:preview）。
#
# 输出目录：$OUT/pXX/render-page-1.png（1240x1754 白底页；内容集中在页面顶部，
# 由 prepare_corpus.py 再裁剪）。需要 JAVA_HOME 可用的 JDK 17+。
#
# 用法：bash tools/omr-corpus/render_pages.sh [输出目录，默认 /tmp/omr-corpus/render]
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
out=${1:-/tmp/omr-corpus/render}
mkdir -p "$out"
while IFS=$'\t' read -r id src; do
  [ -z "$id" ] && continue
  d="$out/$id"
  mkdir -p "$d"
  rm -f "$d/render-page-1.png"
  ( cd "$root" && ./gradlew :ui:preview:run --console=plain -q \
      --args="--no-window --score $root/$src --out $d --scale 1.0 --page-width 1240 --page-height 1754 --pages 1 --iterations 1" ) \
      > "$out/$id.render.log" 2>&1
  test -s "$d/render-page-1.png" || { echo "渲染失败：$id $src（见 $out/$id.render.log）" >&2; exit 1; }
  echo "$id $src -> $d/render-page-1.png"
done < "$root/tools/omr-corpus/sources.tsv"
