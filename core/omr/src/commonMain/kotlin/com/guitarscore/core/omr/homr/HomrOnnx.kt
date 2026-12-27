/*
 * Platform-neutral ONNX Runtime abstraction for the homr port (P2, M1b).
 *
 * This file is original integration code written for the homr port; it is kept
 * in the AGPL-3.0-or-later homr package so that the boundary of the derivative
 * work stays unambiguous. See core/omr/LICENSE-HOMR.md.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

/** Tensor element types actually used by the six homr 1.0.0 ONNX models. */
enum class HomrDtype { FLOAT32, FLOAT16, INT64 }

/** A tensor handed to or returned from a [HomrOnnxSession]. Immutable by convention. */
sealed interface HomrTensor {
    val dtype: HomrDtype
    val shape: LongArray
    val elementCount: Long

    fun validate() {
        val product = shape.fold(1L) { acc, dim ->
            require(dim >= 0) { "Negative dimension in shape ${shape.contentToString()}" }
            acc * dim
        }
        require(product == elementCount) {
            "shape ${shape.contentToString()} has $product elements, data has $elementCount"
        }
    }
}

class HomrFloatTensor(override val shape: LongArray, val data: FloatArray) : HomrTensor {
    override val dtype: HomrDtype = HomrDtype.FLOAT32
    override val elementCount: Long get() = data.size.toLong()
    init { validate() }
}

/** IEEE-754 binary16 stored as raw 16-bit patterns (needed if a platform runs fp16 models). */
class HomrHalfTensor(override val shape: LongArray, val data: ShortArray) : HomrTensor {
    override val dtype: HomrDtype = HomrDtype.FLOAT16
    override val elementCount: Long get() = data.size.toLong()
    init { validate() }
}

class HomrInt64Tensor(override val shape: LongArray, val data: LongArray) : HomrTensor {
    override val dtype: HomrDtype = HomrDtype.INT64
    override val elementCount: Long get() = data.size.toLong()
    init { validate() }
}

/** Static description of one session input or output. `-1` / null dimensions are symbolic (batch, seq). */
data class HomrTensorInfo(
    val name: String,
    val shape: List<Long?>,
    val dtype: HomrDtype,
)

/**
 * 平台侧 ONNX Runtime 适配器要实现的接口（JVM 对照 → Android ORT → iOS ORT C API）。
 *
 * 与现有 oemer 用的 [com.guitarscore.core.omr.OmrInferenceSession] 不同，homr 的 6 个模型
 * 需要：float32/float16 与 int64 输入、多个具名输入、多个具名输出（decoder 有 39 个输入/39 个
 * 输出，KV cache 按 `cache_in0..31`/`cache_out0..31` 传递）。适配器只搬张量，不做数学运算。
 * 一次 [run] 的 `inputs` 必须恰好提供必填输入；`outputs` 为空表示取全部输出。
 */
interface HomrOnnxSession {
    val inputInfos: List<HomrTensorInfo>
    val outputInfos: List<HomrTensorInfo>

    fun run(inputs: Map<String, HomrTensor>, outputs: Set<String> = emptySet()): Map<String, HomrTensor>

    fun close()
}

/** Names/shapes from the six released homr 1.0.0 ONNX files (verified with onnxruntime 1.32.0). */
object HomrOnnxModels {
    const val SEGNET_INPUT = "input"          // [batch, 3, 320, 320] f32
    const val SEGNET_OUTPUT = "output"        // [batch, 6, 320, 320] f32
    const val ENCODER_INPUT = "input"         // [1, 1, 256, 1280] f32
    const val ENCODER_OUTPUT = "output"       // [1, 1280, 512] f32
    const val DECODER_RHYTHMS = "rhythms"     // [1, 1] i64
    const val DECODER_PITCHS = "pitchs"
    const val DECODER_LIFTS = "lifts"
    const val DECODER_ARTICULATIONS = "articulations"
    const val DECODER_SLURS = "slurs"
    const val DECODER_CONTEXT = "context"     // [1, cache_exists, 512] f32
    const val DECODER_CACHE_LEN = "cache_len" // [1] i64
    const val DECODER_OUT_RHYTHMS = "out_rhythms"       // [1, 1, 285]
    const val DECODER_OUT_PITCHS = "out_pitchs"         // [1, 1, 72]
    const val DECODER_OUT_LIFTS = "out_lifts"           // [1, 1, 7]
    const val DECODER_OUT_POSITIONS = "out_positions"   // [1, 1, 5]
    const val DECODER_OUT_ARTICULATIONS = "out_articulations" // [1, 1, 96]
    const val DECODER_OUT_SLURS = "out_slurs"           // [1, 1, 17]
    const val DECODER_OUT_ATTENTION = "attention"       // [2] f32

    const val DECODER_DEPTH = 8
    const val DECODER_HEADS = 8
    const val DECODER_HEAD_DIM = 64
    const val DECODER_CACHE_LAYERS = DECODER_DEPTH * 4 // 32
    const val DECODER_MAX_SEQ_LEN = 608

    const val SEGNET_PATCH = 320
    const val ENCODER_HEIGHT = 256
    const val ENCODER_WIDTH = 1280
    const val PAGE_TARGET_WIDTH = 1920

    const val STAFF_RELATIONS_INPUT = "crop"     // [batch, 5, 96, 96]
    const val STAFF_PIECES_CROP = "crop"         // [batch, 5, 40, 192]
    const val STAFF_PIECES_FEATURES = "features" // [batch, 5]
    const val STAFF_RELATIONS_OUTPUT = "logits"  // [batch, 3] (or [batch, 2] for pieces)

    const val NUMBERS_INPUT = "crops"            // [batch, 1, 80, 48] f32
    const val NUMBERS_NUMERATOR = "numerator"    // [batch, 2, 11]
    const val NUMBERS_DENOMINATOR = "denominator" // [batch, 7]
    const val NUMBERS_COUNT = "count"            // [batch, 3, 11]

    fun cacheInputName(index: Int): String = "cache_in$index"
    fun cacheOutputName(index: Int): String = "cache_out$index"
}
