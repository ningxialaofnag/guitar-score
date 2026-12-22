# v18 S4 接入评审：占位结果能进入标红/裁图/闭环程序，但证据仍在整行级重复

2026-12-22。计划出处：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §23「下一步：S4 接入评审」。本轮**只读**核对现有 `RedPointCollector` / `EvidenceCropPlanner` / `S4VerificationEngine` 对本地检测器严格 `LineResult` 的可执行范围和阻断；不改检测器、模型、提示词、阈值、冻结契约、规则、验证器、引擎、产品入口或开关。不是新的识别或准确率轮次，不是 K1–K6，不是产品 S4 验收。

## 1. 输入范围

只把同时具备**冻结 `LineResult`**和**S1 `PageManifest`**，且能从原 PDF 按 manifest DPI 重渲染出原页栅格的系统送入现有 S4 程序。共 **17 页 / 68 系统 / 3340 个音高事件 / 88 个 uncertainties**：

| 数据集 | 页 | 系统 | 事件 | uncertainties | 进入本轮 S4 的证据位置 |
|---|---:|---:|---:|---:|---|
| v13 《彝族舞曲》15 页 S1→本地检测适配 | 15 | 63 | 3159 | 79 | `../route-detector-2026-12-22-v13-s1-adapter/artifacts/line-results/` |
| v15 未用《Leyenda》第 1 页成功系统 | 1 | 4 | 144 | 9 | `../route-detector-2026-12-22-v15-host-unseen-review/artifacts/leyenda-p1/per-system/`（s02–s05；s01 推理失败无产物） |
| v15 真实扫描第 4 页唯一成功系统 | 1 | 1 | 37 | 0 | `../route-detector-2026-12-22-v15-host-unseen-review/artifacts/scan72-p4/` |
| **可执行合计** | **17** | **68** | **3340** | **88** | — |

三类 PDF 均在本机、**不入库**，按 `source.file_hash` 逐份核对：

- 《彝族舞曲（杨雪霏版）》15 页，PDF SHA-256 `36f29a89b7d1cbfb741156110353855701d40c02a328da0f703181042bf370b1`。
- 未用《Leyenda》PDF 第 1 页（零基 `page_index=0`），SHA-256 `66ca2647c29735239b0b14b5bf3a7fa95fe5280abf76375ce818ed32b4be77ef`。
- 真实扫描 `scan72` PDF 第 4 页（零基 `page_index=3`），SHA-256 `2f4eaac2ab7959c8c46ea644ad0f1449773291b71f3a130d261b0d0491cf4f2b`。

`inputs/v13-s1-manifests/` 的 15 份 manifest 与此前 `/tmp/r5-s1-all/manifests/v21-s1-0.2/` 同名文件逐字节相同；`inputs/leyenda-p000.manifest.json` 与 `inputs/scan72-p003.manifest.json` 取自 v15。实际页尺寸/像素在每次渲染后核对 `manifest.source`，68 份系统裁图 SHA/尺寸与 manifest 的关系仍按 v14 宿主边界范围，不在本轮重跑检测。

**未进入本轮的可解释边界**：

- **v12 Sor 六页桥接 35 系统 / 1108 事件 / 79 uncertainties：被入口阻断，未运行。** v12 桥只有 `LineResult` 与从系统图开始的派生信息，没有 S1 `PageManifest`（整页/系统尺寸、原始裁图 SHA、坐标 transform）和与 manifest 绑定的原页 `GrayPage`。现有 `RedPointCollector` / `EvidenceCropPlanner` / `S4VerificationEngine` 都要求 manifest 与实际整页栅格；本轮不伪造 manifest、裁图或 transform。因此“68 可执行”不是把 v17 的 103 全部跑通。
- v14 宿主复跑的 4 份与 v13 同名文件逐字节相同，是同一输入的重复输出，不另计。
- v15 Leyenda `p000-s01` 已有 D-047 推理失败、无严格 `LineResult`，不在唯一成功集。

## 2. 实际执行的是现有 KMP 程序

证据目录内只增加审计工具：

