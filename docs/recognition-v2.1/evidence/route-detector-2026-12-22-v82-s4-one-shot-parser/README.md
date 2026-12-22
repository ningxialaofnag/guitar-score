# v82 / W-C 第五段 · S4 一次性响应严格解析器只读证据

对应实现说明：[V21-203-S5-WC-S4-ONE-SHOT-PARSER-v82.md](../../V21-203-S5-WC-S4-ONE-SHOT-PARSER-v82.md)。

## 运行

从任意目录运行，退出码 0 表示全部断言成立：

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v82-s4-one-shot-parser/audit_s4_one_shot_parser_v82.py
```

纯 Python 标准库只读脚本。stdout 为单行规范排序 JSON，与同目录 `s4-one-shot-parser-v82-audit.json` 逐字节一致；不跑 Gradle、不执行 Kotlin、不联网/调模型、不写工作区。

## 校验内容（57 条断言全过）

- 固定 **15** 个源/契约/提案/路线文件 SHA-256：新解析器、新测试、修改后的 `StrictJson`/`LineResultParser`，以及未改的 S4 类型/引擎/RedPoint/EvidenceCrop/模型协议、`RecognitionContracts`、`RecognitionServices`、两份 line-result schema、v81 提案、路线简报。
- 核对解析器版本常量与 v81 一致、根键 5 个、四补丁键集与 `kind`、`S4ProposalV1`/`S4ProposalPatchV1` 存在；调用 `StrictJson.parse` 和 `LineResultParser.decodeEvent`；redPoint 精确绑定、空白 expected 的调用方检查、封闭键与严格整数词法均在源码中。
- `StrictJson`：`Num.value/raw` 与解析返回 `RJson.Num(d, raw)`；`LineResultParser.decodeEvent` 仅可见性为 `internal`。两文件哈希固定。
- 实读拒绝码枚举 **15** 个，与解析器引用集合相等，且测试引用了全部 15 个；测试 `@Test` 恰 **17** 条，含 Accepted/Rejected 两分支、RULE_FALSE_POSITIVE 仅语法、12.0/1e0/溢出、原始词法用例。
- 去掉注释后，解析器代码对 `S4ReviewResult/S4ReviewRequest/S4ReviewUsage/S4VerificationEngine/S4RedPointReviewer/S4Patch/RecognitionModelRequest/RecognitionModelResponse/RecognitionModelTransport/ModelProfile/Http/CachingS4/kotlinx/java.` 的引用 **0**。
- 扫描 core/App/CLI 生产 main：六个新解析器类型名在自身文件之外引用 **0**；生产 `S4ReviewResult(`、`S4VerificationEngine(`、`S4Config(` 构造各 **0**，`S4ReviewRequest(` 仅引擎 `attempt` **1**。
- 路线简报 Q-06 行仍“待裁定”并写“不接真实模型”。
- 实读已产出的 JUnit XML：
  - core `jvmTest`：**28** 套件 / **347** 测试 / 0 failures / 0 errors / 0 skipped；`S4OneShotProposalParserTest[jvm]` 恰 17 条通过。
  - App `jvmTest`：**108** 套件 / **877** 测试 / 0 failures / 0 errors / 0 skipped（回归）。

脚本只对账已落盘结果，不运行测试本身；上述命令由本轮实际执行（见实现说明 §3）。

## 本目录文件哈希（SHA-256）

| 文件 | SHA-256 |
|---|---|
| `audit_s4_one_shot_parser_v82.py` | `9a2ac6504ed769cb82e2cf5beab60657bdc7e488ae4a6ecc0e82d0e31cd7e8b9` |
| `s4-one-shot-parser-v82-audit.json` | `5fbfcec2e30bc461e9470c4e9785c57f405822ef1711482bc06736a7f1611260` |
| 实现说明（盘上） | `7260b3e4c51962a32905402b387df44a34cf2cd383cf26ce59b1e6496b7c7552` |

验证记录：`py_compile` 通过；仓库根与 `/tmp` 运行 stdout `cmp` 0；运行后删除 `__pycache__`。

## 边界

本轮只新增纯离线解析/拒绝分类和测试。未接引擎/真实 reviewer/transport/prompt，不构造 `S4ReviewResult`/用量，不写页证据、不切产品；Q-06、W-G05、W-G07 等与 D-046–D-095 保持；不宣称 S4/S5、真实识别、准确率或 K1–K6。解析成功不是 Q-06 裁定或执行许可。
