import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * omr-corpus —— 20 页识别准确率语料（T-0008）的真值导出与真实模型评测工具。
 *
 * 纯 JVM 验证/装配模块，不是业务模块：
 * - `truth`：把一份 MusicXML 的印出音符导出成 TSV 真值（小节、onset、时值、发声音高）；
 * - `recognize`：用真实 onnxruntime + unet/seg + 4 个 GSVM 权重跑单页整页识别，
 *   把每页的系统数/音符/小节/时值/谱号等输出成 TSV，供 tools/omr-corpus/compare.py 对比。
 *
 * 模型、页面与 GSVM 权重都不进仓库（模型许可仅研究，见 ADR-011）。
 *
 * 用法：
 *   ./gradlew :tools:omr-corpus:installDist
 *   tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus truth \
 *     --score core-test/golden/scores/sor-op60-no1-c-major.musicxml --out /tmp/truth.tsv
 *   tools/omr-corpus/build/install/omr-corpus/bin/omr-corpus recognize \
 *     --page page.png --models core/omr/models --gsvm /tmp/gsvm --out /tmp/omr.tsv
 */
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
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

application {
    mainClass.set("com.guitarscore.tools.omrcorpus.MainKt")
}

dependencies {
    implementation(project(":contracts"))
    implementation(project(":core:model"))
    implementation(project(":core:omr"))
    implementation(project(":core:musicxml"))
    implementation(project(":core:semantic"))
    implementation(project(":tools:omr-onnx"))
    implementation("com.microsoft.onnxruntime:onnxruntime:1.20.0")
    testImplementation(kotlin("test-junit"))
}
