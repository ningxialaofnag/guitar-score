package com.guitarscore.core.model

/**
 * 古典吉他自然泛音的触弦节点与发声音程（路线 H-16）。
 *
 * 节点指**轻触**的品位：12/7/5/4 品分别对应弦长的 1/2、1/3、1/4、1/5，
 * 实际发声比同一根弦不按时的空弦音高高 12/19/24/28 个半音。
 * 人工泛音沿用同一张节点表：左手按住 [fret]，右手在它上方 [node] 品处轻触
 * （例如 `left_fret=5, node=12` 表示 5 品按弦、其上方 12 品轻触，发八度泛音）。
 *
 * 这张表是纯物理事实，不包含「是否推荐」的代价；指法引擎与 MusicXML 导入
 * 共用它，避免两边各写一套节点→音程换算。节点 4 比详细方案 §3.7 的 5/7/12
 * 多一项，依据是路线 v1.0 H-16 明确写出的「12/7/5/4 品附近」。
 */
object HarmonicNodes {

    /** 支持的触弦节点 → 相对空弦/按弦音高的半音数。迭代顺序固定为 12/7/5/4。 */
    val intervalsByNode: Map<Int, Int> = linkedMapOf(
        12 to 12,
        7 to 19,
        5 to 24,
        4 to 28,
    )

    /** 支持的节点，按固定顺序；`null` 表示调用方未指定节点，可枚举全部。 */
    val supportedNodes: List<Int> = intervalsByNode.keys.toList()

    /** 节点相对空弦/按弦音高的半音数；不是泛音节点返回 null。 */
    fun intervalOf(node: Int): Int? = intervalsByNode[node]

    /** 半音数对应的泛音节点；不是泛音音程返回 null（例如 8 品不是自然泛音节点）。 */
    fun nodeForInterval(semitones: Int): Int? =
        intervalsByNode.entries.firstOrNull { it.value == semitones }?.key

    /** 空弦音高在 [node] 节点发出的泛音音高；节点非法返回 null。 */
    fun naturalSoundingMidi(openMidi: Int, node: Int): Int? {
        val interval = intervalOf(node) ?: return null
        return (openMidi + interval).takeIf { it in 0..127 }
    }

    /**
     * 人工泛音的发声音高：空弦 [openMidi] 上按住 [leftFret]，右手在 [node] 品
     * 轻触，实际发声为「按弦音 + 该节点的泛音音程」。
     */
    fun artificialSoundingMidi(openMidi: Int, leftFret: Int, node: Int): Int? {
        if (leftFret !in 0..MAX_FRET) return null
        val interval = intervalOf(node) ?: return null
        return (openMidi + leftFret + interval).takeIf { it in 0..127 }
    }

    /** 由书写/发声音高反推人工泛音的触弦节点；推不出返回 null。 */
    fun inferArtificialNode(soundingMidi: Int, openMidi: Int, leftFret: Int): Int? {
        if (leftFret !in 0..MAX_FRET) return null
        return nodeForInterval(soundingMidi - openMidi - leftFret)
    }

    /** 与指板表一致的品位上限（0 = 空弦，19 = 最高品）。 */
    private const val MAX_FRET: Int = 19
}
