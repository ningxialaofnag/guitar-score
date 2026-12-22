# V21-203 · S5/Q-02-G3：页级 finalizer、规范页结果与四文件页证据包（v55 实现）

日期：2026-12-22。计划出处：[v54 决策单](V21-203-S5-Q02-G3-DECISION-SHEET.md) §4.1 的有限范围；[ROUTE-v2.3 §61](ROUTE-v2.3-SYMBOL-DETECTOR.md)。用户在本轮开工前再次明确：**「所有的事我都同意你继续推进，不要停下来等」**，此前已把 Q-02-G3 的建议批准文本发给他；因此按 v54 建议的有限范围新增页层契约/纯 KMP 代码/测试/文档，不把该授权扩大为改冻结契约、修 D-088/D-089、改 S4 或切产品。

**结果一句话**：多行 → 一份规范整页结果、一份唯一页级 `RecognitionEvidence`、四文件可独立重验的页证据包，已在纯 KMP 与 CLI 落地并用合成夹具跑通；**不是真实识别/自动校核/Score/K1–K6，不改变当前产品不可用的事实。**

## 1. A0 定稿的新契约（只新增，不改冻结旧版）

| 新增文件 | 内容 |
|---|---|
| `contracts/recognition/schema/page-result.schema.json` | `recognition.page_result/1.0`，标题 C1：根字段 `schema_version,page_index,page_id,source_hash,preprocess_version,manifest_sha256,lines`；`lines` ≥1，每项严格是既有 `LineResult 1.0` 或 `1.1`（absolute URN refs，不修改旧行 schema）。 |
| `contracts/recognition/schema/page-evidence-bundle.schema.json` | `recognition.page_evidence_bundle/1` 的 `checksums.json` schema：`schema_version` + 恰三个 payload entry（name/bytes/sha256）。 |
| `contracts/recognition/README.md` | 新增页契约说明与 A0 定稿口径；原表/旧章节保留。 |
| `contracts/recognition/validate_recognition_schemas.py` | 哨兵改为 **7 schema**；新增 C1/B1 字段/schema_version/refs 断言。 |

- 既有 `line-result.schema.json`、`line-result-1.1.schema.json`、`page-manifest.schema.json`、`violation.schema.json`、`recognition-evidence.schema.json` **字段/版本/字节未动**，只对 page-result 用 URN 引用旧行 schema；`.snapshot` 因新增契约/README 重盖章。
- C1 规范编码（`RecognitionPageResultJson`）：紧凑 UTF-8、无空白/BOM/尾随换行、固定根字段顺序与行内字段顺序；1.0 不写 observations、1.1 必须写并保留不确定项；合法非 ASCII 原样 UTF-8、拒绝孤立代理项；有限浮点规范为“安全整数→无小数点，否则 Kotlin Double 最短往返”，`-0.0`→`0`。`decode` 做严格 JSON/字段/范围/LineResult 校验；`decodeCanonical` 还要求重编码逐字节同，空白/`0.90` 等等价拼写不冒充规范字节。
- B1 四文件固定顺序：`manifest.json`（原始 S1 文本，不重排）、`result.json`（规范 C1）、`evidence.json`（唯一页级 `recognition.evidence/1.0`）、`checksums.json`（规范文本，三 payload 的 name/bytes/sha256）。根 `bundle_sha256 = SHA-256(version+"\n" + 固定顺序四文件 "name:sha256\n")`，不写在包内，须由调用方记录到包外；不宣称签名/真实性。

## 2. 纯 KMP 实现（`core/recognition/.../page/`）

