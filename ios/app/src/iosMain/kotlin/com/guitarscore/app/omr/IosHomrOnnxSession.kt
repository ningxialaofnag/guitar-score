@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.app.omr

import cnames.structs.OrtEnv
import cnames.structs.OrtMemoryInfo
import cnames.structs.OrtSession
import cnames.structs.OrtSessionOptions
import cnames.structs.OrtStatus
import cnames.structs.OrtTypeInfo
import cnames.structs.OrtTensorTypeAndShapeInfo
import cnames.structs.OrtValue
import com.guitarscore.app.ort.ONNXTensorElementDataType
import com.guitarscore.app.ort.OrtAllocator
import com.guitarscore.app.ort.OrtApi
import com.guitarscore.app.ort.OrtApiBase
import com.guitarscore.app.ort.OrtLoggingLevel
import com.guitarscore.app.ort.OrtMemTypeDefault
import com.guitarscore.app.ort.OrtArenaAllocator
import com.guitarscore.app.ort.OrtGetApiBase
import com.guitarscore.app.ort.ORT_API_VERSION
import com.guitarscore.core.omr.homr.HomrDtype
import com.guitarscore.core.omr.homr.HomrFloatTensor
import com.guitarscore.core.omr.homr.HomrHalfTensor
import com.guitarscore.core.omr.homr.HomrInt64Tensor
import com.guitarscore.core.omr.homr.HomrOnnxSession
import com.guitarscore.core.omr.homr.HomrTensor
import com.guitarscore.core.omr.homr.HomrTensorInfo
import kotlinx.cinterop.*
import platform.posix.memcpy
import kotlin.time.TimeSource

/**
 * 进程内共享的 ONNX Runtime 运行时（iOS C API）。
 *
 * 只在 iosMain；`core/omr` 仍只认 [HomrOnnxSession] 接口。环境/CPU 内存描述与默认分配器
 * 在首次使用时创建一次，进程生命周期内不释放（iOS 上进程退出即回收）。
 */
@OptIn(ExperimentalForeignApi::class)
internal object IosOrtRuntime {
    val api: CPointer<OrtApi> by lazy {
        val base: CPointer<OrtApiBase> = OrtGetApiBase() ?: error("ONNX Runtime OrtGetApiBase 返回空")
        base.pointed.GetApi!!.invoke(ORT_API_VERSION.toUInt()) ?: error("ONNX Runtime 不接受 API 版本 ${ORT_API_VERSION}")
    }

    val env: CPointer<OrtEnv> by lazy {
        memScoped {
            val out = alloc<CPointerVar<OrtEnv>>()
            check(api.pointed.CreateEnv!!.invoke(OrtLoggingLevel.ORT_LOGGING_LEVEL_ERROR, cString("homr-ios"), out.ptr))
            out.value ?: error("ONNX Runtime CreateEnv 返回空")
        }
    }

    val memoryInfo: CPointer<OrtMemoryInfo> by lazy {
        memScoped {
            val out = alloc<CPointerVar<OrtMemoryInfo>>()
            check(
                api.pointed.CreateCpuMemoryInfo!!.invoke(
                    OrtArenaAllocator, OrtMemTypeDefault, out.ptr,
                ),
            )
            out.value ?: error("ONNX Runtime CreateCpuMemoryInfo 返回空")
        }
    }

    val allocator: CPointer<OrtAllocator> by lazy {
        memScoped {
            val out = alloc<CPointerVar<OrtAllocator>>()
            check(api.pointed.GetAllocatorWithDefaultOptions!!.invoke(out.ptr))
            out.value ?: error("ONNX Runtime GetAllocatorWithDefaultOptions 返回空")
        }
    }

    /** 把 ONNX Runtime 的错误状态转成异常并释放状态对象。 */
    fun check(status: CPointer<OrtStatus>?) {
        if (status == null) return
        val message = api.pointed.GetErrorMessage!!.invoke(status)?.toKString() ?: "未知错误"
        api.pointed.ReleaseStatus!!.invoke(status)
        error("ONNX Runtime: $message")
    }

