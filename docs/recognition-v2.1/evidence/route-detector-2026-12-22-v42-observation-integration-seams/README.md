# v42 Q-01 `observations` 接入缝隙只读审计：5 个必要接缝，新增 O-05/O-06 待决

2026-12-22。计划出处：`ROUTE-v2.3` §47 的 Q-01 接入前准备；V21-203；按用户本轮「继续做不越界部分」执行。**本文只读当前 KMP 源码**，没有改契约、DTO、解析器、S3/S4/S5、缓存或证据序列化，没有写 `LineResult`、`Score`、`MusicXML` 或证据包，也没有把 Q-01 草案当生效契约。

## 1. 结论：schema 通过只覆盖结构，现有代码还有 5 个接缝

v37 的草案/校验夹具只证明 JSON Schema 可表达 8 类观察项；v38/v39/v40/v41 已证明当前真实证据仍 **0/8 类完整对象**。v42 进一步核对“若未来 Q-01 获批，当前代码哪里会拒绝/遗漏 observations”：**5 个接缝全部存在**。

| 接缝 | 当前事实 | 获批后必须处理 |
|---|---|---|
| S-01 契约与解析 | `RecognitionSchemaVersions.LINE_RESULT` 只有 `1.0`；`LineResult` DTO 无 `observations`；`ROOT_KEYS` 固定 12 个键且先 `exactObject` 再查版本；版本精确等于 1.0 才继续。因此草案 1.1 今天必被拒绝。 | 加显式 1.1 常量、typed DTO、版本分支（先读版本，再按版本严格校验 root keys）、逐 kind 字段/枚举/范围/唯一 id/引用校验；1.0 行为不变，未知版本/额外字段仍拒绝。 |
| S-02 S3 校验 | R-09 只接受 1.0；现有 13 条规则（R-01–R-13）的源码不含任何 observation 逻辑；R-04/R-05/R-08 仍只看 `event.alter/voice/finger`。 | 让 R-09 按版本接受 1.0/1.1；在初检和 S4 改后复验中检查 observation id 唯一、event_ids 存在且符合每 kind 约束。**加字段不会自动激活新的印刷证据规则**，R-04/R-05/R-08 的 observation 语义须另行定义和测试。 |
| S-03 S4 生命周期 | `S4Patch` 只有 `ReplaceEvent/InsertEvent/RemoveEvent/RemoveUnknownSymbol`；`applyPatch` 四处 `line.copy(measures=…)`。`RemoveEvent` 只删事件，若顶层 observations 已加入会保留并悬空引用；没有删除/改指向 observation 的白名单补丁。 | 先定 O-05：拒绝删除被引用事件，或新增显式留审计的 observation 补丁；不支持静默级联删除。另定 O-06：每 kind 的 `event_ids` 可指向 note/rest 的约束及 ReplaceEvent 改语义后的要求。回滚应保留原 observations 和账目。 |
| S-04 缓存与证据指纹 | S4 缓存键包含 `lineResultFingerprint(request.line)`；证据 bundle 也用该指纹。`canonicalLine` 是手写全部字段枚举，不含 hypothetical observations。 | 把每个 observation 字段纳入确定性的 canonicalLine；1.0 旧指纹保持；加“只差 observations 的两行指纹/缓存键必须不同”测试；证据 result hash/指纹也必须绑定 observations，不能让 1.0/1.1 串缓存。 |
| S-05 S5 装配 | `ScoreAssembler` 只有接口，无生产实现；`AssembledDraft` 只有 score/pending/evidence/warnings，无 observation 输出。 | 继续保持 Q-02 独立待决；若未来装配消费/保留 observations，必须定义页级/整本保留口径和全局事件 ID 重命名时同步重写 event_ids。本轮不实现 S5。 |

另：`AgentSystemRecognizer` 仍用 `RecognitionSchemaVersions.LINE_RESULT`（1.0）组装提示词并走同一严格解析器。获批后应明确“哪个正式 producer 产出 observations”；**不应把未标定的模型自报当成观察证据**，也不能只改提示词/解析器就声称字段可填。

## 2. 新待用户决定的两项（不是缺陷，也未实现）

- **O-05 · S4 对被引用事件的修改策略**：`RemoveEvent` 删除被 observation 引用的事件时，三选一：A 最小安全——有引用就拒绝删除/必要修改，等另有规则；B 新增显式 audit 的 observation 删除/改指向补丁（带 before/after、理由、裁图哈希）；C 静默级联删除（不建议，会无记录抹掉可见证据）。需要用户裁定或授权按 A 先保守实现。
- **O-06 · 每 kind 的 `event_ids` 主体约束**：草案仅要求引用存在。需要明确指法/变音号是否只能引用 note 事件、`tuplet_group` 是否可引用休止、S4 `ReplaceEvent` 把被引用 note 改成 rest 或改音高/时值时是否要求 observation 重审/失效。当前没有规则能回答，不能猜。

这两项不改变 v41 的 0/8 结论；Q-01/Q-02 仍未批准，O-01–O-04 仍待明示。

## 3. 验证与边界

脚本读取 9 个当前源码文件并断言上表事实；未修改它们。现有基线回归：`./gradlew :core:recognition:jvmTest --rerun-tasks` **10 套件 / 129 测试 / 0 失败 / 0 错误 / 0 跳过**；这仅说明现有 1.0 代码未动且通过，不代表 1.1 已实现。脚本三份输出报告（仓库、`/tmp/v42-a.json`、`/tmp/v42-b.json`）逐字节相同。

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v42-observation-integration-seams/audit_observation_integration_seams_v42.py
```

脚本 SHA-256 `f62f51fe0f124162687aa4cd7dc1c43c955e54e743b48b0f213dfcdb13df63f9`；报告 SHA-256 `3845600d815fd5132e121d1744fa48bb219f830593dc81b1a697d4219446fe37`。

- **计划出处**：`ROUTE-v2.3` §47 下一步；V21-203；Q-01/O-01–O-04 接入准备。
- **完成项**：5 个跨层接缝与获批后测试清单；发现并留账 O-05/O-06；当前 1.0 基线 129/129。
- **新登记的问题**：无新产品缺陷编号；O-05/O-06 是未批准契约的接入待决点。
- **下一轮计划项**：继续只读准备，不越界改契约/KMP；Q-01/Q-02 批准后再按 S-01–S-05 实施，S5/证据包继续停。

## 4. G0 实跑

提交 `3a24bd4b` 后执行 `JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ROLE=A0 VISUAL_SKIP=1 bash _ci/g0.sh`：KMP jvm/iosArm64 编译、A0 写权边界、依赖方向/platform、core 无平台依赖、契约快照未变、提交格式、改动规模 **6 文件 / 263 行**、无写权目录均通过；视觉按 `VISUAL_SKIP=1` 跳过。**总门禁只卡既有 `T-XXXX` 卡号检查**；D-085 未修。G0 不改变上述只读接缝事实，也未修任何缺陷或产品代码。
