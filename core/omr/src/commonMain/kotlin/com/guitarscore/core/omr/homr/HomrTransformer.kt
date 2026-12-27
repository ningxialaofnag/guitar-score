/*
 * Kotlin port of homr 1.0.0 transformer inference (Tromr encoder/decoder and
 * Staff2Score orchestration) plus the TrOmr staff canvas helpers and the cv2.resize
 * INTER_LINEAR 8-bit path used by homr's staff_parsing.py.
 *
 * Derived from homr (https://github.com/liebharc/homr) 1.0.0:
 *   homr/transformer/configs.py
 *   homr/transformer/encoder_inference.py
 *   homr/transformer/decoder_inference.py
 *   homr/transformer/staff2score.py
 *   homr/transformer/vocabulary.py (token strings via HomrVocabularyMaps)
 *   homr/staff_parsing.py (get_tr_omr_canvas_size, _canvas_y_offset,
 *     center_image_on_canvas, add_image_into_tr_omr_canvas)
 * The INTER_LINEAR resize helper follows OpenCV 5.1.0
 * (modules/imgproc/src/resize.cpp, 8-bit single-channel linear and 2x2 area-fast paths).
 * Copyright (c) the homr contributors.
 *
 * The ONNX orchestration, fp16 bit conversion and JVM/KMP integration helpers are
 * original integration code kept in this AGPL package so the boundary of the
 * derivative work stays unambiguous. See core/omr/LICENSE-HOMR.md.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.GrayImage
import kotlin.math.abs
import kotlin.math.floor

/**
 * homr `Config` values that shape the transformer I/O. They must match the released
 * homr 1.0.0 ONNX models (see [HomrOnnxModels]).
 */
object HomrTransformerConfig {
    const val CHANNELS = 1
    const val PATCH_SIZE = 16
    const val MAX_HEIGHT = 256
    const val MAX_WIDTH = 1280
    const val MAX_SEQ_LEN = 608

    /** Sequence symbols: rhythm vocab indices 0/1/2 are PAD/BOS/EOS. */
    const val PAD_TOKEN = 0
    const val BOS_TOKEN = 1
    const val EOS_TOKEN = 2

    /** `nonote = "."` has vocab index 0 in pitch/lift/articulation/slur/position. */
    const val NONOTE_TOKEN = 0

    const val ENCODER_DIM = 512
    const val DECODER_DEPTH = 8
    const val DECODER_HEADS = 8
    const val DECODER_HEAD_DIM = 64
    const val DECODER_CACHE_LAYERS = DECODER_DEPTH * 4

    /** ConvertToArray normalization constants. */
    const val MEAN = 0.7931
    const val STD = 0.1738
}

/**
 * homr `ConvertToArray` (staff2score.py): 8-bit grayscale image in row-major order ->
 * float32 NCHW `[1, 1, 256, 1280]` with `(pixel / 255 - 0.7931) / 0.1738`.
 *
 * The reference performs the arithmetic in numpy float64 and casts to float32 at the
 * end, so this port computes in Double before narrowing.
 */
object HomrConvertToArray {
    fun normalize(image: ByteArray): HomrFloatTensor {
        require(image.size == HomrTransformerConfig.MAX_HEIGHT * HomrTransformerConfig.MAX_WIDTH) {
            "expected a ${HomrTransformerConfig.MAX_HEIGHT}x${HomrTransformerConfig.MAX_WIDTH} " +
                "grayscale image, got ${image.size} bytes"
        }
        val out = FloatArray(image.size)
        for (i in image.indices) {
            val value = (image[i].toInt() and 0xFF).toDouble() / 255.0
            out[i] = ((value - HomrTransformerConfig.MEAN) / HomrTransformerConfig.STD).toFloat()
        }
        return HomrFloatTensor(
            longArrayOf(
                1L,
                HomrTransformerConfig.CHANNELS.toLong(),
                HomrTransformerConfig.MAX_HEIGHT.toLong(),
                HomrTransformerConfig.MAX_WIDTH.toLong(),
            ),
            out,
        )
    }

    fun normalize(image: GrayImage): HomrFloatTensor {
        require(image.width == HomrTransformerConfig.MAX_WIDTH && image.height == HomrTransformerConfig.MAX_HEIGHT) {
            "expected a ${HomrTransformerConfig.MAX_WIDTH}x${HomrTransformerConfig.MAX_HEIGHT} " +
                "GrayImage, got ${image.width}x${image.height}"
        }
        return normalize(image.pixels)
    }
}

/**
 * homr `Encoder` (encoder_inference.py): runs the Tromr encoder ONNX session.
 * `input [1,1,256,1280] -> output [1,1280,512]`; returns float32 context.
 *
 * fp16 sessions are supported by converting inputs to IEEE-754 binary16 and outputs
 * back to float32; the released fp32 models are the default path.
 */
class HomrTransformerEncoder(private val session: HomrOnnxSession) {
    private val inputDtype: HomrDtype
    private val outputDtype: HomrDtype

