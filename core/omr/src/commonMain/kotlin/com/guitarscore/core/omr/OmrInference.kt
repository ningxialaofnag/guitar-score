package com.guitarscore.core.omr

import kotlin.time.TimeSource

/**
 * 平台侧注入的 ONNX 会话输出：一个批次的 NHWC float32 softmax 概率。
 *
 * 布局与 oemer 一致：`probabilities[((b * window + y) * window + x) * channels + c]`，
 * `channels` 与 [OmrModelSpec.outputChannels] 相同（unet_big 3、seg_net 4）。
 * [OmrInference] 负责校验形状并把各窗口平均后 argmax；适配器只负责张量搬运。
 */
data class OmrSessionOutput(
    val batch: Int,
    val window: Int,
    val channels: Int,
    val probabilities: FloatArray,
) {
    /** 第 [batchIndex] 个窗口内 (x, y) 第 [channel] 类的概率。越界是调用方缺陷。 */
    fun valueAt(batchIndex: Int, x: Int, y: Int, channel: Int): Float {
        require(batchIndex in 0 until batch) { "batchIndex 越界：$batchIndex / $batch" }
        require(x in 0 until window && y in 0 until window) { "窗口坐标越界：($x, $y) / ${window}x$window" }
        require(channel in 0 until channels) { "通道越界：$channel / $channels" }
        val index = ((batchIndex * window + y) * window + x) * channels + channel
        return probabilities[index]
    }
}

/**
 * 平台侧 ONNX Runtime 适配层要实现的唯一接口（T-0507 会话注入边界）。
 *
 * core 模块不依赖 `onnxruntime`（契约要求零平台依赖，jvm/iosArm64 共用同一份字节码）。
 * 各端写法都只是：把 [OmrInputBatch.rgbUint8] 当 uint8 NHWC `[batch, window, window, 3]`
 * 喂给 `input`，取 [spec] 的 [OmrModelSpec.outputName] 输出转成 float32，包成
 * [OmrSessionOutput] 返回。输入名在 oemer 两个模型里都叫 `input`（不要信 arch.json）。
 *
 * 约定：一次 [run] 只处理一个 [OmrInputBatch]；返回的窗口、通道、批次必须与输入一致，
 * 窗口顺序与批次内顺序不变（行优先、先 y 后 x）。任何不一致由 [OmrInference] 显式拒绝。
 * 会话抛出的异常原样向上传播，本层不吞。
 */
interface OmrInferenceSession {
    /** 必须同时描述窗口、输出通道数与 ONNX 输出名；[OmrInference] 用它核对预处理与输出。 */
    val spec: OmrModelSpec

    fun run(input: OmrInputBatch): OmrSessionOutput
}

/**
 * 一页的重叠窗口合并结果：每个像素取所有覆盖窗口的平均概率再 argmax。
 *
 * 与 oemer `inference.py` 的合并完全同算法（累加后除以覆盖次数，再取最大类且并列时取
 * 编号较小的类，同 `np.argmax`）。保留平均后的各类概率，供后续提取（找谱线/符头/符号）
 * 用置信度，不需要重新跑模型。
 */
class OmrClassMap(
    val width: Int,
    val height: Int,
    val channels: Int,
    private val classIds: ByteArray,
    private val meanProbabilities: FloatArray,
    /** 参与平均的窗口数；与预处理结果的窗口数一致。 */
    val patchCount: Int,
) {
    init {
        require(width > 0 && height > 0) { "类别图尺寸必须为正：${width}x$height" }
        require(channels in 2..MAX_CHANNELS) { "通道数须在 [2, $MAX_CHANNELS]：$channels" }
        require(classIds.size == width * height) { "类别图大小 ${classIds.size} 与尺寸不符" }
        require(meanProbabilities.size == width * height * channels) { "概率图大小与尺寸不符" }
    }

    /** (x, y) 处平均概率最大的类别（并列时取编号小的）。 */
    fun classAt(x: Int, y: Int): Int {
        require(x in 0 until width && y in 0 until height) { "坐标越界：($x, $y) / ${width}x$height" }
        return classIds[y * width + x].toInt() and 0xFF
    }

    /** (x, y) 处第 [channel] 类、跨重叠窗口平均后的概率。 */
    fun probabilityAt(x: Int, y: Int, channel: Int): Float {
        require(x in 0 until width && y in 0 until height) { "坐标越界：($x, $y) / ${width}x$height" }
        require(channel in 0 until channels) { "通道越界：$channel / $channels" }
        return meanProbabilities[(y * width + x) * channels + channel]
    }

    /** 每个类别覆盖的像素数（下标 = 类别编号）。 */
    fun classCounts(): IntArray {
        val counts = IntArray(channels)
        for (id in classIds) counts[id.toInt() and 0xFF]++
        return counts
    }

    /** 行优先下标处的类别编号，供同模块的连通域提取用（省掉每像素的越界检查）。 */
    internal fun classIdAtIndex(index: Int): Int = classIds[index].toInt() and 0xFF

    /** 行优先下标处第 [channel] 类的平均概率，供同模块的连通域提取用。 */
    internal fun probabilityAtIndex(index: Int, channel: Int): Float = meanProbabilities[index * channels + channel]

    companion object {
        /** 与 [OmrModelSpec.MAX_OUTPUT_CHANNELS] 一致：类别用字节存。 */
        const val MAX_CHANNELS = 128
    }
}

