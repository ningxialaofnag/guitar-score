package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.AccidentalObservation
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.StageVersion
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.contracts.UnknownSymbol
import com.guitarscore.core.recognition.contracts.Violation
import com.guitarscore.core.recognition.contracts.ViolationEvidence
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.preprocess.GrayPage
import com.guitarscore.core.recognition.preprocess.GrayPng
import com.guitarscore.core.recognition.preprocess.Sha256
import com.guitarscore.core.recognition.validate.R04Subcase
import com.guitarscore.core.recognition.validate.R04ViolationSubcase
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val PW = 200
private const val PH = 100
private val SYS = "p000-s01"

private fun page(): GrayPage = GrayPage(PW, PH, ByteArray(PW * PH) { i -> ((i * 37 + 11) % 251).toByte() })

private fun box(x0: Double, y0: Double, x1: Double, y1: Double) = BBox(x0, y0, x1, y1)

private fun system(cropW: Int = 160, cropH: Int = 80): ManifestSystem {
    val t = Transform(offsetX = 20.0, offsetY = 10.0, scaleX = 1.0, scaleY = 1.0, rotationDeg = 0.0)
    return ManifestSystem(
        systemId = SYS, order = 1, bboxInPage = BBox(20.0, 10.0, 20.0 + cropW, 10.0 + cropH),
        cropRef = "crops/p000-s01.png", cropSha256 = "b".repeat(64),
        cropSizePx = listOf(cropW, cropH), transform = t, lineSpacingPx = 10.0,
    )
}

private fun manifest(sys: ManifestSystem = system(), pageIndex: Int = 0): PageManifest = PageManifest(
    pageIndex = pageIndex, pageId = "p" + pageIndex.toString().padStart(3, '0'), preprocessVersion = "test",
    renderDpi = 600.0, source = SourceInfo("c".repeat(64), PW, PH, 600.0),
    systems = listOf(sys), noStaff = false, quality = PageQuality("pass", emptyList()),
    warnings = emptyList(), stageVersions = listOf(StageVersion("test", "1", null)),
)

private fun ev(id: String, bbox: BBox, confidence: Double = 0.95) = RecognitionEvent(
    id = id, kind = "note", step = "C", alter = 0, octave = 4,
    duration = null, type = null, dots = 0, rest = false, grace = false,
    voice = "v1", staff = 1, onset = null, tie = null, slur = null, tuplet = null,
    notehead = null, fingerLeft = null, fingerRight = null, tech = null,
    bbox = bbox, confidence = confidence,
)

private fun measure(
    number: Int,
    events: List<RecognitionEvent>,
    unknown: List<UnknownSymbol> = emptyList(),
) = RecognitionMeasure(
    number = number, barlineEnd = "single", attributes = null, events = events,
    texts = emptyList(), unknownSymbols = unknown, warnings = emptyList(),
)

private val M1 = box(0.05, 0.2, 0.10, 0.3)
private val M2 = box(0.30, 0.2, 0.35, 0.3)
private val M3 = box(0.55, 0.2, 0.60, 0.3)
private val M4 = box(0.80, 0.2, 0.85, 0.3)

private fun line(
    measures: List<RecognitionMeasure> = defaultMeasures(),
    uncertainties: List<Uncertainty> = emptyList(),
    systemId: String = SYS,
) = LineResult(
    systemId = systemId, cropSha256 = "b".repeat(64), modelId = "test", modelVersion = null,
    promptVersion = "test", clef = Clef("G", 2, 0), key = KeySignature(0, "major"),
    time = TimeSignature(4, 4), measures = measures, uncertainties = uncertainties,
)

private fun defaultMeasures(): List<RecognitionMeasure> = listOf(
    measure(1, listOf(ev("n1", M1), ev("n2", box(0.15, 0.2, 0.20, 0.3), confidence = 0.4))),
    measure(2, listOf(ev("n3", M2))),
    measure(3, listOf(ev("n4", M3))),
    measure(4, listOf(ev("n5", M4))),
)

private fun ext(
    systemId: String = SYS,
    measure: Int?,
    eventId: String?,
    bbox: BBox,
    ref: String,
    message: String = "signal",
    pageIndex: Int = 0,
) = ExternalRedPointSignal(pageIndex, systemId, measure, eventId, bbox, ref, "warning", message)