    init {
        val input = session.inputInfos.singleOrNull { it.name == HomrOnnxModels.ENCODER_INPUT }
            ?: error(
                "encoder session must have exactly one '${HomrOnnxModels.ENCODER_INPUT}' input, " +
                    "got ${session.inputInfos.map { it.name }}",
            )
        require(session.inputInfos.size == 1) {
            "encoder session has unexpected extra inputs ${session.inputInfos.map { it.name }}"
        }
        require(input.dtype == HomrDtype.FLOAT32 || input.dtype == HomrDtype.FLOAT16) {
            "encoder input must be float32 or float16, model has ${input.dtype}"
        }
        inputDtype = input.dtype
        requireDimensions(
            input.shape,
            longArrayOf(
                1L,
                HomrTransformerConfig.CHANNELS.toLong(),
                HomrTransformerConfig.MAX_HEIGHT.toLong(),
                HomrTransformerConfig.MAX_WIDTH.toLong(),
            ),
            "encoder input",
        )
        val output = session.outputInfos.singleOrNull { it.name == HomrOnnxModels.ENCODER_OUTPUT }
            ?: error(
                "encoder session must have exactly one '${HomrOnnxModels.ENCODER_OUTPUT}' output, " +
                    "got ${session.outputInfos.map { it.name }}",
            )
        require(output.dtype == HomrDtype.FLOAT32 || output.dtype == HomrDtype.FLOAT16) {
            "encoder output must be float32 or float16, model has ${output.dtype}"
        }
        outputDtype = output.dtype
        requireDimensions(
            output.shape,
            longArrayOf(1L, HomrTransformerConfig.MAX_WIDTH.toLong(), HomrTransformerConfig.ENCODER_DIM.toLong()),
            "encoder output",
        )
    }

    /** Equivalent to Python `Encoder.generate(x)`; returns float32 `[1, 1280, 512]`. */
    fun generate(x: HomrFloatTensor): HomrFloatTensor {
        require(
            x.shape.contentEquals(
                longArrayOf(
                    1L,
                    HomrTransformerConfig.CHANNELS.toLong(),
                    HomrTransformerConfig.MAX_HEIGHT.toLong(),
                    HomrTransformerConfig.MAX_WIDTH.toLong(),
                ),
            ),
        ) { "encoder input shape must be [1, 1, 256, 1280], got ${x.shape.contentToString()}" }
        val bound: HomrTensor = when (inputDtype) {
            HomrDtype.FLOAT32 -> x
            HomrDtype.FLOAT16 -> HomrHalfTensor(
                x.shape,
                ShortArray(x.data.size) { homrFloatToHalfBits(x.data[it]) },
            )
            else -> error("unsupported encoder input dtype $inputDtype")
        }
        val outputs = session.run(mapOf(HomrOnnxModels.ENCODER_INPUT to bound), setOf(HomrOnnxModels.ENCODER_OUTPUT))
        val raw = outputs[HomrOnnxModels.ENCODER_OUTPUT]
            ?: error("encoder session returned no '${HomrOnnxModels.ENCODER_OUTPUT}' output")
        return when (raw) {
            is HomrFloatTensor -> raw
            is HomrHalfTensor -> HomrFloatTensor(
                raw.shape,
                FloatArray(raw.data.size) { homrHalfBitsToFloat(raw.data[it]) },
            )
            else -> error("unexpected encoder output tensor $raw")
        }
    }

    private fun requireDimensions(actual: List<Long?>, expected: LongArray, what: String) {
        require(actual.size == expected.size) { "$what rank ${actual.size} != expected ${expected.size}" }
        for (i in expected.indices) {
            val dim = actual[i]
            require(dim == null || dim == expected[i]) {
                "$what dim $i is $dim, expected ${expected[i]} (shape=$actual)"
            }
        }
    }
}

/**
 * homr `ScoreDecoder` (decoder_inference.py): greedy autoregressive decoding with the
 * decoder's 32 KV-cache tensors.
 *
 * Exactly mirrors the reference loop:
 * - six branches; rhythm starts at BOS (1), the other four autoregressive branches
 *   start at nonote (0); position is output-only;
 * - on step 0 the full encoder context `[1, 1280, 512]` is passed, afterwards only
 *   `context[:, :1]` (`[1, 1, 512]`);
 * - `cache_len` is int64 `[step]`; caches are `[1, 8, 0, 64]` initially and each
 *   step's `cache_out0..31` feeds the next `cache_in0..31`;
 * - stop when the rhythm argmax equals EOS (2) without emitting that token.
 */
