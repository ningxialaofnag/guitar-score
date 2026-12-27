# 主真值集与严格评测口径（R206）

## 1. 主集

**《Un Sueño en la Floresta》— Agustín Barrios Mangoré，完整 10 页。**

- 来源：本机 `~/Downloads/曲谱/杨雪霏[Romance.De.Amor]专辑全谱b.pdf`，
  SHA-256 `4f8f5d58a2503bed3b18c50102d0f69c196b64efe4e64e5b2eb598b74d7897e7`；
  PDF 第 6–15 页（书内 P41–P50）。PDF 不是本仓库文件（版权在书，不复制进仓）。
- 页图：`pypdfium2` 300 dpi 灰度，每页 2481×3509；逐页 SHA-256 见 provenance。
  这些页图在 `/tmp/gs-quality/sueno/pages`（临时，不随仓）。
- 逐页真值小节范围（1-based，闭区间）：

| 页 | 小节 | 页 | 小节 |
|---|---:|---|---:|
| p01 | 1–25 | p06 | 87–98 |
| p02 | 26–37 | p07 | 99–110 |
| p03 | 38–49 | p08 | 111–122 |
| p04 | 50–61 | p09 | 123–134 |
| p05 | 62–86 | p10 | 135–150 |

合计 150 小节，R213 订正后 2111 个发声音符、40 个休止符、9 个倚音；印刷有 6 个延音标记、2 条连音线、
多处 tuplet。

## 2. 真值从哪里来（不是待评测系统生成）

