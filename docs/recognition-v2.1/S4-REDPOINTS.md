# V21-401 标红来源合并 + 局部高清裁图

> 2026-12-22。范围只到 `core/recognition/verify/`：把 S3、模型不确定/低置信、未知符号、漏认、盲读差异与终审异常汇成红点，并按原页坐标裁出确定性高清局部图。
> 本卡是 S4 的输入层；没有接校核员、修正、重验、终审或预算闭环（V21-402），不宣称 K1–K6 或真实识别可用。真实模型首行探针仍不合格（D-043）。

## 交付

- `core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt`
  - `RedPointSource`、`RedPointTrigger`、`RedPoint`、`ExternalRedPointSignal`、`RedPointInput`、`RedPointConfig`、`RedPointCollector`。
- `core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/EvidenceCrop.kt`
  - `PixelBox`、`EvidenceCropConfig`、`EvidenceCrop`、`EvidenceCropPlanner`。
- `core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/RedPointsAndCropTest.kt`：8 个测试。
- 未改 `contracts/recognition`、`core/omr`、`core/llmomr`、产品 UI；无网络、无模型调用、无数据库写入。

## 标红来源与入点

| 来源 | `RedPointSource` | 进入方式 |
|---|---|---|
| S3 R-01…R-13 | `S3_VIOLATION` | `Violation`；优先用已有 `bboxInPage`，否则按 `measure` 从该行事件/文字/未知符号经 manifest transform 求并集 |
| 模型 `uncertainties`（含看不清、二义、自报不确定、缺证据等） | `UNCERTAIN` | 行内 bbox 经 transform 回投；无 bbox 退到关联事件，再退到所在小节或整行 |
| 低置信事件 | `LOW_CONFIDENCE` | 事件 `confidence < 0.6`（与 V21-202 低档门限一致；恰为 0.6 不算） |
| `unknownSymbols` | `UNKNOWN_SYMBOL` | 每个未知符号一项，保留 id/描述/框 |
| 漏认（音、文字或符号） | `MISSING_RECALL` | `ExternalRedPointSignal`，原页坐标、原页序号、`systemId`、引用 id、说明 |
| 独立盲读/第二意见差异 | `BLIND_DIFFERENCE` | 同上 |
| 终审/抽检异常 | `FINAL_REVIEW` | 同上 |

- 外部信号只接受本页 manifest 中存在的系统，bbox 必须为非退化原页矩形；混淆页序号直接拒绝。
- S3 Violation 的页序号与 `systemId` 必须与 manifest 一致；不一致直接拒绝，不把错行违规挂到别处。
- 同一输入的 `RedPointTrigger`、合并结果与红点 id 完全确定：按系统、小节、事件、bbox、来源排序后编号 `rp-<systemId>-<序号>`。
- 只读：不修改 `LineResult`，不删旧 `uncertainties`/`unknownSymbols`/`Violation`，不生成任何“已修正”结果。

## 合并规则

1. 先按来源收集原始候选；每条原信号保存为 `RedPointTrigger`（来源、引用 id、级别、消息、事件 id）。
2. 仅同页、同系统才可能合并。
3. 两边都有 `eventId`：仅同一事件合并。
4. 两边都有 `measure` 且不同：不合并，避免把相邻小节误并。
5. 否则看原页 bbox 的 IoU（交并比）≥ `mergeIouRatio`（默认 0.5）才合并；零面积框不靠 IoU 合并。
6. 合并时取 bbox 并集、保留全部去重后的 triggers；小节级 S3 红点不会靠“包含关系”吞掉单个音红点。
7. 没有 bbox 的红点（如整行不确定）仍保留，后续裁图退到系统级可信框；不会被静默丢弃。

## 原页坐标与裁图

