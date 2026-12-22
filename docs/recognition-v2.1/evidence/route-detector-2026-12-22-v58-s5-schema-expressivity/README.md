# v58 · S5/V21-501 冻结 Schema 可表达性审计（只读探针）

日期：2026-12-22。计划出处：v57 提案 §8 下一项；主文档 [`V21-203-S5-SCHEMA-EXPRESSIVITY.md`](../../V21-203-S5-SCHEMA-EXPRESSIVITY.md)。**本轮只跑 schema 探针，不是 S5 实现/验收，不产真实 Score。**

## 文件

- `audit_schema_expressivity_v58.py`：只读探针。加载冻结 `contracts/schema/score.schema.json` 与 `event.schema.json`（按 `$id` 注册），对脚本内最小合成对象做内存变异并用 `jsonschema 4.26.0` Draft 2020-12 校验；不调用 ScoreAssembler/真实 KMP，不改仓库源/契约。
- `schema-expressivity-v58.json`：确定性报告，单行规范 JSON，SHA-256 `537c38bb64c5a8c1090a2f1502e8960c9cceb4c75b58fcba9e43a2bec6d06b91`。
- 本 README：复现、检查与边界。

## 复现与已执行核验

测试专用依赖在 `/tmp/gs-jsonschema`（不进产品构建）：

```bash
PYTHONPATH=/tmp/gs-jsonschema python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v58-s5-schema-expressivity/audit_schema_expressivity_v58.py
```

已执行：退出 0、stderr 空、两次（仓库与 `/tmp` 工作目录）输出逐字节相同（SHA-256 如上）。脚本断言报告引用 v57 的 30 条 ID 一条不少、无重复探针 ID、每个探针实际 schema-valid 与预期一致、`schema_guard` 全拒且 `schema_blind_spot` 全被接受。**本轮没有运行任何 S5/KMP/CLI 测试或 Gradle。**

## 结果摘要

- 30 条 v57 测试意图全部对账：`MIXED_SCHEMA_AND_SEMANTIC=16`、`SEMANTIC_REQUIRED=9`、`SEMANTIC_OR_RUNTIME_REQUIRED=1`、`NON_SCHEMA_CONTEXT_OR_RUNTIME=2`、`POSITIVE_SHAPE_ONLY=2`。
- **85 个 schema 探针**：41 个 `schema_guard` 实际被冻结 schema 拒绝；32 个 `schema_blind_spot` 被 schema 接受但按 v57 提案将来必须再由 S5/宿主/上下文拒绝或限定；12 个 `valid_shape`（包括待批的有效形状，不等于验收）。
- **端到端 S5 测试被 schema 单独满足 = 0/30；执行 S5 测试 = 0；新执行 KMP/CLI 测试 = 0。** `end_to_end_s5_tests_fully_satisfied_by_frozen_schema_alone=0` 是报告明确结论；不得把探针数写成 S5 测试通过数。
- **格式检查边界**：validator 传入了 `FormatChecker`，但本机缺可选 `rfc3339` 校验器，`date-time` 格式在本轮仅是注解，`P16-history-bad-timestamp` 的 `"not-a-date"` 被接受；报告 `validator.date_time_checker_available=false`。这要求将来 S5 自行严格校验宿主时间戳，不构成产品缺陷登记。
- 探针内合成对象仅存在脚本/内存，从未被当作可接受 Score 输出、落盘为结果或交给产品；报告不包含完整合成 Score。

## 边界

未改 KMP/CLI/契约/规则/producer/模型/产品；未联网/调模型；未重跑 Gradle。D-046–D-091 原样在册，无新产品缺陷；G1/G2 仍待用户批准。主文档 §3–4 写了下轮只读核对已有 semantic 校验器覆盖与 S5 专属语义边界。
