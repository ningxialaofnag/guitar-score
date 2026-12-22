# v67 S5 显式宿主补充证据入口与内部候选桥证据

日期：2026-12-22。范围：V21-203 / S5 · V21-501，v66 §5 下一项 Phase D 第二段。脚本只读源码、已跑完的 JUnit XML 与冻结文件，不联网/不调模型/不跑 Gradle/不改文件。

## 复现

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ANDROID_HOME=/Users/kevin/Library/Android/sdk
./gradlew :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies --console=plain
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v67-s5-host-supplements/audit_s5_supplements_v67.py \
  > docs/recognition-v2.1/evidence/route-detector-2026-12-22-v67-s5-host-supplements/s5-host-supplements-v67-audit.json
```

## 实际结果

- 新增 `S5UpstreamSupplements.kt`（441 行，纯 KMP）：`S5UpstreamSupplements` 按稳定小节/事件地址显式补充时值、声部绑定、事件印刷事实与完整属性、成对 tie/slur 和未决列表；`S5UpstreamSupplementMerger` 合并 v66 只读投影并检查缺失/未核验/冲突/未知地址；`S5UpstreamCandidateEntry` 交未改动既有 `S5CandidateScoreAssembler`（Phase A/B/C + 共享 validate）。
- 来源硬语义缺口不可由宿主补充修复；宿主不能覆盖已有来源事实（dots/适用性/指号等）；dots 与 grace 字段冲突保留来源，指号与宿主 `NotAssigned`/不一致指法冲突阻断；`Present` 和弦/符尾组标签流入 Phase B 生成共享全局 ID。**28 个宿主/合并缺口码**；任一 residual gap 强制 `admitted=false, score=null`。
- 新增 `S5UpstreamSupplementsTest` **17 条**全通过：完整显式补充→唯一小节/单事件内部候选 Score；空/null supplement、结构/源硬缺口、冲突/ref 不符、chord/tie/slur 正例、未决保留、空凭据、ties/slurs null 与空表、未知地址、声部不在小节、指号冲突、显式 voice/accidental、确定性。全部为合成显式 Verified 页包/补充/上下文，不是实际模型或产品输出。
- 实测 recognition **23 套件 / 292 测试 / 0 失败 / 0 error / 0 skipped**；CLI **7 套件 / 26 测试 / 0 失败 / 0 error / 0 skipped**；JVM、iOS arm64/iOS simulator arm64/Android main 编译与依赖检查通过；未跑 native/Android 测试（D-090 既有）。只读脚本断言 17 个项目测试、28 个缺口码、纯 KMP、调用既有候选合成器，且 8 个既有 S5 源文件 + 3 个冻结契约 SHA-256 未变。报告 SHA-256 `a63fb47bcfdd0ceac214a4d18d8eeef8da01eadaf8c510146a8b5c9c7f36ba50`；仓库根与 `/tmp` 两次 stdout 逐字节相同。
- **边界**：不是实际识别/速度/准确率/K1–K6；产品 CLI/FailClosed 仍恒 `score=null`；未构造整谱宿主编排上下文/接入 host 运行路径；带和弦严格 schema 仍受 D-092；D-046–D-092 未修。
