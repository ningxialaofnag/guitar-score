package com.guitarscore.core.omr

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 模型输入规格：一个模型对应一个窗口边长。参数来自 oemer 0.1.8 的两个 ONNX
 * （`unet_big` 256、`seg_net` 288；输入名都是 `input`，dtype uint8，NHWC RGB）。
 */
data class OmrModelSpec(
    val id: String,
    val patchSize: Int,
    /** 输出通道数：unet_big 3（背景/谱线/符号），seg_net 4（背景/符干休止小节线/符头/谱号调号变音记号）。 */
    val outputChannels: Int = 3,
    /** ONNX 输入张量名；oemer 两个官方模型都叫 input（不要信 arch.json 里的 Keras 名）。 */
    val inputName: String = "input",
    /** ONNX 输出张量名，仅用于核对与平台适配；两个官方模型里自己的名字不同（prediction / conv2d_25）。 */
    val outputName: String = "prediction",
) {
    init {
        require(id.isNotBlank()) { "模型 id 不能为空" }
        require(patchSize in MIN_PATCH_SIZE..MAX_PATCH_SIZE) {
            "窗口边长须在 [$MIN_PATCH_SIZE, $MAX_PATCH_SIZE]：$patchSize"
        }
        require(outputChannels in 2..MAX_OUTPUT_CHANNELS) {
            "输出通道数须在 [2, $MAX_OUTPUT_CHANNELS]：$outputChannels"
        }
        require(inputName.isNotBlank()) { "ONNX 输入名不能为空" }
        require(outputName.isNotBlank()) { "ONNX 输出名不能为空" }
    }

    companion object {
        const val MIN_PATCH_SIZE = 32
        const val MAX_PATCH_SIZE = 1024

        /** 类别以字节存进类别图，通道编号必须能放下。 */
        const val MAX_OUTPUT_CHANNELS = 128

        /** oemer 的第一个分割模型（谱线 / 符号），输出 prediction [B,256,256,3]。 */
        val UNET_BIG = OmrModelSpec(
            id = "oemer-unet-big",
            patchSize = 256,
            outputChannels = 3,
            outputName = "prediction",
        )

        /** oemer 的第二个分割模型（符干/符头/谱号），输出 conv2d_25 [B,288,288,4]。 */
        val SEG_NET = OmrModelSpec(
            id = "oemer-seg-net",
            patchSize = 288,
            outputChannels = 4,
            outputName = "conv2d_25",
        )
    }
}

/** 缩放后的页面尺寸。 */
data class ScaledSize(val width: Int, val height: Int)

/** 一个窗口在缩放后页面里的左上角像素坐标（边缘窗口会被平移回图内，所以可能有重叠）。 */
data class PatchPosition(val left: Int, val top: Int)

/**
 * 一个批次模型的输入张量（NHWC uint8 RGB）：
 * `rgbUint8[(b * window + y) * window + x) * 3 + c]`，`c = 0,1,2` 依次 R、G、B。
 * 没有外部归一化——oemer 的 ONNX 第一个节点自己把 uint8 Cast 成 float（见 oemer-spike §2.1）。
 */
data class OmrInputBatch(
    val spec: OmrModelSpec,
    val batch: Int,
    val window: Int,
    val rgbUint8: ByteArray,
) {
    /** 该批次里第 [batchIndex] 个窗口在 (x, y) 的第 [channel] 个通道值（0..255）。 */
    fun valueAt(batchIndex: Int, x: Int, y: Int, channel: Int): Int {
        require(batchIndex in 0 until batch)
        require(x in 0 until window && y in 0 until window)
        require(channel in 0..2)
        val index = ((batchIndex * window + y) * window + x) * 3 + channel
        return rgbUint8[index].toInt() and 0xFF
    }
}

/**
 * 一页的预处理结果：缩放后的尺寸、所有窗口位置（按行优先：先 y 后 x）、按 [batchSize]
 * 切好的张量批次。窗口位置与批次顺序一一对应。
 */
data class OmrPreprocessedPage(
    val spec: OmrModelSpec,
    val originalWidth: Int,
    val originalHeight: Int,
    /** 缩放后（并补白到至少窗口边长后）的页面尺寸，即 [PatchPosition] 的坐标系。 */
    val scaledWidth: Int,
    val scaledHeight: Int,
    /** 是否因为缩放后仍小于窗口而用白底补过边。 */
    val padded: Boolean,
    val positions: List<PatchPosition>,
    val batches: List<OmrInputBatch>,
)