/**
 * 把若干重叠窗口的逐窗类别概率合并成整页类别图（oemer `inference.py` 的合并步骤）。
 *
 * 用法：构造时给定整页尺寸（[width]/[height]、窗口边长 [window]、类别数 [channels]），
 * 对每个窗口调用一次 [addPatch]（位置是缩放后页面的左上角），最后 [finish]。
 * 每个像素至少要被一个窗口覆盖，否则 [finish] 报错而不是悄悄留黑；这也是边缘窗口
 * 需要平移回图内的原因。
 *
 * 单独做成类而不是藏进 [OmrInference]，是为了让平台侧想自己调度批次/流式喂输出时
 * 也能复用同一份合并语义；[OmrInference] 是标准的「预处理 → 会话 → 合并」封装。
 */
class OmrOutputMerger(
    val width: Int,
    val height: Int,
    val window: Int,
    val channels: Int,
) {
    private val sums: FloatArray
    private val counts: IntArray
    private var addedPatches = 0
    private var finished = false

    init {
        require(width > 0 && height > 0) { "页面尺寸必须为正：${width}x$height" }
        require(window >= 1) { "窗口边长必须为正：$window" }
        require(window <= width && window <= height) {
            "窗口 ${window}x$window 不能大于页面 ${width}x$height（应先补边）"
        }
        require(channels in 2..OmrClassMap.MAX_CHANNELS) { "通道数须在 [2, ${OmrClassMap.MAX_CHANNELS}]：$channels" }
        require(width.toLong() * height * channels <= Int.MAX_VALUE) {
            "合并缓冲区超过 Int 上限：${width}x${height}x$channels"
        }
        sums = FloatArray(width * height * channels)
        counts = IntArray(width * height)
    }

    /** 加入一个完整窗口的概率（长度必须为 `window × window × channels`）。 */
    fun addPatch(position: PatchPosition, probabilities: FloatArray) {
        addPatch(position, probabilities, 0)
    }

    /** 加入存放在 [probabilities] 中从 [offset] 开始的一个窗口（零拷贝，供批次输出用）。 */
    internal fun addPatch(position: PatchPosition, probabilities: FloatArray, offset: Int) {
        check(!finished) { "合并器已经 finish 过，不能再加窗口（finish 是一次性的）" }
        require(position.left >= 0 && position.top >= 0) { "窗口位置不能为负：$position" }
        require(position.left + window <= width && position.top + window <= height) {
            "窗口 $position + ${window}x$window 超出页面 ${width}x$height"
        }
        val plane = window.toLong() * window * channels
        require(plane <= Int.MAX_VALUE) { "单个窗口张量超过 Int 上限" }
        require(offset >= 0 && offset.toLong() + plane <= probabilities.size) {
            "窗口概率长度不足：需要 $plane（偏移 $offset），实际 ${probabilities.size}"
        }

        for (dy in 0 until window) {
            val pageRow = (position.top + dy) * width
            val patchRow = (dy * window) * channels
            for (dx in 0 until window) {
                val pixel = pageRow + position.left + dx
                counts[pixel]++
                var src = offset + patchRow + dx * channels
                var dst = pixel * channels
                for (c in 0 until channels) {
                    sums[dst] += probabilities[src]
                    src++
                    dst++
                }
            }
        }
        addedPatches++
    }

    /**
     * 平均重叠窗口并取 argmax，得到整页类别图。**一次性**：成功后不能再 [addPatch] 或再次
     * [finish]（平均就地覆盖累加缓冲，省掉一整份与页面等大的概率图，移动端峰值内存约减半）。
     *
     * @throws IllegalStateException 一个窗口都没加过、有像素未被任何窗口覆盖，或已经 finish 过。
     */
    fun finish(): OmrClassMap {
        check(!finished) { "合并器已经 finish 过（finish 是一次性的）" }
        check(addedPatches > 0) { "没有任何窗口输出可合并" }
        for (pixel in counts.indices) {
            check(counts[pixel] > 0) { "像素 (${pixel % width}, ${pixel / width}) 没有被任何窗口覆盖" }
        }
        val ids = ByteArray(width * height)

        for (pixel in counts.indices) {
            val cover = counts[pixel].toFloat()
            val base = pixel * channels
            var best = 0
            var bestValue = Float.NEGATIVE_INFINITY
            for (c in 0 until channels) {
                // 平均就地写回 sums：它随后成为 OmrClassMap 的概率存储。
                val value = sums[base + c] / cover
                sums[base + c] = value
                if (value > bestValue) {
                    bestValue = value
                    best = c
                }
            }
            ids[pixel] = best.toByte()
        }
        finished = true
        return OmrClassMap(width, height, channels, ids, sums, addedPatches)
    }
}

