import org.gradle.api.artifacts.ModuleDependency
import org.gradle.api.artifacts.ProjectDependency

// 根构建：只做三件事——声明 Kotlin 插件（不应用）、统一坐标、把关 core/ 依赖方向。
// 平台外壳（android/ ios/ ohos/）是后续波次的事，这里不引入任何平台插件。

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    // :tools:score-lint 是纯 JVM 命令行程序（不是 KMP 模块）；根这里只声明版本。
    alias(libs.plugins.kotlin.jvm) apply false
    // :ui 与 :ui:preview 用；根这里只声明版本，不应用。
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
    // T-0303 安卓外壳：应用入口用 com.android.application，KMP 库模块用
    // com.android.kotlin.multiplatform.library（AGP 9 的 Android-KMP 插件）。
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kmp.library) apply false
}

allprojects {
    group = "com.guitarscore"
    version = "0.1.0-SNAPSHOT"
}

// ── core/ 依赖方向（F-05 / docs/architecture.md 三条切线原则）─────────────
// 上层可依赖下层，下层不许反向依赖。新增模块或依赖时必须同步改这张表。
//
// T-0004：`:contracts` 是编译后的契约模块（contracts/idl）。它依赖 core:model
// 只为 contracts/bridge 的 DTO ↔ 值对象映射；因此 core:model 的允许列表保持为空，
// core:model → contracts 会被本任务拦下（否则 contracts → core:model 成环）。
// 其余八个模块各自显式依赖 :contracts；除这条边外没有放宽任何规则。
val coreModuleDependencies: Map<String, Set<String>> = mapOf(
    "core:model" to emptySet(),
    "core:theory" to setOf("contracts", "core:model"),
    "core:semantic" to setOf("contracts", "core:model"),
    "core:fingering" to setOf("contracts", "core:model", "core:theory", "core:righthand"),
    // righthand 只吃数据模型，不反向依赖 fingering —— 右手分配是左手的后置 pass，
    // 方向固定为 fingering → righthand，不会互相锁死（T-0204 定）。
    "core:righthand" to setOf("contracts", "core:model"),
    "core:layout" to setOf("contracts", "core:model"),
    "core:audio" to setOf("contracts", "core:model"),
    "core:musicxml" to setOf("contracts", "core:model"),
    "core:omr" to setOf("contracts", "core:model"),
    "core:llmomr" to setOf("contracts", "core:model", "core:musicxml"),
    // v2.1 新识别链路：纯 KMP；网络/文件/PDF 在宿主。v65 S5 Phase C 的候选 Score
    // 必须交给未改动的共享乐理校验器 core:semantic，因此新增这一条同层纯 KMP 依赖。
    "core:recognition" to setOf("contracts", "core:model", "core:semantic"),
)

// core/ 允许的第三方依赖：Multiplatform 的基础库。平台专属库永远不放行。
val allowedLibraryGroupPrefixes = listOf(
    "org.jetbrains.kotlin",
    "org.jetbrains.kotlinx",
)

val platformLibraryGroupPrefixes = listOf(
    "android",
    "androidx",
    "com.android",
    "com.google.android",
    "okhttp3",
    "com.squareup.okhttp3",
    "io.reactivex",
)

tasks.register("checkCoreDependencies") {
    group = "verification"
    description = "校验 core/ 九模块的项目依赖方向与平台库禁令"

    doLast {
        val problems = mutableListOf<String>()

        coreModuleDependencies.forEach { (modulePath, allowed) ->
            val target = project(":$modulePath")
            val projectDeps = sortedSetOf<String>()
            val libraryDeps = sortedSetOf<String>()

            // 只看源集自己声明的依赖配置。KMP 会生成
            // swiftPMDependenciesForLockFilesMetadataClasspathDependencies 这类聚合配置，
            // 它天然包含全工程的项目依赖，算进来会误报。
            val relevantSuffixes = listOf("Api", "Implementation", "CompileOnly", "RuntimeOnly")
            target.configurations.forEach { configuration ->
                if (relevantSuffixes.none { configuration.name.endsWith(it) }) return@forEach
                configuration.dependencies.forEach { dependency ->
                    when (dependency) {
                        is ProjectDependency -> projectDeps += dependency.path.removePrefix(":")
                        is ModuleDependency -> dependency.group?.let { libraryDeps += "$it:${dependency.name}" }
                    }
                }
            }

            projectDeps.forEach { dependency ->
                if (dependency == modulePath) {
                    problems += "$modulePath 依赖了自己"
                } else if (dependency !in allowed) {
                    problems += "$modulePath → $dependency 不在允许列表 ${allowed.sorted()} 里（禁止反向/越层依赖）"
                }
            }

            libraryDeps.forEach { coordinate ->
                val group = coordinate.substringBefore(':')
                when {
                    platformLibraryGroupPrefixes.any { group == it || group.startsWith("$it.") } ->
                        problems += "$modulePath 引入了平台专属库 $coordinate（core/ 必须零平台依赖）"
                    allowedLibraryGroupPrefixes.none { group == it || group.startsWith("$it.") } ->
                        problems += "$modulePath 引入了未登记的外部库 $coordinate；先更新 docs/deps.md 与允许列表"
                }
            }

            if (projectDeps.isNotEmpty() || libraryDeps.isNotEmpty()) {
                logger.lifecycle(
                    "  ${modulePath.padEnd(18)} 项目依赖=${projectDeps.sorted()} 外部库=${libraryDeps.sorted()}"
                )
            }
        }

        if (problems.isNotEmpty()) {
            throw GradleException(
                buildString {
                    appendLine("core/ 依赖边界检查未通过：")
                    problems.forEach { appendLine("  ✗ $it") }
                }
            )
        }
        logger.lifecycle("✓ core/ 依赖方向与平台库禁令检查通过（九模块）")
    }
}
