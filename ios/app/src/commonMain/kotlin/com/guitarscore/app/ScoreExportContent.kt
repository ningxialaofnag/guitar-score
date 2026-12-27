package com.guitarscore.app

import com.guitarscore.contract.FingeringAssignment
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreFormat
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import com.guitarscore.core.musicxml.MusicXmlWriter

/**
 * R55：单曲导出的内容与用户此刻在 App 里看到、保存的谱一致。
 *
 * R14 的导出直接交回曲库里的原始 MusicXML 字节。对一份从未改动的导入谱，
 * 这样能最大程度保留原文件；但用户已经在 App 里做过两类修改时，原字节就旧了：
 * 一是 R21 的「乐谱信息」曲名/作曲家，二是 R49–R51 保存的指法修改。
 * 再按原始字节导出，文件还写着旧曲名，或者回到自动指法，和屏幕不符。
 *
 * 处理规则：
 * - 两者都没有：**原样返回**原字节（保持 R14 的往返保真，不无端重写来源文件）。
 * - 只有曲名/作曲家：解析一次，只同步这两个元数据字段后用同一个 MusicXmlWriter 写出。
 * - 有指法记录：重建这份谱的编辑会话、重放保存记录，用当前经过局部重算的指法
 *   写回每个音已有的 `<string>/<fret>/<fingering>/<pluck>`；曲名作曲家一并同步。
 *
 * 这里是纯数据层，不碰界面状态；调用方负责放到后台线程，并在失败时告诉用户，
 * 不能失败后悄悄退回到旧字节。
 */
internal fun musicXmlBytesForExport(
    entry: LibraryEntry,
    originalBytes: ByteArray,
    metadataOverride: ScoreMetadataOverride?,
    fingeringLog: List<FingeringEditOp>,
): ByteArray {
    if (metadataOverride == null && fingeringLog.isEmpty()) return originalBytes
    if (fingeringLog.isEmpty()) {
        val parsed = MusicXmlScoreParser().parse(originalBytes, ScoreFormat.MUSICXML)
        return MusicXmlWriter.writeBytes(parsed.copy(meta = parsed.meta.withExportMetadata(metadataOverride)))
    }
    val host = ScoreDocumentBuilder.buildEditHost(entry, originalBytes)
    host.restoreFingeringEditLog(fingeringLog)
    return MusicXmlWriter.writeBytes(host.scoreForExport(metadataOverride))
}

/** 只覆盖用户明确改过的字段；null 表示沿用原谱里的值。 */
internal fun ScoreMeta.withExportMetadata(
    override: ScoreMetadataOverride?,
): ScoreMeta = copy(
    title = override?.title ?: title,
    composer = override?.composer ?: composer,
)

/** 导出时把当前指法写回 `Score` 事件（供 [ScoreExportContent] 的写盘路径使用）。 */
internal fun Score.applyExportFingerings(
    assignments: Map<String, FingeringAssignment>,
): Score = if (assignments.isEmpty()) this else copy(
    measures = measures.map { measure ->
        measure.copy(voices = measure.voices.map { voice ->
            voice.copy(events = voice.events.map { event ->
                val assignment = assignments[event.note_id] ?: return@map event
                event.copy(
                    string_id = assignment.string_id,
                    fret = assignment.fret,
                    left_finger = assignment.left_finger,
                    right_finger = assignment.right_finger,
                )
            })
        })
    },
)
