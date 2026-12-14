# tools/omr-corpus —— T-0008 20 页自建准确率语料

纯 JVM 验证/装配模块（不是业务模块；`core/` 依赖方向表不变）。它把「20 页自建样本」做成可重跑的流水线：

1. **渲染**：`render_pages.sh` 用 `:ui:preview` 把 `sources.tsv` 里的 20 份 MusicXML
   （5 首黄金集 + 10 段技术路线练习 + 4 份 MusicXML 样例 + 1 份转谱示例）各渲染成一页 1240×1754 白底 PNG；
2. **裁剪 / 退化**：`prepare_corpus.py` 裁掉页面空白，得到 10 页清晰印刷页（`clear/p01–p10`），
   并把 p11–p20 退化成「老教材扫描件」样式（轻微旋转、泛黄纸面、污渍、高斯模糊、噪声、
   降分辨率与 JPEG 压缩）→ `oldbook/p11–p20`。**这是合成退化，不是真实旧书扫描件**；
3. **真值**：`omr-corpus truth` 从 MusicXML 导出印出音符的 TSV 真值（小节、onset、时值、发声音高 MIDI）；
4. **识别**：`omr-corpus recognize` 用真实 onnxruntime + `core/omr/models` 的 unet/seg
   与 `/tmp/gsvm` 的 4 个 GSVM 权重跑整页 `OmrPageRecognizer`，每页输出 TSV；
5. **对比**：`compare.py` 计算音符级 P/R/F1、小节级准确率、时值准确率，输出 `report.{md,json}`。

模型与权重都不进仓库（许可仅研究，见 ADR-011）。

## 一键步骤

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew :tools:omr-corpus:installDist
BIN=tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus
PY=/Users/kevin/.dsh/dsh-runtimes/dsh-primary-runtime/dependencies/python/bin/python3

bash tools/omr-corpus/render_pages.sh /tmp/omr-corpus/render
$PY tools/omr-corpus/prepare_corpus.py --render /tmp/omr-corpus/render --out /tmp/omr-corpus/corpus

mkdir -p /tmp/omr-corpus/truth
while IFS=$'\t' read -r id src; do
  $BIN truth --score "$src" --out "/tmp/omr-corpus/truth/$id.tsv"
done < tools/omr-corpus/sources.tsv

# 单页约 2 分钟（CPUExecutionProvider，M4 Pro 12 核，默认线程）。
# 实测并行反而更慢（4 路×4 线程每页 9–10 分钟、8 路×1 线程触发换页），建议串行：
OMR_MODELS=$PWD/core/omr/models OMR_GSVM=/tmp/gsvm \
  bash tools/omr-corpus/run_omr.sh /tmp/omr-corpus/corpus /tmp/omr-corpus/omr 1

$PY tools/omr-corpus/compare.py --corpus /tmp/omr-corpus/corpus \
  --truth /tmp/omr-corpus/truth --omr /tmp/omr-corpus/omr --out /tmp/omr-corpus/report
```

## 真值口径

`truth` 输出 MusicXML 的**印出**事件（不按反复展开），按
`(measure_index, onset_tick, voice_index, note_id)` 排序，跳过休止符；`pitch_midi` 是契约的发声音高
（吉他记谱低八度）。20 份源谱都只占 1 页，所以真值小节 0..N 与单页版面一一对应。

## 已知限制

- 20 页都是本项目渲染器生成的「清晰印刷页」与**合成退化**的旧书样式；没有真实老教材扫描件
  （要拿到真实扫描件才能关 T-0008）。渲染器每页只有 1–2 行谱，内容比例远小于真实书页。
- 对比只按 (小节, 发声音高) 多重集匹配，不管 voice/onset、不管符干/符尾/连线；
  时值只对命中的音判 WHOLE/HALF/QUARTER，八分及更短/UNKNOWN 算不可判。
