# v85 · S4 R-04 入口守卫只读审计

对应报告：[V21-203-S5-WC-S4-Q06-GUARD-v85.md](../../V21-203-S5-WC-S4-Q06-GUARD-v85.md)。

## 文件

- `audit_s4_r04_guard_v85.py`：纯 Python 标准库只读脚本。
- `s4-r04-entry-guard-v85-audit.json`：单行、确定性 JSON 结果。

## 运行

在仓库根：

```sh
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v85-s4-r04-entry-guard/audit_s4_r04_guard_v85.py
```

脚本不运行 Gradle/Kotlin、不执行模型、不联网、不写工作区，只读已有 JUnit XML 与固定源/契约/决策文档。要在 Gradle 后复现计数，先按报告 §3 跑 core 与 App 的 `jvmTest --rerun-tasks`；本脚本不会替你重跑。

## 断言与摘要

- **53 条断言全部通过**。
- 固定 10 个输入 SHA-256：新改的 S4 引擎/测试，以及未改的 S4 类型、redpoint、v82 parser、v83 mapper、S3 校验器、两份冻结 schema、Q-06 路线文档。
- 核对 `S4AutomaticReviewGuard` 只按 `Violation.code == "R-04"` 判定；入口位于初始 S3 校验与红点收集之后、唯一 `reviewer.review(request)` 调用与 `resolvedByCurrentState` 之前，因此不可能先自动消音/自动结案或先请求模型。
- 核对守卫返回：原 `workingLine`/`workingViolations` 不变，每个初始红点各一条固定原因 pending，ledger 的 calls/attempts/corrections/resolved/false-positive 全部为空，`budgetExhausted=false`；守卫分支没有 reviewer、`S4ReviewResult` 或 `S4ReviewUsage`。
- 核对 `S4VerificationEngineTest` 18 个用例，包含新增 `r04BlocksWholePageBeforeReviewerAndPreservesWorklineViolationsAsPending`，并核对它验证 reviewer 调用 0、账本全空、工作稿/违规保留、混合其它规则红点一起 pending。
- 读取本轮已产出的 JUnit：core **29 套件 / 354 tests / 0 failures / 0 errors / 0 skipped**；App **108 / 877 / 0 / 0 / 0**。
- 核对 Q-06 路线文档仍为待裁定/不接真实模型，守卫不等同用户裁定，也不解锁真实 S4。

脚本 SHA-256：`37dcf62335e676f88447a3a815b2c188ce89a98a08b69f458a50943f1b4c5e8f`。  
输出 JSON SHA-256：`63ee5037cfe901ecd8173b963c375bd12d1bf01188135c07b5df6efa023ab71a`。  
`py_compile` 通过并清理缓存；从仓库根与 `/tmp` 各运行一次，stdout（即落盘 JSON）逐字节一致。