- `S4AccessAuditHarness.java`：用 PDFBox 按 `manifest.renderDpi` 重渲染原 PDF 指定页为灰度 `GrayPage` 并核对宽高；逐份调用现有 `LineResultParser.parse`、`RecognitionRuleValidator.validateLine`、`RedPointCollector.collect`、`EvidenceCropPlanner.crop`、`S4VerificationEngine.verify`。S3 上下文沿用 v17 最有利自洽占位 `self0final`（`expectedStartMeasure=0`、`initialAttributes` 自复制、空 carry、`isFinalLine=true`），**不是实际小节起点或产品配置**。
- `audit_s4_access.py`：只用 Python 标准库清点/核对输入哈希，编译并逐页运行上述 JVM 小工具，汇总审计 JSON；每页 JVM 输出连续跑两次核对逐字节相同，整份审计再到异路径重跑核对逐字节相同。
- **没有真实模型/网络调用。** 注入的 reviewer 是进程内确定性桩 `always_uncertain_no_network`，每个 `REVIEWER` / `FINAL_REVIEW` 请求都返回 `UNCERTAIN`、不携带 patch，证据哈希等于本次裁图 PNG SHA；usage 固定为 0 token/0 费用且注明 `audit_stub`。它只验证程序接线、裁图和状态/预算/账本行为，**不测模型校核能力、提示词质量、修复能力或 S4 验收**。
- 审计固定配置：最高档 `high`、`maxCalls=8`、`maxReviewRoundsBeforeFinal=2`、`maxFinalRounds=1`、低置信度 `<0.6`、红点合并 IoU `0.5`、相邻小节 ±1、水平/垂直 padding 2 行距。它是本次审计参数，不是产品默认/门限变更。