class HomrTransformerDecoder(
    private val session: HomrOnnxSession,
    private val vocab: HomrVocabularyMaps = HomrVocabularyMaps(),
    private val maxSeqLen: Int = HomrTransformerConfig.MAX_SEQ_LEN,
) {
    private val expectedInputNames: Set<String>
    private val expectedOutputNames: Set<String>
    private val contextDtype: HomrDtype
    private val cacheDtype: HomrDtype

    init {
        require(maxSeqLen >= 1) { "maxSeqLen must be >= 1: $maxSeqLen" }
        val layers = HomrTransformerConfig.DECODER_CACHE_LAYERS
        expectedInputNames = LinkedHashSet<String>().apply {
            add(HomrOnnxModels.DECODER_RHYTHMS)
            add(HomrOnnxModels.DECODER_PITCHS)
            add(HomrOnnxModels.DECODER_LIFTS)
            add(HomrOnnxModels.DECODER_ARTICULATIONS)
            add(HomrOnnxModels.DECODER_SLURS)
            add(HomrOnnxModels.DECODER_CONTEXT)
            add(HomrOnnxModels.DECODER_CACHE_LEN)
            for (i in 0 until layers) add(HomrOnnxModels.cacheInputName(i))
        }
        expectedOutputNames = LinkedHashSet<String>().apply {
            add(HomrOnnxModels.DECODER_OUT_RHYTHMS)
            add(HomrOnnxModels.DECODER_OUT_PITCHS)
            add(HomrOnnxModels.DECODER_OUT_LIFTS)
            add(HomrOnnxModels.DECODER_OUT_POSITIONS)
            add(HomrOnnxModels.DECODER_OUT_ARTICULATIONS)
            add(HomrOnnxModels.DECODER_OUT_SLURS)
            add(HomrOnnxModels.DECODER_OUT_ATTENTION)
            for (i in 0 until layers) add(HomrOnnxModels.cacheOutputName(i))
        }
        val actualInputNames = session.inputInfos.map { it.name }.toSet()
        require(actualInputNames == expectedInputNames) {
            "decoder session inputs do not match homr 1.0.0: missing=${expectedInputNames - actualInputNames}, " +
                "extra=${actualInputNames - expectedInputNames}"
        }
        val actualOutputNames = session.outputInfos.map { it.name }.toSet()
        require(actualOutputNames == expectedOutputNames) {
            "decoder session outputs do not match homr 1.0.0: missing=${expectedOutputNames - actualOutputNames}, " +
                "extra=${actualOutputNames - expectedOutputNames}"
        }
        val inputs = session.inputInfos.associateBy { it.name }
        val outputs = session.outputInfos.associateBy { it.name }

        val tokenInputs = listOf(
            HomrOnnxModels.DECODER_RHYTHMS,
            HomrOnnxModels.DECODER_PITCHS,
            HomrOnnxModels.DECODER_LIFTS,
            HomrOnnxModels.DECODER_ARTICULATIONS,
            HomrOnnxModels.DECODER_SLURS,
            HomrOnnxModels.DECODER_CACHE_LEN,
        )
        for (name in tokenInputs) {
            val info = inputs.getValue(name)
            require(info.dtype == HomrDtype.INT64) { "decoder input '$name' must be int64, model has ${info.dtype}" }
        }
        contextDtype = inputs.getValue(HomrOnnxModels.DECODER_CONTEXT).dtype
        require(contextDtype == HomrDtype.FLOAT32 || contextDtype == HomrDtype.FLOAT16) {
            "decoder context input must be float32/float16, model has $contextDtype"
        }
        require(session.inputInfos.first { it.name == HomrOnnxModels.DECODER_CONTEXT }.shape.size == 3) {
            "decoder context input must have rank 3"
        }
        cacheDtype = inputs.getValue(HomrOnnxModels.cacheInputName(0)).dtype
        require(cacheDtype == HomrDtype.FLOAT32 || cacheDtype == HomrDtype.FLOAT16) {
            "decoder cache input must be float32/float16, model has $cacheDtype"
        }
        for (i in 0 until layers) {
            val info = inputs.getValue(HomrOnnxModels.cacheInputName(i))
            require(info.dtype == cacheDtype) {
                "decoder input '${info.name}' dtype ${info.dtype} differs from cache dtype $cacheDtype"
            }
            require(info.shape.size == 4) { "decoder input '${info.name}' must have rank 4, got ${info.shape}" }
            val expectedCacheOutput = outputs.getValue(HomrOnnxModels.cacheOutputName(i))
            require(expectedCacheOutput.dtype == HomrDtype.FLOAT32 || expectedCacheOutput.dtype == HomrDtype.FLOAT16) {
                "decoder output '${expectedCacheOutput.name}' must be float32/float16, got ${expectedCacheOutput.dtype}"
            }
            require(expectedCacheOutput.shape.size == 4) {
                "decoder output '${expectedCacheOutput.name}' must have rank 4, got ${expectedCacheOutput.shape}"
            }
        }
        // Logit/attention outputs: float, with vocabulary-sized last dimension.
        val logits = listOf(
            HomrOnnxModels.DECODER_OUT_RHYTHMS to vocab.rhythm.size,
            HomrOnnxModels.DECODER_OUT_PITCHS to vocab.pitch.size,
            HomrOnnxModels.DECODER_OUT_LIFTS to vocab.lift.size,
            HomrOnnxModels.DECODER_OUT_POSITIONS to vocab.position.size,
            HomrOnnxModels.DECODER_OUT_ARTICULATIONS to vocab.articulation.size,
            HomrOnnxModels.DECODER_OUT_SLURS to vocab.slur.size,
        )
        for ((name, vocabSize) in logits) {
            val info = outputs.getValue(name)
            require(info.dtype == HomrDtype.FLOAT32 || info.dtype == HomrDtype.FLOAT16) {
                "decoder output '$name' must be float32/float16, got ${info.dtype}"
            }
            require(info.shape.size == 3) { "decoder output '$name' must have rank 3, got ${info.shape}" }
            val last = info.shape[2]
            require(last == null || last == vocabSize.toLong()) {
                "decoder output '$name' has last dim $last, vocabulary has $vocabSize entries"
            }
        }
        val attention = outputs.getValue(HomrOnnxModels.DECODER_OUT_ATTENTION)
        require(attention.dtype == HomrDtype.FLOAT32 || attention.dtype == HomrDtype.FLOAT16) {
            "decoder output '${attention.name}' must be float32/float16, got ${attention.dtype}"
        }
        val attentionShape = attention.shape
        require(attentionShape.size == 1 && (attentionShape[0] == null || attentionShape[0] == 2L)) {
            "decoder output '${attention.name}' must have shape [2], got $attentionShape"
        }
    }

    /**
     * Equivalent to `ScoreDecoder.generate(start_tokens, nonote_tokens, context=context)`.
     *
     * @param context encoder output `[1, T, 512]` (normally T=1280).
     * @param startToken initial rhythm token (BOS=1 in Staff2Score).
     * @param nonoteToken initial token for pitch/lift/articulation/slur (nonote=0).
     */
    fun generate(
        context: HomrFloatTensor,
        startToken: Long = HomrTransformerConfig.BOS_TOKEN.toLong(),
        nonoteToken: Long = HomrTransformerConfig.NONOTE_TOKEN.toLong(),
        isCancelled: (() -> Boolean)? = null,
    ): List<HomrEncodedSymbol> {
        require(
            context.shape.size == 3 && context.shape[0] == 1L && context.shape[1] >= 1L &&
                context.shape[2] == HomrTransformerConfig.ENCODER_DIM.toLong(),
        ) {
            "decoder context must have shape [1, T>=1, ${HomrTransformerConfig.ENCODER_DIM}], " +
                "got ${context.shape.contentToString()}"
        }
        val dim = HomrTransformerConfig.ENCODER_DIM
        val fullContext = convertFloatTensor(context, contextDtype)
        val reducedContext = convertFloatTensor(
            HomrFloatTensor(longArrayOf(1, 1, dim.toLong()), context.data.copyOfRange(0, dim)),
            contextDtype,
        )

        var lastRhythm = startToken
        var lastPitch = nonoteToken
        var lastLift = nonoteToken
        var lastArticulation = nonoteToken
        var lastSlur = nonoteToken
        var caches: List<HomrTensor> = List(HomrTransformerConfig.DECODER_CACHE_LAYERS) { zeroCache() }
        val symbols = ArrayList<HomrEncodedSymbol>()

        for (step in 0 until maxSeqLen) {
            if (isCancelled?.invoke() == true) throw HomrRecognitionCancelledException()
            val inputs = LinkedHashMap<String, HomrTensor>(expectedInputNames.size)
            inputs[HomrOnnxModels.DECODER_RHYTHMS] = tokenTensor(lastRhythm)
            inputs[HomrOnnxModels.DECODER_PITCHS] = tokenTensor(lastPitch)
            inputs[HomrOnnxModels.DECODER_LIFTS] = tokenTensor(lastLift)
            inputs[HomrOnnxModels.DECODER_ARTICULATIONS] = tokenTensor(lastArticulation)
            inputs[HomrOnnxModels.DECODER_SLURS] = tokenTensor(lastSlur)
            inputs[HomrOnnxModels.DECODER_CONTEXT] = if (step == 0) fullContext else reducedContext
            inputs[HomrOnnxModels.DECODER_CACHE_LEN] = HomrInt64Tensor(longArrayOf(1), longArrayOf(step.toLong()))
            for (i in caches.indices) {
                inputs[HomrOnnxModels.cacheInputName(i)] = caches[i]
            }

            val outputs = session.run(inputs, expectedOutputNames)

            val rhythmIdx = argmax(
                readFloatArray(
                    outputs[HomrOnnxModels.DECODER_OUT_RHYTHMS]
                        ?: error("decoder returned no '${HomrOnnxModels.DECODER_OUT_RHYTHMS}'"),
                    vocab.rhythm.size,
                    HomrOnnxModels.DECODER_OUT_RHYTHMS,
                ),
            )
            val pitchIdx = argmax(
                readFloatArray(
                    outputs[HomrOnnxModels.DECODER_OUT_PITCHS]
                        ?: error("decoder returned no '${HomrOnnxModels.DECODER_OUT_PITCHS}'"),
                    vocab.pitch.size,
                    HomrOnnxModels.DECODER_OUT_PITCHS,
                ),
            )
            val liftIdx = argmax(
                readFloatArray(
                    outputs[HomrOnnxModels.DECODER_OUT_LIFTS]
                        ?: error("decoder returned no '${HomrOnnxModels.DECODER_OUT_LIFTS}'"),
                    vocab.lift.size,
                    HomrOnnxModels.DECODER_OUT_LIFTS,
                ),
            )
            val positionIdx = argmax(
                readFloatArray(
                    outputs[HomrOnnxModels.DECODER_OUT_POSITIONS]
                        ?: error("decoder returned no '${HomrOnnxModels.DECODER_OUT_POSITIONS}'"),
                    vocab.position.size,
                    HomrOnnxModels.DECODER_OUT_POSITIONS,
                ),
            )
            val articulationIdx = argmax(
                readFloatArray(
                    outputs[HomrOnnxModels.DECODER_OUT_ARTICULATIONS]
                        ?: error("decoder returned no '${HomrOnnxModels.DECODER_OUT_ARTICULATIONS}'"),
                    vocab.articulation.size,
                    HomrOnnxModels.DECODER_OUT_ARTICULATIONS,
                ),
            )
            val slurIdx = argmax(
                readFloatArray(
                    outputs[HomrOnnxModels.DECODER_OUT_SLURS]
                        ?: error("decoder returned no '${HomrOnnxModels.DECODER_OUT_SLURS}'"),
                    vocab.slur.size,
                    HomrOnnxModels.DECODER_OUT_SLURS,
                ),
            )

            if (rhythmIdx == HomrTransformerConfig.EOS_TOKEN) break

            val attention = readFloatArray(
                outputs[HomrOnnxModels.DECODER_OUT_ATTENTION]
                    ?: error("decoder returned no '${HomrOnnxModels.DECODER_OUT_ATTENTION}'"),
                2,
                HomrOnnxModels.DECODER_OUT_ATTENTION,
            )
            symbols += HomrEncodedSymbol(
                rhythm = tokenString(vocab.inverseRhythm, rhythmIdx, "rhythm"),
                pitch = tokenString(vocab.inversePitch, pitchIdx, "pitch"),
                lift = tokenString(vocab.inverseLift, liftIdx, "lift"),
                articulation = tokenString(vocab.inverseArticulation, articulationIdx, "articulation"),
                slur = tokenString(vocab.inverseSlur, slurIdx, "slur"),
                position = tokenString(vocab.inversePosition, positionIdx, "position"),
                coordinates = Pair(attention[0], attention[1]),
            )

            lastRhythm = rhythmIdx.toLong()
            lastPitch = pitchIdx.toLong()
            lastLift = liftIdx.toLong()
            lastArticulation = articulationIdx.toLong()
            lastSlur = slurIdx.toLong()
            caches = List(HomrTransformerConfig.DECODER_CACHE_LAYERS) { i ->
                val cacheOut = outputs[HomrOnnxModels.cacheOutputName(i)]
                    ?: error("decoder returned no '${HomrOnnxModels.cacheOutputName(i)}'")
                convertTensorDtype(cacheOut, cacheDtype)
            }
        }
        return symbols
    }

    private fun tokenTensor(value: Long): HomrInt64Tensor =
        HomrInt64Tensor(longArrayOf(1, 1), longArrayOf(value))

    private fun zeroCache(): HomrTensor {
        val shape = longArrayOf(
            1L,
            HomrTransformerConfig.DECODER_HEADS.toLong(),
            0L,
            HomrTransformerConfig.DECODER_HEAD_DIM.toLong(),
        )
        return when (cacheDtype) {
            HomrDtype.FLOAT32 -> HomrFloatTensor(shape, FloatArray(0))
            HomrDtype.FLOAT16 -> HomrHalfTensor(shape, ShortArray(0))
            else -> error("unsupported decoder cache dtype $cacheDtype")
        }
    }

    private fun convertFloatTensor(tensor: HomrFloatTensor, dtype: HomrDtype): HomrTensor = when (dtype) {
        HomrDtype.FLOAT32 -> tensor
        HomrDtype.FLOAT16 -> HomrHalfTensor(
            tensor.shape,
            ShortArray(tensor.data.size) { homrFloatToHalfBits(tensor.data[it]) },
        )
        else -> error("unsupported float tensor dtype $dtype")
    }

    private fun convertTensorDtype(tensor: HomrTensor, dtype: HomrDtype): HomrTensor {
        if (tensor.dtype == dtype) return tensor
        return when (tensor) {
            is HomrFloatTensor -> convertFloatTensor(tensor, dtype)
            is HomrHalfTensor -> {
                val floats = HomrFloatTensor(
                    tensor.shape,
                    FloatArray(tensor.data.size) { homrHalfBitsToFloat(tensor.data[it]) },
                )
                convertFloatTensor(floats, dtype)
            }
            else -> error("unexpected cache tensor dtype ${tensor.dtype}")
        }
    }

    private fun readFloatArray(tensor: HomrTensor, expectedSize: Int, name: String): FloatArray {
        val data = when (tensor) {
            is HomrFloatTensor -> tensor.data
            is HomrHalfTensor -> FloatArray(tensor.data.size) { homrHalfBitsToFloat(tensor.data[it]) }
            else -> error("decoder output '$name' is not a float tensor: ${tensor.dtype}")
        }
        require(data.size == expectedSize) {
            "decoder output '$name' has ${data.size} elements, expected $expectedSize"
        }
        return data
    }

    private fun argmax(values: FloatArray): Int {
        var bestIndex = 0
        var bestValue = values[0]
        for (i in 1 until values.size) {
            if (values[i] > bestValue) {
                bestValue = values[i]
                bestIndex = i
            }
        }
        return bestIndex
    }

    private fun tokenString(inverse: Map<Int, String>, index: Int, branch: String): String =
        inverse[index] ?: error("decoder $branch token index $index is outside the vocabulary")
}

