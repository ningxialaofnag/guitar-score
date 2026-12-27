@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.guitarscore.ui.render

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.dataWithContentsOfFile
import platform.posix.memcpy

/**
 * iOS：从应用 bundle 读 `Bravura.otf`。
 *
 * **集成要求**：iOS 外壳（`ios/build_app.sh`）必须把
 * `ui/src/commonMain/resources/Bravura.otf` 拷进 `.app` 根目录。
 * KMP 的 `commonMain/resources` 不会自动进 iOS 应用包——spike 阶段就是这样手工组装的
 * `.app`（见 docs/handoff/render-spike.md §3）。
 *
 * 读不到返回 null：渲染层降级成几何形状，谱面仍然可读（不崩、不豆腐块）。
 */
actual fun loadMusicFontBytes(): ByteArray? {
    val path = NSBundle.mainBundle.pathForResource("Bravura", ofType = "otf") ?: return null
    val data = NSData.dataWithContentsOfFile(path) ?: return null
    val length = data.length.toInt()
    if (length <= 0) return null
    val bytes = ByteArray(length)
    bytes.usePinned { pinned ->
        memcpy(pinned.addressOf(0), data.bytes, length.convert())
    }
    return bytes
}
