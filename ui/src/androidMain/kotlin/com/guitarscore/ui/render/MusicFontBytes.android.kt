package com.guitarscore.ui.render

/**
 * Android：从 JVM classpath 资源读 `Bravura.otf`（由 :ui 的 androidMain 资源目录打包）。
 *
 * 读不到返回 null：渲染层降级成几何形状（不崩、不豆腐块）。
 */
actual fun loadMusicFontBytes(): ByteArray? {
    val anchor = object : Any() {}
    val stream = anchor.javaClass.classLoader?.getResourceAsStream("Bravura.otf") ?: return null
    return runCatching { stream.use { it.readBytes() } }.getOrNull()
}
