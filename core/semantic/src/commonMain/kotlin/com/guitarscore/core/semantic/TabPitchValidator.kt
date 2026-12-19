package com.guitarscore.core.semantic

import com.guitarscore.contract.Event
import com.guitarscore.contract.Issue
import com.guitarscore.contract.IssueSeverity
import com.guitarscore.contract.Score
import com.guitarscore.core.model.Pitch

/**
 * 校对页的「六线谱 ↔ 五线谱」交叉校验。
 *
 * 五线谱记谱的 `pitch_midi` 是实际发声音高；六线谱的弦号、品位在 [Score.tuning]
 * 与 [Score.capo] 下也唯一决定一个发声音高。两边同时存在时，它们必须是同一个音。
 * 以前改六线谱数字只写 string_id/fret，不同步音高，也不检查是否矛盾；改完仍显示
 * 「未发现问题」——这条校验补上这个缺口。
 *
 * 不进入 [ScoreSemantics.validate]：导入/乐理检查对历史谱面的既有口径不变；
 * 由校对页把本结果和 validate 合并显示。
 */
internal class TabPitchValidator(private val score: Score) {
    private val issues = ArrayList<Issue>()

    fun validate(): List<Issue> {
        for (measure in score.measures) {
            for (voice in measure.voices) {
                for (event in voice.events) {
                    checkEvent(event)
                }
            }
        }
        return issues.sortedWith(
            compareBy(
                { it.measure_index ?: -1 },
                { it.note_id ?: "" },
                { it.code },
                { it.message },
            ),
        )
    }

    private fun checkEvent(event: Event) {
        if (event.is_rest) return
        // 泛音的记谱音高不是「空弦+品位」的直接结果，不能按普通实音比较。
        if (event.techniques?.harmonic != null) return
        val writtenSounding = event.pitch_midi ?: return
        val stringNumber = event.string_id ?: return
        val fret = event.fret ?: return
        if (stringNumber !in 1..6 || fret !in 0..19) return
        val openMidi = score.tuning.strings.firstOrNull { it.string_id == stringNumber }?.open_pitch_midi ?: return
        val tabSounding = openMidi + fret + score.capo
        if (tabSounding !in 0..127 || tabSounding == writtenSounding) return

        val delta = tabSounding - writtenSounding
        report(
            message = "六线谱的 $stringNumber 弦 $fret 品发出 ${name(tabSounding)}，" +
                "五线谱这个音是 ${name(writtenSounding)}，两处对不上（相差 ${kotlin.math.abs(delta)} 个半音）。",
            event = event,
        )
    }

    private fun name(midi: Int): String = Pitch(midi).fullName.replace("#", "♯")

    private fun report(message: String, event: Event) {
        issues += Issue(
            severity = IssueSeverity.ERROR,
            code = IssueCodes.STRING_FRET_PITCH_MISMATCH,
            message = message,
            measure_index = event.measure_index.takeIf { it in score.measures.indices },
            note_id = event.note_id,
            linear_index = null,
        )
    }
}
