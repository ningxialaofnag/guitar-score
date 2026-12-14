package com.guitarscore.app

/**
 * jvm：从 classpath 读 `Scores/<id>.musicxml`（`jvmProcessResources` 把黄金集挂进来）。
 * 只用于单元测试；真实安装包里的同一份路径由 iOS 的 NSBundle 实现读取。
 */
actual fun readBundledAsset(relativePath: String): ByteArray? {
    val normalized = relativePath.removePrefix("/")
    val anchor = object : Any() {}
    val stream = anchor.javaClass.getResourceAsStream("/" + normalized) ?: return null
    return stream.use { it.readBytes() }
}
