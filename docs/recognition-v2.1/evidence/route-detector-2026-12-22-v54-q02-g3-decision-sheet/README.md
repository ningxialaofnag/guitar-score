# v54 · Q-02-G3 决策单的只读汇总

计划出处：[实施计划](../../IMPLEMENTATION-PLAN.md) V21-203 v53 下一项；决策全文：[V21-203-S5-Q02-G3-DECISION-SHEET.md](../../V21-203-S5-Q02-G3-DECISION-SHEET.md)。**状态仍是待用户决定；本目录不表示批准，也没有实现页级功能。**

## 文件与 SHA-256

| 文件 | SHA-256 |
|---|---|
| [q02-g3-decision-sheet-v54.json](q02-g3-decision-sheet-v54.json) | `67874f6c576bf17d04967cae4eb99fab9bbc5b66bdf25aa5a795da574723347d` |
| [assemble_q02g3_decision_v54.py](assemble_q02g3_decision_v54.py) | `6eb294113717ade51da58c2fd3252c09bcccdd43c19ada7f4eb1c2a5f32e982f` |

## 做了什么

脚本只读当前仓库文档/JSON/几份源码/schema，算入报告 `inputs` 的 SHA-256；断言：

- v50–v53 四份报告字节哈希与已发布值一致（`17086e71…`、`5130823a…`、`adb8eeb9…`、`b3fc5b1c…`）；
- v50：18 个 `Score` 必填、提案 context 覆盖 7，未覆盖 11 项名单独列出；v37 决策仍是草案、未批准；v45 后无真实可构造 AcceptedPage/Score/finalizer/evidence（各 0）；
- v51：24 条 AC 只是计划、executed=0；v52：完整 evidence wrapper 未验、6 个 POL 未决；v53：3 个旧单行 KMP 探针的结果、8 ENC +10 BND 只是计划、页编码/包未实现；v49：16 条 Q-06 测试只是计划（v54 不重跑它们）；
- 当前 contracts 仍五份 schema、无 page-result；core main 里 4 个页候选符号仍 0 次；`ScoreAssembler` 仍无 context 参数；现有 `RecognitionEvidenceBundleBuilder.build` 仍收 `line: LineResult`；旧 evidence 编码器仍按 Map 插入顺序写 object；D-088、D-089 在 DEFECTS；本轮不修任何一项。

报告 `decision_state` 将 Q-02-G3/G1/G2/G4/Q-06 全标为 `pending_user_decision`、`approved_by_this_report=false`。`options` 3 项：**建议 `G3-APPROVE-BOUNDED`**（只新增页汇总/页证据包/严格验包与测试）、`G3-DEFER`（保持现态）、`G3-PARTIAL-CODEC-ONLY`（只编码不聚合，不建议）。建议用户回复原文在 `suggested_user_reply_zh`；这仅是建议短语，不是已收到的批准。

## 复现

仅 Python 标准库；无网络、无模型、无 Gradle/KMP 调用、不写产品/契约文件。输出固定写本目录报告，不包含运行时时间/临时路径/主机信息。

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v54-q02-g3-decision-sheet/assemble_q02g3_decision_v54.py
shasum -a 256 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v54-q02-g3-decision-sheet/q02-g3-decision-sheet-v54.json
```

本轮实际分别在工作目录与 `/tmp` 运行一次，报告逐字节一致。报告只汇总既有 v50–v53 读证据/探针；**v54 没有新增动态测试、没有重新构建或运行 KMP、没有改任何输入文件。**

## 批准后的范围与仍待定（详见决策单）

- 若用户明确批准 G3：只解锁 A0 定稿并新增版本化页结果/页包契约、纯 KMP 严格规范编码/decode、页级 finalizer/聚合、页包 builder/独立 verifier、AC/ENC/BND 真实测试和文档；旧单行包、现有冻结契约/Score、runner、S4、产品均不改。
- G1/G2/G4/Q-06 仍分开待定：真实 `Score` 构造、上游语义来源、D-088 处理顺序、S4 误报规则未解决；批准 G3 不解锁也不解决它们，更不表示 S5/K1–K6 完成。
- POL-02–06 细节、AC-17 空页及 wallMs 等的建议列在报告 `if_approved_limited_scope`，需 A0 批准后定稿；均未在本轮生效。最终建议全文和边界以决策单 §4–§6 为准。
