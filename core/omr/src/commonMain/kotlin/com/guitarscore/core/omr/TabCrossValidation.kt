package com.guitarscore.core.omr

/** TAB 与五线谱交叉校验发现的不一致类型（T-0507B：不一致即报冲突）。 */
enum class TabConflictKind {
    /** 五线谱系统后面没有配对的 TAB 系统（页面上存在 TAB 时，每个记谱系统都应有一份 TAB）。 */
    NOTATION_SYSTEM_WITHOUT_TAB,

    /** TAB 系统前面没有可配对的五线谱系统。 */
    TAB_SYSTEM_UNPAIRED,

    /** 版面里有这个 TAB 系统，但 [TabPageReading] 里没有对应识别结果。 */
    TAB_SYSTEM_MISSING,

    /** 五线谱系统按顺序在模型页版面里找不到对应记谱系统（原图/模型页切版不一致）。 */
    NOTATION_SYSTEM_NOT_FOUND,

    /** TAB 上某个事件的品位数字没认出来（fret/midi 为 null），无法参与音高比对。 */
    TAB_FRET_UNRECOGNIZED,

    /** 五线谱上出现的音高在 TAB 里找不到（按出现次数配对后剩余）。 */
    MISSING_IN_TAB,

    /** TAB 上出现的音高在五线谱里找不到（按出现次数配对后剩余）。 */
    EXTRA_IN_TAB,

    /** 五线谱与 TAB 的音高整相差一个八度：常见于「记谱音高当作实音」或「TAB 比五线谱高/低八度」的页面。 */
    OCTAVE_MISMATCH,
}

/**
 * 一条交叉校验冲突。[notationMidi]/[tabMidi] 是发声音高（五线谱按吉他高音谱号低八度记谱换算，
 * 与 TAB 的「空弦 + 品位」同一口径）；TAB 侧带弦号与品位便于定位。
 */
data class TabConflict(
    val kind: TabConflictKind,
    val tabSystemIndex: Int?,
    val notationSystemIndex: Int?,
    val notationMidi: Int? = null,
    val tabMidi: Int? = null,
    val tabString: Int? = null,
    val tabFret: Int? = null,
    val message: String,
)

/**
 * 一个配对对的校验结果：[tabSystemIndex] 是原图版面里的 TAB 系统号，
 * [notationSystemIndex] 是对应的原图五线谱系统号。
 */
data class TabCrossCheck(
    val tabSystemIndex: Int,
    val notationSystemIndex: Int,
    val notationNoteCount: Int,
    val tabNoteCount: Int,
    val matchedCount: Int,
    /** 五线谱侧缺音高（音符未定位/谱号调号不足）的数量，不计入冲突。 */
    val notationUnpitchedCount: Int = 0,
    /** TAB 侧品位未认出的事件数。 */
    val tabUnfrettedCount: Int = 0,
    val conflicts: List<TabConflict> = emptyList(),
)

/**
 * 整页交叉校验结果。页面没有任何 TAB 系统时 [applicable] 为 false、[conflicts] 为空
 * （此时 [isConsistent] 为 true，仅表示「没有可校验的 TAB」）。
 */
data class TabCrossValidation(
    val applicable: Boolean,
    val checks: List<TabCrossCheck>,
    val conflicts: List<TabConflict>,
    val warnings: List<String>,
) {
    val isConsistent: Boolean get() = conflicts.isEmpty()
}

/**
 * TAB ↔ 五线谱音高一致性校验（T-0507B）。
 *
 * 配对规则：按原图版面系统顺序扫描，一个 TAB 系统配对它前面最近的、尚未配对的五线谱系统
 * （常见版式「五线谱在上、TAB 在下」）；页面上有 TAB 时，每个五线谱系统都应有一个紧随其后的 TAB，
 * 否则记 [TabConflictKind.NOTATION_SYSTEM_WITHOUT_TAB]。
 *
 * 音高口径：两边都用发声音高（MIDI）。五线谱侧取 [OmrNotatedNote.soundingMidi]（已含吉他低八度），
 * TAB 侧取 [TabFretEvent.midi]（[TabTuning] 换算）。和弦按多重集比较，顺序无关；整相差八度的
 * 不匹配单独归为 [TabConflictKind.OCTAVE_MISMATCH] 便于定位记谱口径问题。
 *
 * 原图/模型页坐标映射按「五线谱系统先后顺序」一一对应（第 k 个原图五线谱系统 ↔ 模型页第 k 个
 * 五线谱系统）；若某页模型页漏检/多检了系统，会报 [TabConflictKind.NOTATION_SYSTEM_NOT_FOUND]
 * 或把音高对错——这是当前管线的已知前提，等真实页语料标定后再收紧。
 */
