package com.guitarscore.core.righthand

/**
 * 右手分配器的输入：**已经解好左手**的一串「同时发声组」（T-0204）。
 *
 * ## 为什么输入不是 `LinearTimeline`
 *
 * 右手分配依赖的是「哪根弦、什么音、什么时候响、需不需要右手拨」，不依赖谱面结构。
 * 把输入压成这层最小事实有三个好处：
 *
 * 1. **可测**：不用为了测一条音阶去造 `Score`/`Event`（40 个必填字段）。
 * 2. **可复用**：契约层入口 [RightHandPass.apply] 负责从 `LinearTimeline` +
 *    `FingeringResult` 翻译到这一层；将来 OMR 识别出的「弦品序列」也能直接进这一层。
 * 3. **强制单一事实来源**：弦号/品**只能**来自左手结果。右手算法不许自己重新给
 *    音高找弦——那是左手的事，重算就会出现「左右手各选一根弦」的经典 bug。
 *
 * @property strokes 按 `onsetMs` 非降序、同一 onset 一个事件。
 * @property tempoBpm 速度。轮指识别要用「每拍几个音」的绝对速度判断
 *   （见 [TremoloDetector]），所以这里必须给速度而不是只看相对间隔。
 *   契约缺口与左手侧相同：`LinearTimeline` 不带速度表，由调用方给。
 */
data class RightHandInput(
    val strokes: List<RightHandStroke>,
    val tempoBpm: Double = DEFAULT_TEMPO_BPM,
) {

    init {
        require(tempoBpm.isFinite() && tempoBpm > 0.0) { "速度必须是正有限数：$tempoBpm" }
        for (index in strokes.indices) {
            require(strokes[index].notes.isNotEmpty()) {
                "第 $index 个事件没有需要右手拨的音；无需拨弦的事件不应该进输入"
            }
            if (index > 0) {
                require(strokes[index].onsetMs >= strokes[index - 1].onsetMs) {
                    "事件必须按 onsetMs 非降序：第 $index 个 ${strokes[index].onsetMs} " +
                        "早于前一个 ${strokes[index - 1].onsetMs}"
                }
            }
        }
    }

    /** 每拍的毫秒数。轮指/交替的「快慢」判断全部换算到拍，避免速度不同结论不同。 */
    val beatMs: Double get() = 60_000.0 / tempoBpm

    companion object {
        /** 契约缺省速度（四分音符 500 ms），与 `FingeringSolverSettings.defaultTempoBpm` 一致。 */
        const val DEFAULT_TEMPO_BPM: Double = 120.0
    }
}

/**
 * 一个「同时发声组」里需要右手拨的一个音。
 *
 * @property noteId 契约 `note_id`。
 * @property linearIndex 契约 `linear_index`。
 * @property stringNumber 弦号 1..6（1 = 最细）。**来自左手结果**，不是这里推的。
 * @property fret 品位 0..19；0 为空弦。
 * @property pitchMidi 发声音高（MIDI）。等于该弦该品的音高，只用于声部判断
 *   （「这个音是不是旋律音」），不参与弦品计算。
 * @property onsetMs 起始毫秒。
 * @property endMs 结束毫秒（含延音）。只用来说明「这个弦还响着」，不参与分配。
 */
data class RightHandNote(
    val noteId: String,
    val linearIndex: Int,
    val stringNumber: Int,
    val fret: Int,
    val pitchMidi: Int,
    val onsetMs: Double,
    val endMs: Double,
) {

    init {
        require(noteId.isNotBlank()) { "note_id 不能为空" }
        require(linearIndex >= 0) { "linear_index 不能为负：$linearIndex" }
        require(stringNumber in 1..6) { "弦号必须在 1..6：$stringNumber" }
        require(fret in 0..19) { "品位必须在 0..19：$fret" }
        require(pitchMidi in 0..127) { "MIDI 音高必须在 0..127：$pitchMidi" }
        require(onsetMs.isFinite()) { "onsetMs 必须是有限数：$onsetMs" }
        require(endMs.isFinite() && endMs >= onsetMs) {
            "endMs 必须 >= onsetMs：$onsetMs..$endMs"
        }
    }

    /** 是否空弦。空弦音右手要拨，但左手不按——左右手一致性检查会用到。 */
    val isOpenString: Boolean get() = fret == 0
}

/**
 * 一个事件（同一 onset 上同时发声的音），只需要右手拨的那部分。
 *
 * 不变量：**同一事件内弦号互不相同**（同一根弦不能同时发两个音，H13 的同弦冲突）。
 * 构造函数会强制它，因为这是物理约束，不该让算法去猜。
 *
 * @property onsetMs 事件起始毫秒。
 * @property measureIndex 谱面小节下标，用于解释「第几小节为什么这么分」。
 * @property notes 需要拨的音，**按弦号升序**（6 → 1，低音在前）。顺序固定是为了
 *   让枚举/去重/平局判定可复现。
 */
data class RightHandStroke(
    val onsetMs: Double,
    val measureIndex: Int,
    val notes: List<RightHandNote>,
) {

    init {
        require(notes.isNotEmpty()) { "事件至少要有一个需要拨的音" }
        val strings = notes.map { it.stringNumber }
        require(strings.size == strings.toSet().size) {
            "同一事件（onset=${onsetMs}ms）里弦号重复：$strings；" +
                "同一根弦不可能同时发两个音"
        }
        for (index in 1 until notes.size) {
            require(notes[index].stringNumber < notes[index - 1].stringNumber) {
                "事件内的音必须按弦号降序（低音在前）：$strings"
            }
        }
    }

    /** 事件里最高的音（音高最大）。单音事件就是它自己。 */
    val highestPitch: Int get() = notes.maxOf { it.pitchMidi }

    /** 是否和弦（两个音以上同时拨）。 */
    val isChord: Boolean get() = notes.size > 1

    /** 按弦号查音；没有返回 null。 */
    fun noteOnString(stringNumber: Int): RightHandNote? =
        notes.firstOrNull { it.stringNumber == stringNumber }
}
