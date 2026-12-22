# v55 · Q-02-G3 页级 finalizer / 规范编码 / 四文件页证据包（实现证据）

日期：2026-12-22。计划出处：[实施计划](../../IMPLEMENTATION-PLAN.md) V21-203 / [路线 §61](../../ROUTE-v2.3-SYMBOL-DETECTOR.md)；[v54 决策单](../../V21-203-S5-Q02-G3-DECISION-SHEET.md) 的有限建议范围经用户 2026-12-22 再次明确「所有的事都同意继续推进，不要停下来等」后实施。

**性质：合成夹具的工程验收，不是真实识谱、自动校核、Score、K1–K6 或产品可用性。** 没有调用任何模型/网络；没有写产品库；旧单行 encoder/bundle/runner/S4/S3/契约冻结字段均未改。

## 1. 可复算产物

`bundle/` 是由真实 KMP `RecognitionPageFinalizer.finalize` + `RecognitionPageEvidenceBundleBuilder.build` 生成的合成四文件包：2 个系统，第 1 行 `LineResult 1.0`、第 2 行 `1.1`（带 1 条 accidental observation、1 条 uncertainty），2 个调用费用 0.01/0.02，显式 `pageWallMs=1250`，`stage_timings=[]`（只表示未提供）。

| 文件 | 字节 | SHA-256 |
|---|---:|---|
| manifest.json（原始 S1 文本，不重排） | 1153 | `01554f9bfd22e712ea513ef7d558e93fd40e105c48c16888af6f9f7c3021a65b` |
| result.json（规范页结果 1.0） | 2229 | `0a69a94ad5a74be7b7d0d6f185462b652d13347199b73c5d3386f78bc6aa2110` |
| evidence.json（规范页证据 evidence/1.0） | 2877 | `cd5fca447f82f866074a63ba2f31a9a1acd3b8b7398c6f4fc32a612922be882d` |
| checksums.json（三 payload 实际字节哈希） | 405 | `c799b449262e0f223636c559be705c1003f10ad75ac3a1ad3b051a323ecb4d57` |
| **包外根 `bundle_sha256`** | — | `a9a2b97f86ee4d3baa56a407cbfd50a19bfb03ff7f947c91c492b6c2eef1e804` |

`checksums.json` 的根公式为 `SHA-256("recognition.page_evidence_bundle/1\n" + 固定顺序四文件 "name:sha256\n")`；不写进包内，也不是签名。

## 2. 独立复算 / Schema / CLI

- **Python 独立复算**：`PYTHONPATH=/tmp/gs-jsonschema python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v55-page-finalizer-bundle/audit_page_bundle_v55.py` → `ok=true`，四文件哈希/checksums/外部根/页身份/结果与 manifest 绑定/行顺序/1.0+1.1 observations+uncertainties/账目全部通过；4 份 JSON 对新增页契约与既有 manifest/evidence/violation 的 Draft 2020-12 校验 **0 错误**。报告 `page-finalizer-audit-v55.json`，SHA-256 `1c73f17d0990ad36f10adf0068ba08ff799e66ac405ade229b3ab345109e0e22`（两次运行字节一致）。审计脚本不导入/不运行 Kotlin，只读存储字节与契约。
- **已安装 CLI 从磁盘字节独立验包**：
  ```bash
  JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home \
    tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli \
    verify-page-bundle \
    --dir docs/recognition-v2.1/evidence/route-detector-2026-12-22-v55-page-finalizer-bundle/bundle \
    --expected-root a9a2b97f86ee4d3baa56a407cbfd50a19bfb03ff7f947c91c492b6c2eef1e804
  ```
  正例退出 0，stdout 摘要 `ok=true,systems=2,calls=2,violations=2,pending=1`（`cli/verify-ok.stdout.txt`）；把 `--expected-root` 换成 64 个 0 时退出 2，stderr `bundle_root_mismatch`（`cli/verify-wrong-root.stderr.txt`、`exit-codes.txt`）。CLI 不接受缺/多/重名/非法 UTF-8 文件，不读取 runner 断点。

