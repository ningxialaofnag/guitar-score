import org.jetbrains.kotlin.gradle.dsl.JvmTarget

/*
 * score-lint —— 命令行谱务工具（T-0206）。
 *
 * 它是一台**验收机器**，不是业务模块：把仓库里现成的零件按真实顺序串起来，
 * 用退出码和表格给出「导入 → 展开 → 求解 → 导出」是否真的通了。
 *
 * 用法：
 *   ./gradlew :tools:score-lint:installDist
 *   tools/score-lint/build/install/score-lint/bin/score-lint --help
 *   ./gradlew :tools:score-lint:run --args="golden"
 *
 * 依赖：只用 Kotlin 标准库 + 仓库内的模块，不引入任何第三方库。
 * 这里同时依赖 musicxml / semantic / fingering / theory 是**故意的**——全链路只有
 * 这种可执行程序能串起来（与 :ui:preview 同一个理由）；core/ 的依赖方向表不变。
 */
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

kotlin {
    // 与其余模块一致：字节码 JVM 17，但不绑定 toolchain（跑 Gradle 的 JDK >= 17 即可）。
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

application {
    mainClass.set("com.guitarscore.tools.scorelint.MainKt")
    applicationName = "score-lint"
    applicationDefaultJvmArgs = listOf("-Dfile.encoding=UTF-8")
}

dependencies {
    implementation(project(":contracts"))
    implementation(project(":core:model"))
    implementation(project(":core:theory"))
    implementation(project(":core:semantic"))
    implementation(project(":core:fingering"))
    implementation(project(":core:musicxml"))
    // T-0506 转谱出口：听到的音 → 可编辑谱面，再由本工具导出/复检。
    implementation(project(":core:audio"))
    // T-0506 的可执行验收：转谱产物必须在测试里真的往返一次（JVM 侧用 JUnit4，与 KMP 模块同框架）。
    testImplementation(kotlin("test-junit"))
}

// 让 `./gradlew :tools:score-lint:run --args="golden"` 在仓库根目录下执行：
// 默认路径（core-test/golden/scores）与相对路径都按仓库根解析，与 installDist 后
// 在仓库根直接调用 `bin/score-lint` 的口径一致。
tasks.named<JavaExec>("run") {
    workingDir = rootProject.projectDir
    jvmArgs("-Dguitarscore.root=${rootProject.projectDir.absolutePath}")
}
