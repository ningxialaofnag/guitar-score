# v43 Q-01 observation 测试夹具矩阵：15 个合成用例，结构通过不等于引用/生命周期通过

2026-12-22。计划出处：`ROUTE-v2.3` §48 下一步（Q-01 未批前的只读接入/测试方案）；V21-203。只消费 v37 草案 schema、冻结 1.0 schema 与一份既有 v13 1.0 夹具文档；**所有 observations 都是合成 schema 夹具，不是识别结果或真值**。未改契约、提案、KMP、产品、阈值或模型，未写入任何正式 `LineResult`/Score/证据。

## 1. 结果：15 例，6 例过 schema（3 接受 + 3 引用不变量拒绝），9 例被 schema 拒绝

脚本以 `p000-s01.json` 为底座改成 1.1 并只操作 `observations`；没有从图像产生任何观察项。每例同时跑 Draft 2020-12 草案校验和自定义引用检查（唯一 observation id、event_ids 必须存在）。

| 类别 | 数量 | 用例 |
|---|---:|---|
| 草案 schema + 引用均接受 | 3 | `valid_empty_observations`、`valid_all_eight_kinds_fixture`、`valid_barre_empty_event_ids` |
| 草案 schema 通过但引用检查拒绝 | 3 | `semantic_duplicate_observation_id`、`semantic_dangling_event_id`、`semantic_s4_remove_referenced_event` |
| 草案 schema 拒绝 | 9 | 缺 `event_ids`/`observations`/未知根字段、stem direction=both、额外 observation 字段、1.0 带 observations、observation 内重复 event id、tuplet 空 event_ids、observations=null |

新增对 v42 接缝的直接提示：**schema 不检查重复 observation id 或悬空 event_ids**。`semantic_s4_remove_referenced_event` 模拟从有效 1.1 文档删掉一个被 8 个 observation 引用的事件：草案 schema 仍通过，引用检查指出 8 条悬挂引用。这正是 O-05/O-06 必须由正式实现/S3 复验解决的部分，不能靠 JSON Schema 单独闭环。

## 2. 边界与不声明

- 三个“接受”用例只说明草案的结构与引用域自洽；例如 `valid_all_eight_kinds_fixture` 的 8 个对象是人工样例，不证明任何真实图像能观察到它们。v38–v41 的 **0/8 真实可填**不变。
- `barre` 空 `event_ids` 是草案允许的可空形态，不代表该柱标对任何事件无影响（O-02 未定）。
- `semantic_s4_remove_referenced_event` 只记录未来 S4 必须拒绝/回滚或经授权补丁处理，不替用户选择 O-05，也不实现 `RemoveEvent` 行为。
- 没有新增 D；Q-01/Q-02、O-01–O-06 仍待裁定；未改任何产品源码/测试或契约快照。

## 3. 复现

依赖 v37 验证所用的 `jsonschema` 4.26.0（本机通过 `PYTHONPATH=/tmp/gs-jsonschema` 加载）：

```bash
PYTHONPATH=/tmp/gs-jsonschema python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v43-observation-fixture-matrix/build_observation_fixture_matrix_v43.py
```

仓库、`/tmp/v43-a.json`、`/tmp/v43-b.json` 三份报告逐字节相同；脚本 SHA-256 `ebe6efe329700101eb458f94c8fa6629be3efa921841d996bfbb03d9f1b6645d`，报告 SHA-256 `4395772dbb0a6ba0d626dc66d1f4715b0a6fd98402efa02f1e2d837c8fc1f631`。冻结 1.0 schema、v37 草案 schema、v13 底座夹具哈希均写入报告，运行断言未变。

- **计划出处**：`ROUTE-v2.3` §48 下一步；V21-203；Q-01/O-05/O-06。
- **完成项**：15 例结构/引用夹具矩阵，明确 schema 与引用生命周期的差别。
- **新登记的问题**：无新 D；O-05/O-06 未决。
- **下一轮计划项**：继续只读准备；不实现 1.1、不改 KMP/契约，待 Q-01/Q-02 明确后实施 5 个接缝。

## 4. G0 实跑

提交 `ee69fd44` 后执行 `JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ROLE=A0 VISUAL_SKIP=1 bash _ci/g0.sh`：KMP jvm/iosArm64 编译、A0 写权边界、依赖方向/platform、core 无平台依赖、契约快照未变、提交格式、改动规模 **6 文件 / 296 行**、无写权目录均通过；视觉按 `VISUAL_SKIP=1` 跳过。**总门禁只卡既有 `T-XXXX` 卡号检查**；D-085 未修。G0 不改变上述夹具事实，也未改产品源码或契约。
