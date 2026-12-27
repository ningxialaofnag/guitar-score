#!/bin/bash
# T-0008 语料第 4 步：对 manifest 里的每一页跑真实 ONNX 整页识别（可断点续跑）。
#
# 用法：
#   OMR_MODELS=$PWD/core/omr/models OMR_GSVM=/tmp/gsvm \
#   bash tools/omr-corpus/run_omr.sh /tmp/omr-corpus/corpus /tmp/omr-corpus/omr [并行数=1]
#
# 单页约 2 分钟（CPUExecutionProvider，M4 Pro 12 核，默认线程）。**建议串行（并行数 1）**：
# 2026-12-14 实测 4 路×4 线程每页 9–10 分钟、8 路×1 线程时系统换页、CPU 掉到个位数，
# 吞吐反而远低于串行；ORT CPU 默认线程 + 单页进程内存约 4 GB，并行前先确认内存余量。
# 已有的非空 $OUT/<id>.tsv 会跳过（断点续跑）。
set -euo pipefail
root=$(cd "$(dirname "$0")/../.." && pwd)
corpus=${1:?用法: run_omr.sh <corpus 目录> <输出目录> [并行数]}
out=${2:?用法: run_omr.sh <corpus 目录> <输出目录> [并行数]}
parallel=${3:-1}
models=${OMR_MODELS:-$root/core/omr/models}
gsvm=${OMR_GSVM:-/tmp/gsvm}
bin=$root/tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus
JAVA_HOME=$($root/_ci/jdk-home.sh) ${JAVA_HOME:+true}
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
mkdir -p "$out"
run_one() {
  local id=$1 page=$2
  if [ -s "$out/$id.tsv" ]; then echo "SKIP $id"; return; fi
  echo "START $id $(date +%H:%M:%S)"
  "$bin" recognize --page "$page" --id "$id" --models "$models" --gsvm "$gsvm" \
    --threads "${OMR_THREADS:-4}" --out "$out/$id.tsv"
  echo "DONE $id $(date +%H:%M:%S)"
}
export -f run_one
export root bin out models gsvm
tail -n +2 "$corpus/manifest.tsv" | awk -F'\t' '{print $1"\t"$4}' \
  | xargs -P "$parallel" -n 2 bash -c 'run_one "$0" "$1"'
echo ALL_DONE
