package com.guitarscore.tools.scorelint

import java.io.File

/**
 * 黄金集标注的**读取子集**。
 *
 * 只读评分需要的字段（标题、速度、状态、候选 assignment），不复制整个 wrapper。
 * 权威格式是 `core-test/golden/ANNOTATION.md` 与 `contracts/schema/fingering-result.schema.json`；
 * 这里不校验 schema（那是 `check_golden.py` 的活），只要求字段存在且类型正确。
 */
internal class AnnotationAssignment(
    val noteId: String,
    val linearIndex: Int,
    val stringId: Int,
    val fret: Int,
    val leftFinger: Int?,
    val rightFinger: String?,
    val position: Int,
)

internal class AnnotationCandidate(
    val rank: Int,
    val label: String,
    val assignments: List<AnnotationAssignment>,
) {
    val byNoteId: Map<String, AnnotationAssignment> = assignments.associateBy { it.noteId }
}

internal class GoldenAnnotation(
    val file: File,
    val slug: String,
    val title: String?,
    val tempoBpm: Double?,
    val status: String,
    val candidateCount: Int,
    val candidates: List<AnnotationCandidate>,
    val noteCount: Int,
    /** 标注声称的 MusicXML 路径（相对 `core-test/golden/`）与 SHA-256。 */
    val musicXmlPath: String?,
    val musicXmlSha256: String?,
) {
    /** 推荐答案（rank 1）；协议 §3.3：首选指标只对这条算。 */
    val recommended: AnnotationCandidate
        get() = candidates.firstOrNull { it.rank == 1 }
            ?: candidates.minByOrNull { it.rank }
            ?: throw IllegalArgumentException("$slug：标注没有候选")
}

internal object GoldenAnnotationReader {

    fun read(file: File): GoldenAnnotation {
        if (!file.isFile) throw InputError("标注文件不存在：${file.path}")
        val text = try {
            file.readText()
        } catch (e: java.io.IOException) {
            throw InputError("读不了标注文件 ${file.path}：${e.message}", e)
        }
        val root = try {
            JsonView(JsonParser.parse(text), file.name)
        } catch (e: JsonParseException) {
            throw InputError("标注 JSON 语法错误：${file.path}\n  ${e.message}", e)
        }

        val piece = root.obj("piece")
        val annotation = root.obj("annotation")
        val musicXml = root.obj("musicxml")
        val result = root.obj("fingering_result")
        val candidatesJson = result.array("candidates")
        if (candidatesJson.isEmpty()) {
            throw InputError("标注里没有任何候选：${file.path}")
        }

        val candidates = candidatesJson.map { candidateJson ->
            val rank = candidateJson.int("candidate_rank")
            val assignments = candidateJson.array("assignments").map { item ->
                AnnotationAssignment(
                    noteId = item.string("note_id"),
                    linearIndex = item.int("linear_index"),
                    stringId = item.int("string_id"),
                    fret = item.int("fret"),
                    leftFinger = item.intOrNull("left_finger"),
                    rightFinger = item.stringOrNull("right_finger"),
                    position = item.int("position"),
                )
            }
            AnnotationCandidate(
                rank = rank,
                label = candidateJson.string("label"),
                assignments = assignments,
            )
        }.sortedBy { it.rank }

        val declaredCount = result.int("candidate_count")
        if (declaredCount != candidates.size) {
            throw InputError(
                "标注自相矛盾：candidate_count=$declaredCount，实际 ${candidates.size} 条（${file.path}）",
            )
        }

        val slug = piece.stringOrNull("id")
            ?: file.name.removeSuffix(".annotation.json").removeSuffix(".json")

        return GoldenAnnotation(
            file = file,
            slug = slug,
            title = piece.stringOrNull("title"),
            tempoBpm = runCatching { piece.double("tempo_bpm") }.getOrNull(),
            status = annotation.string("status"),
            candidateCount = candidates.size,
            candidates = candidates,
            noteCount = candidates.first().assignments.size,
            musicXmlPath = musicXml.stringOrNull("path"),
            musicXmlSha256 = musicXml.stringOrNull("sha256"),
        )
    }
}
