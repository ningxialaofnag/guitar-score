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
    ":core:llmomr",
    ":core:recognition",
)

// L7 渲染层（T-0303 / A4）：三端共享的 Compose Multiplatform 看谱界面与 Renderer 实现。
// T-0305 的指法编辑面板（只读投影 + 回调）也在这里，仍不依赖 :core:fingering。
// core/ 必须零平台依赖，所以渲染不在 core/layout 里做；ui 是 core 之上的展示层，
// 只依赖 :contracts（Renderer/LayoutResult/Glyph）与 :core:layout（LayoutResult 实现），
// 不依赖 :core:semantic（渲染层拿不到时间轴，F-04 就从结构上不可能违反）。
include(":ui")

// 桌面预览宿主：唯一允许把 MusicXML → Score → Timeline → Layout 全链路串起来的地方。
// 它是开发用的可执行程序，不是业务模块；:ui 本身对 :core:semantic/:core:musicxml 零依赖。
include(":ui:preview")

// T-0206：命令行谱务工具 `score-lint`（批量求解 / 导出 / 打表）。
// 它和 :ui:preview 一样是**开发与验收用的可执行程序**，不是业务模块：所以允许它同时
// 依赖 musicxml/semantic/fingering/theory，把全链路串起来；core/ 的依赖方向表不变。
include(":tools:score-lint")

// 大模型识谱主链路的可执行入口（纯 JVM 装配层；产品 iOS/Android 共用 :core:llmomr）。
include(":tools:llm-omr")

// v2.1 识别新链路的纯 JVM 宿主入口：解码 PDF/PNG/JPEG，调用 :core:recognition 的纯 KMP S1。
// 平台能力（PDF 渲染、图片解码、文件写回）只允许在这里，不进入 core/recognition。
include(":tools:recognition-cli")

// T-0507：真实 ONNX Runtime 的 JVM 侧适配器与真实模型端到端验证（纯 JVM 验证模块，
// 不是业务模块；core/ 必须零平台依赖，所以 onnxruntime 依赖只在这里出现）。
include(":tools:omr-onnx")

// T-0008：20 页准确率语料的真值导出与真实模型评测（纯 JVM 验证模块，不是业务模块）。
// 真值从 MusicXML 导出 TSV、识别结果由真实 ONNX 管线导出 TSV，对比脚本在
// tools/omr-corpus/compare.py；core/ 的依赖方向表不变。
include(":tools:omr-corpus")

// T-0303：iPad 应用外壳（A4）。与 :ui:preview、:tools:score-lint 同性质——**装配层**：
// 把 MusicXML → Timeline → 求解指法 → 排版 → 看谱 全链路串起来，并产出 iOS framework。
// :ui 的依赖表不变（它仍然看不见 semantic/musicxml）；jvm 目标只用于跑外壳的单元测试。
include(":ios:app")

// T-0303 安卓外壳入口：只放 Activity/Manifest/Assets；共享 UI 与业务在 :ios:app
// 的 Android 目标（历史模块名，源码结构见 docs/handoff/android-shell.md）。
include(":android:app")

// 避免与共享模块 :ios:app（项目名 app）同名：AGP 9 的跨模块资源依赖按项目名关联，
// 两个 app 会让 processDebugResources 依赖到自己。
project(":android:app").name = "androidApp"
