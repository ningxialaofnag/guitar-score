/*
 * Kotlin port of homr 1.0.0 model.py symbol classes (the subset used by the
 * page pipeline: Note, BarLine and the staff symbol list).
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.abs

enum class HomrStemDirection { UP, DOWN }

/** homr SymbolOnStaff: a symbol attached to a staff, positioned by its center. */
sealed interface HomrStaffSymbol {
    var center: HomrPoint
    fun copySymbol(): HomrStaffSymbol

    fun transformed(transform: (Double, Double) -> Pair<Double, Double>): HomrStaffSymbol {
        val copy = copySymbol()
        copy.center = transform(center.x, center.y).let { HomrPoint(it.first, it.second) }
        return copy
    }
}

/** homr Note: a detected notehead with position and optional stem. */
class HomrNote(
    val box: HomrEllipseBox,
    val position: Int,
    val stem: HomrRotatedBox?,
    val stemDirection: HomrStemDirection?,
    override var center: HomrPoint = HomrPoint(box.cx, box.cy),
    /**
     * 连续位置（第 42 批）：与 [position] 同单位（半线距 = 0.5 线距），保留取整前的小数。
     * 缺省等于 [position]，即手工构造的符头不做边界判断。
     */
    val continuousPosition: Double = position.toDouble(),
) : HomrStaffSymbol {
    /**
     * 符头中心是否落在两个位置的取整边界附近。|连续位置 − 取整位置| 最大 0.5，
     * 越接近 0.5 越可能被噪声推到相邻位置；只有这样的符头才允许按 ±1 位置匹配。
     */
    val positionAmbiguous: Boolean
        get() = abs(continuousPosition - position) >= POSITION_AMBIGUITY_MARGIN

    override fun copySymbol(): HomrStaffSymbol =
        HomrNote(box, position, stem, stemDirection, center, continuousPosition)

    companion object {
        /** 离取整边界还剩的距离（半线距）；0.5 即正好在边界上。 */
        const val POSITION_AMBIGUITY_MARGIN: Double = 0.35
    }
}

/** homr BarLine: the box and the center placed on the staff middle line. */
class HomrBarLine(
    val box: HomrRotatedBox,
    override var center: HomrPoint = HomrPoint(box.cx, box.cy),
) : HomrStaffSymbol {
    override fun copySymbol(): HomrStaffSymbol = HomrBarLine(box, center)
}

/** homr NoteheadWithStem (note_detection.py). */
class HomrNoteheadWithStem(
    val notehead: HomrEllipseBox,
    val stem: HomrRotatedBox?,
    val stemDirection: HomrStemDirection?,
)

/** homr MultiStaff: a system of one or more related staffs. */
class HomrMultiStaff(
    staffsIn: List<HomrStaff>,
    val connections: List<HomrRotatedBox>,
    val certain: Boolean = false,
) {
    val staffs: List<HomrStaff> = staffsIn.sortedBy { it.minY }

    fun merge(other: HomrMultiStaff): HomrMultiStaff {
        val uniqueStaffs = ArrayList<HomrStaff>()
        for (s in staffs + other.staffs) if (uniqueStaffs.none { it === s }) uniqueStaffs.add(s)
        val uniqueConnections = ArrayList<HomrRotatedBox>()
        for (c in connections + other.connections) if (uniqueConnections.none { it == c }) uniqueConnections.add(c)
        return HomrMultiStaff(uniqueStaffs, uniqueConnections)
    }

    fun breakApart(): List<HomrMultiStaff> = staffs.map { HomrMultiStaff(listOf(it), emptyList()) }
}
