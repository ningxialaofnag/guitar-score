import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    // T-0303 安卓外壳：core/ 仍零平台依赖，只多一个 Android 编译目标供外壳消费。
    androidLibrary {
        namespace = "com.guitarscore.core.fingering"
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
            baseName = "CoreFingering"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":contracts"))
            api(project(":core:model"))
            api(project(":core:theory"))
            // T-0204：右手分配是左手的后置 pass（依赖方向 fingering → righthand，
            // 已由根 build.gradle.kts 的 coreModuleDependencies 放开）。righthand 只吃
            // contracts + model，不反向依赖本模块，两条算法线不会互相锁死。
            api(project(":core:righthand"))
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        // T-0202：jvmTest 要校验 rules/v1.0.0 的真实规则文件。core/ 生产代码仍然零
        // 平台依赖；这里只把仓库里的 rules/ 复制进 JVM 测试资源，测试用 classpath
        // 读取。这样不必在 core/ 里 import java.io.File（G0 的平台依赖检查会拦）。
        getByName("jvmTest").resources.srcDir(rootProject.file("rules"))
        // T-0203：黄金集五首的 MusicXML + 标注 JSON 进 jvmTest 资源，回归测试用 classpath
        // 读，仍然不 import java.io.File（G0 的平台依赖检查会拦 core/ 下的 java.io.File）。
        // 只读，不改黄金集；黄金集是考卷。
        getByName("jvmTest").resources.srcDir(rootProject.file("core-test/golden"))
    }
}

// 鸿蒙目标默认关闭；标准 Kotlin 插件不认 ohosArm64()。见 docs/handoff/kmp-scaffold.md。
if (providers.gradleProperty("ohos.enabled").orNull?.toBoolean() == true) {
    apply(from = rootProject.file("gradle/ohos-target.gradle.kts"))
}
