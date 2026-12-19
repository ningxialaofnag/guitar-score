import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.TaskAction
import java.io.File
import org.gradle.api.provider.Property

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
        versionCode = 20261219
        versionName = "0.2.0"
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
 * 把黄金集 MusicXML（随包只读）与 homr 六个 ONNX 模型同步到 assets；由 Variant API
 * 注册为生成资产，不把第二份曲谱/模型提交进仓库，也避开 AGP 9 对 SourceSet 里
 * Provider 的限制。模型目录由 HOMR_MODELS_DIR 指定，缺省本机 homr 1.0.0 安装目录；
 * 找不到模型时仍可构建，App 内识别会提示缺少模型。
 *
 * T-0601：homr 的模型目录会同时出现 fp16 与 fp32 变体。Kotlin 侧 segnet 只接受
 * fp32，所以这里与 ios/stage_resources.sh 一样跳过 `*_fp16.onnx`，并拒绝「目录里
 * 有模型、但某个模型只有 fp16」的构建——否则 APK 能打出来，识别时才报
 * 「segnet input must be float32, model has FLOAT16」。
 */
abstract class SyncAndroidAssets : DefaultTask() {
    @get:InputDirectory
    abstract val sourceDir: DirectoryProperty

    @get:Internal
    abstract val modelsDir: DirectoryProperty

    @get:Input
    abstract val modelStamp: Property<String>

    @get:InputFiles
    abstract val licenseFiles: ConfigurableFileCollection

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

        // homr 许可原文随包（与 iOS stage_resources.sh 一致；AGPL app permission 要求保留声明与全文）。
        val licenses = File(dest, "Licenses")
        licenses.mkdirs()
        for (file in licenseFiles.files) {
            if (file.isFile) file.copyTo(File(licenses, file.name), overwrite = true)
        }

        val homr = modelsDir.get().asFile
        if (!homr.isDirectory) return
        val models = File(dest, "Models")
        models.mkdirs()
        fun copyMatching(relativeDir: String, prefix: String, target: String) {
            val dir = File(homr, relativeDir)
            val matches = dir.listFiles { file ->
                file.isFile && file.name.startsWith(prefix) && file.name.endsWith(".onnx") &&
                    !file.name.endsWith("_fp16.onnx")
            }.orEmpty()
            if (matches.size != 1) {
                throw GradleException(
                    "模型 $target 需要恰好 1 个 fp32 源文件（$relativeDir/${prefix}*，跳过 *_fp16.onnx），" +
                        "实际 ${matches.size} 个；模型目录存在时不允许静默缺少模型。",
                )
            }
            matches[0].copyTo(File(models, target), overwrite = true)
        }
        copyMatching("segmentation", "segnet_308-", "segnet.onnx")
        copyMatching("transformer", "encoder_pytorch_model_617-", "encoder.onnx")
        copyMatching("transformer", "decoder_pytorch_model_617-", "decoder.onnx")
        copyMatching("staff_relations", "staff_relations_pdmx2-", "staff_relations.onnx")
        copyMatching("staff_relations", "staff_pieces_h1-", "staff_pieces.onnx")
        val numbers = File(homr, "number_recognition/numbers_v1.onnx")
        if (numbers.isFile) numbers.copyTo(File(models, "numbers.onnx"), overwrite = true)
    }
}

androidComponents {
    onVariants { variant ->
        val homrDir = File(
            System.getenv("HOMR_MODELS_DIR")
                ?: File(System.getProperty("user.home"), ".cache/homr-venv/lib/python3.12/site-packages/homr").absolutePath,
        )
        val syncTask = tasks.register<SyncAndroidAssets>(
            "sync${variant.name.replaceFirstChar { it.uppercase() }}AndroidAssets",
        ) {
            sourceDir.set(rootProject.layout.projectDirectory.dir("core-test/golden/scores"))
            licenseFiles.from(
                rootProject.file("core/omr/LICENSE-HOMR.md"),
                rootProject.file("core/omr/LICENSE-AGPL-3.0.txt"),
            )
            modelsDir.set(homrDir)
            modelStamp.set(
                if (homrDir.isDirectory) {
                    homrDir.walkTopDown().filter { it.isFile && it.name.endsWith(".onnx") }
                        .joinToString("|") { "${it.relativeTo(homrDir).path}:${it.length()}" }
                } else {
                    "missing:${homrDir.absolutePath}"
                },
            )
            outputDir.set(layout.buildDirectory.dir("generated/android-assets/${variant.name}"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(syncTask, SyncAndroidAssets::outputDir)
    }
}
