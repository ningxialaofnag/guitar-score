# v50 · S5/Q-02 输入就绪与页级证据边界只读证据

2026-12-22。报告正文：[`../../V21-203-S5-Q02-READINESS.md`](../../V21-203-S5-Q02-READINESS.md)。本轮只读当前 KMP/冻结 `Score`/证据契约/v19/v37/v45 及 v45 p001 快照；**未改 KMP/契约/规则/阈值/producer/模型/产品，未运行模型/联网，未实现 S5、未构造 AcceptedPage/Score/MusicXML/RecognitionEvidence/证据包**。

## 文件

- `audit_s5_q02_readiness_v50.py`：Python 标准库只读审计（当前源码 sha256 `fef36de42d47f279c73ce464cdcaf0567908c93a18129cb6b133b2a997045825`）。解析 Kotlin/提案 data class 字段，校验 v45 快照哈希与 manifest 绑定，检查实现/真证据空缺、单行 bundle、runner 校验边界并输出机器 JSON。
- `s5-q02-readiness-v50.json`：机器可读结果，SHA-256 `17086e7184dfc500e097eaca42582d45fa347052236c0635b8b86dcc6b13c30a`，含全部输入相对路径/字节/哈希与源码行号锚点。
- `inputs/v45-p001/p001-s01..04.json`：v45 真实 p001 四份 `LineResult 1.1` 的逐字节快照（SHA-256 分别 `e946bcfe…c1af`、`57f576b4…f4a2`、`e945d7e9…eed3`、`1948d654…0eba`；完整值在 JSON `inputs` 与 v45 摘要）；**不是新识别输出、不是 Score/Evidence，不代表新成绩**。

## 机器结果摘要

- 冻结 `Score`：19 字段、18 必填（`harmonies` 默认空）；提案 `ScoreAssemblyContext` 7 字段覆盖 7/18 必填；未覆盖 11：常量政策 1（`version`）、被真实乐谱语义阻断 4（`measures/slurs/key_signatures/time_signatures`）、无来源/政策 6（`parts/playback_map/tempo_map/rehearsal_marks/revision_history/unparsed_nodes`）。**`parts` 不在提案上下文，无批准默认**。
- v45 p001 快照：4 行/266 事件/16 uncertainties/5 accidental observations，四份 hash 均匹配 v45 摘要、四系统 crop hash 均匹配 p001 manifest（4/4）；每行仍 1 个 `number=0` 合成小节、barline unknown、attributes null；266/266 duration/type/onset/tie/slur/tuplet/notehead/左右手指法/tech=null；voice unspecified、kind note、rest/grace false、dots0；顶层 G2/fifths0,mode null/4-4 均带占位警告，不是乐谱事实。
- 实现/真证据：生产 `ScoreAssembler` 实现 **0**（仅接口，无 context 参数）；页 finalizer 符号 **0**；evidence 树中 `schema_version=recognition.evidence/1.0` 的 JSON 文档 **0**；v19 的 103 行/4448 事件、17 manifest 页/16 页齐全基线下，可诚实构造 AcceptedPage 仍 **0**（v45 p001 只是同一页的 1.1 更新）。`RecognitionEvidenceBundleBuilder.build` 单 line 重载，`lineFingerprint` 单行；无页级多行 bundle。`S4VerificationOutcome.toRecognitionEvidence` 每行各产一份页形状 evidence。
- **D-088（新登记未修）**：`RecognitionBookRunner.kt:156–161` 只校验 artifact 的 pageIndex/pageId 与 evidence.pageIndex，未校验 evidence 的 pageId/source/preprocess/resultJsonSha256；`PageRecognitionArtifact` 无 lines、init 只查非空/费用/耗时；既有错页测试（`RecognitionEvidenceCacheTest.kt:419–433`）artifact 与 evidence 一起 p999，未覆盖该缺口。见报告 §6 与 `docs/DEFECTS.md`。

## 复现与验证

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v50-s5-q02-readiness/audit_s5_q02_readiness_v50.py
# 异路径确定性：
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v50-s5-q02-readiness/audit_s5_q02_readiness_v50.py --output /tmp/v50-readiness.json
cmp docs/recognition-v2.1/evidence/route-detector-2026-12-22-v50-s5-q02-readiness/s5-q02-readiness-v50.json /tmp/v50-readiness.json
```

本轮运行：默认输出 SHA-256 `17086e7184dfc500e097eaca42582d45fa347052236c0635b8b86dcc6b13c30a`，异输出路径 `cmp` 逐字节相同；`python3 -m py_compile` 通过；`git diff -- core/recognition contracts tools` 为空（未改产品/契约/工具）。stdout 首行含写入路径，不拿 stdout 跨路径比较。无 Score/证据/准确率声明；Q-02/Q-06 待决，D-046–D-088 保持未修（D-088 为新增登记）。