/** Thrown when the caller cancels a run between decoder steps (P3 background task). */
class HomrRecognitionCancelledException : RuntimeException("homr 识别已取消")

/**
 * homr `Staff2Score` (staff2score.py): 256x1280 grayscale staff image -> symbols.
 * Callers own the platform sessions (JVM adapter, Android/iOS ORT) and close them.
 */
class HomrStaffToScore(
    encoderSession: HomrOnnxSession,
    decoderSession: HomrOnnxSession,
    vocab: HomrVocabularyMaps = HomrVocabularyMaps(),
    maxSeqLen: Int = HomrTransformerConfig.MAX_SEQ_LEN,
) {
    private val encoder = HomrTransformerEncoder(encoderSession)
    private val decoder = HomrTransformerDecoder(decoderSession, vocab, maxSeqLen)

    /** Equivalent to `Staff2Score.predict(image)` for a 256x1280 uint8 grayscale image. */
    fun predict(grayImage: ByteArray, isCancelled: (() -> Boolean)? = null): List<HomrEncodedSymbol> {
        if (isCancelled?.invoke() == true) throw HomrRecognitionCancelledException()
        val input = HomrConvertToArray.normalize(grayImage)
        val context = encoder.generate(input)
        if (isCancelled?.invoke() == true) throw HomrRecognitionCancelledException()
        return decoder.generate(context, isCancelled = isCancelled)
    }

    /** GrayImage overload for an already prepared 256x1280 grayscale staff image. */
    fun predict(image: GrayImage, isCancelled: (() -> Boolean)? = null): List<HomrEncodedSymbol> {
        if (isCancelled?.invoke() == true) throw HomrRecognitionCancelledException()
        val input = HomrConvertToArray.normalize(image)
        val context = encoder.generate(input)
        if (isCancelled?.invoke() == true) throw HomrRecognitionCancelledException()
        return decoder.generate(context, isCancelled = isCancelled)
    }
}

