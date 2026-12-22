# V21-203 · S5/Q-02 页结果规范编码与页级证据包：最小选项与负例（v53）

日期：2026-12-22。计划出处：[ROUTE-v2.3](ROUTE-v2.3-SYMBOL-DETECTOR.md) §59 / [实施计划](IMPLEMENTATION-PLAN.md) V21-203 v52 的下一项。**只读选项草案，不是新契约、不是实现。** 本轮给 AC-21（规范多行编码）和 AC-22（页级证据包）准备 A0/用户可裁定的最小方案、反例和以后要跑的验收条件；**不实现/调用页结果编码器、页 finalizer、页级 bundle 或 verifier，不改 KMP/契约/规则/producer/模型/产品，不造真实识别结果、AcceptedPage、Score、完整 RecognitionEvidence/证据包，不联网。** Q-02（G1–G4）和 Q-06 仍待用户决定。

## 1. 交付物与当前事实

- 机器报告：[page-encoding-options-v53.json](evidence/route-detector-2026-12-22-v53-page-encoding-bundle-options/page-encoding-options-v53.json)，SHA-256 `b3fc5b1ce395891ab0001c7af346715d7eabe7e117517b6714993429b4eb20e8`；只读审计 [audit_page_encoding_options_v53.py](evidence/route-detector-2026-12-22-v53-page-encoding-bundle-options/audit_page_encoding_options_v53.py)、探针 [ProbeEvidenceEncoders.java](evidence/route-detector-2026-12-22-v53-page-encoding-bundle-options/ProbeEvidenceEncoders.java)、[README](evidence/route-detector-2026-12-22-v53-page-encoding-bundle-options/README.md)。审计两次在两个新 JVM 中运行，报告逐字节同。
- 当前冻结 `contracts/recognition/schema/` 只有 line-result 1.0/1.1、page-manifest、recognition-evidence、violation 五份，**无页 result 契约**；`core/recognition` 主源码中 `RecognitionPageFinalizer`/`RecognitionPageEvidenceAssembler`/`RecognitionPageResultJson`/`RecognitionPageBundleBuilder` 出现 **0** 次。
- `RecognitionEvidenceJson.kt:242` 的 `RecognitionEvidenceBundleBuilder.build` 只收**一条** `LineResult`，其 `line_fingerprint` 是 `lineResultFingerprint(line)`；`checksums.json` 是 `evidence_sha256/line_fingerprint/result_sha256` 三字段，无 manifest、无多行。现有单行接口不能改叫页级接口。
- 仍复用 v52 的两条**合成** `LineResult 1.1`（`p000-s01` 含 1 个 accidental observation，`p000-s02` 无 observation）；没有新真实识别输出。与冻结 schema 的校验、真实 KMP `LineResultParser` 读入已在 v52 做过；本轮没有重复把它说成页 result 已过解析。

## 2. 本轮执行的动态探针：只测已安装的单行 KMP

报告 `dynamic_probe_existing_single_line_kmp.cases` 记录了真实调用已安装 JAR 的 3 个**合成**用例；两次新 JVM 的 stdout 逐字节同。没有新增 KMP 测试、没有改安装 JAR。

| 用例 | 实际结果 | 含义 / 边界 |
|---|---|---|
| `MAP_INSERTION_ORDER` | 两个 `before` Map 的 `equals=true`，两个 `RecognitionEvidence` DTO 的 `equals=true`；但编码后一为 747 字符、SHA `5b80fbca…fce9bc63`，另一 SHA `d030a9fe…3ba3c8e727`，**字节不同** | 冻结证据 schema 允许 correction 的 `before/after` 为 object；现有 `writeAny` 按 Map 迭代顺序输出。**新登记 D-089（未修）**。现有 S4 用 `linkedMapOf`/`associateWith`，本轮没有证明现网真实结果因此漂移。 |
| `OPAQUE_RESULT_ACCEPTED` | 同一份没有行/事件信息的 result 文本 `{}`（哈希 `44136fa3…caaff8a`）配同一份 evidence，分别配两条不同的真实解析合成行 `p000-s01`、`p000-s02`，builder **两次都接受**；行的 fingerprint 不同、bundle 哈希也因行 fingerprint 不同，但 `evidence.json` 不含该行 id/事件 id | 单行 builder 的现有检查是“调用方给的哈希等于 evidence 声明的哈希”，不解析 result、不证明 result 是这条 line 的序列化。这是页级 verifier 必须补的缝，不是把现有单行 builder 直接用于页级。 |
| `HASH_MISMATCH_REJECTED` | evidence 声明另一哈希时 builder 抛 `IllegalArgumentException` | 已有哈希一致性检查，不能跳过；但它不等于结构/内容/页成员验收。 |

