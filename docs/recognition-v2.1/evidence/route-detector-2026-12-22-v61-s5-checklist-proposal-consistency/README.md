# v61 · S5 G1/G2 清单 × v57 提案只读一致性收口证据

2026-12-22。详细报告见 [`../../V21-203-S5-CHECKLIST-PROPOSAL-CONSISTENCY.md`](../../V21-203-S5-CHECKLIST-PROPOSAL-CONSISTENCY.md)。

本轮只读把 v60 的七项 G1/G2 决策清单与 v57 提案的 18 个 Score 字段来源、6 条换算/空集合政策、4 条跨字段义务及 30 条待实现测试对账；记录并落实用户 2026-12-22 QQ 的两条裁定（标准定弦是默认，谱面标了非标才按非标；常规口径按国际惯例/现有契约自行处理，不再问用户）。**未实现、未批准契约、未跑 Gradle/schema/S5/KMP/CLI 测试、未联网、未调模型、未产 Score。**

## 文件

- `audit_checklist_consistency_v61.py`：纯标准库只读脚本。绑定已提交的 v57 报告与文档、v58/v59 报告、v60 报告/文档/脚本共 7 个 SHA-256；断言 7 项清单、25 条测试归属（S5CTX-04..28，S5CTX-16 跨 G1-A/D）、5 条跨切面测试不归属单一政策项、30 条仍全部 `executed=false/passed=null`、28 条政策条款（12 一致、14 需补明、1 被用户定弦裁定取代、1 测试计划缺口）、15 个发现且 0 个需用户答复。不构造 Score，不调用任何 KMP/CLI/校验器。
- `consistency-v61.json`：单行规范报告。SHA-256 `15a2aa5a5147829f489c350069e3d9fea55a312b012ec0a5332111e0572c2bab`（27141 字节）。
- 脚本 SHA-256 `75669818b4472c55d05f655c51a235ea6d8c48070c323d929a75e8a2698ab01c`。

## 绑定来源

| 来源 | SHA-256 |
|---|---|
| v57 提案 JSON | `471f52a372d0f99b3d80481cc83319c4167dae2590e80ed21712f27ea91155b8` |
| v57 提案文档 | `41cfe0408f46f2f5d39cb28f171e81b936d6c5155c6f34e1c1e9249766c1d3c2` |
| v58 schema 报告 | `537c38bb64c5a8c1090a2f1502e8960c9cceb4c75b58fcba9e43a2bec6d06b91` |
| v59 校验器映射报告 | `8aa3dfe156fdac5a7a3e08b9e8d2fbe4b166ec9a025355bff334ffd85cd5a973` |
| v60 清单 JSON | `efe63c0dfe8ad2d5bb7f6cc813ce64752b3920a8263d40ba936d4408783ca05a` |
| v60 清单文档 | `ee03c1e9cd66e0940c08c20656be2443d9b4dc59b748beeae88b19b11d1ba75d` |
| v60 脚本 | `1d07050acb446b050529d3c25ce1c1e458d99582978fd4b7ad03914dd443083c` |

## 结果摘要

- **用户裁定（2026-12-22 QQ）**：UC-01 定弦——未标非标准就是标准，标了非标准就按谱面，按客观事实、不需用户批准；UC-02 常规口径——按国际惯例与现有契约自行处理，不再把常规问题抛给用户。15 个发现均已按此给出下轮规格/测试处理，用户答复数 **0**。
- v60 的 G1-B“tuning 缺失/未知 tuning_id 一律拒绝”建议被 UC-01 取代；v60 保持历史文件不动，冲突以 v61 报告为准。
- **测试**：v57 30 条中 25 条（S5CTX-04..28）归到七项，S5CTX-16 跨 G1-A/G1-D；未归属的 5 条是 S5CTX-01/02/03/29/30（跨切面正例/前置/确定性/总验收），不是遗漏；本轮执行 0 条，仍全未执行。测试计划缺 1 项：`measures[].number` 显示映射；另发现 `harmonies` 可选省略无专门探针/决策行，下一轮补验收（当前亦未执行）。
- **未改** KMP/CLI/契约/规则/producer/模型/产品，无新产品缺陷 D；D-046–D-091 不变。`tuning_policy_implemented=false`，本轮未把任何政策落为代码。

## 复现

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v61-s5-checklist-proposal-consistency/audit_checklist_consistency_v61.py
```

仓库根与 `/tmp` 工作目录两次运行的 stdout 逐字节一致（sha256 `15a2aa5a…c2bab`）；输出即报告 JSON。