复现（仓库根；外部 PDF 路径可用同名参数覆盖）：

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v18-s4-access-review/audit_s4_access.py
```

入库 `s4-access-audit.json` 的 SHA-256：`c36dc66a457c59b1365c9a741ffea314c2344674d5c731d3e1f7bddc3dcd6dce`。逐页 stdout 哈希、输入文件 SHA、全部红点/裁图/引擎输出在 JSON 的 `input_pages` 与 `line_audits`。

## 3. 实跑结果

### 3.1 68 系统可进入程序；538 个红点来自三类触发

| 数据集 | 系统 | 事件 | uncertainties | S3 违规 | 进入 S4 的红点 | 有红点系统 | 0 红点系统 | reviewer 调用 | 预算耗尽系统 | 每系统去重裁图 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| v13 15 页 | 63 | 3159 | 79 | 33 | 529 | 43 | 20 | 314 | 34 | 43 |
| v15 Leyenda | 4 | 144 | 9 | 0 | 9 | 4 | 0 | 26 | 1 | 4 |
| v15 扫描 p4 | 1 | 37 | 0 | 0 | 0 | 0 | 1 | 0 | 0 | 0 |
| **合计** | **68** | **3340** | **88** | **33** | **538** | **47** | **21** | **340** | **35** | **47** |

- 红点来源：`low_confidence` 489 条 → 444 个纯低置信红点 + 45 个与 uncertainty 合并；`uncertain` 88 条 → 43 个纯 uncertain 红点 + 45 个合并；S3 `R-04` 33 条 → **仅 6 个红点**。所以触发总数 610，合并后 **538** 个红点。每个系统红点数 0–65（中位 3）。
- 33 条 S3 `R-04` 与 v17 同一现象：只出现在 v13 的 6 个系统（p001-s01/02/03、p011-s05、p013-s03/05，分别 3/7/4/3/14/2 条）。因为它们都在唯一的 `number=0` 合成小节桶，`RedPointCollector` 把同系统的多条 R-04 按同域/框重叠并成 **一个红点**（触发数 2/3/3/4/7/14）。这是同一个合成桶上的多条 error 被折叠，不能当成 6 个可独立定位的真实小节错误。
- 21 个 0 红点系统（20 个 v13 + 1 个真实扫描）没有调用 reviewer；其 `fullyResolved=true` 是 `pendingList` 为空这一程序状态的**空真**（vacuously true），既未经过 S4，也不证明音高、规则或谱面正确。v16 已证明高置信未 review 仍可能错。

### 3.2 证据裁图：538 次裁图评估只用 47 张“每系统一张”的大图

| 观察 | 实值 |
|---|---:|
| 红点数 = `EvidenceCropPlanner.crop` 评估次数 | **538** |
| 有红点系统 | 47 |
| 每系统全部红点共用同一 PNG 的系统 | **47 / 47** |
| 每系统不同 PNG 数合计 | **47**（每系统恰 1 张） |
| 红点数 / 每系统去重 PNG 数 | **11.446809** |
| 所有红点的 `includedMeasures` | **538/538 都是 `[0]`** |
| 裁图宽（原页像素）最小/中位/最大 | **3561 / 4529 / 4608** |
| 裁图宽 / 系统 bbox 宽 最小/中位/最大 | **72.90% / 92.77% / 97.33%** |
| 裁图高 / 系统 bbox 高 最小/中位/最大 | **42.29% / 60.26% / 91.95%** |
| 538 次裁图编码 PNG 字节合计 | **934,162,567 B（约 934.16 MB）** |
| 按系统去重 PNG 字节合计 | **75,808,337 B（约 75.81 MB）** |
| PNG 字节重复倍数 | **12.322689×** |

原因是已冻结的本地检测 `LineResult` 只有“每个系统一个 `number=0` 合成小节桶”，全部事件在其中。`EvidenceCropPlanner` 按 `redPoint.measure` 找该小节再取 ±1 邻小节；即使红点本身带 `eventId` 和单音 `bboxInPage`，它仍把整个合成小节（即全系统事件框）并入 base，再扩两行距。于是同一系统的每个低置信、uncertain 或 R-04 红点都得到**同一张整行级宽幅证据图**，不是单音局部图，也不能区分同系统不同小节/和弦内位置。字节合计是程序实际生成/哈希的 PNG 图像数据（内存中，未把 538 张落盘）；它说明重复证据规模，不代表真实模型 token/费用（未调用模型）。

### 3.3 程序闭环能运行，但本次桩只验证状态机，所有红点仍未解决

- 47 个有红点系统全部调用了真实 `S4VerificationEngine`：**340 次 calls**（250 review + 90 final review），**340 条 attempts**，全部 `unresolved`。每个红点至多 2 轮 review + 1 轮 final。调用数分布：3 次的 4 个系统、6 次的 8 个、8 次的 35 个；**35/47 系统预算耗尽**，12 个未耗尽（因每系统红点数/轮次先正常停止）。
- `corrections=0`、`resolvedRedPointIds=0`、`ruleFalsePositiveViolationIds=0`、`workingLineChanged=false`（47/47）。33 条 `R-04` 违规仍在 `violations_after`。因为桩永远返回 `UNCERTAIN`，这是**输入桩的预期结果**，不能写成 S4 无法纠错或模型准确率；能证明的是现有程序在真实占位输入上完成了标红→裁图→带预算的调用→pending 留账。
- **538 个红点最终全部 pending**：按种类为 `uncertain=532`、`violation=6`；原因 `校核/终审仍报不确定，未解决=125`、`调用预算耗尽，未发起校核=413`。即 413 个红点连一次 reviewer 都没机会进入，125 个已试着校核/终审但桩仍不确定。`pending` 没有伪装为已解决。
- 0 红点的 21 系统均 calls=0、pending=0、未预算耗尽；这不是它们“通过校验”。

## 4. 结论、缺陷与边界

**能进入不等于能做有意义的 S4。** 现有 68 份 manifest-backed 严格结果都能被冻结解析器读取，且 47 个有红点系统能走到真实 `RedPointCollector` → `EvidenceCropPlanner` → `S4VerificationEngine` 账本；但 S4 的定位/证据输入受 v17 占位结构支配：

1. 只有整系统 `measure=0`，无真实小节/拍号边界；S3 R-04 的 33 条多错误被折叠成 6 个整系统红点。
2. 每个系统的全部红点共用一张整行级大裁图；538 次只复用 47 种图（11.45×），PNG 字节约 12.32× 重复。S4 无法把“校核/修正”定位到单音；真实模型若接上，很可能把同一整行图反复送审，且无法可靠判断修改作用域。
3. 有红点系统 47/47 最终 pending；本次是确定性 UNCERTAIN 桩，不能据此评价真实模型修复率/终审效果；但没有真实小节/单音定位与完整字段前，不应宣称 S4 自动修正已可用。
4. v12 35 个唯一系统因缺少 `PageManifest` + 原页栅格无法从现有 S4 入口执行；要进入必须先有合法 manifest/整页绑定，不能从占位补造。

据此把“本地检测占位严格结果→S4 的定位、裁图和接入阻断”登记 **D-052（未修）**；D-051（S3 接入占位）、D-046–D-050 保持未修。不得把本轮的 340 次桩调用、538 个红点或 pending 数写成模型成绩/修复率/规则通过率/人工修复量/K1–K6。

**不改边界**：未改 KMP/CLI 产品源码、冻结契约、S3 规则/验证器、S4 引擎、阈值、模型或产品开关；未接真实模型、未联网、未写产品库、未切产品识别。

## 5. 下一轮

按既定「全部阶段闭环后才按缺陷台账逐项修、修前不换路线」规则，下一步是**把 S1→S4 接入评审结论（v17 D-051、v18 D-052、D-046–D-050）整理给用户决定**：需明确真正的 S2 全字段/小节与单音定位补齐、还是调整当前本地检测原型接入计划；在用户决定前不擅自改契约/规则/引擎/阈值，也不把占位结果接上真实 S4 模型以制造“自动校核已跑通”的假象。

## 6. 收尾

- 计划出处：`ROUTE-v2.3-SYMBOL-DETECTOR.md` §23 下一轮；`IMPLEMENTATION-PLAN.md` v17 后的计划项。
- 完成项：`S4AccessAuditHarness.java`、`audit_s4_access.py`、`s4-access-audit.json`、本报告；覆盖可执行 17 页/68 系统/3340 事件，并记录 v12 35 系统入口阻断。
- 新登记的问题：**D-052**（S4 证据定位/整行重复裁图与接入阻断），未修；D-046–D-051 保持未修。
- 下一轮计划项：汇总 S1→S4 接入阻断及处理顺序报用户决定；期间不做改契约/规则/引擎或阈值修复，不宣称 S4 产品接入。
