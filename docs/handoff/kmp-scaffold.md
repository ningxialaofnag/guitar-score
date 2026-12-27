# KMP 工程骨架与 CI（T-0004）

> 交接对象：A4（三端外壳）、A0（契约 / 目录所有权）、A8 后续卡。
> 本文只管 `core/` 的构建骨架与 CI；`android/`、`ios/`、`ohos/` 的 UI 外壳属 A4。
> 落盘时间：2026-12-14。所有结论都在本机实际跑过，文末「踩坑记录」只写真正踩到的坑。

## 0. 一句话结论

`core/` 九个模块已经是一套真正能编的 KMP 工程：**九模块的 jvm 与 iosArm64 全部编译通过**，`core/model` 的 iosSimulatorArm64 也编过，iosArm64 还能链出静态 `CoreModel.framework`；`ohosArm64` 默认关闭，打开开关时若工具链不对会给出明确报错，而不是一个含糊的 unresolved reference。

## 1. 真实运行结果（证据）

验证环境：macOS 27.0.1（aarch64）、Xcode 27.2 (27B52)、JDK 17.0.21.1 / 21.0.2、Gradle 9.7.0、Kotlin 2.4.10。

| 命令 | 结果 | 说明 |
|---|---|---|
| `./gradlew :core:model:compileKotlinJvm` | ✅ BUILD SUCCESSFUL | |
| `./gradlew :core:model:compileKotlinIosArm64` | ✅ BUILD SUCCESSFUL | 首次会下载 Kotlin/Native（LLVM 21 + sysroot） |
| `./gradlew :core:model:compileKotlinIosSimulatorArm64` | ✅ BUILD SUCCESSFUL | 模拟器目标也编过 |
| `./gradlew :core:model:linkDebugFrameworkIosArm64` | ✅ BUILD SUCCESSFUL | 产出 `core/model/build/bin/iosArm64/debugFramework/CoreModel.framework` |
| `./gradlew :core:model:jvmTest` | ✅ 10 tests / 0 failures | Pitch 5 + Tuning 5 |
| `./gradlew checkCoreDependencies` | ✅ 九模块依赖方向与平台库检查通过 | 负向测试见 §4 |
| `./gradlew compileKotlinJvm` / `compileKotlinIosArm64` | ✅ 九模块全过 | |
| `bash _ci/kmp-target-check.sh` | ✅ 退出 0 | jvm + iosArm64 |
| `KMP_MODULE=all bash _ci/kmp-target-check.sh` | ✅ 退出 0 | 九模块 × 两目标 |

关键输出（节选）：

```text
$ ./gradlew :core:model:compileKotlinJvm
> Task :core:model:compileKotlinJvm
BUILD SUCCESSFUL in 4s

$ ./gradlew :core:model:compileKotlinIosArm64
> Task :core:model:downloadKotlinNativeDistribution
Kotlin/Native bundle directory /Users/kevin/.konan/kotlin-native-prebuilt-macos-aarch64-2.4.10 ...
Downloading dependency .../llvm/21-aarch64-macos/llvm-21-aarch64-macos-essentials-97.tar.gz
Done.
> Task :core:model:compileKotlinIosArm64
BUILD SUCCESSFUL in 28s

$ ./gradlew :core:model:linkDebugFrameworkIosArm64
> Task :core:model:linkDebugFrameworkIosArm64
BUILD SUCCESSFUL in 7s

$ lipo -info core/model/build/bin/iosArm64/debugFramework/CoreModel.framework/CoreModel
Non-fat file: .../CoreModel is architecture: arm64

$ ./gradlew :core:model:jvmTest
BUILD SUCCESSFUL in 7s
# build/test-results/jvmTest/*.xml：tests="5" failures="0" ×2

$ ./gradlew checkCoreDependencies
  core:model         项目依赖=[] 外部库=[org.jetbrains.kotlin:kotlin-test]
  core:theory        项目依赖=[core:model] 外部库=[]
  core:fingering     项目依赖=[core:model, core:theory] 外部库=[]
  ...
✓ core/ 依赖方向与平台库禁令检查通过（九模块）
```

> 本机 `java` 不在 PATH 上。直接跑 `./gradlew` 前先 `export JAVA_HOME=$(bash _ci/jdk-home.sh)`；CI 脚本内部会自己找。