**D-089**：`RecognitionEvidenceJson.encode` 的任意 object（correction `before/after`）字节受 Map 插入顺序影响，相等 DTO 可有不等的“确定性编码”。只登记、不修，后述；“相同证据必同字节”的现有测试只对同一 DTO 实例重编码，不覆盖等价的不同 Map 顺序。等级/影响以台账为准，不阻塞本轮只读选项，也不据此改 S4。

## 3. 建议的页结果最小编码（候选 C1，未批准、未实现）

建议给 A0 的名称是 `recognition.page_result/1.0`。**这里只是草案，不落到 `contracts/`，不能当严格解析器已通过。**

### 3.1 最小形状与字段顺序

按以下顺序输出；全部字段必填，但数组/可空值各自按 DTO 真实值，不删 null、不把 null 改空串：

1. `schema_version`：固定 `recognition.page_result/1.0`；
2. `page_index`、`page_id`：来自校验过的 manifest；
3. `source_hash`：`manifest.source.file_hash`；
4. `preprocess_version`：manifest 的版本；
5. `manifest_sha256`：与 bundle 中 **原样 `manifest.json` 字节**的 SHA-256 一致；
6. `lines`：按 manifest 的 `systems[].order` 排列的完整 `LineResult` DTO 列表，每条按自身版本严格编码（1.0 按 1.0，1.1 保留完整 `observations`/`uncertainties`，不擅自升级或丢字段）。

`lines` 不存 ledger；calls/violations/corrections/pending/totals 仍只在页级 evidence。不加第二个 `line_fingerprint` 或 `page_result_fingerprint`：**规范 `result.json` 原始字节的 SHA-256 就是 `result_json_sha256`/页结果指纹**，不能再对另一份 JSON 重排后算。

### 3.2 字节规范（C1）

- 输出 UTF-8，无 BOM、无 CRLF、无多余空白、无尾随换行；对象字段按固定表写出，不从输入键顺序/Map 遍历顺序推断。非 ASCII 直接以 UTF-8 保存（与现有 evidence 编码方向一致），字符串不得丢字符；控制字符/引号/反斜杠转义规则写入契约，遇到不可编码的孤立代理项应拒绝而非替换。
- 有限数字用固定规则写（禁止 NaN/Inf/nonfinite）。**嵌套 `LineResult` 1.0/1.1 的精确字段顺序、数值拼写和字符串规则尚未发布成契约表，也未实现；** 后续应由 A0 给出（建议 typed DTO 编码器，不动态按 schema 字典序，不调用平台 `toString` 泛化到任意对象）。本轮 Python 的 compact JSON 只是**示范字节/哈希敏感度**，不是产品编码器。
- 严格读入：按每行自己的 schema 校验并要求 typed decode，再按 C1 重编码；比较 DTO 相等且**重编码字节与存储字节相同**，否则拒绝。仅 JSON 可解析或 schema 过，不等于规范字节。
- 验页：result 的页/来源/预处理/manifest 哈希必须与 manifest 相同；`lines[].system_id` 必须按 manifest 顺序逐项完全一致，每条 line 的 crop 哈希/页内绑定后续按已批准规则核对；缺行、重行、乱序、跨页行/失败行一律不出 bundle。空系统列表/`no_staff` 的边界待 A0 在 Q-02 中明确，不能偷偷当成功有谱页。

