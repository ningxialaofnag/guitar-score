# v51 · S5/Q-02 页级结果/证据验收负例探针（只读）

2026-12-22。详细结论见 [`../../V21-203-S5-Q02-PAGE-EVIDENCE-MATRIX.md`](../../V21-203-S5-Q02-PAGE-EVIDENCE-MATRIX.md)。本轮仅用**合成内存数据**调用已安装编译的 KMP `RecognitionBookRunner`，不联网、不调用模型、不改 KMP/契约/规则/阈值/producer/产品；不实现页 finalizer，不写真实识别结果/证据。

## 文件

- `audit_page_evidence_matrix_v51.py`：stdlib 审计脚本；核对源码静态缺口，编译并在临时目录运行 Java 探针两次，输出本目录 JSON。
- `ProbeBookRunner.java`：探针。调用实际 `RecognitionBookRunner`/`BookPageKeys`/`InMemoryBookCheckpointStore`，数据均为合成；`VALID_A`/`VALID_B` 只是用于哈希/内容负例的占位 JSON，不是 `LineResult`、不是识别输出。
- `page-evidence-matrix-v51.json`：机器结果，SHA-256 `5130823a81c1308b1f286b24d3d14df120b88924ab6a26de1eff797a33782f95`。两份相同输入直接运行 stdout 逐字节相同、JSON 重跑逐字节相同。

## 动态结果（已运行，仅证明当前 runner 行为）

17 例 = 1 正确基线 + 16 个负例；只读探针调用已安装 `recognition-jvm-0.1.0-SNAPSHOT.jar`（SHA-256 `e7438ec0…652f32`，源码最后提交 `76066ceb`）。

- `B0` 全一致：`allCompleted=true`、`completedPages=[0]`、`ranPages=[0]`。
- 仅 **3/16** 负例被现有守卫拒绝：`N01` artifact 页序号、`N02` artifact 页 id、`N03` evidence.pageIndex。
- **13/16** 负例仍 `allCompleted=true`：`N04` evidence.pageId 错；`N05` sourceHash 错；`N06` preprocessVersion 错；`N07` resultJsonSha256 错；`N08` 有结果却哈希 null；`N09` resultJson 非法 JSON；`N10` 哈希指向另一份合法 JSON；`N11` 结果是无 lines 的 `{}`；`N12` evidence.schemaVersion 错；`N13` sourceHash 格式非法；`N14` totals.wallMs 与 artifact.elapsedMs 不一致；`N15` 两页时把第 0 页 evidence.pageId/sourceHash 配给第 1 页 artifact（两页均记成功）；`N16` 断点里已存坏 evidence.pageId 的 artifact，续跑 taskCalls=0 直接 `resumedPages=[0]`/`allCompleted=true`。
- 其中直接落在已登记 **D-088** 的范围（evidence 页 id/来源/预处理/结果哈希、结果可解码/页形状、恢复路径）：**N04–N11、N15、N16 共 10 例**。N12–N14 是相邻未校验项，记录为待 Q-02 策略，不另登记缺陷。

这些是合成通过路径的探针，证明核对缺口可触发；**不代表任何真实识别输出已写坏、不证明模型/识别/产品验收**。

## 待实现验收矩阵（只写计划，未运行）

JSON `pendingAcceptanceMatrix.cases` 有 **AC-01–AC-24**，覆盖：页/来源/结构一致性；result JSON 合法性与 lines↔systems↔outcomes 覆盖；多系统聚合不丢 calls/violations/pending/observations/uncertainties、未知 cost 不补 0；规范多行编码；页级 bundle 与篡改拒绝；恢复的坏 artifact 也不能被 finalizer 接受。`executedCount=0`；本轮页 finalizer/AcceptedPage/真实 evidence/bundle 仍 0。

## 基线与边界

`:core:recognition:jvmTest --rerun-tasks` 本回复跑 **10 套件 / 146 测试 / 0 失败 / 0 错误 / 0 跳过**（既有，仅证未改坏）。Java 探针只读安装 JAR，重新编译的 `core/recognition/build/libs` 同哈希 `e7438ec0…652f32`。未改冻结契约/Score/规则/阈值/producer/模型，未造真实 `AcceptedPage`/`Score`/`MusicXML`/`RecognitionEvidence` 文档/证据包，不宣称 K1–K6 或准确率。D-088 仍 **未修**；D-046–D-088 保持。

## 复现

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v51-s5-q02-page-evidence-matrix/audit_page_evidence_matrix_v51.py
```

如需覆盖默认 `tools/recognition-cli/build/install/recognition-cli/lib`，直接把另一个 lib 目录作为脚本第一个位置参数传入。脚本会覆盖本目录 JSON；若 JAR/源码变动，探针的行为断言会显式失败而不是悄悄改写历史结论。