## 2. 目录结构

```text
guitar-score/
├── settings.gradle.kts          # 九模块 include；仓库只在这里定
├── build.gradle.kts             # 根构建 + checkCoreDependencies（依赖方向/平台库门）
├── gradle.properties            # Gradle/Kotlin 参数 + ohos.enabled 开关
├── gradlew / gradlew.bat        # Gradle 9.7.0 Wrapper
├── gradle/
│   ├── libs.versions.toml       # 版本目录（目前只有一个 kotlin 版本 + 插件）
│   ├── ohos-target.gradle.kts   # 仅 ohos.enabled=true 时被 apply 的鸿蒙目标守卫
│   └── wrapper/gradle-wrapper.{jar,properties}
├── core/
│   ├── model/       build.gradle.kts + src/{commonMain,commonTest}/kotlin/com/guitarscore/core/model/
│   ├── theory/      build.gradle.kts + src/commonMain/.../theory/Placeholder.kt
│   ├── semantic/    ...（同上，各自独立包名）
│   ├── fingering/
│   ├── righthand/
│   ├── layout/
│   ├── audio/
│   ├── musicxml/
│   └── omr/
├── _ci/
│   ├── g0.sh                    # 新接入：2b KMP 目标编译；依赖方向改走 Gradle 任务
│   ├── check_boundary.py        # 未改动
│   ├── jdk-home.sh              # 新增：JDK 17+ 探测（两个脚本共用）
│   └── kmp-target-check.sh      # 新增：jvm + iosArm64 编译门
└── docs/handoff/kmp-scaffold.md # 本文
```

包名统一为 `com.guitarscore.core.<模块名>`；模块坐标 `:core:<模块名>`。

## 3. 工具链与版本

| 项 | 版本 / 要求 | 备注 |
|---|---|---|
| Gradle | 9.7.0（Wrapper 钉死） | 9.7 对 2.4.10 会打 “incompatible with Gradle 10” 警告，升级 Gradle 10 前要先升 Kotlin |
| Kotlin | 2.4.10 | 在 `gradle/libs.versions.toml` 单点改 |
| Kotlin/Native | prebuilt macos-aarch64-2.4.10 | 首次自动下载到 `~/.konan`，本机已缓存 |
| JDK | 17+（本机 17.0.21.1 与 21.0.2 都验证过） | `jvm { compilerOptions { jvmTarget = JVM_17 } }`，不用 toolchain、不需要装第二个 JDK |
| Xcode | 完整 Xcode（本机 27.2） | 只影响链接；编 klib 不需要 |
| 宿主 | macOS Apple Silicon | Kotlin/Native 只允许 macOS 产出 Apple 最终二进制 |

升级 Kotlin 的流程：改 `libs.versions.toml` → `bash _ci/kmp-target-check.sh` → 至少再跑一次 `linkDebugFrameworkIosArm64`（链接才会暴露 Xcode SDK 兼容问题）。

## 4. 九模块、依赖方向与最小代码

| 模块 | 允许依赖 | 现状 |
|---|---|---|
| `core:model` | 无 | `Pitch`、`Tuning`（可编译、有 10 个测试） |
| `core:theory` | model | `internal object Placeholder` |
| `core:semantic` | model | 同上 |
| `core:fingering` | model + theory | 同上 |
| `core:righthand` | model（**仅 model**） | 同上 |
| `core:layout` | model | 同上 |
| `core:audio` | model | 同上 |
| `core:musicxml` | model | 同上 |
| `core:omr` | model | 同上 |

`righthand` 卡面没有给依赖方向，这里取最小集只依赖 `model`：右手分配与 `fingering` 的耦合留到 T-0204 再定，提前绑死会让 A1 两条线互相锁死。

依赖纪律由根任务 **`checkCoreDependencies`** 机器化（`build.gradle.kts`）：

- 项目依赖必须命中上表；反向、越层、自依赖都红；
- 外部库只放行 `org.jetbrains.kotlin.*` 与 `org.jetbrains.kotlinx.*`，`android*` / `androidx*` / `okhttp*` 等平台库直接红；
- 其它未登记外部库也红（先补 `docs/deps.md` 再改允许列表）。

负向测试（已实际跑过，随后还原）：

