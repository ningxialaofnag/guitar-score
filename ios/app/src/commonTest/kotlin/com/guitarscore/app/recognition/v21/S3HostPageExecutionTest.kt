package com.guitarscore.app.recognition.v21

import com.guitarscore.core.recognition.PreprocessOutcome
import com.guitarscore.core.recognition.ValidationContext
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineAttributes
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Tie
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.identify.IdentifyFailureKind
import com.guitarscore.core.recognition.identify.IdentifyOutcome
import com.guitarscore.core.recognition.identify.IdentifyTrace
import com.guitarscore.core.recognition.page.PageManifestJson
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.Sha256
import com.guitarscore.core.recognition.validate.RuleCarry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private val S3_BASE_ATTRS = LineAttributes(
    Clef("G", 2, 0),
    KeySignature(0, "major"),
    TimeSignature(4, 4),
)

private fun s3Crop(index: Int): GrayPage =
    GrayPage(24, 12, ByteArray(288) { ((it * (7 + index) + index) % 251).toByte() })

private fun s3Page(
    pageIndex: Int = 0,
    systemCount: Int = 2,
    quality: String = "pass",
    noStaff: Boolean = false,
): S1RealPageOutput {
    val pageId = "p${pageIndex.toString().padStart(3, '0')}"
    val crops = List(systemCount) { s3Crop(it) }
    val systems = crops.mapIndexed { i, crop ->
        val systemId = "$pageId-s${(i + 1).toString().padStart(2, '0')}"
        ManifestSystem(
            systemId = systemId,
            order = i + 1,
            bboxInPage = BBox(0.0, 0.0, crop.width.toDouble(), crop.height.toDouble()),
            cropRef = "$systemId.png",
            cropSha256 = Sha256.hex(GrayPng.encode(crop)),
            cropSizePx = listOf(crop.width, crop.height),
            transform = Transform(0.0, 0.0, 1.0, 1.0, 0.0),
            lineSpacingPx = 4.0,
        )
    }
    val manifest = PageManifest(
        pageIndex = pageIndex,
        pageId = pageId,
        preprocessVersion = "s3-runner-test",
        renderDpi = 600.0,
        source = SourceInfo("a".repeat(64), 1200, 1600, null),
        systems = systems,
        noStaff = noStaff,
        quality = PageQuality(quality, emptyList()),
        warnings = emptyList(),
        stageVersions = emptyList(),
    )
    return s3WithManifest(
        S1RealPageOutput(
            outcome = PreprocessOutcome(manifest, emptyMap(), emptyMap()),
            manifestJson = "",
            manifestSha256 = "",
            sourceByteBasis = S1SourceByteBasis.ORIGINAL_PAGE_FILE,
            s1ElapsedMs = 3,
        ),
        manifest,
    ).let { page ->
        page.copy(
            outcome = page.outcome.copy(
                crops = systems.mapIndexed { i, system -> system.systemId to crops[i] }.toMap(),
                cropPngs = systems.mapIndexed { i, system -> system.systemId to GrayPng.encode(crops[i]) }.toMap(),
            ),
        )
    }
}

private fun s3WithManifest(page: S1RealPageOutput, manifest: PageManifest): S1RealPageOutput {
    val json = PageManifestJson.encode(manifest)
    val typed = PageManifestJson.parse(json)
    require(PageManifestJson.encode(typed) == json)
    return page.copy(
        outcome = page.outcome.copy(manifest = typed),
        manifestJson = json,
        manifestSha256 = Sha256.hex(json.encodeToByteArray()),
    )
}

private fun s3Note(
    id: String,
    onset: String,
    tie: Tie? = null,
) = RecognitionEvent(
    id = id, kind = "note", step = "C", alter = 0, octave = 4,
    duration = "1", type = "quarter", dots = 0, rest = false, grace = false,
    voice = "v1", staff = 1, onset = onset, tie = tie, slur = null, tuplet = null,
    notehead = null, fingerLeft = null, fingerRight = null, tech = null,
    bbox = BBox(0.1, 0.1, 0.2, 0.2), confidence = 0.9,
)

