@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.guitarscore.app.telemetry

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.UIKit.UIDevice
import platform.posix.memcpy
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSHomeDirectory
import platform.Foundation.NSBundle
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithBytes
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.writeToFile

private fun telemetryDocumentsDirectory(): String {
    val dirs = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    return (dirs.firstOrNull() as? String) ?: (NSHomeDirectory() + "/Documents")
}

private fun telemetryBytesFromNSData(data: NSData?): ByteArray? {
    if (data == null) return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}

private fun telemetryNSDataFromBytes(bytes: ByteArray): NSData? {
    if (bytes.isEmpty()) return null
    return bytes.usePinned { pinned ->
        NSData.dataWithBytes(pinned.addressOf(0), bytes.size.convert())
    }
}

private fun telemetryReadText(path: String): String? {
    val data = NSData.dataWithContentsOfFile(path) ?: return null
    val bytes = telemetryBytesFromNSData(data) ?: return null
    return runCatching { bytes.decodeToString() }.getOrNull()
}

private fun telemetryWriteText(path: String, text: String): Boolean {
    val data = telemetryNSDataFromBytes(text.encodeToByteArray()) ?: return false
    return data.writeToFile(path, atomically = true)
}

private fun telemetryEnsureDir(dir: String): Boolean {
    val fm = NSFileManager.defaultManager
    if (fm.fileExistsAtPath(dir)) return true
    return fm.createDirectoryAtPath(
        path = dir,
        withIntermediateDirectories = true,
        attributes = null,
        error = null,
    )
}

/**
 * iOS 事件队列：`Documents/Telemetry/events.jsonl`。
 *
 * 每次追加读整份文本再原子写回（上限 500 条，量级几十 KB）：比 NSFileHandle 追加少一处
 * 句柄生命周期问题，且原子写保证崩溃时最多丢最后一条而不是写出半截行。
 */
private class IosTelemetrySink : TelemetrySink {
    private val dir: String get() = telemetryDocumentsDirectory() + "/Telemetry"
    private val file: String get() = "$dir/events.jsonl"

    override fun append(line: String): Boolean {
        if (!telemetryEnsureDir(dir)) return false
        val existing = readLines()
        val combined = (existing + line).joinToString("\n")
        return telemetryWriteText(file, combined)
    }

    override fun readLines(): List<String> {
        val text = telemetryReadText(file) ?: return emptyList()
        if (text.isEmpty()) return emptyList()
        return text.split('\n').filter { it.isNotBlank() }
    }

    override fun clear(): Boolean {
        val fm = NSFileManager.defaultManager
        if (!fm.fileExistsAtPath(file)) return true
        return fm.removeItemAtPath(file, error = null)
    }
}

private class IosOperationMarker : OperationMarker {
    private val dir: String get() = telemetryDocumentsDirectory() + "/Telemetry"
    private val file: String get() = "$dir/operation.marker"

    override fun read(): String? =
        telemetryReadText(file)?.trim()?.takeIf { it.isNotEmpty() }

    override fun write(symbol: String) {
        if (!telemetryEnsureDir(dir)) return
        telemetryWriteText(file, symbol.take(TelemetryRecorder.MAX_TEXT))
    }

    override fun clear() {
        val fm = NSFileManager.defaultManager
        if (fm.fileExistsAtPath(file)) fm.removeItemAtPath(file, error = null)
    }
}

private class IosTelemetrySettings : TelemetrySettings {
    private val defaults: NSUserDefaults get() = NSUserDefaults.standardUserDefaults

    override fun isEnabled(): Boolean {
        // R53：产品版不再采集。全新安装没写过这个键时直接报 false，不创建偏好文件；
        // 旧安装里显式留下 true 的，则交给启动清理改回 false。
        if (defaults.objectForKey(KEY) == null) return false
        return defaults.boolForKey(KEY)
    }

    override fun setEnabled(enabled: Boolean) {
        defaults.setBool(enabled, forKey = KEY)
    }

    private companion object {
        const val KEY: String = "com.guitarscore.telemetry.enabled"
    }
}

private fun iosHardwareMachine(): String? = memScoped {
    val info = alloc<platform.posix.utsname>()
    if (platform.posix.uname(info.ptr) != 0) return@memScoped null
    info.machine.toKString().takeIf { it.isNotBlank() }
}

private fun iosDeviceInfo(): DeviceInfo {
    val simulated = (NSProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] as? String)
        ?.takeIf { it.isNotBlank() }
    val device = UIDevice.currentDevice
    val model = simulated
        ?: iosHardwareMachine()
        ?: device.model
    val version = (NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String)
        ?.takeIf { it.isNotBlank() } ?: "unknown"
    return DeviceInfo(
        model = model,
        osVersion = "${device.systemName} ${device.systemVersion}",
        appVersion = version,
    )
}

private val iosTelemetrySink: TelemetrySink by lazy { IosTelemetrySink() }
private val iosTelemetrySettings: TelemetrySettings by lazy { IosTelemetrySettings() }
private val iosTelemetryMarker: OperationMarker by lazy { IosOperationMarker() }

actual fun platformTelemetrySink(): TelemetrySink = iosTelemetrySink

actual fun platformTelemetrySettings(): TelemetrySettings = iosTelemetrySettings

actual fun platformDeviceInfo(): DeviceInfo = iosDeviceInfo()

actual fun platformTelemetryClock(): Long =
    (NSDate().timeIntervalSince1970 * 1000.0).toLong()

actual fun platformTelemetryMarker(): OperationMarker = iosTelemetryMarker
