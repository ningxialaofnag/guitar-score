package com.guitarscore.app.omr

import com.guitarscore.app.playback.PlaybackPlan
import com.guitarscore.app.playback.PlaybackPlanBuilder
import com.guitarscore.contract.Score
import com.guitarscore.core.semantic.ScoreSemantics

/**
 * 校对页试听（T-0507）：把当前（可能经过人工修改的）`Score` 展开成演奏顺序，
 * 再生成与看谱页同一口径的 [PlaybackPlan]（同一套 `ScoreSemantics.expand` + tempo 积分）。
 *
 * 纯计算、不碰音频设备：界面在后台线程调用后再交给 `PlaybackAudioSynth` 与 `PlaybackPlayer`。
 * 跳转死循环、非法结构等会让 [ScoreSemantics.expand] 抛异常，调用方用 `runCatching` 接住，
 * 在试听行里显示错误提示，不让试听把校对页带崩。
 */
internal fun proofreadingPlaybackPlan(score: Score): PlaybackPlan =
    PlaybackPlanBuilder.build(score, ScoreSemantics.expand(score))
