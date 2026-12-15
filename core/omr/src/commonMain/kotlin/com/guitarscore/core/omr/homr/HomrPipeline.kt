/*
 * End-to-end homr 1.0.0 page pipeline (Kotlin port): RGB page -> autocrop ->
 * resize/CLAHE -> segnet -> symbol detection -> staff detection/relations ->
 * system repair -> transformer + number recognition -> MusicXML.
 *
 * Original orchestration code in the AGPL homr package; the individual stages
 * are ports of homr (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.GrayImage
import com.guitarscore.core.omr.OmrCircledNumbers
import com.guitarscore.core.omr.OmrCircledStringNumber
import com.guitarscore.core.omr.OmrDeskewer
import com.guitarscore.core.omr.OmrFingering
import com.guitarscore.core.omr.OmrFingeringDetector
import com.guitarscore.core.omr.OmrRightHandFingering
import com.guitarscore.core.omr.OmrRightHandFingeringDetector
import com.guitarscore.core.omr.OmrUncircledFinger
import com.guitarscore.core.omr.OmrUncircledFingerDetector
import com.guitarscore.core.omr.PageLayout
import com.guitarscore.core.omr.PixelRect
import com.guitarscore.core.omr.detectPageLayout
import com.guitarscore.core.omr.notationOnlyPage
import com.guitarscore.core.omr.StaffKind
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

class HomrPipelineSessions(
    val segnet: HomrOnnxSession,
    val encoder: HomrOnnxSession,
    val decoder: HomrOnnxSession,
    val staffRelations: HomrOnnxSession,
    val staffPieces: HomrOnnxSession,
    val numbers: HomrOnnxSession? = null,
)

/**
 * A detected handwritten fingering circle linked to a recognized token (candidate only).
 *
 * [noteId] is the generated MusicXML note id of the matched token (same id as
 * `MusicXmlScoreParser`), so the proofreading page can adopt the candidate onto one
 * concrete event. It is null when the token produced no generated note.
 */
data class HomrFingeringMatch(
    val voiceIndex: Int,
    val tokenIndex: Int,
    val finger: Int,
    val confidence: Double,
    val centerX: Double,
    val centerY: Double,
    val radius: Double,
    val noteId: String? = null,
)

/**
 * A detected circled string number (⑤/⑥) linked to a recognized token (candidate only).
 *
 * 5–6 cannot be left-hand fingers, so the circle can only be a string number (ADR-013).
 * [noteId]: see [HomrFingeringMatch.noteId].
 */
data class HomrStringNumberMatch(
    val voiceIndex: Int,
    val tokenIndex: Int,
    val stringNumber: Int,
    val confidence: Double,
    val centerX: Double,
    val centerY: Double,
    val radius: Double,
    val noteId: String? = null,
)

/**
 * A detected right-hand fingering letter linked to a recognized note token (candidate only).
 *
 * [noteId]: see [HomrFingeringMatch.noteId].
 */
data class HomrRightHandFingeringMatch(
    val voiceIndex: Int,
    val tokenIndex: Int,
    val letter: String,
    val confidence: Double,
    val centerX: Double,
    val centerY: Double,
    val noteId: String? = null,
)

/**
 * An uncircled left-hand finger digit (0–4) linked to a recognized note token (candidate only).
 *
 * 出版谱用未圈 0–4 标左手手指（ADR-013/016）；[noteId]: see [HomrFingeringMatch.noteId].
 */
data class HomrUncircledFingerMatch(
    val voiceIndex: Int,
    val tokenIndex: Int,
    val finger: Int,
    val confidence: Double,
    val centerX: Double,
    val centerY: Double,
    val noteId: String? = null,
)

class HomrRecognitionResult(
    val musicXml: String,
    val voices: List<List<HomrEncodedSymbol>>,
    val staffCount: Int,
    val systemStaffCounts: List<Int>,
    val width: Int,
    val height: Int,
    /** Handwritten fingering candidates from OmrFingeringDetector (never auto-applied to notes). */
    val fingerings: List<OmrFingering> = emptyList(),
    val fingeringMatches: List<HomrFingeringMatch> = emptyList(),
    /** Circled string numbers ⑤/⑥ from the same detector scan (never auto-applied). */
    val circledStringNumbers: List<OmrCircledStringNumber> = emptyList(),
    val stringNumberMatches: List<HomrStringNumberMatch> = emptyList(),
    /** Right-hand p/i/m/a candidates from OmrRightHandFingeringDetector (never auto-applied). */
    val rightHandFingerings: List<OmrRightHandFingering> = emptyList(),
    val rightHandFingeringMatches: List<HomrRightHandFingeringMatch> = emptyList(),
    /** Uncircled left-hand digits 0–4 from OmrUncircledFingerDetector (never auto-applied). */
    val uncircledFingers: List<OmrUncircledFinger> = emptyList(),
    val uncircledFingerMatches: List<HomrUncircledFingerMatch> = emptyList(),
    /** Maps generated MusicXML note_ids back to recognized tokens (P3 bboxes). */
    val generatedNotes: List<HomrGeneratedNote> = emptyList(),
)

