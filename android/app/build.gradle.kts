import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File

/*
 * 安卓应用入口（T-0303）：只放 Activity、Manifest 与随包 assets。
 * 共享的曲库/看谱/编辑/校准界面与平台 actual 在 `:ios:app` 的 Android 目标里。
 * R213：ONNX Runtime/homr 模型及其许可不再进入发行包；只同步随包黄金集（测试/只读）。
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
        versionCode = 20261221
        versionName = "0.3.0"
    }
    buildTypes { release { isMinifyEnabled = false } }
}

dependencies {
    implementation(project(":ios:app"))
    implementation(libs.androidx.activity.compose)
    implementation(compose.runtime)
    implementation(compose.foundation)
    implementation(compose.ui)
}

abstract class SyncAndroidAssets : DefaultTask() {
    @get:InputDirectory
    abstract val sourceDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val dest = outputDir.get().asFile
        dest.deleteRecursively()
        val scores = File(dest, "Scores")
        scores.mkdirs()
        sourceDir.get().asFile.listFiles { file -> file.isFile && file.name.endsWith(".musicxml") }
            ?.forEach { file -> file.copyTo(File(scores, file.name), overwrite = true) }
    }
}

androidComponents {
    onVariants { variant ->
        val syncTask = tasks.register<SyncAndroidAssets>(
            "sync${variant.name.replaceFirstChar { it.uppercase() }}AndroidAssets",
        ) {
            sourceDir.set(rootProject.layout.projectDirectory.dir("core-test/golden/scores"))
            outputDir.set(layout.buildDirectory.dir("generated/android-assets/${variant.name}"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(syncTask, SyncAndroidAssets::outputDir)
    }
}