```text
# 临时给 core:model 加 api(project(":core:layout"))
> core/ 依赖边界检查未通过：
    ✗ core:model → core:layout 不在允许列表 [] 里（禁止反向/越层依赖）
BUILD FAILED
```

`core/` 目前的外部依赖只有 Kotlin 标准库与 `kotlin-test`（均 Apache-2.0），没有引入任何 GPL/AGPL 组件。

## 5. 鸿蒙（ohos）开关

### 5.1 为什么默认关闭

`ohosArm64` / `ohosX64` **不是** 上游 Kotlin 的目标：Kotlin 官方 [Kotlin/Native supported targets and hosts](https://kotlinlang.org/docs/native-target-support.html) 的 Tier 1/2/3 列表里没有 OHOS。标准 `org.jetbrains.kotlin.multiplatform` 插件里写 `ohosArm64()` 会直接配置失败，所以：

- `gradle.properties` 里 `ohos.enabled=false`（默认）；
- 关闭时各模块只声明 `jvm()` / `iosArm64()` / `iosSimulatorArm64()`，构建完全正常；
- 打开时各模块 apply `gradle/ohos-target.gradle.kts`，该脚本反射探测当前 Kotlin 插件是否提供 `ohosArm64()`：
  - 有 → 创建目标；
  - 没有 → 立刻抛 `GradleException`，并打印下面三步，**不会变成无声的 no-op**。

> 探测方式是反射成员函数（上游的 `iosArm64()` 就是 `KotlinMultiplatformExtension` 的成员，CPF 分支大概率同样处理）。如果 CPF 最终以**扩展函数**提供，反射会探测不到：把 `gradle/ohos-target.gradle.kts` 里那三行替换成直接调用 `kotlin { ohosArm64() }` 即可（只有这一处改动）。

已实测打开开关的报错信息：

```text
$ ./gradlew -Pohos.enabled=true :core:model:tasks
ohos.enabled=true，但当前 Kotlin 插件没有 ohosArm64() 这个目标。
标准 org.jetbrains.kotlin.multiplatform 不支持 OHOS；鸿蒙目标由 CPF-KMP-CMP 社区
维护的 Kotlin 工具链提供（基于上游 2.2.21，Maven 版本号 2.2.21-1.2.0）。
...
```

### 5.2 接鸿蒙时改哪几行

1. `gradle/libs.versions.toml`：

   ```toml
   kotlin = "2.2.21-1.2.0"   # CPF-KMP-CMP 工具链版本，不是上游 2.2.21
   ```

2. `settings.gradle.kts` 的 `pluginManagement.repositories` 里，把这两行放到 `gradlePluginPortal()` **之前**并取消注释（社区文档给出的仓；接入时先复核一次）：

   ```kotlin
   maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/")
   maven("https://maven.eazytec-cloud.com/nexus/content/groups/harmonyos")
   ```

   用于 CMP/ohos 变体依赖时，还要在 `dependencyResolutionManagement.repositories` 里加同样两项。

3. `gradle.properties`：

   ```properties
   ohos.enabled=true
   ```

4. 工具链环境：JDK 17 + OpenHarmony SDK（含 OHOS LLVM/sysroot）。社区示例的验证组合是 **Gradle 8.14.1 + Kotlin 2.2.21-1.2.0**；本工程的 Gradle 9.7.0 与该工具链组合**未验证**，接鸿蒙时建议单独分支，先把 Wrapper 降到 8.14.1，或等 CPF 迁移到 Kotlin 2.4（见 [CPF issue #351](https://atomgit.com/CPF-KMP-CMP/kotlin/issues/351)）。

5. 编译（target 名由插件提供，任务名按 KMP 命名规则推导）：

   ```bash
   ./gradlew :core:model:compileKotlinOhosArm64
   ./gradlew tasks --all | grep -i ohos   # 确认实际任务名
   ```

对应的源码集目录是 `core/<模块>/src/ohosArm64Main/kotlin/`；`commonMain` 无需改动。

### 5.3 依据（外链，接入前复核）

- Kotlin 官方目标支持列表（不含 OHOS）：<https://kotlinlang.org/docs/native-target-support.html>
- CPF-KMP-CMP 的 Kotlin 分支（上游 2.2.21 + OHOS 目标）：<https://atomgit.com/CPF-KMP-CMP/kotlin>
- CPF-KMP-CMP 文档仓（快速开始 / Gradle 插件手册）：<https://atomgit.com/CPF-KMP-CMP/docs>
- 华为开发者文章，`ohosArm64 { }` / `ohosX64 { }` 的 DSL 示例：<https://developer.huawei.com/consumer/cn/blog/topic/03216747381910075>

> 这些都是社区（OpenHarmony SIG 生态）资料，版本号、仓库地址变化很快；正式接鸿蒙时以当时 CPF 文档为准，并把选定的版本写回本文件。

### 5.4 风险

- **上游降级**：引入 2.2.21 工具链意味着放弃 2.4.10 的编译器改进，且这套版本要重新过一遍 jvm/ios 全目标。按流程应走 RFC 并与 A0 对齐。
- **Gradle 版本锁**：社区验证组合是 Gradle 8.14.1；本工程的 9.7.0 需要实际验证，不能假设兼容。
- **CMP 鸿蒙分支**：架构文档已标注其仍在演进（`docs/architecture.md` 三端边界），外壳层（A4）要另做 POC。

## 6. iOS 工具链要求

- macOS（Apple Silicon 已验证），Kotlin/Native 的 Apple 最终二进制只能在 macOS 宿主构建；
- 完整 Xcode（本机 27.2），`xcodebuild -version` 可用；Kotlin/Native 自己下载 LLVM/sysroot 到 `~/.konan`，不依赖 Xcode 的 LLVM；
- 编译 klib 不要求签名；链接 framework 也不要求签名（静态 framework，`isStatic = true`）；
- 首次 iOS 构建需要联网下载 Kotlin/Native（约几百 MB，一次性）；
- 升级 Xcode 后必须重跑 `linkDebugFrameworkIosArm64`：klib 能编不代表链接能过，SDK 差异只在链接阶段暴露；
- 按 Kotlin 官方说明，`iosArm64` 与 `iosSimulatorArm64` 都属 Tier 1；模拟器测试只能在 macOS ARM64 宿主上跑，真机测试要接设备。CI 若放在 Linux，只能出 klib，出不了 Apple 最终二进制。

产出位置：`core/model/build/bin/iosArm64/debugFramework/CoreModel.framework`（各模块 `baseName` 为 `Core` + 模块名首字母大写，如 `CoreModel`、`CoreFingering`）。

## 7. CI 接入

### `_ci/kmp-target-check.sh`（新增）

- 默认模块 `:core:model`，依次跑 `compileKotlinJvm` 与 `compileKotlinIosArm64`；
- 任一失败退出 1；找不到 JDK 17+ / `gradlew` 退出 2（由调用方决定 skip 还是报错）；
- `KMP_MODULE=all` 跑九模块（根任务选择器 `compileKotlinJvm` / `compileKotlinIosArm64`）；
- JDK 探测抽到 `_ci/jdk-home.sh`：`JAVA_HOME` → PATH → `~/tools/jdk*` → `/Library/Java/JavaVirtualMachines` → Homebrew → Android Studio JBR，要求大版本 ≥ 17。

### `_ci/g0.sh`（改了两处，原有检查全部保留）

1. 新增 **2b. KMP 目标编译**：调用 `_ci/kmp-target-check.sh`，退出 0 记 ✓，退出 2 记 skip（明示“未验证，不算通过”），其它记 ✗。
2. **依赖方向**：没有 Makefile 时不再只写“未实现”，改为在 JDK 可用时跑 `./gradlew checkCoreDependencies`；`make deps` 存在时仍优先用 Makefile。
3. 未动的四条：写权边界 `check_boundary.py`、平台依赖 grep、契约快照、提交信息/规模等其余门禁一字未改。

> 当前 `ROLE=A8 bash _ci/g0.sh` 的实测结果是 **KMP ✓、依赖方向 ✓、平台依赖 ✓**；写权边界 ✗、契约快照 ✗。原因与本次代码无关：
> - 写权边界：`agents/roster.yaml` 里 A8 的写权只有 `tools/lint-deps/ tools/golden-build/ .github/ _ci/ bin/ agents/`，本卡的根构建文件、`gradle/`、`core/*/build.gradle.kts`、`core/*/src`、`docs/handoff/` 都不在其中。合并前需要 A0/主控更新 roster 的目录所有权（A8 有 `agents/` 写权，但本卡被明确要求不改 `agents/`），否则这条门禁必然红。
> - 契约快照：A0 正在并行落 `contracts/idl`、`contracts/test`，这些未提交文件让 `contracts/.snapshot` 对不上；与本卡改动无关。

另外：仓库还没有 Makefile，`lint/test/deps/build` 的 make 分支仍走 skip；**不要用 `./gradlew build` 当 CI 入口**——它会把 native 测试链接/模拟器任务一起拖进来，目前 CI 只跑明确列出的任务。

## 8. 踩坑记录

1. **本机 Gradle init 脚本与仓库模式冲突**：`~/.gradle/init.d/cn-mirrors.gradle` 会给每个 project 注入镜像仓库，`settings.gradle.kts` 用 `FAIL_ON_PROJECT_REPOS` 会让所有人本地构建直接失败。改成 `PREFER_PROJECT`（本地镜像优先；纯净 CI 上以 settings 里的 `google()`/`mavenCentral()` 为准），并把这个取舍写进注释。
2. **Gradle Wrapper 生成时 URL 校验失败**：本机网络策略下 `services.gradle.org` 的探测请求不过，`gradle wrapper` 报 "Test of distribution url ... failed"。用 `--no-validate-url` 生成后删掉生成的 `validateDistributionUrl=false`；本机已有 9.7.0 缓存，`./gradlew` 不重新下载。新机器首次拉 Wrapper 若超时，可调 `networkTimeout` 或改用内网镜像。
3. **版本目录访问器命名**：`kotlin-multiplatform` 这个 alias 的访问器是 `libs.plugins.kotlin.multiplatform`（连字符变点），不是 `libs.plugins.kotlinMultiplatform`。
4. **KMP 聚合配置误报**：`configurations` 里有个 `swiftPMDependenciesForLockFilesMetadataClasspathDependencies`，它天然包含全工程的项目依赖。依赖检查只看 `*Api/*Implementation/*CompileOnly/*RuntimeOnly` 源集配置，否则会误报“audio 依赖了所有模块”。
5. **macOS 自带 bash 3.2 的变量名解析**：`echo "$label：..."` 会把全角冒号的首字节并进变量名，`set -u` 下报 `label�: unbound variable`。所有变量后紧跟中文标点时写成 `${label}`。
6. **`jvmToolchain(17)` 会额外要求一个 JDK 17**：本机有 17 也有 21，但 CI 机器不一定。改为 `jvm { compilerOptions { jvmTarget = JVM_17 } }`：跑 Gradle 的 JDK 只要 ≥ 17，字节码固定 17，不触发 toolchain 下载。
7. **Kotlin 2.x 会在仓库根建 `.kotlin/`**：目前只有空的 `sessions/` 目录（git 不跟踪空目录）。根 `.gitignore` 不归本卡维护，建议 A0 补一行 `.kotlin/`。
8. **JDK 选择**：`_ci/jdk-home.sh` 按 glob 顺序会先命中 `jdk-21.0.2.jdk`，所以 CI 实际用 JDK 21 跑；17 也验证过。两者构建产物一致（jvmTarget 17）。

## 9. 交接注意 / 已知缺口

- **Compose Multiplatform 尚未引入**：它属于 `android/ ios/ ohos/` 外壳（A4），`core/` 必须保持零平台依赖。外壳落地时在各自模块加 CMP 插件与 iOS framework 集成，不要把 UI 依赖带进 `core/`。
- **没有 `androidTarget()`**：目前 `jvm()` 产物可被 Android 直接使用；等 A4 的 Gradle 模块出现，再加 AGP + `androidTarget()`，并在 `settings.gradle.kts` 的 `google()` 仓已就位的前提下接。
- **framework 给九个模块都声明了**：真实 App 集成时再决定哪些 core 模块需要单独出 framework（都静态链进一个 App 通常没问题，但要盯重复符号与体积）。
- **测试只有 `core/model`**：其余模块是 `Placeholder` 空包，等各自任务卡补实现与测试。
- **`righthand` 依赖取最小集**，T-0204 时按需再改 `build.gradle.kts` 与根检查表（两处要同步改）。
- 本卡未执行 `git commit` / `git push`；改动文件清单见提交前 `git status`。
