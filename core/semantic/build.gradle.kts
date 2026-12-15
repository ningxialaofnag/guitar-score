import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

kotlin {
    // T-0303 安卓外壳：core/ 仍零平台依赖，只多一个 Android 编译目标供外壳消费。
    androidLibrary {
        namespace = "com.guitarscore.core.semantic"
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
            baseName = "CoreSemantic"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":contracts"))
            api(project(":core:model"))
        }
        // 展开/校验的用例全部在 commonTest 手工构造最小谱面（MusicXML 导入还没做），
        // jvmTest 只补一条“死循环不会挂死线程”的 JVM 专属断言。
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// 鸿蒙目标默认关闭；标准 Kotlin 插件不认 ohosArm64()。见 docs/handoff/kmp-scaffold.md。
if (providers.gradleProperty("ohos.enabled").orNull?.toBoolean() == true) {
    apply(from = rootProject.file("gradle/ohos-target.gradle.kts"))
}