### 3.3 示范（仅说明，不是契约或真实结果）

报告 `illustrative_candidate_NOT_CONTRACT` 把 v52 合成 manifest/lines 用 Python compact 序列化：2 条 line，UTF-8 **2702 字节**，整页 result SHA-256 `b206eb8bd8e00c6528718e26a803e5b2a56e4a77d46e51195f92238e26afa500`，合成 manifest compact bytes SHA-256 `8fc762ac4e565be606dc964f8ef9412301754b560d050850763ff4f0bf50060d`。只用于说明边界：

| 改写（合成值） | 字节/SHA | 结论 |
|---|---|---|
| 同方式重新构造 | 相同字节，SHA `b206eb8b…6afa500` | 应有同结果 |
| 仅 pretty 加缩进/换行 | 不同，SHA `5519aa19…14ab1` | 同 JSON 值、不同字节；存储结果不能用“解析相等”冒充规范字节 |
| 仅加尾随换行 | 不同，SHA `3e927cd0…e4383` | 同上 |
| 仅加 UTF-8 BOM | 不同，SHA `792f50a6…4f76d` | 同上 |
| 数值只改拼写 `0.9`→`0.900`（解析值相等） | 不同，SHA `8625dc49…6d87` | 数字规范化必须由已批规则定，Python 示范不代替 A0 数字规则 |
| 仅改 accidental glyph `sharp`→`natural` | 不同，SHA `fab1eb01…44d9` | 完整 observations 必须进结果哈希；不能沿用只覆盖旧字段的 fingerprint |
| 仅改 event confidence `0.9`→`0.8` | 不同，SHA `f19eeb13…fe6` | 普通字段变化必变 SHA |
| lines 反序 / 丢一行 / 多一行重复 | 不同，SHA 分别 `c091f817…b796` / `edf47b6a…d8de` / `762533f8…e62` | 字节会变还不够：这些页在成员/顺序验收应**拒绝**为页结果，不能靠“哈希变了”证明合法 |

### 3.4 其他编码选项

| 选项 | 做法 | 本轮建议 |
|---|---|---|
| **C1（建议）** | 明确版本的 page envelope + 逐行 typed DTO 固定字段顺序、紧凑 UTF-8，SHA-256 覆盖实际字节 | 最小可验收、能保留 1.0/1.1 observations；仍需 A0 发布完整字段/标量规则和三端金字节 |
| C2 | 直接把上游/调用方的多行 JSON 字符串拼进 result，按原始字节哈希 | 不接受：空白/键顺序/数字拼写都可变，不能保证同页同字节；也无法验证 DTO 往返 |
| C3 | 对通用 JSON 做 RFC 8785/JCS 字典序/数字规范化 | 本轮不取：需要额外跨平台数字/字符串规则与库，收益不抵当前 typed envelope 固定字段的简单性；可在 A0 另议 |
| C4 | 用现有 `lineResultFingerprint` 拼接或当 `result_json_sha256` | 不接受：它是内部长度前缀，不能 round-trip 成 result 文件，也不覆盖多行 envelope/manifest；可留作缓存键，不能冒充文件哈希 |

## 4. 建议的页级最小证据包（候选 B1，未批准、未实现）

### 4.1 文件与版本

新版本名建议 `recognition.page_evidence_bundle/1`，**不修改现有单行 `recognition.evidence_bundle/1`**。一页的完整包只允许四个文件、各一份，名固定：

| 文件 | 来源与责任 |
|---|---|
| `manifest.json` | 已校验页 manifest 的**原始字节**；finalizer 只读，不重排/不重编码、不改写来源 |
| `result.json` | 按 §3 C1 编码的多行规范结果；程序从最终 lines 产，不能拿调用方任意字符串 |
| `evidence.json` | 唯一一份页级 `recognition.evidence/1.0`，以现有 evidence schema 校验；必须由页聚合与编码一次产生，不能粘多份行级 evidence |
| `checksums.json` | 固定字段顺序的纯 ASCII JSON：`bundle_version`、`manifest_sha256`、`result_sha256`、`evidence_sha256`；不把自身/根哈希放进去造成循环 |

