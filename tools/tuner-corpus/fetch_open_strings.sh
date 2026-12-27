#!/usr/bin/env bash
# 下载 Meta Open Sound 的 Meta Nylon Guitar 六根空弦 × 3 动态层（CC0 1.0），
# 校验 SHA-256 并用 ffmpeg 解码成 48 kHz 单声道 16-bit WAV，供 TunerRealAudioTest 使用。
# 外部语料不进仓库。
#
# 用法：tools/tuner-corpus/fetch_open_strings.sh [输出目录]
#       默认输出 build/tuner-corpus；需要 curl、ffmpeg、python3。
set -euo pipefail

ROOT=$(cd "$(dirname "$0")/../.." && pwd)
OUT=${1:-"$ROOT/build/tuner-corpus"}
COMMIT=514c926efecdb3c7812bf00eedf8e5c8d61dd681
BASE="https://raw.githubusercontent.com/facebookincubator/Meta-open-sound/$COMMIT/systems/instruments/meta-nylon-guitar"

command -v curl >/dev/null || { echo "需要 curl" >&2; exit 1; }
command -v ffmpeg >/dev/null || { echo "需要 ffmpeg" >&2; exit 1; }
command -v python3 >/dev/null || { echo "需要 python3" >&2; exit 1; }

SAMPLES=(
  INSGuitarNylon_StringLowE_Vel01Finger_E2_01.ogg
  INSGuitarNylon_StringLowE_Vel02Pick_E2_01.ogg
  INSGuitarNylon_StringLowE_Vel03Pick_E2_01.ogg
  INSGuitarNylon_StringA_Vel01Finger_A2_01.ogg
  INSGuitarNylon_StringA_Vel02Pick_A2_01.ogg
  INSGuitarNylon_StringA_Vel03Pick_A2_01.ogg
  INSGuitarNylon_StringD_Vel01Finger_D3_01.ogg
  INSGuitarNylon_StringD_Vel02Pick_D3_01.ogg
  INSGuitarNylon_StringD_Vel03Pick_D3_01.ogg
  INSGuitarNylon_StringG_Vel01Finger_G3_01.ogg
  INSGuitarNylon_StringG_Vel02Pick_G3_01.ogg
  INSGuitarNylon_StringG_Vel03Pick_G3_01.ogg
  INSGuitarNylon_StringB_Vel01Finger_B3_01.ogg
  INSGuitarNylon_StringB_Vel02Pick_B3_01.ogg
  INSGuitarNylon_StringB_Vel03Pick_B3_01.ogg
  INSGuitarNylon_StringHighE_Vel01Finger_E4_01.ogg
  INSGuitarNylon_StringHighE_Vel02Pick_E4_01.ogg
  INSGuitarNylon_StringHighE_Vel03Pick_E4_01.ogg
)

mkdir -p "$OUT/ogg" "$OUT/wav"
curl -fsSL --retry 5 --retry-delay 2 --retry-all-errors --max-time 60 "$BASE/SHA256SUMS" -o "$OUT/SHA256SUMS"

for name in "${SAMPLES[@]}"; do
  ogg="$OUT/ogg/$name"
  if [ ! -s "$ogg" ]; then
    curl -fsSL --retry 5 --retry-delay 2 --retry-all-errors --max-time 120 "$BASE/ogg/$name" -o "$ogg"
  fi
  wav="$OUT/wav/${name%.ogg}.wav"
  if [ ! -s "$wav" ]; then
    # -nostdin 必须加：ffmpeg 默认会读 stdin，在 while/for 循环里会把下一个文件名吃掉一个字符。
    ffmpeg -nostdin -v error -y -i "$ogg" -ac 1 -ar 48000 -c:a pcm_s16le "$wav"
  fi
done

python3 - "$OUT" <<'PY'
import hashlib, os, sys

out = sys.argv[1]
sums = {}
with open(os.path.join(out, "SHA256SUMS")) as fh:
    for line in fh:
        parts = line.split()
        if len(parts) >= 2:
            sums[os.path.basename(parts[1])] = parts[0]

checked = 0
for name, expected in sums.items():
    if not name.startswith("INSGuitarNylon_"):
        continue
    path = os.path.join(out, "ogg", name)
    if not os.path.exists(path):
        continue
    actual = hashlib.sha256(open(path, "rb").read()).hexdigest()
    if actual != expected:
        raise SystemExit(f"SHA-256 mismatch: {name}")
    checked += 1
if checked != 18:
    raise SystemExit(f"expected 18 open-string samples, got {checked}")
print(f"SHA-256 ok: {checked} samples (Meta Open Sound / Meta Nylon Guitar, CC0 1.0)")
PY

echo
echo "现在可以运行："
echo "  TUNER_REAL_AUDIO_DIR=\"$OUT/wav\" ./gradlew :ios:app:jvmTest --tests '*TunerRealAudioTest*'"