/**
 * homr `staff_parsing.py` canvas helpers (`tr_omr_max_height`/`tr_omr_max_width` come
 * from the transformer Config: 256 / 1280).
 *
 * Note on parameter order: Python `get_tr_omr_canvas_size(image_shape, ...)` takes
 * `(height, width)` from `image.shape[:2]` and returns `[width, height]`. This port
 * takes `(imageWidth, imageHeight)` explicitly and returns [HomrImageSize] (width, height).
 */
object HomrTrOmrCanvas {
    /**
     * Port of `get_tr_omr_canvas_size`: aspect-preserving largest size fitting
     * `1280 x (256 - marginTop - marginBottom)`.
     */
    fun getTrOmrCanvasSize(
        imageWidth: Int,
        imageHeight: Int,
        marginTop: Int = 0,
        marginBottom: Int = 0,
    ): HomrImageSize {
        require(imageWidth > 0 && imageHeight > 0) { "image size must be positive: ${imageWidth}x$imageHeight" }
        val maxHeightWithMargin = HomrTransformerConfig.MAX_HEIGHT - marginTop - marginBottom
        require(maxHeightWithMargin > 0) {
            "margins $marginTop/$marginBottom leave no room in ${HomrTransformerConfig.MAX_HEIGHT}px canvas"
        }
        val ratio = maxHeightWithMargin.toDouble() / HomrTransformerConfig.MAX_WIDTH.toDouble()
        return if (imageHeight.toDouble() / imageWidth.toDouble() > ratio) {
            HomrImageSize(
                width = (imageWidth.toDouble() / imageHeight.toDouble() * maxHeightWithMargin).toInt(),
                height = maxHeightWithMargin,
            )
        } else {
            HomrImageSize(
                width = HomrTransformerConfig.MAX_WIDTH,
                height = (imageHeight.toDouble() / imageWidth.toDouble() * HomrTransformerConfig.MAX_WIDTH).toInt(),
            )
        }
    }

