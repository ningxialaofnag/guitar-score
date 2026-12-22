import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * v2.1 识别新链路宿主 CLI（V21-101）。
 * 纯 JVM 装配层：读取 PDF/PNG/JPEG → 灰度像素 → :core:recognition 纯 KMP S1
 * → 写出 PageManifest JSON 与确定性无损 PNG。产品三端核心不依赖本模块。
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
    mainClass.set("com.guitarscore.tools.recognitioncli.MainKt")
    applicationName = "recognition-cli"
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8", "-Xmx2g")
}

dependencies {
    implementation(project(":core:recognition"))
    implementation("org.apache.pdfbox:pdfbox:3.0.5")
    testImplementation(kotlin("test-junit"))
}

tasks.test {
    systemProperty("guitarScore.repoRoot", rootProject.projectDir.absolutePath)
}