/**
 * oemer 风格的模型输入预处理（T-0507 首批的「预处理」部件）。
 *
 * 步骤与 `docs/handoff/oemer-spike.md` §2.1 一致：
 * 1. **缩放到约 3.675M 像素**：`ratio = sqrt(3_675_000 / (w*h))`。这是 oemer 0.1.8 的
 *    实际行为——源码上界写成 `435000`（少个 0）导致任何页面都被缩放；这里照实复现，
 *    参数 [targetPixels] 可改。双线性插值（与 cv2 默认 INTER_LINEAR 同思路，不保证逐位一致）。
 * 2. **切窗口**：窗口边长 = [OmrModelSpec.patchSize]，步长 [step]（oemer 默认 128）；
 *    边缘处窗口左上角平移回图内，因此边缘窗口会重复覆盖。
 * 3. **组装 uint8 RGB NHWC 批次**：灰度图三通道取同一值；按 [batchSize]（oemer 默认 16）装批。
 *
 * 本类不依赖 onnxruntime：平台侧把 [OmrInputBatch.rgbUint8] 交给实现了
 * [OmrInferenceSession] 的 ORT 适配器，输出 `float32` 各类别概率（unet：256×256×3；
 * seg：288×288×4）再由 [OmrInference] 合并重叠窗口（平均 + argmax）。
 */
