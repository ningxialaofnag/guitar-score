/*
 * Kotlin port of homr 1.0.0 number_recognition.py: reads time-signature
 * numerator/denominator and multi-measure rest counts with numbers_v1.onnx.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max

data class HomrNumberReading(
    val numerator: Int?,
    val denominator: Int?,
    val count: Int?,
    val probabilityTimeSignature: Double,
    val probabilityCount: Double,
)

class HomrStaffLines(val top: Double, val unit: Double) {
    val bottom: Double get() = top + 4 * unit
    val middle: Double get() = top + 2 * unit
}

object HomrNumberRecognition {
    const val CROP_PX = 8
    const val CROP_HALF_WIDTH = 3
    const val CROP_ABOVE = 5
    const val CROP_BELOW = 1
    const val CROP_WIDTH = 2 * CROP_HALF_WIDTH * CROP_PX // 48
    const val CROP_HEIGHT = (CROP_ABOVE + 4 + CROP_BELOW) * CROP_PX // 80
    const val NUMERATOR_DIGITS = 2
    const val COUNT_DIGITS = 3
    const val DIGIT_CLASSES = 11
    val DENOMINATORS = intArrayOf(0, 1, 2, 4, 8, 16, 32)
    val READ_DENOMINATORS = setOf(2, 4, 8, 16)
    const val MIN_PROBABILITY = 0.6

    private val BARLINE = Regex("(barline|doublebarline|bolddoublebarline|repeatStart|repeatEnd|repeatEndStart)$")

    fun staffLines(staff: HomrStaff, height: Int): HomrStaffLines? {
        val count = 5
        val lengths = staff.grid.map { it.y.size }
        val length = lengths.groupingBy { it }.eachCount().maxByOrNull { it.value }!!.key
        val matching = staff.grid.filter { it.y.size == length }
        if (matching.isEmpty()) return null
        val ys = DoubleArray(length) { column ->
            val vals = matching.map { it.y[column] }.sorted()
            val mid = vals.size / 2
            if (vals.size % 2 == 1) vals[mid] else (vals[mid - 1] + vals[mid]) / 2
        }
        val groups = (0 until length step count).filter { it + count <= length }.map { start ->
            ys.copyOfRange(start, start + count)
        }
        if (groups.isEmpty()) return null
        val group = groups.minByOrNull { abs(it.sum() / it.size - height / 2.0) }!!
        val diffs = (1 until group.size).map { group[it] - group[it - 1] }.sorted()
        val mid = diffs.size / 2
        val unit = if (diffs.size % 2 == 1) diffs[mid] else (diffs[mid - 1] + diffs[mid]) / 2
        return HomrStaffLines(group[0], unit)
    }

    /** cv2.threshold(gray, 0, 1, THRESH_BINARY_INV+THRESH_OTSU). */
    fun binarize(gray: ByteArray): ByteArray {
        val hist = IntArray(256)
        for (b in gray) hist[b.toInt() and 0xFF]++
        val total = gray.size
        var sum = 0.0
        for (i in 0 until 256) sum += i * hist[i]
        var sumB = 0.0
        var wB = 0
        var maxVariance = -1.0
        var threshold = 0
        for (t in 0 until 256) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t * hist[t]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val between = wB.toDouble() * wF.toDouble() * (mB - mF) * (mB - mF)
            if (between > maxVariance) { maxVariance = between; threshold = t }
        }
        return ByteArray(gray.size) { i ->
            val v = gray[i].toInt() and 0xFF
            if (v > threshold) 0 else 1
        }
    }

    fun cropAt(gray: ByteArray, width: Int, height: Int, x: Double, lines: HomrStaffLines): ByteArray {
        val scale = CROP_PX / lines.unit
        val tx = CROP_WIDTH / 2.0 - x * scale
        val ty = CROP_ABOVE * CROP_PX - lines.top * scale
        val out = ByteArray(CROP_WIDTH * CROP_HEIGHT)
        for (dy in 0 until CROP_HEIGHT) {
            val sy = (dy - ty) / scale
            val y0 = floor(sy).toInt()
            val fy = sy - y0
            for (dx in 0 until CROP_WIDTH) {
                val sx = (dx - tx) / scale
                val x0 = floor(sx).toInt()
                val fx = sx - x0
                fun at(px: Int, py: Int): Double =
                    if (px < 0 || px >= width || py < 0 || py >= height) 255.0
                    else (gray[py * width + px].toInt() and 0xFF).toDouble()
                val v00 = at(x0, y0)
                val v10 = at(x0 + 1, y0)
                val v01 = at(x0, y0 + 1)
                val v11 = at(x0 + 1, y0 + 1)
                val top = v00 + (v10 - v00) * fx
                val bottom = v01 + (v11 - v01) * fx
                out[dy * CROP_WIDTH + dx] = roundPython(top + (bottom - top) * fy).toInt().coerceIn(0, 255).toByte()
            }
        }
        return out
    }

    private fun softmaxRows(logits: FloatArray, rows: Int, cols: Int): Array<DoubleArray> {
        return Array(rows) { r ->
            var maxV = Double.NEGATIVE_INFINITY
            for (c in 0 until cols) maxV = max(maxV, logits[r * cols + c].toDouble())
            var sum = 0.0
            val exp = DoubleArray(cols)
            for (c in 0 until cols) {
                exp[c] = kotlin.math.exp(logits[r * cols + c].toDouble() - maxV)
                sum += exp[c]
            }
            DoubleArray(cols) { c -> exp[c] / sum }
        }
    }

    private fun softmaxRow(logits: FloatArray, offset: Int, cols: Int): DoubleArray {
        var maxV = Double.NEGATIVE_INFINITY
        for (c in 0 until cols) maxV = max(maxV, logits[offset + c].toDouble())
        var sum = 0.0
        val exp = DoubleArray(cols)
        for (c in 0 until cols) {
            exp[c] = kotlin.math.exp(logits[offset + c].toDouble() - maxV)
            sum += exp[c]
        }
        return DoubleArray(cols) { c -> exp[c] / sum }
    }

    fun decodeDigits(probabilities: Array<DoubleArray>): Pair<Int?, Double> {
        val classes = IntArray(probabilities.size) { r ->
            var best = 0
            for (c in 1 until probabilities[r].size) if (probabilities[r][c] > probabilities[r][best]) best = c
            best
        }
        var probability = 1.0
        for (r in probabilities.indices) probability *= probabilities[r][classes[r]]
        val digits = classes.filter { it > 0 }.map { it - 1 }
        val leadingEmpty = if (digits.isNotEmpty()) classes.indexOfFirst { it > 0 } else classes.size
        if (digits.isEmpty() || digits.size != classes.size - leadingEmpty || digits[0] == 0) {
            return null to probability
        }
        return digits.joinToString("").toInt() to probability
    }

    fun read(session: HomrOnnxSession, crops: List<ByteArray>): List<HomrNumberReading> {
        if (crops.isEmpty()) return emptyList()
        val n = crops.size
        val data = FloatArray(n * CROP_HEIGHT * CROP_WIDTH)
        for (i in 0 until n) {
            val crop = crops[i]
            for (j in 0 until CROP_HEIGHT * CROP_WIDTH) {
                data[i * CROP_HEIGHT * CROP_WIDTH + j] = (crop[j].toInt() and 0xFF).toFloat() / 255f
            }
        }
        val out = session.run(
            mapOf(HomrOnnxModels.NUMBERS_INPUT to HomrFloatTensor(longArrayOf(n.toLong(), 1, 80, 48), data)),
        )
        val numerators = out[HomrOnnxModels.NUMBERS_NUMERATOR] as HomrFloatTensor
        val denominators = out[HomrOnnxModels.NUMBERS_DENOMINATOR] as HomrFloatTensor
        val counts = out[HomrOnnxModels.NUMBERS_COUNT] as HomrFloatTensor
        val result = ArrayList<HomrNumberReading>(n)
        for (i in 0 until n) {
            val numLogits = FloatArray(NUMERATOR_DIGITS * DIGIT_CLASSES)
            for (k in 0 until numLogits.size) numLogits[k] = numerators.data[i * numLogits.size + k]
            val numProbs = softmaxRows(numLogits, NUMERATOR_DIGITS, DIGIT_CLASSES)
            val (numerator, pNum) = decodeDigits(numProbs)
            val denRow = softmaxRow(denominators.data, i * DENOMINATORS.size, DENOMINATORS.size)
            var denBest = 0
            for (k in 1 until DENOMINATORS.size) if (denRow[k] > denRow[denBest]) denBest = k
            val denominator = DENOMINATORS[denBest].let { if (it == 0) null else it }
            val countLogits = FloatArray(COUNT_DIGITS * DIGIT_CLASSES)
            for (k in 0 until countLogits.size) countLogits[k] = counts.data[i * countLogits.size + k]
            val countProbs = softmaxRows(countLogits, COUNT_DIGITS, DIGIT_CLASSES)
            val (count, pCount) = decodeDigits(countProbs)
            result.add(HomrNumberReading(numerator, denominator, count, pNum * denRow[denBest], pCount))
        }
        return result
    }

    private fun isBarLine(symbol: HomrEncodedSymbol): Boolean = BARLINE.containsMatchIn(symbol.rhythm)
    private fun isTimed(symbol: HomrEncodedSymbol): Boolean =
        (symbol.rhythm.startsWith("note") || symbol.rhythm.startsWith("rest")) && "G" !in symbol.rhythm

    fun measures(symbols: List<HomrEncodedSymbol>): List<List<Int>> {
        val measures = ArrayList<MutableList<Int>>()
        measures.add(ArrayList())
        for ((i, symbol) in symbols.withIndex()) {
            if (isBarLine(symbol)) {
                if (measures.last().any { isTimed(symbols[it]) }) measures.add(ArrayList())
            } else {
                measures.last().add(i)
            }
        }
        return measures.filter { m -> m.any { isTimed(symbols[it]) } }
    }

    private fun symbolX(symbol: HomrEncodedSymbol): Double? = symbol.coordinates?.first?.toDouble()

    private fun staffExtent(gray: ByteArray, width: Int, height: Int, lines: HomrStaffLines): Pair<Double, Double> {
        val binary = binarize(gray)
        val rows = (0 until 5).map { roundPython(lines.top + it * lines.unit).toInt() }
        val hasLines = ByteArray(width)
        for (x in 0 until width) {
            var count = 0
            for (r in rows) if (r in 0 until height && binary[r * width + x].toInt() != 0) count++
            hasLines[x] = if (count >= 3) 1 else 0
        }
        val k = max(1, roundPython(lines.unit).toInt())
        val kernel = HomrKernel.rectangle(k, 1)
        var img = HomrMorphology.erode(hasLines, width, 1, kernel)
        img = HomrMorphology.dilate(img, width, 1, kernel)
        var first = -1
        var last = -1
        for (x in 0 until width) if (img[x].toInt() != 0) { if (first < 0) first = x; last = x }
        if (first < 0) return 0.0 to width.toDouble()
        return first.toDouble() to last.toDouble()
    }

    private fun intervals(barlines: List<Double>, lines: HomrStaffLines, extent: Pair<Double, Double>): List<Pair<Double, Double>> {
        val (start, end) = extent
        val bounds = barlines.filter { it > start + 4 * lines.unit && it < end - 2 * lines.unit }
        val edges = listOf(start) + bounds + listOf(end)
        val result = ArrayList<Pair<Double, Double>>()
        for (i in 0 until edges.size - 1) {
            if (edges[i + 1] - edges[i] > 2 * lines.unit) result.add(edges[i] to edges[i + 1])
        }
        return result
    }

    fun measureIntervals(
        gray: ByteArray, width: Int, height: Int, lines: HomrStaffLines,
        barlines: List<Double>, measureCount: Int, startsWithBarline: Boolean,
    ): Pair<List<Pair<Double, Double>>, Boolean> {
        var ivs = intervals(barlines.sorted(), lines, staffExtent(gray, width, height, lines))
        if (startsWithBarline) ivs = ivs.drop(1)
        return ivs to (ivs.size == measureCount)
    }

    private fun measureBounds(measureNo: Int, x: Double?, intervals: List<Pair<Double, Double>>, matches: Boolean): Pair<Double, Double>? {
        if (matches) return intervals.getOrNull(measureNo)
        if (x == null) return null
        for (ab in intervals) if (x >= ab.first && x <= ab.second) return ab
        return null
    }

    private fun measureLength(symbols: List<HomrEncodedSymbol>, measure: List<Int>): HomrRational =
        measure.filter { isTimed(symbols[it]) }.fold(HomrRational.of(0)) { acc, i -> acc + symbols[i].getDuration().fraction }

    private fun isMultirest(rhythm: String): Boolean = rhythm.startsWith("rest_") && rhythm.endsWith("m")

    private fun fullMeasureRest(symbols: List<HomrEncodedSymbol>, measure: List<Int>, typicalLength: HomrRational?): Int? {
        val timed = measure.filter { isTimed(symbols[it]) }
        if (timed.isEmpty() || timed.any { !symbols[it].rhythm.startsWith("rest") }) return null
        val multirests = timed.filter { isMultirest(symbols[it].rhythm) }
        if (multirests.isNotEmpty()) return multirests[0]
        val longest = timed.maxByOrNull { symbols[it].getDuration().fraction.toDouble() }!!
        val rest = symbols[longest]
        val duration = rest.getDuration().fraction
        if (duration.toDouble() >= 0.5 || (typicalLength != null && duration.toDouble() >= typicalLength.toDouble())) return longest
        return null
    }

    private fun contentStart(symbols: List<HomrEncodedSymbol>, measure: List<Int>, start: Double, lines: HomrStaffLines): Double {
        val xs = measure.filter { symbols[it].rhythm.startsWith("clef") || symbols[it].rhythm.startsWith("keySignature") || symbols[it].rhythm.startsWith("timeSignature") }
            .mapNotNull { symbolX(symbols[it]) }
            .filter { it > start }
        return if (xs.isEmpty()) start else xs.max() + 1.5 * lines.unit
    }

    private fun startsWithBarline(symbols: List<HomrEncodedSymbol>): Boolean {
        for (symbol in symbols) {
            if (isTimed(symbol)) return false
            if (isBarLine(symbol)) return true
        }
        return false
    }

    /**
     * read_numbers: updates time signatures and multi-measure rests. The input list is
     * copied (symbols are immutable); returns the resulting list.
     */
    fun readNumbers(
        session: HomrOnnxSession?,
        gray: ByteArray, width: Int, height: Int,
        symbolsIn: List<HomrEncodedSymbol>,
        staff: HomrStaff,
    ): List<HomrEncodedSymbol> {
        val lines = staffLines(staff, height) ?: return symbolsIn
        if (session == null) return symbolsIn
        val symbols = symbolsIn.toMutableList()
        val timeSignatures = ArrayList<Pair<Int, Double>>()
        for (i in symbols.indices) {
            val symbol = symbols[i]
            if (!symbol.rhythm.startsWith("timeSignature/")) continue
            val x = symbolX(symbol) ?: continue
            timeSignatures.add(i to x)
        }
        val readings = read(session, timeSignatures.map { (_, x) -> cropAt(gray, width, height, x, lines) })
        for (k in timeSignatures.indices) {
            val (idx, _) = timeSignatures[k]
            val reading = readings[k]
            val symbol = symbols[idx]
            val denominator = symbol.rhythm.split("/")[1]
            if (reading.numerator != null && reading.denominator != null &&
                reading.denominator in READ_DENOMINATORS && reading.probabilityTimeSignature >= MIN_PROBABILITY
            ) {
                symbols[idx] = symbol.copy(rhythm = "timeSignature${reading.numerator}/${reading.denominator}")
            }
        }
        if (staff.isGrandStaff) return symbols
        val measures = measures(symbols)
        val barlines = staff.symbols.filterIsInstance<HomrBarLine>().map { it.center.x }
        val (intervals, matchesMeasures) = measureIntervals(
            gray, width, height, lines, barlines, measures.size, startsWithBarline(symbols),
        )
        val lengths = measures.filter { m -> m.count { isTimed(symbols[it]) } > 1 }
            .map { measureLength(symbols, it) }
            .sortedBy { it.toDouble() }
        val typicalLength = if (lengths.isEmpty()) null else lengths[lengths.size / 2]
        val rests = ArrayList<Triple<Int, Int, Pair<Double, Double>?>>()
        val others = HashMap<Int, List<Int>>()
        for ((measureNo, measure) in measures.withIndex()) {
            val restIndex = fullMeasureRest(symbols, measure, typicalLength) ?: continue
            val rest = symbols[restIndex]
            var bounds = measureBounds(measureNo, symbolX(rest), intervals, matchesMeasures)
            if (bounds != null) bounds = contentStart(symbols, measure, bounds.first, lines) to bounds.second
            rests.add(Triple(measureNo, restIndex, bounds))
            others[restIndex] = measure.filter { it != restIndex && (symbols[it].rhythm.startsWith("rest") || symbols[it].rhythm.startsWith("chord")) }
        }
        val allBounds = rests.map { it.third }
        val readable = rests.filter { (_, _, bounds) ->
            bounds != null && (matchesMeasures || allBounds.count { it == bounds } == 1)
        }
        val numberReadings = read(session, readable.map { (_, _, b) ->
            cropAt(gray, width, height, (b!!.first + b.second) / 2, lines)
        })
        val numbers = HashMap<Int, Int>()
        for (k in readable.indices) {
            val reading = numberReadings[k]
            if (reading.count != null && reading.probabilityCount >= MIN_PROBABILITY) numbers[readable[k].second] = reading.count!!
        }
        val dropped = HashSet<Int>()
        for ((_, restIndex, _) in rests) {
            var number = numbers[restIndex]
            if (number == null || number < 1) {
                if (isMultirest(symbols[restIndex].rhythm)) number = 1 else continue
            }
            dropped.addAll(others[restIndex] ?: emptyList())
            val rest = symbols[restIndex]
            if (number == 1) {
                symbols[restIndex] = rest.copy(rhythm = "measureRest", pitch = HomrVocabulary.NONOTE, lift = HomrVocabulary.NONOTE, articulation = HomrVocabulary.NONOTE, slur = HomrVocabulary.NONOTE)
            } else {
                symbols[restIndex] = rest.copy(rhythm = "rest_${number}m")
            }
        }
        return symbols.filterIndexed { i, _ -> i !in dropped }
    }
}
