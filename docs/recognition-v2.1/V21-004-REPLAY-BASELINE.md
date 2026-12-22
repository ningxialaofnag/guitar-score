# V21-004 · 回放基准与证据哈希基础

> 计划出处：`IMPLEMENTATION-PLAN.md` P0 · V21-004（依赖 V21-003）。  
> 完成时间：2026-12-22 09:13 CST。范围只在 JVM 宿主 `tools/recognition-cli`，不改纯 KMP 核心、不改路线、不调用模型、不读取/写入产品曲库。  
> 用途：把固定夹具的输入字节、评分与证据哈希绑定成可重复的基线；**不是**识别准确率验收，不是 K1–K6，也不是产品端点测试。

## 1. 交付内容

- 新增 `replay-baseline` 子命令（`ReplayBaseline.kt`，并接入 `Main.kt`）：
  ```text
  recognition-cli replay-baseline --fixture <目录> [--output <baseline.json>] [--expect <baseline.json>]
  ```
  夹具目录只读，结构固定为 `truth.json` 与 `results/<system_id>.json`；只取 `results` 下直接子级的 `.json` 常规文件（排序确定），不递归。
- `PitchScore.kt` 增加内存字节视图 `scorePitchReportFromBytes`。原 `score-pitch` 命令行行为不变；回放的输入哈希、评分、报告哈希都来自同一次读入的字节，避免“哈希 A、评分 B”。
- 基线 JSON 固定字段顺序、只写逻辑名，不写绝对路径、时间、主机名或运行环境：
  - `fixture.truth` / `fixture.results[]`：逻辑名、字节数、每个文件的 SHA-256；
  - `evidence_sha256`：对领域分隔的 `truth/result` 文件逻辑名+字节数+文件哈希串再取 SHA-256；
  - `benchmark_report_sha256`：`recognition-pitch-benchmark/1.0` 报告的 UTF-8 字节 SHA-256（评分器输出含尾换行）；
  - `baseline_sha256`：对 `recognition-replay-baseline/1`、工具版本、`evidence_sha256`、`benchmark_report_sha256` 的领域分隔串取 SHA-256；
  - `benchmark_report`：原样嵌入的逐行评分报告；`k1_claim=false` 明示不是 K1。
- `--output`：只有显式给出才写；已有同字节文件幂等，不同内容拒绝覆盖；不自动改旧基线。
- `--expect`：只读校验已有基线必须与当前夹具的规范化输出逐字节相同；不一致报错退出，不写/不改期望文件。
- 离线边界：代码无网络/模型传输调用、无产品曲库路径引用；默认只输出到 stdout，唯一可写路径是显式 `--output`。

## 2. 真实固定夹具与本次基线

夹具：`evidence/v21-004/fixture-v21-202-p000-s01/`

- `truth.json`（3102 B，SHA-256 `4c9ab54a…fc49`）是 `evidence/v21-202/truth-p001.json` 的原字节副本：第 1 页 4 系统、173 个固定音高；不是新标注。
- `results/p000-s01.json`（14795 B，SHA-256 `55bafe2b…87f9`）是 `evidence/v21-202/model-probe-2026-12-22/p000-s01.result.json` 的原字节副本；只有该已运行系统的结果，另 3 系统保持 `not_run`，不算漏音，也不补造结果。
- 结果归属提醒：该 result 自报 `model_id="claude-opus-4-6"`，而原 `meta.json` 写 `"model":"deepseek-flash"`；本卡不回改历史、不猜实际模型，已登记 **D-045**。夹具仅按原字节回放。

基线文件：`evidence/v21-004/replay-baseline-p000-s01.json`（7075 B，文件 SHA-256 `fc5e7dfc9a692be15b3ea33d5e728a53060807bbde89cbdc9dc1ac8d51566dae`）

| 哈希 | 值 |
|---|---|
| `evidence_sha256` | `72d9594deb4816b8ea82c6bd1a4f6d47786eaca515b1876b79ef2939f5d8b998` |
| `benchmark_report_sha256` | `4f11c57f21f2ef97e63a7c7c2ddd682ab99bb41340a12686b04a4efdc9a5a6ec` |
| `baseline_sha256` | `bd8743c73024c508428b7141e3ea2f4e82e0ea094854e4f1b477586f6cc1e435` |

回放出的评分是历史结果的复现：`systems_total=4, systems_scored=1, systems_not_run=3, complete=false`；该 1 系统 `reference_count=30, candidate_pitched_events=21, matched=6, missing=9, wrong=15, extra=0, uncertain=0`，**这不是本次新模型调用成绩，也不是 K1/产品准确率**。它也不证明结果所声称的模型身份（见 D-045）。

## 3. 复现方式

在仓库根目录，先有可用的 JDK（本机 `JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home`）：

```bash
./gradlew --console=plain :tools:recognition-cli:installDist
tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli \
  replay-baseline \
  --fixture docs/recognition-v2.1/evidence/v21-004/fixture-v21-202-p000-s01 \
  --expect docs/recognition-v2.1/evidence/v21-004/replay-baseline-p000-s01.json
```

成功时退出 0 并把同一基线 JSON 打到 stdout。测试（`ReplayBaselineTest`）另外验证：

1. 同夹具跑两次、以及把同字节夹具复制到另一临时目录，`json`、`evidence_sha256`、`baseline_sha256` 完全一致，输出不含原绝对路径；
2. 给原始结果文件只追加一个换行（评分结果不变、`benchmark_report_sha256` 相同），原始输入的证据哈希和基线哈希仍会变，证明原始字节被绑定；
3. 没有结果时 1→0 已评分、3→4 未运行，`complete=false`，三种哈希全变；
4. 已提交基线与回放逐字节一致；篡改 `--expect` 报不一致且不改期望文件；不同内容不能覆盖已有 `--output`，同字节重复写幂等；
5. 临时夹具/输出目录内除声明的输出与篡改测试文件外没有新文件，原夹具文件只读，不触碰产品曲库。

## 4. 验证记录

- JDK 21.0.2（本机）；`./gradlew --console=plain :tools:recognition-cli:test` 成功。
- 原 CLI 测试 4 项（ManifestJson 1 + PitchScore 3）+ `ReplayBaselineTest` **3 项** = **7 项，0 失败、0 错误、0 跳过**。
- `:core:recognition` 本卡未改，实测既有 JVM **129/129**；未改任何三端 KMP 源，不新增平台依赖。
- 固定夹具实际经安装后的 `recognition-cli replay-baseline` 跑出基线文件；`--expect` 复跑退出 0 且 stdout 与已提交基线逐字节相同（`cmp`）；把 `--expect` 副本的基线哈希篡改后退出 2，报 `回放基线与 --expect 不一致`，不回写期望文件。

## 5. 已知边界（未宣称）

- 这是**离线、可复现的评分证据哈希基础设施**，不是完整模型响应的逐字段回放器；它不重新调用模型，不重演 S2 工具轮次/S4，不代表任何新准确率或速度。
- 只覆盖 `score-pitch` 的“印刷有音高椭圆符头+顺序”子集；不覆盖 K1–K6 全字段，不把 6/30 当当前模型的最终能力（历史结果归属见 D-045）。
- 没有实装产品曲库写保护沙箱；保证来自实现只读夹具与唯一显式输出路径，并由测试检查；未来若加持久化基线库须另立卡。
- 路线 v2.2 的 G0/G2 仍不过，识谱产品形态仍待用户决定；本卡只是补完计划中不依赖路线选择的 P0 基础项，不解除 D-043 或改路线。
