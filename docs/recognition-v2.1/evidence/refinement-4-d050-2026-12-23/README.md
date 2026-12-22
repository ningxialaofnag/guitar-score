# 精修 #04 · D-050 验收记录（2026-12-23）

> 计划出处：[识别精修计划](../../REFINEMENT-PLAN.md) §1 第 4 步 + [公开队列](../../REFINEMENT-REGISTRY.md) §2 第 4 条。
> 范围：**只修 D-050**。未修 D-053、D-096、D-097 等其它条目，未新增功能；通过后才把队列第 5 条 D-053 标为当前条。

## 1. 结论

**D-050 已按原复现的 scan72 第 3 页 `p002-s01` 真实扫描裁图、真实本机宿主 / CLI 路径验收通过。** 同一份原始 S1 输入（原图 4311×625、裁图 SHA-256 `44cbf4ad…7e797bb50`、manifest 线距提示 `38.372625`）：

- 修复前 `recognition-cli local-detect` 退出 **2**、无 LineResult，仍报 `cannot find five regularly spaced staff lines; hint=38.372625`；
- 修复后同一命令退出 **0**，产出 **1 个系统、42 个事件、1 小节、0 uncertainties、0 observations** 的严格 LineResult 1.1；
- 严格 draft 2020-12 schema 0 错；manifest 裁图 SHA、模型/版本/提示词、源码身份锁、结果文件哈希、事件 ID 和观察引用均通过；
- 同根复跑 `r160-lagrima` 两页：**2/2 页、8/8 系统、147 个事件全部成功**，8 个结果文件的 SHA-256 与 D-098 已验收的旧宿主结果逐个相同，没有因本次改动改变已有两页输出。

**边界：这是本地研究宿主 / CLI 阶段的验收，不是 iPad App 真机，也不是 G-A/G-B 达标。** 未改模型权重、后处理阈值、音高、置信度、真值或期望；未用换样本或绕过真实入口的方式宣称通过。D-053 仍是独立未修项，本轮未接续改码。

## 2. 修复前基线与根因

未改代码时重跑原复现命令（[`before-full.stderr.txt`](logs/before-full.stderr.txt)、[`before-full.exit.txt`](logs/before-full.exit.txt)），退出 **2**、无结果文件：

```text
ValueError: cannot find five regularly spaced staff lines; hint=38.372625, long-dark-row centers=[223.0, 262.0, 300.0, 338.5]
```

在 `<180` 墨迹带逐行统计裁图宽度覆盖率，实测五条正常谱线最高行为 **90.7%、91.8%、93.6%、93.1%、94.2%**（自上而下）；最强行为 94.2%，位于第 5 条线。旧逻辑的严格 `>95%` 无命中，于是用相对最强行的 96.5% 自适应阈值 `94.2%×96.5%=90.9%`；最上谱线峰值 90.7% 仅低 0.2 个百分点被排除，只剩下面四条带，无法组成五线网格。**谱线实际存在且满足既有绝对 90% 覆盖率下限；问题在相对最强行的比例门把不均匀真实扫描的最外线误排除。**

`<160` 带下五线覆盖率更低（最高行 93.2%，最上线 88.2%），因此同样不能命中；`<180` 已有五线信息，缺的只是绝对下限兜底。空白页、弱于 90% 的假线、间距/拟合不成立的杂行仍应拒绝。

## 3. 改动（只 D-050 所需判定兜底）

1. [`run_s1_local_adapter.py`](../route-detector-2026-12-22-v13-s1-adapter/run_s1_local_adapter.py) `find_five_staff_lines`：在相同 `<160` / `<180` 墨迹带内，保留严格 `>95%` 与原有 96.5% 相对最强行两轮；仅当这两轮都找不到合法五线网格、且最强行本来已达 90% 时，**再一次**用函数原本就有的绝对 **90%** 下限 `dark_band_centers(0.90)` 重跑原 `best_grid`。未新增或放宽线距/拟合/评分守卫：平均线距容差 ≤2.5 px、单线距容差 ≤7 px、score≤24 全部照旧；所有不足 90% 的行仍不晋升。
2. [`test_s1_staff_lines.py`](../../../../tools/local-pitch-detector/test_s1_staff_lines.py) 新增 1 条真实 D-050 裁图回归：4311×625、hint 38.372625 → 五线首尾 `(186.0, 338.0)`；原有 26 条（含弱线拒绝、杂线拒绝、D-098/D-100）不改。
3. 因 v13 适配器源字节合法变化，按身份锁规则重算并同步 [`lock.json`](../../../../tools/local-pitch-detector/lock.json) 与 [`LocalRecognitionHost.kt`](../../../../ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/LocalRecognitionHost.kt) 的 `sourceSha256`：`1154d341…9a05e99207` → **`271a3bd0…f46c24f8`**；模型/版本/协议、权重哈希 `0d62838e…913822cd`、params 哈希 `20a813f4…329b55`、device 未变。没有修改 `contracts/`、core schema、模型权重或产品 UI。

`git diff` 产品/检测器源码改动仅上述一处判定兜底、身份锁/身份常量与对应测试；无真值/期望/样本改动、无新功能。

## 4. 验证

