package com.guitarscore.core.recognition.assemble

import com.guitarscore.core.recognition.AcceptedPage
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.EvidenceTotals
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PendingItem
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.RecognitionText
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Uncertainty
import com.guitarscore.core.recognition.contracts.UnknownSymbol
import com.guitarscore.core.recognition.page.PageBundleVerificationResult
import com.guitarscore.core.recognition.page.PageManifestJson
import com.guitarscore.core.recognition.page.RecognitionPageResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ScoreAssemblyAuditTest {
    private val source = "a".repeat(64)
    private val crop = "b".repeat(64)
    private val resultHash = "1".repeat(64)

    private fun manifestJson(pageIndex: Int = 0): String {
        val pageId = "p" + pageIndex.toString().padStart(3, '0')
        return """
            {
              "schema_version": "recognition.page_manifest/1.0",
              "page_index": $pageIndex,
              "page_id": "$pageId",
              "preprocess_version": "v21-s1-0.2",
              "render_dpi": 600.0,
              "source": {"file_hash": "$source", "width_px": 2480, "height_px": 3508, "dpi": 600.0},
              "systems": [{"system_id":"$pageId-s01","order":1,"bbox_in_page":[10,20,1000,200],"crop_ref":"crops/$pageId-s01.png","crop_sha256":"$crop","crop_size_px":[990,180],"transform":{"offset_x":10.0,"offset_y":20.0,"scale_x":1.0,"scale_y":1.0,"rotation_deg":0.0,"perspective":null},"line_spacing_px":12.0}],
              "no_staff": false,
              "quality": {"status": "pass", "checks": []},
              "warnings": [],
              "stage_versions": [],
              "original_preserved": true
            }
        """.trimIndent()
    }

    private fun manifest(pageIndex: Int = 0): PageManifest = PageManifestJson.parse(manifestJson(pageIndex))

    private fun event(
        step: String? = "C",
        alter: Int? = 0,
        octave: Int? = 4,
        duration: String? = "1",
        type: String? = "quarter",
        onset: String? = "0",
        voice: String = "1",
        kind: String = "note",
        grace: Boolean = false,
    ): RecognitionEvent = RecognitionEvent(
        id = "n1", kind = kind, step = step, alter = alter, octave = octave, duration = duration, type = type,
        dots = 0, rest = kind == "rest", grace = grace, voice = voice, staff = 1, onset = onset,
        tie = null, slur = null, tuplet = null, notehead = "normal", fingerLeft = null, fingerRight = null, tech = null,
        bbox = BBox(0.1, 0.2, 0.3, 0.4), confidence = 0.9,
    )

    private fun line(
        pageIndex: Int = 0,
        event: RecognitionEvent = event(),
        number: Int = 1,
        barlineEnd: String = "single",
        texts: List<RecognitionText> = emptyList(),
        unknowns: List<UnknownSymbol> = emptyList(),
        uncertainties: List<Uncertainty> = emptyList(),
        systemSuffix: String = "s01",
    ): LineResult {
        val pageId = "p" + pageIndex.toString().padStart(3, '0')
        return LineResult(
            systemId = "$pageId-$systemSuffix", cropSha256 = crop, modelId = "fake-model", modelVersion = null,
            promptVersion = "v21-s2-pitch-1.0.0", clef = Clef("G", 2, -1), key = KeySignature(0, "major"),
            time = TimeSignature(4, 4),
            measures = listOf(RecognitionMeasure(number, barlineEnd, null, listOf(event), texts, unknowns, emptyList())),
            uncertainties = uncertainties, schemaVersion = RecognitionSchemaVersions.LINE_RESULT, observations = emptyList(),
        )
    }

    private fun evidence(
        pending: List<PendingItem> = emptyList(),
        pageIndex: Int = 0,
        pageId: String = "p" + pageIndex.toString().padStart(3, '0'),
        sourceHash: String = source,
        resultJsonSha256: String? = resultHash,
    ): RecognitionEvidence = RecognitionEvidence(
        pageIndex = pageIndex, pageId = pageId, sourceHash = sourceHash, preprocessVersion = "v21-s1-0.2",
        cachePolicyVersion = "recognition-cache/1", calls = emptyList(), stageTimings = emptyList(),
        violations = emptyList(), corrections = emptyList(), pendingList = pending,
        totals = EvidenceTotals(0, 0, 0, 0, 0.0), resultJsonSha256 = resultJsonSha256,
    )

    private fun page(
        lines: List<LineResult> = listOf(line()),
        evidence: RecognitionEvidence = evidence(),
        manifest: PageManifest = manifest(),
    ): AcceptedPage = AcceptedPage(manifest, lines, evidence)

    private fun codes(page: AcceptedPage): List<String> =
        ScoreAssemblyAuditor.audit(listOf(page)).dataGaps.map { it.code }

    @Test fun completeSyntheticPagePassesDataChecksButPolicyRemainsExplicitlyBlocked() {
        val report = ScoreAssemblyAuditor.audit(listOf(page()))
        assertEquals(1, report.pageCount)
        assertEquals(1, report.systemCount)
        assertEquals(1, report.measureCount)
        assertEquals(1, report.eventCount)
        assertEquals(1, report.noteCount)
        assertEquals(0, report.restCount)
        assertEquals(emptyList(), report.dataGaps)
        assertTrue(report.dataChecksPassed)
        // No Score is produced here; the missing global decisions are reported, never replaced with defaults.
        assertEquals(4, report.policyGaps.size)
        assertEquals(
            listOf(
                "score_identity_and_revision", "instrument_setup_and_parts",
                "performance_and_notation_maps", "written_to_sounding_and_tick_conversion",
            ),
            report.policyGaps.map { it.code },
        )
        assertTrue(report.scoreAssemblyBlocked)
    }

    @Test fun placeholderBridgeFieldsAreReportedWithStableLocators() {
        val incomplete = event(
            step = null, alter = null, octave = null, duration = null, type = null, onset = null, voice = "unspecified",
        )
        val p = page(
            lines = listOf(
                line(
                    event = incomplete, number = 0, barlineEnd = "unknown",
                    texts = listOf(RecognitionText("t1", "dynamic", "p", BBox(0.1, 0.1, 0.2, 0.2), 0.9)),
                    unknowns = listOf(UnknownSymbol("u-sym", BBox(0.2, 0.2, 0.3, 0.3), "unmapped", 0.8)),
                ),
            ),
        )
        val report = ScoreAssemblyAuditor.audit(listOf(p))
        assertEquals(
            listOf(
                "unknown_barline", "unmapped_text", "unknown_symbol", "missing_pitch", "missing_duration",
                "missing_type", "missing_onset", "unspecified_voice",
            ),
            report.dataGaps.map { it.code },
        )
        assertFalse(report.dataChecksPassed)
        val missingPitch = report.dataGaps.first { it.code == "missing_pitch" }
        assertEquals(0, missingPitch.pageIndex)
        assertEquals("p000", missingPitch.pageId)
        assertEquals("p000-s01", missingPitch.systemId)
        assertEquals(0, missingPitch.measureNumber)
        assertEquals("n1", missingPitch.eventId)
    }

    @Test fun uncertaintyPendingAndEvidenceBindingMismatchAreNotHidden() {
        val uncertainLine = line(
            uncertainties = listOf(Uncertainty("u1", 1, "n1", BBox(0.1, 0.2, 0.3, 0.4), "low contrast", "model_reported")),
        )
        val p = page(
            lines = listOf(uncertainLine),
            evidence = evidence(
                pending = listOf(PendingItem("p1", "uncertain", 1, null, "needs human", null)),
                pageId = "p999", sourceHash = "c".repeat(64), resultJsonSha256 = null,
            ),
        )
        val report = ScoreAssemblyAuditor.audit(listOf(p))
        assertEquals(
            listOf("evidence_page_mismatch", "evidence_result_hash_missing", "unresolved_pending", "uncertain_event"),
            report.dataGaps.map { it.code },
        )
        assertEquals("n1", report.dataGaps.last().eventId)
        assertEquals("p1", report.dataGaps.first { it.code == "unresolved_pending" }.detail.substringAfter("'").substringBefore("'"))
    }

    @Test fun emptyAndOutOfOrderPagesAreReportedWithoutReordering() {
        val empty = ScoreAssemblyAuditor.audit(emptyList())
        assertEquals(0, empty.pageCount)
        assertEquals(listOf("no_pages"), empty.dataGaps.map { it.code })
        assertFalse(empty.dataChecksPassed)

        val first = page(manifest = manifest(1), lines = listOf(line(pageIndex = 1)), evidence = evidence(pageIndex = 1))
        val second = page(
            manifest = manifest(0), lines = listOf(line(pageIndex = 0)), evidence = evidence(pageIndex = 0),
        )
        val report = ScoreAssemblyAuditor.audit(listOf(first, second))
        assertEquals(2, report.pageCount)
        assertEquals(2, report.eventCount)
        assertEquals(listOf("page_index_not_increasing"), report.dataGaps.map { it.code })
        assertEquals(0, report.dataGaps.single().pageIndex)
    }

    @Test fun coverageAndBindingMismatchesAreCaught() {
        assertEquals(listOf("line_coverage_mismatch"), codes(page(lines = emptyList())))
        val wrongSystem = line().copy(systemId = "p000-s02")
        val wrongCrop = line().copy(cropSha256 = "c".repeat(64))
        assertEquals(listOf("line_binding_mismatch"), codes(page(lines = listOf(wrongSystem))))
        assertEquals(listOf("line_binding_mismatch"), codes(page(lines = listOf(wrongCrop))))
    }

    @Test fun restDoesNotNeedPitchButStillNeedsRhythmAndVoice() {
        val rest = event(step = null, alter = null, octave = null, kind = "rest")
        val report = ScoreAssemblyAuditor.audit(listOf(page(lines = listOf(line(event = rest)))))
        assertEquals(emptyList(), report.dataGaps.map { it.code })
        assertEquals(0, report.noteCount)
        assertEquals(1, report.restCount)
        val incomplete = rest.copy(duration = null, onset = null, voice = "unspecified")
        assertEquals(
            listOf("missing_duration", "missing_onset", "unspecified_voice"),
            codes(page(lines = listOf(line(event = incomplete)))),
        )
    }

    @Test fun graceMayOmitTypeButStillNeedsDurationAndOnset() {
        val grace = event(grace = true, type = null, duration = null, onset = null)
        assertEquals(listOf("missing_duration", "missing_onset"), codes(page(lines = listOf(line(event = grace)))))
    }

    @Test fun onlyVerifiedBundleCanBeProjectedToAcceptedPage() {
        val m = manifest()
        val l = line()
        val e = evidence()
        val verified = PageBundleVerificationResult.Verified(
            m, RecognitionPageResult(0, "p000", source, "v21-s1-0.2", "d".repeat(64), listOf(l)), e,
        )
        val accepted = verified.asAcceptedPage()
        assertEquals(m, accepted.manifest)
        assertEquals(listOf(l), accepted.lines)
        assertEquals(e, accepted.evidence)
        assertEquals("recognition.page_result/1.0", verified.result.schemaVersion)
    }

    @Test fun failClosedAssemblerNeverInventsScoreAndPreservesEvidenceAndPending() {
        val pending = listOf(PendingItem("p1", "uncertain", 1, null, "needs human", null))
        val incomplete = event(
            step = null, alter = null, octave = null, duration = null, type = null, onset = null, voice = "unspecified",
        )
        val p = page(lines = listOf(line(event = incomplete)), evidence = evidence(pending = pending))
        val draft = FailClosedScoreAssembler().assembleScore(listOf(p))
        assertNull(draft.score)
        assertEquals(pending, draft.pendingList)
        assertEquals(listOf(p.evidence), draft.evidence)
        assertEquals(
            listOf(
                "score_not_assembled: fail-closed until approved S5 context/conversion policies exist",
                "score_data_gaps=6: missing_duration=1,missing_onset=1,missing_pitch=1,missing_type=1,unresolved_pending=1,unspecified_voice=1",
                "score_policy_gaps=4: score_identity_and_revision,instrument_setup_and_parts,performance_and_notation_maps,written_to_sounding_and_tick_conversion",
            ),
            draft.warnings,
        )
    }

    @Test fun failClosedAssemblerStillRefusesCompleteLookingSyntheticDataWithoutPolicies() {
        val draft = FailClosedScoreAssembler().assembleScore(listOf(page()))
        assertNull(draft.score)
        assertEquals(emptyList(), draft.pendingList)
        assertEquals(listOf("score_data_gaps=0: none"), draft.warnings.filter { it.startsWith("score_data_gaps=") })
        assertTrue(draft.warnings.first().startsWith("score_not_assembled:"))
        assertTrue(draft.warnings.last().startsWith("score_policy_gaps=4:"))
    }
}
