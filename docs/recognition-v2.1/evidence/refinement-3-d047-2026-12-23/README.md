# 精修 #03 · D-047 验收记录（2026-12-23）

> 计划出处：[识别精修计划](../../REFINEMENT-PLAN.md) §1 第 4 步 + [公开队列](../../REFINEMENT-REGISTRY.md) §2 第 3 条。
> 范围：**只修 D-047**。未修 D-050、D-053、D-096、D-097 等其它条目，未新增功能；通过后才把队列第 4 条 D-050 标为当前条。

## 1. 结论

**D-047 已按原复现的 Leyenda 第 1 页 600dpi 宿主路径验收通过。** 同一份原始 S1 目录（PDF SHA-256 `66ca2647…b4be77ef`，`p000` 5 个系统，检测器裁图高 136 px）：

- 修复前 `recognition-cli local-detect` 整页退出 **2**，无 LineResult，仍在 `run_v12.py` 的 `refined_cy` 访问 `im[136]` 越界；
- 修复后同一命令退出 **0**，产出 **5/5 系统**严格 LineResult 1.1：**180 个事件、9 个 uncertainties、8 个 observations**；
- `p000-s01` 由无结果变为 **36 事件 / 1 小节 / 0 uncertainties**，通过 draft 2020-12 严格 schema 与 manifest/裁图/模型/源码身份绑定；
- 整页不是只挑 s01：五个系统一次跑完；s02–s05 的宿主结果与修复前 HEAD 的干净工作树基线**逐字节相同**；以 v15 原 1.0 结果也逐字节相同，0 回归。

**边界：这是本地研究宿主 / CLI 阶段的验收，不是 iPad App 真机，也不是 G-A/G-B 达标。** 未改模型权重、检测阈值、音高、置信度、真值或期望；未用换样本或绕过真实入口的方式宣称通过。D-050 仍是独立未修项，本轮未接续改码。

## 2. 修复前基线与本条边界链

未改任何代码时重跑原复现命令（[`before-full.stderr.txt`](logs/before-full.stderr.txt)、[`before-full.exit.txt`](logs/before-full.exit.txt)），退出 **2**、无 LineResult；traceback 在：

```text
run_v12.py:440 build_system → :114 refined_cy
IndexError: index 136 is out of bounds for axis 0 with size 136
```

只修第一个越界后实跑，同一个 s01 又依次暴露两个**同一条边界链**的阻挡点（按精修计划 §1.5 并入当前条，不另立编号）：

1. **v12 行质心扫描**：`refined_cy` 用 `yb = min(h, ceil(y1)+2)` 后做**包含**循环 `range(ya, yb+1)`。下沿触底的检测框使 `y == h` 被访问，越界。
2. **v3 形状宽度扫描**：越过第 1 点后，`shape_filter.profile_features` 对检测框 `y1` 做 `ceil(y1)+2` 的包含行循环，没有任何图像行裁剪；同一底部框再次访问 `im[136]`。
3. **适配器 bbox 投影**：越过前两点后模型正常完成推理，返回 3 个真实音符框下沿到 139.1–139.4（检测裁图只有 136 px 高）；`normalized_bbox` 拒绝 `>height`。严格 schema 的 bbox 只能表示可见裁图 `[0,1]`，不能编造或外推。

原检测器实际返回的 3 个越界音符框（详见 [`validation-audit.json`](artifacts/validation-audit.json) 的 `geometry_boundary` 与 [`raw-adaptive-sys1.json`](artifacts/detector-raw/raw-adaptive-sys1.json)）：

| 事件 | 原始检测框 `[x0,y0,x1,y1]`（2380×136） | 投影到可见裁图后的归一化 bbox |
|---|---|---|
| n001 | `[258.9, 122.9, 284.3, 139.3]` | `[0.108782, 0.903676, 0.119454, 1.0]` |
| n013 | `[991.6, 123.0, 1017.0, 139.4]` | `[0.416639, 0.904412, 0.427311, 1.0]` |
| n025 | `[1704.4, 123.4, 1730.2, 139.1]` | `[0.716134, 0.907353, 0.726975, 1.0]` |