private fun croppedPoint(measure: Int?, bbox: BBox? = null, eventId: String? = null) = RedPoint(
    id = "rp-test", pageIndex = 0, systemId = SYS, measure = measure, eventId = eventId,
    bboxInPage = bbox, triggers = emptyList(),
)

class RedPointsAndCropTest {
    private val collector = RedPointCollector()
    private val planner = EvidenceCropPlanner()

    @Test
    fun collectorAcceptsAllSourcesAndMergesSameEvent() {
        val measured = defaultMeasures().toMutableList()
        measured[0] = measured[0].copy(
            unknownSymbols = listOf(UnknownSymbol("sym1", box(0.23, 0.22, 0.28, 0.32), "不明记号", 0.5)),
        )
        val line = line(
            measures = measured,
            uncertainties = listOf(
                Uncertainty("u1", 1, "n2", box(0.15, 0.2, 0.20, 0.3), "看不清变音", "ambiguous"),
            ),
        )
        val violation = Violation(
            id = "v1", code = "R-01", severity = "error", pageIndex = 0, systemId = SYS,
            measure = 1, bboxInPage = null, message = "测试违规",
            evidence = ViolationEvidence(expected = 4, actual = 3, details = null),
        )
        val rps = collector.collect(
            RedPointInput(
                manifest = manifest(), lines = listOf(line), violations = listOf(violation),
                missingRecall = listOf(ext(measure = 2, eventId = null, bbox = box(68.0, 26.0, 76.0, 34.0), ref = "missing-1")),
                blindDifferences = listOf(ext(measure = 3, eventId = "n4", bbox = box(108.0, 26.0, 116.0, 34.0), ref = "blind-1")),
                finalReviews = listOf(ext(measure = 4, eventId = "n5", bbox = box(148.0, 26.0, 156.0, 34.0), ref = "final-1")),
            ),
        )
        assertEquals(RedPointSource.entries.toSet(), rps.flatMap { r -> r.triggers.map { it.source } }.toSet())
        val n2 = rps.single { it.eventId == "n2" }
        assertEquals(setOf(RedPointSource.UNCERTAIN, RedPointSource.LOW_CONFIDENCE), n2.triggers.map { it.source }.toSet())
        val n3 = rps.none { it.eventId == "n3" }
        assertTrue(n3, "confidence 恰为 0.6 不算低于门限")
        val s3 = rps.single { r -> r.triggers.any { it.source == RedPointSource.S3_VIOLATION } }
        assertEquals(1, s3.measure)
        assertNotNull(s3.bboxInPage, "S3 bbox 由行内事件经 transform 回投原页")
        assertTrue(s3.triggers.all { it.source == RedPointSource.S3_VIOLATION }, "小节级红点不吞并单个音红点")
        assertEquals(rps.size, rps.map { it.id }.toSet().size)
        assertTrue(rps.all { it.id.startsWith("rp-$SYS-") })
    }

    @Test
    fun r04StructuredSubcasesRouteToTargetEventAndNeverShareOneRedPoint() {
        val inputLine = line(
            measures = listOf(measure(1, listOf(ev("n1", M1)))),
        ).copy(
            schemaVersion = RecognitionSchemaVersions.LINE_RESULT_1_1,
            observations = listOf(
                AccidentalObservation("o-sharp", M1, 0.95, listOf("n1"), "sharp"),
            ),
        )
        fun violation(id: String, message: String) = Violation(
            id = id, code = "R-04", severity = "error", pageIndex = 0, systemId = SYS,
            measure = 1, bboxInPage = null, message = message,
            evidence = ViolationEvidence(expected = "1", actual = "0", details = null),
        )
        val first = violation("v-1", "完全本地化后的第一条说明")
        val second = violation("v-2", "任意另一条说明，不能靠文字识别")
        val subcases = listOf(
            R04ViolationSubcase(first.id, R04Subcase.AccidentalObservationConflict(1, "o-sharp", "n1")),
            R04ViolationSubcase(second.id, R04Subcase.AccidentalObservationConflict(1, "o-other", "n1")),
        )
        val points = collector.collect(
            RedPointInput(
                manifest = manifest(),
                lines = listOf(inputLine),
                violations = listOf(first, second),
                r04Subcases = subcases,
            ),
        )
        assertEquals(2, points.size, "两条不同 R-04 子例即使指向同一音符也必须分别路由")
        assertEquals(setOf("n1"), points.map { it.eventId }.toSet())
        assertEquals(
            subcases.map { it.subcase }.toSet(),
            points.map { assertIs<R04Subcase.AccidentalObservationConflict>(it.triggers.single().r04Subcase) }.toSet(),
        )
        assertEquals(box(28.0, 26.0, 36.0, 34.0), points.first().bboxInPage)
        assertTrue(points.all { it.measure == 1 })
    }

