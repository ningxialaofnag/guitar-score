/*
 * Kotlin port of homr 1.0.0 staff_parsing.py (parse_staff_image, _assign_parts,
 * _measure_rests_like, parse_staffs) on top of the prepared staff image, the
 * transformer decoder and number recognition.
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.GrayImage

typealias HomrPointToInput = (Double, Double) -> Pair<Double, Double>

object HomrStaffParser {
    private fun layoutOf(row: HomrMultiStaff): List<Boolean> = row.staffs.map { it.isGrandStaff }

    private fun slotsInLayout(row: List<Boolean>, layout: List<Boolean>): List<Int>? {
        val matches = ArrayList<List<Int>>()
        fun choose(start: Int, chosen: MutableList<Int>) {
            if (chosen.size == row.size) {
                matches.add(chosen.toList())
                return
            }
            val need = row.size - chosen.size
            for (i in start..layout.size - need) {
                if (layout[i] == row[chosen.size]) {
                    chosen.add(i)
                    choose(i + 1, chosen)
                    chosen.removeAt(chosen.size - 1)
                }
            }
        }
        choose(0, ArrayList())
        return if (matches.size == 1) matches[0] else null
    }

    private fun assignParts(staffs: List<HomrMultiStaff>): List<List<Int>>? {
        val layouts = staffs.map { layoutOf(it) }.toSet()
        val largest = layouts.maxByOrNull { it.size }!!
        if (layouts.any { it.size == largest.size && it != largest }) return null
        val result = ArrayList<List<Int>>()
        for (row in staffs) {
            val slots = slotsInLayout(layoutOf(row), largest) ?: return null
            result.add(slots)
        }
        return result
    }

    private fun leadingSigns(symbols: List<HomrEncodedSymbol>, prefixes: List<String>): List<HomrEncodedSymbol> {
        val result = ArrayList<HomrEncodedSymbol>()
        for (symbol in symbols) {
            if (symbol.rhythm.startsWith("note") || symbol.rhythm.startsWith("rest") ||
                symbol.rhythm.startsWith("measureRest") || "barline" in symbol.rhythm
            ) break
            val matches = prefixes.any { symbol.rhythm.startsWith(it) }
            if (matches) {
                if (result.isNotEmpty() && prefixes.any { result.last().rhythm.startsWith(it) }) {
                    if (result.last().rhythm.startsWith("clef") || symbol.rhythm.startsWith("clef")) {
                        result.add(HomrEncodedSymbol("chord"))
                    }
                }
                result.add(symbol)
            }
        }
        return result
    }

    private fun measureRestsLike(
        symbols: List<HomrEncodedSymbol>,
        isGrandStaff: Boolean,
        clefs: List<HomrEncodedSymbol>?,
    ): List<HomrEncodedSymbol> {
        val positions = if (isGrandStaff) listOf("upper", "lower") else listOf("upper")
        val result = ArrayList<HomrEncodedSymbol>()
        if (clefs != null) result.addAll(clefs)
        result.addAll(leadingSigns(symbols, listOf("keySignature", "timeSignature")).filter { it.rhythm != "chord" })
        var inMeasure = false
        for (symbol in symbols) {
            if ((symbol.rhythm.startsWith("note") || symbol.rhythm.startsWith("rest")) && !inMeasure) {
                for ((i, position) in positions.withIndex()) {
                    if (i > 0) result.add(HomrEncodedSymbol("chord"))
                    result.add(HomrEncodedSymbol("measureRest", position = position))
                }
                inMeasure = true
            } else if ("barline" in symbol.rhythm || "repeat" in symbol.rhythm) {
                result.add(HomrEncodedSymbol(symbol.rhythm))
                inMeasure = false
            }
        }
        return result
    }

    /** Approximate half extent (in staff units) for a symbol kind, for click-to-locate boxes. */
    private fun halfExtent(rhythm: String): Pair<Double, Double> = when {
        rhythm.startsWith("measureRest") || rhythm.endsWith("m") -> 1.5 to 1.0
        rhythm.startsWith("note") || rhythm.startsWith("rest") -> 1.1 to 2.0
        rhythm.startsWith("clef") -> 1.5 to 2.5
        rhythm.startsWith("keySignature") -> 1.0 to 2.0
        rhythm.startsWith("timeSignature") -> 1.2 to 2.0
        rhythm == "barline" || rhythm.contains("barline") || rhythm.startsWith("repeat") -> 0.4 to 2.5
        rhythm.startsWith("octaveShift") -> 2.0 to 0.8
        rhythm.startsWith("dynamic") -> 1.5 to 0.8
        else -> 1.0 to 1.0
    }

    private fun symbolCenter(symbol: HomrEncodedSymbol): HomrPoint? {
        val c = symbol.coordinates ?: return null
        if (symbol.rhythm.startsWith("chord")) return null
        if (c.first.isNaN() || c.second.isNaN()) return null
        return HomrPoint(c.first.toDouble(), c.second.toDouble())
    }

    /**
     * parse_staff_image: prepare the staff image, run the transformer, read number
     * symbols and map every symbol center back to the page (and optionally input image).
     */
    fun parseStaffImage(
        index: Int,
        staff: HomrStaff,
        image: GrayImage,
        regions: HomrStaffRegions,
        transformer: HomrStaffToScore,
        numberSession: HomrOnnxSession?,
        pageToInput: HomrPointToInput = { x, y -> x to y },
        onPrepared: ((Int, HomrPreparedStaff) -> Unit)? = null,
        onStage: ((Int, String, GrayImage) -> Unit)? = null,
        isCancelled: (() -> Boolean)? = null,
        inheritedClef: String? = null,
    ): List<HomrEncodedSymbol> {
        if (isCancelled?.invoke() == true) throw HomrRecognitionCancelledException()
        val prepared = HomrStaffParsing.prepareStaffImage(staff, image, regions) { name, img ->
            onStage?.invoke(index, name, img)
        }
        onPrepared?.invoke(index, prepared)
        var result = transformer.predict(prepared.image, isCancelled)
        if (!prepared.staff.isGrandStaff) {
            result = result.filter { HomrVocabulary.isUpperOrHasNoPosition(it.position) }
        }
        result = HomrNumberRecognition.readNumbers(
            numberSession, prepared.image.pixels, prepared.image.width, prepared.image.height,
            result, prepared.staff,
        )
        // 第 35 批：解码器的 attention 位置对个别音符有几十像素偏差，用检测到的符头中心
        // 校正（只作为新字段 noteheadCenter，不改 coordinates/imageCoordinates/对 homr 的对照）。
        val aligned = if (prepared.staff.isGrandStaff) {
            HomrNoteheadAlignment.Result(emptyMap(), inheritedClef)
        } else {
            HomrNoteheadAlignment.align(
                result, prepared.staff.getNotes(), inheritedClef, prepared.staff.averageUnitSize,
            )
        }
        return result.mapIndexed { index, symbol ->
            val noteheadInput = aligned.centers[index]?.let { nh ->
                val page = prepared.mapping.toPage(nh.x, nh.y)
                val input = pageToInput(page.x, page.y)
                input.first.toFloat() to input.second.toFloat()
            }
            val center = symbolCenter(symbol)
            if (center == null) {
                if (noteheadInput == null) symbol else symbol.copy(noteheadCenter = noteheadInput)
            }
            else {
                val pagePoint = prepared.mapping.toPage(center.x, center.y)
                val inputPoint = pageToInput(pagePoint.x, pagePoint.y)
                val unit = prepared.staff.getAt(center.x)?.averageUnitSize ?: prepared.staff.averageUnitSize
                val (halfW, halfH) = halfExtent(symbol.rhythm)
                val corners = listOf(
                    center.x - halfW * unit to center.y - halfH * unit,
                    center.x + halfW * unit to center.y - halfH * unit,
                    center.x - halfW * unit to center.y + halfH * unit,
                    center.x + halfW * unit to center.y + halfH * unit,
                ).map { (sx, sy) ->
                    val page = prepared.mapping.toPage(sx, sy)
                    pageToInput(page.x, page.y)
                }
                val left = corners.minOf { it.first }.toFloat()
                val right = corners.maxOf { it.first }.toFloat()
                val top = corners.minOf { it.second }.toFloat()
                val bottom = corners.maxOf { it.second }.toFloat()
                symbol.copy(
                    imageCoordinates = inputPoint.first.toFloat() to inputPoint.second.toFloat(),
                    imageBox = HomrImageBox(left, top, right, bottom),
                    noteheadCenter = noteheadInput,
                )
            }
        }
    }

    /**
     * parse_staffs: parse every voice of every system, clean up the token stream and
     * return one token list per voice/part (same order as homr).
     */
    fun parseStaffs(
        multiStaffsIn: List<HomrMultiStaff>,
        image: GrayImage,
        transformer: HomrStaffToScore,
        numberSession: HomrOnnxSession?,
        selectedStaff: Int = -1,
        pageToInput: HomrPointToInput = { x, y -> x to y },
        onPrepared: ((Int, HomrPreparedStaff) -> Unit)? = null,
        onStage: ((Int, String, GrayImage) -> Unit)? = null,
        isCancelled: (() -> Boolean)? = null,
        onStaffProgress: ((Int, Int) -> Unit)? = null,
        /** 诊断用：每识别完一个 staff 的原始 token（cleanup 前），供与官方逐 staff 对照。 */
        onParsedStaff: ((Int, List<HomrEncodedSymbol>) -> Unit)? = null,
        /**
         * 第 37 批：保留和弦内同音同位置的重复音符（多声部同度）。默认 false 与 homr
         * 的 remove_duplicated_symbols 行为一致；产品路径由 HomrPipeline 开启。
         */
        keepDuplicatePitchNotes: Boolean = false,
    ): List<List<HomrEncodedSymbol>> {
        var multiStaffs = multiStaffsIn
        var parts = multiStaffs.map { row -> row.staffs.indices.toList() }
        if (multiStaffs.map { it.staffs.size }.toSet().size > 1) {
            val assigned = assignParts(multiStaffs)
            if (assigned == null) {
                multiStaffs = multiStaffs.flatMap { it.breakApart() }
                parts = multiStaffs.map { listOf(0) }
            } else {
                parts = assigned
            }
        }
        val numberOfVoices = multiStaffs.maxOf { it.staffs.size }
        val layout = multiStaffs.first { it.staffs.size == numberOfVoices }.let { layoutOf(it) }
        var i = 0
        val results = HashMap<Pair<Int, Int>, List<HomrEncodedSymbol>>()
        // 第 35 批：符头位置校正需要该谱表开头生效的谱号；homr 只在第一个谱表输出谱号，
        // 后面的谱表沿用上一谱表的最后一个谱号。按 voice 记录，给下一个谱表继承。
        val voiceClefs = HashMap<Int, String?>()
        val regions = HomrStaffRegions(multiStaffs)
        val totalStaffs = multiStaffs.indices.sumOf { staffIndex ->
            val row = multiStaffs[staffIndex]
            parts[staffIndex].count { voice ->
                voice in 0 until numberOfVoices && (selectedStaff < 0 || staffIndex == selectedStaff) &&
                    row.staffs.getOrNull(parts[staffIndex].indexOf(voice)) != null
            }
        }
        for (voice in 0 until numberOfVoices) {
            for ((staffIndex, row) in multiStaffs.withIndex()) {
                if (voice !in parts[staffIndex]) continue
                if (selectedStaff >= 0 && staffIndex != selectedStaff) {
                    i++
                    continue
                }
                if (isCancelled?.invoke() == true) throw HomrRecognitionCancelledException()
                val staff = row.staffs[parts[staffIndex].indexOf(voice)]
                val resultStaff = parseStaffImage(
                    i, staff, image, regions, transformer, numberSession, pageToInput, onPrepared, onStage,
                    isCancelled, inheritedClef = voiceClefs[voice],
                )
                i++
                onStaffProgress?.invoke(i, totalStaffs)
                if (isCancelled?.invoke() == true) throw HomrRecognitionCancelledException()
                onParsedStaff?.invoke(i - 1, resultStaff)
                if (resultStaff.isEmpty()) continue
                resultStaff.lastOrNull { it.rhythm.startsWith("clef_") }?.let { voiceClefs[voice] = it.rhythm }
                results[staffIndex to voice] = resultStaff
            }
        }
        val voices = ArrayList<List<HomrEncodedSymbol>>()
        for (voice in 0 until numberOfVoices) {
            val resultForVoice = ArrayList<HomrEncodedSymbol>()
            for ((staffIndex, slots) in parts.withIndex()) {
                var symbols: List<HomrEncodedSymbol>? = results[staffIndex to voice]
                val shown = slots.mapNotNull { results[staffIndex to it] }
                if (voice !in slots && shown.isNotEmpty()) {
                    val sortedKeys = results.keys.sortedWith(compareBy({ it.first }, { it.second }))
                    val clefKey = sortedKeys.firstOrNull { it.second == voice }
                    val clefs = clefKey?.let { leadingSigns(results[it]!!, listOf("clef")) }
                    symbols = measureRestsLike(shown[0], layout[voice], clefs)
                }
                if (symbols == null) continue
                resultForVoice.addAll(symbols)
                resultForVoice.add(HomrEncodedSymbol("newline"))
            }
            voices.add(HomrSymbolCleanup.cleanUpVoice(resultForVoice, keepDuplicateNotes = keepDuplicatePitchNotes))
        }
        return voices
    }
}
