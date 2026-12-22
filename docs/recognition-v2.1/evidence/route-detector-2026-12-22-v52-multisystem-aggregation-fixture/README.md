# v52 · S5/Q-02 两系统聚合合成夹具与手算期望（只读设计）

2026-12-22。主报告见 [`../../V21-203-S5-Q02-AGGREGATION-FIXTURE.md`](../../V21-203-S5-Q02-AGGREGATION-FIXTURE.md)。本目录只有**合成测试设计和只读验证**：不实现页 finalizer、不改 KMP/契约/产品、不调模型/联网、不写真实 `LineResult`/`RecognitionEvidence`/`AcceptedPage`/`Score`/证据包。

## 文件

- `build_multisystem_fixture_v52.py` → `multisystem-aggregation-fixture-v52.json`：合成 manifest、两条 `LineResult 1.1`、两条 S4 outcome 的逻辑字段投影、两档 cost 场景及手算聚合叶子期望。fixture SHA-256 `337c6e2ae7caa8b8455d6e3d10cf3ed4f0c04aaad0c5e4300be99d55468c26c0`，生成脚本 SHA-256 `e97ce607997854a54872fc77dd83bf9249a0f37928bcb2096205835e92779e44`。
- `ParseFixtureLines.java`：只读调用已安装 KMP `LineResultParser.INSTANCE.parse(json, 1_000_000)` 解析两条合成行；SHA-256 `26d11ba23f34139820a354a89f12f251bfa81f53d8b67bdf23471886b05c6c76`。
- `audit_multisystem_fixture_v52.py` → `aggregation-fixture-audit-v52.json`：独立核对固定字段与手算期望；audit SHA-256 `adb8eeb9d3a5a1607c1fd3e60dd1735ffe1aa69fb53604817a4412850fee3ed0`。

## 实际测过什么（已运行）

1. **结构有效**：`PageManifest` 过冻结 `page-manifest.schema.json`；两条合成 `LineResult 1.1` 过冻结 `line-result-1.1.schema.json`，并被真实 KMP 解析器两次严格读入；合成违规对象过 `violation.schema.json`，期望的 calls/corrections/pending/totals 片段过证据 schema 对应 `$defs`。使用 `jsonschema 4.26.0` Draft 2020-12，仅测试依赖（`/tmp/gs-jsonschema`）。
2. **KMP 解析保持行内语义**：`p000-s01` 读入 1 个事件 `s01-n1`、uncertainty `s01-u1`、observation `s01-obs-1`（`accidental`）；`p000-s02` 读入 1 个事件 `s02-n1`、uncertainty `s02-u1`、0 条 observations；两行均 `recognition.line_result/1.1`，crop SHA 与 manifest 两系统对应。这里只证明**合成输入可被解析器保留**，不是页编码/页 finalizer 往返测试，也不是识别真实乐谱。
3. **手算期望与独立计算一致**：
   - 顺序聚合 calls=`attempt-s01-review`、`attempt-s01-final`、`attempt-s02-review`、`attempt-s02-final`（共 4）；
   - violations=`s01-violation-1`、`s02-violation-1`（共 2）；corrections=`s02-corr-1`（1 条）；pending=`s01-pending-1`、`s02-pending-1`（2 条，第二条 `detail=null` 保留）；
   - `all_known`：calls=4、token_in=100、token_out=50、cost_usd=**0.06**（c1 明确 0.0 是已知零费用，不把总费用变 null；c3=0.01；0.0+0.02+0.01+0.03）；
   - `one_unknown`：仅 c3 成本改 `null` → calls/token 计数仍 4/100/50，但 cost_usd=**null**，绝不用 0 或已知部分和；c1 的零费用仍保留。
   - `wall_ms=1250` 是 `page_inputs` 显式给的值，故意不等于 calls latency 之和 1000；`stage_timings=[]` 也仅是本夹具显式 stub。
   - 两场景各期望完整 calls/violations/corrections/pending 数组与输入投影逐字段一致；审计脚本用独立拼接/Decimal 求和复算核对。两次运行 stderr 均为空、审计 JSON 逐字节一致，夹具生成两次哈希一致。

## 明确没有做 / 不能当验收通过

- **没运行页 finalizer/页 bundle**：当前 KMP 没有对应实现；`expected_aggregate_leaves` 不是完整 `RecognitionEvidence`，也不是 `AcceptedPage`/`Score`。`resultJsonSha256`、规范多行 result 字节/JSON 形状、页 bundle 指纹故意留空（`NOT SET`），因为 Q-02-G3 未批、A0 未定规范编码；没有伪造哈希凑完整对象。
- 合成页 manifest 的 `crop_ref` 不指向真实文件，哈希只标记夹具标签，不是来自图片。两行/outcomes 全是合成，不是 v45 真实结果、不证明模型观察/识别率/K1–K6。
- 6 个待定口径写进 fixture `open_policy_questions`：POL-01 规范多行页结果 JSON/哈希；POL-02 `stage_timings` 来源/顺序；POL-03 `wall_ms` 字段与测量口径确认；POL-04 零调用页 cost（夹具总有 4 calls，不替它定）；POL-05 跨系统重复 id 策略（夹具 id 唯一、不静默去重）；POL-06 Q-06 未决，保留给定未解项/不把 pending 重解释为 resolved。均为**待 Q-02-G3/A0 或用户**，不是新缺陷 D。
- D-088 未修、KMP/契约/产品无改动；D-046–D-088 保持；不宣称 S5、准确率或产品可用。

## 复现

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
PYTHONPATH=/tmp/gs-jsonschema python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v52-multisystem-aggregation-fixture/audit_multisystem_fixture_v52.py
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v52-multisystem-aggregation-fixture/build_multisystem_fixture_v52.py
```

`jsonschema` 为测试专用外部校验依赖，不进入产品构建；没有该依赖时脚本会明确报缺依赖。安装 JAR 默认取 `tools/recognition-cli/build/install/recognition-cli/lib`；脚本第一个位置参数可指定其它 lib 目录，以便核对同版字节。