| 文件 | 责任 |
|---|---|
| `PageModels.kt` | `RecognitionPageVersions`、`RecognitionPageResult`、`PageLineOutcome`、`PageFinalizationRequest`、`PageFinalizationOutcome`（Accepted/Skipped/Rejected）、`PageBundleFile`、`RecognitionPageEvidenceBundle`、`PageBundleVerificationResult`、`PageContractException`。 |
| `PageCanonical.kt` / `PageJsonRead.kt` | 新页层规范 JSON 写入（多态对象键排序、数值/字符串/Unicode 规则）与严格读取（重复/缺/多字段、整数、范围）。只服务新增页层。 |
| `PageManifestJson.kt` | 严格只读解析包内原始 manifest，匹配冻结 schema；不重排原始字节。 |
| `PageResultJson.kt` | C1 `RecognitionPageResultJson.encode/sha256/decode/decodeCanonical`；`PageLineCanonicalJson` 完整输出 1.0/1.1 行（所有字段/observations 8 类）。 |
| `PageEvidenceJson.kt` | 新页层规范 `RecognitionPageEvidenceJson.encode/sha256/decode/decodeCanonical/normalize`；输出仍符合冻结 `recognition.evidence/1.0` schema。 |
| `RecognitionPageFinalizer.kt` | `finalize(PageFinalizationRequest)`；`S4VerificationOutcome.toPageLineOutcome()` 只做映射。 |
| `RecognitionPageEvidenceBundle.kt` | `RecognitionPageEvidenceBundleBuilder.build(manifestJson, accepted)`：重算实际字节、生成 checksums/根，并调用独立 verifier 自检后才返回。 |
| `RecognitionPageEvidenceBundleVerifier.kt` | `verify(bundle, expectedBundleSha256)`：从实际文本字节重新验证文件集/哈希/checksums/外部根，再严格解析 manifest/result/evidence 并核对全部绑定/覆盖/账目/ID。不读 runner 状态。 |

### 页 finalizer 的 A0 定稿口径（Q-02-G3 内）

- **AC-17/空页**：`systems=[]` 且 `no_staff=true` 且 `quality.status="skipped"` → `Skipped(reason="no_staff_page")`；其它空页/非 pass 页 → `Rejected`；`pass+noStaff=true` 等冲突拒绝。空页不产成功 result/evidence/bundle。
- **POL-03 wall_ms**：`pageWallMs` 是请求显式必填的 `Long`（≥0），只写入 `totals.wall_ms`；**不**从 calls.latency 求和，也不把 `0` 当“实测为 0”。
- **POL-02 stage_timings**：只复制请求显式提供的页级 `stageTimings`（枚举 `s1/s2/s3/s4/s5/render/network/parse`，latency≥0）；空表示未提供，不推算。
- **POL-04 费用**：calls 空 → 已知总费用 `0.0`；任一 call cost null → 总费用 `null`；否则按原序求和（显式 0.0 保留）。token/calls 计数程序核对。
- **POL-05 重复 id**：页级 attempt_id / violation.id / correction_id / pending.id 任一重复→整页 `Rejected("duplicate_id")`，不静默去重/改名。系统 id/order 重复、跨页/缺/多/乱序 outcome、错系统/crop/身份、失败行、非法 LineResult、证据页号/系统越界、非法缓存政策/墙钟/阶段计时/费用、manifest 原文与 typed 不一致一律拒绝，不拼局部成功。
- **不解释 Q-06**：只按输入顺序保留 active violations/corrections/pending；不消音、不把未决改 resolved、不修改任何行事件/observation/uncertainties。
- finalizer 输出的 `RecognitionEvidence` 与 `RecognitionPageResult` 均经规范编码→`decodeCanonical`→与输入 DTO 相等后才返回 Accepted。

### 新页 evidence 编码与 D-089 的边界

`RecognitionPageEvidenceJson` 为页包新增确定性编码：固定字段序，对 `violation.evidence.expected/actual`（仅标量）与 correction `before/after`（任意 JSON 值）规范化，对象键按 Kotlin String 自然（UTF-16 码元）升序，整数统一 Long、有限 Double 最短往返、非有限/非字符串键/孤立代理项拒绝。它不修改旧单行 `RecognitionEvidenceJson`：测试直接用旧 encoder 编两份 Map 插入序不同的相等 DTO，仍得到不同字节（**D-089 保持登记未修**）；而新页 evidence 对同两份输入编码相同并可严格往返。因此新页层不依赖旧 encoder，但旧单行三文件包行为完全保留。