    fun getTrOmrCanvasSize(
        image: GrayImage,
        marginTop: Int = 0,
        marginBottom: Int = 0,
    ): HomrImageSize = getTrOmrCanvasSize(image.width, image.height, marginTop, marginBottom)

    /** Port of `_canvas_y_offset` (Python floor division). */
    fun canvasYOffset(resizedHeight: Int, marginTop: Int = 0, marginBottom: Int = 0): Int {
        val maxHeightWithMargin = HomrTransformerConfig.MAX_HEIGHT - marginTop - marginBottom
        return floor((maxHeightWithMargin - resizedHeight) / 2.0).toInt() + marginTop
    }

    /**
     * Port of `center_image_on_canvas`: bilinear-resizes `image` to
     * `canvasWidth x canvasHeight`, then places it at x=0 on a white 1280x256 canvas
     * at `canvasYOffset(canvasHeight, marginTop, marginBottom)`.
     */
    fun centerImageOnCanvas(
        image: GrayImage,
        canvasWidth: Int,
        canvasHeight: Int,
        marginTop: Int = 0,
        marginBottom: Int = 0,
    ): GrayImage {
        val resized = HomrOpenCvResize.resizeLinear(image, canvasWidth, canvasHeight)
        val pixels = ByteArray(HomrTransformerConfig.MAX_WIDTH * HomrTransformerConfig.MAX_HEIGHT) { 0xFF.toByte() }
        val yOffset = canvasYOffset(resized.height, marginTop, marginBottom)
        require(yOffset >= 0 && yOffset + resized.height <= HomrTransformerConfig.MAX_HEIGHT) {
            "resized height ${resized.height} at y=$yOffset does not fit the 256px canvas"
        }
        require(resized.width <= HomrTransformerConfig.MAX_WIDTH) {
            "resized width ${resized.width} exceeds ${HomrTransformerConfig.MAX_WIDTH}"
        }
        for (row in 0 until resized.height) {
            resized.pixels.copyInto(
                destination = pixels,
                destinationOffset = (yOffset + row) * HomrTransformerConfig.MAX_WIDTH,
                startIndex = row * resized.width,
                endIndex = row * resized.width + resized.width,
            )
        }
        return GrayImage(HomrTransformerConfig.MAX_WIDTH, HomrTransformerConfig.MAX_HEIGHT, pixels)
    }

