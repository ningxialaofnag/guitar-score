# v83 / W-C 第六段 · S4 提案补丁到既有 S4Patch 的纯映射只读证据

对应文档：[V21-203-S5-WC-S4-PATCH-MAPPER-v83.md](../../V21-203-S5-WC-S4-PATCH-MAPPER-v83.md)。

## 运行

纯 Python 标准库只读脚本，可从任意目录运行，退出码 0 表示全部断言成立：

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v83-s4-proposal-patch-mapper/audit_s4_proposal_patch_mapper_v83.py
```

脚本输出单行 JSON（排序键、紧凑无空格），与同目录 `s4-proposal-patch-mapper-v83-audit.json` 逐字节一致。它只读已落盘文件，不跑 Gradle、不执行 Kotlin、不联网、不调模型、不写工作区。

## 校验内容（54 条断言全过）

- 固定 **15** 个源文件/契约/schema/协议/v81/v82/决策文档的 SHA-256；全部未变。
- 实读新映射器：在 core commonMain；无 import；一个 object/一个函数；无 `var`/可变集合；签名只接受非空 `S4ProposalPatchV1` 并返回 `S4Patch`；四分支均穷尽，字段赋值与源字段一一相同，无额外转换/校验；不解释整份 `S4ProposalV1`；不触及 `S4ReviewResult/S4ReviewRequest/S4ReviewUsage/engine/reviewer/config/ledger/parser/model/transport/HTTP` 或 Java/kotlinx。
- 实读既有 `S4Patch` 仍为 `ReplaceEvent/InsertEvent/RemoveEvent/RemoveUnknownSymbol` 四类；v81 提案 DTO 亦为同名四类；无 observation 补丁变体。
- 实读新测试 6 个 `@Test`、7 次 `S4ProposalPatchMapper.map` 调用；四类都同时断言源 DTO 与目标 `S4Patch` 类型；使用 v82 Accepted 解析结果、`assertSame` 固定事件对象原样保留；测试不构造/使用评测、引擎、模型传输、结果或用量的任何对象。
- 扫描 core commonMain、App commonMain、CLI main 生产源码：新符号 `S4ProposalPatchMapper` 在其自身文件外引用 **0**；`S4ReviewRequest(` 构造总数减声明仍 **1**（仅引擎），`S4ReviewResult(`/`S4VerificationEngine(`/`S4Config(` 构造 **0**。
- 实读 Q-06 行仍“待裁定”、仍“不接真实模型”；冻结契约/两份 line-result schema/既有 S4 类型/引擎/解析器哈希未变。
- 实读 core JUnit XML：**29 套件/353 测试/0 失败/0 error/0 skipped**；App：**108/877/0/0/0**；新 `S4ProposalPatchMapperTest` 套件 6/6 通过、6 个用例名唯一。

## 本目录文件哈希（SHA-256）

| 文件 | SHA-256 |
|---|---|
| `audit_s4_proposal_patch_mapper_v83.py` | `da6a4745ef877fc46c5332c66873705123e4a0c463ec17893a6681fe8880c3ed` |
| `s4-proposal-patch-mapper-v83-audit.json` | `6f4af4f7077edae6b3a7d4e124d00c27ecfc53484c18660ca88b6d33a5c0c4e4` |

验证记录：`py_compile` 通过并删除 `__pycache__`；仓库根与 `/tmp` 各运行一次，stdout 逐字节相同。

## 边界

这是有界离线**结构字段映射**与机器对账，不是 reviewer/提示词/模型调用/用量/真实校核/引擎解锁/产品验收。未联网/调模型；未构造 `S4ReviewResult/S4ReviewUsage/RecognitionEvidence/Score`；未写产品库；不改冻结契约或产品；无新 D、无修复。Q-06、W-G05–W-G10、D-046–D-095 保持，不宣称真实识别、S4 自动校核、S5、准确率、速度或 K1–K6。
