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
) : HomrStaffSymbol {
    override fun copySymbol(): HomrStaffSymbol =
        HomrNote(box, position, stem, stemDirection, center)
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
