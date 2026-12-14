package com.guitarscore.core.righthand

/**
 * 右手测试夹具：用「弦 + 品 + 时间」三样东西造输入，不必手写 `RightHandNote`。
 *
 * 音高用标准定弦（E2 A2 D3 G3 B3 E4）推出来，这样测试里写 `string 3 fret 2` 就是
 * A3，和真实谱面同一口径。
 */
internal object Fixtures {

    /** 标准定弦空弦 MIDI，索引 1..6（细→粗）。 */
    val OPEN_MIDI: Map<Int, Int> = mapOf(1 to 64, 2 to 59, 3 to 55, 4 to 50, 5 to 45, 6 to 40)

    /** 某个弦品的 MIDI 音高。 */
    fun pitch(string: Int, fret: Int): Int = OPEN_MIDI.getValue(string) + fret

    /**
     * 单音事件。
     *
     * @param onsetMs 起始毫秒。
     * @param durationMs 时值毫秒；同一根弦上的重叠检查会用到。
     */
    fun stroke(
        onsetMs: Double,
        string: Int,
        fret: Int,
        measureIndex: Int = 0,
        durationMs: Double = 500.0,
        noteId: String = "n-$string-$fret-${onsetMs.toInt()}",
    ): RightHandStroke = RightHandStroke(
        onsetMs = onsetMs,
        measureIndex = measureIndex,
        notes = listOf(
            RightHandNote(
                noteId = noteId,
                linearIndex = onsetMs.toInt(),
                stringNumber = string,
                fret = fret,
                pitchMidi = pitch(string, fret),
                onsetMs = onsetMs,
                endMs = onsetMs + durationMs,
            ),
        ),
    )

    /** 和弦事件：`strings` 与 `frets` 一一对应，按弦号降序（低音在前）。 */
    fun chord(
        onsetMs: Double,
        vararg stringFrets: Pair<Int, Int>,
        measureIndex: Int = 0,
        durationMs: Double = 500.0,
    ): RightHandStroke {
        val notes = stringFrets.sortedByDescending { it.first }.map { (string, fret) ->
            RightHandNote(
                noteId = "n-$string-$fret-${onsetMs.toInt()}",
                linearIndex = onsetMs.toInt(),
                stringNumber = string,
                fret = fret,
                pitchMidi = pitch(string, fret),
                onsetMs = onsetMs,
                endMs = onsetMs + durationMs,
            )
        }
        return RightHandStroke(onsetMs = onsetMs, measureIndex = measureIndex, notes = notes)
    }

    /** 一串等间隔的单音（弦、品）对，用来造音阶/琶音。 */
    fun sequence(
        vararg stringFrets: Pair<Int, Int>,
        stepMs: Double = 500.0,
        startMs: Double = 0.0,
        durationMs: Double = 400.0,
    ): List<RightHandStroke> = stringFrets.mapIndexed { index, (string, fret) ->
        stroke(
            onsetMs = startMs + index * stepMs,
            string = string,
            fret = fret,
            durationMs = durationMs,
        )
    }

    /** 把事件列表包成输入。 */
    fun input(
        strokes: List<RightHandStroke>,
        tempoBpm: Double = 120.0,
    ): RightHandInput = RightHandInput(strokes, tempoBpm)

    /** 默认分配器。 */
    fun assigner(
        weights: RightHandWeights = RightHandWeights.default(),
        tremolo: TremoloSettings = TremoloSettings(),
        pinned: Map<String, RightHandFinger> = emptyMap(),
    ): RightHandAssigner = RightHandAssigner(
        RightHandOptions(weights = weights, tremolo = tremolo, pinnedFingers = pinned),
    )

    /** 把分配结果投影成按事件排列的手指字符串（如 `["i", "m", "i", "m"]`）。 */
    fun fingerSequence(solution: RightHandSolution): List<String> =
        solution.assignments.mapNotNull { it.wire }
}

/** 断言用：同一根弦上连续两个音是否换了手指（用于交替/连击统计）。 */
internal fun sameStringPairs(strokes: List<RightHandStroke>): List<Triple<Int, Int, Int>> {
    val pairs = ArrayList<Triple<Int, Int, Int>>()
    for (index in 1 until strokes.size) {
        val previous = strokes[index - 1]
        for (note in strokes[index].notes) {
            if (previous.notes.any { it.stringNumber == note.stringNumber }) {
                pairs += Triple(index - 1, index, note.stringNumber)
            }
        }
    }
    return pairs
}