class HomrNoStaffDetectedException(message: String) : RuntimeException(message)

class HomrPipeline(
    private val sessions: HomrPipelineSessions,
    private val vocab: HomrVocabularyMaps = HomrVocabularyMaps(),
    private val transformerMaxSeqLen: Int = HomrTransformerConfig.MAX_SEQ_LEN,
    private val fingeringDetector: OmrFingeringDetector? = OmrFingeringDetector(),
    private val rightHandFingeringDetector: OmrRightHandFingeringDetector? = OmrRightHandFingeringDetector(),
    private val uncircledFingerDetector: OmrUncircledFingerDetector? = OmrUncircledFingerDetector(),
    /**
     * P3: whiten non-notation (TAB/UNKNOWN) system bands with the existing layout
     * detector before CLAHE/segnet. TAB is never recognized; it is only generated by
     * the fingering algorithm. Off by default to keep homr-generated parity.
     */
    private val skipTabSystems: Boolean = false,
    /**
     * P3 guitar rule: old guitar editions often print a plain G2 clef and still expect
     * sounding pitch an octave below written pitch. Treat plain G2 as 8vb; explicit
     * G2 8vb/8va tokens are left alone.
     *
     * Off by default so generic homr parity and the 20-page reference corpus (which
     * includes a non-guitar plain-G2 sample) are unaffected. The iOS/Android app entry
     * points enable it; the CLI exposes `--guitar-8vb` for guitar scans.
     */
    private val assumeGuitarOctaveClef: Boolean = false,
) {
    fun recognizePage(
        rgb: HomrRgbImage,
        title: String = "",
        inheritedTimes: List<HomrTimeSignature?>? = null,
        largePage: Boolean? = null,
        onPreparedStaff: ((Int, HomrPreparedStaff) -> Unit)? = null,
        onStaffStage: ((Int, String, GrayImage) -> Unit)? = null,
        onStaffsDetected: ((List<HomrStaff>) -> Unit)? = null,
        isCancelled: (() -> Boolean)? = null,
        onProgress: ((String) -> Unit)? = null,
    ): HomrRecognitionResult {
        fun checkCancelled() {
            if (isCancelled?.invoke() == true) throw HomrRecognitionCancelledException()
        }
        checkCancelled()
        // load_and_preprocess_predictions
        onProgress?.invoke("预处理页面")
        val autocrop = HomrAutocrop.autocropWithOffset(rgb)
        val resizedRgb = HomrResize.resizeToTargetWidth(autocrop.image)
        val rawGray = HomrGrayscale.fromRgb(resizedRgb)
        val gray = if (skipTabSystems) {
            val layout = runCatching { detectPageLayout(rawGray) }.getOrNull()
            if (layout != null && layout.systems.any { it.kind != StaffKind.NOTATION }) notationOnlyPage(rawGray, layout) else rawGray
        } else rawGray
        val preprocessed = HomrClahe.apply(gray)
        checkCancelled()
        onProgress?.invoke("分割谱表与符号")
        val segnet = HomrSegnet(sessions.segnet)
        val masks = segnet.run(preprocessed)
        checkCancelled()
        val predictions = HomrInputPredictions.fromMasks(preprocessed, masks)
        val width = predictions.width
        val height = predictions.height

        // main: predictions.staff = make_lines_stronger(predictions.staff, (1, 2))
        val strongStaff = homrMakeLinesStronger(predictions.staff.pixels, width, height, 1, 2)
        val staffMask = GrayImage(width, height, strongStaff)

        // predict_symbols
        val noteheadMask = predictions.notehead.pixels
        val symbolsMask = predictions.symbols.pixels
        val stemsMask = predictions.stemsRests.pixels
        val clefsMask = predictions.clefsKeys.pixels
        val noteheads = createBoundingEllipses(noteheadMask, width, height, minSize = Pair(4, 4))
        val staffFragments = HomrStaffDetection.breakWideFragments(
            HomrContours.createRotatedBoundingBoxes(
                strongStaff, width, height, skipMerging = true, minSize = Pair(5, 1), maxSize = Pair(10000, 100),
            ),
        )
        val clefsKeys = HomrContours.createRotatedBoundingBoxes(
            clefsMask, width, height, minSize = Pair(20, 40), maxSize = Pair(1000, 1000),
        )
        val stemsRests = HomrContours.createRotatedBoundingBoxes(stemsMask, width, height)
        val barLineImg = HomrBarLineDetection.prepareBarLineImage(stemsMask, width, height)
        val barLines = HomrContours.createRotatedBoundingBoxes(
            barLineImg, width, height, skipMerging = true, minSize = Pair(1, 5),
        )
        val noteheadsWithStems = HomrNoteDetection.combineNoteheadsWithStems(noteheads, stemsRests)
        val averageNoteHeadHeight = if (noteheadsWithStems.isNotEmpty()) {
            homrMedian(noteheadsWithStems.map { it.notehead.height })
        } else {
            HomrStaffDetection.estimateUnitSizeFromClefs(staffFragments, clefsKeys)
                ?: throw HomrNoStaffDetectedException("No noteheads or clefs found")
        }
        val allNoteheads = noteheadsWithStems.map { it.notehead }
        val allStems = noteheadsWithStems.mapNotNull { it.stem }
        val barLinesOrRests = barLines.filter {
            !it.isOverlappingWithAnyEllipse(allNoteheads) && !it.isOverlappingWithAny(allStems)
        }
        val barLineBoxes = HomrBarLineDetection.detectBarLines(barLinesOrRests, averageNoteHeadHeight)
        val staffs = HomrStaffDetection.detectStaff(
            strongStaff, width, height, staffFragments, clefsKeys, barLineBoxes, symbolsMask,
        )
        if (staffs.isEmpty()) throw HomrNoStaffDetectedException("No staffs found")
        checkCancelled()
        onProgress?.invoke("检测到 ${staffs.size} 个谱表，识别音符")
        HomrBarLineDetection.addBarLinesToStaffs(staffs, barLineBoxes)
        HomrNoteDetection.addNotesToStaffs(staffs, noteheadsWithStems, noteheadMask, width, height)
        onStaffsDetected?.invoke(staffs)

        // group_staffs
        val piecesModel = HomrStaffRelations.PiecesModel(sessions.staffPieces)
        val verticalModel = HomrStaffRelations.VerticalModel(sessions.staffRelations)
        val joined = HomrStaffRelations.joinPiecesWithModel(predictions, staffs, piecesModel)
        val pageInputs = HomrStaffRelations.pageInputs(predictions, joined)
        val probabilities = verticalModel.predict(pageInputs.crops)
        var multiStaffs = HomrStaffRelations.groupStaffs(joined, pageInputs.pairs, probabilities)
        multiStaffs = HomrSystemRepair.repairSystems(multiStaffs)

        // parse_staffs
        val transformer = HomrStaffToScore(sessions.encoder, sessions.decoder, vocab, transformerMaxSeqLen)
        val preW = predictions.width
        val preH = predictions.height
        val cropW = autocrop.image.width
        val cropH = autocrop.image.height
        val scaleX = preW.toDouble() / cropW.toDouble()
        val scaleY = preH.toDouble() / cropH.toDouble()
        val pageToInput: HomrPointToInput = { x, y ->
            (x / scaleX + autocrop.left) to (y / scaleY + autocrop.top)
        }
        val voices = HomrStaffParser.parseStaffs(
            multiStaffs, preprocessed, transformer, sessions.numbers,
            selectedStaff = -1, pageToInput = pageToInput, onPrepared = onPreparedStaff, onStage = onStaffStage,
            isCancelled = isCancelled,
            onStaffProgress = { done, total -> onProgress?.invoke("识别音符 $done/$total") },
        )
        checkCancelled()
        onProgress?.invoke("生成 MusicXML")
        val document = generateHomrMusicXmlDocument(
            HomrXmlGeneratorArguments(largePage = largePage), voices, title, inheritedTimes,
            normalizeClefOctaves = true,
            assumeGuitarOctaveClef = assumeGuitarOctaveClef,
        )
        val xml = document.xml
        // P3: handwritten fingering circles stay candidate-only; never mutate the
        // automatic note tokens or rhythm/pitch fields.
        val detector = fingeringDetector
        val rightHandDetector = rightHandFingeringDetector
        val digitDetector = uncircledFingerDetector
        val originalGray = if (detector != null || rightHandDetector != null || digitDetector != null) {
            HomrGrayscale.fromRgb(rgb)
        } else null
        val fingeringCandidates = originalGray?.let {
            detectFingeringCandidates(it, detector, rightHandDetector, digitDetector)
        }
        val fingerings = fingeringCandidates?.fingerings ?: emptyList()
        val circledStringNumbers = fingeringCandidates?.stringNumbers ?: emptyList()
        val rightHandFingerings = fingeringCandidates?.rightHandFingerings ?: emptyList()
        val uncircledFingers = fingeringCandidates?.uncircledFingers ?: emptyList()
        val fingeringLayout = fingeringCandidates?.layout
        // Token → generated note id. The MusicXML builder keeps the exact same symbol
        // instances that parseStaffs returned, so identity finds the generated note even when
        // two tokens carry equal text fields.
        fun generatedNoteId(voiceIndex: Int, tokenIndex: Int): String? {
            val symbol = voices.getOrNull(voiceIndex)?.getOrNull(tokenIndex) ?: return null
            return document.notes.firstOrNull { it.symbol === symbol }?.noteId
        }
        val noteTokens = ArrayList<Pair<Int, Int>>()
        val noteCenters = ArrayList<Pair<Float, Float>>()
        for ((vi, voice) in voices.withIndex()) for ((ti, sym) in voice.withIndex()) {
            if (!sym.rhythm.startsWith("note") && !sym.rhythm.startsWith("rest")) continue
            val c = sym.imageCoordinates ?: continue
            noteTokens.add(vi to ti)
            noteCenters.add(c)
        }
        val matches = fingerings.mapNotNull { f ->
            var best = -1
            var bestD = Double.MAX_VALUE
            for (i in noteCenters.indices) {
                val dx = noteCenters[i].first - f.centerX
                val dy = noteCenters[i].second - f.centerY
                val d2 = dx * dx + dy * dy
                if (d2 < bestD) { bestD = d2; best = i }
            }
            val limit = maxOf(4.0 * f.radius, 80.0)
            if (best >= 0 && bestD <= limit * limit) {
                val (voiceIndex, tokenIndex) = noteTokens[best]
                HomrFingeringMatch(
                    voiceIndex, tokenIndex, f.finger, f.confidence, f.centerX, f.centerY, f.radius,
                    noteId = generatedNoteId(voiceIndex, tokenIndex),
                )
            } else null
        }
        val stringNumberMatches = circledStringNumbers.mapNotNull { f ->
            var best = -1
            var bestD = Double.MAX_VALUE
            for (i in noteCenters.indices) {
                val dx = noteCenters[i].first - f.centerX
                val dy = noteCenters[i].second - f.centerY
                val d2 = dx * dx + dy * dy
                if (d2 < bestD) { bestD = d2; best = i }
            }
            val limit = maxOf(4.0 * f.radius, 80.0)
            if (best >= 0 && bestD <= limit * limit) {
                val (voiceIndex, tokenIndex) = noteTokens[best]
                HomrStringNumberMatch(
                    voiceIndex, tokenIndex, f.stringNumber, f.confidence, f.centerX, f.centerY, f.radius,
                    noteId = generatedNoteId(voiceIndex, tokenIndex),
                )
            } else null
        }
        val pimaTokens = ArrayList<Pair<Int, Int>>()
        val pimaCenters = ArrayList<Pair<Float, Float>>()
        for ((vi, voice) in voices.withIndex()) for ((ti, sym) in voice.withIndex()) {
            if (!sym.rhythm.startsWith("note")) continue
            val c = sym.imageCoordinates ?: continue
            pimaTokens.add(vi to ti)
            pimaCenters.add(c)
        }
        val rightHandMatches = rightHandFingerings.mapNotNull { f ->
            val pitch = fingeringLayout?.systems?.getOrNull(f.systemIndex ?: -1)?.linePitchPx ?: 12.0
            var best = -1
            var bestDx = Double.MAX_VALUE
            var bestDy = Double.MAX_VALUE
            for (i in pimaCenters.indices) {
                val dx = kotlin.math.abs(pimaCenters[i].first - f.centerX)
                if (dx > 2.5 * pitch) continue
                val dy = kotlin.math.abs(pimaCenters[i].second - f.centerY)
                if (dy > 8.0 * pitch) continue
                if (dx < bestDx || (dx == bestDx && dy < bestDy)) {
                    best = i
                    bestDx = dx
                    bestDy = dy
                }
            }
            if (best >= 0) {
                val (voiceIndex, tokenIndex) = pimaTokens[best]
                HomrRightHandFingeringMatch(
                    voiceIndex, tokenIndex, f.letter, f.confidence, f.centerX, f.centerY,
                    noteId = generatedNoteId(voiceIndex, tokenIndex),
                )
            } else null
        }
        // 指法数字是和弦内竖排的：先按 (part, 小节, start) 把音符分组，再按纵向顺序
        // 一一配对（第 32 批，ADR-019）。旧逻辑逐个候选取最近音符，会把整列数字都
        // 挂到最高的那个音上。
        val fingerNotes = ArrayList<HomrFingerNote>()
        for ((vi, voice) in voices.withIndex()) for ((ti, sym) in voice.withIndex()) {
            if (!sym.rhythm.startsWith("note")) continue
            val c = sym.imageCoordinates ?: continue
            val generated = document.notes.firstOrNull { it.symbol === sym } ?: continue
            fingerNotes += HomrFingerNote(
                voiceIndex = vi,
                tokenIndex = ti,
                noteId = generated.noteId,
                partIndex = generated.partIndex,
                measureIndex = generated.measureIndex,
                start = generated.start,
                x = c.first.toDouble(),
                y = c.second.toDouble(),
            )
        }
        val uncircledAssignments = HomrFingerMatcher.match(uncircledFingers, fingerNotes) { f ->
            fingeringLayout?.systems?.getOrNull(f.systemIndex ?: -1)?.linePitchPx ?: 12.0
        }
        val uncircledMatches = uncircledAssignments.map { a ->
            val f = uncircledFingers[a.candidateIndex]
            val n = fingerNotes[a.noteIndex]
            HomrUncircledFingerMatch(
                n.voiceIndex, n.tokenIndex, f.finger, f.confidence, f.centerX, f.centerY,
                noteId = n.noteId,
            )
        }
        return HomrRecognitionResult(
            musicXml = xml,
            voices = voices,
            staffCount = staffs.size,
            systemStaffCounts = multiStaffs.map { it.staffs.size },
            width = width,
            height = height,
            fingerings = fingerings,
            fingeringMatches = matches,
            circledStringNumbers = circledStringNumbers,
            stringNumberMatches = stringNumberMatches,
            rightHandFingerings = rightHandFingerings,
            rightHandFingeringMatches = rightHandMatches,
            uncircledFingers = uncircledFingers,
            uncircledFingerMatches = uncircledMatches,
            generatedNotes = document.notes,
        )
    }
}