private fun s3Measure(number: Int, headTieStop: Boolean = false, tailTieStart: Boolean = false) =
    RecognitionMeasure(
        number = number,
        barlineEnd = "single",
        attributes = null,
        events = (0..3).map { i ->
            s3Note(
                "e${number}_$i",
                "$i",
                when {
                    i == 0 && headTieStop -> Tie(start = false, stop = true)
                    i == 3 && tailTieStart -> Tie(start = true, stop = false)
                    else -> null
                },
            )
        },
        texts = emptyList(),
        unknownSymbols = emptyList(),
        warnings = emptyList(),
    )

private fun s3Line(
    page: S1RealPageOutput,
    systemIndex: Int = 0,
    measureNumbers: List<Int> = listOf(1),
    attrs: LineAttributes = S3_BASE_ATTRS,
    headTieStop: Boolean = false,
    tailTieStart: Boolean = false,
): LineResult {
    val system = page.outcome.manifest.systems[systemIndex]
    return LineResult(
        systemId = system.systemId,
        cropSha256 = system.cropSha256,
        modelId = "scripted-model",
        modelVersion = null,
        promptVersion = "scripted-prompt",
        clef = attrs.clef,
        key = attrs.key,
        time = attrs.time,
        measures = measureNumbers.mapIndexed { i, number ->
            s3Measure(
                number,
                headTieStop = headTieStop && i == 0,
                tailTieStart = tailTieStart && i == measureNumbers.lastIndex,
            )
        },
        uncertainties = emptyList(),
    )
}

private fun s3Completed(page: S1RealPageOutput, lines: List<LineResult>): S2HostPageRun.Completed {
    require(lines.size == page.outcome.manifest.systems.size)
    val systems = page.outcome.manifest.systems.mapIndexed { i, system ->
        S2HostRecognizedSystem(
            systemId = system.systemId,
            order = system.order,
            cropSha256 = system.cropSha256,
            inherited = null,
            outcome = IdentifyOutcome(
                result = lines[i],
                trace = IdentifyTrace(emptyList(), emptyList(), 0, 0, 0, accepted = true),
            ),
            calls = emptyList(),
        )
    }
    return S2HostPageRun.Completed(
        pageIndex = page.outcome.manifest.pageIndex,
        pageId = page.outcome.manifest.pageId,
        manifestSha256 = page.manifestSha256,
        systems = systems,
    )
}

private fun s3SeedLine(
    expectedStartMeasure: Int = 1,
    previousLineEndAttributes: LineAttributes? = null,
    isFinalLine: Boolean = true,
    initialAttributes: LineAttributes = S3_BASE_ATTRS,
) = S3HostLineSeed(
    expectedStartMeasure = expectedStartMeasure,
    initialAttributes = initialAttributes,
    previousLineEndAttributes = previousLineEndAttributes,
    isFinalLine = isFinalLine,
)

private fun s3StartSeed(vararg lines: S3HostLineSeed) =
    S3HostPageSeed(S3HostPageStart.SequenceStart, lines.toList())

private fun s3BlockedReason(run: S3HostPageRun): S3HostBlockReason =
    assertIs<S3HostPageRun.Blocked>(run).reason

class S3HostPageExecutionTest {
    @Test
    fun twoSystemsUseExplicitSeedsAndOnlyPreviousOutcomeCarry() {
        val page = s3Page(systemCount = 2)
        val firstLine = s3Line(page, 0, listOf(1), tailTieStart = true)
        val secondLine = s3Line(page, 1, listOf(2), headTieStop = true)
        val seed = s3StartSeed(
            s3SeedLine(1, isFinalLine = false),
            s3SeedLine(2, previousLineEndAttributes = S3_BASE_ATTRS, isFinalLine = true),
        )

        val run = assertIs<S3HostPageRun.Completed>(
            S3HostPageExecutor.validatePage(page, s3Completed(page, listOf(firstLine, secondLine)), seed),
        )

        assertEquals(0, run.pageIndex)
        assertEquals("p000", run.pageId)
        assertEquals(page.manifestSha256, run.manifestSha256)
        assertEquals(2, run.lines.size)
        assertEquals(
            ValidationContext(0, 1, S3_BASE_ATTRS, null),
            run.lines[0].validation,
        )
        assertEquals(
            ValidationContext(0, 2, S3_BASE_ATTRS, S3_BASE_ATTRS),
            run.lines[1].validation,
        )
        assertEquals(RuleCarry(), run.lines[0].incomingCarry)
        assertEquals(1, run.lines[0].outcome.carry.openTies.size)
        assertEquals(run.lines[0].outcome.carry, run.lines[1].incomingCarry)
        assertEquals(emptyList(), run.lines.flatMap { it.violations })
        assertEquals(RuleCarry(), run.finalCarry)
        assertNull(run.continuation)
        assertEquals(firstLine, run.lines[0].line)
        assertEquals(secondLine, run.lines[1].line)
    }