/** 推理被调用方的取消检查中断（T-0507 协作式取消，在批次之间检查）。 */
class OmrInferenceCancelledException(message: String) : Exception(message)

/** 推理超过 [timeoutMillis] 时间预算（在预处理后与每个批次前后检查）。 */
class OmrInferenceTimeoutException(
    val timeoutMillis: Long,
    val elapsedMillis: Long,
) : Exception("推理超时：已用 $elapsedMillis ms，上限 $timeoutMillis ms") {
    init {
        require(timeoutMillis > 0) { "timeoutMillis 必须为正：$timeoutMillis" }
    }
}

/**
 * 一次推理运行的控制选项（T-0507 取消/超时）。
 *
 * - [isCancelled]：协作式取消检查，在预处理前、预处理后、每个会话批次前后调用；
 * - [timeoutMillis]：从调用 `infer`/`inferPreprocessed` 起算的时间预算；null 表示不限制；
 * - [clockMillis]：可注入的单调时钟（毫秒，用于测试）；为 null 时用
 *   `kotlin.time.TimeSource.Monotonic`。
 *
 * 注意：`session.run` 本身是阻塞调用，无法被抢占；超时/取消只在批次边界生效，
 * 也就是说单批耗时会完整跑完。
 */
class OmrRunOptions(
    val isCancelled: () -> Boolean = { false },
    val timeoutMillis: Long? = null,
    val clockMillis: (() -> Long)? = null,
) {
    init {
        require(timeoutMillis == null || timeoutMillis > 0) { "timeoutMillis 必须为正：$timeoutMillis" }
    }
}

private class OmrRunGuard(options: OmrRunOptions?) {
    private val isCancelled: () -> Boolean = options?.isCancelled ?: { false }
    private val timeoutMillis: Long? = options?.timeoutMillis
    private val clockMillis: (() -> Long)? = options?.clockMillis
    private val mark = TimeSource.Monotonic.markNow()
    private val startMillis: Long = clockMillis?.invoke() ?: 0L

    fun check(stage: String) {
        if (isCancelled()) throw OmrInferenceCancelledException("推理已取消：$stage")
        val timeout = timeoutMillis ?: return
        val elapsed = if (clockMillis != null) clockMillis.invoke() - startMillis else mark.elapsedNow().inWholeMilliseconds
        if (elapsed > timeout) throw OmrInferenceTimeoutException(timeout, elapsed)
    }
}

/**
 * `core/omr` 推理封装：预处理 → 平台会话 → 重叠窗口合并（平均 + argmax）。
 *
 * 这是 T-0507「onnxruntime 会话注入」的共享层入口：平台侧只需提供一个 [OmrInferenceSession]，
 * 这里不触碰任何平台 API。同一入口既能跑 unet_big（3 类），也能跑 seg_net（4 类），
 * 差别完全由 [OmrModelSpec] 描述。输入图像先按 [OmrPreprocessor] 缩放到 3.675M 像素并切窗。
 *
 * 线程：本类无可变状态，可在任意线程调用；会话是否线程安全由平台适配器决定。
 * 取消/超时通过 [OmrRunOptions] 在预处理后与每个批次前后协作式检查。
 */
