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
import com.guitarscore.core.omr.OmrFingerNoteColumn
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
import com.guitarscore.core.omr.tabOnlyPage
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
    /** 生成 MusicXML 时自动修复的记录（幽灵声部删除 / 三连音重排）。 */
    val autoRepairs: List<HomrAutoRepairItem> = emptyList(),
    /** 关闭自动修复时的原始 MusicXML；没有自动修复时为空。 */
    val musicXmlBeforeAutoRepair: String? = null,
    /** 原始 MusicXML 的 token 映射，供校对页「撤销自动修复」后重新挂 bbox。 */
    val generatedNotesBeforeAutoRepair: List<HomrGeneratedNote> = emptyList(),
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
     * P3: whiten TAB system bands with the existing layout detector before CLAHE/segnet.
     * TAB is never recognized; it is only generated by the fingering algorithm. Off by
     * default to keep homr-generated parity.
     */
    val skipTabSystems: Boolean = false,
    /**
     * 只在 [skipTabSystems] 打开时有意义：把 UNKNOWN 系统带也一并涂白（旧行为）。
     * 默认 false——UNKNOWN 组多是缺线的真五线谱，涂白会整段丢音（10 页真实老扫描实测
     * F1 0.9978→0.751）；homr 自己能读出它们。TAB 系统无论如何都会被涂白。
     */
    val skipUnknownSystems: Boolean = false,
    /**
     * P3 guitar rule: old guitar editions often print a plain G2 clef and still expect
     * sounding pitch an octave below written pitch. Treat plain G2 as 8vb; explicit
     * G2 8vb/8va tokens are left alone.
     *
     * Off by default so generic homr parity and the 20-page reference corpus (which
     * includes a non-guitar plain-G2 sample) are unaffected. The iOS/Android app entry
     * points enable it; the CLI exposes `--guitar-8vb` for guitar scans.
     */
    val assumeGuitarOctaveClef: Boolean = false,
    /**
     * 第 37 批：多声部同度（两个声部同一音高、同一时刻）在谱面上是两个符头，homr 的
     * remove_duplicated_symbols 会把和弦内同音同位置的重复 note token 丢掉，GAPS 20 页
     * 因此少 82 音。开启后保留重复 note token（休止符仍去重）；默认开启，homr 参考对照
     * 测试显式关闭。
     */
    val keepDuplicatePitchNotes: Boolean = true,
    /**
     * R207 第四步：把谱号八度折进音高并去掉 clef-octave-change（App 输出口径，默认 true），
     * 或保留原版的 raw 语义（官方 homr 1.0.0 行为，false）。纯原版等价对照必须 false。
     * 只有 [assumeGuitarOctaveClef] 为 true 且本项为 true 时才追加普通 G2→8vb 的吉他规则。
     */
    val normalizeClefOctaves: Boolean = true,
    /**
     * R207 第四步：MusicXML 生成后的自动修复（幽灵声部删除 / 三连音重排）。默认全开保持
     * App 现有行为；官方 homr 1.0.0 的 `generate_xml` 没有这个 pass，纯原版等价对照必须
     * 传入全 false 的 [HomrAutoRepairOptions]（见 [officialReference]）。
     */
    val autoRepair: HomrAutoRepairOptions = HomrAutoRepairOptions(),
) {
    companion object {
        /**
         * 纯原版等价配置（只用于测试/对照）：不带任何吉他规则、TAB/版面预筛、重复音保留、
         * 谱号八度归一或自动修复。App 入口继续用构造器默认值（现有行为不变）。
         */
        fun officialReference(sessions: HomrPipelineSessions): HomrPipeline = HomrPipeline(
            sessions,
            skipTabSystems = false,
            skipUnknownSystems = false,
            assumeGuitarOctaveClef = false,
            keepDuplicatePitchNotes = false,
            normalizeClefOctaves = false,
            autoRepair = HomrAutoRepairOptions(deleteGhostVoices = false, rearrangeTriplets = false),
        )
    }

    fun recognizePage(
        rgb: HomrRgbImage,
        title: String = "",
        inheritedTimes: List<HomrTimeSignature?>? = null,
        largePage: Boolean? = null,
        onPreparedStaff: ((Int, HomrPreparedStaff) -> Unit)? = null,
        onStaffStage: ((Int, String, GrayImage) -> Unit)? = null,
        onStaffsDetected: ((List<HomrStaff>) -> Unit)? = null,
        onParsedStaff: ((Int, List<HomrEncodedSymbol>) -> Unit)? = null,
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
            if (layout != null && layout.systems.any { it.kind != StaffKind.NOTATION }) {
                if (skipUnknownSystems) notationOnlyPage(rawGray, layout) else tabOnlyPage(rawGray, layout)
            } else rawGray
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
            onParsedStaff = onParsedStaff,
            isCancelled = isCancelled,
            onStaffProgress = { done, total -> onProgress?.invoke("识别音符 $done/$total") },
            keepDuplicatePitchNotes = keepDuplicatePitchNotes,
        )
        checkCancelled()
        onProgress?.invoke("生成 MusicXML")
        val generatorArgs = HomrXmlGeneratorArguments(largePage = largePage)
        val document = generateHomrMusicXmlDocument(
            generatorArgs, voices, title, inheritedTimes,
            normalizeClefOctaves = normalizeClefOctaves,
            assumeGuitarOctaveClef = assumeGuitarOctaveClef,
            autoRepair = autoRepair,
        )
        // 同一份识别结果同时保留「自动修复前」的 XML：校对页要能查看/撤销修复。
        val rawDocument = if (document.autoRepairs.isNotEmpty()) {
            generateHomrMusicXmlDocument(
                generatorArgs, voices, title, inheritedTimes,
                normalizeClefOctaves = normalizeClefOctaves,
                assumeGuitarOctaveClef = assumeGuitarOctaveClef,
                autoRepair = HomrAutoRepairOptions(
                    deleteGhostVoices = false,
                    rearrangeTriplets = false,
                ),
            )
        } else {
            null
        }
        val xml = document.xml
        // P3: handwritten fingering circles stay candidate-only; never mutate the
        // automatic note tokens or rhythm/pitch fields.
        val detector = fingeringDetector
        val rightHandDetector = rightHandFingeringDetector
        val digitDetector = uncircledFingerDetector
        val originalGray = if (detector != null || rightHandDetector != null || digitDetector != null) {
            HomrGrayscale.fromRgb(rgb)
        } else null
        // 指法数字/字母是和弦内竖排的：先按 (part, 小节, start) 把音符分组，再按纵向顺序
        // 一一配对（第 32 批未圈数字 U，第 33 批推广到圈号 L/S 与右手字母 R）。旧逻辑逐个
        // 候选取最近音符，会把整列数字/字母都挂到最高的那个音上。
        val fingerNotes = ArrayList<HomrFingerNote>()
        for ((vi, voice) in voices.withIndex()) for ((ti, sym) in voice.withIndex()) {
            if (!sym.rhythm.startsWith("note")) continue
            // 第 35 批：优先用检测到的符头中心——解码器 attention 的 x 对个别音符会偏
            // 几十像素，曾把 GAPS g07 的指法挂到相邻音甚至下一小节（见 HomrNoteheadAlignment）。
            val c = sym.noteheadCenter ?: sym.imageCoordinates ?: continue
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
        // 第 34 批：未圈数字的相邻字形过滤（小节号/页码/速度文字）对「直接排在音符列上方」
        // 的候选放行——密集十六分音符的指法横向也紧挨着，只能靠位置区分。音符列用识别出的
        // 音符中心（原图坐标），detectFingeringCandidates 里去倾斜时会转到检测图坐标。
        val fingerNoteColumns = fingerNotes.map { OmrFingerNoteColumn(it.x, it.y) }
        val fingeringCandidates = originalGray?.let {
            detectFingeringCandidates(it, detector, rightHandDetector, digitDetector, fingerNoteColumns)
        }
        val fingerings = fingeringCandidates?.fingerings ?: emptyList()
        val circledStringNumbers = fingeringCandidates?.stringNumbers ?: emptyList()
        val rightHandFingerings = fingeringCandidates?.rightHandFingerings ?: emptyList()
        val uncircledFingers = fingeringCandidates?.uncircledFingers ?: emptyList()
        val fingeringLayout = fingeringCandidates?.layout
        fun linePitchOfSystem(index: Int?): Double =
            fingeringLayout?.systems?.getOrNull(index ?: -1)?.linePitchPx ?: 12.0
        // 第 39 批：同一 onset 组内按符头 x 拆音符列，孤立/错 onset 的音符不再把整列指法
        // 抢走。容差用整页系统中位线距，四个通道共用同一套分组。
        val pageLinePitch = fingeringLayout?.systems?.map { it.linePitchPx }
            ?.filter { it > 0.0 }?.takeIf { it.isNotEmpty() }
            ?.let { homrMedian(it) } ?: 12.0
        val fingerColumnTolerancePx = pageLinePitch * HomrFingerMatcher.COLUMN_TOLERANCE_PITCHES

        val fingeringAssignments = HomrFingerMatcher.match(
            fingerings.map { HomrFingerPoint(it.centerX, it.centerY, linePitchOfSystem(it.systemIndex)) },
            fingerNotes,
            columnTolerancePx = fingerColumnTolerancePx,
        )
        val matches = fingeringAssignments.map { a ->
            val f = fingerings[a.candidateIndex]
            val n = fingerNotes[a.noteIndex]
            HomrFingeringMatch(
                n.voiceIndex, n.tokenIndex, f.finger, f.confidence, f.centerX, f.centerY, f.radius,
                noteId = n.noteId,
            )
        }
        val stringNumberAssignments = HomrFingerMatcher.match(
            circledStringNumbers.map {
                HomrFingerPoint(it.centerX, it.centerY, linePitchOfSystem(it.systemIndex))
            },
            fingerNotes,
            columnTolerancePx = fingerColumnTolerancePx,
        )
        val stringNumberMatches = stringNumberAssignments.map { a ->
            val f = circledStringNumbers[a.candidateIndex]
            val n = fingerNotes[a.noteIndex]
            HomrStringNumberMatch(
                n.voiceIndex, n.tokenIndex, f.stringNumber, f.confidence, f.centerX, f.centerY, f.radius,
                noteId = n.noteId,
            )
        }
        val rightHandAssignments = HomrFingerMatcher.match(
            rightHandFingerings.map {
                HomrFingerPoint(it.centerX, it.centerY, linePitchOfSystem(it.systemIndex))
            },
            fingerNotes,
            columnTolerancePx = fingerColumnTolerancePx,
        )
        val rightHandMatches = rightHandAssignments.map { a ->
            val f = rightHandFingerings[a.candidateIndex]
            val n = fingerNotes[a.noteIndex]
            HomrRightHandFingeringMatch(
                n.voiceIndex, n.tokenIndex, f.letter, f.confidence, f.centerX, f.centerY,
                noteId = n.noteId,
            )
        }
        val uncircledAssignments = HomrFingerMatcher.match(
            uncircledFingers,
            fingerNotes,
            { f -> linePitchOfSystem(f.systemIndex) },
            fingerColumnTolerancePx,
        )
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
            autoRepairs = document.autoRepairs,
            musicXmlBeforeAutoRepair = rawDocument?.xml,
            generatedNotesBeforeAutoRepair = rawDocument?.notes.orEmpty(),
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
    noteColumns: List<OmrFingerNoteColumn> = emptyList(),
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
    val mapping = deskew?.takeIf { it.applied }?.let {
        DeskewMapping(it.estimate.angleDegrees, originalGray.width, originalGray.height)
    }
    // 第 34 批：音符列在检测图坐标里交给未圈数字检测器做相邻字形过滤的例外判断。
    val detectionNoteColumns = if (mapping != null) {
        noteColumns.map { col ->
            val (x, y) = mapping.toDetection(col.x, col.y)
            OmrFingerNoteColumn(x, y)
        }
    } else noteColumns
    val detectedUncircled = if (uncircledDetector != null && layout != null) {
        runCatching { uncircledDetector.detect(detectionGray, layout, detectionNoteColumns) }
            .getOrDefault(emptyList())
    } else emptyList()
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

    /** 原图坐标 → 去倾斜后的检测图坐标（[point] 的逆变换）。 */
    fun toDetection(x: Double, y: Double): Pair<Double, Double> {
        val dx = x - cx
        val dy = y - cy
        return (cx + dx * cosA + dy * sinA) to (cy - dx * sinA + dy * cosA)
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
