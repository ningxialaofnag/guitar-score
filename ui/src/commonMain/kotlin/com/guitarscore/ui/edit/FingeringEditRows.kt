package com.guitarscore.ui.edit

import com.guitarscore.contract.FingeringResult
import com.guitarscore.contract.LinearTimeline
import com.guitarscore.core.model.Pitch

/**
 * 指法编辑面板的一行：一个发声音现在的指法（T-0305）。
 *
 * 这是**只读投影**，不是状态机：界面拿它渲染，用户点了改指法时由宿主（`:ui:preview`）
 * 调 `FingeringEditSession.apply`，再把新的 [FingeringResult] 投影回来。这样 `:ui`
 * 仍然不依赖 `:core:fingering`（依赖表见 `ui/build.gradle.kts` 头注释），
 * 「改指法」这条逻辑只有一处。
 *
 * @property noteId 契约 `note_id`。
 * @property pitchName 带八度的音名，如 `"C4"`。用来核对「改完还是同一个音」。
 * @property stringNumber 弦号 1..6。
 * @property fret 品位 0..19。
 * @property leftFinger 左手手指 1..4；空弦为 null。
 * @property fingerLabel 界面显示用的手指符号（⓵⓶⓷⓸），空弦为「空」。
 * @property position 所属把位。
 * @property isUserModified 用户手动改过（契约 `user_modified`）。
 * @property isLocked 是否已锁：显式锁 ∪ `user_modified`。锁住的音重算不会动它。
 * @property measureLabel 乐谱显示用的小节号（如 "9"、"12a"）。长谱里光有音名无法
 *   找到要改的那个音，所以每行也带小节号；投影缺省回落为 1 起的源小节下标。
 * @property rightFinger 右手手指 p/i/m/a；延音终点等不需要右手手指的 assignment
 *   为 null。R108 起可点选。
 */
data class FingeringEditRow(
    val noteId: String,
    val pitchName: String,
    val stringNumber: Int,
    val fret: Int,
    val leftFinger: Int?,
    val fingerLabel: String,
    val position: Int,
    val isUserModified: Boolean,
    val isLocked: Boolean,
    val measureLabel: String = "",
    val rightFinger: String? = null,
)

/**
 * 一个可选指法（界面侧）。
 *
 * 与 `:core:fingering` 的 `FingeringOption` 字段一一对应，但**不复用那个类型**：
 * `:ui` 不能依赖求解器模块。映射由宿主做，只有 6 个字段，不会走样。
 *
 * @property stringNumber 弦号 1..6。
 * @property fret 品位 0..19。
 * @property leftFinger 左手手指 1..4；空弦为 null。
 * @property fingerLabel 界面显示用的手指符号。
 * @property pitchName 该位置的发声音名。
 * @property isCurrent 是否当前采用。
 */
data class FingeringEditOptionView(
    val stringNumber: Int,
    val fret: Int,
    val leftFinger: Int?,
    val fingerLabel: String,
    val pitchName: String,
    val isCurrent: Boolean,
)

/** 左手手指 1..4 的界面符号；空弦给「空」。与 `:core:fingering` 的 `LeftFinger.symbol` 同形。 */
fun fingerSymbol(finger: Int?): String = when (finger) {
    1 -> "⓵"
    2 -> "⓶"
    3 -> "⓷"
    4 -> "⓸"
    null -> "空"
    else -> "?"
}

/**
 * 把契约结果投影成可编辑的行。
 *
 * 行的顺序 = 时间轴顺序（不是 assignment 顺序）：用户是在谱面上按小节看音的，
 * 界面必须和数据同序，否则「上一个/下一个」会跳。
 *
 * 只列**有 assignment 的音**：休止符与纯延音终点不产生 assignment（契约），
 * 它们本来就没有指法可改。
 */
fun fingeringEditRows(
    result: FingeringResult,
    timeline: LinearTimeline,
    measureLabels: Map<Int, String> = emptyMap(),
): List<FingeringEditRow> {
    val byNoteId = result.candidates.firstOrNull()?.assignments?.associateBy { it.note_id }
        ?: return emptyList()
    val locked = result.locked_note_ids
    val rows = ArrayList<FingeringEditRow>(byNoteId.size)
    for (event in timeline.events) {
        val assignment = byNoteId[event.note_id] ?: continue
        // 有 assignment 的音一定有音高；没有就跳过而不是编一个假音名。
        val midi = event.pitch_midi ?: continue
        rows += FingeringEditRow(
            noteId = assignment.note_id,
            pitchName = Pitch(midi).fullName,
            stringNumber = assignment.string_id,
            fret = assignment.fret,
            leftFinger = assignment.left_finger,
            fingerLabel = fingerSymbol(assignment.left_finger),
            position = assignment.position,
            isUserModified = assignment.user_modified,
            isLocked = assignment.user_modified || assignment.note_id in locked,
            // 显示用乐谱小节号；没有映射（旧夹具/预览）时退回 1 起的源小节下标，
            // 不把缺失变成空字符串而让界面出现「第 小节」。
            measureLabel = measureLabels[event.score_measure_index]?.takeIf { it.isNotBlank() }
                ?: (event.score_measure_index + 1).toString(),
            rightFinger = assignment.right_finger,
        )
    }
    return rows
}

/**
 * 选中音在行列表里的前后跳转（界面的「上一个/下一个」）。
 *
 * 放在这里而不是 Composable 里，是为了能在 commonTest 里断言边界（到头/到尾不越界、
 * 找不到时原地不动）——这类小逻辑最容易在界面里写错且没人测。
 *
 * @param rows 行列表（时间轴顺序）。
 * @param current 当前选中的 `note_id`。
 * @param delta 负数往前、正数往后。
 * @return 新的 `note_id`；[current] 不在列表里时返回第一行（`delta >= 0`）或最后一行。
 */
fun neighborNoteId(rows: List<FingeringEditRow>, current: String?, delta: Int): String? {
    if (rows.isEmpty()) return null
    if (delta == 0) return current ?: rows.first().noteId
    val index = rows.indexOfFirst { it.noteId == current }
    if (index < 0) {
        return if (delta > 0) rows.first().noteId else rows.last().noteId
    }
    val target = (index + delta).coerceIn(0, rows.lastIndex)
    return rows[target].noteId
}