- `checksums` 的三个 payload 哈希均由实际文件 UTF-8 原始字节重算，`result_sha256` 必须等于 evidence 的 `result_json_sha256`；不沿用单行 `line_fingerprint`，也不以“每行 fingerprint 的数组”冒充页指纹。
- `bundle_sha256` **不写进 `checksums.json`**，由 builder 返回/宿主记账。候选算法沿用现有风格：对以下 ASCII 文本（每行 LF 结尾）的 UTF-8 字节取 SHA-256：

  ```
  recognition.page_evidence_bundle/1
  manifest.json:<manifest_sha256>
  result.json:<result_sha256>
  evidence.json:<evidence_sha256>
  checksums.json:<checksums文件自身字节SHA256>
  ```

  这是拟议算法，本轮没有生成页 bundle，也没有为它挑一个真实/伪造的根哈希。最终域名、字段名/文件名由 A0 在 Q-02-G3 批准后定。
- 最小包**不含裁图原始字节/模型原始响应**；它们是外部证据，calls 里已有其哈希。若将来要离线复跑/携带原图，另开范围；不能宣称这四件包可单独重算模型输出或证明原图真实。没有数字签名：哈希链能让**给定可信根时**发现文件损坏/被换，不能阻止持有根写权限的人全部重算后改成另一版；宿主须把 `bundle_sha256` 存到包外可信记录，安全/真实性不是本轮新增承诺。

### 4.2 验包必须做的（以后实现，本轮不等式）

1. 输入只有字节和调用方给定的可信根/期望版本；严格检查恰好四个允许文件、各一次、无额外/重复/路径穿越；不把 runner `completed`/断点或目录“看起来齐”当通过。
2. 解析 checksums 固定形状，重算三份 payload 哈希与 checksums 自身字节哈希；`result.json`、`manifest.json` 必须按批准规则严格 typed 读取，不能以通用解析通过代替。
3. 核对 manifest schema/页身份；result schema/成员/每行版本与 DTO 往返；evidence schema/页身份/来源/manifest/result 哈希；仅当全部一致才返回已验页对象。D-088 的 runner 缺口仍未修；页入口不能依赖它，断点续跑也必须重验。
4. 聚合口径维持 v52 手算：调用/findings 按系统顺序，未知费用保持 null 不冒 0/部分和，显式零费用保留，未解项与 observations/uncertainties 不静默删改；Q-06 未决下不重解释已给 pending；`stage_timings` 只收显式测量值，页 `wall_ms` 只收调用方显式页墙钟，不能拿 latency 合计或 stub `[]` 编造。POL-02–06 仍待定，本轮没有造完整 `RecognitionEvidence` 来假装这些都已解决。

### 4.3 包方式选项

| 选项 | 做法 | 本轮建议 |
|---|---|---|
| **B1（建议）** | 独立页版本四文件包（含原始 manifest、规范 result、一份页 evidence、checksums），纯字节/KMP API + 页 verifier，宿主原子落盘 | 最小、能自查页身份/成员/结果字节/证据绑定；不借单行三文件包。落盘原子写入/权限/保留期限另由宿主/用户定，本轮不实现文件 IO |
| B0 | 直接沿用现有三文件 `evidence.json/result.json/checksums.json` | 不接受：无 manifest 原字节、无 manifest 哈希、checksums 只有单行 fingerprint，不能证明多行顺序/manifest 原字节；若硬塞会悄悄改变已发布版本语义 |
| B2 | 除 B1 外连原图、裁图、每次 raw response 全打进包 | 不取为最小包：体积/PII/保留策略/重复存储问题未决；哈希已在 evidence，后续可另案做可选原图归档，不能冒充“最小” |

## 5. 以后要验的负例（写入报告，全部未执行）

