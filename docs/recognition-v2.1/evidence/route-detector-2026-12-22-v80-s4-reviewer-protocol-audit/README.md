# v80 · W-C 第三段真实 S4 reviewer、S2 传输与最高推理档 / Q-06 边界只读审计

日期：2026-12-22。对应报告：[V21-203-S5-WC-S4-REVIEWER-PROTOCOL-v80.md](../../V21-203-S5-WC-S4-REVIEWER-PROTOCOL-v80.md)。

## 内容

- `audit_s4_reviewer_protocol_v80.py`：纯 stdlib、只读审计。只读取仓库源码/文档，不跑 Gradle、不联网、不调用模型、不导入或执行应用类、不写工作区。
- `s4-reviewer-protocol-v80-audit.json`：脚本 stdout 的单行 JSON（`sort_keys`、紧凑、末尾一个换行）。

脚本 SHA-256：`19f38a5034adc8d57c337deb618f2cafa6990f6fc2250d2879cc2bbd2ac2d91e`。  
报告 JSON SHA-256：`aeb23ffbaa2f39bdba7e8b64cadb505bc419e3e4557cb89242e60c0e37869358`。

## 固定事实

- 固定 **21** 个输入文件（S4 类型/引擎、RedPoint/裁图、模型协议/工具/S2 提示词、S3 规则、兑现 DTO、S4 缓存、服务、S2 宿主/HTTP 传输、本地模型运行时/设置/模型类型、证据 schema、Q-06 矩阵/路线决策单/v79 报告）的字节、行数、SHA-256。审计前后都核对，未改这些文件。
- 实读 `S4ReviewRequest` 8 字段、`S4ReviewResult` 5 字段、`S4ReviewUsage` 9 字段、`S4Config` 9 字段；`S4Patch` 仍只有 4 类且无 observation 补丁。`S4ReviewRequest` 不含 manifest/原整页/S3 Violation/context/carry/isFinalLine/prompt/tools/responseSchema/previousAttempts。请求有 `EvidenceCrop.pngBytes` 和宽高，可作 PNG 图片发出；裁图是局部证据图，不是整行 crop。
- 生产 `S4RedPointReviewer` 唯一具体类是需注入 delegate 的 `CachingS4RedPointReviewer`；生产 `S4ReviewResult` 构造 **0**、`S4ReviewRequest` 仅引擎 `:219` 构造 **1**、`S4VerificationEngine`/`S4Config` 构造 **0**；生产无 S4 prompt/tool/parser 符号。`PitchLinePromptFactory` 是 `v21-s2-pitch-1.0.0` / `milestone_pitch_only`。
- 冻结模型协议支持 systemPrompt、USER/ASSISTANT/TOOL 消息、图片和 tools schema；没有 `response_format`。S2 四工具 `crop_zoom/get_line_hint/symbol_table_lookup/report_uncertain` 绑定 S2 整行裁图/继承属性/符号表/Uncertainty 语义，S4 请求无 tools/继承/符号表，不能原样改名当 S4 工具。
- S2 HTTP 传输核对：模型必须等于 `config.model`、非空 `extra_body` 拒绝、OpenAI 需 `send_reasoning_effort=true`、OpenAI 档位 `low/high/max`、Anthropic `off/low/high/max`、Anthropic `off` 关闭 thinking、原文 `rawResponse` 保留、OpenAI tool 图拒绝、不含 S4 符号。`currentV21ModelTransport` 默认取 `currentLlmModelConfig()`；传输/工厂在生产中除自身文件外引用 0。它是可复用的线格式层，不提供 S4 prompt/工具/schema/result 解析。
- 运行时默认 `initial=high, review=high, final=max, send_reasoning_effort=false`；`effort_final` 由本机配置解析。设置草稿保存未暴露的 `originalFields`，页面不暴露各角色档位。`highestReasoningEffort` 生产出现仅在 S4 类型与引擎；S4Config 无默认，引擎只做 `finalModel.reasoningEffort == config.highestReasoningEffort` 的字符串相等检查；无供应商能力表/最高档解析器。默认 `max` 或字符串相等不能证明供应商真实最高档。
- Q-06 核对：`RedPointTrigger` 7 字段无 details；Collector 只进 `${code} ${message}` 与 `ruleCode`，不转发 `Violation.evidence`；一致性子例标识只在 `Violation.evidence.details` 字符串。`RULE_FALSE_POSITIVE` 只验纯 S3/引用、按 code+measure+severity+message 找 current violations、不重验/不查子例/不查目标状态，消音所有匹配 id/fingerprint；`ReplaceEvent` 只拦被观察 note 改成非 note，note→note 改 alter 放行且 observations 不变，重验结案条件 `newError==null && targetGone`（newError 用 code+measure+message，targetGone 仅 code+measure）；`resolvedByCurrentState`/`triggersResolved` 只按 code+可选 measure；`fullyResolved` 只是 pendingList 空；reviewer 异常仍写 `ZERO_SHA`/0 token 占位。
- 脚本输出 7 条 Q-06 未决硬拒绝项；没有新 D、没有新代码/测试、没有执行 Gradle/真实模型/联网/产品调用/页证据。Q-06 待用户裁定，真实模型 S4 接线保持关闭。

## 复跑

```bash
python3 -m py_compile docs/recognition-v2.1/evidence/route-detector-2026-12-22-v80-s4-reviewer-protocol-audit/audit_s4_reviewer_protocol_v80.py
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v80-s4-reviewer-protocol-audit/audit_s4_reviewer_protocol_v80.py
```

脚本不跑 Gradle、不写工作区；仓库根和 `/tmp` 运行，stdout 应逐字节一致。
