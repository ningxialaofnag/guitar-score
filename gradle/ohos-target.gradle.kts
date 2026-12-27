// 仅供 ohos.enabled=true 时由各 core 模块 apply 的脚本。
//
// 为什么单独放一个脚本：标准 Kotlin 插件没有 ohosArm64()，直接写进每个模块的
// build.gradle.kts 会让默认构建在配置阶段就失败。开关关闭时本文件根本不会被加载，
// 所以 jvm + ios 永远可编。
//
// 打开开关前必须换成带 OHOS 目标的 Kotlin 工具链（CPF-KMP-CMP，2.2.21-1.2.0），
// 否则这里会给出明确报错而不是一个含糊的 unresolved reference。
// 步骤：docs/handoff/kmp-scaffold.md「鸿蒙接入」。

val kotlinExtension = project.extensions.getByName("kotlin")

val ohosArm64Factory = kotlinExtension.javaClass.methods.firstOrNull { method ->
    method.name == "ohosArm64" && method.parameterCount == 0
} ?: throw GradleException(
    """
    |ohos.enabled=true，但当前 Kotlin 插件没有 ohosArm64() 这个目标。
    |
    |标准 org.jetbrains.kotlin.multiplatform 不支持 OHOS；鸿蒙目标由 CPF-KMP-CMP 社区
    |维护的 Kotlin 工具链提供（基于上游 2.2.21，Maven 版本号 2.2.21-1.2.0）。
    |要真正打开开关，请按 docs/handoff/kmp-scaffold.md 完成三步：
    |  1. gradle/libs.versions.toml: kotlin = "2.2.21-1.2.0"
    |  2. settings.gradle.kts: 在 pluginManagement 最前启用 CPF Maven 仓
    |  3. 确认 JDK 17 + OHOS SDK 已装（ohosArm64 需要 OpenHarmony 的 LLVM/sysroot）
    |改回 ohos.enabled=false 即可恢复默认的 jvm + ios 构建。
    """.trimMargin()
)

val ohosTarget = ohosArm64Factory.invoke(kotlinExtension)
project.logger.lifecycle("  ohosArm64 目标已启用：${project.path} → ${ohosTarget::class.java.simpleName}")
