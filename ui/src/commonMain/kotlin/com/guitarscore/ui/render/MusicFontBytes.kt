package com.guitarscore.ui.render

/**
 * 平台缝：读取随包的 Bravura.otf（OFL-1.1）。
 *
 * 为什么是 expect 而不是 Compose Resources：字体要在**字体度量**里用（不是当图片资源），
 * 而且 iOS 侧必须从应用 bundle 取（KMP 的 commonMain/resources 不会自动进 .app）。
 * 这里只留「拿到字节」这一件事，Typeface 的构造在 skikoMain 里统一做。
 *
 * 找不到时返回 null：渲染层降级成几何形状（见 [SystemPainter]），**不崩、不画豆腐块**。
 */
expect fun loadMusicFontBytes(): ByteArray?
