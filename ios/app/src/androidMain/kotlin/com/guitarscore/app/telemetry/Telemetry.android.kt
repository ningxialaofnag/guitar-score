package com.guitarscore.app.telemetry

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.guitarscore.app.AndroidHost
import java.io.File

/**
 * 安卓埋点落点（T-0602）：`filesDir/Telemetry/events.jsonl`；开关与运行标记放
 * SharedPreferences。与 iOS 相同的「追加即读回整份再原子写」，上限 500 行。
 */
private class AndroidTelemetrySink(filesDir: File) : TelemetrySink {
    private val dir = File(filesDir, "Telemetry")
    private val file = File(dir, "events.jsonl")

    override fun append(line: String): Boolean = runCatching {
        dir.mkdirs()
        val existing = readLines()
        val text = (existing + line).joinToString("\n")
        val tmp = File(dir, "events.jsonl.tmp")
        tmp.writeText(text)
        if (file.exists()) file.delete()
        tmp.renameTo(file)
    }.getOrDefault(false)

    override fun readLines(): List<String> {
        if (!file.isFile) return emptyList()
        return runCatching { file.readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
    }

    override fun clear(): Boolean = runCatching {
        if (file.exists()) file.delete() else true
    }.getOrDefault(false)
}

private class AndroidTelemetrySettings(prefs: SharedPreferences) : TelemetrySettings {
    private val prefs = prefs

    override fun isEnabled(): Boolean = prefs.getBoolean("enabled", false)

    override fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("enabled", enabled).apply()
    }
}

private class AndroidOperationMarker(private val prefs: SharedPreferences) : OperationMarker {
    override fun read(): String? = prefs.getString("symbol", null)?.takeIf { it.isNotBlank() }

    override fun write(symbol: String) {
        prefs.edit().putString("symbol", symbol).apply()
    }

    override fun clear() {
        prefs.edit().remove("symbol").apply()
    }
}

private fun telemetryPrefs(): SharedPreferences =
    AndroidHost.context().getSharedPreferences("telemetry", Context.MODE_PRIVATE)

actual fun platformTelemetrySink(): TelemetrySink = AndroidTelemetrySink(AndroidHost.filesDir())

actual fun platformTelemetrySettings(): TelemetrySettings = AndroidTelemetrySettings(telemetryPrefs())

actual fun platformDeviceInfo(): DeviceInfo {
    val version = runCatching {
        val context = AndroidHost.context()
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.versionName ?: "unknown"
    }.getOrDefault("unknown")
    return DeviceInfo(model = Build.MODEL ?: "Android", osVersion = "Android ${Build.VERSION.RELEASE}", appVersion = version)
}

actual fun platformTelemetryClock(): Long = System.currentTimeMillis()

actual fun platformTelemetryMarker(): OperationMarker = AndroidOperationMarker(telemetryPrefs())
