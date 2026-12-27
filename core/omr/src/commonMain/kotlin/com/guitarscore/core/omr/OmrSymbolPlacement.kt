package com.guitarscore.core.omr

import com.guitarscore.contract.AccidentalDisplay
import kotlin.math.abs

/** 一个已匹配到符头的临时记号（T-0507 后处理：调号/临时记号落位）。 */
data class OmrPlacedAccidental(
    val symbol: OmrClassifiedSymbol,
    val noteBlobId: Int,
    val accidental: AccidentalDisplay,
)

/**
 * 一个系统里作为**调号**使用的变音记号（T-0507 后处理：调号/临时记号落位）。
 *
 * [symbols] 是系统开头、没有匹配到符头的升/降/还原号（按 x 从左到右）。
 * [keyFifths] 是五度圈结论：正 = 升号数、负 = 降号数、0 = 还原号清空调号（或本来无调号）。
 * 无法唯一确定时为 null（同时出现升与降、或数量超过 7 个）；此时
 * [OmrSymbolInterpreter] 的读数会沿用上一个系统的调号，并在 [symbols] 里保留原始证据。
 */
data class OmrKeySignature(
    val systemIndex: Int,
    val keyFifths: Int?,
    val sharps: Int,
    val flats: Int,
    val naturals: Int,
    val symbols: List<OmrClassifiedSymbol>,
) {
    /** 系统开头出现了调号/取消调号的符号（区别于「本系统没印调号，沿用上一个系统」）。 */
    val isExplicit: Boolean get() = symbols.isNotEmpty()
}

/**
 * 符号分类结果与谱面语义的桥接结果（T-0507 后处理：调号/临时记号落位）。
 *
 * - [readings] 每个 NOTATION 系统一份 [OmrSystemReading]（谱号 + 调号）；没有印谱号/调号的
 *   系统沿用上一个系统，第一个系统默认吉他高音谱号 + 无升降号。
 * - [keySignatures] 每个系统的调号证据（包括显式调号、还原号清空、无法判定）。
 * - [accidentals] 已匹配到符头的临时记号；[accidentalsByNoteId] 可直接传给
 *   [OmrNotationReader.read] 的 `accidentals` 参数（键是符头 blob 的 id）。
 * - [classified] 原始分类结果，未丢弃任何候选，便于回溯。
 */
data class OmrNotationSymbolReading(
    val classified: List<OmrClassifiedSymbol>,
    val readings: Map<Int, OmrSystemReading>,
    val keySignatures: Map<Int, OmrKeySignature>,
    val accidentals: List<OmrPlacedAccidental>,
) {
    val accidentalsByNoteId: Map<Int, AccidentalDisplay>
        get() = accidentals.associate { it.noteBlobId to it.accidental }
}

/**
 * 把 [OmrSymbolClassifier] 的**形状类别**落成谱面语义（T-0507 后处理：调号/临时记号落位）。
 *
 * 参考 oemer==0.1.8 `symbol_extraction.gen_sfns` / `get_nearby_note_id`：
 * 1. **临时记号**：形状为升/降/还原的符号，在**同一系统**内找它右侧、横向距离
 *    ≤ [horizontalSearchInPitches] 行距的符头；符头左边缘须落在符号右边缘附近
 *    （允许 [horizontalSearchInPitches] 范围内的重叠），且符号质心须落在符头包围盒
 *    上下各外扩 [verticalSearchInPitches] 行距内。多个符头时取横向最近、再纵向最近；
 *    一个符头匹配多个符号时取最近的一个（其余不参与调号统计）。
 * 2. **调号**：没有匹配到符头的变音记号，且位于本系统第一个符头左侧（或本系统没有符头）
 *    的，算作调号；只统计紧靠系统开头的区域，避免小节中间的漏匹配临时记号污染调号。
 * 3. **调号数值**：只出现升号 → +个数；只出现降号 → -个数；只有还原号 → 0（取消前调）；
 *    升降同时出现、或数量超过 [maxKeySignatureSymbols] → null（不硬猜）。还原号与新的升降号
 *    混排时（调号变更）按新的升降号计数。
 * 4. **系统读数**：谱号取本系统最左侧的 G/F 谱号；G 谱号按 [gClefReading] 解释
 *    （默认 [OmrClef.TREBLE_8VB]，即吉他记谱），F 谱号固定 [OmrClef.BASS]。系统没有谱号
 *    或调号时沿用上一个系统的读数；第一个系统用 [OmrSystemReading] 默认值。
 *
 * 已知限制：
 * - 模型只有 G/F 谱号，没有 C 谱号，中音/次中音谱号会被归到 G/F；此处不另做处理；
 * - 每个系统只取最左侧谱号，系统内换谱号（clef change）不支持；
 * - 调号统计假设「系统开头未匹配符头的变音记号就是调号」，若第一个符头前的临时记号
 *   距符头超过 [horizontalSearchInPitches] 行距会误算进调号，需要靠调用方调参或人工复核；
 * - 临时记号落位只给出匹配到的那个符头；同小节后续同音高（音名 + 八度）的继承与跨小节
 *   恢复由 [OmrNotationReader.read] 展开（传入本类的 accidentalsByNoteId 即可）。
 */
