# v81 / W-C 第四段 · S4 一次性无工具严格响应协议提案只读证据

对应文档：[V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md](../../V21-203-S5-WC-S4-ONE-SHOT-PROPOSAL-v81.md)。

## 运行

纯 Python 标准库只读脚本，从任意目录运行，退出码 0 表示全部断言成立：

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v81-s4-one-shot-proposal/audit_s4_one_shot_proposal_v81.py
```

脚本输出单行 JSON（规范排序、紧凑无空格），与同目录 `s4-one-shot-proposal-v81-audit.json` 逐字节一致。它只读仓库文件；不跑 Gradle、不执行 Kotlin/模型、不联网、不写工作区。

## 校验内容（82 条断言全过）

- 固定 **15** 个源/协议/冻结契约/v80 报告/路线简报的 SHA-256；全部未变。
- 实读当前 `S4ReviewRequest` **8** 字段、`S4ReviewResult` **5** 字段、`S4ReviewUsage` **9** 字段、`RedPointTrigger` **7** 字段（无 details）；`EvidenceCrop` 有 `pngBytes/pngSha256/pixels`；`RecognitionModelRequest` 有 `tools`、无 `response_format`；`LineResult` 有 observations。
- 实读现有 `S4Patch` **4** 类（`ReplaceEvent/InsertEvent/RemoveEvent/RemoveUnknownSymbol`，无 observation 补丁）；`VerificationAction` 三值；`RecognitionEvent` **22** 字段。
- 两份冻结 `line-result` schema 的 `$defs/event` 都是 **22 required / 22 properties / additionalProperties=false**，且与 `RecognitionEvent` 字段逐项（snake_case）一致。
- 扫描 core/App/CLI 生产 main 源码：`S4ReviewRequest(` 构造 **1**（仅引擎 attempt）；`S4ReviewResult(` **0**、`S4VerificationEngine(` **0**、`S4Config(` **0**。
- 路线简报 Q-06 行仍是“待裁定”、仍写不接真实模型。
- 提案文档中的两个 JSON 示例可严格解析：第一个是不带额外键的合法 `UNCERTAIN`；第二个只用来说明 `replace_event` 的键（`<...>` 占位明确不是合法输入）；提案关键门 P81-G1–G6 与关闭/拒绝措辞存在。
- 脚本不读取或依赖 git 状态；上面“本轮仅文档/证据”是执行记录，不是脚本对工作区的修改。

## 本目录文件哈希（SHA-256）

| 文件 | SHA-256 |
|---|---|
| `audit_s4_one_shot_proposal_v81.py` | `fad6d0928129c3b51c2a5256e329ea652804bbb075b489f5c4c96983fe8ccdaa` |
| `s4-one-shot-proposal-v81-audit.json` | `06f27589165d6ff200f69a2cc931c34c0f0211f1bc2ba29d688f03be3b02136b` |
| 提案文档（盘上） | `9d4d91569aba432bb85d6c495f757b37a6df637efe49a08be87442234e4fe65a` |

验证记录：`py_compile` 通过；仓库根与 `/tmp` 各跑一次，stdout 逐字节相同（`cmp` 0）；运行后删除 `__pycache__`。`py_compile` 只创建缓存，不改源码。

## 边界

这是**只读设计提案与机器对账**，不是可运行 S4 协议、解析器、提示词、reviewer、安全解锁或产品验收。未改/新增 KMP、CLI、契约、规则、模型、产品代码；新增 KMP/CLI 测试 0；未跑 Gradle；未联网/调真实模型；没有新 D、没有修 D。Q-06、W-G05、W-G07 等与 D-046–D-095 保持；不宣称真实 S4/S5、真实识别、准确率、速度或 K1–K6。
