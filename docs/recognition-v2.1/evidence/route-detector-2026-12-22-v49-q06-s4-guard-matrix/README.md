# v49 · Q-06 现有 S4 守卫边界与选项/测试矩阵只读证据

2026-12-22。报告正文：[`../../V21-203-Q06-S4-GUARD-MATRIX.md`](../../V21-203-Q06-S4-GUARD-MATRIX.md)。本轮只读当前 KMP 源文件、观察契约 README 和已提交 v48 审计 JSON；**未改 KMP/契约/规则/阈值/producer/模型/产品，未运行模型或联网，未新增动态用例/准确率数字**。

## 文件

- `audit_q06_s4_guard_matrix_v49.py`：Python 标准库只读审计。对当前源码做精确锚点/结构断言（4 个 S4Patch 类型均非 observation、ReplaceEvent 守卫只拦 kind 变化、RemoveEvent 拦任何引用、RULE_FALSE_POSITIVE 无子例守卫、trigger 无 details、结案判定只看 R-04+measure），从 v48 JSON 重算汇总，输出 Q-06 四档选项与 16 条待实现测试矩阵。
- `q06-s4-guard-matrix-v49.json`：机器可读结果，SHA-256 `262d9550c8263f400b90f472c855e3722c78d497552ffd6e38879e44c4f1be60`。包含全部输入相对路径/字节/哈希、源码行号、v48 重算数量、每档选项和逐选项测试期望。

## 结果摘要

- 当前 `S4Patch` 白名单：`ReplaceEvent` / `InsertEvent` / `RemoveEvent` / `RemoveUnknownSymbol`，**observation 补丁 0 个**。
- `ReplaceEvent` 仅拦被 note-only observation 引用的 note→非 note；note→note 的 `alter` 等字段不被该守卫拦，仍交由重验。`RemoveEvent` 拒绝任何被 observation 引用的 event；既有 3 个观察守卫测试锚点已核对。
- `RULE_FALSE_POSITIVE` 只验纯 S3/引用 ID/能找到匹配，不区分子例；接受后记录 suppressor ids/fingerprints 和 `resolved=true`，不改工作稿/observations。匹配用 R-04+measure+severity+message；结案判定只看 R-04+measure。
- `RedPointTrigger` 无 `details` 字段，collector 不转发 `Violation.details`；一致性子例当前只通过 message 文字可辨。这对 B/C/D 任何子例 guard 都是必须先补的结构缺口。
- v48 重算：原始 4 份仍 266 事件/16 uncertainties/5 observations/14 旧 R-04/0 新规则；10 个临时反事实例的误报探针 10/10 整组消音、新规则 active 清空但工作稿/observations 不变；改 event 探针 10/10 回滚，共 30 条 `revalidation_passed=false` 尝试记录。旧/新 R-04 合并、每系统整行裁图等事实与 v48 一致，不是新实测。

## Q-06 选项与建议（待用户裁定）

| 档 | 摘要 |
|---|---|
| A | 维持现状：可误报消音、可只改 event；**不推荐常态使用**（v48 已证可消音而数据不改） |
| B | 只禁含结构化一致性子例的组误报消音；仍允许现有 event 修正，错在 observation 时无修改通道 |
| C | B + 另案评审的最小 observation Replace/Remove 白名单补丁，绑定证据图/旧新值/原因/轮次并重验；若要自动纠错优先目标，但本轮不实施 |
| D | 该子例暂不自动结案，恒 pending 交人工；助手建议立即按 D 操作冻结，不接真实模型 S4，待用户裁定后再升级 |

完整 16 条待实现测试矩阵（Q06-T01–T16）见报告 §4 与 JSON `test_matrix`。**这些是条件化验收计划，不是本轮运行结果。**

## 复现与验证

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v49-q06-s4-guard-matrix/audit_q06_s4_guard_matrix_v49.py
# 异路径确定性：
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v49-q06-s4-guard-matrix/audit_q06_s4_guard_matrix_v49.py --output /tmp/q06-v49.json
cmp docs/recognition-v2.1/evidence/route-detector-2026-12-22-v49-q06-s4-guard-matrix/q06-s4-guard-matrix-v49.json /tmp/q06-v49.json
```

本轮运行：默认与 `/tmp` 异路径 JSON `cmp` 字节相同；`python3 -m py_compile` 通过；`git diff -- core/recognition contracts tools` 为空（产品/契约/工具未改）。脚本打印的第一行含所写路径，因此 stdout 不用于跨路径比较，比较对象是 JSON 字节。无新 D；D-046–D-087、Q-02、O-07 等边界不变；未宣称 K1–K6 或自动校核。