## 3. 宿主 CLI 与磁盘验包

- 新增 `tools/recognition-cli/.../PageBundleVerifyCli.kt` 与 `Main.kt` 分派：`recognition-cli verify-page-bundle --dir <目录> --expected-root <sha256>`。
- CLI 只接受恰含固定四名字的普通文件目录，严格 UTF-8 解码；用实际字节重算各文件哈希后调用 KMP verifier；成功打印单行 JSON 摘要（stdout，退出 0），任何拒绝打印 `页证据包校验失败：<code>` 到 stderr 并退出 2。它不调模型、不读断点、不写产品库。
- 新增 CLI 测试 `PageBundleVerifyCliTest`（2 条）：直接校验仓库存储 fixture 成功；wrong root、追加换行的 result、额外文件分别被拒。

## 4. 验证记录（真实执行）

| 验证 | 命令/产物 | 结果 |
|---|---|---|
| 契约哨兵 | `python3 contracts/recognition/validate_recognition_schemas.py` | **7 schema OK**：draft 2020-12、refs 解析、sentinel 通过 |
| 独立 JSON Schema | `PYTHONPATH=/tmp/gs-jsonschema` 对存储 `bundle/` 四 JSON 用 Draft202012Validator + 冻结/新 schema | **4/4 零错误**：manifest/result/evidence/checksums |
| Python 独立复算 | `audit_page_bundle_v55.py` 两次运行生成 `page-finalizer-audit-v55.json`（SHA-256 `1c73f17d0990ad36f10adf0068ba08ff799e66ac405ade229b3ab345109e0e22`，异路径/重跑同字节） | `ok=true`；字节哈希/checksums/外部根/身份/行顺序/1.0+1.1 保留/账目均通过 |
| KMP JVM 测试 | `./gradlew :core:recognition:jvmTest --rerun-tasks` | **11 套件 / 162 tests / 0 failures / 0 errors / 0 skipped**；原 146 + 新 `PageRecognitionTest` 16 |
| CLI 测试 | `./gradlew :tools:recognition-cli:test --rerun-tasks` | **6 套件 / 24 tests / 0 failures / 0 errors / 0 skipped**；原 22 + 新 `PageBundleVerifyCliTest` 2 |
| 三端 main 编译/依赖 | `compileKotlinJvm`、`compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain`、`checkCoreDependencies` | **全部成功**；纯 commonMain 无平台依赖新增 |
| 已安装 CLI 正例 | 见 evidence README §2；`cli/verify-ok.stdout.txt` | 退出 0，`ok=true,systems=2,calls=2,violations=2,pending=1` |
| 已安装 CLI 负例 | `--expected-root 00…00`；`cli/verify-wrong-root.stderr.txt` | 退出 2，`bundle_root_mismatch` |
| Native/Android tests | 尝试 `:core:recognition:iosSimulatorArm64Test` | **未能编译测试**：既有 `RecognitionEvidenceCacheTest.kt:354` 使用 JVM-only `"p%03d".format(i)`；登记 **D-090 未修**，不宣称 native/Android 测试实跑或三端金字节实跑 |

### 金字节/夹具

