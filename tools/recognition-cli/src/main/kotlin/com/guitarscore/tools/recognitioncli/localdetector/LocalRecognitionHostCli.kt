package com.guitarscore.tools.recognitioncli.localdetector

import com.guitarscore.core.recognition.ModelProfile
import com.guitarscore.core.recognition.SystemRecognitionRequest
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostError
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostIdentity
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostProtocol
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostProtocolException
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostRequest
import com.guitarscore.core.recognition.localdetector.LocalDetectorHostResponse
import com.guitarscore.core.recognition.page.PageManifestJson
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import javax.imageio.ImageIO

private const val LOCAL_HOST_USAGE =
    "recognition-cli local-host --lock <identity.json> --worker <worker可执行文件> " +
        "[--worker-arg <参数>]... [--port 18788] [--timeout-ms 180000]"

private const val MAX_REQUEST_BYTES = 64 * 1024 * 1024

internal fun LocalDetectorIdentity.toHostIdentity(): LocalDetectorHostIdentity = LocalDetectorHostIdentity(
    protocolVersion = protocolVersion,
    modelId = modelId,
    modelVersion = modelVersion,
    promptVersion = promptVersion,
    sourceSha256 = sourceSha256,
    weightsSha256 = weightsSha256,
    paramsHash = paramsHash,
    device = device,
)

/**
 * App 产品识别入口的本机宿主承载：只经回环 HTTP 接收 S1 页清单与原始裁图，
 * 交给未改动的 [LocalDetectorSystemRecognizer]（身份锁/准入/严格解析/缓存）。
 * 不识别、不修字段、不调用旧识别，也不回退。
 */
internal class LocalRecognitionHostServer(
    private val identity: LocalDetectorHostIdentity,
    port: Int = DEFAULT_PORT,
    private val recognizer: (LocalDetectorHostRequest) -> LocalDetectorHostResponse,
) : AutoCloseable {
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "local-recognition-host-http").apply { isDaemon = true }
    }
    private val server: HttpServer = HttpServer.create(
        InetSocketAddress(InetAddress.getLoopbackAddress(), port),
        0,
    )
    private val closed = AtomicBoolean(false)

    val boundPort: Int get() = server.address.port

    init {
        server.executor = executor
        server.createContext("/") { exchange -> route(exchange) }
    }

    fun start() {
        server.start()
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        server.stop(0)
        executor.shutdownNow()
    }

    private fun route(exchange: HttpExchange) {
        try {
            when (exchange.requestURI.path) {
                LocalDetectorHostProtocol.RECOGNIZE_SYSTEM_PATH -> recognize(exchange)
                LocalDetectorHostProtocol.IDENTITY_PATH -> identity(exchange)
                else -> sendError(exchange, 404, "NOT_FOUND", "未知路径", false)
            }
        } catch (e: Exception) {
            // 不把异常栈或本机路径写入响应；响应本身仍遵守本机宿主错误协议。
            sendError(exchange, 500, "INTERNAL_ERROR", "本机识别宿主内部错误", false)
        } finally {
            exchange.close()
        }
    }

    private fun identity(exchange: HttpExchange) {
        if (exchange.requestMethod != "GET") {
            sendError(exchange, 405, "METHOD_NOT_ALLOWED", "只接受 GET", false)
            return
        }
        send(exchange, 200, LocalDetectorHostProtocol.encodeIdentity(identity))
    }

    private fun recognize(exchange: HttpExchange) {
        if (exchange.requestMethod != "POST") {
            sendError(exchange, 405, "METHOD_NOT_ALLOWED", "只接受 POST", false)
            return
        }
        val raw = exchange.requestBody.use { body ->
            val bytes = body.readNBytes(MAX_REQUEST_BYTES + 1)
            if (bytes.size > MAX_REQUEST_BYTES) {
                sendError(exchange, 413, "REQUEST_TOO_LARGE", "识别请求超过大小上限", false)
                return
            }
            String(bytes, StandardCharsets.UTF_8)
        }
        val response = try {
            recognizer(LocalDetectorHostProtocol.decodeRequest(raw, maxChars = MAX_REQUEST_BYTES))
        } catch (e: LocalDetectorHostProtocolException) {
            sendError(exchange, 400, "INVALID_REQUEST", e.message ?: "请求不合格", false)
            return
        } catch (e: LocalDetectorRejectedException) {
            sendError(exchange, 422, e.code, e.message ?: "检测器拒绝请求", e.retryable)
            return
        } catch (e: LocalDetectorTimeoutException) {
            sendError(exchange, 504, "INFERENCE_TIMEOUT", e.message ?: "检测超时", true)
            return
        } catch (e: LocalDetectorUnavailableException) {
            sendError(exchange, 503, "DETECTOR_UNAVAILABLE", e.message ?: "检测器不可用", false)
            return
        } catch (e: LocalDetectorProtocolException) {
            sendError(exchange, 502, "DETECTOR_PROTOCOL_ERROR", e.message ?: "检测器协议错误", false)
            return
        } catch (e: LocalDetectorBindingException) {
            sendError(exchange, 502, "DETECTOR_BINDING_ERROR", e.message ?: "检测结果绑定失败", false)
            return
        } catch (e: IllegalArgumentException) {
            sendError(exchange, 400, "INVALID_REQUEST", e.message ?: "请求不合格", false)
            return
        }
        send(exchange, 200, LocalDetectorHostProtocol.encodeResponse(response))
    }

    private fun send(exchange: HttpExchange, status: Int, body: String) {
        val bytes = body.encodeToByteArray()
        exchange.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
        exchange.responseHeaders.set("Cache-Control", "no-store")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun sendError(
        exchange: HttpExchange,
        status: Int,
        code: String,
        message: String,
        retryable: Boolean,
    ) {
        send(exchange, status, LocalDetectorHostProtocol.encodeError(code, message, retryable))
    }

    companion object {
        const val DEFAULT_PORT = 18788
    }
}

