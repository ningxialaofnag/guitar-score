import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * 桌面预览宿主（T-0303 / T-0305 的验收工具，不是业务模块）。
 *
 * 它是仓库里**唯一**把 MusicXML → Score → Semantics(LinearTimeline) → Layout → Render
 * 串起来的地方。之所以单独一个 Gradle 工程而不是塞进 :ui：
 * 渲染层一旦能 import `:core:semantic`，就拿到了时间轴，也就有了「按时间比例算 x」的
 * 能力（F-04 禁区）。把这条依赖留在预览程序里，`:ui` 的依赖表就干净得可以审计。
 *
 * 用法：
 *   ./gradlew :ui:preview:run                      # 出图 + 开窗口
 *   ./gradlew :ui:preview:run --args="--no-window" # 只出图（无人值守/CI）
 *   ./gradlew :ui:preview:run --args="--score /path/to.musicxml --out /tmp/out"
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        jvmMain.dependencies {
            implementation(project(":ui"))
            // 全链路需要这三层；:ui 自己不要它们。
            implementation(project(":core:layout"))
            implementation(project(":core:semantic"))
            implementation(project(":core:musicxml"))
            // 指法编辑界面（T-0305）要真求解器：面板本身在 :ui，锁定语义在 :core:fingering。
            // 这条依赖留在预览程序里，:ui 的依赖表不变（它仍然看不见求解器）。
            implementation(project(":core:fingering"))
            implementation(project(":core:theory"))
            implementation(compose.desktop.currentOs)
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.guitarscore.ui.preview.MainKt"
        // 让预览程序在任何工作目录下都能找到仓库内的黄金集与产物目录。
        jvmArgs += "-Dguitarscore.root=${rootProject.projectDir.absolutePath}"
    }
}
