import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * 大模型识谱一键 CLI：PDF/图片 → 预处理 → 模型初识/盲读/校准/终审 → 校验 → 输出/严格评分。
 * 纯 JVM 装配层，真实产品 iOS/Android 使用同一 :core:llmomr 引擎。
 */
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

application {
    mainClass.set("com.guitarscore.tools.llmomr.MainKt")
    applicationName = "llm-omr"
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8")
}

dependencies {
    implementation(project(":core:llmomr"))
    implementation(project(":core:musicxml"))
    implementation(project(":core:model"))
    implementation(project(":contracts"))
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    implementation("org.apache.pdfbox:pdfbox:3.0.5")
    testImplementation(kotlin("test-junit"))
}

tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
    jvmArgs("-Dguitarscore.root=${rootProject.projectDir.absolutePath}")
}
