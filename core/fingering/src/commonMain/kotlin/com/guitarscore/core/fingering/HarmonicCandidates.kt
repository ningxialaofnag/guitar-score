package com.guitarscore.core.fingering

import com.guitarscore.contract.HarmonicKind
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.core.model.HarmonicNodes
import com.guitarscore.core.theory.FretboardTable

/**
 * 路线 H-16：泛音必须落在泛音点上，自然泛音与人工泛音分开处理。
 *
 * 普通音仍然走 [FretCandidateEnumerator.enumerate]；这里只在
 * `FingeringNote.harmonic != null` 时接管候选生成：
 *
 * - **自然泛音**：品位是触弦节点（12/7/5/4），左手不按实；实际发声音高 =
 *   该弦空弦音 + 节点音程。候选只由「空弦音 + 节点音程 == 目标音高」的位置组成，
 *   不会退回到同音高的普通按法（例如 E4 不再把 1 弦空弦当泛音候选）。
 * - **人工泛音**：品位是左手按弦品，右手在它上方 `right_node` 品轻触；实际发声音高 =
 *   空弦音 + `left_fret` + 节点音程。与自然泛音用同一张节点表，但字段语义分开。
 * - 节点缺失时：自然泛音枚举全部 12/7/5/4；人工泛音无法确定左手品或触弦节点，
 *   直接没有候选（上层按物理无解报告，不猜一个普通按法顶上）。
 * - 节点非法（如 8 品）或目标音高在该节点上发不出来：没有候选，同样按无解报告。
 *
 * MusicXML 导入会把 `<fret>` 与 `<string>` 尽量归一成这些字段；本对象也兜底：
 * 自然泛音的节点可从源事件 `fret` 取，人工泛音的 `left_fret` 可从源事件 `fret` 取，
 * `right_node` 可由目标音高与源弦/品反推。
 */
internal object HarmonicCandidates {

    /**
     * 把契约/源事件里的泛音信息补齐成引擎可判定的形态。
     *
     * 保持调用方显式给出的值不变（包括非法节点）；只在缺省时回退到源事件。
     * 非泛音事件返回 null，所有既有路径逐位不变。
     */
    fun normalize(
        harmonic: HarmonicTechnique?,
        sourceFret: Int?,
        sourceString: Int?,
        soundingMidi: Int,
        openMidiOf: (Int) -> Int,
    ): HarmonicTechnique? {
        if (harmonic == null) return null
        return when (harmonic.kind) {
            HarmonicKind.NATURAL -> harmonic.copy(
                node = harmonic.node ?: sourceFret?.takeIf { it in HarmonicNodes.intervalsByNode },
            )

            HarmonicKind.ARTIFICIAL -> {
                val left = harmonic.left_fret
                    ?: sourceFret?.takeIf { it in 1..FretboardTable.MAX_FRET }
                val right = harmonic.right_node
                    ?: if (left != null && sourceString != null && sourceString in 1..6) {
                        HarmonicNodes.inferArtificialNode(
                            soundingMidi = soundingMidi,
                            openMidi = openMidiOf(sourceString),
                            leftFret = left,
                        )
                    } else {
                        null
                    }
                harmonic.copy(left_fret = left, right_node = right)
            }
        }
    }

    /** 供搜索与界面共用的候选入口；包含 H-15（揉弦不得空弦）过滤。 */
    fun candidatesFor(
        enumerator: FretCandidateEnumerator,
        note: FingeringNote,
    ): List<FretCandidate> {
        val all = if (note.harmonic == null) {
            enumerator.enumerate(note.midi)
        } else {
            harmonicCandidates(enumerator, note)
        }
        // H-15：需要揉弦的音不得为空弦。泛音候选本身不会是空弦，这里仍统一执行，
        // 保证将来若出现「0 品节点」之类扩展时不会绕过。
        return if (note.vibrato) all.filterNot { it.isOpen } else all
    }

    private fun harmonicCandidates(
        enumerator: FretCandidateEnumerator,
        note: FingeringNote,
    ): List<FretCandidate> {
        val harmonic = note.harmonic ?: return emptyList()
        val strings = 1..6
        val result = ArrayList<FretCandidate>()
        when (harmonic.kind) {
            HarmonicKind.NATURAL -> {
                val nodes = harmonic.node?.let { listOf(it) } ?: HarmonicNodes.supportedNodes
                for (stringNumber in strings) {
                    val openMidi = openMidiOf(enumerator, stringNumber)
                    for (node in nodes) {
                        val sounding = HarmonicNodes.naturalSoundingMidi(openMidi, node) ?: continue
                        if (sounding != note.midi) continue
                        result += harmonicCandidate(
                            enumerator = enumerator,
                            stringNumber = stringNumber,
                            fret = node,
                            soundingMidi = sounding,
                            node = node,
                            kind = HarmonicKind.NATURAL,
                        )
                    }
                }
            }

            HarmonicKind.ARTIFICIAL -> {
                val left = harmonic.left_fret
                val node = harmonic.right_node
                if (left == null || node == null) return emptyList()
                if (left !in 1..FretboardTable.MAX_FRET) return emptyList()
                if (node !in HarmonicNodes.intervalsByNode) return emptyList()
                for (stringNumber in strings) {
                    val openMidi = openMidiOf(enumerator, stringNumber)
                    val sounding = HarmonicNodes.artificialSoundingMidi(openMidi, left, node) ?: continue
                    if (sounding != note.midi) continue
                    result += harmonicCandidate(
                        enumerator = enumerator,
                        stringNumber = stringNumber,
                        fret = left,
                        soundingMidi = sounding,
                        node = node,
                        kind = HarmonicKind.ARTIFICIAL,
                    )
                }
            }
        }
        // 与普通枚举保持同一顺序：弦号 1→6、同弦品位升序。
        return result.sortedWith(compareBy({ it.stringNumber }, { it.fret }))
    }

    private fun harmonicCandidate(
        enumerator: FretCandidateEnumerator,
        stringNumber: Int,
        fret: Int,
        soundingMidi: Int,
        node: Int,
        kind: HarmonicKind,
    ): FretCandidate {
        val base = FretCandidate.at(
            enumerator.table.position(stringNumber, fret),
            enumerator.barreCandidateMaxFret,
        )
        return base.copy(
            // 轻触节点不是「按住」，不能作为横按覆盖其它弦。
            isBarreCandidate = if (kind == HarmonicKind.NATURAL) false else base.isBarreCandidate,
            soundingMidi = soundingMidi,
            harmonicNode = node,
            harmonicKind = kind,
        )
    }

    private fun openMidiOf(enumerator: FretCandidateEnumerator, stringNumber: Int): Int =
        enumerator.table.position(stringNumber, 0).midi
}
