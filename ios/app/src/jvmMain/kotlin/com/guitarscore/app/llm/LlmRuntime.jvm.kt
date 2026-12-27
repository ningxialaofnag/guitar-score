package com.guitarscore.app.llm

import com.guitarscore.core.llmomr.HttpWireResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Base64

actual fun encodeBase64Llm(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

private val jvmHttp: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(30)).build()

actual suspend fun platformPostJson(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): HttpWireResponse =
    withContext(Dispatchers.IO) {
        val b = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMillis(timeoutMs))
            .POST(HttpRequest.BodyPublishers.ofString(body))
        for ((k, v) in headers) b.header(k, v)
        val r = jvmHttp.send(b.build(), HttpResponse.BodyHandlers.ofString())
        HttpWireResponse(r.statusCode(), r.body())
    }
