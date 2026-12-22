# v56 · S5/V21-501 Score 汇总输入审计与 fail-closed 装配器

日期：2026-12-22。计划出处：v55 实现记录「下一轮：继续 S5/V21-501 未阻塞纯工程准备（ScoreAssembler 空壳/拒绝路径或 G1/G2 缺口梳理）」。

## 本目录内容

- `cli/audit-ok.*`：已安装 CLI 对 v55 合成的存盘页证据包做 `score-assembly-audit` 的真实 stdout/stderr/退出码。
- `cli/audit-wrong-root.*`、`cli/audit-missing-dir.*`：外部根错误、目录不存在时的真实拒绝（退出 2，stdout 为空）。
- `cli-summary.txt`：测试命令、计数、退出码和边界；审计输出 SHA-256 `2c95597117987cc95297fdc3cb5be73d0901194340ac7096cebab6539a8631bb`。

## 实测结果

- 输入仍是 v55 的**合成**两行页包（root `a9a2b97f…1e804`）；不是真实识别结果。
- 已安装 CLI 正例退出 0，输出计数 pages=1/system=2/measure=2/event=2/note=2/rest=0；`data_gaps=2`（`uncertain_event=1`、`unresolved_pending=1`），`policy_gaps=4`，`data_checks_passed=false`，`score_assembly_blocked=true`，`score_produced=false`。
- 错误外部根/缺目录退出 2；CLI 测试在审计前后逐字节比较四份包文件，确认只读未改包。
- 核心 JVM 测试 12 套件 172/172（新增 `ScoreAssemblyAuditTest` 10 项）；CLI 7 套件 26/26（新增 `ScoreAssemblyAuditCliTest` 2 项）。JVM/iOS arm64/iOS simulator arm64/Android main 编译与依赖检查通过。
- **不是三端测试实跑**：D-090 未修，native 测试仍无法编译；没有新 Score/MusicXML/真实 evidence/bundle 产出，也不是实际识别准确率或 K1–K6 验收。

## 复现

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ANDROID_HOME=/Users/kevin/Library/Android/sdk
./gradlew :core:recognition:jvmTest :tools:recognition-cli:test :core:recognition:compileKotlinJvm :core:recognition:compileKotlinIosArm64 :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileAndroidMain checkCoreDependencies :tools:recognition-cli:installDist --rerun-tasks --console=plain
tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli score-assembly-audit \
  --dir docs/recognition-v2.1/evidence/route-detector-2026-12-22-v55-page-finalizer-bundle/bundle \
  --expected-root a9a2b97f86ee4d3baa56a407cbfd50a19bfb03ff7f947c91c492b6c2eef1e804
```

审计是纯本地/离线：不联网、不调模型、不读断点，不修改冻结契约、旧单行/页编码器或产品开关。
