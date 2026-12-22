package com.guitarscore.app

import com.guitarscore.contract.Event
import com.guitarscore.contract.Jump
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Measure
import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.Score
import com.guitarscore.contract.Slur
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.UnparsedNode
import com.guitarscore.contract.Voice

/**
 * R112：把 OMR 逐页产出的 MusicXML 合成**一本曲子的一份 Score**。
 *
 * 用户看到的是整本谱，不再是一页一首。每页保留为排版的一页：
 * 第 2 页起在该页第一小节写 `<print new-page="yes"/>`；排版引擎读它并强制分页。
 * 小节下标、tick、播放结构、连音线/指法引用和 unparsed 节点路径都随页偏移重写。
 *
 * 这里只做纯数据合并，不执行 I/O，也不决定何时保存（见 App 的队列收尾）。
 */
internal object OmrBookMerger {
    const val BOOK_SCORE_PREFIX = "mx-book-"

    fun scoreIdForOriginal(originalId: String): String = BOOK_SCORE_PREFIX + originalId

    /**
     * [pages] 必须按原谱第 1 页到最后 1 页排列。空表返回 null；每页的
     * ticks_per_quarter 必须相同（同一 App 的 OMR 输出恒相同）。
     */
    fun merge(originalId: String, pages: List<Score>, title: String? = null): Score? {
        if (pages.isEmpty()) return null
        val first = pages.first()
        val tpq = first.ticks_per_quarter
        require(pages.all { it.ticks_per_quarter == tpq }) { "各页识别谱的 ticks_per_quarter 不一致" }

        val measures = ArrayList<Measure>()
        val slurs = ArrayList<Slur>()
        val repeats = ArrayList<com.guitarscore.contract.Repeat>()
        val voltas = ArrayList<com.guitarscore.contract.Volta>()
        val jumps = ArrayList<Jump>()
        val tempo = ArrayList<TempoMark>()
        val keys = ArrayList<KeySignature>()
        val times = ArrayList<TimeSignature>()
        val rehearsals = ArrayList<RehearsalMark>()
        val harmonies = ArrayList<com.guitarscore.contract.HarmonyMark>()
        val unparsed = ArrayList<UnparsedNode>()

        var measureOffset = 0
        var tickOffset = 0L

        for ((pageIndex, page) in pages.withIndex()) {
            if (page.measures.isEmpty()) continue
            val prefix = if (pageIndex == 0) "" else "pg${pageIndex + 1}-"
            val off = measureOffset
            val baseTick = page.measures.first().start_tick

            val firstNewMeasure = page.measures.first().measure_index + off
            if (pageIndex > 0) {
                addPageBreakIfMissing(unparsed, firstNewMeasure)
            }

            for (measure in page.measures) {
                val newIndex = measure.measure_index + off
                val voices = measure.voices.map { voice ->
                    Voice(
                        voice_index = voice.voice_index,
                        part_id = voice.part_id,
                        staff_index = voice.staff_index,
                        events = voice.events.map { event ->
                            event.copy(
                                note_id = prefix + event.note_id,
                                measure_index = newIndex,
                                slur_ids = event.slur_ids.map { prefix + it },
                                tie = event.tie?.let {
                                    // 跨页延音组只在这条链的相邻页之间共享，不能按页加前缀，
                                    // 否则两端会各自变成不同组；已解析的成对证据在页缓存中保留。
                                    val groupId = if (it.tie_group_id.startsWith(
                                            OmrCrossPageTieResolver.TIE_GROUP_PREFIX,
                                        )
                                    ) it.tie_group_id else prefix + it.tie_group_id
                                    it.copy(tie_group_id = groupId)
                                },
                                chord_id = event.chord_id?.let { prefix + it },
                                beam_group_id = event.beam_group_id?.let { prefix + it },
                            )
                        },
                    )
                }
                measures += measure.copy(
                    measure_index = newIndex,
                    number = (newIndex + 1).toString(),
                    start_tick = tickOffset + (measure.start_tick - baseTick),
                    voices = voices,
                )
            }

            for (slur in page.slurs) {
                slurs += slur.copy(
                    slur_id = prefix + slur.slur_id,
                    from_note_id = prefix + slur.from_note_id,
                    to_note_id = prefix + slur.to_note_id,
                )
            }
            for (repeat in page.playback_map.repeats) {
                repeats += repeat.copy(
                    from_measure_index = repeat.from_measure_index + off,
                    to_measure_index = repeat.to_measure_index + off,
                )
            }
            for (volta in page.playback_map.voltas) {
                voltas += volta.copy(
                    volta_group_id = prefix + volta.volta_group_id,
                    from_measure_index = volta.from_measure_index + off,
                    to_measure_index = volta.to_measure_index + off,
                )
            }
            for (jump in page.playback_map.jumps) {
                jumps += jump.copy(
                    from_measure_index = jump.from_measure_index + off,
                    target_measure_index = jump.target_measure_index?.plus(off),
                    fine_measure_index = jump.fine_measure_index?.plus(off),
                    coda_measure_index = jump.coda_measure_index?.plus(off),
                )
            }
            for (mark in page.tempo_map) tempo += mark.copy(measure_index = mark.measure_index + off)
            for (mark in page.key_signatures) keys += mark.copy(measure_index = mark.measure_index + off)
            for (mark in page.time_signatures) times += mark.copy(measure_index = mark.measure_index + off)
            for (mark in page.rehearsal_marks) rehearsals += mark.copy(measure_index = mark.measure_index + off)
            for (mark in page.harmonies) harmonies += mark.copy(measure_index = mark.measure_index + off)

            for (node in page.unparsed_nodes) {
                // 第 2 页起的文件头节点与第 1 页重复，不带；小节内真正缺失的内容全部保留。
                if (pageIndex > 0 && "/measure[" !in node.parent_path) continue
                unparsed += node.copy(
                    parent_path = rewriteMeasurePath(node.parent_path, off),
                    node_id = "${node.node_id}@p${pageIndex + 1}",
                    raw_fragment = node.raw_fragment,
                )
            }

            measureOffset += page.measures.size
            tickOffset += page.measures.maxOf { it.start_tick - baseTick + it.duration_ticks }
        }
        if (measures.isEmpty()) return null

        // OMR 偶尔会把一个同时发声组识别成 7 个音（六弦吉他物理上弹不了）。这种页
        // 单页保存后也可能点开失败；整本合成前统一收拾：优先保留合理音域（E2..E6）
        // 的前 6 个音，无法凑齐合理音域时取前 6 个。被移除的音引用从连音线里清掉。
        val droppedNoteIds = dropImpossibleSimultaneousNotes(measures)
        val remainingIds = measures.asSequence()
            .flatMap { it.voices.asSequence() }
            .flatMap { it.events.asSequence() }
            .map { it.note_id }
            .toHashSet()
        val safeSlurs = slurs.filter { it.from_note_id in remainingIds && it.to_note_id in remainingIds }
        val normalizedUnparsed = normalizeUnparsed(unparsed)
        val meta = first.meta.let { if (title != null) it.copy(title = title) else it }
        return first.copy(
            score_id = scoreIdForOriginal(originalId),
            score_revision = maxOf(1L, first.score_revision),
            meta = meta,
            source = first.source.copy(
                source_file_ref = originalId,
                raw_assets = pages.flatMap { it.source.raw_assets }
                    .distinctBy { it.sha256 to it.file_ref },
            ),
            measures = measures,
            playback_map = first.playback_map.copy(
                repeats = repeats, voltas = voltas, jumps = jumps,
            ),
            slurs = safeSlurs,
            tempo_map = tempo,
            key_signatures = keys,
            time_signatures = times,
            rehearsal_marks = rehearsals,
            revision_history = pages.flatMap { it.revision_history },
            unparsed_nodes = normalizedUnparsed,
            harmonies = harmonies,
        )
    }

