import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * v2.1 大模型识谱新链路公共核心（V21-003）。
 * S1 预处理/S2 行识别契约/S3 规则/S4 校核/S5 汇总；纯 KMP，零平台依赖。
 * 不依赖旧的 core:llmomr 或 core:omr；平台适配在宿主与 tools/recognition-cli。
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    androidLibrary {
        namespace = "com.guitarscore.core.recognition"
        compileSdk = 37
        minSdk = 26
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "CoreRecognition"
            isStatic = true
        }
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":contracts"))
            api(project(":core:model"))
            // S5 Phase C sends the assembled candidate through the unchanged shared music validator.
            implementation(project(":core:semantic"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
        }
    }
}

if (providers.gradleProperty("ohos.enabled").orNull?.toBoolean() == true) {
    apply(from = rootProject.file("gradle/ohos-target.gradle.kts"))
}

// S5 Phase-C schema-acceptance probe (jvmTest only) locates the frozen contracts by repo root.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    systemProperty("guitarScore.repoRoot", rootProject.projectDir.absolutePath)
}
