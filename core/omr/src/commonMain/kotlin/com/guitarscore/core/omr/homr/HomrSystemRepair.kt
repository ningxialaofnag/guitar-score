/*
 * Kotlin port of homr 1.0.0 system_repair.py: repairs the grouping of staffs
 * into systems before transcription.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

typealias HomrLayout = List<Boolean>

object HomrSystemRepair {
    private fun flatten(staffs: List<HomrMultiStaff>): List<HomrStaff> = staffs.flatMap { it.staffs }

    fun layout(row: HomrMultiStaff): HomrLayout = row.staffs.map { it.isGrandStaff }

    private fun isUniform(staffs: List<HomrMultiStaff>): Boolean = staffs.map { layout(it) }.toSet().size == 1

    private fun mostCommon(layouts: Map<HomrLayout, Int>): HomrLayout? {
        if (layouts.isEmpty()) return null
        val sorted = layouts.entries.sortedByDescending { it.value }
        if (sorted.size > 1 && sorted[0].value == sorted[1].value) return null
        return sorted[0].key
    }

    private fun verticalGap(upper: HomrStaff, lower: HomrStaff): Double? {
        val upperPoints = HashMap<Int, HomrStaffPoint>()
        for (p in upper.grid) upperPoints[roundPython(p.x).toInt()] = p
        val gaps = ArrayList<Double>()
        for (p in lower.grid) {
            val up = upperPoints[roundPython(p.x).toInt()] ?: continue
            gaps.add(p.y[0] - up.y.last())
        }
        return if (gaps.isEmpty()) null else homrMedian(gaps)
    }

    private fun possibleGrandStaffs(staffs: List<HomrMultiStaff>, strict: Boolean, guessLoneStaffs: Boolean = true): Set<Pair<HomrStaff, HomrStaff>> {
        val flat = flatten(staffs)
        val systemOf = HashMap<HomrStaff, Int>()
        for ((i, row) in staffs.withIndex()) for (s in row.staffs) systemOf[s] = i
        val lines = 5
        val grandStaffGaps = ArrayList<Double>()
        for (staff in flat) {
            if (!staff.isGrandStaff) continue
            for (p in staff.grid) {
                if (p.y.size != 2 * lines) continue
                grandStaffGaps.add((p.y[lines] - p.y[lines - 1]) * (lines - 1) / (p.y[lines - 1] - p.y[0]))
            }
        }
        val maxGap = if (grandStaffGaps.isNotEmpty()) 1.5 * homrMedian(grandStaffGaps) else Double.POSITIVE_INFINITY
        val measured = ArrayList<Double?>()
        for (i in 0 until flat.size - 1) measured.add(verticalGap(flat[i], flat[i + 1]))
        val gaps = measured.mapIndexed { i, gap -> gap ?: (flat[i + 1].minY - flat[i].maxY) }
        val result = HashSet<Pair<HomrStaff, HomrStaff>>()
        for (i in 0 until flat.size - 1) {
            val upper = flat[i]
            val lower = flat[i + 1]
            val gap = measured[i]
            val unitSize = min(upper.averageUnitSize, lower.averageUnitSize)
            if (upper.isGrandStaff || lower.isGrandStaff || gap == null || gap > maxGap * unitSize) continue
            val neighbors = ArrayList<Double>()
            for (j in intArrayOf(i - 1, i + 1)) {
                if (j < 0 || j >= gaps.size) continue
                if (flat[j].isGrandStaff || flat[j + 1].isGrandStaff) continue
                neighbors.add(gaps[j])
            }
            val connected = systemOf[upper] == systemOf[lower]
            val lone = listOf(upper, lower).all { staffs[systemOf[it]!!].staffs.size == 1 }
            val guess = !strict && (guessLoneStaffs || !lone)
            if (guess || connected || neighbors.all { gap < 0.8 * it }) {
                result.add(upper to lower)
            }
        }
        return result
    }

    private fun fitToLayout(staffs: List<HomrStaff>, layout: HomrLayout, grandStaffs: Set<Pair<HomrStaff, HomrStaff>>): List<HomrStaff>? {
        val result = ArrayList<HomrStaff>()
        var i = 0
        for (isGrand in layout) {
            if (i < staffs.size && staffs[i].isGrandStaff == isGrand) {
                result.add(staffs[i])
                i++
            } else if (isGrand && i + 1 < staffs.size && !staffs[i].isGrandStaff && !staffs[i + 1].isGrandStaff &&
                (staffs[i] to staffs[i + 1]) in grandStaffs
            ) {
                result.add(staffs[i].merge(staffs[i + 1]))
                i += 2
            } else {
                return null
            }
        }
        return if (i == staffs.size) result else null
    }

    private fun fitNeighbors(
        staffs: List<HomrMultiStaff>, start: Int, layout: HomrLayout,
        grandStaffs: Set<Pair<HomrStaff, HomrStaff>>,
    ): Pair<List<HomrStaff>, Int>? {
        for (end in start + 1..staffs.size) {
            val group = flatten(staffs.subList(start, end))
            if (group.size > 2 * layout.size) return null
            if (!layout.any { it } && group.size == end - start && group.size > 1) continue
            val fitted = fitToLayout(group, layout, grandStaffs)
            if (fitted != null) return fitted to end
        }
        return null
    }

    private fun repairSystems(
        staffs: List<HomrMultiStaff>, layout: HomrLayout, strict: Boolean = false, guessLoneStaffs: Boolean = true,
    ): List<HomrMultiStaff> {
        val grandStaffs = possibleGrandStaffs(staffs, strict, guessLoneStaffs)
        val result = ArrayList<HomrMultiStaff>()
        var i = 0
        while (i < staffs.size) {
            if (layout(staffs[i]) == layout) {
                result.add(staffs[i])
                i++
                continue
            }
            val row = staffs[i].staffs
            val repeats = row.size / layout.size
            val repeatedLayout = List(repeats) { layout }.flatten()
            if (repeats > 1 && layout(staffs[i]) == repeatedLayout && !staffs[i].certain) {
                for (k in 0 until row.size step layout.size) {
                    result.add(HomrMultiStaff(row.subList(k, k + layout.size), emptyList()))
                }
                i++
                continue
            }
            val fit = fitNeighbors(staffs, i, layout, grandStaffs)
            if (fit == null) {
                result.add(staffs[i])
                i++
            } else {
                result.add(HomrMultiStaff(fit.first, emptyList()))
                i = fit.second
            }
        }
        return result
    }

    private fun repairScore(staffs: List<HomrMultiStaff>, layout: HomrLayout): Double {
        val systemOf = HashMap<HomrStaff, HomrMultiStaff>()
        for (row in staffs) for (s in row.staffs) systemOf[s] = row
        var score = 0.0
        for (row in repairSystems(staffs, layout, strict = true)) {
            if (layout(row) != layout) continue
            val rowSet = row.staffs.toSet()
            val contradicts = row.staffs.any { staff ->
                val source = systemOf[staff]
                source == null || !rowSet.containsAll(source.staffs)
            }
            score += (row.staffs.size + layout.count { it }) * (if (contradicts) 0.5 else 1.0)
        }
        return score
    }

    private fun mixedLayouts(staffs: List<HomrMultiStaff>): LinkedHashMap<HomrLayout, Int> {
        val mixed = LinkedHashMap<HomrLayout, Int>()
        fun add(l: HomrLayout) { mixed[l] = (mixed[l] ?: 0) + 1 }
        for (row in staffs) {
            if (layout(row).toSet().size > 1) add(layout(row))
        }
        for (i in 0 until staffs.size - 1) {
            val pair = layout(staffs[i]) + layout(staffs[i + 1])
            if (pair == listOf(false, true) || pair == listOf(true, false)) add(pair)
        }
        return mixed
    }

    private fun isShownByMixedSystems(staffs: List<HomrMultiStaff>, layout: HomrLayout): Boolean {
        val mixed = mixedLayouts(staffs)
        return mostCommon(mixed) == layout && (mixed[layout] ?: 0) > 1
    }

    private fun commonLayout(staffs: List<HomrMultiStaff>): HomrLayout? {
        val mixed = mixedLayouts(staffs)
        val mixedLayout = mostCommon(mixed)
        if (mixedLayout != null && (mixed[mixedLayout] ?: 0) > 1) return mixedLayout
        val counts = LinkedHashMap<HomrLayout, Int>()
        for (row in staffs) counts[layout(row)] = (counts[layout(row)] ?: 0) + 1
        val byLayout = Comparator<HomrLayout> { a, b ->
            val n = min(a.size, b.size)
            var cmp = 0
            for (i in 0 until n) {
                cmp = a[i].compareTo(b[i])
                if (cmp != 0) break
            }
            if (cmp == 0) cmp = a.size.compareTo(b.size)
            cmp
        }
        val candidates = (counts.keys + mixed.keys).toSet().sortedWith(byLayout)
            .filter { l -> !(l.size > 1 && l.all { it } && (counts[l] ?: 0) < 2) }
        if (candidates.isEmpty()) return null
        var best = candidates[0]
        var bestScore = repairScore(staffs, best)
        var bestCount = counts[best] ?: 0
        for (c in candidates.drop(1)) {
            val score = repairScore(staffs, c)
            val count = counts[c] ?: 0
            if (score > bestScore || (score == bestScore && count > bestCount)) {
                best = c; bestScore = score; bestCount = count
            }
        }
        return best
    }

    private fun dropSingleStaffAtEnd(staffs: List<HomrMultiStaff>, layout: HomrLayout): List<HomrMultiStaff> {
        val single = staffs.filter { layout(it) == listOf(false) }
        val onlyGrandStaffs = false !in layout
        if (!onlyGrandStaffs || single != listOf(staffs.last()) || staffs.size < 3) return staffs
        return staffs.dropLast(1)
    }

    private fun findPeriodicCore(flatStaffs: List<HomrStaff>): Triple<Int, Int, Int>? {
        val layout = flatStaffs.map { it.isGrandStaff }
        val n = layout.size
        var best: IntArray? = null
        for (period in 1..n / 2) {
            for (frontTrim in 0..period) {
                for (backTrim in 0..period) {
                    val core = layout.subList(frontTrim, n - backTrim)
                    if (core.size < 2 * period || core.size % period != 0) continue
                    val rows = (0 until core.size step period).map { core.subList(it, it + period) }
                    if (rows.any { it != rows[0] }) continue
                    val candidate = intArrayOf(frontTrim + backTrim, period, frontTrim, backTrim)
                    if (best == null || candidate[0] < best!![0] || (candidate[0] == best!![0] && candidate[1] < best!![1])) {
                        best = candidate
                    }
                }
            }
        }
        if (best == null) return null
        return Triple(best!![1], best!![2], best!![3])
    }

    private fun regroupByPattern(staffs: List<HomrMultiStaff>): List<HomrMultiStaff>? {
        val flat = flatten(staffs)
        val (period, frontTrim, backTrim) = findPeriodicCore(flat) ?: return null
        val end = flat.size - backTrim
        val pattern = flat.subList(frontTrim, frontTrim + period).map { it.isGrandStaff }.toSet()
        val mixes = pattern.size == 2
        val trimmed = frontTrim > 0 || backTrim > 0
        val nothingGrouped = staffs.all { it.staffs.size == 1 }
        if (!mixes || (trimmed && !nothingGrouped)) return null
        val result = ArrayList<HomrMultiStaff>()
        for (i in 0 until frontTrim) result.add(HomrMultiStaff(listOf(flat[i]), emptyList()))
        for (i in frontTrim until end step period) result.add(HomrMultiStaff(flat.subList(i, i + period), emptyList()))
        for (i in end until flat.size) result.add(HomrMultiStaff(listOf(flat[i]), emptyList()))
        return result
    }

    private fun convertToLayout(row: HomrMultiStaff, layout: HomrLayout): HomrMultiStaff? {
        if (this.layout(row) == layout) return row
        val singleStaffs = ArrayList<HomrStaff>()
        for (staff in row.staffs) {
            if (staff.isGrandStaff) {
                val parts = staff.split() ?: return null
                singleStaffs.add(parts.first)
                singleStaffs.add(parts.second)
            } else {
                singleStaffs.add(staff)
            }
        }
        var idx = 0
        val staffs = ArrayList<HomrStaff>()
        for (isGrand in layout) {
            if (idx >= singleStaffs.size) return null
            var staff = singleStaffs[idx++]
            if (isGrand) {
                if (idx >= singleStaffs.size) return null
                val lower = singleStaffs[idx++]
                if (verticalGap(staff, lower) == null) return null
                staff = staff.merge(lower)
            }
            staffs.add(staff)
        }
        if (idx != singleStaffs.size) return null
        return HomrMultiStaff(staffs, row.connections, row.certain)
    }

    private fun unifyGrandStaffs(staffs: List<HomrMultiStaff>): List<HomrMultiStaff> {
        val staffsPerSystem = staffs.map { row -> row.staffs.sumOf { if (it.isGrandStaff) 2 else 1 } }.toSet()
        if (staffsPerSystem.size != 1) return staffs
        val counts = LinkedHashMap<HomrLayout, Int>()
        for (row in staffs) counts[layout(row)] = (counts[layout(row)] ?: 0) + 1
        val layout = mostCommon(counts) ?: return staffs
        val result = ArrayList<HomrMultiStaff>()
        for (row in staffs) {
            val converted = convertToLayout(row, layout) ?: return staffs
            result.add(converted)
        }
        return result
    }

    private fun ensureSameNumberOfStaffs(staffsIn: List<HomrMultiStaff>): List<HomrMultiStaff> {
        var staffs = unifyGrandStaffs(staffsIn)
        if (isUniform(staffs) && staffs[0].staffs.size > 1) return staffs
        val layout = commonLayout(staffs)
        val repaired = if (layout == null) {
            staffs
        } else {
            val guessLone = isShownByMixedSystems(staffs, layout)
            repairSystems(staffs, layout, guessLoneStaffs = guessLone)
        }
        if (!isUniform(repaired) && !staffs.any { it.certain }) {
            val regrouped = regroupByPattern(staffs)
            if (regrouped != null) return regrouped
        }
        return if (layout == null) repaired else dropSingleStaffAtEnd(repaired, layout)
    }

    /** repair_systems: returns the repaired list of systems. */
    fun repairSystems(staffs: List<HomrMultiStaff>): List<HomrMultiStaff> =
        ensureSameNumberOfStaffs(staffs)
}
