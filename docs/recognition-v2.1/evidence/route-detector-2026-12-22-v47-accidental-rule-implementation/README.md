# v47 · S3 accidental observation 一致性子例实现证据

日期：2026-12-22。依据：[v46 设计](../../V21-203-ACCIDENTAL-S3-DESIGN.md) 与 [v47 实现记录](../../V21-203-ACCIDENTAL-S3-IMPLEMENTATION.md)。只读审计真实 v45 输出；不改原文件、不产生新识别结果。

## 文件

- `audit_s3_accidental_rule_v47.py`：只用 Python 标准库；重建后的 CLI jar 调当前 KMP parser/validator。
- `s3-accidental-rule-audit.json`：机器可读结果，SHA-256 `dcdb80fc8451cd07fc47f46e694bfd20eb3a58b18ab2740b69de6b3440fc4cca`，两次/异路径逐字节相同。

## 复现

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
./gradlew :tools:recognition-cli:installDist
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v47-accidental-rule-implementation/audit_s3_accidental_rule_v47.py
```

依赖 v45 的 `/tmp/r12-local-p001-all/p001-s*.json`（按 [`../../V21-203-ACCIDENTAL-OBSERVATIONS.md`](../../V21-203-ACCIDENTAL-OBSERVATIONS.md) 命令可重生成）。

## 结果

- 未修改的真实 4 份：KMP 严格解析/校验 4/4；**14 条 R-04 全是旧作用域假象**，新 observation 一致性 R-04 = **0**；按系统 3 / 7 / 4 / 0。
- 5 条真实 observation：单引用、sharp、目标 alter=1，均一致。
- 仅临时副本反事实：逐条将目标 alter 1→0，**5/5 各精确新增 1 条**新 R-04（匹配对应 observation id 与 target event）；原文件哈希前后一致，临时副本删除。

该结果只证明规则在真实严格输入上的接线与反例敏感性；不是新盲测、准确率或产品 K1–K6 验收。

