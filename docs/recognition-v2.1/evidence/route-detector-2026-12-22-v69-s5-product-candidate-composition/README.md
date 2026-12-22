# v69 · S5 产品上下文与上游候选组合门禁：独立只读证据

日期：2026-12-22。对应报告：[V21-203-S5-PRODUCT-CANDIDATE-v69.md](../../V21-203-S5-PRODUCT-CANDIDATE-v69.md)。

## 内容

- `audit_s5_product_candidate_v69.py`：只读 stdlib 审计脚本，SHA-256 `e6c0767def70356187fcc6bd88fc20ac9dc6b5c8c6647fc86e094c8f94daf8d4`。
- `s5-product-candidate-v69-audit.json`：脚本输出，SHA-256 `c228805721533e8fd12f1779cd27ba74b8e5fc441bce1bdd2aa857d20c3757d5`。

## 怎么跑

先运行：

```sh
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
export ANDROID_HOME=/Users/kevin/Library/Android/sdk
./gradlew :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileKotlinIosSimulatorArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies \
  --rerun-tasks --console=plain
```

再运行：

```sh
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v69-s5-product-candidate-composition/audit_s5_product_candidate_v69.py
```

## 本轮核对结果

- 新套件 `S5ProductCandidateCompositionTest`：**10 tests / 0 failures / 0 errors / 0 skipped**。
- `:core:recognition:jvmTest` 总数 **25 suites / 311 tests / 0 failures / 0 errors / 0 skipped**；CLI **7 suites / 26 tests**。
- JVM、iOS arm64、iOS simulator arm64、Android main 编译与 `checkCoreDependencies` 通过；**未跑 native/Android 测试**（既有 D-090），不把编译通过说成三端测试通过。
- 源码断言：新组合文件纯 KMP、消费冻结 `Score`、调用 v68 适配器和 v67 候选桥、适配器守卫在实际上游调用之前、`score` 仅 `admitted` 时暴露、没有产品或 CLI 调用方。
- 哈希断言：2 个新文件与 22 个既有 S5/冻结/产品文件共 24 个 SHA-256 与记录一致；旧 `FailClosedScoreAssembler` 源文件未改。
- 产品只读锚点：5 个产品源文件中与报告“宿主持有值/时点”相关的锚点仍存在（只检查存在，不执行或修改产品）。
- 同一脚本从仓库根与 `/tmp` 运行，stdout 逐字节相同（`cmp` 无差异）。

## 边界

全部是显式合成夹具的内部组合验收与只读审计；没有产品调用、真实模型、真实扫描、`AcceptedPage`、真实证据包、准确率、速度或 K1–K6。没有修改旧产品/CLI/runner/FailClosed，没有修 D-090/D-092/D-093；无新 D。