class OmrInference(
    private val session: OmrInferenceSession,
    preprocessor: OmrPreprocessor? = null,
) {
    /**
     * 本推理封装使用的预处理器。公开它以便上层（例如 [OmrPageRecognizer]）用
     * [OmrPreprocessor.preparePage] 得到与类别图**同一坐标系**的页面做版面切分，
     * 而不必再硬编码一次缩放参数。
     */
    val preprocessor: OmrPreprocessor = preprocessor ?: OmrPreprocessor(session.spec)

    init {
        require(this.preprocessor.spec == session.spec) {
            "预处理规格 ${this.preprocessor.spec} 与会话规格 ${session.spec} 不一致"
        }
    }

    /** 对一页灰度图跑完整推理，返回缩放后页面的类别图（坐标在缩放后坐标系）。 */
    fun infer(image: GrayImage, options: OmrRunOptions? = null): OmrClassMap {
        val guard = OmrRunGuard(options)
        guard.check("预处理前")
        val page = preprocessor.preprocess(image)
        return inferPrepared(page, guard)
    }

    /** 对已预处理好的页面跑推理（平台侧想复用切窗结果或分步处理时用）。 */
    fun inferPreprocessed(page: OmrPreprocessedPage, options: OmrRunOptions? = null): OmrClassMap =
        inferPrepared(page, OmrRunGuard(options))

    private fun inferPrepared(page: OmrPreprocessedPage, guard: OmrRunGuard): OmrClassMap {
        val spec = page.spec
        require(spec == preprocessor.spec) {
            "预处理结果规格 $spec 与处理器规格 ${preprocessor.spec} 不一致"
        }
        require(spec == session.spec) {
            "预处理规格 $spec 与会话规格 ${session.spec} 不一致"
        }
        val window = spec.patchSize
        val channels = spec.outputChannels
        val merger = OmrOutputMerger(page.scaledWidth, page.scaledHeight, window, channels)
        val patchValues = window.toLong() * window * channels
        require(patchValues <= Int.MAX_VALUE) { "单个窗口张量超过 Int 上限" }

        guard.check("预处理后")
        var positionIndex = 0
        var batchNumber = 1
        for (input in page.batches) {
            guard.check("第 $batchNumber 批之前")
            require(input.spec == spec) { "输入批次规格 ${input.spec} 与页面规格 $spec 不一致" }
            require(input.batch >= 1) { "输入批次的 batch 必须 ≥1：${input.batch}" }
            require(input.window == window) { "输入批次窗口 ${input.window} 与模型窗口 $window 不一致" }
            require(input.rgbUint8.size.toLong() == input.batch.toLong() * window * window * 3) {
                "输入批次的像素字节数 ${input.rgbUint8.size} 不符"
            }
            require(positionIndex + input.batch <= page.positions.size) {
                "输入批次数超过窗口位置数：${positionIndex + input.batch} > ${page.positions.size}"
            }

            val output = session.run(input)
            require(output.batch == input.batch) {
                "会话返回 batch=${output.batch}，输入 batch=${input.batch}"
            }
            require(output.window == window) { "会话返回窗口 ${output.window}，模型窗口 $window" }
            require(output.channels == channels) { "会话返回通道 ${output.channels}，模型通道 $channels" }
            require(output.probabilities.size.toLong() == patchValues * output.batch) {
                "会话输出长度 ${output.probabilities.size} 应为 $patchValues × ${output.batch}"
            }

            for (b in 0 until output.batch) {
                // 输入批次顺序与 positions 一一对应（行优先），会话不得重排或丢窗。
                merger.addPatch(
                    position = page.positions[positionIndex],
                    probabilities = output.probabilities,
                    offset = b * patchValues.toInt(),
                )
                positionIndex++
            }
            guard.check("第 $batchNumber 批之后")
            batchNumber++
        }
        require(positionIndex == page.positions.size) {
            "会话只覆盖了 $positionIndex / ${page.positions.size} 个窗口"
        }
        return merger.finish()
    }
}
