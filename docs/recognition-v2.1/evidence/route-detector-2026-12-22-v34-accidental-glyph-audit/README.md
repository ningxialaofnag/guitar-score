# v34 inline 变音号 65 行：sharp 41/48、natural 8/9 真命中，flat 0/5 且真15全漏，dsharp 1/3 真且漏6

> **v39/D-086 更正**：原判的 15 个 inline flat 实为 v25 已登记的 15 个 `å`/aring grace 短符干顶端装饰字形（15/15 精确双射）；六页真 inline 变音号是 56（flat 0），不是 71。`accid_flat` 5/5 假仍成立，但「真15全漏/recall 0/15」撤回；总计召回改 50/56=89.2857%。本目录原 JSON/脚本不改，见 [v39 纠正审计](../route-detector-2026-12-22-v39-aring-flat-correction/README.md)。

2026-12-22。计划出处：`ROUTE-v2.3` §39 下一步；V21-203。只读重读同一六页 Sor PDF，使用 v22 的 35 系统 staff band、v30 的关键调号字形真值来排除系统调号；未读/重跑 detector，未改阈值、桥接、冻结契约、规则/引擎、模型或产品，未写 `LineResult`、`Score`、`MusicXML`、`AcceptedPage` 或证据包。

## 1. 独立 PDF 真值

`extract_accidental_truth_v34.py` 只读 PDF Type3 音乐字体、矢量路径、v22 staff band 和 v30 调号组，不读 raw：

- 音乐字体中 `accidental_like` 字形共 **174**：`#` /numbersign **143**（sharp形）、`å` /aring **15**（flat形）、`n` /n **9**（natural形）、`¿` /questiondown **7**（x形 double-sharp）。  
- v30 的 38 个调号组占用其中 **103** 个（sharp 102 + natural 1：p002-s04 `##n` 的 n），排除后 **inline note-area 字形 71** = **sharp 41、natural 8、flat 15、double-sharp-x 7**。  
- 另存旁证几何清单：音乐字体数字 **470** 个（0–9全量，仅字形 origin 清单，不赋所有数字的指法语义）；非虚线0.5pt短非水平直线 **16** 段（长3–15pt、|dy/dx| .02–.6）；黑色填+描边三三次 Bézier 曲线弧 **75** 个（`type='fs'`，仅几何，不判 tie/slur）。

所有真值来自同一 PDF（SHA-256 `e416dca7…b81788507`）；脚本没有 raw 输入。

## 2. 65 条 raw `accid_*` 一对一几何对账

匹配规则：同页同系统，raw 框（外扩≤1pt）包含一个唯一 inline 字形的 origin；按 origin 离框的距离从小到大贪心，每个字形只可被一条 raw 用一次（避免指法框抢走已由正确 raw 拥有的真 sharp）。已接受的50条全部 **raw 类实际等于 glyph kind**（脚本断言），不存在跨类误配。65/65 无 attrs。

| raw 类 | raw 行 | 命中真 inline 字形 | 假 raw 行 | inline 真字形总数 | 被漏真字形 | 真命中 conf | 假行 conf |
|---|---:|---:|---:|---:|---:|---|---|
| `accid_sharp` | 48 | **41** | 7 | 41 | **0** | .932–.999 | .084–.607 |
| `accid_natural` | 9 | **8** | 1 | 8 | **0** | .972–.999 | .072 |
| `accid_flat` | 5 | **0** | 5 | 15 | **15** | — | .053–.958 |
| `accid_dsharp` | 3 | **1** | 2 | 7 | **6** | .514 | .069–.096 |
| **合计** | **65** | **50** | **15** | **71** | **21** | — | 4/15条≥.5 |

仅六页已见集的 raw 候选级核算：precision **50/65=76.9231%**、recall **50/71=70.4225%**；这不是整本/产品准确率，不据此判音高、临时记号作用域、和声或音准。

### 2.1 真实命中的部分

- **sharp**：41/41 个 inline `#` 字形全部被41条 raw `accid_sharp` 一一命中，无多漏；真命中 conf .932–.999。另7条假 sharp 都是印刷数字区域（见2.2）。
- **natural**：8/8 个 inline `n` 全部被8条 raw `accid_natural` 一一命中，无漏；真命中 conf .972–.999。另1条假 natural 只对上印刷数字4。
- **double-sharp-x**：只有 p004-s05 det50（conf .514）对上 inline `¿` origin(452.13,598.31)，这是唯一真命中。
- **flat**：**0条** raw `accid_flat` 对上15个 inline `å`（flat形）字形；15个真字形全部没有被任何 `accid_*` raw 框命中。

### 2.2 15 条假 raw 行实际是什么

`audit_accidental_glyphs_v34.py` 在 raw 未匹配 real inline accidental 后，独立查：origin在框±.75pt 的印刷数字字形、两端在框±.5pt 的短非水平矢量段、与框相交的曲线弧。分类：

| 假来源 | 行数 | 明细/复核 |
|---|---:|---|
| 印刷数字字形区域 | **13** | 11条框住上下叠置的两个指法数字（0/2、1/2、1/3等），2条分别只框住单个数字4、单个数字1；数字 origin/char 均在审计 JSON 逐条保存 |
| 短非水平矢量线 | **1** | p003-s06 det55 `accid_dsharp` conf.096：框内只有短斜直线 (292.56,713.0)–(300.0,711.5)，不是变音号 |
| 三次曲线弧 | **1** | p004-s05 det48 `accid_flat` conf.538：框内只覆盖 drawing268 的黑色曲线弧（bbox[351.5,606.31,360.0,611.81]，与 raw 框 IoU .7508），不是 flat 字形；不命名其 tie/slur 语义 |

