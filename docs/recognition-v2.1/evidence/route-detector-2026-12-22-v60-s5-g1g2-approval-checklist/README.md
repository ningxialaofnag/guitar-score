# v60 · S5 G1/G2 待批政策清单（只读决策请求）证据

2026-12-22。详细清单见 [`../../V21-203-S5-G1G2-APPROVAL-CHECKLIST.md`](../../V21-203-S5-G1G2-APPROVAL-CHECKLIST.md)。本轮只把 v59 的 25 条 NEW 盲点归入 v57 的七项待批决策 G1-A..D / G2-A..C，逐条写政策问题、建议选项、不批时的 fail-closed 拒绝路径与对应 v57 待实现测试。**未批准、未实现、未执行任何 S5/KMP/CLI 测试、未跑 Gradle、未联网、未调模型、未产 Score。**

## 文件

- `audit_g1g2_checklist_v60.py`：纯标准库只读脚本。核对两份已提交报告的 SHA-256 后，断言 25 条 `mapping_pool=NEW` 的探针与清单 `probe_ids` 一一相等、每条只归一个决策项且其 v57 测试在该项 `v57_tests` 中、每项 `probe_ids` 与 `probe_rows` 一致、G1=16/G2=9、7 项待批/0 批准/0 实现、v57 30 条仍全部 `executed=false/passed=null`。不读取/构造任何 Score，不调用任何外部命令。
- `g1g2-approval-checklist-v60.json`：单行规范机器可读清单（`decision_items` 7 项、`probe_rows` 25 行、摘要、绑定哈希）。SHA-256 `efe63c0dfe8ad2d5bb7f6cc813ce64752b3920a8263d40ba936d4408783ca05a`。
- 脚本 SHA-256 `1d07050acb446b050529d3c25ce1c1e458d99582978fd4b7ad03914dd443083c`。

## 结果摘要

| 决策项 | 标题 | NEW 探针数 | 对应 v57 测试 |
|---|---|---:|---|
| G1-A | 身份、说明与来源 | 5 | S5CTX-05,06,07,08,16 |
| G1-B | 乐器设置、编配与音高换算 | 6 | S5CTX-09,10,11,12,13 |
| G1-C | 时钟：有理数时值与已证小节时序 | 2 | S5CTX-14,15 |
| G1-D | 版本常量、初始历史与显示小节号 | 3 | S5CTX-04,16 |
| G2-A | 未决/占位阻塞策略 | 2 | S5CTX-17,25 |
| G2-B | 全局唯一标识与跨页关系 | 1 | S5CTX-20,24 |
| G2-C | 结构、标记作用域、空集合与无损账本 | 6 | S5CTX-18,19,21,22,23,26,27,28 |

- 合计 **7 项 pending、0 项 approved、0 项 implemented；25 条 NEW（G1 16 / G2 9）逐条有政策问题/建议选项/不批时拒绝路径/建议原因标签（仅命名建议，未实现）/v57 期望**。所有 25 条 `v59_existing_validator_flagged=false`；v57 的 30 条待实现测试仍全部未执行（本轮执行 0、新 KMP/CLI 测试 0）。
- 绑定：v59 报告 SHA-256 `8aa3dfe156fdac5a7a3e08b9e8d2fbe4b166ec9a025355bff334ffd85cd5a973`，v57 提案 JSON SHA-256 `471f52a372d0f99b3d80481cc83319c4167dae2590e80ed21712f27ea91155b8`，两者状态均只读、未批准/未实现。
- 25 条 NEW 覆盖 v57 政策中的「缺来源/占位/空集合/唯一 ID/换算」等专属门槛；v59 已有的 7 个 REUSE（P19、P20×3、P21 拍号越界、P26、P27）不在 25 条内，但 S5CTX-19/20/21/26/27 的对应政策仍列为相关项（不重复计数）。S5CTX-16 同时关联 G1-A（严格时间戳解析）与 G1-D（初始历史政策）。

## 边界

清单内容是对 v57 §3–§5 建议口径的归并整理，不是新契约/新政策生效；任何一项是否批准只由用户明确回复决定。原因标签（如 `policy_not_approved:tick_conversion`）是将来机器可读拒绝原因的命名建议，当前无对应代码。未改 KMP/CLI/契约/规则/producer/模型/产品，未联网/调模型，未造 Score/MusicXML/AcceptedPage/证据包；无新产品 D，D-046–D-091 不变，Q-02/Q-06 仍待用户裁定，G1/G2 待批。

## 复现

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v60-s5-g1g2-approval-checklist/audit_g1g2_checklist_v60.py
```

仓库根与 `/tmp` 工作目录两次运行的 stdout 逐字节一致；输出即报告 JSON。
