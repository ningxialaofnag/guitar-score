package com.guitarscore.app.recognition.v21

import com.guitarscore.app.omr.PageInspection
import com.guitarscore.core.recognition.PreprocessOutcome
import com.guitarscore.core.recognition.page.PageManifestJson
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.PreprocessConfig
import com.guitarscore.core.recognition.preprocess.S1PagePreprocessor
import com.guitarscore.core.recognition.preprocess.Sha256
import kotlin.time.TimeSource

/**
 * `manifest.source.file_hash` 实际覆盖的字节口径。
 *
 * - [ORIGINAL_PAGE_FILE]：选中的单张图片原文件（文件/相册/相机均如此）。
 * - [CANONICAL_GRAY_PNG]：S1 由解码后的灰度页确定性生成的 PNG，仅用于 PDF 的某一页。
 *   它不是整份 PDF 的哈希，也不是 PDF 容器/页对象的哈希；这一点不修 D-094。
 */
internal enum class S1SourceByteBasis {
    ORIGINAL_PAGE_FILE,
    CANONICAL_GRAY_PNG,
}

/**
 * 真实解码页经 S1 的一次输出（V21-203 W-A）。这不是 S5 捕获页、成功页、AcceptedPage 或 Score；
 * skipped/reject 也会原样带着真实 manifest 与原因返回，调用方不得把它们当通过。
 *
 * [outcome] 的 `manifest` 是从刚生成的 [manifestJson] 严格读回的值（仅将内存 Double 规范到
 * 既有六位小数表示），因此 `outcome.manifest == PageManifestJson.parse(manifestJson)`；
 * `crops` 与 `cropPngs` 保持 S1 返回的原对象/原字节，不重编码裁图。
 * [s1ElapsedMs] 只计时 S1 预处理本身，不是整页墙钟或 `stage_timings`。
 */
internal data class S1RealPageOutput(
    val outcome: PreprocessOutcome,
    val manifestJson: String,
    val manifestSha256: String,
    val sourceByteBasis: S1SourceByteBasis,
    val s1ElapsedMs: Long,
)

/**
 * V21-203 W-A 宿主适配：把已解码页交给未改动的纯 KMP S1，并保留唯一一份规范 manifest 原文。
 *
 * 它不调用模型、不读文件、不写存储、不切产品入口。真实页号取自 [PageInspection]；
 * 灰度转换沿用旧路径的确定公式，但不把旧 `GrayImage` 或旧结果当作新链对象。
 */
internal object S1RealPageProducer {
    private val preprocessor = S1PagePreprocessor()

    /**
     * @param measuredSourceDpi 仅传宿主确实测得的源 DPI。当前 [PageInspection] 携带的解码结果
     * 没有 DPI 元数据，调用方必须省略（null）；不得传旧 `RasterPage.dpi=300` 或配置目标值。
     * @param config S1 参数与版本；manifest 中的规范版本/参数哈希仍由未改动的 S1 计算。
     */
    fun produce(
        inspection: PageInspection,
        config: PreprocessConfig = PreprocessConfig(),
        measuredSourceDpi: Double? = null,
    ): S1RealPageOutput {
        val pageIndex = inspection.pageIndex
        require(pageIndex in 0 until inspection.pageCount) {
            "页码超出范围：$pageIndex / ${inspection.pageCount}"
        }
        require(pageIndex in 0..999) { "S1 页 id pNNN 只支持 pageIndex 0..999，实际 $pageIndex" }
        if (measuredSourceDpi != null) {
            require(measuredSourceDpi.isFinite() && measuredSourceDpi > 0.0) {
                "measuredSourceDpi 必须为正有限数"
            }
        }
        val decoded = inspection.decoded
        val gray = toGrayPage(decoded.width, decoded.height, decoded.rgb)
        val file = inspection.file
        val basis = if (file.isPdf) S1SourceByteBasis.CANONICAL_GRAY_PNG else S1SourceByteBasis.ORIGINAL_PAGE_FILE
        // PDF 绝不传整份容器字节：让 S1 以它自己生成的规范灰度 PNG 为页级来源字节。
        val originalBytes = if (file.isPdf) null else file.bytes
        val started = TimeSource.Monotonic.markNow()
        val raw = preprocessor.preprocess(
            raw = gray,
            config = config,
            originalBytes = originalBytes,
            sourceDpi = measuredSourceDpi,
            pageIndex = pageIndex,
        )
        val s1ElapsedMs = started.elapsedNow().inWholeMilliseconds
        val manifestJson = PageManifestJson.encode(raw.manifest)
        val typedManifest = PageManifestJson.parse(manifestJson)
        require(PageManifestJson.encode(typedManifest) == manifestJson) {
            "S1 manifest 规范读回后不能逐字节重现，拒绝把不一致的对象交给下游"
        }
        return S1RealPageOutput(
            outcome = raw.copy(manifest = typedManifest),
            manifestJson = manifestJson,
            manifestSha256 = Sha256.hex(manifestJson.encodeToByteArray()),
            sourceByteBasis = basis,
            s1ElapsedMs = s1ElapsedMs,
        )
    }

    /**
     * 交错 8-bit RGB → S1 的 8-bit 灰度页，沿用产品旧路径的 `(77*r+150*g+29*b) shr 8`。
     * 新适配严格要求像素字节数恰好为 width*height*3，不截取多余字节也不补零。
     */
    internal fun toGrayPage(width: Int, height: Int, rgb: ByteArray): GrayPage {
        require(width > 0 && height > 0) { "解码页宽高必须为正：${width}x$height" }
        val expectedRgbBytes = width.toLong() * height.toLong() * 3L
        require(expectedRgbBytes <= Int.MAX_VALUE.toLong()) { "解码页像素数超出可表示范围" }
        require(rgb.size.toLong() == expectedRgbBytes) {
            "解码页 RGB 字节数不符：期望 $expectedRgbBytes，实际 ${rgb.size}"
        }
        val count = width * height
        val out = ByteArray(count)
        var s = 0
        var d = 0
        while (d < count) {
            val r = rgb[s].toInt() and 255
            val g = rgb[s + 1].toInt() and 255
            val b = rgb[s + 2].toInt() and 255
            out[d] = ((77 * r + 150 * g + 29 * b) shr 8).coerceIn(0, 255).toByte()
            s += 3
            d++
        }
        return GrayPage(width, height, out)
    }
}
