import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * omr-onnx —— 识别通道的 JVM 侧 onnxruntime 适配器与真实模型验证（T-0507）。
 *
 * 它是**验证/接入外壳**，不是业务模块：把 :core:omr 的 OmrInferenceSession 接口
 * 接到真实 onnxruntime，用 oemer 的 unet_big / seg_net 权重跑整页管线。
 * core/ 必须零平台依赖（根 build.gradle.kts 的 checkCoreDependencies 强制），
 * 所以 ONNX Runtime 只能放在这个纯 JVM 模块里。
 *
 * 用法：
 *   ./gradlew :tools:omr-onnx:test
 * 真实页端到端（需要外置模型/页面/GSVM 权重，均不进仓库）：
 *   OMR_ONNX_MODELS=$PWD/core/omr/models OMR_LAYOUT_FIXTURES=/tmp/omrprobe/png \
 *   OMR_GSVM_FIXTURES=/tmp/gsvm ./gradlew :tools:omr-onnx:test --tests '*OmrOnnxRealPageJvmFixtureTest*' --info
 */
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    implementation(project(":contracts"))
    implementation(project(":core:model"))
    implementation(project(":core:omr"))
    // 与 2026-12-14 实测的 oemer 模型（opset 9，uint8 NHWC 输入）兼容；MIT。
    implementation("com.microsoft.onnxruntime:onnxruntime:1.20.0")
    testImplementation(kotlin("test-junit"))
}

tasks.test {
    // 真实模型 fixture 在环境变量缺失时自动 return；输出在 --info 下可见。
    testLogging {
        events("passed", "failed")
    }
}