    @Test
    fun finalLineWithOpenTieReportsR06AndDoesNotExposeContinuation() {
        val page = s3Page(systemCount = 1)
        val line = s3Line(page, measureNumbers = listOf(1), tailTieStart = true)
        val run = assertIs<S3HostPageRun.Completed>(
            S3HostPageExecutor.validatePage(
                page,
                s3Completed(page, listOf(line)),
                s3StartSeed(s3SeedLine(1, isFinalLine = true)),
            ),
        )

        assertEquals(listOf("R-06"), run.lines.single().violations.map { it.code })
        assertEquals(RuleCarry(), run.finalCarry)
        assertNull(run.continuation)
    }

    @Test
    fun continuationCarriesActualOpenTieToAdjacentPage() {
        val page0 = s3Page(pageIndex = 0, systemCount = 1)
        val page0Line = s3Line(page0, measureNumbers = listOf(1), tailTieStart = true)
        val page0Run = assertIs<S3HostPageRun.Completed>(
            S3HostPageExecutor.validatePage(
                page0,
                s3Completed(page0, listOf(page0Line)),
                s3StartSeed(s3SeedLine(1, isFinalLine = false)),
            ),
        )
        val continuation = assertNotNull(page0Run.continuation)
        assertEquals(page0Run.finalCarry, continuation.carry)
        assertEquals(1, continuation.carry.openTies.size)

        val page1 = s3Page(pageIndex = 1, systemCount = 1)
        val page1Line = s3Line(page1, measureNumbers = listOf(2), headTieStop = true)
        val page1Run = assertIs<S3HostPageRun.Completed>(
            S3HostPageExecutor.validatePage(
                page1,
                s3Completed(page1, listOf(page1Line)),
                S3HostPageSeed(
                    S3HostPageStart.Continue(continuation),
                    listOf(s3SeedLine(2, previousLineEndAttributes = S3_BASE_ATTRS, isFinalLine = true)),
                ),
            ),
        )

        assertEquals(page0Run.finalCarry, page1Run.lines.single().incomingCarry)
        assertEquals(emptyList(), page1Run.lines.single().violations)
        assertEquals(RuleCarry(), page1Run.finalCarry)
        assertNull(page1Run.continuation)
    }

    @Test
    fun verifiedEmptyCarryStillRequiresTheActualContinuationToken() {
        val page0 = s3Page(pageIndex = 0, systemCount = 1)
        val page0Line = s3Line(page0, measureNumbers = listOf(1))
        val page0Run = assertIs<S3HostPageRun.Completed>(
            S3HostPageExecutor.validatePage(
                page0,
                s3Completed(page0, listOf(page0Line)),
                s3StartSeed(s3SeedLine(1, isFinalLine = false)),
            ),
        )
        val continuation = assertNotNull(page0Run.continuation)
        assertEquals(RuleCarry(), continuation.carry)

        val page1 = s3Page(pageIndex = 1, systemCount = 1)
        val page1Line = s3Line(page1, measureNumbers = listOf(2))
        val page1Run = assertIs<S3HostPageRun.Completed>(
            S3HostPageExecutor.validatePage(
                page1,
                s3Completed(page1, listOf(page1Line)),
                S3HostPageSeed(
                    S3HostPageStart.Continue(continuation),
                    listOf(s3SeedLine(2, previousLineEndAttributes = S3_BASE_ATTRS, isFinalLine = true)),
                ),
            ),
        )

        assertEquals(RuleCarry(), page1Run.lines.single().incomingCarry)
        assertEquals(emptyList(), page1Run.lines.single().violations)
    }

