package com.guitarscore.core.layout

/**
 * 整改 A-2：一个三连音组（3 个等时值、连续时值的音）。
 *
 * 契约 `Event` 没有连音/三连音字段，但 `duration_tick` 足以把「音在 2/3 的时值上」的
 * 三连音与普通音符区分开：一个三连音音符的时值 d 满足 `d × 3/2` 是某个基本时值
 * （四分/八分/十六分…）。例如四分音符三连音的 d = 2/3 四分，`d × 3/2 = 四分`；
 * 普通三个四分音符 d = 四分，`d × 3/2 = 附点四分`（不是基本时值），不会误判。
 *
 * 这是给「三连音标 3」用的推断，不是对契约的改写：只影响排版字形，不写回 Score。
 * 真正要按 MusicXML `<time-modification>` 精确区分三连音与其他连音组，仍属 D-1。
 */
internal data class TripletGroup(
    val voiceIndex: Int,
    /** 三个音所在的全局列下标（升序）。 */
    val columnIndices: List<Int>,
    /** 三个音是否同属一个成杠组（成杠的 `3` 标在符杠上，未成杠的标在音符旁）。 */
    val beamed: Boolean,
)

internal object TripletDetection {

    private const val EPSILON = 1e-6

    /**
     * 检测所有三连音组。
     *
     * 只从 **有音符的列** 出发（休止符/装饰音不参与），按声部、按小节分组；连续
     * 等时值且 `onset` 恰好相差一个时值的音组成一个 run，run 长度是 3 的倍数且
     * 时值满足 [isTripletUnit] 时，每 3 个切一组。这样 6 个三连音八分会切成两组，
     * 而不是漏标或整串只标一个。
     */
    fun detect(
        columns: List<LayoutColumn>,
        ticksPerQuarter: Int,
        beamGroups: List<BeamGroupPlan>,
        columnStemGroups: List<List<StemGroupInfo>>,
    ): List<TripletGroup> {
        if (columns.isEmpty()) return emptyList()
        val tpq = if (ticksPerQuarter > 0) ticksPerQuarter.toDouble() else 480.0
        // 每个声部的「每列一个音符组」。
        val byVoice = HashMap<Int, MutableList<VoiceNote>>()
        for (columnIndex in columnStemGroups.indices) {
            for (group in columnStemGroups[columnIndex]) {
                if (group.value == null || group.events.isEmpty()) continue
                val first = group.events.first()
                val duration = group.events.minOfOrNull { it.duration_tick } ?: continue
                if (duration <= 0L) continue
                byVoice.getOrPut(group.voiceIndex) { ArrayList() }.add(
                    VoiceNote(
                        columnIndex = columnIndex,
                        measureIndex = first.measure_index,
                        onsetTick = first.onset_tick,
                        durationTick = duration,
                        beamGroupId = group.beamGroupId,
                    ),
                )
            }
        }
        if (byVoice.isEmpty()) return emptyList()

        val out = ArrayList<TripletGroup>()
        for ((voiceIndex, notes) in byVoice) {
            notes.sortWith(
                compareBy<VoiceNote> { it.measureIndex }
                    .thenBy { it.onsetTick }
                    .thenBy { it.columnIndex },
            )
            var index = 0
            while (index < notes.size) {
                var end = index + 1
                val duration = notes[index].durationTick
                while (
                    end < notes.size &&
                    notes[end].measureIndex == notes[index].measureIndex &&
                    notes[end].durationTick == duration &&
                    notes[end].onsetTick == notes[end - 1].onsetTick + duration
                ) {
                    end++
                }
                val runLength = end - index
                if (
                    runLength >= 3 && runLength % 3 == 0 &&
                    isTripletUnit(duration, tpq)
                ) {
                    var cursor = index
                    while (cursor + 3 <= end) {
                        val three = notes.subList(cursor, cursor + 3)
                        val beamId = three.first().beamGroupId
                        out.add(
                            TripletGroup(
                                voiceIndex = voiceIndex,
                                columnIndices = three.map { it.columnIndex },
                                beamed = beamId != null && three.all { it.beamGroupId == beamId } &&
                                    beamGroups.any { it.groupId == beamId },
                            ),
                        )
                        cursor += 3
                    }
                }
                index = end
            }
        }
        return out
    }

    /**
     * 时值 d 是否属于三连音：`d × 3/2` 是一个基本音符时值（4/2/1/1/2/1/4… 个四分音符）。
     * 基本时值序列从全音符到 1024 分；三连音八分 d = 1/3 四分 → 1/2 四分（八分）。
     */
    fun isTripletUnit(durationTick: Long, ticksPerQuarter: Double): Boolean {
        if (durationTick <= 0L || ticksPerQuarter <= 0.0) return false
        val baseQuarters = durationTick.toDouble() * 1.5 / ticksPerQuarter
        var value = 4.0
        while (value >= 1.0 / 1024.0) {
            if (kotlin.math.abs(baseQuarters - value) <= EPSILON * maxOf(1.0, value)) return true
            value /= 2.0
        }
        return false
    }

    private data class VoiceNote(
        val columnIndex: Int,
        val measureIndex: Int,
        val onsetTick: Long,
        val durationTick: Long,
        val beamGroupId: String?,
    )
}
