# v37 契约决策准备：LineResult 1.1 观察项草案 + Q-02 S5 边界提案

2026-12-22。**本轮只写待决方案与校验夹具，不改任何冻结契约、KMP 源码、产品、阈值、桥接、模型或测试。** V21-203 的 40/40 raw 类独立核验已在 v36 收束；v29/v32/v36 结论仍成立：现有 `LineResult 1.0` 无结构字段承载显式临时/还原号、符干方向、独立指法标记框/ID、柱标、volta、三连音组、八度位移线，Q-01/Q-02 未决。按用户“先做完不越界部分、待决点写清”的指令，本轮把“需要用户裁定的内容”做成可直接审阅的 RFC 草案与接口边界提案，而不是强改 schema 或伪造结果。

## 交付物

- [`proposals/RFC-2026-008-line-observations.md`](../../proposals/RFC-2026-008-line-observations.md)：Q-01 的 RFC-2026-008 **草案**（未生效），提出新增 `recognition.line_result/1.1` 的可选扩展根数组 `observations`（1.1 中文档必填、可为空；严格 `oneOf` 判别联合，独立于语义事件），只记录印刷观察证据。
- [`proposals/line-result-1.1.proposal.schema.json`](../../proposals/line-result-1.1.proposal.schema.json)：从冻结 1.0 schema 隔离生成的**非权威草案**，不是 `contracts/` 文件，没有盖章，不供产品消费。
- [`proposals/Q-02-S5-BOUNDARY-PROPOSAL.md`](../../proposals/Q-02-S5-BOUNDARY-PROPOSAL.md)：Q-02 的接口边界提案：显式 `ScoreAssemblyContext`（scoreId/修订/meta/source/tuning/capo/ticksPerQuarter）、纯函数页级 `RecognitionPageFinalizer` 与页级证据 bundle；不改冻结 `Score`、不猜默认值、不造证据。
- `build_and_validate_v37.py`、`contract-proposal-validation-v37.json`：草案 schema 生成/校验脚本与机器结果（本轮唯一可执行物；只写 `docs/.../proposals/` 与本目录报告，绝不写 `contracts/`）。

## 实跑校验（只证明 schema 可行性，不是识别/产品验收）

命令（jsonschema 4.26.0 位于 `/tmp/gs-jsonschema`，非仓库依赖）：

```bash
PYTHONPATH=/tmp/gs-jsonschema python3 \
  docs/recognition-v2.1/evidence/route-detector-2026-12-22-v37-contract-decision-prep/build_and_validate_v37.py
```

实测结果（`contract-proposal-validation-v37.json`）：

- 冻结 `contracts/recognition/schema/line-result.schema.json` SHA-256 仍为 `cb807454e38b5a160bc789df7af4e09c2e6fbdcbf97ca0fd35ab86cbe17b1101`，与 v32 记录一致，**未改**。
- 用冻结 1.0 schema 实跑库内 v12 35 + v13 63 + v14 4 = **102 份**既有 1.0 LineResult（按字节去重 98 份）：**102/102 通过**。
- 这些未改的 1.0 文档用草案 1.1 schema 校验 **0/102 通过**（版本不同，预期；不能把 1.1 草案当 1.0 的替换）。
- 草案通过 Draft 2020-12 meta-schema；内存中的夹具给一份 1.0 样本加 `observations` 八种 kind 并改版本为 1.1 后**通过**。该夹具只供 schema 单元测试，不写成 LineResult 文件，不是识别结果或证据。
- 十项变异中 1 项正例通过、9 项负例全部按预期拒绝：旧版本+observations、缺 observations、accidental 缺 event_ids、stem 非法方向、左右手 value 互换、柱标弦号越界、观察项额外字段、tuplet_group 空 event_ids。JSON Schema 不校验 `event_ids` 是否存在；自定义引用检查对悬空 id 的负例实测能抓到（报告单独记 true）。
- 生成草案 SHA-256 `b3a65065e0a91f9839c05474f4f769373a50a532ac67575129a7f4f4f8fe1720`；报告 SHA-256 `e52ebcc782e9b1f79529fc76512853f83ecd77a214c74ff413849c7a65c0263d`；脚本 SHA-256 `419e07c4b0dbd304da03e2a7e579a1076af63b4354e92f6d286b9f35c6b31a0d`（同一工作区重复运行报告字节同）。

## G0 实跑

在提交 `5dcb2cf` 后跑 `JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ROLE=A0 VISUAL_SKIP=1 bash _ci/g0.sh`：KMP 目标编译、写权边界、依赖方向、core 无平台依赖、契约快照未变、提交格式六项通过；视觉按 `VISUAL_SKIP=1` 跳过。总门禁未过：提交信息未带 `T-XXXX`（本方案沿用既有 V21 文档提交格式，未伪造卡号），以及改动规模报 9 文件/1670 行——后者把本应豁免的 1104 行 `.schema.json` 数据也计入，已登记 D-085（未修）。这两项不改变上述 schema 校验事实。

## 边界与未做

- 没改 `contracts/`、`.snapshot`、KMP DTO/解析器/S3/S4/S5、任何 `LineResult`/Score/RecognitionEvidence、阈值、检测器、桥接、模型、产品开关；未向外部发总结。
- 草案 1.1 的 schema 仅是方案验证：**没有用户/A0 批准**，也未由消费方签；`observations` 的字段命名/是否取该方案仍待 Q-01，不能直接进实现或产品。
- schema 草案不声称解决精度/泛化/阈值：v20–v35 的 D-054–D-084 全部仍是只登记未修，40 类候选的覆盖率不等于正确率；草案 1.1 也不让未证实的 raw 值变成真值，未来填充必须带 `confidence` 与不确定性、不推造 tick/voice/语义。
- Q-02 提案不改 `Score` 或现有接口；`AcceptedPage` 无证据可构造、`ScoreAssembler` 无实现、`RecognitionEvidenceBundleBuilder` 只有单行版本等 D-053 缺口保持未修。未生成 Score/MusicXML/AcceptedPage/RecognitionEvidence 包。
- v37 本体无识别缺陷；G0 校验运行时发现并登记 **D-085**（`_ci/g0.sh` DATA_GLOB 过度转义把数据文件计入代码行数；本轮不修）。D-046–D-084 保持未修。

## 下一步（取决于用户 Q-01/Q-02）

- **Q-01**：是否批准 RFC-2026-008 的 `LineResult 1.1` typed `observations` 方向（见草案 §6）？批准后 A0 才走契约版本/解析器/消费方签名和双版本测试；不批准则 V21-203 合法输出只能维持 v36 结论（不能填全 1.0 缺失语义）。
- **Q-02**：是否批准 Q-02A 的显式 `ScoreAssemblyContext` + 页级 finalizer + 页级证据 bundle（不改 Score、不猜默认值、先写独立证据工作区）？与 Q-01 可分别决定。
- 在回复前，不再新增权限/不越界改契约或造 Score/证据。此前已完成的可做部分见本目录与 v21–v36。
