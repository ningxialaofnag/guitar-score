/*
 * Kotlin port of homr 1.0.0 staff_relations.py: grouping neighboring staffs
 * into systems/grand staffs with two small CNNs (staff_relations_pdmx2 and
 * staff_pieces_h1), including the page/crop resampling used as their input.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object HomrStaffRelations {
    const val SEPARATE = 0
    const val SAME_SYSTEM = 1
    const val GRAND_STAFF = 2
    const val SAME_STAFF = 1
    val CLASSES = listOf("separate", "same system", "grand staff")
    const val CERTAIN_PROBABILITY = 0.9

    const val PIXELS_PER_UNIT = 4.0
    const val MARGIN_UNITS = 10
    const val START_UNITS = 14
    const val STAFF_ROWS = 16
    const val OUTER_ROWS = 12
    const val GAP_ROWS = 40
    const val CROP_HEIGHT = 2 * (OUTER_ROWS + STAFF_ROWS) + GAP_ROWS // 96
    const val CROP_WIDTH = ((MARGIN_UNITS + START_UNITS) * PIXELS_PER_UNIT).toInt() // 96
    const val CHANNELS = 5

    // Horizontal pieces model
    const val END_UNITS = 16
    const val HORIZONTAL_END_WIDTH = (END_UNITS * PIXELS_PER_UNIT).toInt() // 64
    const val HORIZONTAL_GAP_WIDTH = 64
    const val HORIZONTAL_CROP_WIDTH = 2 * HORIZONTAL_END_WIDTH + HORIZONTAL_GAP_WIDTH // 192
    const val HORIZONTAL_CROP_HEIGHT = 2 * OUTER_ROWS + STAFF_ROWS // 40
    const val HORIZONTAL_FEATURES = 5

    private fun lineY(s: HomrStaff, line: Int): DoubleArray {
        val n = s.grid[0].y.size
        val idx = if (line < 0) n + line else line
        return DoubleArray(s.grid.size) { s.grid[it].y[idx] }
    }

    private fun lineXs(s: HomrStaff): DoubleArray = DoubleArray(s.grid.size) { s.grid[it].x }

    /** _line_at: the y of a staff line at x, clamped at the ends of the staff. */
    fun lineAt(staff: HomrStaff, line: Int, x: DoubleArray): DoubleArray {
        val xs = lineXs(staff)
        val ys = lineY(staff, line)
        return HomrImageOps.interpArray(x, xs, ys)
    }

    private fun lineAtScalar(staff: HomrStaff, line: Int, x: Double): Double {
        val xs = lineXs(staff)
        val ys = lineY(staff, line)
        return HomrImageOps.interp(x, xs, ys)
    }

    private fun rows(upper: HomrStaff, lower: HomrStaff, x: DoubleArray): Array<DoubleArray> {
        val unit = (upper.averageUnitSize + lower.averageUnitSize) / 2
        val upperTop = lineAt(upper, 0, x)
        val upperBottom = lineAt(upper, -1, x)
        val lowerTop = lineAt(lower, 0, x)
        val lowerBottom = lineAt(lower, -1, x)
        val anchorRows = intArrayOf(0, OUTER_ROWS, OUTER_ROWS + STAFF_ROWS, OUTER_ROWS + STAFF_ROWS + GAP_ROWS, OUTER_ROWS + 2 * STAFF_ROWS + GAP_ROWS, CROP_HEIGHT)
        val anchorYs = arrayOf(
            DoubleArray(x.size) { upperTop[it] - 3 * unit },
            upperTop,
            upperBottom,
            lowerTop,
            lowerBottom,
            DoubleArray(x.size) { lowerBottom[it] + 3 * unit },
        )
        val result = Array(CROP_HEIGHT) { DoubleArray(x.size) }
        for (k in 0 until anchorRows.size - 1) {
            val start = anchorRows[k]
            val end = anchorRows[k + 1]
            for (r in start until end) {
                val share = (r - start).toDouble() / (end - start)
                for (c in x.indices) {
                    result[r][c] = anchorYs[k][c] + share * (anchorYs[k + 1][c] - anchorYs[k][c])
                }
            }
        }
        return result
    }

    private fun cropAt(page: HomrImageOps.ScaledPage, x: DoubleArray, rowYs: Array<DoubleArray>): FloatArray {
        val cols = x.size
        val rowsN = rowYs.size
        val mapX = FloatArray(rowsN * cols)
        val mapY = FloatArray(rowsN * cols)
        for (r in 0 until rowsN) {
            for (c in 0 until cols) {
                mapX[r * cols + c] = (x[c] * page.scale).toFloat()
                mapY[r * cols + c] = (rowYs[r][c] * page.scale).toFloat()
            }
        }
        val remapped = HomrImageOps.remapPage(page, mapX, mapY, cols, rowsN)
        // transpose (rows, cols, channels) -> (channels, rows, cols)
        val out = FloatArray(CHANNELS * rowsN * cols)
        for (ch in 0 until CHANNELS) {
            for (r in 0 until rowsN) {
                val src = remapped[ch]
                val dst = ch * rowsN * cols + r * cols
                for (c in 0 until cols) out[dst + c] = src[r * cols + c]
            }
        }
        return out
    }

    fun pairCrop(page: HomrImageOps.ScaledPage, upper: HomrStaff, lower: HomrStaff): FloatArray {
        val unit = (upper.averageUnitSize + lower.averageUnitSize) / 2
        val left = min(upper.minX, lower.minX)
        val x = DoubleArray(CROP_WIDTH) { left + (it.toDouble() / PIXELS_PER_UNIT - MARGIN_UNITS) * unit }
        val rowYs = rows(upper, lower, x)
        return cropAt(page, x, rowYs)
    }

    fun overlapsHorizontally(upper: HomrStaff, lower: HomrStaff): Boolean {
        val overlap = min(upper.maxX, lower.maxX) - max(upper.minX, lower.minX)
        return overlap > 0.3 * min(upper.maxX - upper.minX, lower.maxX - lower.minX)
    }

    /** vertical_pairs: each staff with the closest staff below among horizontally overlapping ones. */
    fun verticalPairs(staffs: List<HomrStaff>): List<Pair<Int, Int>> {
        val order = staffs.indices.sortedBy { staffs[it].minY }
        val pairs = ArrayList<Pair<Int, Int>>()
        for (pos in order.indices) {
            val i = order[pos]
            val below = order.drop(pos + 1).filter { j ->
                overlapsHorizontally(staffs[i], staffs[j]) && staffs[j].minY > staffs[i].minY
            }
            if (below.isNotEmpty()) pairs.add(i to below.minByOrNull { staffs[it].minY }!!)
        }
        return pairs
    }

    class PageInputs(val pairs: List<Pair<Int, Int>>, val crops: Array<FloatArray>)

    fun pageInputs(predictions: HomrInputPredictions, staffs: List<HomrStaff>): PageInputs {
        val pairs = verticalPairs(staffs)
        if (pairs.isEmpty()) return PageInputs(pairs, emptyArray())
        val unit = homrMedian(staffs.map { it.averageUnitSize })
        val page = HomrImageOps.pageChannels(predictions, unit)
        val crops = Array(pairs.size) { pairCrop(page, staffs[pairs[it].first], staffs[pairs[it].second]) }
        return PageInputs(pairs, crops)
    }

    // ---- vertical staffs (systems / grand staffs) model ----

    class VerticalModel(private val session: HomrOnnxSession) {
        fun predict(crops: Array<FloatArray>): Array<DoubleArray> {
            if (crops.isEmpty()) return emptyArray()
            val n = crops.size
            val data = FloatArray(n * CHANNELS * CROP_HEIGHT * CROP_WIDTH)
            for (i in 0 until n) crops[i].copyInto(data, i * CHANNELS * CROP_HEIGHT * CROP_WIDTH)
            val out = session.run(
                mapOf(HomrOnnxModels.STAFF_RELATIONS_INPUT to HomrFloatTensor(longArrayOf(n.toLong(), 5, 96, 96), data)),
            )[HomrOnnxModels.STAFF_RELATIONS_OUTPUT] as HomrFloatTensor
            return softmaxRows(out.data, n, 3)
        }
    }

    private fun softmaxRows(data: FloatArray, rows: Int, cols: Int): Array<DoubleArray> {
        val result = Array(rows) { r ->
            var maxV = Double.NEGATIVE_INFINITY
            for (c in 0 until cols) maxV = max(maxV, data[r * cols + c].toDouble())
            var sum = 0.0
            val e = DoubleArray(cols)
            for (c in 0 until cols) {
                e[c] = kotlin.math.exp(data[r * cols + c].toDouble() - maxV)
                sum += e[c]
            }
            DoubleArray(cols) { c -> e[c] / sum }
        }
        return result
    }

    private fun selectGrandStaffs(pairs: List<Pair<Int, Int>>, probabilities: Array<DoubleArray>): List<Int> {
        val candidates = pairs.indices.filter { k ->
            val p = probabilities[k]
            p[GRAND_STAFF] == p.max() && p[SEPARATE] < 0.5
        }
        val used = HashSet<Int>()
        val selected = ArrayList<Int>()
        for (k in candidates.sortedByDescending { probabilities[it][GRAND_STAFF] }) {
            if (pairs[k].first in used || pairs[k].second in used) continue
            used.add(pairs[k].first); used.add(pairs[k].second)
            selected.add(k)
        }
        return selected
    }

    private fun mergeGrandStaff(upper: HomrStaff, lower: HomrStaff): HomrStaff {
        val common = upper.grid.map { roundPython(it.x).toInt() }.toSet()
            .intersect(lower.grid.map { roundPython(it.x).toInt() }.toSet())
        if (common.size >= 2) return upper.merge(lower)
        val points = upper.grid.filter { it.x >= lower.minX && it.x <= lower.maxX }
        if (points.isEmpty()) return upper
        val x = DoubleArray(points.size) { points[it].x }
        val lineCount = lower.grid[0].y.size
        val lines = Array(lineCount) { line -> lineAt(lower, line, x) }
        val resampled = HomrStaff(points.mapIndexed { k, p ->
            HomrStaffPoint(p.x, (0 until lineCount).map { lines[it][k] }, p.angle)
        })
        resampled.symbols.addAll(lower.symbols)
        val cut = HomrStaff(points)
        cut.symbols.addAll(upper.symbols)
        return cut.merge(resampled)
    }

    fun groupStaffs(staffs: List<HomrStaff>, pairs: List<Pair<Int, Int>>, probabilities: Array<DoubleArray>): List<HomrMultiStaff> {
        val systemOf = IntArray(staffs.size) { it }
        fun find(iIn: Int): Int {
            var i = iIn
            while (systemOf[i] != i) i = systemOf[i]
            return i
        }
        for (k in pairs.indices) {
            val (i, j) = pairs[k]
            if (probabilities[k][SEPARATE] < 0.5) systemOf[find(j)] = find(i)
        }
        val grandStaffs = selectGrandStaffs(pairs, probabilities).associate { pairs[it].first to pairs[it].second }
        val lowerStaffs = grandStaffs.values.toSet()
        val systems = LinkedHashMap<Int, ArrayList<HomrStaff>>()
        for ((i, staff) in staffs.withIndex()) {
            if (i in lowerStaffs) continue
            val effective = if (i in grandStaffs) mergeGrandStaff(staff, staffs[grandStaffs[i]!!]) else staff
            systems.getOrPut(find(i)) { ArrayList() }.add(effective)
        }
        val uncertain = pairs.indices.filter { k ->
            val (i, _) = pairs[k]
            find(i) == find(pairs[k].second) && probabilities[k][SEPARATE] > 1 - CERTAIN_PROBABILITY
        }.map { find(pairs[it].first) }.toSet()
        val result = systems.entries.map { (root, system) ->
            HomrMultiStaff(system, emptyList(), system.size > 1 && root !in uncertain)
        }
        return result.sortedBy { it.staffs[0].minY }
    }

    // ---- horizontal pieces (one staff split across a row) ----

    private fun centerAt(staff: HomrStaff, x: Double): Double {
        val xs = lineXs(staff)
        val ys = DoubleArray(staff.grid.size) { (staff.grid[it].y[0] + staff.grid[it].y.last()) / 2 }
        if ((x >= xs[0] && x <= xs[xs.size - 1]) || xs.size < 2) {
            return HomrImageOps.interp(x, xs, ys)
        }
        val reach = 20 * staff.averageUnitSize
        val isRight = x > xs[xs.size - 1]
        var idx = if (isRight) xs.indices.filter { xs[it] >= xs[xs.size - 1] - reach } else xs.indices.filter { xs[it] <= xs[0] + reach }
        if (idx.size < 2) idx = if (isRight) listOf(xs.size - 2, xs.size - 1) else listOf(0, 1)
        var sumX = 0.0
        var sumY = 0.0
        for (i in idx) { sumX += xs[i]; sumY += ys[i] }
        val n = idx.size.toDouble()
        val mx = sumX / n
        val my = sumY / n
        var num = 0.0
        var den = 0.0
        for (i in idx) {
            num += (xs[i] - mx) * (ys[i] - my)
            den += (xs[i] - mx) * (xs[i] - mx)
        }
        val slope = if (den == 0.0) 0.0 else num / den
        val intercept = my - slope * mx
        return slope * x + intercept
    }

    private fun offset(left: HomrStaff, right: HomrStaff): Double {
        val middle = (left.maxX + right.minX) / 2
        return centerAt(right, middle) - centerAt(left, middle)
    }

    fun isSameRow(left: HomrStaff, right: HomrStaff): Boolean {
        if (right.minX <= left.minX || right.maxX <= left.maxX) return false
        val unit = (left.averageUnitSize + right.averageUnitSize) / 2
        return abs(offset(left, right)) < 4 * unit
    }

    fun horizontalPairs(staffs: List<HomrStaff>): List<Pair<Int, Int>> {
        val pairs = ArrayList<Pair<Int, Int>>()
        for ((i, left) in staffs.withIndex()) {
            val right = staffs.indices.filter { j -> j != i && isSameRow(left, staffs[j]) }
            if (right.isNotEmpty()) pairs.add(i to right.minByOrNull { staffs[it].minX }!!)
        }
        return pairs
    }

    fun horizontalCrop(page: HomrImageOps.ScaledPage, left: HomrStaff, right: HomrStaff): FloatArray {
        val unit = (left.averageUnitSize + right.averageUnitSize) / 2
        val endW = HORIZONTAL_END_WIDTH
        val gapW = HORIZONTAL_GAP_WIDTH
        val cols = 2 * endW + gapW
        val x = DoubleArray(cols)
        for (i in 0 until endW) {
            val share = i.toDouble() / endW
            x[i] = left.maxX + (share - 1) * END_UNITS * unit
        }
        for (i in 0 until gapW) {
            x[endW + i] = left.maxX + (right.minX - left.maxX) * i.toDouble() / (gapW - 1)
        }
        for (i in 0 until endW) {
            val share = i.toDouble() / endW
            x[2 * endW + gapW - endW + i] = right.minX + share * END_UNITS * unit
        }
        val blend = DoubleArray(cols)
        for (i in 0 until endW) blend[i] = 0.0
        for (i in 0 until gapW) blend[endW + i] = i.toDouble() / (gapW - 1)
        for (i in 0 until endW) blend[endW + gapW + i] = 1.0
        val leftTop = lineAt(left, 0, x)
        val leftBottom = lineAt(left, -1, x)
        val rightTop = lineAt(right, 0, x)
        val rightBottom = lineAt(right, -1, x)
        val tops = DoubleArray(cols) { (1 - blend[it]) * leftTop[it] + blend[it] * rightTop[it] }
        val bottoms = DoubleArray(cols) { (1 - blend[it]) * leftBottom[it] + blend[it] * rightBottom[it] }
        val anchorRows = intArrayOf(0, OUTER_ROWS, OUTER_ROWS + STAFF_ROWS, HORIZONTAL_CROP_HEIGHT)
        val anchorYs = arrayOf(
            DoubleArray(cols) { tops[it] - 3 * unit },
            tops,
            bottoms,
            DoubleArray(cols) { bottoms[it] + 3 * unit },
        )
        val rowYs = Array(HORIZONTAL_CROP_HEIGHT) { DoubleArray(cols) }
        for (k in 0 until anchorRows.size - 1) {
            val start = anchorRows[k]
            val end = anchorRows[k + 1]
            for (r in start until end) {
                val share = (r - start).toDouble() / (end - start)
                for (c in 0 until cols) rowYs[r][c] = anchorYs[k][c] + share * (anchorYs[k + 1][c] - anchorYs[k][c])
            }
        }
        val mapX = FloatArray(HORIZONTAL_CROP_HEIGHT * cols)
        val mapY = FloatArray(HORIZONTAL_CROP_HEIGHT * cols)
        for (r in 0 until HORIZONTAL_CROP_HEIGHT) {
            for (c in 0 until cols) {
                mapX[r * cols + c] = (x[c] * page.scale).toFloat()
                mapY[r * cols + c] = (rowYs[r][c] * page.scale).toFloat()
            }
        }
        val remapped = HomrImageOps.remapPage(page, mapX, mapY, cols, HORIZONTAL_CROP_HEIGHT)
        val out = FloatArray(CHANNELS * HORIZONTAL_CROP_HEIGHT * cols)
        for (ch in 0 until CHANNELS) {
            for (r in 0 until HORIZONTAL_CROP_HEIGHT) {
                val src = remapped[ch]
                val dst = ch * HORIZONTAL_CROP_HEIGHT * cols + r * cols
                for (c in 0 until cols) out[dst + c] = src[r * cols + c]
            }
        }
        return out
    }

    fun horizontalPairFeatures(left: HomrStaff, right: HomrStaff): FloatArray {
        val unit = (left.averageUnitSize + right.averageUnitSize) / 2
        return floatArrayOf(
            (offset(left, right) / unit).toFloat(),
            ((right.minX - left.maxX) / unit / 10).toFloat(),
            ln(left.averageUnitSize / right.averageUnitSize).toFloat(),
            ((left.maxX - left.minX) / unit / 100).toFloat(),
            ((right.maxX - right.minX) / unit / 100).toFloat(),
        )
    }

    class HorizontalInputs(val crops: Array<FloatArray>, val features: Array<FloatArray>)

    fun horizontalInputs(page: HomrImageOps.ScaledPage, staffs: List<HomrStaff>, pairs: List<Pair<Int, Int>>): HorizontalInputs {
        if (pairs.isEmpty()) return HorizontalInputs(emptyArray(), emptyArray())
        val crops = Array(pairs.size) { horizontalCrop(page, staffs[pairs[it].first], staffs[pairs[it].second]) }
        val feats = Array(pairs.size) { horizontalPairFeatures(staffs[pairs[it].first], staffs[pairs[it].second]) }
        return HorizontalInputs(crops, feats)
    }

    class PiecesModel(private val session: HomrOnnxSession) {
        fun predict(crops: Array<FloatArray>, features: Array<FloatArray>): Array<DoubleArray> {
            if (crops.isEmpty()) return emptyArray()
            val n = crops.size
            val cropData = FloatArray(n * CHANNELS * HORIZONTAL_CROP_HEIGHT * HORIZONTAL_CROP_WIDTH)
            val featData = FloatArray(n * HORIZONTAL_FEATURES)
            for (i in 0 until n) {
                crops[i].copyInto(cropData, i * CHANNELS * HORIZONTAL_CROP_HEIGHT * HORIZONTAL_CROP_WIDTH)
                features[i].copyInto(featData, i * HORIZONTAL_FEATURES)
            }
            val out = session.run(
                mapOf(
                    HomrOnnxModels.STAFF_PIECES_CROP to HomrFloatTensor(longArrayOf(n.toLong(), 5, 40, 192), cropData),
                    HomrOnnxModels.STAFF_PIECES_FEATURES to HomrFloatTensor(longArrayOf(n.toLong(), 5), featData),
                ),
            )[HomrOnnxModels.STAFF_RELATIONS_OUTPUT] as HomrFloatTensor
            return softmaxRows(out.data, n, 2)
        }
    }

    private fun joinPieces(left: HomrStaff, right: HomrStaff): HomrStaff {
        val grid = ArrayList<HomrStaffPoint>(left.grid)
        for (p in right.grid) if (p.x > left.maxX) grid.add(p)
        val joined = HomrStaff(grid)
        joined.symbols.addAll(left.symbols)
        joined.symbols.addAll(right.symbols)
        return joined
    }

    fun joinStaffPieces(staffs: List<HomrStaff>, pairs: List<Pair<Int, Int>>, probabilities: Array<DoubleArray>): List<HomrStaff> {
        val rightOf = HashMap<Int, Int>()
        for (k in pairs.indices) {
            if (probabilities[k][SAME_STAFF] > 0.5) rightOf[pairs[k].first] = pairs[k].second
        }
        val used = HashSet<Int>()
        val result = ArrayList<HomrStaff>()
        for (i in staffs.indices.sortedBy { staffs[it].minX }) {
            if (i in used) continue
            used.add(i)
            var staff = staffs[i]
            var j = i
            while (rightOf[j] != null && rightOf[j] !in used) {
                j = rightOf[j]!!
                used.add(j)
                staff = joinPieces(staff, staffs[j])
            }
            result.add(staff)
        }
        return result.sortedBy { it.minY }
    }

    fun joinPiecesWithModel(
        predictions: HomrInputPredictions,
        staffs: List<HomrStaff>,
        piecesModel: PiecesModel,
    ): List<HomrStaff> {
        val pairs = horizontalPairs(staffs)
        if (pairs.isEmpty()) return staffs
        val unit = homrMedian(staffs.map { it.averageUnitSize })
        val page = HomrImageOps.pageChannels(predictions, unit)
        val inputs = horizontalInputs(page, staffs, pairs)
        val probabilities = piecesModel.predict(inputs.crops, inputs.features)
        return joinStaffPieces(staffs, pairs, probabilities)
    }

    /** Full group_staffs pipeline: join pieces, then classify vertical pairs. */
    fun groupStaffsWithModels(
        predictions: HomrInputPredictions,
        staffsIn: List<HomrStaff>,
        piecesModel: PiecesModel,
        verticalModel: VerticalModel,
    ): List<HomrMultiStaff> {
        val staffs = joinPiecesWithModel(predictions, staffsIn, piecesModel)
        val pageInputs = pageInputs(predictions, staffs)
        val probabilities = verticalModel.predict(pageInputs.crops)
        return groupStaffs(staffs, pageInputs.pairs, probabilities)
    }
}