- `bboxInPage` 是唯一页面坐标。模型给的行内 bbox 一律先经 `ManifestSystem.transform`（复用 `PageGeometry.lineBoxToPage`，支持仿射/透视）映射到 `renderDpi` 原页，再核对它仍位于 S1 程序验证过的 `system.bboxInPage` 内（0.5 px 浮点容差）。越出者丢弃，不拿模型自报框直接定坐标。
- S3 的 `Violation.bboxInPage` 若已有则由上游程序负责；本层只回投缺失的 bbox，不用模型自报数据替代 S3 坐标。
- 裁图输入必须是 `manifest.source` 对应的原页栅格：宽高与 `source.widthPx/heightPx` 不一致、页序号或 `systemId` 不一致均拒绝。
- 默认按红点小节向左右各取 1 个邻接小节（`neighborMeasures=1`）；没有小节或小节不在行内时取整行。基准框 = 纳入小节的事件/文字/未知符号/带同小节不确定项框 + 红点框的并集；若全部为空则退到 `system.bboxInPage`。
- 四周再按 `lineSpacingPx × 2.0` 加 padding 并 clamp 到原页内。输出原页像素坐标 `PixelBox`（右/下外边界）、闭开一致的 `bboxInPage`、`includedMeasures`。
- 直接从原页 `GrayPage.crop` 取像素：不缩放、不重采样、不生成第二套坐标，因此裁图每个像素都等于原页对应区域。
- `EvidenceCrop` 同时给出：
  - `pixelsSha256`：灰度像素载荷摘要；
  - `pngBytes`：确定性 8-bit 灰度无损 PNG（复用 `GrayPng` 的固定 stored-deflate 编码，同图同字节）；
  - `pngSha256`：PNG 字节 SHA-256，后续可直接写入 `CorrectionRecord.evidenceCropSha256`。

## 验证（2026-12-22）

环境：JDK 21.0.2；`ANDROID_HOME=$HOME/Library/Android/sdk`。

```bash
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home \
  ANDROID_HOME=$HOME/Library/Android/sdk \
  ./gradlew --console=plain :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies
```

- `:core:recognition:jvmTest`：**106/106，0 失败**（V21-301 的 98 + 新增 8）。
- `:tools:recognition-cli:test`：**4/4，0 失败**。
- iOS arm64、iOS simulator arm64、Android main 编译通过；`checkCoreDependencies` 通过。
- 8 个新测试覆盖：
  1. 七类来源全部入红点；同事件 uncertain + 低置信合并；恰为 0.6 不标低置信；小节 S3 不吞单音红点；id 唯一且确定；
  2. 无 eventId 的盲读差异按同域 IoU 合入同事件，triggers 一个不丢；
  3. 无 bbox 的整行不确定保留、重复调用完全相同；错页外部信号、重复行、不存在系统的 Violation 被拒绝；
  4. S3 小节红点由 transform 回投原页，按 ±1 小节裁图，逐像素等于原页 `crop`，像素/PNG 哈希与字节一致；
  5. 页边裁切与 `neighborMeasures=0`；
  6. 无小节的整行红点取全部小节并正确裁图；
  7. 越出 S1 系统可信框的模型 bbox 被丢弃，不用于标红/裁图，裁图退到程序系统框；
  8. 错原页尺寸、错页 manifest、错 systemId 的裁图请求被拒绝。

> 以上均为合成夹具下的确定性与坐标测试；本卡没有新的模型识别成绩、准确率或耗时数字，没有真实谱裁图实测证据。

## 边界 / 下一步

1. 本卡只提供红点与局部证据图的数据层，不执行修正、重跑 S3、终审或写账；`V21-402` 在此之上实现程序闭环。
2. `RedPoint` 是模块内类型，未加进冻结 `contracts/recognition`；待 V21-402 写 `RecognitionEvidence` 时只复用其既有 `Violation`/`CorrectionRecord`/`PendingItem` 字段，不改契约。
3. 规则字段缺口（D-044）、真实模型首行不合格（D-043）仍在，本卡没有绕路修改。
4. `V21-402` 程序闭环（校核→修正→S3 重验→终审→再验→pendingList，全量审计账）已在本卡之后完成，见 `S4-VERIFY-LOOP.md`。真实识别模型/读法硬阻塞仍需用户决定，不擅自换路线。
