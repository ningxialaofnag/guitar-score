import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    // T-0303 安卓外壳：core/ 仍零平台依赖，只多一个 Android 编译目标供外壳消费。
    androidLibrary {
        namespace = "com.guitarscore.core.righthand"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    // 字节码固定 JVM 17（安卓侧与桌面测试共用），但不绑定 toolchain：
    // 只要跑 Gradle 的 JDK >= 17 即可，CI 不用额外装第二个 JDK。
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "CoreRighthand"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":contracts"))
            api(project(":core:model"))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        // T-0204：右手对黄金集的对照要在 jvmTest 里读真实标注（只读，不改黄金集）。
        // 与 core:fingering 同一做法：把 core-test/golden 挂成测试资源，测试用 classpath
        // 读，core/ 生产代码仍然零平台依赖（G0 会拦 java.io.File）。
        getByName("jvmTest").resources.srcDir(rootProject.file("core-test/golden"))
    }
}

// 鸿蒙目标默认关闭；标准 Kotlin 插件不认 ohosArm64()。见 docs/handoff/kmp-scaffold.md。
if (providers.gradleProperty("ohos.enabled").orNull?.toBoolean() == true) {
    apply(from = rootProject.file("gradle/ohos-target.gradle.kts"))
}
