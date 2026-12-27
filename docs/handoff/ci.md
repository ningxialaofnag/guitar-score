# CI 单入口与三目标现状（T-0004）

> 这份文件回答三件事：CI 怎么跑、跑出来的结果长什么样、为什么 `ohosArm64` 现在没在门禁里。
> 门禁逻辑本身不在这里，只在 `_ci/g0.sh`；本文写给「要接 CI 的人」看。

## 1. 为什么要有 `_ci/ci.sh`

`_ci/g0.sh` 是给人看的检查表：彩色输出、逐条 ✓/✗、跑在提交前。CI 需要的是另一层东西：

- 一次运行 = 一个退出码（脚本能判断红绿，而不是让人读日志）；
- 一份能存档、能上传、能机器读的报告；
- 无颜色输出（日志里不要 `\033[32m`）；
- 在 CI 里检查**已提交的区间**，而不是开发者工作区的暂存区。

`_ci/ci.sh` 只做这四件事，**不改判任何一条检查**。规则升级永远改 `g0.sh` 一处，
否则就会出现「本地绿、CI 红」这种最难查的分裂。

## 2. 用法

```bash
bash _ci/ci.sh                              # 全量：G0 八条 + 视觉回归
bash _ci/ci.sh --quick                      # 快档：跳过视觉回归（提交前随手跑）
bash _ci/ci.sh --role A8                    # 注入角色（边界检查必需）
bash _ci/ci.sh --range HEAD~3..HEAD         # 按提交区间查边界
bash _ci/ci.sh --strict                     # 「未验证」类跳过算失败
bash _ci/ci.sh --out build/ci               # 报告目录（默认 build/ci）
```

| 参数 | 作用 | 默认 |
|---|---|---|
| `--role A#` | 交给 `check_boundary.py` 的角色；决定写权边界怎么判 | 空（G0 会判红，这是有意的） |
| `--range R` | 显式提交区间，如 `HEAD~1..HEAD` | 空 |
| `--base B` | 没有 range 时跟哪个分支比 | CI `main`；本地自动取最近业务提交的父提交 |
| `--quick` / `--full` | 是否跑视觉回归 | `full` |
| `--strict` | 把「未验证」类的 skip 升级为失败 | 关 |
| `--out DIR` | 报告目录 | `build/ci` |

取范围的三级优先：`--range` > `--base`（`CI=1` 时） > 暂存区（本地 `git add` 之后）。

**本地默认范围（2026-12-15 修）**：直接提交到 `main` 后 `main...HEAD` 是空区间，写权边界与
改动规模会一直显示「0 文件」，门禁等于失效。现在不带 `BASE`/`G0_RANGE` 运行 `_ci/g0.sh` 时，
会取最近一笔非 `chore(progress)` 的业务提交，按 `父提交..该提交` 检查；`bin/sync.sh` 异步补的
进度记账提交会被跳过。多提交批次仍应显式传 `G0_RANGE`（如 `G0_RANGE=HEAD~3..HEAD`）；CI 行为
不变，仍由 `_ci/ci.sh` 注入 `BASE` 或 `--range`。

## 3. 严格模式到底卡什么

G0 的跳过分两种，性质完全不同：

- **"未接入"**（静态检查 / 单元测试 / 构建 / make 各分支）：仓库还没有 Makefile，是**进度事实**。
  这种跳过不该让 CI 变红，否则每天早上都是红的，红就成了背景噪音。
- **"未验证"**（没有 JDK 17+ 导致 KMP 目标 / 依赖方向 / 视觉回归没跑）：是**环境缺件**，
  这条门根本没查过。这种「绿」是假的，严格模式必须红。

`--strict` 只把第二种升级成失败，并在日志里逐条列出是哪些。CI 机器上 `setup-java` 装好
JDK 之后理论上不该出现「未验证」；出现了就是环境问题，应该修环境而不是关严格模式。

实测三种形态：

```text
$ bash _ci/ci.sh --full --strict --role A8
通过 20　失败 0　跳过 3（其中未验证 0）         → 退出 0
$ bash _ci/ci.sh --quick --strict --role A8
通过 9　失败 0　跳过 4（其中未验证 0）          → 退出 0（视觉回归被 --quick 关掉，不算未验证）
$ ROLE=A8 bash _ci/ci.sh --strict（机器没 JDK）
✗ 严格模式：有 3 条检查因环境缺件而未验证，不算通过 → 退出 1
```

## 4. 报告

```text
build/ci/report.txt    G0 原始输出（已去颜色）
build/ci/report.json   {when, commit, branch, role, range, mode, strict,
                        exit_code, duration_ms, checks[], counts{pass,fail,skip}}
```

`checks[]` 每项是 `{mark, text, section, status}`，`status ∈ pass|fail|skip`。
`build/` 在 `.gitignore` 里，报告不进版本库，由 CI 当 artifact 上传（保留 14 天）。