    @Test
    fun continuationCannotSkipAPageOrArriveWithoutPreviousAttributes() {
        val page0 = s3Page(pageIndex = 0, systemCount = 1)
        val page0Run = assertIs<S3HostPageRun.Completed>(
            S3HostPageExecutor.validatePage(
                page0,
                s3Completed(page0, listOf(s3Line(page0, measureNumbers = listOf(1)))),
                s3StartSeed(s3SeedLine(1, isFinalLine = false)),
            ),
        )
        val continuation = assertNotNull(page0Run.continuation)

        val page2 = s3Page(pageIndex = 2, systemCount = 1)
        val skipRun = S3HostPageExecutor.validatePage(
            page2,
            s3Completed(page2, listOf(s3Line(page2, measureNumbers = listOf(3)))),
            S3HostPageSeed(
                S3HostPageStart.Continue(continuation),
                listOf(s3SeedLine(3, previousLineEndAttributes = S3_BASE_ATTRS, isFinalLine = true)),
            ),
        )
        assertEquals(S3HostBlockReason.SEED_SEQUENCE_INVALID, s3BlockedReason(skipRun))

        val page1 = s3Page(pageIndex = 1, systemCount = 1)
        val noPreviousRun = S3HostPageExecutor.validatePage(
            page1,
            s3Completed(page1, listOf(s3Line(page1, measureNumbers = listOf(2)))),
            S3HostPageSeed(
                S3HostPageStart.Continue(continuation),
                listOf(s3SeedLine(2, previousLineEndAttributes = null, isFinalLine = true)),
            ),
        )
        assertEquals(S3HostBlockReason.SEED_SEQUENCE_INVALID, s3BlockedReason(noPreviousRun))
    }

    @Test
    fun explicitSequenceStartCanKeepKnownPreviousAttributesForDiagnostics() {
        val page = s3Page(systemCount = 1)
        val previous = LineAttributes(
            Clef("C", 3, 0),
            KeySignature(-2, "major"),
            TimeSignature(3, 4),
        )
        val run = assertIs<S3HostPageRun.Completed>(
            S3HostPageExecutor.validatePage(
                page,
                s3Completed(page, listOf(s3Line(page))),
                s3StartSeed(s3SeedLine(1, previousLineEndAttributes = previous)),
            ),
        )
        assertEquals(previous, run.lines.single().validation.previousLineEndAttributes)
        assertEquals(S3_BASE_ATTRS, run.lines.single().validation.initialAttributes)
        assertEquals(emptyList(), run.lines.single().violations)
    }

    @Test
    fun lineSeedCountAndStructuralInvariantsAreCheckedBeforeValidation() {
        val page = s3Page(systemCount = 2)
        val s2 = s3Completed(page, listOf(s3Line(page, 0, listOf(1)), s3Line(page, 1, listOf(2))))

        val wrongCount = S3HostPageExecutor.validatePage(
            page, s2, s3StartSeed(s3SeedLine(1, isFinalLine = true)),
        )
        assertEquals(S3HostBlockReason.SEED_COUNT_MISMATCH, s3BlockedReason(wrongCount))

        val oneSystemPage = s3Page(systemCount = 1)
        val negativeStart = S3HostPageExecutor.validatePage(
            oneSystemPage,
            s3Completed(oneSystemPage, listOf(s3Line(oneSystemPage))),
            s3StartSeed(s3SeedLine(-1)),
        )
        assertEquals(S3HostBlockReason.SEED_LINE_INVALID, s3BlockedReason(negativeStart))

        val earlyFinal = S3HostPageExecutor.validatePage(
            page, s2,
            s3StartSeed(
                s3SeedLine(1, isFinalLine = true),
                s3SeedLine(2, previousLineEndAttributes = S3_BASE_ATTRS, isFinalLine = true),
            ),
        )
        assertEquals(S3HostBlockReason.SEED_LINE_INVALID, s3BlockedReason(earlyFinal))

        val missingSecondPrevious = S3HostPageExecutor.validatePage(
            page, s2,
            s3StartSeed(
                s3SeedLine(1, isFinalLine = false),
                s3SeedLine(2, previousLineEndAttributes = null, isFinalLine = true),
            ),
        )
        assertEquals(S3HostBlockReason.SEED_LINE_INVALID, s3BlockedReason(missingSecondPrevious))
    }

