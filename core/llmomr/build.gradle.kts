import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * 大模型识谱核心：模型协议、结构化乐谱草稿、程序校验、MusicXML 发射与多轮闭环。
 * 纯 KMP，无平台依赖；网络、PDF 解码与像素编码由宿主/工具的实际实现提供。
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    androidLibrary {
        namespace = "com.guitarscore.core.llmomr"
        compileSdk = 37
        minSdk = 26
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    jvm {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "CoreLlmOmr"
            isStatic = true
        }
    }
    sourceSets {
        commonMain.dependencies {
            api(project(":contracts"))
            api(project(":core:model"))
            api(project(":core:musicxml"))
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