- **KMP 测试内夹具**（含 2 条显式 stage_timings `[s2:120,s3:30]`、pageWallMs=1250）：`resultJson` 2229B/SHA-256 `bf31ab2a05dc15681c80758e662a5728fb904580da45e683b68e1c8b23b01c14`；`evidenceJson` 2939B/SHA-256 `14d37a3001cedac5f0b74e9a812866a34d7565f36f86d6794932941033cc9021`；bundle root `eb0ead42199900dec496b94f1f01615faceb894d8dbcfc5166e47c3ac860a004`。这些是 JVM 实跑值，未在 native 重跑。
- **存储四文件合成 fixture**（stage_timings=[]）：`manifest.json` 1153B `01554f9b…1a65b`、`result.json` 2229B `0a69a94a…2110`、`evidence.json` 2877B `cd5fca44…82d`、`checksums.json` 405B `c799b449…4d57`、外部根 `a9a2b97f86ee4d3baa56a407cbfd50a19bfb03ff7f947c91c492b6c2eef1e804`。完整哈希与脚本见 evidence README。
- 16 条 `PageRecognitionTest` 覆盖：8 类 observation 全量规范行往返；混合 1.0/1.1、observations（accidental）与 uncertainty 保留；规范字节可重编码往返；空白/BOM/尾随换行/`0.90` 拼写拒绝；改 event 置信/observation glyph/行顺序会变哈希；旧单行 D-089 仍存在 vs 新页 evidence map 顺序确定；未知 cost→null、已知 0 与零调用；显式墙钟/阶段计时不推算；负墙钟/空缓存政策/非法阶段拒绝；缺/多/乱序 outcome；错 crop/非法行/1.0 带 observations/未知版本；空页 skipped/reject/pass 空/冲突；manifest 不一致/坏 JSON；四类重复 id；证据页号/系统/标量/非有限费用；四文件构建/根/哈希；错根/文件被改/重哈希/缺/多/反序/版本错；重新封装一致后 opaque `{}`、非规范、错 manifest hash、错 totals、错页身份、null result hash 仍被 verifier 拒。**不把 v51 的 24 AC / v53 的 18 条计划编号冒充逐条测试计数。**

## 5. 未做/未宣称/待决

- **不是 S5 完成**：`ScoreAssembler`/`Score`/MusicXML/`AcceptedPage` 未实现，不填 `parts`/真实小节/节奏/声部/调号/速度/调弦/版本政策；G1/G2/G4 与 Q-06 仍留待后续/用户；S2 真实读谱硬阻塞未变，当前软件仍不能当可靠自动识谱用。
- **未改旧系统**：未修 D-088（旧 runner 仍可能把坏 evidence 当完成）、未修 D-089（旧 encoder 仍对 Map 顺序敏感）、未修 D-090（旧 commonTest JVM-only format）；D-046–D-090 保持登记。未改旧单行三文件 bundle/SingleLine builder，未改 S4 自动校核/误报逻辑，未调模型/阈值/提示词，未切产品/删旧 OMR，未联网。
- **未实跑的东西不冒称**：页层代码只在 JVM 测试实跑；iOS/Android 只证明 main 编译通过；native 测试因 D-090 未编译。原夹具是合成，不能报真实识别准确率/耗时/K1–K6；`pageWallMs=1250` 是合成显式值，不是测量结果。
- **下一轮计划项**：继续 S5 的未阻塞工程准备，优先在既定边界内评估/实现 `ScoreAssembler` 所需且不依赖未决 G1/G2 的部分（例如用既有 `AcceptedPage` 接口先做可确定的纯转换/装配空壳与拒绝路径、或整理 G1/G2 缺口）；不得猜 `parts`/真实语义或把页证据当 `Score`。若下一项仍需用户特定裁定，继续完成不越界的纯函数/测试/文档并明确留待点。

## 6. 文件改动索引

- 新契约：`contracts/recognition/schema/page-result.schema.json`、`page-evidence-bundle.schema.json`；`contracts/recognition/{README.md,validate_recognition_schemas.py}`、`contracts/.snapshot`。
- 新 KMP 实现：`core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/page/*.kt`（8 文件）；测试 `core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/page/PageRecognitionTest.kt`。
- 新 CLI/测试：`tools/recognition-cli/src/main/kotlin/.../PageBundleVerifyCli.kt`、`Main.kt`；`tools/recognition-cli/src/test/kotlin/.../PageBundleVerifyCliTest.kt`。
- 证据：`docs/recognition-v2.1/evidence/route-detector-2026-12-22-v55-page-finalizer-bundle/`（`bundle/` 四文件、`audit_page_bundle_v55.py`、`page-finalizer-audit-v55.json`、`cli/` 输出/退出码、README）。
- 台账/计划/路线：`docs/DEFECTS.md`（D-090）、`docs/recognition-v2.1/IMPLEMENTATION-PLAN.md`、`ROUTE-v2.3-SYMBOL-DETECTOR.md` §61、本报告。
