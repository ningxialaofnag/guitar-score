import org.gradle.api.tasks.testing.Test
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
}

// 契约模块（T-0004）：源码不搬家，把 contracts/idl 与 contracts/test 直接指成源集。
//
// idl/     A0 定稿的九个接口 + wire 数据类，原样编译；不复制、不重命名。
// test/    九个符合性测试骨架（当前是 TODO 的刻意红），与 idl 同包。
// bridge/  T-0004 新增的「契约 DTO ↔ core/model 运行期值对象」映射，故意与 idl
//          分开，避免把适配代码混进契约本身。
kotlin {
    // T-0303 安卓外壳：core/ 仍零平台依赖，只多一个 Android 编译目标供外壳消费。
    androidLibrary {
        namespace = "com.guitarscore.contracts"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    // 字节码固定 JVM 17，与其余 core/ 模块一致。
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Contracts"
            isStatic = true
            // bridge 的公开签名返回 core/model 的 Tuning；不 export 的话 iOS 头文件
            // 里会出现无法解析的类型。core:model 是纯 common 模块，export 安全。
            export(project(":core:model"))
        }
    }

    sourceSets {
        commonMain {
            kotlin.srcDirs("idl", "bridge")
            dependencies {
                // 只有 bridge 需要 core/model；idl/ 本身仍然零 core/ 依赖、零平台依赖。
                // 方向固定为 contracts → core:model；core:model 不许反向依赖 contracts，
                // 否则成环（根任务 checkCoreDependencies 会拦）。
                api(project(":core:model"))
            }
        }
        commonTest {
            kotlin.srcDir("test")
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}

// 鸿蒙目标默认关闭；标准 Kotlin 插件不认 ohosArm64()。见 docs/handoff/kmp-scaffold.md。
if (providers.gradleProperty("ohos.enabled").orNull?.toBoolean() == true) {
    apply(from = rootProject.file("gradle/ohos-target.gradle.kts"))
}

// contracts/test 目前是 A0 的符合性测试骨架（用例体是 TODO，尚未加 @Test）。
// Gradle 9 默认把“有测试源码但零用例”判为配置错误；这里只对该模块关掉这条误报，
// 等实现方把 TODO 换成真实断言后，有测试就照常跑，不受影响。
tasks.withType<Test>().configureEach {
    failOnNoDiscoveredTests = false
}