    private fun rewriteMeasurePath(path: String, offset: Int): String =
        Regex("""/measure\[(\d+)]""").replace(path) { match ->
            val old = match.groupValues[1].toInt() - 1
            "/measure[${old + offset + 1}]"
        }

    private fun addPageBreakIfMissing(unparsed: MutableList<UnparsedNode>, measureIndex: Int) {
        val path = "/score-partwise/part[1]/measure[${measureIndex + 1}]"
        val already = unparsed.any {
            it.parent_path == path && it.raw_fragment.contains("new-page", ignoreCase = true)
        }
        if (already) return
        unparsed += UnparsedNode(
            node_id = "pagebreak-$measureIndex",
            parent_path = path,
            order_index = 0,
            source_format = "musicxml",
            raw_fragment = "<print new-page=\"yes\"/>",
            reason = "整本识别：保留原谱页边界",
        )
    }

    private fun normalizeUnparsed(nodes: List<UnparsedNode>): List<UnparsedNode> {
        val counters = HashMap<String, Int>()
        return nodes.map { node ->
            val order = counters[node.parent_path] ?: 0
            counters[node.parent_path] = order + 1
            node.copy(order_index = order, node_id = "u:${node.parent_path}#$order")
        }
    }
}


/**
 * 把一个同时发声组里超过 6 个的发声事件去掉；返回被去掉的 note_id。
 *
 * 只处理 `pitch_midi != null`、非休止、非延音终点的事件（与指法求解的不在场规则一致）。
 * 在 [midi 40..88] 合理的音域内若有 ≥6 个音，优先取其中按原顺序的前 6 个；若合理音域
 * 不足 6 个，则不再用明显越界的幽灵音来凑数。纯数据裁切，不改原谱、不伪造音符。
 */
private fun dropImpossibleSimultaneousNotes(measures: MutableList<Measure>): Set<String> {
    val dropped = HashSet<String>()
    for (index in measures.indices) {
        val measure = measures[index]
        val sounding = measure.voices.flatMap { it.events }.filter {
            it.pitch_midi != null && !it.is_rest && it.tie?.is_tie_stop != true && !it.is_grace
        }
        val remove = sounding.groupBy { it.onset_tick }.values.flatMap { group ->
            if (group.size <= 6) emptyList()
            else {
                val plausible = group.filter { it.pitch_midi in 40..88 }
                val keep = when {
                    plausible.size >= 6 -> plausible.take(6)
                    plausible.isNotEmpty() -> plausible
                    else -> group.take(6)
                }.map { it.note_id }.toHashSet()
                group.filter { it.note_id !in keep }.map { it.note_id }
            }
        }
        if (remove.isEmpty()) continue
        dropped += remove
        measures[index] = measure.copy(
            voices = measure.voices.map { voice ->
                voice.copy(events = voice.events.filterNot { it.note_id in remove })
            },
        )
    }
    return dropped
}
