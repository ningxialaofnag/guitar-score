# v53 · 页结果规范编码/页级 bundle 最小选项（只读）

计划出处：[实施计划](../../IMPLEMENTATION-PLAN.md) V21-203 v52 下一项；决策说明：[V21-203-S5-Q02-ENCODING-BUNDLE-OPTIONS.md](../../V21-203-S5-Q02-ENCODING-BUNDLE-OPTIONS.md)。**这是候选/反例，不是新契约，未实现页编码器、finalizer、页 bundle 或 verifier。**

## 文件

| 文件 | SHA-256 |
|---|---|
| [page-encoding-options-v53.json](page-encoding-options-v53.json) | `b3fc5b1ce395891ab0001c7af346715d7eabe7e117517b6714993429b4eb20e8` |
| [audit_page_encoding_options_v53.py](audit_page_encoding_options_v53.py) | `d565d7998b50faef296c8944c4f49e380209227fbca46bc4a04cc1b9a2165403` |
| [ProbeEvidenceEncoders.java](ProbeEvidenceEncoders.java) | `186b578117aa335be55b247c8a4f23116638bec81570f2110171e8b283554311` |

## 复现

需要 JDK 21（本机 `JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home`）、已安装的 `tools/recognition-cli/build/install/recognition-cli/lib/*.jar` 和 v52 fixture。脚本只编译 Java 探针到临时目录、运行两个全新 JVM，随后自动清理；不运行 Gradle、不改安装 JAR、不联网。Python 标准库即可，不依赖 jsonschema。输出固定写本目录的报告（不含运行时时间/临时路径），两次重跑 SHA 相同。

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v53-page-encoding-bundle-options/audit_page_encoding_options_v53.py
shasum -a 256 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v53-page-encoding-bundle-options/page-encoding-options-v53.json
```

## 实际执行了什么

- 报告 `dynamic_probe_existing_single_line_kmp`：真实调用安装 JAR 的现有单行 KMP 编码器/`RecognitionEvidenceBundleBuilder`，3 个合成探针：
  - `MAP_INSERTION_ORDER`：两个相等 DTO（`before` Map 内容相同插入顺序不同）编码字节不同（两 SHA 不同，长度同为 747）——**新登记 D-089，未修**；现有 S4 的 linkedMap 路径本轮未证明受影响。
  - `OPAQUE_RESULT_ACCEPTED`：result 文本 `{}`、声明哈希自洽时，同一个无行证据对两条不同解析行都构建成功；行 fingerprint 不同，但 result 不解析、不与 line 比较。
  - `HASH_MISMATCH_REJECTED`：声明哈希与 result 文本不符时抛 `IllegalArgumentException`。
  - 两个新 JVM stdout 逐字节同；看 `cases` 的原始布尔/哈希结果即可。
- 报告 `illustrative_candidate_NOT_CONTRACT`：用 Python compact JSON 对 v52 合成两行构造候选页 envelope（**示范字节，不是 KMP 编码器/契约**）；结果 2702 UTF-8 字节，SHA-256 `b206eb8bd8e00c6528718e26a803e5b2a56e4a77d46e51195f92238e26afa500`。记录同构造重复、pretty、尾随换行、UTF-8 BOM、数字等价拼写、observation/事件/顺序/成员变化的哈希；用于说明“规范字节”和“语义变化”的要求。
- 静态锚点：现有五份 schema 无页 result；4 个页级候选符号在 `core/recognition` 主源码出现 0 次；现有单行 builder 只收 `line: LineResult`；现有证据编码器的任意 object writer 按 Map 迭代顺序输出。

## 对 A0/之后的建议（未批准）

详细字段/候选在报告 `policy_recommendations_not_approved` 和决策说明 §3–§5：

- **C1**：独立 `recognition.page_result/1.0` envelope（页身份/来源/预处理/manifest 哈希 + 按 manifest 顺序的完整 1.0/1.1 lines），typed DTO 固定字段顺序、紧凑 UTF-8，SHA-256 覆盖实际字节；不要通用 Map/JCS/单行 fingerprint 冒充。精确嵌套字段/标量/字符串和严格 decoder 待 A0 发布。
- **B1**：独立 `recognition.page_evidence_bundle/1`，恰好 `manifest.json`/`result.json`/`evidence.json`/`checksums.json`；checksums 系三个 payload 实际字节哈希，包根由版本+有序文件名/哈希计算并**存包外可信记录**。不改现有单行三文件 builder，不把行 fingerprint 数组当页指纹，不宣称未完成的签名/真实性。原图/裁图/原始响应不在最小包；stage_timings、wall_ms、零调用 cost、重复 id、Q-06 等仍待定，不造完整 evidence 来假装修齐。
- 报告 `planned_acceptance_not_executed`：8 条 ENC（AC-21）和 10 条 BND（AC-22）是将来的条件/负例；**未实现、未运行这些页级测试，不计数为通过。**

## 没做什么 / 边界

- 没改任何 KMP/contracts/规则/threshold/producer/model/产品代码，没改 v52 fixture；没新增真实识别/模型/网络调用，没造真实结果、完整 RecognitionEvidence、AcceptedPage、Score 或页证据包。
- 没实现页编码/finalizer/页 bundle/页 verifier，没修 D-088（runner 仍缺证据身份/哈希校验），没修新 D-089，没宣称 S5/K1–K6/准确率/速度。
- Python compact 示范不是产品规范证明；`recognition.page_result/1.0`、`recognition.page_evidence_bundle/1` 和所有字段/域名是待批建议。Q-02-G3/POL-01–06、Q-06 仍待用户/A0 裁定。