## 5. 三目标现状（诚实版）

| 目标 | 状态 | 依据 |
|---|---|---|
| `jvm` | ✅ 门禁强制 | `compileKotlinJvm`，`_ci/kmp-target-check.sh` |
| `iosArm64` | ✅ 门禁强制 | `compileKotlinIosArm64`，本机 macOS 可编 klib |
| `ohosArm64` | ⛔ 不在门禁里 | 上游 Kotlin 无此目标；见 §6 |

这不是「忘了接」，是 ADR-010 明确取舍：主构建锁在上游 Kotlin（当前 2.4.10），
鸿蒙目标由 T-0601 用 CPF-KMP-CMP 工具链在独立 lane 验证。三条理由：

1. **上游没有这个目标**。KGP 2.4.10 里搜不到 `ohosArm64`（`unzip -p … | grep -i ohos` 为空），
   `gradle/ohos-target.gradle.kts` 的反射探测会直接抛 `GradleException` 而不是静默跳过。
2. **换工具链的代价是全项目降级**。CPF 工具链基于上游 2.2.21，社区验证组合是 Gradle 8.14.1，
   而本仓库是 Gradle 9.7.0 + Kotlin 2.4.10。为了一个目标把三端主构建退回 2.2.21，
   收益是「CI 表格好看」，成本是全部核心模块重过一遍编译与测试——不划算。
3. **没有 OHOS SDK 就没法真验**。`gradle/ohos-target.gradle.kts` 需要的
   `~/ohos-sdk` / `$DEVECO_SDK_HOME` 在本机都不存在。装 SDK 是 T-0601 的活。

### 5.1 T-0601 接鸿蒙时的入口

```bash
# 1) 按 docs/handoff/kmp-scaffold.md §5.2 换工具链、开仓、置 ohos.enabled=true
# 2) 编 klib
./gradlew --console=plain -Pohos.enabled=true :core:model:compileKotlinOhosArm64
```

`.github/workflows/ci.yml` 里的 `ohos` job 已经写好（自托管 macOS/HarmonyOS 机器、
`runs-on: [self-hosted, ohos]`），由仓库变量 `OHOS_RUNNER=true` 打开。
在 T-0601 提供机器之前它不跑——这是「定义好了、未启用」，不是「已通过」。

## 6. 远端流水线现状

`.github/workflows/ci.yml` 是**可移植的流水线定义**，不是正在跑的远端流水线。原因：

- **主远端是 Gitee**，不是 GitHub；Gitee Go 的机器是 Linux 容器，
  编不了 `iosArm64`（Kotlin/Native 交叉编译 Apple 目标要求 macOS 宿主），
  而首发平台是 iPad，门禁必须包含 iOS。
- **Gitee Go 需要在仓库设置里手工开通**（网页控制台），且免费额度有限；
  在作者本人只能远程看 Gitee 的前提下，开通与排障都不方便。
- 仓库里没有任何常驻 macOS runner，自托管要先有一台机器长期在线。

所以当前的分工是：**门禁在提交时本地跑（`_ci/ci.sh`），报告进 `build/`，结论写进
`agents/status.yaml` 与 `docs/PROGRESS.md`，随提交推到 Gitee**。远端能看到的是
「最后一次门禁结论 + 卡的状态」，不是实时构建状态。

接上远端 runner 之后要改的只有三处：`.github/workflows/ci.yml`（或 Gitee Go 的
`.workflow/*.yml`）、`ROLE` 从哪注入、报告传到哪里。门禁脚本一行不用动。

## 7. 已知缺口

- **没有远端 runner**：本机是唯一执行点，人不在机器前就不会有构建。
- **本地 G0 默认范围已修**：此前 `BASE=main` 在直接提交到 `main` 后会让边界/规模检查读到
  空 diff；现在本地缺省检查最近一笔业务提交，见 §2。`_ci/ci.sh` 本地调用仍需显式 `--range`
  才会得到同样的真实范围（它按 CI 语义运行）。
- **`ohosArm64` 未验证**：见 §5，归 T-0601。
- **pre-push 钩子没挂门禁**：`bin/hooks` 里只有 `post-commit`（推 Gitee），
  推送前不跑 `_ci/ci.sh`。原因是 pre-push 拿不到「这次是哪个角色在提交」，
  强行默认一个角色等于让边界检查变成摆设。等 CI 注入 `ROLE` 之后再挂。
- **G0 的静态检查/单元测试/构建三条仍是 skip**：仓库没有 Makefile，这几条走 Gradle 任务
  但还没接进 G0，属 T-0404 的集成打表范围。
- **报告里 `section` 恒为 null**：G0 各段只有注释没有打印段标题，`ci.sh` 的解析器按
  `── N. 标题 ──` 匹配，所以拿不到分组。要不要给 G0 加段标题是观感问题，暂不动。
