package com.guitarscore.tools.scorelint

import com.guitarscore.contract.FingeringSolution
import com.guitarscore.contract.FingeringSource
import com.guitarscore.contract.ReviewStatus
import com.guitarscore.contract.Score

/**
 * 把求解出来的指法写回 `Score`，交给 `core/musicxml.MusicXmlWriter` 导出。
 *
 * 写回的是契约 `Event` 上已有的六个指法字段（`string_id/fret/left_finger/right_finger/
 * fingering_confidence/fingering_source`），不是另造一份 DTO。导出器看到这些字段就会
 * 写 `<notations><technical><string/><fret/><fingering/><pluck/></technical></notations>`。
 *
 * **不写 `fingering_confidence`**：求解器不产出逐音置信度（见 `bench` 表脚注），
 * 写 0 或 1 都是编数；保持 null，导出器自然不写。
 */
internal object FingeringExporter {

    /** 写回结果：新 Score（revision +1）与实际写入的 assignment 数。 */
    class Applied(val score: Score, val appliedAssignments: Int)

    fun apply(score: Score, solution: FingeringSolution): Applied {
        val byNote = solution.assignments.associateBy { it.note_id }
        var applied = 0
        val measures = score.measures.map { measure ->
            measure.copy(
                voices = measure.voices.map { voice ->
                    voice.copy(
                        events = voice.events.map { event ->
                            val assignment = byNote[event.note_id] ?: return@map event
                            applied++
                            event.copy(
                                string_id = assignment.string_id,
                                fret = assignment.fret,
                                left_finger = assignment.left_finger,
                                right_finger = assignment.right_finger,
                                fingering_confidence = null,
                                fingering_source = FingeringSource.AUTO,
                                review_status = ReviewStatus.PENDING,
                            )
                        },
                    )
                },
            )
        }
        // 内容变了就升修订号：排版缓存/指法结果都靠它失效。
        return Applied(
            score = score.copy(measures = measures, score_revision = score.score_revision + 1),
            appliedAssignments = applied,
        )
    }
}