/** 手指法候选检测结果：候选坐标均已回到传入原图的坐标系。 */
internal class HomrFingeringCandidates(
    val fingerings: List<OmrFingering>,
    /** 圈内弦号 5–6 候选。 */
    val stringNumbers: List<OmrCircledStringNumber> = emptyList(),
    val rightHandFingerings: List<OmrRightHandFingering>,
    /** 未圈左手数字 0–4 候选（第 29 批）。 */
    val uncircledFingers: List<OmrUncircledFinger> = emptyList(),
    /** 去倾斜图上的版面（系统编号与候选的 `systemIndex` 对应）；切版失败时为 null。 */
    val layout: PageLayout?,
)

/**
 * 在整页原图上找左手圈号与右手字母候选。
 *
 * 斜页上直接对原图做 [detectPageLayout] 会得到 0 个系统（doc12 p0030 原图实测 systems=0，
 * 去倾斜后 7 个），右手字母一个都出不来。这里与 [OmrPageRecognizer] 一样先整页去倾斜，
 * 再做版面与字形检测，最后把候选坐标按同一角度转回原图，供校对页叠加与音符挂接。
 */
internal fun detectFingeringCandidates(
    originalGray: GrayImage,
    fingeringDetector: OmrFingeringDetector?,
    rightHandDetector: OmrRightHandFingeringDetector?,
    uncircledDetector: OmrUncircledFingerDetector? = null,
): HomrFingeringCandidates {
    if (fingeringDetector == null && rightHandDetector == null && uncircledDetector == null) {
        return HomrFingeringCandidates(
            fingerings = emptyList(),
            stringNumbers = emptyList(),
            rightHandFingerings = emptyList(),
            layout = null,
        )
    }
    val deskew = runCatching { OmrDeskewer().deskew(originalGray) }.getOrNull()
    val detectionGray = deskew?.image ?: originalGray
    val layout = runCatching { detectPageLayout(detectionGray) }.getOrNull()
    val detectedCircled = if (fingeringDetector != null) {
        runCatching { fingeringDetector.detectCircled(detectionGray, layout) }
            .getOrDefault(OmrCircledNumbers(emptyList(), emptyList()))
    } else OmrCircledNumbers(emptyList(), emptyList())
    val detectedFingerings = detectedCircled.fingerings
    val detectedStringNumbers = detectedCircled.stringNumbers
    val detectedRightHand = if (rightHandDetector != null && layout != null) {
        runCatching { rightHandDetector.detect(detectionGray, layout) }.getOrDefault(emptyList())
    } else emptyList()
    val detectedUncircled = if (uncircledDetector != null && layout != null) {
        runCatching { uncircledDetector.detect(detectionGray, layout) }.getOrDefault(emptyList())
    } else emptyList()
    val mapping = deskew?.takeIf { it.applied }?.let {
        DeskewMapping(it.estimate.angleDegrees, originalGray.width, originalGray.height)
    }
    val fingerings = if (mapping != null) {
        detectedFingerings.map { f ->
            val (x, y) = mapping.point(f.centerX, f.centerY)
            f.copy(centerX = x, centerY = y, bbox = mapping.rect(f.bbox))
        }
    } else detectedFingerings
    val stringNumbers = if (mapping != null) {
        detectedStringNumbers.map { f ->
            val (x, y) = mapping.point(f.centerX, f.centerY)
            f.copy(centerX = x, centerY = y, bbox = mapping.rect(f.bbox))
        }
    } else detectedStringNumbers
    val rightHandFingerings = if (mapping != null) {
        detectedRightHand.map { f ->
            val (x, y) = mapping.point(f.centerX, f.centerY)
            f.copy(centerX = x, centerY = y, bbox = mapping.rect(f.bbox))
        }
    } else detectedRightHand
    val uncircledFingers = if (mapping != null) {
        detectedUncircled.map { f ->
            val (x, y) = mapping.point(f.centerX, f.centerY)
            f.copy(centerX = x, centerY = y, bbox = mapping.rect(f.bbox))
        }
    } else detectedUncircled
    return HomrFingeringCandidates(fingerings, stringNumbers, rightHandFingerings, uncircledFingers, layout)
}