class TabNotationCrossValidator {

    /**
     * 用整页识别结果 [reading]（含 [OmrPageReading.sourceLayout] 与五线谱音符）和 TAB 结果 [tab]
     * （必须用同一张原图 + [OmrPageReading.sourceLayout] 识别）做校验。
     *
     * [requireEveryNotationSystem] 为 true（默认）：页面存在 TAB 时，每个五线谱系统都必须有 TAB 配对。
     */
    fun validate(
        reading: OmrPageReading,
        tab: TabPageReading,
        requireEveryNotationSystem: Boolean = true,
    ): TabCrossValidation {
        val source = reading.sourceLayout
        require(tab.pageWidth == source.pageWidth && tab.pageHeight == source.pageHeight) {
            "TAB 结果尺寸 ${tab.pageWidth}x${tab.pageHeight} 与版面 ${source.pageWidth}x${source.pageHeight} 不一致"
        }
        val sourceSystems = source.systems
        val hasTab = sourceSystems.any { it.kind == StaffKind.TAB }
        if (!hasTab) {
            return TabCrossValidation(
                applicable = false,
                checks = emptyList(),
                conflicts = emptyList(),
                warnings = listOf(WARN_NO_TAB_SYSTEMS),
            )
        }
        val warnings = ArrayList<String>()
        for (system in tab.systems) {
            for (warning in system.warnings) warnings += "tab_system_#${system.systemIndex}:$warning"
        }
        val modelNotation = reading.layout.notationSystems()
        val notationOrder = HashMap<Int, Int>()
        source.systems.filter { it.kind == StaffKind.NOTATION }.forEachIndexed { ordinal, system ->
            notationOrder[system.index] = ordinal
        }

        val checks = ArrayList<TabCrossCheck>()
        val conflicts = ArrayList<TabConflict>()
        var pendingNotation: StaffSystem? = null

        fun reportNotationWithoutTab(system: StaffSystem) {
            conflicts += TabConflict(
                kind = TabConflictKind.NOTATION_SYSTEM_WITHOUT_TAB,
                tabSystemIndex = null,
                notationSystemIndex = system.index,
                message = "五线谱系统 #${system.index} 之后没有配对的 TAB 系统",
            )
        }

        for (system in sourceSystems) {
            when (system.kind) {
                StaffKind.NOTATION -> {
                    val previous = pendingNotation
                    if (previous != null && requireEveryNotationSystem) reportNotationWithoutTab(previous)
                    pendingNotation = system
                }
                StaffKind.TAB -> {
                    val notationSystem = pendingNotation
                    if (notationSystem == null) {
                        conflicts += TabConflict(
                            kind = TabConflictKind.TAB_SYSTEM_UNPAIRED,
                            tabSystemIndex = system.index,
                            notationSystemIndex = null,
                            message = "TAB 系统 #${system.index} 前面没有可配对的五线谱系统",
                        )
                        continue
                    }
                    pendingNotation = null
                    val tabSystem = tab.systems.firstOrNull { it.systemIndex == system.index }
                    if (tabSystem == null) {
                        conflicts += TabConflict(
                            kind = TabConflictKind.TAB_SYSTEM_MISSING,
                            tabSystemIndex = system.index,
                            notationSystemIndex = notationSystem.index,
                            message = "TAB 系统 #${system.index} 在 TAB 识别结果里缺失",
                        )
                        continue
                    }
                    val ordinal = notationOrder[notationSystem.index]
                    val modelSystem = ordinal?.let { modelNotation.getOrNull(it) }
                    if (modelSystem == null) {
                        conflicts += TabConflict(
                            kind = TabConflictKind.NOTATION_SYSTEM_NOT_FOUND,
                            tabSystemIndex = system.index,
                            notationSystemIndex = notationSystem.index,
                            message = "五线谱系统 #${notationSystem.index} 在模型页版面里找不到对应的记谱系统（疑似切版不一致）",
                        )
                        continue
                    }
                    val notes = reading.notes.filter { it.systemIndex == modelSystem.index }
                    val check = crossCheck(
                        tabSystemIndex = system.index,
                        notationSystemIndex = notationSystem.index,
                        notationNotes = notes,
                        tabSystem = tabSystem,
                    )
                    checks += check
                    conflicts += check.conflicts
                }
                StaffKind.UNKNOWN -> Unit
            }
        }
        val lastPending = pendingNotation
        if (lastPending != null && requireEveryNotationSystem) reportNotationWithoutTab(lastPending)

        return TabCrossValidation(
            applicable = true,
            checks = checks,
            conflicts = conflicts,
            warnings = warnings,
        )
    }

