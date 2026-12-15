package com.guitarscore.ui.render

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * 平台无关的 Compose 绘制后端（T-0303 安卓外壳）。
 *
 * 桌面/iOS 的 Compose 画布底座是 Skia；Android 的 Compose 画布底座是框架
 * `android.graphics.Canvas`。两者画线、矩形、圆完全一样，只有**字形文本**
 * 需要平台 API，所以这里只把「落文本」和「造字体」两件事留成平台缝；
 * 绘制规则（[ScoreRenderer]）与坐标仍只有一份。
 */
expect class ComposeRenderTarget(scope: DrawScope, font: MusicFont) : RenderTarget

/** 用随包 Bravura 字节造本平台字体；bytes 为 null 时返回可度量的降级字体。 */
expect fun createPlatformMusicFont(bytes: ByteArray?): MusicFont

/**
 * 进程内复用的音乐字体句柄：字体（Bravura.otf，872 KB）只解析一次，平台字体内部
 * 按 (face, em) 缓存；重复组合不会重复加载。字体缺失时返回降级实例（不抛异常）。
 */
@Composable
fun rememberMusicFont(): MusicFont = remember { createPlatformMusicFont(loadMusicFontBytes()) }
