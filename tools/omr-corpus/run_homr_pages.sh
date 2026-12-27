#!/bin/bash
# 对一组单页 PNG 跑 homr 官方 CLI，输出每页 MusicXML 与耗时。
#
# 用法：
#   HOMR_BIN=~/.cache/homr-venv/bin/homr bash tools/omr-corpus/run_homr_pages.sh <pages目录> <输出目录>
#
# 每页复制到独立工作目录再跑（homr 会把 <name>.musicxml 写在输入图片旁边），
# 结果拷到 <输出目录>/<id>.musicxml，耗时写入 <输出目录>/timings.tsv。
# 统一参数：--no-title（不下载标题 OCR 模型）、--gpu no（CPU，与 Kotlin 链同口径；
# 不启用 macOS CoreML 时需要另外下载 fp16 模型）。
set -uo pipefail
in=${1:?用法: run_homr_pages.sh <pages目录> <输出目录>}
out=${2:?用法: run_homr_pages.sh <pages目录> <输出目录>}
homr=${HOMR_BIN:-$HOME/.cache/homr-venv/bin/homr}
mkdir -p "$out"
: > "$out/timings.tsv"
printf 'id\trc\tms\n' >> "$out/timings.tsv"
for page in "$in"/*.png; do
  [ -e "$page" ] || continue
  id=$(basename "$page" .png)
  work=$(mktemp -d "$out/work-${id}.XXXXXX")
  cp "$page" "$work/$id.png"
  start=$(python3 -c 'import time;print(time.monotonic_ns())')
  ( cd "$work" && "$homr" --no-title --gpu no "$id.png" > homr.out 2> homr.err )
  rc=$?
  end=$(python3 -c 'import time;print(time.monotonic_ns())')
  ms=$(( (end-start)/1000000 ))
  printf '%s\t%s\t%s\n' "$id" "$rc" "$ms" >> "$out/timings.tsv"
  if [ -f "$work/$id.musicxml" ]; then cp "$work/$id.musicxml" "$out/$id.musicxml"; fi
  echo "DONE $id ${ms}ms rc=$rc"
done
