// 古典吉他智能谱务系统 —— 根设置
// 一套 Kotlin 业务核心，三套平台外壳：core/ 九模块对 jvm / iosArm64 / iosSimulatorArm64
// 编译；ohosArm64 由 gradle.properties 的 ohos.enabled 开关单独处理（默认关闭）。
// 鸿蒙接入步骤见 docs/handoff/kmp-scaffold.md。

pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
        // 接入鸿蒙（ohos.enabled=true）时，把 CPF-KMP-CMP 社区仓放在最前，
        // 它发布带 ohosArm64() 的 Kotlin 工具链（2.2.21-1.2.0）。
        // maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/")
        // maven("https://maven.eazytec-cloud.com/nexus/content/groups/harmonyos")
    }
}

dependencyResolutionManagement {
    // 依赖来源以本文件为准，但不用 FAIL_ON_PROJECT_REPOS：开发机上的
    // ~/.gradle/init.d/cn-mirrors.gradle 会给每个 project 注入镜像仓库，FAIL 模式
    // 会直接让本地构建失败。PREFER_PROJECT 允许这类本地注入；纯净 CI 上没有注入，
    // 下面的 google()/mavenCentral() 就是唯一来源。
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "guitar-score"

// 契约模块：contracts/idl 与 contracts/test 直接作为源码目录编译（不搬家）。
// 契约 DTO ↔ core/model 值对象的映射在 contracts/bridge，见 contracts/README.md §7.1。
include(":contracts")

// 业务核心九模块，依赖方向由根任务 checkCoreDependencies 强制（见 build.gradle.kts）。
include(
    ":core:model",
    ":core:theory",
    ":core:semantic",
    ":core:fingering",
    ":core:righthand",
    ":core:layout",
    ":core:audio",
    ":core:musicxml",
    ":core:omr",
)
