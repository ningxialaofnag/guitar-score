# v65 S5 Phase C 候选 Score 装配与验收证据

日期：2026-12-22。范围：V21-203 / S5 · V21-501，v64 §5 下一项。脚本只读本仓库的冻结 schema、已跑完的 JUnit XML 和测试写出的两个候选 JSON；不联网、不调模型、不改产品/契约。

## 复现

```bash
# 先跑本轮的识别核心 + CLI + 三端 main 编译（JDK 21；本机 Android SDK）
./gradlew :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies --console=plain
# 校验器只在 /tmp 临时安装，不进仓库（contracts/README.md 同口径）
PYTHONPATH=/tmp/gs-jsonschema python3 \
  docs/recognition-v2.1/evidence/route-detector-2026-12-22-v65-s5-candidate-assembly/audit_s5_candidate_v65.py
```

`S5SchemaValidationTest`（JVM 验收）调用的是参考 Python `jsonschema` 4.26.0 的 `Draft202012Validator`，加载仓库当前字节的 `contracts/schema/score.schema.json` + `event.schema.json`（按 `$id` 注册），并在 `core/recognition/build/s5-v65-schema-probe/` 留下实际候选 JSON。报告为 `s5-candidate-v65-audit.json`，SHA-256 `02d3fa688d5f554d0711801af576a200198281e733d314ad2819774d4dd3e9b8`；从仓库根和 `/tmp` 各运行一次 stdout 逐字节相同。

## 实际结果

- **S5CTX-01..30：30/30 已执行且通过。** 29 条在 `commonTest` 的 `S5EndToEndAcceptanceTest`，第 30 条在 `jvmTest` 的 `S5SchemaValidationTest`；`S5CTX-30` 真跑了冻结 schema 两个候选（最小全必填形、事件全可选字段形），0 errors。另补 **I-05、I-14 2/2**；字段门槛 10 条 + 冒烟 1 条。测试共 21 套件 / **258 tests** / 0 failures / 0 errors / 0 skipped；CLI **7 套件 / 26 tests** / 0 failures。30 条全部走 `S5CandidateScoreAssembler` 再走**未改动的** `ScoreSemantics.validate`；不是把组件单测改名为端到端。
- **冻结文件逐字节未改**（脚本断言）：`score.schema.json f5c7e153…c26dc`、`event.schema.json 667b41a6…985d`、`contracts/idl/Model.kt 790d7b0d…b67f`。序列化候选完整保留冻结字段，无新增字段。
- **新登记 D-092（未修，只登记）**：冻结 `score.schema.json` 的 `harmony_mark.root_step`（:740）与 `bass_step`（:760）引用 `#/$defs/pitch_step`，但 `$defs` 无该定义。参考校验器对“最小合法候选 + 一个合法 `HarmonyMark`”的实例 witness 抛 `_WrappedReferencingError` / cause `PointerToNowhere: '/$defs/pitch_step' does not exist`（脚本再次实际复现）。所以**带和弦的候选暂不能宣称通过冻结 schema**；本轮不修契约，带和弦证据仍通过 S5 内部范围门槛与共享 `validate`，字段无损输出。去除 harmonies 的富事件候选通过 schema。
- **边界**：全部是合成显式证据验收，不是实际 OMR/模型输出、准确率、速度或 K1–K6。`FailClosedScoreAssembler`/产品 CLI 路径未改，仍恒 `score=null`；未做真实上游 S1–S4 → S5 搬运、未修 D-046–D-092、未跑 native 测试（D-090 既有）。
