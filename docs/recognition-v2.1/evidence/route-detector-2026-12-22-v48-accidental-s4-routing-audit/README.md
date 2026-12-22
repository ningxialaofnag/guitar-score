# v48 · accidental R-04 进入 S4 路由的只读审计证据

2026-12-22。详细结论见 [`../../V21-203-ACCIDENTAL-S4-ROUTING.md`](../../V21-203-ACCIDENTAL-S4-ROUTING.md)。本轮只读调用当前 KMP parser/validator/collector/crop planner/engine；未改产品源码/契约，未联网，未调用真实模型。

## 文件

- `audit_s4_accidental_routing_v48.py`：Python 标准库审计脚本。核对 4 份 v45 原输出与 p001 PDF/manifest 哈希，创建 10 个临时反事实副本，编译并 7 组调用 Java harness，汇总 JSON。
- `S4ObservationAuditHarness.java`：证据专用 harness。真实调用当前 KMP；内置确定性脚本 reviewer 三种模式（均不联网）。`always_uncertain` 非真实模型；`fix_target_to_glyph` / `false_positive_new_rule` 是仅用于检查代码分支的假设提案，不读原图，不能当作模型判断/正确修法。
- `s4-accidental-routing-audit.json`：机器可读结果。SHA-256 `201c678c00ef4c613a913b8d93eb0df7f5467800790d87f23d19cf1c2527050c`。

## 结果摘要

- 原始 4 份 v45 p001 真实输出：266 事件/16 uncertainties/5 条单引用 sharp observations；旧 R-04 仍 14 条，新子例 0。真实 S4（UNCERTAIN 桩）：红点 7/8/6/0，调用 8/8/8/0，pending 7/8/6/0；s01–s03 的 R-04 组含 3/7/4 个旧 triggers。每系统全部红点各共用一张整行级裁图。
- 10 个临时反事实例（5 个 `alter 1→0`，5 个 `glyph sharp→natural`）各恰新增 1 条新 R-04。10/10 进入既有旧 R-04 红点组，未新增红点，同 id/bbox/crop；`measure=0`，`Violation.bboxInPage=null`，红点/trigger 的 `eventId=null`，observation id 只在 message 串。系统内仍是每红点同一张整行裁图。
- `always_uncertain`：10/10 新 R-04 留在 active violations，目标组 pending，均为 2 review+1 final unresolved；无修正、工作稿不变。
- `fix_target_to_glyph` 脚本化提案：10/10 在 S3 重验被回滚（`reverted_revalidation_failed`），组仍 pending、新 R-04 仍 active、工作稿/observations 未变。
- `false_positive_new_rule` 脚本化提案：10/10 该组被标 `resolvedAfter=true` 且新 R-04 从 active violations 消失；同时该组全部旧+新 R-04 被 suppressor（4–8 个 id），但工作稿和 observations 未变。说明把 observation 不一致当规则误报消音，并无数据修正。

## 边界

输入是已见 v45 样本，不是新盲测；反事实副本仅是临时诊断输入，不是识别输出；脚本化 reviewer 不证明模型会做同样决定，也不测准确率/修复率。旧 R-04 是合成单小节桶作用域假象，不是真谱错误；临时改 event alter 可能同时改变这些旧 R-04 的条数。新规则进入组只证明程序接线；不解决 D-051/D-052，不满足 K1–K6。

## 复现

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v48-accidental-s4-routing-audit/audit_s4_accidental_routing_v48.py
```

依赖本机 v45 `/tmp/r12-local-p001-all/p001-s0{1..4}.json`（SHA 与 v45 摘要核对）、`~/Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf` 与已安装 CLI jar；均可用脚本参数覆盖。每次 harness 输出两次逐字节核对，原文件审计前后 SHA 一致。
