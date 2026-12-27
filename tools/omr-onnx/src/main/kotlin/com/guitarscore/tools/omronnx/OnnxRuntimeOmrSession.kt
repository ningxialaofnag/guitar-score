package com.guitarscore.tools.omronnx

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.guitarscore.core.omr.OmrInferenceSession
import com.guitarscore.core.omr.OmrInputBatch
import com.guitarscore.core.omr.OmrModelSpec
import com.guitarscore.core.omr.OmrSessionOutput
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path

/**
 * 真实 onnxruntime 的 JVM 侧会话适配器（T-0507 会话注入边界的第一个平台实现）。
 *
 * 放在 `tools/omr-onnx` 而不是 `core/omr`：架构铁律是 `core/` 零平台依赖，
 * ONNX Runtime（及其 JNI 原生库）只能待在平台/验证外壳里。
 *
 * 只做张量搬运：输入是 [OmrInputBatch.rgbUint8] 的 uint8 NHWC `[batch, window, window, 3]`，
 * 输出按 `OmrModelSpec.outputName` 取 float32 概率并原样交给 [OmrSessionOutput]。
 * 不做归一化、不转置、不裁剪——oemer 两个模型（unet_big / seg_net）的入参与出参就是
 * NHWC，输入名均为 `input`，输出张量形状 `[batch, window, window, channels]`。
 *
 * 用法（桌面/Android 共用同一套 Java API；iOS 侧需要 ObjC/C API 的独立适配器）：
 * ```kotlin
 * OnnxRuntimeOmrSession.open(Paths.get(".../unet_big/model.onnx"), OmrModelSpec.UNET_BIG).use { session ->
 *     val map = OmrInference(session).infer(grayImage)
 * }
 * ```
 *
 * Android 工程只需把依赖换成 `com.microsoft.onnxruntime:onnxruntime-android`，本文件可直接复用。
 * [close] 只释放本会话，不关闭进程级共享的 [OrtEnvironment]。
 */
class OnnxRuntimeOmrSession private constructor(
    override val spec: OmrModelSpec,
    private val environment: OrtEnvironment,
    private val session: OrtSession,
) : OmrInferenceSession, AutoCloseable {

    override fun run(input: OmrInputBatch): OmrSessionOutput {
        require(input.spec == spec) { "输入批次规格 ${input.spec} 与会话规格 $spec 不一致" }
        require(input.window == spec.patchSize) {
            "输入窗口 ${input.window} 与会话窗口 ${spec.patchSize} 不一致"
        }
        val batch = input.batch
        val window = input.window
        val channels = spec.outputChannels
        val expectedInputSize = batch.toLong() * window * window * 3
        require(input.rgbUint8.size.toLong() == expectedInputSize) {
            "输入张量大小 ${input.rgbUint8.size} 应为 $expectedInputSize"
        }

        // ORT 的 Java 绑定按 ByteBuffer 读原始字节；堆外缓冲避免拷贝并保持字节序无关
        // （uint8 只有一个字节，ByteOrder 不影响内容）。
        val buffer = ByteBuffer.allocateDirect(input.rgbUint8.size)
            .order(ByteOrder.nativeOrder())
            .put(input.rgbUint8)
            .flip()
        val shape = longArrayOf(batch.toLong(), window.toLong(), window.toLong(), 3)

        OnnxTensor.createTensor(environment, buffer, shape, OnnxJavaType.UINT8).use { tensor ->
            session.run(mapOf(spec.inputName to tensor)).use { results ->
                val output = results.get(spec.outputName).orElseThrow {
                    IllegalStateException(
                        "模型输出中没有 ${spec.outputName}；实际输出：${results.map { it.key }}",
                    )
                }
                require(output is OnnxTensor) {
                    "输出 ${spec.outputName} 不是张量：${output.javaClass.simpleName}"
                }
                val expectedFloats = batch.toLong() * window * window * channels
                val info = output.info
                val actualShape = info.shape
                require(actualShape.size == 4 && actualShape[0] == batch.toLong() &&
                    actualShape[1] == window.toLong() && actualShape[2] == window.toLong() &&
                    actualShape[3] == channels.toLong()
                ) {
                    "输出形状 ${actualShape.contentToString()} 应为 " +
                        "[$batch, $window, $window, $channels]"
                }
                val floatBuffer = output.floatBuffer
                    ?: error("输出 ${spec.outputName} 不是 float32 张量：${info.type}")
                require(floatBuffer.remaining().toLong() == expectedFloats) {
                    "输出元素数 ${floatBuffer.remaining()} 应为 $expectedFloats"
                }
                val probabilities = FloatArray(floatBuffer.remaining())
                floatBuffer.get(probabilities)
                return OmrSessionOutput(batch, window, channels, probabilities)
            }
        }
    }

    override fun close() {
        session.close()
    }

    companion object {
        /** 打开一个 ONNX 会话；[intraOpThreads] 为 0 时用 onnxruntime 默认线程数。 */
        fun open(
            modelPath: Path,
            spec: OmrModelSpec,
            intraOpThreads: Int = 0,
            optimizationLevel: OrtSession.SessionOptions.OptLevel =
                OrtSession.SessionOptions.OptLevel.ALL_OPT,
        ): OnnxRuntimeOmrSession {
            require(Files.isRegularFile(modelPath)) { "模型文件不存在：$modelPath" }
            require(intraOpThreads >= 0) { "intraOpThreads 不能为负：$intraOpThreads" }
            val env = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions()
            try {
                options.setOptimizationLevel(optimizationLevel)
                if (intraOpThreads > 0) options.setIntraOpNumThreads(intraOpThreads)
                val bytes = Files.readAllBytes(modelPath)
                val session = env.createSession(bytes, options)
                return OnnxRuntimeOmrSession(spec, env, session)
            } finally {
                options.close()
            }
        }
    }
}
