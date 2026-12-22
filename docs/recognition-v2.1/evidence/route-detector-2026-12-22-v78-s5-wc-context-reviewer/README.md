# v78 · W-C 第一段 S3 上下文与 S4 校核 / Q-06 只读审计

日期：2026-12-22。对应报告：[V21-203-S5-WC-CONTEXT-REVIEWER-v78.md](../../V21-203-S5-WC-CONTEXT-REVIEWER-v78.md)。

## 内容

- `audit_wc_context_reviewer_v78.py`：纯 stdlib、只读审计。只读取仓库源码/文档，不跑 Gradle、不联网、不调用模型、不导入或执行应用类、不写工作区。
- `wc-context-reviewer-v78-audit.json`：脚本 stdout 的单行 JSON（`sort_keys`、紧凑、末尾一个换行）。

脚本 SHA-256：`63eba74cc1a406c108bae37c41a4fa39e3eab549a9f213059aa99715cbd00833`。  
报告 JSON SHA-256：`5a8b06c84e80f57f6a1b6dd4b9a50aa20cca2c72a9c9753c9487fb744c924375`。

## 固定事实

- 固定 18 个输入文件（3 个 S3 相关、4 个 S4/缓存相关、契约与 README、S1/S2/W-B 三个 App 边界、1 个构建文件、3 个相关文档）的字节/行数/SHA-256；审计不修改它们，不改 KMP/CLI/契约/规则/模型/产品。
- 实读 `ValidationContext` 四字段：`pageIndex` / `expectedStartMeasure` / `initialAttributes` / `previousLineEndAttributes`（默认 null）；`RuleCarry` 只有 `openTies` / `openSlurs`。生产扫描 `commonMain + App commonMain + CLI main` 的 `ValidationContext(...)` 构造 **0**。
- 实读 PageManifest、ManifestSystem、LineResult、S1RealPageOutput、PreprocessOutcome、S2HostPageRun.Completed、S2HostRecognizedSystem 的构造器字段：没有独立起始小节号、预期属性、S3 carry 或终止标志；S1/S2 边界也不携带 S4 所需的原整页 `GrayPage`。v76 `inherited` 只是上一系统 S2 的 clef/key/time。
- 实读 S3：`validateSystem` = 空 carry + `isFinalLine=true`；跨行必须顺序传 `RuleLineOutcome.carry`；R-02 用 `expectedStartMeasure+i`，R-01 弱起用它是否 ≤1，R-13 比较独立 `initialAttributes`，`previousLineEndAttributes` 只在 details 诊断。`Violation.bboxInPage` 在 S3 恒为 null。
- 实读 S4：`RedPointInput` 6 字段，引擎只用当前 `workingLine`；`ExternalRedPointSignal` 8 字段，三类外部信号生产构造 **0**；`EvidenceCropPlanner` 接原整页 `GrayPage`，先核宽高=manifest.source，再按 manifest transform 与邻小节/padding 从原页裁，产出确定性 PNG/SHA。`S4ReviewRequest` 8 字段、`S4ReviewResult` 5 字段、`S4ReviewUsage` 9 字段，`S4Patch` 只有 4 类且无 observation 补丁。
- 生产 main 的 `S4RedPointReviewer` 具体类只有 `CachingS4RedPointReviewer`（缓存装饰器，须注入 delegate）；生产 `S4ReviewResult(...)` 构造 0、`ExternalRedPointSignal(...)` 构造 0、`S4VerificationEngine(...)` 构造 0；App commonMain 对 8 个 S3/S4 新链符号引用全 0。`S4Config.highestReasoningEffort` 无默认且 finalModel 必须精确匹配。
- Q-06：`RedPointTrigger` 无 details；Collector 只把 `${code} ${message}`/code 带入。`RULE_FALSE_POSITIVE` 只查纯 S3，不重验/不改数据，用 code+measure+severity+message 匹配整组 id 与指纹，可能旧+新 R-04 同组整组消音；`ReplaceEvent` 只拦被观察 note 改非 note，note→note 改 alter 放行，S3 重验后 coarse code+measure 结案判定。Q-06 仍待裁定，真实模型 S4 必须保持关闭，不得自动结案、不得新增 observation 写权。
- 相关既有行为：reviewer 抛异常时，S4 引擎写 `ZERO_SHA`/令牌 0 的 `EvidenceCall` 占位；本轮只记录，不能当真实 usage/cost，与 v77 的未知用量 fail-closed 口径冲突，挂 W-G05/W-G07，不是新 D。
- 边界：只读事实核对；无新 KMP/CLI/契约/规则/模型/产品代码/测试，未跑 Gradle，新增测试 **0**，未联网/调模型/真实识读/页证据/产品切换；无新 D 编号；W-G05–W-G08 保持，Q-02/Q-06 仍待用户；不宣称真实识别、准确率、速度或 K1–K6。

## 复跑

```bash
python3 -m py_compile docs/recognition-v2.1/evidence/route-detector-2026-12-22-v78-s5-wc-context-reviewer/audit_wc_context_reviewer_v78.py
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v78-s5-wc-context-reviewer/audit_wc_context_reviewer_v78.py
```

脚本不运行 Gradle/测试，不写工作区；仓库根和 `/tmp` 工作目录运行，stdout 应逐字节一致。
