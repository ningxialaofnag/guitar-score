package com.guitarscore.ui.render

import java.io.File

/**
 * 桌面/JVM：从 classpath 读 `Bravura.otf`（由 `ui/build.gradle.kts` 把
 * `src/commonMain/resources` 挂进 jvm 资源），并允许用系统属性覆盖：
 *
 * ```
 * -Dguitarscore.bravura=/path/to/Bravura.otf
 * ```
 *
 * 覆盖入口存在的理由：预览程序要在「字体没进 jar」时也能出图，而不是把字体打包问题
 * 变成一张空白谱。生产路径永远走 classpath。
 */
actual fun loadMusicFontBytes(): ByteArray? {
    val override = System.getProperty("guitarscore.bravura")
    if (!override.isNullOrBlank()) {
        val file = File(override)
        if (file.isFile) return file.readBytes()
    }
    val anchor = object : Any() {}
    val stream = anchor.javaClass.getResourceAsStream("/Bravura.otf") ?: return null
    return stream.use { it.readBytes() }
}
