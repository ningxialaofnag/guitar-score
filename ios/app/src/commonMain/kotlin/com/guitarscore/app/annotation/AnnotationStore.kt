package com.guitarscore.app.annotation

/**
 * 批注持久化接口：每首曲子一个 `Annotations/<score_id>.msa` 文本文件（编码见
 * [AnnotationCodec]）。批注是用户数据，与只读原谱分文件存放（ADR-006 的单曲文件
 * 是原始 MusicXML；批注不写回 MusicXML，避免识别/排版/导出链路背上一份用户墨迹）。
 *
 * 为什么接口 + expect：纯逻辑（编解码、撤销、清除）在 jvm 单元测试里验证；iOS 文件
 * 位置交给 actual。读写失败不抛异常：读失败当作没有批注，写失败返回 false 由外壳
 * 提示「未保存」——不静默丢用户数据，也不让坏文件把看谱页弄崩。
 */
interface AnnotationStore {
    /**
     * 已有批注的文件主体（备份用；G-1）。文件名是 [safeAnnotationId] 后的形式，
     * 不保证等于原始 score_id；调用方应再 [load] 一次拿文档里的真实 scoreId。
     * 不提供默认实现，避免某个平台漏备份批注时静默成功。
     */
    fun listIds(): List<String>

    /** 读取一首曲子的批注；不存在或损坏返回 null。 */
    fun load(scoreId: String): AnnotationDocument?

    /** 原子写入整份文档；成功返回 true。 */
    fun save(doc: AnnotationDocument): Boolean

    /** 删除一首曲子的批注文件；不存在也返回 true。 */
    fun clear(scoreId: String): Boolean
}

/** 平台缝：iOS `Documents/Annotations/`，jvm 测试用临时目录。 */
expect fun platformAnnotationStore(): AnnotationStore

/** 把 score_id 变成安全的文件名主体（去掉路径分隔符等）。 */
internal fun safeAnnotationId(scoreId: String): String {
    val cleaned = scoreId.map { ch ->
        if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.') ch else '_'
    }.joinToString("")
    return cleaned.ifEmpty { "_" }
}
