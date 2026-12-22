# v59 · S5 schema 盲点 × 既有 core/semantic 校验器只读映射证据

2026-12-22。详细结论见 [`../../V21-203-S5-BLINDSPOT-VALIDATOR-MAPPING.md`](../../V21-203-S5-BLINDSPOT-VALIDATOR-MAPPING.md)。本轮**只读调用已存在的 KMP `ScoreSemantics.validate()` / `validateTabPitch()`**；未改任何源码/契约/规则/模型/产品，未联网、未跑 Gradle、未实现或调用 ScoreAssembler，未产出可接受 Score。

## 文件

- `ScoreValidatorBlindSpotHarness.java`：证据专用 harness（仅内存）。读取脚本临时生成的探针 JSON，构造冻结契约 DTO 后调用**未改动**的 `ScoreSemantics.INSTANCE.validate(score)` 与 `validateTabPitch(score)`，输出每个探针的 Issue code/severity/measure/note/message。不含模型、网络、写盘、编码器或装配器。
- `audit_blind_spots_v59.py`：Python 审计脚本（标准库；运行时另需仅测试用的 `/tmp/gs-jsonschema` 供导入 v58 脚本）。核对 v58 报告 SHA，复用 v58 `PROBES` 原样定义，在临时目录中物化 32 个 `schema_blind_spot` + P01 基线（共 33 个合成探针），`javac` 编译 harness 后用 `core/semantic/build/libs/semantic-jvm-0.1.0-SNAPSHOT.jar` + CLI lib 依赖跑 **2 次**并核对逐字节一致；对每个探针断言观测 Issue code 列表等于事先预期；写单行规范 JSON 报告到 stdout。临时目录用后删除，探针 JSON 不落盘保留。
- `blindspot-validator-map-v59.json`：机器可读报告（33 行 probe_rows、25 个有盲点的 test 汇总、摘要、绑定哈希）。SHA-256 `8aa3dfe156fdac5a7a3e08b9e8d2fbe4b166ec9a025355bff334ffd85cd5a973`。

## 结果摘要

- 33 个探针全部 `validate_status=returned`，无异常抛出；P01 基线 **0 条**；32 个盲点中 **7 个被既有 `ScoreSemantics.validate` 报出（全是 ERROR）**、**25 个一条也不报**；`validateTabPitch` 33/33 **0 条**（探针无 string_id/fret，不适用）。`ScoreValidator` 不崩溃也不报重复 ID。
- 7 个可复用的装配后通用不变量：
  - `P19-repeat-target-99` → `REPEAT_OUT_OF_BOUNDS`（反复终点越界）
  - `P20-slur-dangling-from` → `SLUR_NOTE_NOT_FOUND`（连音线端点不存在）
  - `P20-slur-id-unresolved` → `SLUR_NOT_DECLARED`（事件引用了未声明的连音线）
  - `P20-hammer-target-has-right-finger` → `SLUR_PITCH_SAME` + `SLUR_TARGET_RIGHT_FINGER_NOT_NULL`（探针起止同一事件；右手约束为真检测）
  - `P21-time-on-missing-measure` → `TIME_SIGNATURE_OUT_OF_RANGE`（拍号挂不存在小节）
  - `P26-measure-index-gap` → `MEASURE_INDEX_NOT_CONTIGUOUS`（小节下标不连续）
  - `P27-display-sharp-with-natural-alter` → `ACCIDENTAL_ALTER_MISMATCH`（显示升号与 alter=0 不一致）
- 25 个无任何报出，必须由 S5/宿主新增专属门槛（版本常量、输入来源、定弦/声部/音名/MIDI/时值换算、小节时序、历史时钟、占位零值、unknown 保留、默认拍号、tempo 引用、空集合来源、无损账本、全局唯一 note_id、pending 状态、articulations 完整性等；逐项见报告 `probe_rows[].s5_or_host_requirement`）。
- 易误判的两个「例外」实为不报：`P21-default-looking-44` 因既有校验把 0 号短小节当弱起（`isPickup`）而不报时长不符；`P22-tempo-on-missing-measure` 因 `ScoreValidator` 根本不读 `tempo_map` 而不报。
- **7 个 REUSE 只是「装配完成后的第二道通用不变量」**，不能替代 S5 产 Score 前的上下文/来源/观察应用/未决门槛：例如 `P27` 只查最终状态不一致，查不出显示号是否由 accidental 观察自动写入；`P26` 只查 Score 内小节下标，不管页/系统来源顺序与覆盖。因此任何 v57 S5 测试都不能由既有校验器单独满足：**0/30**；本轮执行 S5 测试 **0**，新 KMP/CLI 测试 **0**，未跑 Gradle。

## 与其它既有工具的范围核对（只读）

- `contracts/validate_schemas.py`：只检查 schema 文件自身（草案、`$ref`、`additionalProperties`、结构哨兵），不校验 Score 实例。
- `core/recognition/validate/RecognitionRuleValidator.validateLine(LineResult)`：识别行 `LineResult` 层的 R-01…R-13（含 v47 的 accidental 观察点对点 R-04），输入不是 `Score`，不适用于本 32 个 Score 探针。
- `tools/score-lint check`：只接 MusicXML（`Pipeline.load` 强制 `.musicxml/.xml` 再导入成 Score），然后调同一个 `ScoreSemantics.validate`；不能直接吃冻结 Score JSON，不构成第二套不变量。
- `ScoreSemantics.resolveAccidentals`：其 issues 是 `validate` 输出的过滤子集，没有新增判据。
- `PlaybackExpander`：是展开器不是校验器，本轮未调用。

## 边界

探针全部是 v58 定义的内存合成见证，只存在于本次进程与临时目录；报告中的 message 是既有校验器对合成探针的输出，不是真实谱错误。`semantic-jvm` jar 不在已安装 CLI 的 `lib/` 中，harness 把 `core/semantic/build/libs/semantic-jvm-0.1.0-SNAPSHOT.jar`（源码最后修改 2026-12-19，jar 构建 2026-12-21，见报告绑定哈希）放首位；未重建。未改 KMP/CLI/契约/规则/producer/模型/产品，未造 AcceptedPage/证据包/Score，未修 D-046–D-091，Q-02/Q-06 仍待用户裁定。

## 复现

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
PYTHONPATH=/tmp/gs-jsonschema python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v59-s5-blindspot-validator-map/audit_blind_spots_v59.py
```

两次（仓库根与 `/tmp` 工作目录）stdout 逐字节一致；输出即报告 JSON。
