# v66 S5 上游字段适配审计与只读投影证据

日期：2026-12-22。范围：V21-203 / S5 · V21-501，v65 §5 下一项的 Phase D 第一段。脚本只读仓库源码、已跑完的 JUnit XML 和冻结文件，不联网/不调模型/不跑 Gradle/不改文件。

## 复现

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ANDROID_HOME=/Users/kevin/Library/Android/sdk
./gradlew :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies --console=plain
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v66-s5-upstream-adapter/audit_s5_upstream_v66.py \
  > docs/recognition-v2.1/evidence/route-detector-2026-12-22-v66-s5-upstream-adapter/s5-upstream-v66-audit.json
```

`S5UpstreamProjectionTest` 跑 17 条显式合成 Verified 页包测试；全套实测 recognition **22 套件 / 275 测试 / 0 失败 / 0 error / 0 skipped**，CLI 7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped；iOS arm64/iOS simulator arm64/Android main 编译与依赖检查通过。未跑 native/Android 测试，D-090 既有 JVM-only `.format` 未修。

## 实际结果

- `S5UpstreamProjection.kt`（406 行）是纯 KMP 只读投影：输入已核 `PageBundleVerificationResult.Verified`，输出部分 `mappedMeasures/mappedEvents/partialEventProperties`、原样未决、51 个缺口码、18 项未建立上下文；不构造 `S5ScoreEvidence` 或调用候选合成器。
- 只映射明确存在的事实：页/系统/小节地址与显示号、精确有理数原样、书写音高、dots 0=已证无/正数=有、grace 适用性及非空 type。缺 measure duration、voice↔part 绑定、accidental/和弦/符尾/大多数 Event 属性、成对 tie/slur；自由文本/未知符号/观察不升级为语义字段。未决 uncertainties/pending/violations 原顺序原对象保留并阻断。全部数据为合成显式源码验收，不是实际模型/扫描输出。
- 独立脚本断言：17 个投影测试全通过且无跳过；识别的 22/275、CLI 的 7/26 与实测一致；源码缺口码列表与审阅清单 51 个逐字一致；无 JVM-only import/无 Score 合成；冻结 score/event/Model.kt 与 line-result 1.1 schema、识别 DTO/页模型/finalizer 共 7 文件 SHA-256 与记录一致。报告 `s5-upstream-v66-audit.json` SHA-256 `14e7cd219efdad85e471a8f6b1a8cbb162243e42e953082644a87cc61a2be806`；仓库根与 `/tmp` 两次 stdout 逐字节相同。
- **边界**：只读投影/缺口审计，不产 S5 完整证据、不产 Score、不宣称 S5/真实识别/准确率/速度/K1–K6。旧 FailClosed/CLI/产品未改；D-046–D-092 未修，D-090/D-092 保持。
