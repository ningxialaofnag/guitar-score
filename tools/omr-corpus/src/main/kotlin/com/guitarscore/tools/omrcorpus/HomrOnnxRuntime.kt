/*
 * JVM verification adapter for the homr port ONNX session abstraction.
 * Not derived from homr source; this is original integration code.
 * SPDX-License-Identifier: Apache-2.0
 */
package com.guitarscore.tools.omrcorpus

import ai.onnxruntime.NodeInfo
import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import com.guitarscore.core.omr.homr.HomrDtype
import com.guitarscore.core.omr.homr.HomrFloatTensor
import com.guitarscore.core.omr.homr.HomrHalfTensor
import com.guitarscore.core.omr.homr.HomrInt64Tensor
import com.guitarscore.core.omr.homr.HomrOnnxSession
import com.guitarscore.core.omr.homr.HomrTensor
import com.guitarscore.core.omr.homr.HomrTensorInfo
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.nio.ShortBuffer
import java.nio.file.Files
import java.nio.file.Path

/**
 * JVM onnxruntime adapter implementing [HomrOnnxSession] for homr's six ONNX models.
 * Only moves tensors (f32/f16/i64, named multi-input/multi-output); no math.
 * Used by P2 parity tests in tools/omr-corpus; Android/iOS adapters will implement the
 * same core interface in their platform shells.
 */
class JvmHomrOnnxSession private constructor(
    private val environment: OrtEnvironment,
    private val session: OrtSession,
    override val inputInfos: List<HomrTensorInfo>,
    override val outputInfos: List<HomrTensorInfo>,
) : HomrOnnxSession {

    override fun run(inputs: Map<String, HomrTensor>, outputs: Set<String>): Map<String, HomrTensor> {
        val required = inputInfos.map { it.name }.toSet()
        require(inputs.keys == required) {
            "homr ONNX inputs mismatch: expected $required, got ${inputs.keys}"
        }
        val requested = if (outputs.isEmpty()) outputInfos.map { it.name } else outputs.toList()
        val allowed = outputInfos.map { it.name }.toSet()
        require(allowed.containsAll(requested)) {
            "unknown homr ONNX outputs: ${requested - allowed}; available=$allowed"
        }
        val tensors = LinkedHashMap<String, OnnxTensor>()
        try {
            for ((name, tensor) in inputs) {
                tensors[name] = createTensor(name, tensor)
            }
            val result = try {
                session.run(tensors, requested.toSet())
            } catch (e: Exception) {
                throw IllegalStateException("homr ONNX run failed for outputs $requested: ${e.message}", e)
            }
            result.use { res ->
                val out = LinkedHashMap<String, HomrTensor>()
                for (name in requested) {
                    val value = res.get(name).orElseThrow {
                        IllegalStateException("homr ONNX returned no output '$name'; got ${res.map { it.key }}")
                    }
                    require(value is OnnxTensor) {
                        "homr ONNX output '$name' is not a tensor: ${value.javaClass.simpleName}"
                    }
                    out[name] = readTensor(name, value)
                }
                return out
            }
        } finally {
            tensors.values.forEach { runCatching { it.close() } }
        }
    }

    private fun createTensor(name: String, tensor: HomrTensor): OnnxTensor {
        val shape = tensor.shape
        return when (tensor) {
            is HomrFloatTensor -> OnnxTensor.createTensor(
                environment, FloatBuffer.wrap(tensor.data), shape,
            )
            is HomrInt64Tensor -> OnnxTensor.createTensor(
                environment, LongBuffer.wrap(tensor.data), shape,
            )
            is HomrHalfTensor -> OnnxTensor.createTensor(
                environment, ShortBuffer.wrap(tensor.data), shape, OnnxJavaType.FLOAT16,
            )
        }.also { created ->
            // Guard against silent shape/dtype mismatches reported by the model.
            val expected = inputInfos.first { it.name == name }
            require(expected.dtype == tensor.dtype) {
                "input '$name' dtype ${tensor.dtype} != model ${expected.dtype}"
            }
            val expectedShape = expected.shape
            require(expectedShape.size == shape.size) {
                "input '$name' rank ${shape.size} != model rank ${expectedShape.size}"
            }
            for (i in expectedShape.indices) {
                val dim = expectedShape[i]
                if (dim != null && dim >= 0) {
                    require(shape[i] == dim) { "input '$name' dim $i is ${shape[i]}, model expects $dim" }
                }
            }
            created
        }
    }

    private fun readTensor(name: String, tensor: OnnxTensor): HomrTensor {
        val info = tensor.info
        val shape = info.shape
        val count = info.numElements
        return when (info.type) {
            OnnxJavaType.FLOAT -> {
                val buf = tensor.floatBuffer ?: error("output '$name' is not f32")
                val data = FloatArray(buf.remaining()); buf.get(data)
                HomrFloatTensor(shape, data)
            }
            OnnxJavaType.FLOAT16 -> {
                val buf = tensor.shortBuffer ?: error("output '$name' is not f16")
                val data = ShortArray(buf.remaining()); buf.get(data)
                HomrHalfTensor(shape, data)
            }
            OnnxJavaType.INT64 -> {
                val buf = tensor.longBuffer ?: error("output '$name' is not i64")
                val data = LongArray(buf.remaining()); buf.get(data)
                HomrInt64Tensor(shape, data)
            }
            else -> error("unsupported homr ONNX output dtype ${info.type} for '$name' (elements=$count)")
        }
    }

    override fun close() {
        session.close()
    }

    companion object {
        fun open(modelPath: Path, intraOpThreads: Int = 0): JvmHomrOnnxSession {
            require(Files.isRegularFile(modelPath)) { "model not found: $modelPath" }
            require(intraOpThreads >= 0) { "intraOpThreads must be >= 0" }
            val env = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions()
            try {
                if (intraOpThreads > 0) options.setIntraOpNumThreads(intraOpThreads)
                val session = env.createSession(Files.readAllBytes(modelPath), options)
                val inputs = session.inputInfo.values.map { toInfo(it) }
                val outputs = session.outputInfo.values.map { toInfo(it) }
                return JvmHomrOnnxSession(env, session, inputs, outputs)
            } finally {
                options.close()
            }
        }

        private fun toInfo(node: NodeInfo): HomrTensorInfo {
            val ti = node.info as? TensorInfo
                ?: error("homr ONNX value ${node.name} is not a dense tensor: ${node.info.javaClass.simpleName}")
            val dtype = when (ti.type) {
                OnnxJavaType.FLOAT -> HomrDtype.FLOAT32
                OnnxJavaType.FLOAT16 -> HomrDtype.FLOAT16
                OnnxJavaType.INT64 -> HomrDtype.INT64
                else -> error("unsupported homr ONNX dtype ${ti.type} for ${node.name}")
            }
            return HomrTensorInfo(node.name, ti.shape.map { if (it < 0) null else it }, dtype)
        }
    }
}
