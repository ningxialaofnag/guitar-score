package com.guitarscore.ui.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.os.Build
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToLong

/**
 * Android 的 [MusicFont]：用 `android.graphics` 的 Paint/Typeface 提供与
 * [SkiaMusicFont] 相同的度量口径。
 *
 * 关键点与桌面一致：
 * - 音乐字形（Bravura，SMuFL 私用区）与正文字形分开两个 Typeface；
 * - [inkBounds] 用字形轮廓的紧包围盒（`Paint.getTextPath`），不用布局盒，
 *   否则符头/圈号会按 ascent/descent 系统性偏移；
 * - 按 (face, em) 缓存 Paint，按 (text, em, face) 缓存墨迹盒。
 */
class AndroidMusicFont private constructor(
    private val musicTypeface: Typeface?,
    private val textTypeface: Typeface,
    private val serifBoldTypeface: Typeface,
) : MusicFont {

    private data class FontKey(val music: Boolean, val emQ: Long)
    private data class InkKey(val text: String, val emQ: Long, val face: FontFace)

    private val fonts = HashMap<FontKey, Paint>()
    private val inks = HashMap<InkKey, InkBounds>()

    override val hasMusicFace: Boolean get() = musicTypeface != null

    private fun quantize(em: Double): Long = (em * 4.0).roundToLong()

    private fun paint(face: FontFace, em: Double): Paint {
        val key = FontKey(face == FontFace.MUSIC, quantize(em))
        return fonts.getOrPut(key) {
            Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                textSize = em.toFloat()
                typeface = when (face) {
                    FontFace.MUSIC -> musicTypeface ?: textTypeface
                    FontFace.TEXT -> textTypeface
                    FontFace.SERIF_BOLD -> serifBoldTypeface
                }
            }
        }
    }

    override fun advance(text: String, em: Double, face: FontFace): Double =
        paint(face, em).measureText(text).toDouble()

    override fun inkBounds(text: String, em: Double, face: FontFace): InkBounds {
        if (text.isEmpty()) return InkBounds(0.0, 0.0, 0.0, 0.0)
        val key = InkKey(text, quantize(em), face)
        return inks.getOrPut(key) { computeInk(text, em, face) }
    }

    private fun computeInk(text: String, em: Double, face: FontFace): InkBounds {
        val p = paint(face, em)
        val typeface = p.typeface
        val path = Path()
        // getTextPath 给出的是整串字形在同一基线上的轮廓（含各自 advance），
        // 其紧包围盒就是「眼睛看到的墨迹」。拿不到字形时退回经验盒。
        return runCatching {
            val bounds = RectF()
            if (typeface != null) {
                p.getTextPath(text, 0, text.length, 0f, 0f, path)
                path.computeBounds(bounds, true)
            }
            if (bounds.width() > 0f && bounds.height() > 0f) {
                InkBounds(
                    bounds.left.toDouble(),
                    bounds.top.toDouble(),
                    bounds.right.toDouble(),
                    bounds.bottom.toDouble(),
                )
            } else {
                strokeFallback(text, em, face)
            }
        }.getOrElse { strokeFallback(text, em, face) }
    }

    private fun strokeFallback(text: String, em: Double, face: FontFace): InkBounds {
        val advance = advance(text, em, face)
        val ascent = if (face == FontFace.TEXT) 0.72 * em else 0.9 * em
        val descent = if (face == FontFace.TEXT) 0.0 else 0.2 * em
        return InkBounds(0.0, -ascent, advance, descent)
    }

    override fun capHeight(em: Double, face: FontFace): Double {
        val bounds = inkBounds("H", em, face)
        return (-bounds.top).coerceAtLeast(0.0)
    }

    /** 把一段文本画到 Android 画布。[x]/[baselineY] 与 RenderTarget 的坐标系一致。 */
    fun drawText(canvas: Canvas, text: String, x: Double, baselineY: Double, em: Double, face: FontFace, color: Int) {
        val p = paint(face, em)
        p.color = color
        canvas.drawText(text, x.toFloat(), baselineY.toFloat(), p)
    }

    companion object {
        private val TEXT_FAMILIES = listOf("sans-serif", "sans-serif-medium", "Roboto")

        fun fromBytes(musicFontBytes: ByteArray?): AndroidMusicFont {
            val music = musicFontBytes?.let { bytes ->
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        // API 29+：直接从内存里的字体字节构造，不落盘。
                        // Font.Builder 要求 direct buffer（堆上的 ByteBuffer 会被拒绝）。
                        val buffer = ByteBuffer.allocateDirect(bytes.size).apply {
                            put(bytes)
                            rewind()
                        }
                        Typeface.CustomFallbackBuilder(
                            FontFamily.Builder(
                                Font.Builder(buffer).build(),
                            ).build(),
                        ).build()
                    } else {
                        // API 26–28：Typeface.Builder 只收文件。写临时文件构造后立即删除，
                        // 构造出的 Typeface 已持有字体数据。
                        val temp = File.createTempFile("bravura-", ".otf")
                        try {
                            temp.writeBytes(bytes)
                            Typeface.Builder(temp).build()
                        } finally {
                            temp.delete()
                        }
                    }
                }.onFailure { Log.e("GuitarScore", "Bravura 字体加载失败", it) }.getOrNull()
            }
            val fallback = TEXT_FAMILIES.asSequence()
                .map { runCatching { Typeface.create(it, Typeface.NORMAL) }.getOrNull() }
                .firstOrNull { it != null }
                ?: Typeface.SANS_SERIF
            return AndroidMusicFont(music, fallback, Typeface.create("serif", Typeface.BOLD))
        }

        fun fallback(): AndroidMusicFont = fromBytes(null)
    }
}