class OmrPreprocessor(
    /** 本预处理器服务的模型规格；[OmrInference] 用它核对会话。 */
    val spec: OmrModelSpec,
    private val targetPixels: Double = DEFAULT_TARGET_PIXELS,
    private val step: Int = DEFAULT_STEP,
    private val batchSize: Int = DEFAULT_BATCH_SIZE,
) {
    init {
        require(targetPixels > 0.0) { "targetPixels 必须为正：$targetPixels" }
        require(step >= 1) { "step 至少为 1：$step" }
        require(batchSize >= 1) { "batchSize 至少为 1：$batchSize" }
    }

    /** 缩放后的页面尺寸（未补白、未取整前的理想目标四舍五入）。输入必须非空图。 */
    fun scaledSize(width: Int, height: Int): ScaledSize {
        require(width > 0 && height > 0) { "页面尺寸必须为正：${width}x$height" }
        val ratio = sqrt(targetPixels / (width.toDouble() * height.toDouble()))
        return ScaledSize(
            width = max(1, (width * ratio).roundToInt()),
            height = max(1, (height * ratio).roundToInt()),
        )
    }

    /**
     * 按与 [preprocess] 完全相同的规则把整页变成「模型页面」：缩放到约 3.675M 像素，
     * 再白底补到至少窗口边长。返回的尺寸就是 [OmrPreprocessedPage.scaledWidth] /
     * [scaledHeight]，坐标与后续 [OmrClassMap] 一致，可直接在这里做版面切分或可视化。
     */
    fun preparePage(image: GrayImage): GrayImage {
        require(image.width > 0 && image.height > 0) {
            "空图不能预处理：${image.width}x${image.height}"
        }
        val target = scaledSize(image.width, image.height)
        val resized = resizeBilinear(image, target.width, target.height)
        return padWithWhite(resized, spec.patchSize)
    }

    /** 预处理一页：缩放 → 白底补齐到至少窗口边长 → 切窗口 → 装批。 */
    fun preprocess(image: GrayImage): OmrPreprocessedPage {
        require(image.width > 0 && image.height > 0) {
            "空图不能预处理：${image.width}x${image.height}"
        }
        val window = spec.patchSize
        val target = scaledSize(image.width, image.height)
        val padded = target.width < window || target.height < window
        val page = preparePage(image)

        val xs = axisPositions(page.width, window, step)
        val ys = axisPositions(page.height, window, step)
        val positions = ArrayList<PatchPosition>(xs.size * ys.size)
        for (top in ys) {
            for (left in xs) positions += PatchPosition(left, top)
        }

        val batches = buildBatches(page, window, positions)
        return OmrPreprocessedPage(
            spec = spec,
            originalWidth = image.width,
            originalHeight = image.height,
            scaledWidth = page.width,
            scaledHeight = page.height,
            padded = padded,
            positions = positions,
            batches = batches,
        )
    }

    private fun padWithWhite(image: GrayImage, window: Int): GrayImage {
        if (image.width >= window && image.height >= window) return image
        val width = max(image.width, window)
        val height = max(image.height, window)
        val pixels = ByteArray(width * height) { WHITE }
        for (y in 0 until image.height) {
            image.pixels.copyInto(
                destination = pixels,
                destinationOffset = y * width,
                startIndex = y * image.width,
                endIndex = y * image.width + image.width,
            )
        }
        return GrayImage(width, height, pixels)
    }

    private fun buildBatches(
        page: GrayImage,
        window: Int,
        positions: List<PatchPosition>,
    ): List<OmrInputBatch> {
        val windowValue = window.toLong() * window * 3
        val result = ArrayList<OmrInputBatch>()
        var start = 0
        while (start < positions.size) {
            val count = min(batchSize, positions.size - start)
            require(windowValue * count <= Int.MAX_VALUE) { "单个批次张量超过 Int 上限" }
            val data = ByteArray((windowValue * count).toInt())
            for (b in 0 until count) {
                val position = positions[start + b]
                var write = b * window * window * 3
                for (dy in 0 until window) {
                    val rowOffset = (position.top + dy) * page.width + position.left
                    for (dx in 0 until window) {
                        val value = page.pixels[rowOffset + dx]
                        data[write] = value
                        data[write + 1] = value
                        data[write + 2] = value
                        write += 3
                    }
                }
            }
            result += OmrInputBatch(spec = spec, batch = count, window = window, rgbUint8 = data)
            start += count
        }
        return result
    }

    companion object {
        /** oemer 0.1.8 实际缩放目标（见 oemer-spike §2.1 的 bug 说明）。 */
        const val DEFAULT_TARGET_PIXELS = 3_675_000.0
        const val DEFAULT_STEP = 128
        const val DEFAULT_BATCH_SIZE = 16
        private const val WHITE: Byte = 255.toByte()

        /**
         * 一条轴上的窗口起点：0、step、step*2……直到超过 `length - window`，最后补一个
         * `length - window`（边缘窗口平移回图内）。长度不足一个窗口时返回 `[0]`（调用方已补白）。
         */
        internal fun axisPositions(length: Int, window: Int, step: Int): List<Int> {
            require(length >= window) { "轴长 $length 小于窗口 $window（应先补白）" }
            require(step >= 1)
            val positions = ArrayList<Int>()
            var p = 0
            while (p + window < length) {
                positions += p
                p += step
            }
            val edge = length - window
            if (positions.isEmpty() || positions.last() != edge) positions += edge
            return positions
        }

        /** 双线性缩放（灰度）。输出尺寸必须为正。这是预处理近似，不保证与 cv2 逐位一致。 */
        internal fun resizeBilinear(image: GrayImage, outWidth: Int, outHeight: Int): GrayImage {
            require(outWidth > 0 && outHeight > 0)
            if (image.width == outWidth && image.height == outHeight) {
                return GrayImage(outWidth, outHeight, image.pixels.copyOf())
            }
            val out = ByteArray(outWidth * outHeight)
            val scaleX = if (outWidth > 1) (image.width - 1).toDouble() / (outWidth - 1) else 0.0
            val scaleY = if (outHeight > 1) (image.height - 1).toDouble() / (outHeight - 1) else 0.0
            for (y in 0 until outHeight) {
                val sourceY = y * scaleY
                val y0 = floor(sourceY).toInt().coerceIn(0, image.height - 1)
                val y1 = min(y0 + 1, image.height - 1)
                val fy = sourceY - y0
                for (x in 0 until outWidth) {
                    val sourceX = x * scaleX
                    val x0 = floor(sourceX).toInt().coerceIn(0, image.width - 1)
                    val x1 = min(x0 + 1, image.width - 1)
                    val fx = sourceX - x0
                    val p00 = image.luminance(x0, y0)
                    val p10 = image.luminance(x1, y0)
                    val p01 = image.luminance(x0, y1)
                    val p11 = image.luminance(x1, y1)
                    val top = p00 * (1 - fx) + p10 * fx
                    val bottom = p01 * (1 - fx) + p11 * fx
                    val value = top * (1 - fy) + bottom * fy
                    out[y * outWidth + x] = value.roundToInt().coerceIn(0, 255).toByte()
                }
            }
            return GrayImage(outWidth, outHeight, out)
        }
    }
}