    /**
     * 校验单个配对：给定五线谱系统号、该系统的音符与对应 TAB 系统读数。
     * 调用方自己维护配对时可直接用这个入口。
     */
    fun crossCheck(
        tabSystemIndex: Int,
        notationSystemIndex: Int,
        notationNotes: List<OmrNotatedNote>,
        tabSystem: TabSystemReading,
    ): TabCrossCheck {
        val conflicts = ArrayList<TabConflict>()
        val notationMidis = ArrayList<Int>()
        for (note in notationNotes) {
            val midi = note.soundingMidi
            if (midi == null) continue
            notationMidis += midi
        }
        notationMidis.sort()
        val notationUnpitched = notationNotes.count { it.soundingMidi == null }

        val tabEvents = tabSystem.events
        var tabUnfretted = 0
        for (event in tabEvents) {
            if (event.midi == null) {
                tabUnfretted++
                conflicts += TabConflict(
                    kind = TabConflictKind.TAB_FRET_UNRECOGNIZED,
                    tabSystemIndex = tabSystemIndex,
                    notationSystemIndex = notationSystemIndex,
                    tabString = event.string,
                    tabFret = event.fret,
                    message = "TAB 系统 #$tabSystemIndex 在 x=${formatX(event.x)} 处（第 ${event.string} 弦）" +
                        "品位数字未认出（digits=${event.digits.joinToString("")}），无法参与音高比对",
                )
            }
        }

        val remainingNotation = notationMidis.toMutableList()
        val remainingTab = tabEvents.filter { it.midi != null }.toMutableList()

        // 先按完全相同的发声音高做多重集配对。
        var matched = 0
        val iterator = remainingNotation.iterator()
        while (iterator.hasNext()) {
            val midi = iterator.next()
            val index = remainingTab.indexOfFirst { it.midi == midi }
            if (index >= 0) {
                matched++
                remainingTab.removeAt(index)
                iterator.remove()
            }
        }

        // 再找整相差一个八度的不匹配（记谱音高口径问题的典型症状）。
        val octaveIterator = remainingNotation.iterator()
        while (octaveIterator.hasNext()) {
            val notationMidi = octaveIterator.next()
            val index = remainingTab.indexOfFirst { kotlin.math.abs(it.midi!! - notationMidi) == 12 }
            if (index >= 0) {
                val event = remainingTab.removeAt(index)
                octaveIterator.remove()
                conflicts += TabConflict(
                    kind = TabConflictKind.OCTAVE_MISMATCH,
                    tabSystemIndex = tabSystemIndex,
                    notationSystemIndex = notationSystemIndex,
                    notationMidi = notationMidi,
                    tabMidi = event.midi,
                    tabString = event.string,
                    tabFret = event.fret,
                    message = "TAB 系统 #$tabSystemIndex 与五线谱系统 #$notationSystemIndex：" +
                        "五线谱发声音高 $notationMidi，TAB 为 ${event.midi}（第 ${event.string} 弦 ${event.fret} 品），整相差一个八度",
                )
            }
        }

        for (notationMidi in remainingNotation) {
            conflicts += TabConflict(
                kind = TabConflictKind.MISSING_IN_TAB,
                tabSystemIndex = tabSystemIndex,
                notationSystemIndex = notationSystemIndex,
                notationMidi = notationMidi,
                message = "TAB 系统 #$tabSystemIndex 与五线谱系统 #$notationSystemIndex 不一致：" +
                    "五线谱有发声音高 $notationMidi，TAB 没有对应音",
            )
        }
        for (event in remainingTab) {
            conflicts += TabConflict(
                kind = TabConflictKind.EXTRA_IN_TAB,
                tabSystemIndex = tabSystemIndex,
                notationSystemIndex = notationSystemIndex,
                tabMidi = event.midi,
                tabString = event.string,
                tabFret = event.fret,
                message = "TAB 系统 #$tabSystemIndex 与五线谱系统 #$notationSystemIndex 不一致：" +
                    "TAB 有发声音高 ${event.midi}（第 ${event.string} 弦 ${event.fret} 品），五线谱没有对应音",
            )
        }

        return TabCrossCheck(
            tabSystemIndex = tabSystemIndex,
            notationSystemIndex = notationSystemIndex,
            notationNoteCount = notationNotes.size,
            tabNoteCount = tabEvents.size,
            matchedCount = matched,
            notationUnpitchedCount = notationUnpitched,
            tabUnfrettedCount = tabUnfretted,
            conflicts = conflicts,
        )
    }

    private fun formatX(x: Double): String {
        val tenths = (x * 10.0 + 0.5).toLong()
        return "${tenths / 10}.${tenths % 10}"
    }

    companion object {
        const val WARN_NO_TAB_SYSTEMS = "no_tab_systems"
    }
}
