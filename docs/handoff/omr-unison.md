# 多声部同度音符保留（T-0507 第 37 批）

> 2026-12-15 · A6。改动：`core/omr` homr 词表清理保留同一和弦内同音高、同位置的重复
> note token；产品路径默认开启，homr 参考对照显式关闭。细则与决定见 ADR-024。

## 1. 问题与证据

- 第 36 批后 GAPS 20 页（清晰现代印刷谱）基准：真值 4853 音、OMR 4793 音、命中 4760、
  缺 93（精确率 0.9931、召回率 0.9808、F1 0.9869；严格小节级 329/396 = 0.8308）。
- 按 `(小节, 音高)` 统计缺失：93 个缺失音里 **82 个（88%）** 落在「OMR 在该小节已有同音高、
  但数量比真值少」这一类。
- 例：g02 第 1 小节真值有 A4 三次（onset 1.0 一次、3.0 两次）与 F#3 两次（同 onset）；
  真值 MusicXML 里这是不同声部同时发同一音，谱面渲染成两个并排/轻微错开的音符。
- homr 的解码器对这类同度会输出两条同音高、同位置的 note token（在 Python homr 的
  `_remove_duplicated_piches` 打点：g02 的 F#3 同时出现 `note_8` + `note_2`，A4 出现
  `note_8` + `note_4`）；随后 `remove_duplicated_symbols` → `_remove_duplicated_piches`
  按 `pitch + position` 去重、只留一条，于是丢音。Kotlin 移植原样复刻了这个去重。
- 试验（Python homr + 同一判分脚本，g02）：不去重 209→222 音、缺 18→5、严格小节 6→15，
  没有多出任何音。按 x 坐标差阈值保留时：全部保留 222 / 阈值 4 219 / 8 与 10 218 /
  24 回到 209；小间距（≤4 px）的重复在真值里同样是真音，所以没有理由只保留大间距的。

## 2. 改动

- `HomrSymbolCleanup.cleanupRemoveDuplicatedPitches(chord, keepDuplicateNotes)`：开启时保留
  同一和弦内重复的 **note** token（每条保留自己的时值与坐标）；**rest** 仍按参考去重
  （重复休止符 token 会改变小节时值）。默认 `false` 与 homr 参考行为一致。
- `HomrSymbolCleanup.removeDuplicatedSymbols` / `cleanUpVoice` 增加同名参数透传；
  `HomrStaffParser.parseStaffs` 增加 `keepDuplicatePitchNotes` 并传给 `cleanUpVoice`。
- `HomrPipeline` 增加 `keepDuplicatePitchNotes: Boolean = true`（**产品默认**，iOS/Android
  识别入口与 CLI 自动生效；其余清理行为不变）。`HomrFullPipelineParityTest` 显式传
  `false`，继续对照 homr 参考 token 流。
- CLI `omr-corpus homr-kotlin` 新增 `--drop-duplicate-pitches`，回到 homr 参考行为，供基线
  复跑与排查。
- 测试：`HomrSymbolsTest.duplicatePitchNotesAreKeptOnlyWhenRequested`（默认一条、开启两条
  且保留各自时值）、`duplicateRestsAreStillDroppedWhenKeepingDuplicateNotes`。

## 3. 验证

GAPS 20 页（同一脚本；旧 = 当前代码 `--drop-duplicate-pitches`，新 = 默认；
`/tmp/omr-gaps-real/{omr,omr-b37}`）：

| 指标 | 旧（参考行为） | 新 |
|---|---:|---:|
| OMR 音符 | 4793 | **4810**（+17） |
| 命中 | 4760 | **4777**（+17） |
| 精确率 | 0.9931 | 0.9931 |
| 召回率 | 0.9808 | **0.9843** |
| F1 | 0.9869 | **0.9887** |
| 严格小节级 | 329/396（0.8308） | **341/396（0.8611）** |
| 命中时值 | 4448/4760（0.9345） | **4471/4777（0.9359）** |

- 变化页：g01 399→400（小节 19→20，达到 20/20）、g02 209→222（6→15）、g07 464→466
  （10→11）、g10 522→523（16→17）；其余 16 页不变。**没有任何页命中数下降**，多出的 17 个
  音全部命中（FP 保持 33）。
- 清晰 30 页（OSMD 10 + GAPS 20）：真值 5282、OMR 5222→**5239**、命中 5189→**5206**、F1
  0.9880→**0.9896**、严格小节级 419/486 = 0.8621→**431/486 = 0.8868**、命中时值
  4877/5189 = 0.9399→**4900/5206 = 0.9412**；OSMD 10 页仍 429/429 音、90/90 小节（逐页
  重跑一致）。
- 10 页真实老扫描（T-0008 语料，`/tmp/omr-public-real`）：keep 与参考行为**逐页完全一致**
  （OMR 2455、命中 2109、F1 0.8599、严格小节 115/157、命中时值 1996/2109），没有多出音。
  注：以当前代码重跑参考行为得到的小节/时值（115/157、1996/2109）与 T-0008 记录
  （114/157、1960/2108）略有不同，来自 T-0008 之后的管线改动（例如第 22 批灰度 PNG
  从 getRGB 改为栅格直读），不是本批造成的。
- 测试：`:core:omr:jvmTest` 239→**241**、`:tools:omr-corpus:test` 19、`:ios:app:jvmTest`
  102、`:core:omr:compileKotlinIosArm64` 通过。

## 4. 复现

```bash
./gradlew :tools:omr-corpus:installDist
BIN=tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus
# 新行为（默认，产品 = App 行为）
$BIN homr-kotlin --page /tmp/omr-gaps-real/corpus/g02.png \
  --out /tmp/g02.musicxml --tsv /tmp/g02.tsv --id g02 --guitar-8vb
# 参考行为（旧基线）
$BIN homr-kotlin --page /tmp/omr-gaps-real/corpus/g02.png \
  --out /tmp/g02-ref.musicxml --tsv /tmp/g02-ref.tsv --id g02 --guitar-8vb \
  --drop-duplicate-pitches
python3 tools/omr-corpus/compare.py --corpus /tmp/omr-gaps-real/corpus \
  --truth /tmp/omr-gaps-real/truth --omr /tmp/omr-gaps-real/omr-b37 --out /tmp/omr-gaps-real/report-b37
```

## 5. 限制

- 只恢复解码器**已经输出两条同音同位置 token** 的同度；解码器只输出一条的情况（g11 的
  15 个缺失音没有变化）在清理层找不回来。
- 同名同位置重复 token 全部保留；如果模型把同一个符头重复预测两次，也会被保留成多出的音。
  GAPS 20 页与真实老扫描 10 页都没有出现（FP 不变）；真实吉他扫描 138 页没有逐音真值，
  未做全量误报统计。
- 真实扫描/手写/拍照/真机耗时仍未测；**T-0507 仍 doing**。