**高置信假行 4/15（≥.5）**：`p002-s06 det41 accid_flat .958` 实际框住数字1/2叠置；`p003-s02 det44 accid_flat .897` 也是数字1/2叠置；`p004-s05 det48 accid_flat .538` 是曲线弧；`p005-s05 det60 accid_sharp .607` 是数字1/3叠置。尤其两条≥.89的 flat 假行不能当变音号，也不能因落在指法数字上就写入指法字段（D-044/Q-01仍未决）。

**新登记（全部未修）**：

- **D-079**：`accid_flat` 5/5 假（其中 .958/.897 是叠置指法数字、.538 是曲线弧，另两条 .23/.053 也是印刷数字区域），真实 inline flat 15/15 全漏；flat 类在该六页的候选 precision=0、recall=0。
- **D-080**：`accid_dsharp` 3行只1真，另2假（p003-s06 det55 .096 短斜线、p005-s02 det77 .069 数字0/2区域）；7个真实x形双重升号 glyph 仅命中1个、漏6个（recall 1/7）。
- **D-081**：`accid_sharp` 41/41真字形全召回但多出7条假（p002-s02 det50 .204、p002-s02 det51 .084、p005-s02 det76 .192、p005-s04 det77 .280、p005-s04 det78 .276、p005-s05 det60 .607、p006-s06 det78 .097），7/7均框到印刷数字（最高 .607 的1/3叠置）。
- **D-082**：`accid_natural` 8条真（全召回）多1条假：p005-s05 det66 conf.072 框到印刷数字4，不是natural字形。

## 3. 边界与结论

- v29/v32 指出“变音号需要独立印刷字形证据”：本轮已给六页已见集的 **71个 inline 字形和50个匹配raw行**；但不写 `RecognitionEvent.alter`（需音高/作用域解决）、不改 D-044/Q-01 的独立字形证据字段、不写 `LineResult`/Score。真实临时升/降/还原号的作用范围、是否延续到同小节后续音、与最终半音值的关系均未在本轮求解；raw 错类或指法数字不能直接当 alter。
- `accid_sharp`/`accid_natural` 的真命中说明真实符号部分，但 flat/dsharp 的漏/假、以及 15 条假行都需留账；不调阈值、不删候选、不把低置信一概当假（仍有真 sharp conf .932等高值而假也有 .958）。下一轮不得据本例修阈值或绕行。
- `#`/`å`/`n`/`¿` 字形身份与 `keySig` 分组排除是字体/几何事实，未做调名、八度、和声拼写或实际演奏效果推断；`accidental_like` 指 PDF 可见字形，不声称全六页以外无其他记号。六页是已见 Sor 切片，非盲测/整本准确率。
- 未改冻结契约/阈值/桥接/规则/引擎/模型/产品，未造 `LineResult`/`Score`/`MusicXML`/`AcceptedPage`/证据包；Q-01–Q-05 不变。

## 4. 复现与哈希

```bash
D=docs/recognition-v2.1/evidence/route-detector-2026-12-22-v34-accidental-glyph-audit
/tmp/r210-candidates/venv-oemer/bin/python "$D/extract_accidental_truth_v34.py" \
  --out "$D/sor-accidental-glyph-truth-v34.json"
python3 "$D/audit_accidental_glyphs_v34.py" \
  --out "$D/accidental-glyph-audit-v34.json"
```

真值与审计各在两个异路径输出复跑；各自与仓库版本 `cmp` 逐字节相同，两路之间也相同。SHA-256：

- `extract_accidental_truth_v34.py`：`3e737116087d95ebc70d046c41a909300b0d94c16cb4c028fb8c14214faec533`
- `audit_accidental_glyphs_v34.py`：`daff2e7cdd4b4cf646ce51a1c6aac2bf4277bb8a58f8b4844597bb764a5a867a`
- `sor-accidental-glyph-truth-v34.json`：`87758f5d4fff3412cd242d153f3355c4f6877206c5b8cb784c7a497ebaee0634`
- `accidental-glyph-audit-v34.json`：`b2db02ba833d9ae0fb905260bc4687e71b7e8d4dbd2395a1a2fc745de9f5b878`

## 5. 收尾

- **计划出处**：`ROUTE-v2.3` §39 下一步；V21-203。
- **完成项**：从独立PDF字形/矢量取全174个accidental-like字形，依v30调号组排除103个，得71个inline（sharp41/natural8/flat15/dsharp7）；另取470数字、16短斜线、75曲线弧作诊断。对账65条raw accid：50真、15假、漏21；sharp 41/41、natural8/8全召回；flat0/5真且15全漏；dsharp1/3真且漏6。15假中13为印刷数字区域（11叠置数字+2单个数字）、1短斜线、1曲线弧；4条假≥.5。
- **新登记的问题**：D-079（flat 5/5假且15/15漏，未修）；D-080（dsharp 2/3假且漏6/7真，未修）；D-081（sharp7假全在数字区域，未修）；D-082（natural1假在数字4，未修）。
- **下一轮计划项**：仍在 V21-203，对 v20 最后尚未单独核验的 `measure` 151个原始框做只读审计：对照 v21 独立矢量小节边界/真实小节区间，量出每框覆盖的真实小节/边界、重叠/空框/跨小节/漏框及是否与D-054假barLine相关；只登记，不改阈值/契约/桥接/Score、不跳 V21-501。