    /** Port of `add_image_into_tr_omr_canvas`. */
    fun addImageIntoTrOmrCanvas(image: GrayImage): GrayImage {
        val size = getTrOmrCanvasSize(image.width, image.height)
        return centerImageOnCanvas(image, size.width, size.height)
    }
}

/**
 * Port of `cv2.resize(..., interpolation=INTER_LINEAR)` for 8-bit single-channel
 * images, following OpenCV 5.1.0's fixed-point implementation:
 * - exact same-size input is copied;
 * - exact 2x2 downscale uses the AREA fast path `(a+b+c+d+2)>>2`;
 * - otherwise separable bilinear with 11-bit coefficients (`INTER_RESIZE_COEF_SCALE=2048`),
 *   `cvRound` (round-half-to-even) coefficient quantization, horizontal int accumulation
 *   and vertical `((b0*(S0>>4))>>16 + (b1*(S1>>4))>>16 + 2)>>2`.
 */
object HomrOpenCvResize {
    private const val COEF_SCALE = 2048 // INTER_RESIZE_COEF_BITS = 11
    private const val DBL_EPSILON = 2.220446049250313E-16

    fun resizeLinear(image: GrayImage, outWidth: Int, outHeight: Int): GrayImage {
        require(outWidth > 0 && outHeight > 0) { "target size must be positive: ${outWidth}x$outHeight" }
        val srcWidth = image.width
        val srcHeight = image.height
        require(srcWidth > 0 && srcHeight > 0) { "source image is empty" }
        if (outWidth == srcWidth && outHeight == srcHeight) {
            return GrayImage(srcWidth, srcHeight, image.pixels.copyOf())
        }

        // cv::resize computes inv_scale = dst/src, hal::resize then scale = 1/inv_scale.
        val invScaleX = outWidth.toDouble() / srcWidth.toDouble()
        val invScaleY = outHeight.toDouble() / srcHeight.toDouble()
        val scaleX = 1.0 / invScaleX
        val scaleY = 1.0 / invScaleY
        val iscaleX = scaleX.toInt()
        val iscaleY = scaleY.toInt()
        val isAreaFast = abs(scaleX - iscaleX) < DBL_EPSILON && abs(scaleY - iscaleY) < DBL_EPSILON
        if (isAreaFast && iscaleX == 2 && iscaleY == 2) {
            return resizeAreaFast2x2(image, outWidth, outHeight)
        }

        // Horizontal coefficient table (x direction clamps sx to [0, sw-1] and fx=0 at edges).
        val xofs = IntArray(outWidth)
        val alpha0 = IntArray(outWidth)
        val alpha1 = IntArray(outWidth)
        var xmax = outWidth
        for (dx in 0 until outWidth) {
            var fx = ((dx + 0.5) * scaleX - 0.5).toFloat()
            var sx = floor(fx.toDouble()).toInt()
            fx -= sx.toFloat()
            if (sx < 0) {
                fx = 0f
                sx = 0
            }
            if (sx + 1 >= srcWidth) {
                if (dx < xmax) xmax = dx
                if (sx >= srcWidth - 1) {
                    fx = 0f
                    sx = srcWidth - 1
                }
            }
            xofs[dx] = sx
            alpha0[dx] = cvRound((1.0f - fx) * COEF_SCALE.toFloat()).coerceIn(-32768, 32767)
            alpha1[dx] = cvRound(fx * COEF_SCALE.toFloat()).coerceIn(-32768, 32767)
        }

        // Vertical coefficient table (y is NOT clamped here; rows are clamped when sampled).
        val yofs = IntArray(outHeight)
        val beta0 = IntArray(outHeight)
        val beta1 = IntArray(outHeight)
        for (dy in 0 until outHeight) {
            var fy = ((dy + 0.5) * scaleY - 0.5).toFloat()
            val sy = floor(fy.toDouble()).toInt()
            fy -= sy.toFloat()
            yofs[dy] = sy
            beta0[dy] = cvRound((1.0f - fy) * COEF_SCALE.toFloat()).coerceIn(-32768, 32767)
            beta1[dy] = cvRound(fy * COEF_SCALE.toFloat()).coerceIn(-32768, 32767)
        }

        val rowCache = HashMap<Int, IntArray>()
        val out = ByteArray(outWidth * outHeight)
        for (dy in 0 until outHeight) {
            val sy = yofs[dy]
            val row0 = sy.coerceIn(0, srcHeight - 1)
            val row1 = (sy + 1).coerceIn(0, srcHeight - 1)
            val h0 = rowCache.getOrPut(row0) {
                horizontalRow(image.pixels, srcWidth, row0, outWidth, xofs, alpha0, alpha1, xmax)
            }
            val h1 = rowCache.getOrPut(row1) {
                horizontalRow(image.pixels, srcWidth, row1, outWidth, xofs, alpha0, alpha1, xmax)
            }
            val b0 = beta0[dy]
            val b1 = beta1[dy]
            val dstBase = dy * outWidth
            for (dx in 0 until outWidth) {
                val v = (((b0 * (h0[dx] shr 4)) shr 16) + ((b1 * (h1[dx] shr 4)) shr 16) + 2) shr 2
                out[dstBase + dx] = v.coerceIn(0, 255).toByte()
            }
        }
        return GrayImage(outWidth, outHeight, out)
    }