/**
 * 去倾斜图 → 原图坐标的映射。与 [OmrDeskewer.deskew] 里 `rotate(image, -angle)` 互逆：
 * 若去倾斜把原图旋转了 -angle，则候选坐标要按 +angle 绕同一中心转回去。
 */
private class DeskewMapping(angleDegrees: Double, private val width: Int, private val height: Int) {
    private val cosA = cos(angleDegrees * PI / 180.0)
    private val sinA = sin(angleDegrees * PI / 180.0)
    private val cx = (width - 1) / 2.0
    private val cy = (height - 1) / 2.0

    fun point(x: Double, y: Double): Pair<Double, Double> {
        val dx = x - cx
        val dy = y - cy
        return (cx + dx * cosA - dy * sinA) to (cy + dx * sinA + dy * cosA)
    }

    fun rect(bbox: PixelRect): PixelRect {
        val corners = listOf(
            point(bbox.left.toDouble(), bbox.top.toDouble()),
            point(bbox.right.toDouble(), bbox.top.toDouble()),
            point(bbox.left.toDouble(), bbox.bottom.toDouble()),
            point(bbox.right.toDouble(), bbox.bottom.toDouble()),
        )
        val left = floor(corners.minOf { it.first }).toInt().coerceIn(0, width)
        val top = floor(corners.minOf { it.second }).toInt().coerceIn(0, height)
        val right = kotlin.math.ceil(corners.maxOf { it.first }).toInt().coerceIn(0, width)
        val bottom = kotlin.math.ceil(corners.maxOf { it.second }).toInt().coerceIn(0, height)
        return PixelRect(left, top, right, bottom)
    }
}
