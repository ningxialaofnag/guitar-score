import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * iPad 客户端外壳（T-0303，A4）：曲库 + 看谱页面的装配层与 iOS 入口。
 *
 * 为什么单独一个模块，而不是塞进 :ui：
 * :ui 的依赖表被有意收紧到只剩 :contracts 与 :core:layout（渲染层拿不到时间轴，
 * F-04 从类型上就被挡住，见 ui/build.gradle.kts 头注释）。应用外壳要把
 * MusicXML → Score → Timeline → 求解指法 → 排版 这条全链路串起来，所以它和
 * :ui:preview、:tools:score-lint 一样是**装配层**，只是目标平台是 iOS。
 *
 * 目标：
 *   iosArm64 / iosSimulatorArm64 —— 产出静态 framework "GuitarScoreApp"，由
 *       ios/host/main.swift 链接成 .app（见 ios/build_app.sh）；
 *   jvm —— **只用来跑单元测试**（外壳的曲库与装配逻辑在桌面上验证最快），
 *       不产出任何安装包。
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    // T-0303 安卓外壳：共享外壳（曲库/看谱/校对等 commonMain 代码）多一个 Android 目标，
    // 平台差异全部收在 androidMain 的 actual 里；安装入口在 :android:app。
    androidLibrary {
        namespace = "com.guitarscore.app"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
        androidResources {
            enable = true
        }
    }

    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    val ortXcframework = rootProject.file("ios/third_party/onnxruntime/onnxruntime.xcframework")
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "GuitarScoreApp"
            isStatic = true
            val slice = if (iosTarget.name.contains("Simulator", ignoreCase = true)) {
                "ios-arm64_x86_64-simulator"
            } else {
                "ios-arm64"
            }
            linkerOpts("-F" + ortXcframework.resolve("$slice/onnxruntime.framework").parentFile.absolutePath, "-framework", "onnxruntime")
        }
        // P2 M6：iOS 平台的 ONNX Runtime C API 绑定（二进制由 ios/fetch_onnxruntime.sh 获取）。
        // 只放在 iosMain；:core:omr 仍零平台依赖，同 JVM 验证工具一样只实现 HomrOnnxSession 接口。
        iosTarget.compilations.getByName("main").cinterops.create("onnxruntime") {
            defFile(project.file("src/nativeInterop/cinterop/onnxruntime.def"))
            val slice = if (iosTarget.name.contains("Simulator", ignoreCase = true)) {
                "ios-arm64_x86_64-simulator"
            } else {
                "ios-arm64"
            }
            val fw = ortXcframework.resolve("$slice/onnxruntime.framework")
            includeDirs(fw.resolve("Headers"))
            compilerOpts("-F${fw.parentFile.absolutePath}")
        }
    }

    sourceSets {
        commonMain.dependencies {
            // 看谱组件与渲染实现
            implementation(project(":ui"))
            // 装配全链路：解析 → 展开 → 求解 → 排版
            implementation(project(":core:layout"))
            implementation(project(":core:semantic"))
            implementation(project(":core:musicxml"))
            implementation(project(":core:fingering"))
            implementation(project(":core:theory"))
            // T-0507 P2/P3：homr 识别管线与 OMR 契约适配（core/omr 仍零平台依赖）。
            implementation(project(":core:omr"))
            // T-0501：PCM 采集管线的公共部分（降噪/分块/电平）在 :core:audio。
            implementation(project(":core:audio"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.ui)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        // T-0507：Android 侧 ONNX Runtime 的 Java 绑定（与 JVM 验证工具同一套 Java API）。
        androidMain.dependencies {
            implementation(libs.onnxruntime.android)
            // R86：原谱页面整理（PDFBox Android，Apache-2.0）。
            implementation(libs.pdfbox.android)
            // T-0303：系统返回键（BackHandler）只在 Android 实现。
            implementation(libs.androidx.activity.compose)
        }
    }
}

// jvm 目标把黄金集的 MusicXML 以 "Scores/<id>.musicxml" 挂进 classpath，
// 与 iOS 应用包里 "Scores/" 目录的布局一致，这样同一份曲库代码在两个目标上都可测。
val bundledScores: File = rootProject.file("core-test/golden/scores")
tasks.named<ProcessResources>("jvmProcessResources") {
    from(bundledScores) {
        include("*.musicxml")
        into("Scores")
    }
}
