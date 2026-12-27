package com.guitarscore.app.annotation

/**
 * R88：原谱批注存储，一份原谱一个 `Annotations/<安全 id>.goi` 文件。
 * 与指法谱的 `.msa` 文件分在不同目录/后缀，不参与指法谱排版锚点。
 */
interface OriginalInkStore {
    fun listIds(): List<String>

    fun load(originalId: String): OriginalInkDocument?

    fun save(doc: OriginalInkDocument): Boolean

    fun clear(originalId: String): Boolean
}

/** 平台缝：iOS 与 Android 的 Documents/filesDir；jvm 单测走临时目录。 */
expect fun platformOriginalInkStore(): OriginalInkStore
