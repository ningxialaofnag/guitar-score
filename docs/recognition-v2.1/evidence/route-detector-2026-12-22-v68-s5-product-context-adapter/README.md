# v68 · S5 产品整谱状态审计与显式上下文化适配器证据

日期：2026-12-22。报告正文：[V21-203-S5-PRODUCT-CONTEXT-v68.md](../../V21-203-S5-PRODUCT-CONTEXT-v68.md)。

## 范围

本轮只消费产品当前内存中的完整冻结 `Score` 作为上下文载体，额外事实必须由宿主显式给；不产页/事件证据、不产候选 Score、不接真实产品、不调模型。所有 9 条测试只复用既有显式合成 Score/上下文夹具。

## 复跑

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
export ANDROID_HOME=${ANDROID_HOME:-$HOME/Library/Android/sdk}
./gradlew :core:recognition:jvmTest :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain \
  :tools:recognition-cli:test checkCoreDependencies --console=plain
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v68-s5-product-context-adapter/audit_s5_product_context_v68.py
```

实际结果：

- `:core:recognition:jvmTest`：24 套件 / 301 测试 / 0 failures / 0 errors / 0 skipped，其中 `S5ProductContextAdapterTest` 9 条全过。
- `:tools:recognition-cli:test`：7 套件 / 26 测试 / 0 failures / 0 errors / 0 skipped（既有）。
- JVM、iOS arm64、iOS simulator arm64、Android main 编译及 `checkCoreDependencies` 通过。
- native/Android 测试未跑：D-090（既有 commonTest JVM-only `.format`）未修。

## 只读审计输出

- [s5-product-context-v68-audit.json](s5-product-context-v68-audit.json) SHA-256 `ec3f6c9feca733d9a30fe6f3ed1ff618ab25457c2de5f6e7f2c45a7c5a5dc56a`。
- 脚本从仓库根和 `/tmp` 运行，stdout 用 `cmp` 确认逐字节一致；报告绑定 11 个源文件哈希。
- 脚本核对：适配器纯 KMP、消费冻结 Score、调用未改动 Phase A、不构造候选、不碰 FailClosed/产品边界；`S5ProductEmptyCollection` 9 个字段与评审清单一致；两个适配器拒绝码存在；JUnit 9/24/301/7/26 全部对账；11 文件 SHA 未变。

## 审计到的产品边界

- `OmrProofreading.kt:78–85`：校对态直接持有页 Score，`withScore` 只替换当前页 Score。
- `UserLibrary.kt:96–106`：识别页缓存用 `rqp-` 临时 id，经 MusicXML 写出再回读；不是整谱。
- `MusicXmlParser.kt:204–215,245`：回读固定造 `ScoreSource(IMPORT,MUSICXML,null,raw_assets=[])`、`revision_history=[]`。
- `ScoreMetadataOverrides.kt:7–16`：曲名/作曲家覆盖只用于显示，不改 Score。
- `MusicXmlExporter.kt:177–183`：只写 id/revision/capo 和非标准 tuning，不保留 OMR provenance/raw assets/history。

因此回读 Score 不能当 OMR 原谱来源证据，已登记 D-093，未修。本轮没有改冻结契约、产品、旧 assembler/finalizer/runner/S4/CLI/模型。