    fun version(): String {
        val base = OrtGetApiBase() ?: return "unknown"
        return base.pointed.GetVersionString!!.invoke()?.toKString() ?: "unknown"
    }
}

/** 在 memScoped 里分配一个常驻到作用域结束的 UTF-8 C 字符串。 */
@OptIn(ExperimentalForeignApi::class)
internal fun MemScope.cString(value: String): CPointer<ByteVar> {
    val bytes = value.encodeToByteArray()
    val buffer = allocArray<ByteVar>(bytes.size + 1)
    for (i in bytes.indices) buffer[i] = bytes[i]
    buffer[bytes.size] = 0
    return buffer
}

/**
 * iOS ONNX Runtime 适配器（P2 M6）：与 JVM 验证适配器同语义，只搬张量。
 *
 * 模型以官方未修改的 ONNX 文件随应用包分发（Models/ 目录，不入仓库）。
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosHomrOnnxSession private constructor(
    private val session: CPointer<OrtSession>,
    override val inputInfos: List<HomrTensorInfo>,
    override val outputInfos: List<HomrTensorInfo>,
) : HomrOnnxSession {

    override fun run(inputs: Map<String, HomrTensor>, outputs: Set<String>): Map<String, HomrTensor> {
        val api = IosOrtRuntime.api
        val debug = (platform.Foundation.NSProcessInfo.processInfo.environment["HOMR_DEBUG"] as? String) == "1"
        val started = if (debug) TimeSource.Monotonic.markNow() else null
        val required = inputInfos.map { it.name }.toSet()
        require(inputs.keys == required) {
            "homr ONNX inputs mismatch: expected $required, got ${inputs.keys}"
        }
        val requested = if (outputs.isEmpty()) outputInfos.map { it.name } else outputs.toList()
        val allowed = outputInfos.map { it.name }.toSet()
        require(allowed.containsAll(requested)) {
            "unknown homr ONNX outputs: ${requested - allowed}; available=$allowed"
        }
        for ((name, tensor) in inputs) {
            val expected = inputInfos.first { it.name == name }
            require(expected.dtype == tensor.dtype) {
                "input '$name' dtype ${tensor.dtype} != model ${expected.dtype}"
            }
            val expectedShape = expected.shape
            require(expectedShape.size == tensor.shape.size) {
                "input '$name' rank ${tensor.shape.size} != model rank ${expectedShape.size}"
            }
            for (i in expectedShape.indices) {
                val dim = expectedShape[i]
                if (dim != null && dim >= 0) {
                    require(tensor.shape[i] == dim) {
                        "input '$name' dim $i is ${tensor.shape[i]}, model expects $dim"
                    }
                }
            }
        }

        memScoped {
            val inCount = inputs.size
            val outCount = requested.size
            val inputNames = allocArray<CPointerVar<ByteVar>>(inCount)
            val inputValues = allocArray<CPointerVar<OrtValue>>(inCount)
            val createdInputs = ArrayList<CPointer<OrtValue>?>(inCount)

            val outputNames = allocArray<CPointerVar<ByteVar>>(outCount)
            val outputValues = allocArray<CPointerVar<OrtValue>>(outCount)

            try {
                var index = 0
                for ((name, tensor) in inputs) {
                    val namePtr = cString(name)
                    inputNames[index] = namePtr
                    val value = createTensor(tensor, expected = inputInfos.first { it.name == name })
                    createdInputs.add(value)
                    inputValues[index] = value
                    index++
                }
                for (i in requested.indices) {
                    val namePtr = cString(requested[i])
                    outputNames[i] = namePtr
                    outputValues[i] = null
                }
                val runStart = if (debug) TimeSource.Monotonic.markNow() else null
                val status = api.pointed.Run!!.invoke(
                    session, null,
                    inputNames, inputValues, inCount.toULong(),
                    outputNames, outCount.toULong(), outputValues,
                )
                IosOrtRuntime.check(status)
                val runMs = if (debug && runStart != null) runStart.elapsedNow().inWholeMilliseconds else 0L
                val readStart = if (debug) TimeSource.Monotonic.markNow() else null

                val result = LinkedHashMap<String, HomrTensor>()
                for (i in requested.indices) {
                    val value = outputValues[i]
                        ?: error("homr ONNX returned no output '${requested[i]}'")
                    try {
                        result[requested[i]] = readTensor(requested[i], value)
                    } finally {
                        api.pointed.ReleaseValue!!.invoke(value)
                    }
                }
                if (debug && started != null) {
                    val what = when {
                        inputs.containsKey("crops") -> "numbers/relations(${inputs.size})"
                        outputs.any { it.startsWith("cache_out") } -> "decoder"
                        outputs.contains("out_rhythms") -> "decoder"
                        inputs.size == 1 && inputs.keys.first() == "input" && inputs.values.first().shape.size == 4 &&
                            inputs.values.first().shape.getOrNull(1) == 1L -> "encoder"
                        else -> inputs.keys.first()
                    }
                    val readMs = if (readStart != null) readStart.elapsedNow().inWholeMilliseconds else 0L
                    println(
                        "[homr-ort] $what total=${started.elapsedNow().inWholeMilliseconds} ms " +
                            "run=$runMs read=$readMs prep=${started.elapsedNow().inWholeMilliseconds - runMs - readMs} ms",
                    )
                }
                return result
            } finally {
                for (value in createdInputs) if (value != null) api.pointed.ReleaseValue!!.invoke(value)
            }
        }
    }

    private fun MemScope.createTensor(tensor: HomrTensor, expected: HomrTensorInfo): CPointer<OrtValue> {
        val api = IosOrtRuntime.api
        val shape = tensor.shape
        val shapePtr = allocArray<LongVar>(shape.size)
        for (i in shape.indices) shapePtr[i] = shape[i]
        // Copy with memcpy instead of a Kotlin per-element loop: the decoder feeds 32 KV-cache
        // tensors through this path at every step, and a debug K/N loop was ~1 s per step.
        val byteSize: Long
        val elementType: ONNXTensorElementDataType
        when (tensor) {
            is HomrFloatTensor -> {
                byteSize = tensor.data.size.toLong() * 4L
                elementType = ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT
            }
            is HomrInt64Tensor -> {
                byteSize = tensor.data.size.toLong() * 8L
                elementType = ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64
            }
            is HomrHalfTensor -> {
                byteSize = tensor.data.size.toLong() * 2L
                elementType = ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT16
            }
        }
        val bufferSize = if (byteSize == 0L) 1 else byteSize.toInt()
        val buffer = allocArray<ByteVar>(bufferSize)
        if (byteSize > 0L) {
            when (tensor) {
                is HomrFloatTensor -> tensor.data.usePinned {
                    memcpy(buffer, it.addressOf(0), byteSize.toULong())
                }
                is HomrInt64Tensor -> tensor.data.usePinned {
                    memcpy(buffer, it.addressOf(0), byteSize.toULong())
                }
                is HomrHalfTensor -> tensor.data.usePinned {
                    memcpy(buffer, it.addressOf(0), byteSize.toULong())
                }
            }
        }
        val dataPtr = buffer.reinterpret<CPointed>()
        val out = alloc<CPointerVar<OrtValue>>()
        IosOrtRuntime.check(
            api.pointed.CreateTensorWithDataAsOrtValue!!.invoke(
                IosOrtRuntime.memoryInfo,
                dataPtr,
                byteSize.toULong(),
                shapePtr,
                shape.size.toULong(),
                elementType,
                out.ptr,
            ),
        )
        return out.value ?: error("CreateTensorWithDataAsOrtValue returned null for ${expected.name}")
    }

    private fun readTensor(name: String, value: CPointer<OrtValue>): HomrTensor {
        val api = IosOrtRuntime.api
        memScoped {
            val infoVar = alloc<CPointerVar<OrtTensorTypeAndShapeInfo>>()
            IosOrtRuntime.check(api.pointed.GetTensorTypeAndShape!!.invoke(value, infoVar.ptr))
            val info = infoVar.value ?: error("output '$name' has no tensor type/shape info")
            try {
                val elemVar = alloc<ONNXTensorElementDataType.Var>()
                IosOrtRuntime.check(api.pointed.GetTensorElementType!!.invoke(info, elemVar.ptr))
                val dimsCount = alloc<ULongVar>()
                IosOrtRuntime.check(api.pointed.GetDimensionsCount!!.invoke(info, dimsCount.ptr))
                val rank = dimsCount.value.toInt()
                val dimsPtr = allocArray<LongVar>(rank)
                IosOrtRuntime.check(api.pointed.GetDimensions!!.invoke(info, dimsPtr, rank.toULong()))
                val shape = LongArray(rank) { dimsPtr[it] }
                val countVar = alloc<ULongVar>()
                IosOrtRuntime.check(api.pointed.GetTensorShapeElementCount!!.invoke(info, countVar.ptr))
                val count = countVar.value.toInt()
                val dataVar = alloc<COpaquePointerVar>()
                IosOrtRuntime.check(api.pointed.GetTensorMutableData!!.invoke(value, dataVar.ptr))
                val data = dataVar.value ?: error("output '$name' data is null")
                return when (elemVar.value) {
                    ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT -> {
                        val array = FloatArray(count)
                        array.usePinned { memcpy(it.addressOf(0), data, (count * 4).toULong()) }
                        HomrFloatTensor(shape, array)
                    }
                    ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT16 -> {
                        val array = ShortArray(count)
                        array.usePinned { memcpy(it.addressOf(0), data, (count * 2).toULong()) }
                        HomrHalfTensor(shape, array)
                    }
                    ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64 -> {
                        val array = LongArray(count)
                        array.usePinned { memcpy(it.addressOf(0), data, (count * 8).toULong()) }
                        HomrInt64Tensor(shape, array)
                    }
                    else -> error("unsupported homr ONNX output dtype ${elemVar.value} for '$name'")
                }
            } finally {
                api.pointed.ReleaseTensorTypeAndShapeInfo!!.invoke(info)
            }
        }
    }

    override fun close() {
        IosOrtRuntime.api.pointed.ReleaseSession!!.invoke(session)
    }

    companion object {
        /**
         * 打开模型文件。模型缺少时给出带路径的错误；线程数 0 表示交给 ORT 默认。
         */
        fun open(modelPath: String, intraOpThreads: Int = 0): IosHomrOnnxSession {
            require(intraOpThreads >= 0) { "intraOpThreads must be >= 0" }
            val api = IosOrtRuntime.api
            memScoped {
                val optionsVar = alloc<CPointerVar<OrtSessionOptions>>()
                IosOrtRuntime.check(api.pointed.CreateSessionOptions!!.invoke(optionsVar.ptr))
                val options = optionsVar.value ?: error("CreateSessionOptions returned null")
                try {
                    if (intraOpThreads > 0) {
                        IosOrtRuntime.check(api.pointed.SetIntraOpNumThreads!!.invoke(options, intraOpThreads))
                    }
                    val sessionVar = alloc<CPointerVar<OrtSession>>()
                    IosOrtRuntime.check(
                        api.pointed.CreateSession!!.invoke(
                            IosOrtRuntime.env, cString(modelPath), options, sessionVar.ptr,
                        ),
                    )
                    val session = sessionVar.value ?: error("CreateSession returned null for $modelPath")
                    try {
                        val inputs = readInfos(session, input = true)
                        val outputs = readInfos(session, input = false)
                        return IosHomrOnnxSession(session, inputs, outputs)
                    } catch (t: Throwable) {
                        api.pointed.ReleaseSession!!.invoke(session)
                        throw t
                    }
                } finally {
                    api.pointed.ReleaseSessionOptions!!.invoke(options)
                }
            }
        }

        private fun readInfos(session: CPointer<OrtSession>, input: Boolean): List<HomrTensorInfo> {
            val api = IosOrtRuntime.api
            return memScoped {
                val countVar = alloc<ULongVar>()
                val countStatus = if (input) {
                    api.pointed.SessionGetInputCount!!.invoke(session, countVar.ptr)
                } else {
                    api.pointed.SessionGetOutputCount!!.invoke(session, countVar.ptr)
                }
                IosOrtRuntime.check(countStatus)
                val count = countVar.value.toInt()
                val result = ArrayList<HomrTensorInfo>(count)
                for (i in 0 until count) {
                    val nameVar = alloc<CPointerVar<ByteVar>>()
                    val nameStatus = if (input) {
                        api.pointed.SessionGetInputName!!.invoke(session, i.toULong(), IosOrtRuntime.allocator, nameVar.ptr)
                    } else {
                        api.pointed.SessionGetOutputName!!.invoke(session, i.toULong(), IosOrtRuntime.allocator, nameVar.ptr)
                    }
                    IosOrtRuntime.check(nameStatus)
                    val namePtr = nameVar.value ?: error("ONNX Runtime name $i is null")
                    val name = namePtr.toKString()
                    api.pointed.AllocatorFree!!.invoke(IosOrtRuntime.allocator, namePtr)

                    val typeVar = alloc<CPointerVar<OrtTypeInfo>>()
                    val typeStatus = if (input) {
                        api.pointed.SessionGetInputTypeInfo!!.invoke(session, i.toULong(), typeVar.ptr)
                    } else {
                        api.pointed.SessionGetOutputTypeInfo!!.invoke(session, i.toULong(), typeVar.ptr)
                    }
                    IosOrtRuntime.check(typeStatus)
                    val typeInfo = typeVar.value ?: error("ONNX Runtime type info $i is null")
                    try {
                        val tensorVar = alloc<CPointerVar<OrtTensorTypeAndShapeInfo>>()
                        IosOrtRuntime.check(api.pointed.CastTypeInfoToTensorInfo!!.invoke(typeInfo, tensorVar.ptr))
                        val tensorInfo = tensorVar.value ?: error("ONNX value '$name' is not a tensor")
                        val elementVar = alloc<ONNXTensorElementDataType.Var>()
                        IosOrtRuntime.check(api.pointed.GetTensorElementType!!.invoke(tensorInfo, elementVar.ptr))
                        val dtype = when (elementVar.value) {
                            ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT -> HomrDtype.FLOAT32
                            ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT16 -> HomrDtype.FLOAT16
                            ONNXTensorElementDataType.ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64 -> HomrDtype.INT64
                            else -> error("unsupported homr ONNX dtype ${elementVar.value} for $name")
                        }
                        val rankVar = alloc<ULongVar>()
                        IosOrtRuntime.check(api.pointed.GetDimensionsCount!!.invoke(tensorInfo, rankVar.ptr))
                        val rank = rankVar.value.toInt()
                        val dimsPtr = allocArray<LongVar>(rank)
                        IosOrtRuntime.check(api.pointed.GetDimensions!!.invoke(tensorInfo, dimsPtr, rank.toULong()))
                        val shape = List(rank) { dimsPtr[it].let { d -> if (d < 0) null else d } }
                        result.add(HomrTensorInfo(name, shape, dtype))
                    } finally {
                        api.pointed.ReleaseTypeInfo!!.invoke(typeInfo)
                    }
                }
                result
            }
        }
    }
}