    @Test
    fun nextLineSeedIsNeverDerivedFromPreviousCandidateMeasureCount() {
        val page = s3Page(systemCount = 2)
        val lines = listOf(s3Line(page, 0, listOf(1, 2)), s3Line(page, 1, listOf(3)))
        val s2 = s3Completed(page, lines)
        // 宿主明确说下一个物理系统从第 4 小节开始；不能因上一候选只有两个小节
        // 就把它擅改为 3。候选从 3 开始是模型错误，应留作 R-02 红点由后续流程处理。
        val run = assertIs<S3HostPageRun.Completed>(
            S3HostPageExecutor.validatePage(
                page, s2,
                s3StartSeed(
                    s3SeedLine(1, isFinalLine = false),
                    s3SeedLine(4, previousLineEndAttributes = S3_BASE_ATTRS, isFinalLine = true),
                ),
            ),
        )
        assertEquals(emptyList(), run.lines[0].violations)
        val r02 = run.lines[1].violations.single { it.code == "R-02" }
        assertEquals("4", r02.evidence.expected)
        assertEquals("3", r02.evidence.actual)
        assertEquals(4, run.lines[1].validation.expectedStartMeasure)
    }

    @Test
    fun nonCompletedS2CannotEnterS3() {
        val page = s3Page(systemCount = 1)
        val line = s3Line(page)
        val failure = S2HostSystemFailure(
            systemId = line.systemId,
            kind = IdentifyFailureKind.TRANSPORT_ERROR,
            message = "scripted failure",
            trace = IdentifyTrace(emptyList(), emptyList(), 0, 0, 0, accepted = false),
            calls = emptyList(),
        )
        val failed = S2HostPageRun.Failed(
            pageIndex = page.outcome.manifest.pageIndex,
            pageId = page.outcome.manifest.pageId,
            manifestSha256 = page.manifestSha256,
            completedBeforeFailure = emptyList(),
            failure = failure,
        )
        val run = S3HostPageExecutor.validatePage(
            page, failed, s3StartSeed(s3SeedLine(1)),
        )
        assertEquals(S3HostBlockReason.S2_NOT_COMPLETED, s3BlockedReason(run))
    }

    @Test
    fun pageIdentityAndManifestHashMustMatchBetweenS1AndS2() {
        val page = s3Page(systemCount = 1)
        val s2 = s3Completed(page, listOf(s3Line(page)))
        val seed = s3StartSeed(s3SeedLine(1))
        val badCases = listOf(
            s2.copy(pageIndex = 1),
            s2.copy(pageId = "p009"),
            s2.copy(manifestSha256 = "f".repeat(64)),
        )
        for (bad in badCases) {
            assertEquals(
                S3HostBlockReason.PAGE_IDENTITY_MISMATCH,
                s3BlockedReason(S3HostPageExecutor.validatePage(page, bad, seed)),
            )
        }
    }

    @Test
    fun everySystemIdOrderCropAndFinalLineBindingIsChecked() {
        val page = s3Page(systemCount = 2)
        val lines = listOf(s3Line(page, 0, listOf(1)), s3Line(page, 1, listOf(2)))
        val s2 = s3Completed(page, lines)
        val seed = s3StartSeed(
            s3SeedLine(1, isFinalLine = false),
            s3SeedLine(2, previousLineEndAttributes = S3_BASE_ATTRS, isFinalLine = true),
        )
        val first = s2.systems[0]
        val badCases = listOf(
            s2.copy(systems = listOf(first.copy(systemId = "p000-s99"), s2.systems[1])),
            s2.copy(systems = listOf(first.copy(order = 2), s2.systems[1])),
            s2.copy(systems = listOf(first.copy(cropSha256 = "b".repeat(64)), s2.systems[1])),
            s2.copy(systems = listOf(first, s2.systems[1].copy(cropSha256 = "c".repeat(64)))),
            s2.copy(systems = listOf(first)),
        )
        for (bad in badCases) {
            assertEquals(
                S3HostBlockReason.SYSTEM_BINDING_MISMATCH,
                s3BlockedReason(S3HostPageExecutor.validatePage(page, bad, seed)),
            )
        }
    }

