# v57 · S5/V21-501 显式上下文与 G1/G2 提案（只读）

日期：2026-12-22。计划出处：v56 的下一项；主文档 [`V21-203-S5-EXPLICIT-CONTEXT-PROPOSAL.md`](../../V21-203-S5-EXPLICIT-CONTEXT-PROPOSAL.md)。**提案未批准、未实现，不产 Score。**

## 文件

- `audit_context_proposal_v57.py`：只读 stdlib 审计脚本。读冻结 `score.schema.json` / `event.schema.json` / `line-result-1.1.schema.json`、IDL、`PitchCodec`、当前 `ScoreAssembler`/`ScoreAssemblyAuditor`/`FailClosedScoreAssembler` 源码，核对起点并断言提案覆盖全部 18 个必填字段。
- `explicit-context-proposal-v57.json`：脚本的确定性输出，SHA-256 `471f52a372d0f99b3d80481cc83319c4167dae2590e80ed21712f27ea91155b8`（12,524 字节、单行规范 JSON）。内容含源文件哈希、当前代码边界、18 字段来源提案、6 组事件映射、6 条换算/空集合政策、30 条**待实现**测试、`executed_new_tests=0`。
- 本 README：复现和边界说明。

## 已执行的核验

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v57-s5-explicit-context-proposal/audit_context_proposal_v57.py \
  > docs/recognition-v2.1/evidence/route-detector-2026-12-22-v57-s5-explicit-context-proposal/explicit-context-proposal-v57.json
```

脚本退出 0。仓库工作目录运行一次、`/tmp` 工作目录用绝对脚本路径运行一次，两份报告 `cmp` 逐字节相同（SHA-256 如上）。本轮没有改 KMP/CLI/契约/产品，故未重跑 Gradle；不把既有 JVM/CLI 测试当成本轮新执行/新通过，更不宣称 native/Android 测试。

## 结果（全部是静态/只读事实，不是 Score 验收）

- 冻结 Score：19 个属性、**18 必填**、1 可选（`harmonies`）；事件 schema 32 必填。提案字段表恰好逐个覆盖 18 必填，顺序同 schema。
- 当前 KMP：`ScoreAssembler` 1 个方法；core 上下文类型定义 **0**；现有实现仅 `FailClosedScoreAssembler`（恒 `score=null`）；v56 四个 `policyGaps` 原样存在。
- 提案状态：`read_only_proposal_only_not_approved_not_implemented`；30 条计划测试全部 `executed=false/passed=null`，`executed_new_tests=0`。它们是待实现条件，不是已过测试。
- 没有新 Score/MusicXML/AcceptedPage/真实 evidence/页包；未调模型/联网；未修改/修复任何 D（D-046–D-091 原样在册）。

## 边界

脚本不导入或调用 KMP、不实现上下文 DTO、不做真实识别/装配。它只证明「当前边界和提案覆盖」这一小步，不能证明提案已获用户批准，也不证明任意字段换算正确。需要用户决定的 G1-A..D、G2-A..C 见主文档 §7；未批准前不实现真实 Score 字段换算。
