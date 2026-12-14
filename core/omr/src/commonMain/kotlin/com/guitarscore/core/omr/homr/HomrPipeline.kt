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

class HomrPipelineSessions(
    val segnet: HomrOnnxSession,
    val encoder: HomrOnnxSession,
    val decoder: HomrOnnxSession,
    val staffRelations: HomrOnnxSession,
    val staffPieces: HomrOnnxSession,
    val numbers: HomrOnnxSession? = null,
)

class HomrRecognitionResult(
    val musicXml: String,
    val voices: List<List<HomrEncodedSymbol>>,
    val staffCount: Int,
    val systemStaffCounts: List<Int>,
    val width: Int,
    val height: Int,
)

class HomrNoStaffDetectedException(message: String) : RuntimeException(message)

class HomrPipeline(
    private val sessions: HomrPipelineSessions,
    private val vocab: HomrVocabularyMaps = HomrVocabularyMaps(),
    private val transformerMaxSeqLen: Int = HomrTransformerConfig.MAX_SEQ_LEN,
) {
    fun recognizePage(
        rgb: HomrRgbImage,
        title: String = "",
        inheritedTimes: List<HomrTimeSignature?>? = null,
        largePage: Boolean? = null,
        onPreparedStaff: ((Int, HomrPreparedStaff) -> Unit)? = null,
        onStaffStage: ((Int, String, GrayImage) -> Unit)? = null,
        onStaffsDetected: ((List<HomrStaff>) -> Unit)? = null,
    ): HomrRecognitionResult {
        // load_and_preprocess_predictions
        val autocrop = HomrAutocrop.autocropWithOffset(rgb)
        val resizedRgb = HomrResize.resizeToTargetWidth(autocrop.image)
        val gray = HomrGrayscale.fromRgb(resizedRgb)
        val preprocessed = HomrClahe.apply(gray)
        val segnet = HomrSegnet(sessions.segnet)
        val masks = segnet.run(preprocessed)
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
        )
        val xml = generateHomrMusicXml(
            HomrXmlGeneratorArguments(largePage = largePage), voices, title, inheritedTimes,
        )
        return HomrRecognitionResult(
            musicXml = xml,
            voices = voices,
            staffCount = staffs.size,
            systemStaffCounts = multiStaffs.map { it.staffs.size },
            width = width,
            height = height,
        )
    }
}