原始 raw-adaptive 还有 1 个越界的 `clef_G2`，它本来就不进入候选投影，不是本轮修改对象。没有真值，本轮不报音高准确率。

## 3. 改动（只 D-047 所需边界）

1. [`run_v12.py`](../route-detector-2026-12-22-v12/run_v12.py) `refined_cy`：把 `yb` 钳到 `h - 1`，使包含循环只访问合法行；所有在界内的行与权重完全不变。
2. [`shape_filter.py`](../route-detector-2026-12-22-v3/shape_filter.py) `profile_features`：只扫描 `[max(0,floor(y0)-1), min(h-1,ceil(y1)+1)]`；界内行原样保留，仅跳过不存在于图像的越界行。
3. [`run_s1_local_adapter.py`](../route-detector-2026-12-22-v13-s1-adapter/run_s1_local_adapter.py) `normalized_bbox`：对原始框与 `[0,width]×[0,height]` 取可见交集后再归一化；完全不与图像相交的框仍抛错，退化框仍拒绝，严格 `[0,1]` 与降序检查保留。界内框归一化结果逐值不变。
4. 因 v12、v3 shape gate、v13 适配器源字节合法变化，按身份锁规则重算并同步 `tools/local-pitch-detector/lock.json` 与 `LocalRecognitionHost.kt` 的 `sourceSha256`：`3ea42f08…749481118` → **`1154d341…9a05e99207`**；模型/版本/协议、权重哈希 `0d62838e…913822cd`、params 哈希 `20a813f4…329b55`、device 均未变。没有修改 `contracts/`、core schema 或产品 UI。
5. 新增 [`test_d047_boundaries.py`](../../../../tools/local-pitch-detector/test_d047_boundaries.py) 6 条：底部检测框质心不再越界、宽度扫描跳过越界行且界内宽度保持、3 个真实越界框裁剪为可见交集、完全在外仍拒绝、界内归一化不变等。

`git diff` 的产品/检测器源码改动仅上述 3 处边界、身份锁/身份常量与对应测试；无阈值放宽、无真值/期望改动、无新功能。

## 4. 验证