    @Test
    fun collectorMergesUnalignedExternalSignalByPageBboxButNotWholeMeasure() {
        val line = line(
            uncertainties = listOf(
                Uncertainty("u1", 1, "n2", box(0.15, 0.2, 0.20, 0.3), "低置信且自报不确定", "illegible"),
            ),
        )
        // 与 n2 完全同域的外部盲读差异没有 eventId，仍应按 IoU 合并到同一红点。
        val rps = collector.collect(
            RedPointInput(
                manifest = manifest(), lines = listOf(line),
                blindDifferences = listOf(ext(measure = 1, eventId = null, bbox = box(44.0, 26.0, 52.0, 34.0), ref = "blind-no-id")),
            ),
        )
        val n2 = rps.single { it.eventId == "n2" }
        assertEquals(3, n2.triggers.size)
        assertEquals(
            setOf(RedPointSource.UNCERTAIN, RedPointSource.LOW_CONFIDENCE, RedPointSource.BLIND_DIFFERENCE),
            n2.triggers.map { it.source }.toSet(),
        )
    }

    @Test
    fun collectorKeepsNullBboxRedPointAndIsDeterministic() {
        val line = line(
            measures = listOf(measure(1, emptyList())),
            uncertainties = listOf(Uncertainty("u-null", null, null, null, "整行无法阅读", "missing_evidence")),
        )
        val input = RedPointInput(manifest = manifest(), lines = listOf(line))
        val a = collector.collect(input)
        val b = collector.collect(input)
        assertEquals(a, b)
        val nullBox = a.single()
        assertEquals(null, nullBox.bboxInPage)
        assertEquals("u-null", nullBox.triggers.single().referenceId)

        assertFailsWith<IllegalArgumentException> {
            collector.collect(
                RedPointInput(
                    manifest = manifest(), lines = listOf(line),
                    finalReviews = listOf(ext(pageIndex = 1, measure = 1, eventId = null, bbox = box(1.0, 1.0, 2.0, 2.0), ref = "bad-page")),
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            collector.collect(RedPointInput(manifest = manifest(), lines = listOf(line, line)))
        }
        assertFailsWith<IllegalArgumentException> {
            collector.collect(
                RedPointInput(
                    manifest = manifest(), lines = listOf(line),
                    violations = listOf(
                        Violation(
                            id = "v-bad-system", code = "R-01", severity = "error", pageIndex = 0, systemId = "p000-s99",
                            measure = 1, bboxInPage = null, message = "x",
                            evidence = ViolationEvidence(expected = 1, actual = 1, details = null),
                        ),
                    ),
                ),
            )
        }
    }

    @Test
    fun cropMapsS3MeasureBackToOriginalPageAndIncludesNeighborMeasures() {
        val line = line()
        val violation = Violation(
            id = "v1", code = "R-04", severity = "error", pageIndex = 0, systemId = SYS,
            measure = 2, bboxInPage = null, message = "x",
            evidence = ViolationEvidence(expected = "0", actual = "1", details = null),
        )
        val rp = collector.collect(
            RedPointInput(manifest = manifest(), lines = listOf(line), violations = listOf(violation)),
        ).single { r -> r.triggers.any { it.source == RedPointSource.S3_VIOLATION } }
        val b = rp.bboxInPage!!
        assertTrue(abs(b.x0 - 68.0) < 1e-6 && abs(b.y0 - 26.0) < 1e-6 && abs(b.x1 - 76.0) < 1e-6 && abs(b.y1 - 34.0) < 1e-6)
        val crop = planner.crop(page(), manifest(), line, rp)
        assertEquals(listOf(1, 2, 3), crop.includedMeasures)
        // m1..m3 映射原页 x=28..116,y=26..34；各加 2*lineSpacing=20px padding，clamp 到页内。
        assertEquals(PixelBox(8, 6, 136, 54), crop.pixelBox)
        assertEquals(PixelBox(8, 6, 136, 54).width, crop.pixels.width)
        assertEquals(PixelBox(8, 6, 136, 54).height, crop.pixels.height)
        for (y in 0 until crop.pixels.height) {
            for (x in 0 until crop.pixels.width) {
                assertEquals(page().get(8 + x, 6 + y), crop.pixels.get(x, y))
            }
        }
        val raw = page().crop(8, 6, 136, 54)
        assertEquals(Sha256.hex(raw.pixels), crop.pixelsSha256)
        val expectedPng = GrayPng.encode(raw)
        assertTrue(expectedPng.contentEquals(crop.pngBytes))
        assertEquals(Sha256.hex(expectedPng), crop.pngSha256)
        assertEquals(box(8.0, 6.0, 136.0, 54.0), crop.bboxInPage)
        assertEquals(rp.id, crop.redPointId)
    }

    @Test
    fun cropClipsAtPageEdgesAndHonorsNeighborConfig() {
        val line = line()
        val nearEdge = croppedPoint(measure = 4, bbox = box(180.0, 80.0, 199.0, 99.0))
        val crop = planner.crop(page(), manifest(), line, nearEdge)
        assertEquals(listOf(3, 4), crop.includedMeasures)
        assertEquals(PixelBox(88, 6, 200, 100), crop.pixelBox)

        val onlyCurrent = EvidenceCropPlanner(EvidenceCropConfig(neighborMeasures = 0)).crop(
            page(), manifest(), line, croppedPoint(measure = 2),
        )
        assertEquals(listOf(2), onlyCurrent.includedMeasures)
        assertEquals(PixelBox(48, 6, 96, 54), onlyCurrent.pixelBox)
    }

    @Test
    fun cropLineLevelUsesAllMeasuresAndHandlesNullBbox() {
        val crop = planner.crop(page(), manifest(), line(), croppedPoint(measure = null))
        assertEquals(listOf(1, 2, 3, 4), crop.includedMeasures)
        assertEquals(PixelBox(8, 6, 176, 54), crop.pixelBox)
    }

    @Test
    fun untrustedModelBboxIsIgnoredAndCropFallsBackToProgramSystemBox() {
        // 故意让 transform 全幅比程序认可的 system.bboxInPage 更宽：模型的 M1 映射到 [28,36]，
        // 部分越出 S1 认可框 [30,170]，必须丢弃；不能拿它当标红或裁图依据。
        val shrunk = manifest(system().copy(bboxInPage = box(30.0, 20.0, 170.0, 80.0)))
        val badLine = line(
            measures = listOf(measure(1, listOf(ev("bad", M1)))),
            uncertainties = listOf(Uncertainty("u-bad", 1, "bad", null, "bad model bbox", "ambiguous")),
        )
        val rp = collector.collect(
            RedPointInput(
                manifest = shrunk, lines = listOf(badLine),
            ),
        ).single()
        assertNull(rp.bboxInPage)
        val crop = planner.crop(page(), shrunk, badLine, croppedPoint(measure = 1))
        // 唯一可信几何是完整 system bbox(30,20,170,80)，加 20px padding 后裁到整页高。
        assertEquals(PixelBox(10, 0, 190, 100), crop.pixelBox)
    }

    @Test
    fun cropRejectsWrongSourcePageAndWrongLineSystem() {
        val wrongPage = GrayPage(201, PH, ByteArray(201 * PH))
        assertFailsWith<IllegalArgumentException> {
            planner.crop(wrongPage, manifest(), line(), croppedPoint(measure = 1))
        }
        assertFailsWith<IllegalArgumentException> {
            planner.crop(page(), manifest(pageIndex = 1), line(), croppedPoint(measure = 1))
        }
        assertFailsWith<IllegalArgumentException> {
            planner.crop(page(), manifest(), line(systemId = "p000-s02"), croppedPoint(measure = 1))
        }
    }
}
