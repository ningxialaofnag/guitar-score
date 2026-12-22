# v46 · accidental observation 的 S3 可证语义设计审计（只读）

日期：2026-12-22。计划出处：`V21-203` / v45「下一轮」；目标是评估并设计 S3 对首个真实 observation（`accidental`）能检查什么，**不改规则、契约、阈值、模型、桥接或产品**。

## 文件

- `audit_accidental_semantics_v46.py`：仅用 Python 标准库的只读审计脚本。
- `accidental-semantic-audit.json`：机器可读结果（SHA-256 `f5a025ded3c40bd65402d7464c1c17fdf211b99990403e8d6510a9276a501317`，两次运行及不同输出路径逐字节相同）。
- 设计结论与规则草案见 [`../../V21-203-ACCIDENTAL-S3-DESIGN.md`](../../V21-203-ACCIDENTAL-S3-DESIGN.md)。

## 审计做了什么

1. 读 v45 的 4 份真实 `p001` 结果（`/tmp/r12-local-p001-all/p001-s*.json`），逐个核对与 v45 `real-run-summary.json` 的 `result_sha256` 一致。
2. 调用仓库现有 v17 的证据专用 `S3AccessAuditHarness.java`（不修改，仍用已构建的 `recognition-cli/lib`），让**当前** `LineResultParser` 和 `RecognitionRuleValidator` 以 v17 的 `self0final` 上下文实际解析并校验 4 份 1.1 结果。
3. 对 5 个真实 observation 调用设计级谓词：仅当 `event_ids` 恰有 1 个引用、目标为有效 note 且 glyph 属于五枚举时，比较 glyph 的绝对 alter 值与目标 note 的 `alter`。
4. 另列 16 个**纯合成规则示意**；它们不是 KMP 实现、不是产品测试，也不是新的真实样本。

## 复现

先按 [`../../V21-203-ACCIDENTAL-OBSERVATIONS.md`](../../V21-203-ACCIDENTAL-OBSERVATIONS.md) 的 p001 命令生成 `/tmp/r12-local-p001-all`（本机已有），再：

```bash
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home \
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v46-accidental-observation-semantic-design/audit_accidental_semantics_v46.py
```

## 结果摘要

- 4/4 结果文件与 v45 摘要哈希一致，4/4 经当前 KMP 严格解析与规则校验返回；同进程两次 harness stdout 逐字节相同。
- 当前 validator 在这 4 份合成小节行上实际返回 **14 条 R-04**（3 + 7 + 4 + 0），全部是整系统合成桶的作用域假象，不是 14 个真实谱错误；本轮不修也不抑制。
- 5/5 真实 observation 均为单个 note 引用、glyph=`sharp`、目标 `alter=1`；设计级单目标谓词为 **5/5 consistent**。这只证明字段内部一致，不证明 5 个字形被真值核验，更不是准确率。
- 4 份真实行均只有 1 个 `number=0` 合成小节、`measure.attributes=null`、顶层 `key.fifths=0` 占位，故不能用调号/作用域推断未观察音的 alter，也不据此清掉旧 R-04。
- 方案不新增 `R-14`：冻结 `violation.schema.json` 的 code 只允许 R-01…R-13；Q-01 已明确后续在 R-04 中读取 observation。多引用 accidental 的语义暂记 O-07，不猜；真实 5 条均为单引用，适用本轮设计。