    @Test
    fun invalidManifestBytesAndNonEligiblePagesAreBlocked() {
        val page = s3Page(systemCount = 1)
        val line = s3Line(page)
        val s2 = s3Completed(page, listOf(line))
        val seed = s3StartSeed(s3SeedLine(1))

        val badHash = page.copy(manifestSha256 = "0".repeat(64))
        assertEquals(
            S3HostBlockReason.INVALID_MANIFEST,
            s3BlockedReason(S3HostPageExecutor.validatePage(badHash, s2, seed)),
        )

        val nonCanonical = page.copy(manifestJson = " " + page.manifestJson)
        assertEquals(
            S3HostBlockReason.INVALID_MANIFEST,
            s3BlockedReason(S3HostPageExecutor.validatePage(nonCanonical, s2, seed)),
        )

        val skipped = s3Page(systemCount = 1, quality = "skipped", noStaff = true)
        val skippedRun = S3HostPageExecutor.validatePage(
            skipped,
            s3Completed(skipped, listOf(s3Line(skipped))),
            s3StartSeed(s3SeedLine(1)),
        )
        assertEquals(S3HostBlockReason.QUALITY_NOT_PASS, s3BlockedReason(skippedRun))

        val empty = s3Page(systemCount = 0)
        val emptyRun = S3HostPageExecutor.validatePage(
            empty,
            s3Completed(empty, emptyList()),
            S3HostPageSeed(S3HostPageStart.SequenceStart, emptyList()),
        )
        assertEquals(S3HostBlockReason.NO_SYSTEMS, s3BlockedReason(emptyRun))
    }

    @Test
    fun manifestSystemsMustHaveUniqueIdsAndOrderMatchingListPositions() {
        val page = s3Page(systemCount = 2)
        val systems = page.outcome.manifest.systems
        val seed = s3StartSeed(
            s3SeedLine(1, isFinalLine = false),
            s3SeedLine(2, previousLineEndAttributes = S3_BASE_ATTRS, isFinalLine = true),
        )
        val manifests = listOf(
            page.outcome.manifest.copy(systems = listOf(systems[0], systems[0].copy(order = 2))),
            page.outcome.manifest.copy(systems = listOf(systems[0].copy(order = 2), systems[1].copy(order = 1))),
        )
        for (manifest in manifests) {
            val rebound = s3WithManifest(page, manifest)
            val lines = listOf(s3Line(rebound, 0, listOf(1)), s3Line(rebound, 1, listOf(2)))
            val run = S3HostPageExecutor.validatePage(
                rebound,
                s3Completed(rebound, lines),
                seed,
            )
            assertEquals(S3HostBlockReason.INVALID_MANIFEST_SYSTEMS, s3BlockedReason(run))
        }
    }

    @Test
    fun explicitSeedControlsR02AndR13InsteadOfCandidateAttributes() {
        val page = s3Page(systemCount = 1)
        val candidateAttrs = LineAttributes(
            Clef("C", 3, 0),
            KeySignature(2, "major"),
            TimeSignature(3, 4),
        )
        val line = s3Line(page, measureNumbers = listOf(5), attrs = candidateAttrs)
        val run = assertIs<S3HostPageRun.Completed>(
            S3HostPageExecutor.validatePage(
                page,
                s3Completed(page, listOf(line)),
                s3StartSeed(s3SeedLine(1, initialAttributes = S3_BASE_ATTRS)),
            ),
        )
        val codes = run.lines.single().violations.map { it.code }
        val r02 = run.lines.single().violations.single { it.code == "R-02" }
        assertEquals("1", r02.evidence.expected)
        assertEquals("5", r02.evidence.actual)
        assertEquals("R-13", run.lines.single().violations.single { it.code == "R-13" }.code)
        assertEquals(true, "R-02" in codes)
        assertEquals(line, run.lines.single().line)
    }
}
