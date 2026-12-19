package com.guitarscore.core.righthand

/**
 * 右手分配的一致性检查（T-0204）。
 *
 * 算法自己产出的结果必须能通过这几条；更重要的是，**它们能抓住左右手之间的冲突**，
 * 而不是只在算法内部自洽：
 *
 * 1. **契约 H12**：同一和弦内 i/m/a 不得重复。算法枚举时已保证，这里是独立复核
 *    （不信任自己的输出，与 `tools/score-lint` 的 Verifier 同一个态度）。
 * 2. **F-03 的右手侧**：需要拨的音必须分到手指；不拨的音必须是 null。后者由
 *    [RightHandPass] 检查，因为它才知道「哪些音是连音目标」。
 * 3. **左右手物理冲突**（`OPEN_STRING_CONFLICT`）：一个空弦音能响，前提是左手
 *    **没有**在按这根弦。若同一根弦上还有一个按弦音正处于发声期，两者重叠，
 *    那么空弦音不可能发出来——左手不可能同时按住这根弦又让它空着响。
 *    这是任务里点名的「左手在按某弦，右手不可能同时弹空弦发声」的机器化版本。
 *
 * 第 3 条只查「空弦 vs 按弦」这一种，不查「两个不同的按弦音重叠」：后者在记谱上
 * 完全合法（同一个声部的长音与另一个声部共用一根弦，演奏者会自行取舍/换把），
 * 报出来只会是噪声。空弦冲突不一样，它是**物理不可能**，不是取舍问题。
 */
class RightHandConsistency {

    /**
     * 检查一次分配。
     *
     * @param input 算法输入。
     * @param solution 算法输出。
     * @return 违规列表；空表示干净。
     */
    fun check(input: RightHandInput, solution: RightHandSolution): List<RightHandViolation> {
        val violations = ArrayList<RightHandViolation>()

        // 1) H12：同一事件内 i/m/a 不得重复（p 允许重复，见契约）。
        for (stroke in solution.strokes) {
            val free = stroke.fingers.values.filter { !it.isThumb }
            val duplicate = free.groupBy { it }.filterValues { it.size > 1 }.keys
            if (duplicate.isNotEmpty()) {
                violations += RightHandViolation(
                    code = RightHandViolation.DUPLICATE_FREE_FINGER,
                    message = "第 ${stroke.measureIndex + 1} 小节的事件里右手自由指重复：$duplicate" +
                        "（契约 H12 要求同一和弦内 i/m/a 各至多一次）",
                    strokeIndex = stroke.strokeIndex,
                )
            }
        }

        // 2) 每个进来的音都必须真的分到手指。
        val assigned = solution.fingerByNoteId
        for (stroke in input.strokes) {
            for (note in stroke.notes) {
                if (note.noteId !in assigned) {
                    violations += RightHandViolation(
                        code = RightHandViolation.MISSING_RIGHT_FINGER,
                        message = "${note.noteId} 需要右手拨但没分到手指（契约 F-03 要求非连音目标不为 null）",
                        noteId = note.noteId,
                    )
                }
            }
        }

        // 3) 空弦与按弦在时间上重叠 = 物理不可能。
        // 先按弦号分桶再查：只有同弦的按弦音才可能冲突。原先每个空弦音都扫全曲
        // 所有音，硬书 4804 音 × 3 候选的多轮后置检查因此做了大量无用的跨弦比较。
        // 桶内仍保持输入顺序，违规的次序与逐条全表扫描完全一致。
        val allNotes = input.strokes.flatMap { it.notes }
        // R127：同弦扫描里原来逐对做 noteId 字符串比较；硬书的 noteId 共享较长前缀，
        // 这段比较在 JFR 里占了整次求解的 4% 采样。先把每个不同的 noteId 编号一次，
        // 内层只比整数。编号仍按 noteId（不是 linearIndex），所以反复出现同一 noteId
        // 时「跳过自身」的语义和违规顺序都不变。
        val noteCodeById = HashMap<String, Int>(allNotes.size)
        val noteCodes = IntArray(allNotes.size)
        for (index in allNotes.indices) {
            val id = allNotes[index].noteId
            val code = noteCodeById[id]
            if (code != null) {
                noteCodes[index] = code
            } else {
                val next = noteCodeById.size
                noteCodeById[id] = next
                noteCodes[index] = next
            }
        }
        // 桶里存 allNotes 的下标，既保持原来「按输入顺序」的违规顺序，也能在扫描中
        // 用同一份 noteCodes 做 O(1) 的整数等价判断。
        val stoppedByString = Array<MutableList<Int>?>(7) { null }
        for (index in allNotes.indices) {
            val note = allNotes[index]
            if (note.isOpenString) continue
            val bucket = stoppedByString[note.stringNumber]
                ?: ArrayList<Int>().also { stoppedByString[note.stringNumber] = it }
            bucket += index
        }
        for (openIndex in allNotes.indices) {
            val open = allNotes[openIndex]
            if (!open.isOpenString) continue
            val candidates = stoppedByString[open.stringNumber] ?: continue
            val openCode = noteCodes[openIndex]
            for (candidateIndex in candidates.indices) {
                val otherIndex = candidates[candidateIndex]
                if (noteCodes[otherIndex] == openCode) continue
                val other = allNotes[otherIndex]
                if (!overlaps(open, other)) continue
                violations += RightHandViolation(
                    code = RightHandViolation.OPEN_STRING_CONFLICT,
                    message = "${open.noteId} 要发 ${open.stringNumber} 弦空弦音，" +
                        "但 ${other.noteId} 正在同一根弦上按 ${other.fret} 品（时间重叠）；" +
                        "左手不可能同时按住这根弦又让它空着响",
                    noteId = open.noteId,
                )
            }
        }
        return violations
    }

    /** 两个音的发声期是否重叠（半开区间，首尾相接不算重叠）。 */
    private fun overlaps(a: RightHandNote, b: RightHandNote): Boolean =
        a.onsetMs < b.endMs && b.onsetMs < a.endMs
}