class OmrSymbolInterpreter(
    val gClefReading: OmrClef = OmrClef.TREBLE_8VB,
    val horizontalSearchInPitches: Double = 1.0,
    val verticalSearchInPitches: Double = 0.5,
    val maxKeySignatureSymbols: Int = 7,
) {
    init {
        require(gClefReading == OmrClef.TREBLE || gClefReading == OmrClef.TREBLE_8VB) {
            "G 谱号只能解释为 TREBLE 或 TREBLE_8VB：$gClefReading"
        }
        require(horizontalSearchInPitches > 0.0) {
            "horizontalSearchInPitches 必须为正：$horizontalSearchInPitches"
        }
        require(verticalSearchInPitches >= 0.0) {
            "verticalSearchInPitches 不能为负：$verticalSearchInPitches"
        }
        require(maxKeySignatureSymbols in 0..7) {
            "maxKeySignatureSymbols 须在 0..7：$maxKeySignatureSymbols"
        }
    }

    fun interpret(
        classified: List<OmrClassifiedSymbol>,
        layout: PageLayout,
        noteheads: List<OmrNotehead>,
    ): OmrNotationSymbolReading {
        val placedNotes = noteheads.filter { it.systemIndex != null && it.staffStep != null }
        val bySystem = LinkedHashMap<Int, MutableList<OmrClassifiedSymbol>>()
        for (symbol in classified) {
            val systemIndex = symbol.systemIndex ?: continue
            if (symbol.staffStep == null) continue
            bySystem.getOrPut(systemIndex) { ArrayList() }.add(symbol)
        }

        val accidentals = ArrayList<OmrPlacedAccidental>()
        val keySignatures = LinkedHashMap<Int, OmrKeySignature>()

        for (system in layout.notationSystems()) {
            val pitch = system.linePitchPx
            require(pitch > 0.0) { "系统 #${system.index} 的行距必须为正：$pitch" }
            val symbols = bySystem[system.index].orEmpty()
            val notes = placedNotes.filter { it.systemIndex == system.index }

            data class Match(val symbol: OmrClassifiedSymbol, val note: OmrNotehead, val score: Double)

            val matches = ArrayList<Match>()
            for (symbol in symbols) {
                if (symbol.type.toAccidental() == null) continue
                val note = nearestNote(symbol, notes, pitch)
                if (note != null) {
                    matches += Match(symbol, note, matchScore(symbol, note, pitch))
                }
            }
            // 一个符头只保留最近的记号（避免重影/重复检测造成多个临时记号）。
            val bestByNote = LinkedHashMap<Int, Match>()
            for (match in matches) {
                val noteId = match.note.blob.id
                val current = bestByNote[noteId]
                if (current == null || match.score < current.score) bestByNote[noteId] = match
            }
            val matchedSymbolIds = HashSet<Int>()
            for (match in bestByNote.values) {
                val accidental = match.symbol.type.toAccidental() ?: continue
                matchedSymbolIds += match.symbol.blob.id
                accidentals += OmrPlacedAccidental(match.symbol, match.note.blob.id, accidental)
            }

            val unmatchedSfn = symbols.filter {
                it.type.toAccidental() != null && it.blob.id !in matchedSymbolIds
            }
            val firstNoteLeft = notes.minOfOrNull { it.blob.rect.left }?.toDouble()
            val keySymbols = unmatchedSfn.filter { symbol ->
                firstNoteLeft == null || symbol.blob.rect.left.toDouble() < firstNoteLeft
            }
            val sharps = keySymbols.count { it.type == OmrSymbolType.SHARP }
            val flats = keySymbols.count { it.type == OmrSymbolType.FLAT }
            val naturals = keySymbols.count { it.type == OmrSymbolType.NATURAL }
            val keyFifths = when {
                keySymbols.isEmpty() -> null
                sharps > 0 && flats == 0 && sharps <= maxKeySignatureSymbols -> sharps
                flats > 0 && sharps == 0 && flats <= maxKeySignatureSymbols -> -flats
                sharps == 0 && flats == 0 -> 0
                else -> null
            }
            keySignatures[system.index] = OmrKeySignature(
                systemIndex = system.index,
                keyFifths = keyFifths,
                sharps = sharps,
                flats = flats,
                naturals = naturals,
                symbols = keySymbols.sortedBy { it.blob.rect.left },
            )
        }

        val readings = LinkedHashMap<Int, OmrSystemReading>()
        var clef = OmrSystemReading().clef
        var keyFifths = OmrSystemReading().keyFifths
        for (system in layout.notationSystems()) {
            val symbols = bySystem[system.index].orEmpty()
            val clefSymbol = symbols
                .filter { it.type == OmrSymbolType.G_CLEF || it.type == OmrSymbolType.F_CLEF }
                .minByOrNull { it.blob.rect.left }
            if (clefSymbol != null) {
                clef = when (clefSymbol.type) {
                    OmrSymbolType.G_CLEF -> gClefReading
                    OmrSymbolType.F_CLEF -> OmrClef.BASS
                    else -> clef
                }
            }
            val signature = keySignatures[system.index]
            if (signature != null && signature.isExplicit && signature.keyFifths != null) {
                keyFifths = signature.keyFifths
            }
            readings[system.index] = OmrSystemReading(clef = clef, keyFifths = keyFifths)
        }

        return OmrNotationSymbolReading(classified, readings, keySignatures, accidentals)
    }

    /** 便捷重载：直接传未归属的符头 blob，内部先做 [OmrNoteAssigner] 归属。 */
    fun interpretBlobs(
        classified: List<OmrClassifiedSymbol>,
        layout: PageLayout,
        noteheads: List<OmrBlob>,
    ): OmrNotationSymbolReading = interpret(classified, layout, OmrNoteAssigner().assign(noteheads, layout))

    private fun nearestNote(
        symbol: OmrClassifiedSymbol,
        notes: List<OmrNotehead>,
        pitch: Double,
    ): OmrNotehead? {
        val rect = symbol.blob.rect
        val searchStart = rect.right.toDouble()
        val searchEnd = searchStart + horizontalSearchInPitches * pitch
        val verticalMargin = verticalSearchInPitches * pitch
        var best: OmrNotehead? = null
        var bestScore = Double.MAX_VALUE
        for (note in notes) {
            val nr = note.blob.rect
            if (nr.left < searchStart - 0.5 * pitch) continue
            if (nr.left > searchEnd) continue
            if (symbol.blob.centroidY < nr.top - verticalMargin) continue
            if (symbol.blob.centroidY > nr.bottom + verticalMargin) continue
            val score = matchScore(symbol, note, pitch)
            if (score < bestScore) {
                bestScore = score
                best = note
            }
        }
        return best
    }

    private fun matchScore(symbol: OmrClassifiedSymbol, note: OmrNotehead, pitch: Double): Double {
        val horizontalGap = abs(note.blob.rect.left - symbol.blob.rect.right).toDouble() / pitch
        val verticalGap = abs(note.blob.centroidY - symbol.blob.centroidY) / pitch
        return horizontalGap + verticalGap
    }

    private fun OmrSymbolType.toAccidental(): AccidentalDisplay? = when (this) {
        OmrSymbolType.SHARP -> AccidentalDisplay.SHARP
        OmrSymbolType.FLAT -> AccidentalDisplay.FLAT
        OmrSymbolType.NATURAL -> AccidentalDisplay.NATURAL
        else -> null
    }
}