报告 `planned_acceptance_not_executed` 共列 **8 条 ENC + 10 条 BND**；本轮真正执行的只有 §2 三个现有单行 KMP 探针和 Python 字节敏感度小例。**AC-21/AC-22 仍没有实现/通过，`executedCount` 不因本轮变成已验实现。** 重点反例如下：

- **ENC（AC-21）**：两次独立构造同页同字节；白空格/BOM/换行/键重排/等价数字拼写不冒充规范字节；严格 decode 后 DTO 相等且重编码字节相等；1.0/1.1 混合保留各自版本和 observations/uncertainties；null/数组顺序/任一字段变动会变哈希；缺字段/未知字段/错误版本/1.0 带 observations 被拒；非有限数字/孤立代理项无有损替换；JVM/iOS/Android 金字节一致（待实现测试，本轮未运行三端）。
- **BND（AC-22）**：好基线四件包通过；单改 result/evidence/manifest/checksum 被发现；全部重算后外部根不同（不宣称签名/真实性）；反序/缺/多/重复行、失败行、跨页行、错 crop、页身份/来源/预处理/manifest/result 哈希不一致被拒；result `{}` 但哈希自洽的“opaque result”不能再靠哈希过（对照 §2 现有 builder 的实际局限）；多余/重复/缺文件/错误版本被拒；null result 哈希不能带 result 文件；断点/runner 状态不能代替重新验包；unknown cost/null 与未解项保留；独立小工具从存储字节重算整条链。

## 6. 待定转为可裁定项（仍不是批准）

| 项 | 当前建议/仍未定 | 谁定 |
|---|---|---|
| POL-01 / AC-21 | 收窄为 C1 页 envelope+typed 行编码、SHA 覆盖实际字节；嵌套字段顺序/标量/严格 decoder 等 A0 发布后实现；Python 示范不是验收 | A0 + 用户 Q-02-G3 |
| POL-02 stage_timings | 来源/合并顺序/是否可空仍未定；不拿 calls 推算，不把 `[]` stub 说成已覆盖 | A0/用户 |
| POL-03 wall_ms | 仍是显式页墙钟（不等于 latency 和）；最终字段名/API 路径未定 | A0/用户 |
| POL-04 零调用 cost | 仍未定；不借本轮示例擅定 | A0/用户 |
| POL-05 重复 id | 仍未定；本轮不造去重/后缀；后续只能保序保留并显式报告冲突或由契约规定，不能静默改 id | A0/用户 |
| POL-06 / Q-06 | 仍未定；页层只保留输入，不把误报/不确定偷偷消音或重解释成 resolved | 用户 |
| 新 D-089 | 单行 evidence encoder 对任意 correction Map 顺序敏感，未修；是否/何时统一到规范编码，待闭环后按台账，不在本轮顺手改 | 按台账 |

## 7. 收尾

- **计划出处**：V21-203 / S5-Q-02 v52 下一项，AC-21/AC-22 的 A0 只读选项草案。
- **完成项**：查清当前无页 result 契约/页 API；动态探针确认现有单行 encoder 对 Map 顺序不等价、单行 builder 接受与任何 line 都不对应的 `{}` 但仍检查声明哈希错；落 C1 页结果/ B1 四文件页包最小建议、v52 合成示范字节/哈希敏感度、18 条待实现负例；报告两次 JVM/重跑逐字节同。未实现页编码/finalizer/bundle/verifier，未造完整页证据/真实结果，未改 KMP/契约/产品。
- **新登记的问题**：**D-089（未修，低层级编码缺口，现有 S4 构造路径未证明受影响）**。POL-01–06、Q-02、Q-06 是待定口径，不是新缺陷；D-046–D-088 保持未修。
- **下一轮**：仍按 V21-203/S5-Q-02，在用户裁定前只读把 v37/v50/v51/v52/v53 收口为 Q-02-G3 决策单（批准后要新增哪些契约/API/测试与逐项边界；不批准则保持现状），不扩路线/不实现。Q-02/Q-06 待决，不宣称 S5、自动校核、准确率或 K1–K6。
