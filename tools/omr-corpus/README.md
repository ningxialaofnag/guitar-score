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
第 31 批起 TSV 末尾追加 `left_finger / right_finger / string_id` 三列（印刷指法/弦号，无则空；
指法 0=空弦不写入契约 `left_finger`，只在 GAPS 真值评估时另从源 XML 计数）。

## 已知限制

- 本目录默认的 20 页是「清晰印刷页」与**合成退化**的旧书样式；真实老扫描另见
  `docs/handoff/omr-public-real.md`（2026-12-15，10 页人工核验：7 页 CC0 + 3 页 CollabScore）。
  渲染器每页只有 1–2 行谱，内容比例远小于真实书页。
- 对比只按 (小节, 发声音高) 多重集匹配，不管 voice/onset、不管符干/符尾/连线；
  新 TSV 有精确 `quarterBeats`；旧 TSV 仍只对命中的音判 WHOLE/HALF/QUARTER。

## 真实老扫描（CC0 人工核验）

`public_real.py` 从 [liebharc/sheet-music-photos](https://github.com/liebharc/sheet-music-photos)
固定提交取 7 页带 `page.musicxml`（人工核验）的公版扫描，按 200 dpi 渲染后走
`truth` / `homr-kotlin` / `compare.py`。数据不进仓库。

```bash
~/.cache/homr-venv/bin/python tools/omr-corpus/public_real.py --out /tmp/omr-public-real
```

加上下面 3 页 CollabScore 后是 10 页真实老扫描，与清晰 10 页合成 T-0008 的 20 页口径；
结果与限制见 `docs/handoff/omr-public-real.md`。

3 页 CC0 真值（Mister Gallagher p1/p2/p3）的上游 `page.musicxml` 与扫描页分页错位；
`real_page_audit.py` 只在另外的 `truth-audited/` 里做两处结构修正（p1 合并被拆开的 2/4
小节；p2 最后一小节移到 p3 开头），并断言修正后小节数 22/17/17。原始 `truth/` 不动，
两个口径都可复跑；审计结果见 `docs/handoff/omr-public-real.md` §8。

```bash
~/.cache/homr-venv/bin/python tools/omr-corpus/real_page_audit.py \
    --out /tmp/omr-public-real --omr /tmp/omr-public-real/omr
# 产出 audited/*.musicxml、truth-audited/*.tsv、report-audited/
```

## 真实老扫描补充（CollabScore，CC BY-NC-SA 4.0）

`collabscore_real.py` 从 [collabscore/dataset](https://github.com/collabscore/dataset) 固定提交取
3 首 Saint-Saëns 的 p1：按 `page` 注释从人工校订的 MusicXML 里裁出第 1 页小节，并从
Gallica/BnF IIIF 下载原书扫描。该数据集是 **CC BY-NC-SA 4.0**，只用于内部非商业评测，
需显式 `--accept-noncommercial`，页面图/真值不进仓库。

```bash
# 先跑 public_real.py 得到 7 页；再 --append 追加这 3 页并重算 10 页报告
~/.cache/homr-venv/bin/python tools/omr-corpus/collabscore_real.py \
    --out /tmp/omr-public-real --append --accept-noncommercial
# 合并清晰 10 页，得到 T-0008 的 20 页口径
python3 tools/omr-corpus/t0008_summary.py \
    --clear /tmp/osmd-corpus-fixed/report-homr-kotlin-exact/report.json \
    --real /tmp/omr-public-real/report/report.json \
    --out /tmp/omr-public-real/report/t0008-20page.md
```

## 清晰现代印刷谱 30 页（GAPS 真实吉他 20 + OSMD 10）

阶段 5 的「自建三十页测试集」口径：OSMD 清晰 10 页（p01–p10，见上文 P0 语料）+ GAPS 20 页
（g01–g20，新增 `gaps_real.py`）。GAPS（[xavriley/GAPS](https://huggingface.co/datasets/xavriley/GAPS)，
MIT）是 300 首古典吉他独奏演奏的 MusicXML/MIDI/录音对齐数据；脚本钉 revision 与逐文件
SHA-256，取 20 首，只留 P1 五线谱（P2 TAB 不渲染），把 `transpose -12` 折成 8vb 谱号，
每首取前至多 20 小节，OSMD 渲染后 `homr-kotlin --guitar-8vb`。数据不进仓库。

```bash
CHROME_EXECUTABLE=... PLAYWRIGHT_CORE=... OSMD_BUNDLE=... \
  ~/.cache/homr-venv/bin/python tools/omr-corpus/gaps_real.py --out /tmp/omr-gaps-real
# OSMD 10 页用 homr-kotlin --guitar-8vb 重跑（/tmp/omr-clear30-osmd/）后合并：
~/.cache/homr-venv/bin/python tools/omr-corpus/merge_clear30.py \
  --osmd-dir /tmp/osmd-corpus-fixed --osmd-truth /tmp/omr-corpus/truth \
  --osmd-omr /tmp/omr-clear30-osmd --gaps /tmp/omr-gaps-real --out /tmp/omr-clear30
```

结果见 `docs/handoff/omr-clear30.md`：30 页 F1 **0.988**（OSMD 1.000 / GAPS 0.987），严格小节级
0.862，小节数/边界 30/30 页一致；GAPS 20 页自带 2177 个左手指法与 79 个右手 pima 真值，
待后续量化指法通道。

> 2026-12-15 第 37 批起 `homr-kotlin`（与 App 的 `HomrPipeline`）默认保留多声部同度的重复
> 音符 token（homr 参考的 `remove_duplicated_symbols` 会丢弃）；30 页指标变为 F1 **0.9896**、
> 严格小节级 **0.8868**。要复跑 homr 参考行为（旧基线）加 `--drop-duplicate-pitches`；
> 详见 `docs/handoff/omr-unison.md`、ADR-024。

## P0：外部引擎（homr）同台评测

`docs/handoff/omr-engine-benchmark.md` 记录了 2026-12-14 的 P0 结果。新增工具：

| 文件 | 作用 |
|---|---|
| `mask`（`omr-corpus` 子命令） | 走与 Kotlin 链一致的「去倾斜 → 版面切分 → TAB 系统涂白」，输出只含五线谱的整页 PNG，供外部引擎对照 |
| `render_osmd.js` | 用真实制谱引擎 OSMD（VexFlow）把 `sources.tsv` 的 20 份 MusicXML 渲染成完整清晰印刷页；`:ui:preview` 不画调号/拍号、符干、临时记号、连线，不能当准确率语料。**必须加 `--cancel-octave-clef-display`**：OSMD 3.0.0 会把 8vb 谱号再排版高一个八度，整页超出吉他音域（见 `omr-engine-benchmark.md` §3.2.2） |
| `build_printed_corpus.py` | 把 OSMD 渲染页做成 clear（p01–p10）+ 合成退化 oldbook（p11–p20）语料与 manifest（退化仍非真实扫描件） |
| `run_homr_pages.sh` | 对一组 PNG 逐页跑 homr（CPU、`--no-title`），输出 MusicXML 与耗时 |
| `homr_musicxml_to_tsv.py` | homr MusicXML → `compare.py` 口径 TSV；先把 homr 已折进 `<pitch>` 的 `clef-octave-change` 还原成标准书写音高，再按吉他 8vb 降 12 半音对齐发声音高；`--source-score` 自动按源谱八度谱号判断，`--normalized-xml` 可落盘标准 MusicXML |
| `fetch_homr_models.py` | 从 GitHub release 取 6 个 ONNX 模型（API 302 直链 + 并行 Range），校验 zip 并解压到已安装 homr 包目录；网络差时用 |
| `gaps_real.py` | GAPS 真实吉他 MusicXML 20 页：下载/校验 → 规范化（去 TAB、transpose→8vb、前 20 小节）→ OSMD 渲染 → truth → homr-kotlin → compare |
| `merge_clear30.py` | 把 OSMD 清晰 10 页与 GAPS 20 页合并成 30 页清晰集报告（只合并、不重识别） |
| `gaps_fingering.py` | GAPS 20 页的印刷左手指法（未圈 0–4）通道评估：truth 带指法列 → homr-kotlin --dump-fingerings → OMR MusicXML 再解析出 note_id→(小节,音高) → 与真值对齐后统计候选/挂接/挂对/误挂；第 32 批起还解析真值 XML 的原始 0 空弦判对错并计入附加精度；第 33 批起加右手 p/i/m/a 通道评估（GAPS 可见的 `<words>` 单字母按 direction 拍位归属最高音，`<pluck>` 页面不渲染不计；L/S 在本语料无真值）（第 31 批建，见 `docs/handoff/omr-fingering.md` §6.14–6.16） |
| `fingering_survey.py` | 真实出版谱指法四通道候选抽样（第 41 批）：逐页跑 `fingering/pima/digits` 并汇总 `all_*.tsv` + `summary.json/md`（候选数、有候选页、取值分布、检测耗时；`--skip-run` 复用、`--workers` 并发）；无真值只出候选计数，页面/TSV 不入仓库（见 `docs/handoff/omr-fingering.md` §6.22） |
| `real_sweep.py` | 真实曲谱 PDF 全量扫描：按 SHA-256 去重 → 逐页渲染（pypdfium2）→ homr 目录模式（批次共用 ONNX 会话）→ 逐页 XML/JSON/teaser + 汇总 `summary.md/json`；模板见文末「真实曲谱全量扫描」 |

OSMD 语料一键步骤（Node 依赖 `opensheetmusicdisplay@3.0.0` + `playwright-core` 不进仓库）：

```bash
cd /tmp && npm install opensheetmusicdisplay@3.0.0 playwright-core
cd /Users/kevin/看谱软件/guitar-score
OSMD_BUNDLE=/tmp/osmd-render/node_modules/opensheetmusicdisplay/build/opensheetmusicdisplay.min.js \
CHROME_EXECUTABLE=<chrome-headless-shell> \
PLAYWRIGHT_CORE=<playwright-core目录> \
  node tools/omr-corpus/render_osmd.js --repo . --out /tmp/osmd-render/printed-fixed --cancel-octave-clef-display
PY=/Users/kevin/.cache/homr-venv/bin/python
$PY tools/omr-corpus/build_printed_corpus.py --printed /tmp/osmd-render/printed-fixed --out /tmp/osmd-corpus-fixed
```

homr 侧（参考环境：`homr==1.0.0`、`onnxruntime==1.32.0`、CPU）：

```bash
# 1) homr CLI 跑整页（clear 与 oldbook 各一次）
HOMR_BIN=$HOME/.cache/homr-venv/bin/homr \
  bash tools/omr-corpus/run_homr_pages.sh /tmp/osmd-corpus/clear /tmp/homr-out/clear
# 2) MusicXML → TSV（--source-score 用于判断源谱是否有 8vb）
while IFS=$'\t' read -r id src; do
  $PY tools/omr-corpus/homr_musicxml_to_tsv.py \
    --xml /tmp/homr-out/clear/$id.musicxml --out /tmp/homr-out/tsv/$id.tsv \
    --id $id --source-score "$src" --normalized-xml /tmp/homr-out/normalized/$id.musicxml
done < tools/omr-corpus/sources.tsv
# 3) 同一口径对比（clear 与 oldbook 的 TSV 放同一个目录，manifest 用 /tmp/osmd-corpus-fixed）
$PY tools/omr-corpus/compare.py --corpus /tmp/osmd-corpus-fixed \
  --truth /tmp/omr-corpus/truth --omr /tmp/homr-out/tsv --out /tmp/homr-out/report
```

> homr 1.0.0 对带 `clef-octave-change` 的谱号已经把八度折进 `<pitch>`（8vb 谱号下写出的是发声音高），
> 但保留 8vb 谱号；`homr_musicxml_to_tsv.py` 与 P1 的 `Homr.kt` 都会先还原成标准 MusicXML 书写音高。
> 2026-12-15 之前没有这一步的 P0 数字基于 OSMD 画高一八度的错误语料，已作废（勘误见
> `docs/handoff/omr-engine-benchmark.md` §3.2.2）。

> homr 的模型（6 个 ONNX，来自 release `onnx_checkpoints`）与 venv 都在 `~/.cache/`，不进仓库。
> 模型清单、SHA-256 与许可核查见 `docs/handoff/omr-engine-benchmark.md`、`docs/handoff/omr-homr-license.md`。

## 真实曲谱全量扫描（无人工真值）

`~/Downloads/曲谱` 是作者 2026-12-15 提供的真实出版/扫描曲谱目录（25 份 PDF、1888 页；SHA-256
去重后 23 份、1644 页）。`real_sweep.py` 用 homr venv 的 Python 运行：

```bash
~/.cache/homr-venv/bin/python tools/omr-corpus/real_sweep.py \
  --pdf-dir ~/Downloads/曲谱 --out /tmp/real-corpus/sweep \
  --jobs 3 --batch-pages 8 --timeout-sec 900
# 断点续跑：直接重跑同一命令；只重跑失败页加 --retry-failed；只重写报告加 --report-only
# 快速摸底：--max-pages-per-pdf 3 或 --only 塔雷加
```

输出：`pages/<doc_id>/pNNNN.musicxml|json`、`teasers/<doc_id>/pNNNN.jpg`（缩小叠加图）、
`logs/`、`pages.tsv`、`summary.md/json`。状态 `ok / no_staff / error / timeout`；`no_staff`
多半是封面、目录、空白或纯 TAB 页。指标只有小节/系统/音符/休止/和弦/调号/拍号/谱号与吞吐，
**没有音符级准确率**（没有真值）。当前扫描结果见 `docs/handoff/omr-real-corpus.md`（完成后填）。

## P1：homr 接入验证（`homr` 子命令）

`omr-corpus homr` 调用外部 homr CLI（进程调用，不拷贝 homr 代码）产出 MusicXML，再用现有
`core/musicxml` 解析器进内部 Score；可选 `--tsv`（compare.py 同口径）和 `--library <目录>`
（按 ADR-006 写入 `<score_id>.musicxml` 曲库文件）。说明与实测见 `docs/handoff/omr-homr-p1.md`。

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew :tools:omr-corpus:installDist
BIN=tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus
HOMR_BIN=$HOME/.cache/homr-venv/bin/homr "$BIN" homr \
  --page page.png --out page.musicxml --tsv page.tsv --id page \
  [--library <曲库目录>] [--timeout-sec 300]
```
