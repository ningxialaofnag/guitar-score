package com.guitarscore.app.omr

import com.guitarscore.app.playback.PlaybackPlan
import com.guitarscore.app.playback.PlaybackPlanBuilder
import com.guitarscore.contract.Score
import com.guitarscore.core.semantic.ScoreSemantics

/**
 * 校对页试听（T-0507）：把当前（可能经过人工修改的）`Score` 展开成演奏顺序，
 * 再生成与看谱页同一口径的 [PlaybackPlan]（同一套 `ScoreSemantics.expand` + tempo 积分）。
 *
 * `fromNoteId` 给出时从该音（按展开后的第一次出现）起播：只保留起点不早于它的播放事件，
 * 时间整体减去起点、总时长同步缩短，用来对着选中的音听后面一段。该音是休止符/找不到/
 * 没有发声音高（例如装饰音缺音高）时退回整首，不报错；界面仍按整首提示。
 *
 * 纯计算、不碰音频设备：界面在后台线程调用后再交给 `PlaybackAudioSynth` 与 `PlaybackPlayer`。
 * 跳转死循环、非法结构等会让 [ScoreSemantics.expand] 抛异常，调用方用 `runCatching` 接住，
 * 在试听行里显示错误提示，不让试听把校对页带崩。
 */
internal fun proofreadingPlaybackPlan(score: Score, fromNoteId: String? = null): PlaybackPlan {
    val timeline = ScoreSemantics.expand(score)
    val plan = PlaybackPlanBuilder.build(score, timeline)
    if (fromNoteId == null) return plan
    val startEvent = timeline.events.firstOrNull { it.note_id == fromNoteId } ?: return plan
    if (startEvent.is_rest || startEvent.pitch_midi == null) return plan
    val start = plan.onsetSecondsOf(startEvent.linear_index) ?: return plan
    if (start <= 0.0) return plan
    val kept = plan.events
        .filter { it.onsetSeconds >= start - START_EPSILON }
        .map { it.copy(onsetSeconds = (it.onsetSeconds - start).coerceAtLeast(0.0)) }
    if (kept.isEmpty()) return plan
    val total = kept.maxOf { it.onsetSeconds + it.durationSeconds }
    return PlaybackPlan(kept, total)
}

/** 与 `PlaybackPlan` 内部边界比较同量级的浮点容差。 */
private const val START_EPSILON = 1e-9