| 验证 | 结果 | 证据 |
|---|---|---|
| 修复前同一宿主 CLI | 退出 **2**，`cannot find five regularly spaced staff lines; hint=38.372625`，0 结果 | [before-full.stderr.txt](logs/before-full.stderr.txt)、[before-full.exit.txt](logs/before-full.exit.txt) |
| 修复后同一宿主 CLI（重建后 CLI） | 退出 **0**，1/1 系统、**42 事件 / 1 小节 / 0 uncertainties / 0 observations** | [after-full.stdout.txt](logs/after-full.stdout.txt)、[p002-s01.json](artifacts/after-results/p002-s01.json) |
| 严格 schema / 身份绑定 | draft 2020-12 0 错；system、裁图/manifest SHA、模型字段、源码锁、结果 SHA、事件 ID、观察引用全部通过；独立审计 **20 项全 true** | [validation-audit.json](artifacts/validation-audit.json) |
| D-098 两页复跑 | **p000 4/4 + p001 4/4 = 8/8 系统、147 事件**，两页退出 0；8/8 结果文件 SHA-256 与 D-098 旧宿主结果逐个相同且语义载荷逐个相等 | [d098 logs](logs/)、[d098-rerun](artifacts/d098-rerun/)、[validation-audit.json](artifacts/validation-audit.json) |
| 谱线网格回归 | 旧 98 真实裁图 **98/98 不变**，D-098 8/8 不变，D-100 6/6 不变；唯一变化是 D-050 从拒绝 → `[186.0,338.0]` | [grid-regression.json](artifacts/grid-regression.json)、[audit_grid_d050.py](audit_grid_d050.py) |
| Python 单测 | **27/27 OK**（原 26 + 新 1，0 失败/错误） | [unit-tests.log](logs/unit-tests.log) |
| App / CLI JVM 回归 | `:ios:app:jvmTest` **882/882**（111 文件），`:tools:recognition-cli:test` **28/28**（8 文件），均 0 失败/错误/跳过；`:tools:recognition-cli:installDist` 成功 | [gradle-cli-app.log](logs/gradle-cli-app.log)、[jvm-test-summary.json](artifacts/jvm-test-summary.json) |
| 重建 CLI 复跑 | 重建后的 CLI 对 D-050 与 D-098 两页再次输出，9 个结果文件与重建前逐字节相同 | [pre-rebuild-hashes.txt](artifacts/pre-rebuild-hashes.txt)、[post-rebuild-hashes.txt](artifacts/post-rebuild-hashes.txt)、[rebuilt-cli.sha256](artifacts/rebuilt-cli.sha256) |
| 身份锁 | worker identity 与 `lock.json`、宿主输出 identity 全部相等；`source_sha256=271a3bd0611a28c5de6ea30fb802bc5fe8eafead291a98a21cac631df46c24f8` | [after-identity.json](logs/after-identity.json)、[before-identity.json](logs/before-identity.json)、[validation-audit.json](artifacts/validation-audit.json) |

`validation-audit.json` 的 20 项断言全部 true；`grid-regression.json` 的 10 项断言全部 true，覆盖 112 个未变化真实裁图（98+8+6）和 D-050 的唯一新增通过。

## 5. 边界与下一步

- 本轮只关闭 **D-050**，累计关闭 **23**、剩余公开队列 **50**、归档 33。D-053、D-096、D-097 等保持未修；本轮没有把 D-050 通过外推成 D-053 或 G-A/G-B 通过。
- **G-A 严格 >99%** 与 **G-B 单页 ≤10.0 秒**仍无同一最终包的双硬指标完整实测，未宣称达标；当前适配器仍是音高+变音观测里程碑，不是全字段识别。
- **下一轮唯一计划项**：按队列 #05 **D-053**（P0，输出缺完整记谱字段）开始查根因与修复；通过前不进入 #06 D-026。

## 6. 复跑入口

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
PY=/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python
CLI=tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli
E=docs/recognition-v2.1/evidence/refinement-4-d050-2026-12-23
# Python（含真实裁图回归）
"$PY" -m unittest discover -s tools/local-pitch-detector -p 'test_*.py' -v
# 重建 CLI / App / CLI 测试
./gradlew --console=plain :tools:recognition-cli:installDist :tools:recognition-cli:test :ios:app:jvmTest --rerun-tasks
# 真实宿主 CLI：D-050 原扫描裁图
"$CLI" local-detect --manifest "$PWD/$E/input/manifests/v21-s1-0.2/p002.manifest.json" --s1-dir "$PWD/$E/input" --lock tools/local-pitch-detector/lock.json --worker "$PY" --worker-arg "$PWD/tools/local-pitch-detector/worker.py" --out-dir "$PWD/$E/artifacts/after-results" --timeout-ms 300000
# D-098 两页同根复跑（原 S1 仍在临时目录时）
for pg in p000 p001; do "$CLI" local-detect --manifest "/private/tmp/d098-real-s1/manifests/v21-s1-0.2/$pg.manifest.json" --s1-dir /private/tmp/d098-real-s1 --lock tools/local-pitch-detector/lock.json --worker "$PY" --worker-arg "$PWD/tools/local-pitch-detector/worker.py" --out-dir "$PWD/$E/artifacts/d098-rerun/$pg" --timeout-ms 300000; done
# 独立审计
PYTHONPATH=/tmp/gs-jsonschema python3 "$E/audit_d050.py" > "$E/artifacts/validation-audit.json"
"$PY" "$E/audit_grid_d050.py" > "$E/artifacts/grid-regression.json"
```