## 3. 自动化测试

- `:core:recognition:jvmTest --rerun-tasks`：**11 套件 / 162 测试 / 0 失败 / 0 错误 / 0 跳过**（原 146 + 新增 `PageRecognitionTest` 16）。其中 `mixedLineVersions...` 固定了另一份含 2 条显式 stage_timings 的夹具金字节：result 2229B/SHA `bf31ab2a05dc15681c80758e662a5728fb904580da45e683b68e1c8b23b01c14`，evidence 2939B/SHA `14d37a3001cedac5f0b74e9a812866a34d7565f36f86d6794932941033cc9021`，bundle root `eb0ead42199900dec496b94f1f01615faceb894d8dbcfc5166e47c3ac860a004`。**这是 JVM 金字节，不是三端都实跑过的金字节**。
- `:tools:recognition-cli:test --rerun-tasks`：**6 套件 / 24 测试 / 0 失败 / 0 错误 / 0 跳过**（原 22 + 新 CLI 2；含直接验证仓库存储 fixture、篡改 result 后外根拒绝、额外文件拒绝）。
- KMP main 编译：`:core:recognition:compileKotlinJvm`（含在测试）、`compileKotlinIosArm64`、`compileKotlinIosSimulatorArm64`、`compileAndroidMain` 全部成功；`checkCoreDependencies` 成功。未新增平台依赖。
- `python3 contracts/recognition/validate_recognition_schemas.py`：**7 schema OK**（原 5 + page-result/page-evidence-bundle）。
- **未完成的验证**：试图跑 `:core:recognition:iosSimulatorArm64Test` 时，既有 `RecognitionEvidenceCacheTest.kt:354` 用 JVM-only `"p%03d".format(i)`，导致 `compileTestKotlinIosSimulatorArm64` 失败；已登记 **D-090（未修）**。因此本轮不宣称 native/Android 测试已实跑，也不把 JVM 金字节冒充三端金字节；三端仅证明 main 编译过。

## 4. 本夹具与 v51/v53 计划编号的边界

- `PageRecognitionTest` 的 16 条用例实际覆盖：8 类 observation 规范行往返、混合 1.0/1.1、observations/uncertainties 保留、规范/非规范字节、字段与顺序敏感、未知/零费用与零调用、显式页墙钟与 stage timings 不推算、缺/多/乱序、身份/crop/行非法、空页 skipped/rejected、manifest 不一致、重复 id、证据页/系统/标量范围、four-file 构建、错误根/篡改/文件集、重新封装后的 opaque `{}`/非规范/错 manifest 哈希/错 totals/错页身份/null result 哈希拒绝、旧 D-089 仍存在而新页 evidence encoder 对 Map 顺序确定。
- v51 的 24 条 AC 与 v53 的 8 ENC + 10 BND 是计划条目，不是本轮新增测试的编号计数；未声称 42 条计划都逐条单独执行完成。实现范围是 v54 决策单 §4.1 的页层纯函数/契约/测试/文档。

## 5. 仍未做/未改

- 不改 `Score`、`ScoreAssembler`、MusicXML、`AcceptedPage`，不补 `parts`/调弦/真实小节/节奏/声部/版本等；S5 全链与 G1/G2/G4/Q-06 仍待后续；S2 真实模型质量硬阻塞不变。
- 不改 S4 自动校核/误报规则；finalizer 只保留输入 active/pending，不把未决重解释成 resolved。
- 不修 D-088（旧 runner 仍缺证据身份/哈希校验）、不修 D-089（旧单行 encoder 仍对 Map 顺序敏感）、不修 D-090；D-046–D-090 保持登记未修。页层 verifier 独立重验，不依赖旧 runner；新页 evidence encoder 只服务页包。
- 不切产品、不删旧 OMR/homr、不联网、不调模型、不写产品数据；夹具全是合成，不代表识别准确率/速度/K1–K6。