internal fun recognizeThroughLocalDetector(
    recognizer: LocalDetectorSystemRecognizer,
    expected: LocalDetectorIdentity,
    request: LocalDetectorHostRequest,
): LocalDetectorHostResponse {
    val manifest = try {
        PageManifestJson.parse(request.manifestJson)
    } catch (e: IllegalArgumentException) {
        throw LocalDetectorHostProtocolException("PageManifest 不合格：${e.message}", e)
    } catch (e: Exception) {
        throw LocalDetectorHostProtocolException("PageManifest 不合格：${e.message}", e)
    }
    val system = manifest.systems.firstOrNull { it.systemId == request.systemId }
        ?: throw LocalDetectorRejectedException(
            "SYSTEM_NOT_IN_MANIFEST", false, "系统 ${request.systemId} 不在当前 PageManifest 中",
        )
    val cropBytes = try {
        Base64.getDecoder().decode(request.cropPngBase64)
    } catch (e: IllegalArgumentException) {
        throw LocalDetectorHostProtocolException("crop_png_base64 不是合法 Base64", e)
    }
    val crop = decodeCanonicalGrayCrop(cropBytes, system)
    val contextBytes = request.contextPngBase64?.let { encoded ->
        try {
            Base64.getDecoder().decode(encoded)
        } catch (e: IllegalArgumentException) {
            throw LocalDetectorHostProtocolException("context_png_base64 不是合法 Base64", e)
        }
    }
    val fingerContextBytes = request.fingerContextPngBase64?.let { encoded ->
        try {
            Base64.getDecoder().decode(encoded)
        } catch (e: IllegalArgumentException) {
            throw LocalDetectorHostProtocolException("finger_context_png_base64 不是合法 Base64", e)
        }
    }
    val expressionContextBytes = request.expressionContextPngBase64?.let { encoded ->
        try {
            Base64.getDecoder().decode(encoded)
        } catch (e: IllegalArgumentException) {
            throw LocalDetectorHostProtocolException("expression_context_png_base64 不是合法 Base64", e)
        }
    }
    val recognition = recognizer.recognizeLocalDetailed(
        SystemRecognitionRequest(
            manifest = manifest,
            system = system,
            crop = crop,
            inherited = null,
            model = ModelProfile(
                modelId = expected.modelId,
                modelVersion = expected.modelVersion,
                promptVersion = expected.promptVersion,
                promptHash = expected.sourceSha256,
                reasoningEffort = "not_applicable",
                paramsHash = expected.paramsHash,
            ),
            dynamicsContextPngBytes = contextBytes,
            fingerContextPngBytes = fingerContextBytes,
            expressionContextPngBytes = expressionContextBytes,
        ),
    )
    return LocalDetectorHostResponse(
        identity = expected.toHostIdentity(),
        lineResultJson = recognition.lineResultJson,
        lineResultSha256 = recognition.lineResultJson.sha256Hex(),
    )
}

