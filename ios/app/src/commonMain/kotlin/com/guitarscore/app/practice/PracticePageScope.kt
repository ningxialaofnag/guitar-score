package com.guitarscore.app.practice

import com.guitarscore.contract.LinearTimeline

/**
 * R68：一次实时校准实际练到的那段时间轴，以及它在原谱线性时间轴中的起点。
 *
 * [timeline] 的 linear_index 仍是 0 起连续（校准器与 PracticeSession 的契约要求），
 * 所以它不能直接拿来画谱：谱面光标/错误标记用的是原谱 [sourceStartIndex] 起的线性序号。
 * 调用方用 [sourceStartIndex] + 切片内的 linear_index 回译到原谱。
 */
data class PracticePageTimeline(
    val timeline: LinearTimeline,
    val sourceStartIndex: Int,
    val startPageIndex: Int,
) {
    /** 本段真正要弹的音符数（不含休止符），用于告诉用户这次练了多少。 */
    val soundingNoteCount: Int get() = timeline.events.count { !it.is_rest }
}

/**
 * 从当前页起截取实际演奏时间轴。
 *
 * 直接照用整首时间轴会让第 2 页进入实时校准的人对着第 1 页弹：游标先显示第 1 首音，
 * 帧循环又会按该线性序号把画面拉回第 1 页。这里取“本页最早一个发声音符”在原谱展开
 * 时间轴里的位置，只留下它到曲末的一段；第一音的 onset 归零，linear_index 重排为
 * 0 起，playback_map 同步重排。计算只读，不改传入的整首时间轴。
 *
 * 不产生半截练习：
 * - 当前页没有发声音符（只有休止或空白）时，退回到整首并从第 1 页开始；
 * - 从第 1 页开始本来就是同一份时间轴，直接返回它，避免无意义复制；
 * - cursorPages 与 events 长度不符（旧/坏数据）时不猜，同样退回整首。
 */
fun practiceTimelineFromPage(
    timeline: LinearTimeline,
    cursorPages: IntArray,
    pageIndex: Int,
): PracticePageTimeline {
    val safePage = pageIndex.coerceAtLeast(0)
    val full = PracticePageTimeline(timeline, sourceStartIndex = 0, startPageIndex = 0)
    if (timeline.events.isEmpty() || cursorPages.size != timeline.events.size) return full
    if (timeline.playback_map.size != timeline.events.size) return full

    val onPage = timeline.events.indices.filter { cursorPages[it] == safePage }
    val start = onPage.firstOrNull { !timeline.events[it].is_rest } ?: onPage.firstOrNull()
        ?: return full
    if (start == 0) {
        return PracticePageTimeline(
            timeline = timeline,
            sourceStartIndex = 0,
            startPageIndex = cursorPages[start],
        )
    }

    val baseTick = timeline.events[start].onset_tick
    val slicedEvents = timeline.events.subList(start, timeline.events.size)
        .mapIndexed { index, event ->
            event.copy(
                linear_index = index,
                onset_tick = (event.onset_tick - baseTick).coerceAtLeast(0L),
            )
        }
    val slicedMap = timeline.playback_map.subList(start, timeline.playback_map.size)
        .mapIndexed { index, entry -> entry.copy(linear_index = index) }
    val lastEnd = slicedEvents.maxOf { it.onset_tick + it.duration_tick }
    val remainingTotal = (timeline.total_ticks - baseTick).coerceAtLeast(0L)
    val sliced = timeline.copy(
        events = slicedEvents,
        playback_map = slicedMap,
        total_ticks = maxOf(lastEnd, remainingTotal),
    )
    return PracticePageTimeline(
        timeline = sliced,
        sourceStartIndex = start,
        startPageIndex = cursorPages[start],
    )
}
