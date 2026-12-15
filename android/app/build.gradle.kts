import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File

/*
 * 安卓应用入口（T-0303）：只放 Activity、Manifest 与随包 assets。
 *
 * 共享的曲库/看谱/编辑/校准界面与平台 actual 在 `:ios:app` 的 Android 目标里
 * （模块名是历史原因，A4 的外壳代码只有一份）；本模块把 Activity 作为 Compose
 * 宿主，用 `com.android.application` 打包 APK。
 *
 * 依赖：`androidx.activity:activity-compose` + Compose Multiplatform 的 Android 产物；
 * 与 iOS 使用同一套 :ui / core 代码。
 */
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.guitarscore.app.android"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.guitarscore.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

}

dependencies {
    implementation(project(":ios:app"))
    implementation(libs.androidx.activity.compose)
    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.ui)
}

/**
 * 把黄金集 MusicXML（随包只读）同步到 assets/Scores；由 Variant API 注册为生成资产，
 * 不把第二份曲谱提交进仓库，也避开 AGP 9 对 SourceSet 里 Provider 的限制。
 */
abstract class SyncAndroidScores : DefaultTask() {
    @get:InputDirectory
    abstract val sourceDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val src = sourceDir.get().asFile
        val dest = outputDir.get().asFile
        dest.deleteRecursively()
        val scores = File(dest, "Scores")
        scores.mkdirs()
        src.listFiles { file -> file.isFile && file.name.endsWith(".musicxml") }
            ?.forEach { file -> file.copyTo(File(scores, file.name), overwrite = true) }
    }
}

androidComponents {
    onVariants { variant ->
        val syncTask = tasks.register<SyncAndroidScores>(
            "sync${variant.name.replaceFirstChar { it.uppercase() }}AndroidScores",
        ) {
            sourceDir.set(rootProject.layout.projectDirectory.dir("core-test/golden/scores"))
            outputDir.set(layout.buildDirectory.dir("generated/android-assets/${variant.name}"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(syncTask, SyncAndroidScores::outputDir)
    }
}