    private fun horizontalRow(
        pixels: ByteArray,
        srcWidth: Int,
        row: Int,
        outWidth: Int,
        xofs: IntArray,
        alpha0: IntArray,
        alpha1: IntArray,
        xmax: Int,
    ): IntArray {
        val out = IntArray(outWidth)
        val base = row * srcWidth
        for (dx in 0 until outWidth) {
            val sx = xofs[dx]
            out[dx] = if (dx < xmax) {
                val x1 = if (sx + 1 < srcWidth) sx + 1 else srcWidth - 1
                (pixels[base + sx].toInt() and 0xFF) * alpha0[dx] +
                    (pixels[base + x1].toInt() and 0xFF) * alpha1[dx]
            } else {
                (pixels[base + sx].toInt() and 0xFF) * COEF_SCALE
            }
        }
        return out
    }

    /** OpenCV AREA fast path for exact 2x downscale (8U, 1 channel): `(sum+2)>>2`. */
    private fun resizeAreaFast2x2(image: GrayImage, outWidth: Int, outHeight: Int): GrayImage {
        val sw = image.width
        val out = ByteArray(outWidth * outHeight)
        for (dy in 0 until outHeight) {
            val r0 = 2 * dy
            val r1 = r0 + 1
            for (dx in 0 until outWidth) {
                val c0 = 2 * dx
                val c1 = c0 + 1
                val sum = (image.pixels[r0 * sw + c0].toInt() and 0xFF) +
                    (image.pixels[r0 * sw + c1].toInt() and 0xFF) +
                    (image.pixels[r1 * sw + c0].toInt() and 0xFF) +
                    (image.pixels[r1 * sw + c1].toInt() and 0xFF)
                out[dy * outWidth + dx] = ((sum + 2) shr 2).toByte()
            }
        }
        return GrayImage(outWidth, outHeight, out)
    }

    /** OpenCV `cvRound(float)`: nearest integer, ties to even. */
    private fun cvRound(value: Float): Int {
        val f = floor(value)
        val diff = value - f
        return when {
            diff < 0.5f -> f.toInt()
            diff > 0.5f -> (f + 1f).toInt()
            else -> {
                val lo = f.toInt()
                if (lo and 1 == 0) lo else lo + 1
            }
        }
    }
}

/** IEEE-754 binary32 -> binary16 raw bits (round-to-nearest-even), matching numpy float16. */
internal fun homrFloatToHalfBits(value: Float): Short {
    val bits = value.toRawBits()
    val sign = (bits ushr 16) and 0x8000
    val exponent = (bits ushr 23) and 0xFF
    val mantissa = bits and 0x7FFFFF
    if (exponent == 0xFF) {
        val payload = if (mantissa != 0) 0x0200 or (mantissa ushr 13) else 0
        return (sign or 0x7C00 or payload).toShort()
    }
    var e = exponent - 127 + 15
    if (e >= 31) return (sign or 0x7C00).toShort()
    if (e <= 0) {
        if (e < -10) return sign.toShort()
        val m = mantissa or 0x800000
        val shift = 14 - e
        var r = m ushr shift
        val remainder = m and ((1 shl shift) - 1)
        val half = 1 shl (shift - 1)
        if (remainder > half || (remainder == half && (r and 1) != 0)) r++
        return (sign or r).toShort()
    }
    val remainder = mantissa and 0x1FFF
    var r = mantissa ushr 13
    if (remainder > 0x1000 || (remainder == 0x1000 && (r and 1) != 0)) {
        r++
        if (r == 0x400) {
            r = 0
            e++
        }
    }
    if (e >= 31) return (sign or 0x7C00).toShort()
    return (sign or (e shl 10) or r).toShort()
}

/** IEEE-754 binary16 raw bits -> binary32 (exact). */
internal fun homrHalfBitsToFloat(bits: Short): Float {
    val h = bits.toInt() and 0xFFFF
    val sign = (h and 0x8000) shl 16
    val exponent = (h ushr 10) and 0x1F
    val mantissa = h and 0x3FF
    val out = when (exponent) {
        0 -> {
            if (mantissa == 0) {
                sign
            } else {
                var m = mantissa
                var e = -14
                while ((m and 0x400) == 0) {
                    m = m shl 1
                    e--
                }
                m = m and 0x3FF
                sign or ((e + 127) shl 23) or (m shl 13)
            }
        }
        31 -> sign or 0x7F800000 or (mantissa shl 13)
        else -> sign or ((exponent - 15 + 127) shl 23) or (mantissa shl 13)
    }
    return Float.fromBits(out)
}
