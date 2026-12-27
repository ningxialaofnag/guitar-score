package com.guitarscore.tools.recognitioncli.localdetector

import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * 受管的本机检测 worker 子进程（JSON-RPC 2.0 风格、一行一信封）。
 *
 * 只允许 stdout 输出协议信封；stderr 另写文件用于失败诊断，不混入协议流。
 * 超时、协议损坏、进程提前退出都会终止不可信的 worker 并抛异常，不自动重放
 * 已发送的检测请求，避免副作用和半成品结果。
 */
class ProcessLocalDetectorTransport(
    command: List<String>,
    workDir: Path,
    private val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
) : LocalDetectorTransport {
    private val queue = LinkedBlockingQueue<Any>()
    private val closedSentinel = Any()
    private val ids = AtomicLong(0)
    private val files = AtomicLong(0)
    private val rpcLock = Any()
    private val absoluteWorkDir: Path = workDir.toAbsolutePath().normalize()
    private val stderrFile: Path = absoluteWorkDir.resolve("detector-worker.stderr.log")
    private val process: Process
    private val writer: java.io.BufferedWriter

    @Volatile
    private var closed = false

    @Volatile
    private var identity: LocalDetectorIdentity? = null

    init {
        require(command.isNotEmpty() && command.all { it.isNotBlank() }) { "worker 命令不能为空" }
        require(timeoutMs > 0) { "timeoutMs 必须为正" }
        Files.createDirectories(absoluteWorkDir)
        Files.write(stderrFile, ByteArray(0))
        process = try {
            ProcessBuilder(command)
                .directory(absoluteWorkDir.toFile())
                .redirectError(ProcessBuilder.Redirect.appendTo(stderrFile.toFile()))
                .also {
                    it.environment()["PYTHONUNBUFFERED"] = "1"
                    // The resident worker executes the adapters' own Python
                    // modules instead of a fresh subprocess per system.
                    // Keep their deterministic hash/set ordering contract.
                    it.environment()["PYTHONHASHSEED"] = "0"
                }
                .start()
        } catch (e: IOException) {
            throw LocalDetectorUnavailableException("无法启动本机检测 worker：${e.message}", e)
        }
        writer = process.outputStream.bufferedWriter(StandardCharsets.UTF_8)
        Thread({
            try {
                process.inputStream.bufferedReader(StandardCharsets.UTF_8).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        queue.offer(line)
                    }
                }
            } catch (_: IOException) {
                // 进程被终止或管道关闭：由队列哨兵把 EOF 交给等待方。
            } finally {
                queue.offer(closedSentinel)
            }
        }, "local-detector-stdout").apply {
            isDaemon = true
            start()
        }
    }

    override fun describe(): LocalDetectorIdentity {
        identity?.let { return it }
        return synchronized(rpcLock) {
            identity ?: run {
                try {
                    val result = HostJson.asObj(rpc("describe", HostJson.obj(), timeoutMs), "$.result")
                    LocalDetectorIdentity.parse(result, "$.result")
                        .also { identity = it }
                } catch (e: HJsonException) {
                    process.destroyForcibly()
                    throw LocalDetectorProtocolException("检测 worker describe 响应不合格：${e.message}", e)
                } catch (e: IllegalArgumentException) {
                    process.destroyForcibly()
                    throw LocalDetectorProtocolException("检测 worker 身份字段不合格：${e.message}", e)
                }
            }
        }
    }

    override fun recognize(invocation: LocalDetectorInvocation): LocalDetectorResponse {
        if (closed) throw LocalDetectorUnavailableException("检测 worker 已关闭")
        val cropFile = absoluteWorkDir.resolve(
            "crop-${ProcessHandle.current().pid()}-${files.incrementAndGet()}.png",
        )
        Files.write(cropFile, invocation.cropPngBytes)
        val params = HostJson.obj(
            "system_id" to HostJson.str(invocation.systemId),
            "crop_png" to HostJson.str(cropFile.toString()),
            "crop_sha256" to HostJson.str(invocation.cropSha256),
            "preprocess_version" to HostJson.str(invocation.preprocessVersion),
            "line_spacing_px" to HostJson.num(invocation.lineSpacingPx),
            "detector_width" to HostJson.num(invocation.detectorWidth.toLong()),
            *buildList {
                invocation.contextPngBytes?.let { contextBytes ->
                    val contextFile = absoluteWorkDir.resolve(
                        "context-${ProcessHandle.current().pid()}-${files.incrementAndGet()}.png",
                    )
                    Files.write(contextFile, contextBytes)
                    add("context_png" to HostJson.str(contextFile.toString()))
                    add("context_sha256" to HostJson.str(contextBytes.sha256Hex()))
                }
                invocation.fingerContextPngBytes?.let { fingerBytes ->
                    val fingerFile = absoluteWorkDir.resolve(
                        "finger-context-${ProcessHandle.current().pid()}-${files.incrementAndGet()}.png",
                    )
                    Files.write(fingerFile, fingerBytes)
                    add("finger_context_png" to HostJson.str(fingerFile.toString()))
                    add("finger_context_sha256" to HostJson.str(fingerBytes.sha256Hex()))
                }
                invocation.expressionContextPngBytes?.let { expressionBytes ->
                    val expressionFile = absoluteWorkDir.resolve(
                        "expression-context-${ProcessHandle.current().pid()}-${files.incrementAndGet()}.png",
                    )
                    Files.write(expressionFile, expressionBytes)
                    add("expression_context_png" to HostJson.str(expressionFile.toString()))
                    add("expression_context_sha256" to HostJson.str(expressionBytes.sha256Hex()))
                }
            }.toTypedArray(),
        )
        try {
            val result = HostJson.asObj(rpc("recognize", params, timeoutMs), "$.result")
            fun field(name: String): HJson =
                result.fields[name] ?: throw HJsonException("$.result.$name 缺失")
            val actualIdentity = LocalDetectorIdentity.parse(field("identity"), "$.result.identity")
            val lineResultJson = HostJson.asStr(field("line_result_json"), "$.result.line_result_json")
            val lineResultSha = HostJson.asStr(field("line_result_sha256"), "$.result.line_result_sha256")
            return LocalDetectorResponse(actualIdentity, lineResultJson, lineResultSha)
        } catch (e: HJsonException) {
            process.destroyForcibly()
            throw LocalDetectorProtocolException("检测 worker recognize 响应不合格：${e.message}", e)
        } catch (e: IllegalArgumentException) {
            process.destroyForcibly()
            throw LocalDetectorProtocolException("检测 worker 响应身份字段不合格：${e.message}", e)
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        try {
            if (process.isAlive) {
                rpc("shutdown", HostJson.obj(), minOf(timeoutMs, 2_000L), allowClosed = true)
                if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly()
            }
        } catch (_: Exception) {
            process.destroyForcibly()
        } finally {
            try {
                writer.close()
            } catch (_: IOException) {
            }
        }
    }

    private fun rpc(
        method: String,
        params: HJson.Obj,
        waitMs: Long,
        allowClosed: Boolean = false,
    ): HJson {
        synchronized(rpcLock) {
            if (closed && !allowClosed) throw LocalDetectorUnavailableException("检测 worker 已关闭")
            if (!process.isAlive) {
                throw LocalDetectorUnavailableException("检测 worker 已退出：${stderrTail()}")
            }
            val id = ids.incrementAndGet()
            val request = HostJson.obj(
                "jsonrpc" to HostJson.str("2.0"),
                "id" to HostJson.num(id),
                "method" to HostJson.str(method),
                "params" to params,
            )
            try {
                writer.write(HostJson.stringify(request))
                writer.newLine()
                writer.flush()
            } catch (e: IOException) {
                process.destroyForcibly()
                throw LocalDetectorUnavailableException("向检测 worker 写入失败：${e.message}；${stderrTail()}", e)
            }
            val line = try {
                queue.poll(waitMs, TimeUnit.MILLISECONDS)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                process.destroyForcibly()
                throw LocalDetectorUnavailableException("等待检测 worker 时被中断", e)
            } ?: run {
                process.destroyForcibly()
                throw LocalDetectorTimeoutException("检测 worker 在 ${waitMs}ms 内未响应 $method")
            }
            if (line === closedSentinel) {
                throw LocalDetectorUnavailableException("检测 worker 提前退出：${stderrTail()}")
            }
            val envelope = try {
                HostJson.asObj(HostJson.parse(line as String), "$")
            } catch (e: HJsonException) {
                process.destroyForcibly()
                throw LocalDetectorProtocolException("检测 worker 输出不是合法协议 JSON：${e.message}", e)
            }
            val responseId = (envelope.fields["id"] as? HJson.Num)?.value
            if (responseId == null || responseId.toLong() != id || responseId != id.toDouble()) {
                process.destroyForcibly()
                throw LocalDetectorProtocolException("检测 worker 响应 id=${responseId} 与请求 id=$id 不匹配")
            }
            envelope.fields["error"]?.let { errorValue ->
                val e = HostJson.asObj(errorValue, "$.error")
                val code = HostJson.asStr(e.fields["code"] ?: throw HJsonException("$.error.code 缺失"), "$.error.code")
                val message = HostJson.asStr(
                    e.fields["message"] ?: throw HJsonException("$.error.message 缺失"),
                    "$.error.message",
                )
                val retryable = (e.fields["retryable"] as? HJson.Bool)?.value ?: false
                throw LocalDetectorRejectedException(code, retryable, message)
            }
            return envelope.fields["result"]
                ?: throw LocalDetectorProtocolException("检测 worker 响应缺少 result/error")
        }
    }

    private fun stderrTail(maxChars: Int = 1500): String {
        return try {
            val text = String(Files.readAllBytes(stderrFile), StandardCharsets.UTF_8)
            text.takeLast(maxChars).ifBlank { "(stderr 为空)" }
        } catch (_: IOException) {
            "(无法读取 stderr)"
        }
    }

    companion object {
        const val DEFAULT_TIMEOUT_MS = 180_000L
    }
}