- 采用 **PDMX（Public Domain MusicXML dataset，CC0 1.0）** 中外**人类制谱**的 MusicXML：
  [ScoreTail 页面](https://scoretail.com/en/sheet-music/un-sueo-en-la-floresta-agustin-barrios-agustn-barrios-mangor-qmxtyvjh)，
  下载的源文件 SHA-256 `ea6e1979…`；PDMX 记录路径
  `mxl/15/44/QmXtyvJhbjHr6ncnMPPD8rtADBJ8sMn98pHbeLHbex4ZSp.mxl`。原始下载只在
  `/tmp/pdmx`，不入仓。
- 本机**没有**用 OMR 输出来生成或修正真值。初版与印刷版对照只做了两项订正，并保留哈希：
  1. 全部 `<pitch><octave>` 提升 1（+12 半音）。源 PDMX 首小节为 D3/B3/G4 + G2，
     本地印刷 P41 第 1 小节为 D4/B4/G5 + G3；8vb 谱号仍保留。订正后 p01 中 15/25 小节
     的 OMR 发声音高多重集（仅作线索，不是真值依据）与真值完全相等。
  2. 第 21 小节写明 6/8（本地印刷可见；源文件把 6/8 写在第 23 小节）。
- 提交的 [truth.musicxml](truth/un-sueno-en-la-floresta/truth.musicxml) 是 R213 数据争议订正后的 150 小节
  MusicXML（SHA-256 `bb26e3e8…` 见 provenance；R206 旧版归档为 `history/truth-r206.musicxml`，
  R213 p01 订正后/p02–p03 订正前的中间版归档为 `history/truth-r213-p01.musicxml`，
  SHA-256 `f4fa74cc…`）。每页的范围为
  [page-map.json](truth/un-sueno-en-la-floresta/page-map.json)。
- 已知边界：这是「外部人类制谱 + 本机对照印刷谱校准」，不是第二位演奏者的双盲重校；
   若后续发现任何一处与印刷不符，按数据争议流程只改真值、记录旧新哈希并全量重跑，不能
   在测试及格边缘改真值。真值不得由本机 OMR 自动改写。
- **R213 数据争议订正（D-024/D-025）**：p01 的 m3/m4/m6 做最小字段修正，m20/m23/m24/m25
  换成独立仲裁确认的印刷字面事件；旧新哈希、逐事件证据、旧版归档与 p01 全量重评见
  [disputes/D-024-D-025.md](disputes/D-024-D-025.md)。
- **R213 数据争议订正（D-027）**：p02–p03 共 24 小节按印刷谱重建字面事件（不是改候选让测试变绿）。
  全段是 6 组×4 个写出三十二分；18 小节附点二分持续低音＋5 个八分内声部，m41/42/49 为六音八分
  低声部，m46–48 为附点四分低音＋附点四分休止＋5 个内声部；另订正多处临时变音/八度/声部。
  新 p02/p03 各 360 发声音符、p03 有 3 个休止事件；仲裁表与执行脚本见
  [disputes/D-027.md](disputes/D-027.md)、[仲裁报告](evidence/R213/truth-dispute-p02p03/report.md)。
  p01 语义事件未变；这一数据订正不等同于已经跑过 p02/p03 候选。

## 3. 指标定义（`tools/omr-corpus/strict_compare.py`）

解析以印出事件为单位；`<backup>/<forward>` 决定每事件在一小节内的真实 onset；拍换算成
quarter-beat 的 `Fraction`（不做 0.25 拍容差）。发声音高 = 写谱 MIDI + 谱号八度位移
（吉他 8vb 为 −12）+ transpose。任何字段必须严格相等。

每小节内用保序 DP 做诊断配对（成对代价须小于删除+插入 20；否则一侧是漏、另一侧是多）。
「全对」不看诊断配对，只看无差错的严格相等事件。主要字段：

- **逐音严格正确**：同小节、发声音高、写谱拼写（step/alter/octave）、onset、时值、tuplet
  (`time-modification` actual:normal)、是否倚音、延音标记类型全部相等。主指标
  `strict_note_accuracy = 严格正确的发声音符数 / 真值发声音符数`（含倚音；休止符单独报）。
- **错识 / 漏音 / 多音**：配对但至少一个必需字段不等 / 真值事件没配对 / 识别事件没配对。
  每种字段错误分别计数（pitch、spelling、onset、duration、tuplet、grace、tie、…）。
- **节奏正确率**：在诊断配对中，同小节 onset、时值、tuplet、倚音身份相等（音高可错）
  ÷ 真值发声音符数；另列休止符。
- **整曲全对** = 10 页全部逐事件严格正确（含声部/和弦分组、休止、拍号/调号/谱号有效状态
  与小节数），不是平均分。**整曲零错** = 无错识、无多音、无分组错、无结构错；
  **整曲零漏** = 无漏音/漏休止。三项分别报告，不互相替代。
- **声部/和弦分组**：每个 `(小节,onset,voice,staff)` 的发声音高/写谱音高多重集签名必须
  相等，且 `voice`、`staff` 相等；作为独立字段，不混入逐音主指标但进入「全对」。
- **结构**：页小节数必须相等；每个共同小节的有效拍号（beats/beat-type）、调号 fifths、
  谱号（sign/line/clef-octave-change）逐小节比对。小节按页内下标严格对齐，不做跳过
  小节的「对齐 F1」美化。
- **休止**：与发声音符同法配对，严格正确另报；休止漏/多也计数。
- **延音/连音**：每个事件的 tie 标记类型（start/stop）比对；连音线按
  (起小节,起 onset,起发声音高) → (止小节,止 onset,止音高) 的完整弧比对。
- **tuplet / 倚音**：tuplet 比值和倚音身份在逐音严格项内；三者错都归类列出。

只有两个数值同时存在才算一条「错误」证据：真值事件身份 + 识别对应/缺失。报告同时保存
每页每小节的 `truth_events/pred_events/strict_core/strict_full/miss/extra` 到
`strict-report.json`。

## 4. 对比方式

```bash
PY=/usr/bin/python3
$PY tools/omr-corpus/strict_compare.py \
  --truth docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml \
  --truth-page-map docs/quality/truth/un-sueno-en-la-floresta/page-map.json \
  --omr-dir /tmp/gs-quality/sueno/omr \
  --out /tmp/gs-quality/sueno/strict-report
```

OMR 页图为 `/tmp/gs-quality/sueno/pages/p01.png`…`p10.png`；当前页版本用
`omr-corpus homr-kotlin --page … --out … --guitar-8vb --skip-tab-systems --threads 4` 生成。
`homr-kotlin` 每页独立识别，输出页内小节从 1 重新编号，和 App 的逐页队列一致；与 PDF
页内小节下标比较，不假定跨页小节号自动连续。

## 5. 独立困难回归

- **辅助集 A（不并入主表）**：既有 GAPS 20 页真实古典吉他 MusicXML 渲染页中的
  g02/g05/g15（复调、重复低音、半音/声部）与 OSMD 清晰 10 页。它们是外部人工/对齐数据，
  不是本机的 OMR 输出；继续用作高难度与防过拟合回归。
- **辅助集 B**：既有 10 页真实老扫描审计集（原为声乐/钢琴、非吉他、无吉他指法），
  只用于检查扫描泛化，不能代表吉他谱。
- 每次准确率改动必须同时检查上面辅助集的已测指标，主集与辅助集各自列表，不混分母。