| 验证 | 结果 | 证据 |
|---|---|---|
| 修复前同一宿主整页 | 退出 **2**，`INFERENCE_FAILED`，`refined_cy` 越界，无 LineResult | [before-full.stderr.txt](logs/before-full.stderr.txt)、[before-full.exit.txt](logs/before-full.exit.txt) |
| 修复后同一宿主整页（重建后 CLI） | 退出 **0**，**5/5 系统**，5 份结果全部写出 | [after-rebuilt-full.stdout.txt](logs/after-rebuilt-full.stdout.txt)、[after-rebuilt-full.exit.txt](logs/after-rebuilt-full.exit.txt)、[results](artifacts/results) |
| s01 严格结果 | 1 份 LineResult 1.1：**36 事件 / 1 小节 / 0 uncertainties / 0 observations**，schema 0 错 | [p000-s01.json](artifacts/results/p000-s01.json)、[validation-audit.json](artifacts/validation-audit.json) |
| 五系统事件/schema/绑定 | s01 36/0；s02 36/2；s03 36/2；s04 36/3；s05 36/2（uncertainties）；5/5 schema 0 错；system_id、crop SHA、模型字段、源码锁、结果 SHA 全通过；事件/观察 ID 唯一，观察引用只指存在音符 | [validation-audit.json](artifacts/validation-audit.json) 15 项 `all_checks_pass=true` |
| s02–s05 不回归（宿主 1.1） | 与修复前 `HEAD d59f31f9` 干净 worktree 的同路径宿主结果 **4/4 逐字节相同** | [before-regress-host](artifacts/before-regress-host)、[validation-audit.json](artifacts/validation-audit.json) |
| s02–s05 不回归（v15 原 1.0） | 适配器直出的 4 份与 v15 入库结果 **4/4 逐字节相同**；宿主 1.1 去掉新增 `observations`/版本后与直出 1.0 语义逐字段相同 | [validation-audit.json](artifacts/validation-audit.json)，v15 [原结果](../route-detector-2026-12-22-v15-host-unseen-review/artifacts/leyenda-p1/per-system/) |
| 几何裁剪审计 | 3/3 越界音符框都精确裁剪到可见下沿 1.0；界外完全不相交用例仍拒绝；界内样例归一化不变 | [validation-audit.json](artifacts/validation-audit.json)、[test_d047_boundaries.py](../../../../tools/local-pitch-detector/test_d047_boundaries.py) |
| Python 单测 | **26/26 OK**（原 20 + 新 6，0 失败/错误） | [unit-tests.log](logs/unit-tests.log) |
| App / CLI JVM 回归 | `:ios:app:jvmTest` **882/882**，`:tools:recognition-cli:test` **28/28**，均 0 失败/错误/跳过；`:tools:recognition-cli:installDist` 成功 | [gradle-cli-app.log](logs/gradle-cli-app.log)、[jvm-test-summary.json](artifacts/jvm-test-summary.json)、[gradle-cli-app.exit.txt](logs/gradle-cli-app.exit.txt) |
| 重建 CLI 实跑 | 重建后的 CLI 对同一整页再次退出 0，5/5 结果与重建前逐字节相同 | [after-rebuilt-full.stdout.txt](logs/after-rebuilt-full.stdout.txt)、[after-build-hashes.txt](artifacts/after-build-hashes.txt)、[validation-audit.json](artifacts/validation-audit.json) |
| 身份锁 | `worker --print-identity` 与 `lock.json`、宿主流水合计身份全等，`source_sha256=1154d341…` | [after-identity.json](logs/after-identity.json)、[before-identity.json](logs/before-identity.json) |

`validation-audit.json` 的 15 项断言全部为 `true`：5 份严格 schema、manifest/裁图/模型/锁/结果哈希绑定、s02–s05 两套回归字节等价、observations 引用、3 个越界框裁剪等。

## 5. 边界与下一步

- 本轮只关闭 **D-047**，累计关闭 **22**、剩余公开队列 **51**、归档 33。D-050、D-053、D-096、D-097 等保持未修；本轮没有把 D-047 通过外推成 D-050 通过。
- **G-A 严格 >99%** 与 **G-B 单页 ≤10.0 秒** 仍无同一最终包的双硬指标完整实测，未宣称达标；当前适配器仍是音高+变音观测里程碑，不是全字段识别。
- **下一轮唯一计划项**：按队列 #04 **D-050**（P0，真实扫描裁图找不到五条谱线）开始查根因与修复；通过前不进入 #05 D-053。

## 6. 复跑入口

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
PY=/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python
CLI=tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli
# Python 边界 + worker 测试
"$PY" -m unittest discover -s tools/local-pitch-detector -p 'test_*.py' -v
# 重建 CLI / App JVM / CLI JVM（0 失败）
./gradlew --console=plain :tools:recognition-cli:installDist :tools:recognition-cli:test :ios:app:jvmTest --rerun-tasks
# 真实宿主整页：使用原 Leyenda p1 600dpi S1 输出（/private/tmp/v15-s1-leyenda-p1）
"$CLI" local-detect \
  --manifest /private/tmp/v15-s1-leyenda-p1/manifests/v21-s1-0.2/p000.manifest.json \
  --s1-dir /private/tmp/v15-s1-leyenda-p1 --lock tools/local-pitch-detector/lock.json \
  --worker "$PY" --worker-arg "$PWD/tools/local-pitch-detector/worker.py" \
  --out-dir /private/tmp/d047-after-rebuilt --timeout-ms 300000
# 独立严格 schema/身份绑定与回归审计（临时 jsonschema 不写入仓库）
PYTHONPATH=/tmp/gs-jsonschema python3 docs/recognition-v2.1/evidence/refinement-3-d047-2026-12-23/audit_d047.py
```
