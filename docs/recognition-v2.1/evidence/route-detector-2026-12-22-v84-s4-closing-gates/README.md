# v84 / W-C 第七段 · S4 纯离线片段收口与待决硬门只读证据

对应文档：[V21-203-S5-WC-S4-CLOSING-DECISIONS-v84.md](../../V21-203-S5-WC-S4-CLOSING-DECISIONS-v84.md)。

## 运行

纯 Python 标准库只读脚本，可从任意目录运行，退出码 0 表示全部断言成立：

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v84-s4-closing-gates/audit_s4_closing_gates_v84.py
```

脚本输出单行 JSON（排序键、紧凑无空格），与同目录 `s4-closing-gates-v84-audit.json` 逐字节一致。它只读仓库已落盘文件及工作区现有 JUnit XML，不跑 Gradle、不执行 Kotlin、不联网/调模型、不写工作区。

## 校验内容（75 条断言全过）

- 固定 **26** 个源文件/契约/证据 schema/v74/v77/v79/v80–v83 报告/路线决策简报的 SHA-256；全部未变。
- v81 仍是提案文档；候选请求版本 `…s4-one-shot-request/1` 在生产代码出现 **0** 次。v82 解析器常量与 v81 响应版本一致；Accepted/Rejected 边界存在；拒绝码 **15** 个、四 DTO 变体；17 条解析器测试；v83 映射签名未变、6 条映射测试；解析器/映射器去注释后不引用 Result/Usage。
- 扫描生产源码（core/App/CLI main，去注释）：v82/v83 新符号除自身实现及 mapper 消费 parser DTO 外引用 **0**；没有 `S4OneShotProposalParser.parse(` 或 `S4ProposalPatchMapper.map(` 调用点。v74–v79 的 `S1RealPageProducer`/`S2HostPageExecutor`/`RecognitionModelHttpTransport`/`S2HostEvidenceProjector`/`S2HostEvidenceMerger`/`S3HostPageExecutor` 均只在各自文件内，没有外部接线。
- 生产 `S4ReviewRequest(` 构造仍 **1**（引擎），`S4ReviewResult(`/**引擎**/**Config** 构造仍 **0**；`S4ReviewUsage(` 唯一构造是引擎异常占位 **1**；`S4RedPointReviewer` 的具体实现类只有需 delegate 的 `CachingS4RedPointReviewer`；生产无 S4 prompt/请求适配器。
- 实读 Q-06 事实：`RedPointTrigger` 7 字段且无 details；R-04 新子例身份仍在 `Violation.evidence.details`；`RULE_FALSE_POSITIVE` 分支无 `validateLine`、整组 `resolved=true`；`ReplaceEvent` 观察守卫只拦 note→非 note，保留 observations；`CORRECTED` 重验仍用 `newError == null && targetGone`，`resolvedByCurrentState`/`triggersResolved` 只按 `code+measure`；`fullyResolved=pendingList.isEmpty()`；`toRecognitionEvidence` 仍只取 `ledger.calls`。Q-06 路线行仍“待裁定/不接真实模型”。
- 实读 W-G05：冻结 `recognition-evidence` schema 的 `call.required` 含 `raw_response_sha256`（hex64 引用）与 `token_in`/`token_out`（非负整数）；引擎 reviewer 异常仍写 `ZERO_SHA`/0 tokens/0 latency 占位；S2 内部投影/merge 仍是 `internal` 且无外部接线。
- 实读 W-G07/W-G09：`highestReasoningEffort` 无默认且只做字符串相等；运行时 `effort_final` 默认 `MAX` 是本地标签；传输只做 OpenAI/Anthropic 档位白名单，仍拒绝非空 `extraBody`。
- 实读工作区现有 XML（**v83 最后一次运行，v84 未重跑 Gradle**）：core **29 套件/353 测试/0/0/0**，App **108/877/0/0/0**；v82 parser 套件 17/17、v83 mapper 套件 6/6。

## 本目录文件哈希（SHA-256）

| 文件 | SHA-256 |
|---|---|
| `audit_s4_closing_gates_v84.py` | `3c51bd904730e58dca8aa90644312c96f06507567dd8a806290ac051aed15173` |
| `s4-closing-gates-v84-audit.json` | `83261a62091000d9552443f066a7aaea44b44e2f75ffbfdc842e8979ea466e4f` |

验证记录：`py_compile` 通过并删除 `__pycache__`；仓库根与 `/tmp` 各运行一次，stdout 逐字节相同。

## 边界

这是**只读审计与决策清单**，不是新功能、真实 S4、解锁、页证据、产品验收或对 Q-06/W-G05 的裁定。未改/新增 KMP/CLI/契约/规则/模型/产品/测试，未联网/调模型，未运行 Gradle；测试数字来自既有 v83 XML。无新 D、无修复；D-046–D-095、W-G05–W-G10、Q-02/Q-06 保持，不宣称真实识别、自动校核、S5、准确率、速度或 K1–K6。
