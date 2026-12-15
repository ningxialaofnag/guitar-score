import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * L7 渲染层（T-0303，A4）：三端共享的「看谱」界面与 Renderer 实现。
 * 指法编辑面板（T-0305）也在这里，但只是 Compose 组件 + 只读投影，不含求解逻辑。
 *
 * 为什么不是 core/ 里的一个模块：core/ 九模块对平台零依赖（F-05），而渲染是九个接口里
 * 唯一允许直接调平台绘图 API 的那个（contracts/idl/Renderer.md §1）。因此渲染实现放在
 * core 之上的展示层，core/layout 只产出纯数据（LayoutResult / Glyph）。
 *
 * 依赖方向（有意收得很紧）：
 *   :ui → :contracts（Renderer / LayoutResult / Glyph / Transform）
 *       → :core:layout（LayoutResult 的实现与其规则集）
 *   **不依赖** :core:semantic、:core:musicxml —— 渲染层拿不到 Score 与时序，就无法据时间
 *   反推横向坐标（F-04 / 契约 H5）。全链路预览在 :ui:preview 里做，那一层是可执行程序。
 *
 * 源集结构：
 *   commonMain  —— 纯 Kotlin + Compose 公共 API（规则、绘制指令、字形语义、组件）
 *   skikoMain   —— Skia 直连实现（字体度量 / 文字绘制）。桌面与 iOS 共用同一份代码，
 *                  因为 CMP 在这两端的绘制底座都是 skiko（spike §2）
 *   jvmMain     —— 桌面：compose.desktop.currentOs + 字体从 classpath 读
 *   iosMain     —— iOS：字体从应用 bundle 读（NSBundle）
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    // T-0303 安卓外壳：core/ 仍零平台依赖，只多一个 Android 编译目标供外壳消费。
    androidLibrary {
        namespace = "com.guitarscore.ui"
        compileSdk = 37
        minSdk = 26
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    // 目标名必须是 jvm()（不是 jvm("desktop")）：验收命令是 :ui:compileKotlinJvm，
    // 而且安卓侧也要用同一个 jvm 产物。
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ScoreUI"
            isStatic = true
        }
    }

    // skiko 中间源集：把「桌面 + iOS 共同的那一块」抽出来，字形渲染代码只写一遍。
    applyDefaultHierarchyTemplate {
        common {
            group("skiko") {
                withJvm()
                withIos()
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":contracts"))
            api(project(":core:layout"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.ui)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        // 安卓壳复用同一份 Bravura.otf：commonMain/resources 是唯一来源，挂进 Android 的
        // JVM 资源，由 MusicFontBytes.android.kt 从 classpath 读取（不复制第二份字体）。
        androidMain {
            resources.srcDir("src/commonMain/resources")
        }

        // 桌面要一份 skiko 本地库（Windows/macOS/Linux 各自的 .dylib/.so）。
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
        }

        // 字体资源以 commonMain/resources 为唯一来源；jvm 目标的 classpath 挂载在文件
        // 末尾用 ProcessResources 做（见下），因为 KMP 默认只收 src/jvmMain/resources。
    }
}

// 把 commonMain/resources（Bravura.otf）挂进 jvm 的资源处理，保证
// `getResourceAsStream("/Bravura.otf")` 在桌面端与本模块 jar 里都能取到。
// 只影响 jvm 目标；iOS 走应用 bundle，见 MusicFontBytes.ios.kt。
tasks.named<ProcessResources>("jvmProcessResources") {
    from("src/commonMain/resources")
}