private fun decodeCanonicalGrayCrop(bytes: ByteArray, system: ManifestSystem): GrayPage {
    val image: BufferedImage = ImageIO.read(ByteArrayInputStream(bytes))
        ?: throw LocalDetectorRejectedException("CROP_DECODE_FAILED", false, "系统 ${system.systemId} 的裁图无法解码")
    if (image.raster.numBands != 1 || image.raster.sampleModel.dataType != java.awt.image.DataBuffer.TYPE_BYTE) {
        throw LocalDetectorRejectedException(
            "CROP_DECODE_FAILED", false, "系统 ${system.systemId} 的裁图不是 8-bit 单通道灰度 PNG",
        )
    }
    val w = image.width
    val h = image.height
    if (w != system.cropSizePx[0] || h != system.cropSizePx[1]) {
        throw LocalDetectorRejectedException("CROP_SIZE_MISMATCH", false, "系统 ${system.systemId} 的裁图尺寸与 manifest 不一致")
    }
    val pixels = ByteArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        pixels[y * w + x] = image.raster.getSample(x, y, 0).toByte()
    }
    val page = GrayPage(w, h, pixels)
    if (GrayPng.encode(page).sha256Hex() != system.cropSha256) {
        throw LocalDetectorRejectedException(
            "CROP_ENCODE_NOT_CANONICAL", false, "系统 ${system.systemId} 的 S1 裁图不能按规范 GrayPng 复现同一 SHA-256",
        )
    }
    return page
}

private data class LocalHostArgs(
    val lock: java.nio.file.Path,
    val workerCommand: List<String>,
    val port: Int,
    val timeoutMs: Long,
)

private fun parseLocalHostArgs(rawArgs: Array<String>): LocalHostArgs {
    var lock: java.nio.file.Path? = null
    var worker: String? = null
    val workerArgs = mutableListOf<String>()
    var port = LocalRecognitionHostServer.DEFAULT_PORT
    var timeoutMs = ProcessLocalDetectorTransport.DEFAULT_TIMEOUT_MS
    var i = 0
    while (i < rawArgs.size) {
        fun next(flag: String): String = rawArgs.getOrNull(++i)
            ?: error("缺少 $flag 的值\n$LOCAL_HOST_USAGE")
        when (val a = rawArgs[i]) {
            "--lock" -> lock = java.nio.file.Path.of(next(a)).toAbsolutePath().normalize()
            "--worker" -> worker = next(a)
            "--worker-arg" -> workerArgs += next(a)
            "--port" -> port = next(a).toIntOrNull()?.takeIf { it in 0..65535 }
                ?: error("--port 应为 0..65535\n$LOCAL_HOST_USAGE")
            "--timeout-ms" -> timeoutMs = next(a).toLongOrNull()?.takeIf { it > 0 }
                ?: error("--timeout-ms 必须是正整数\n$LOCAL_HOST_USAGE")
            "--help", "-h" -> { println(LOCAL_HOST_USAGE); kotlin.system.exitProcess(0) }
            else -> error("未知参数 $a\n$LOCAL_HOST_USAGE")
        }
        i++
    }
    return LocalHostArgs(
        lock = lock ?: error("缺少 --lock\n$LOCAL_HOST_USAGE"),
        workerCommand = listOf(worker ?: error("缺少 --worker\n$LOCAL_HOST_USAGE")) + workerArgs,
        port = port,
        timeoutMs = timeoutMs,
    )
}

/**
 * 仅本机回环的识别宿主验收命令。它是 App 新识别入口的承载进程，不是识别方法或阈值。
 * 到 App 的 `/v1/recognize-system` 每个系统一次请求；内部仍走未改动的本地检测器宿主边界。
 */
fun runLocalHost(rawArgs: Array<String>) {
    val args = parseLocalHostArgs(rawArgs)
    if (!Files.isRegularFile(args.lock)) error("--lock 不存在：${args.lock}")
    val expected = parseIdentityLock(Files.readString(args.lock, StandardCharsets.UTF_8))
    val workDir = Files.createTempDirectory("recognition-local-host-jvm-")
    ProcessLocalDetectorTransport(args.workerCommand, workDir, args.timeoutMs).use { transport ->
        LocalDetectorSystemRecognizer(expected, transport).use { recognizer ->
            LocalRecognitionHostServer(
                identity = expected.toHostIdentity(),
                port = args.port,
                recognizer = { request -> recognizeThroughLocalDetector(recognizer, expected, request) },
            ).use { server ->
                server.start()
                val close = Thread {
                    runCatching { server.close() }
                    runCatching { recognizer.close() }
                }
                Runtime.getRuntime().addShutdownHook(close)
                println(
                    """{"protocol_version":"${LocalDetectorHostProtocol.PROTOCOL_VERSION}","host":"127.0.0.1","port":${server.boundPort},"model_id":"${expected.modelId}","model_version":"${expected.modelVersion}","prompt_version":"${expected.promptVersion}"}""",
                )
                System.out.flush()
                CountDownLatch(1).await()
            }
        }
    }
}
