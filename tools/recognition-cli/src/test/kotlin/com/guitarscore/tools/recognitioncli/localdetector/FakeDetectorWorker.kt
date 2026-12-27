package com.guitarscore.tools.recognitioncli.localdetector

import java.nio.file.Files
import java.nio.file.Path
import kotlin.system.exitProcess

/**
 * 仅供 JVM 测试：模拟受管本机 worker 的 stdout 协议。
 * 模式：ok / sleep / error / crash / bad-json / wrong-id。
 */
fun main(args: Array<String>) {
    val mode = args.firstOrNull() ?: "ok"
    val reader = System.`in`.bufferedReader(Charsets.UTF_8)
    while (true) {
        val line = reader.readLine() ?: break
        val envelope = HostJson.asObj(HostJson.parse(line), "$")
        val id = (envelope.fields["id"] as? HJson.Num)?.value?.toLong()
            ?: error("missing numeric id")
        val method = HostJson.asStr(envelope.fields.getValue("method"), "$.method")
        fun result(value: HJson) {
            println(HostJson.stringify(HostJson.obj(
                "jsonrpc" to HostJson.str("2.0"),
                "id" to HostJson.num(id),
                "result" to value,
            )))
            System.out.flush()
        }
        fun error(code: String, message: String, retryable: Boolean = false) {
            println(HostJson.stringify(HostJson.obj(
                "jsonrpc" to HostJson.str("2.0"),
                "id" to HostJson.num(if (mode == "wrong-id") id + 7 else id),
                "error" to HostJson.obj(
                    "code" to HostJson.str(code),
                    "message" to HostJson.str(message),
                    "retryable" to HostJson.bool(retryable),
                ),
            )))
            System.out.flush()
        }
        when (method) {
            "describe" -> {
                if (mode == "bad-json") {
                    println("this is not json")
                    System.out.flush()
                } else {
                    result(testIdentity().toJson())
                }
            }
            "recognize" -> when (mode) {
                "sleep" -> Thread.sleep(30_000)
                "error" -> error("INFERENCE_FAILED", "synthetic detector failure", false)
                "crash" -> {
                    System.err.println("synthetic worker crash before reply")
                    System.err.flush()
                    exitProcess(7)
                }
                "bad-json" -> {
                    println("{not-json")
                    System.out.flush()
                }
                "ok", "wrong-id" -> {
                    val params = HostJson.asObj(envelope.fields.getValue("params"), "$.params")
                    val cropPath = HostJson.asStr(params.fields.getValue("crop_png"), "$.params.crop_png")
                    val bytes = Files.readAllBytes(Path.of(cropPath))
                    val declared = HostJson.asStr(params.fields.getValue("crop_sha256"), "$.params.crop_sha256")
                    if (bytes.sha256Hex() != declared) {
                        error("CROP_HASH_MISMATCH", "host crop file differs from declared digest")
                    } else {
                        val systemId = HostJson.asStr(params.fields.getValue("system_id"), "$.params.system_id")
                        val json = lineResultJson(systemId = systemId, cropSha = declared)
                        val response = HostJson.obj(
                            "identity" to testIdentity().toJson(),
                            "line_result_json" to HostJson.str(json),
                            "line_result_sha256" to HostJson.str(json.sha256Hex()),
                        )
                        if (mode == "wrong-id") {
                            println(HostJson.stringify(HostJson.obj(
                                "jsonrpc" to HostJson.str("2.0"),
                                "id" to HostJson.num(id + 1),
                                "result" to response,
                            )))
                            System.out.flush()
                        } else {
                            result(response)
                        }
                    }
                }
                else -> error("BAD_MODE", "unknown fake worker mode $mode")
            }
            "shutdown" -> {
                result(HostJson.obj())
                return
            }
            else -> error("METHOD_NOT_FOUND", "unknown method $method")
        }
    }
}
