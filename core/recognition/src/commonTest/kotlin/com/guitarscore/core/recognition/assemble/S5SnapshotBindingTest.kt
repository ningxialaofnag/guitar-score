package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.AccidentalDisplay
import com.guitarscore.core.recognition.contracts.BBox
import com.guitarscore.core.recognition.contracts.Clef
import com.guitarscore.core.recognition.contracts.EvidenceTotals
import com.guitarscore.core.recognition.contracts.KeySignature
import com.guitarscore.core.recognition.contracts.LineResult
import com.guitarscore.core.recognition.contracts.ManifestSystem
import com.guitarscore.core.recognition.contracts.PageManifest
import com.guitarscore.core.recognition.contracts.PageQuality
import com.guitarscore.core.recognition.contracts.RecognitionEvent
import com.guitarscore.core.recognition.contracts.RecognitionEvidence
import com.guitarscore.core.recognition.contracts.RecognitionMeasure
import com.guitarscore.core.recognition.contracts.RecognitionSchemaVersions
import com.guitarscore.core.recognition.contracts.SourceInfo
import com.guitarscore.core.recognition.contracts.TimeSignature
import com.guitarscore.core.recognition.contracts.Transform
import com.guitarscore.core.recognition.page.PageBundleVerificationResult
import com.guitarscore.core.recognition.page.RecognitionPageEvidenceJson
import com.guitarscore.core.recognition.page.RecognitionPageResult
import com.guitarscore.core.recognition.page.RecognitionPageResultJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * v71 K-A synthetic snapshot-binding acceptance. The Score and Verified pages are explicit test
 * fixtures, not model output, product storage or independent bundle-verifier runs.
 */
class S5SnapshotBindingTest {
    private val wholeScore = assertNotNull(S5Fixtures.assemble().score)
    private val bbox = BBox(0.1, 0.2, 0.3, 0.4)
    private val manifestSha = "c".repeat(64)
    private val preprocess = "v21-s1-0.2"

    private fun sourceHash(index: Int): String = (index + 1).toString().repeat(64)

    private fun verifiedPage(pageIndex: Int = 0): PageBundleVerificationResult.Verified {
        val pageId = "p" + pageIndex.toString().padStart(3, '0')
        val systemId = "$pageId-s01"
        val source = sourceHash(pageIndex)
        val crop = "b".repeat(64)
        val event = RecognitionEvent(
            "n1", "note", "C", 0, 4, "1", "quarter", 0, false, false, "1", 1, "0",
            null, null, null, "normal", null, null, null, bbox, 0.9,
        )
        val measure = RecognitionMeasure(1, "single", null, listOf(event), emptyList(), emptyList(), emptyList())
        val system = ManifestSystem(
            systemId, 1, BBox(0.0, 0.0, 1.0, 1.0), "crops/$systemId.png", crop, listOf(100, 50),
            Transform(0.0, 0.0, 1.0, 1.0, 0.0, null), 12.0,
        )
        val manifest = PageManifest(
            pageIndex, pageId, preprocess, 600.0, SourceInfo(source, 2480, 3508, 600.0),
            listOf(system), false, PageQuality("pass", emptyList()), emptyList(), emptyList(),
        )
        val line = LineResult(
            systemId, crop, "fixture", null, "fixture", Clef("G", 2, -1), KeySignature(0, "major"),
            TimeSignature(4, 4), listOf(measure), emptyList(), RecognitionSchemaVersions.LINE_RESULT_1_1,
            "line_crop_normalized", emptyList(),
        )
        val result = RecognitionPageResult(pageIndex, pageId, source, preprocess, manifestSha, listOf(line))
        val resultSha = RecognitionPageResultJson.sha256(result)
        val evidence = RecognitionEvidence(
            pageIndex, pageId, source, preprocess, "fixture-cache", emptyList(), emptyList(), emptyList(),
            emptyList(), emptyList(), EvidenceTotals(0, 0, 0, 0, null), resultSha,
        )
        return PageBundleVerificationResult.Verified(manifest, result, evidence)
    }

    private fun bindingFor(page: PageBundleVerificationResult.Verified) = S5SnapshotPageBinding(
        page.manifest.pageIndex,
        page.manifest.pageId,
        page.manifest.source.fileHash,
        page.manifest.preprocessVersion,
        page.result.manifestSha256,
        RecognitionPageResultJson.sha256(page.result),
        RecognitionPageEvidenceJson.sha256(page.evidence),
    )

    private fun snapshotOf(vararg pages: PageBundleVerificationResult.Verified) = S5SnapshotBinding(
        snapshotId = "capture-2026-12-22-a",
        scoreId = wholeScore.score_id,
        scoreRevision = wholeScore.score_revision,
        pages = pages.map(::bindingFor),
    )

    private fun contextEvidence() = S5ProductContextEvidence(
        S5ProductStateScope.WHOLE_SCORE,
        S5TuningEvidence.NotMarkedInVerifiedScore,
        mapOf("guitar" to 0),
        S5ProductEmptyCollection.values().associateWith { S5Fixtures.ATTESTATION },
    )

    private fun supplements(): S5UpstreamSupplements {
        val id = S5LocalNoteRef(0, 0, "n1")
        return S5UpstreamSupplements(
            measures = mapOf(
                S5UpstreamMeasureAddress(0, 0, 0) to S5UpstreamMeasureSupplement(
                    S5QuarterDuration(4), listOf(S5Fixtures.guitarVoice),
                ),
            ),
            events = mapOf(
                id to S5UpstreamEventSupplement(
                    S5Fixtures.guitarVoice,
                    S5PrintedFact.VerifiedNone,
                    S5Fixtures.properties(id = "n1"),
                ),
            ),
            ties = emptyList(),
            slurs = emptyList(),
            unresolvedItems = S5Fixtures.verified(),
        )
    }

    private fun assemble(
        snapshot: S5SnapshotBinding?,
        score: com.guitarscore.contract.Score? = wholeScore,
        pages: List<PageBundleVerificationResult.Verified>? = listOf(verifiedPage()),
        supplements: S5UpstreamSupplements? = supplements(),
    ) = S5SnapshotBoundCandidateEntry.assemble(
        snapshot, score, contextEvidence(), pages, supplements,
    )

    private fun rejected(
        snapshot: S5SnapshotBinding?,
        score: com.guitarscore.contract.Score? = wholeScore,
        pages: List<PageBundleVerificationResult.Verified>? = listOf(verifiedPage()),
        expectedCode: String,
        expectedField: String,
    ) {
        val result = assemble(snapshot, score, pages)
        assertFalse(result.admitted, expectedCode)
        assertNull(result.candidate, "$expectedCode must stop before v69")
        assertNull(result.score, expectedCode)
        val rejected = assertIs<S5SnapshotBindingResult.Rejected>(result.binding)
        assertEquals(expectedCode, rejected.rejection.code)
        assertEquals(expectedField, rejected.rejection.field)
        assertEquals(listOf(expectedCode), result.rejections.map { it.code })
    }

    @Test
    fun matchingSnapshotStillPassesEveryV69GateAndIsDeterministic() {
        val page = verifiedPage()
        val snapshot = snapshotOf(page)
        val result = assemble(snapshot, pages = listOf(page))

        assertTrue(result.admitted, result.rejections.joinToString { "${it.code}@${it.field}" })
        assertIs<S5SnapshotBindingResult.Admitted>(result.binding)
        val candidate = assertNotNull(result.candidate)
        assertTrue(candidate.admitted)
        assertEquals("s5:p0:s0:e:n1", assertNotNull(result.score).measures[0].voices[0].events.single().note_id)
        assertEquals(result, assemble(snapshot, pages = listOf(page)))
    }

    @Test
    fun absentSnapshotIsRejectedBeforeV69() {
        rejected(null, expectedCode = "snapshot_binding_missing", expectedField = "snapshot")
    }

    @Test
    fun declarationMustCarryAnIdScoreIdentityAndRevisionAndAtLeastOnePage() {
        val valid = snapshotOf(verifiedPage())
        val cases = listOf(
            valid.copy(snapshotId = " ") to ("snapshot_id_missing" to "snapshotId"),
            valid.copy(scoreId = "") to ("snapshot_score_id_missing" to "scoreId"),
            valid.copy(scoreRevision = 0) to ("snapshot_score_revision_invalid" to "scoreRevision"),
            valid.copy(pages = emptyList()) to ("snapshot_pages_required" to "pages"),
        )
        for ((snapshot, expected) in cases) {
            rejected(snapshot, expectedCode = expected.first, expectedField = expected.second)
        }
    }

    @Test
    fun missingOrDifferentWholeScoreCannotMatchTheSnapshot() {
        val snapshot = snapshotOf(verifiedPage())
        rejected(snapshot, score = null, expectedCode = "snapshot_score_missing", expectedField = "score")
        rejected(
            snapshot, score = wholeScore.copy(score_id = "another-score"),
            expectedCode = "snapshot_score_id_mismatch", expectedField = "score.score_id",
        )
        rejected(
            snapshot, score = wholeScore.copy(score_revision = wholeScore.score_revision + 1),
            expectedCode = "snapshot_score_revision_mismatch", expectedField = "score.score_revision",
        )
    }

    @Test
    fun verifiedPagesMustBePresentAndNonEmpty() {
        val snapshot = snapshotOf(verifiedPage())
        rejected(snapshot, pages = null, expectedCode = "snapshot_verified_pages_missing", expectedField = "verifiedPages")
        rejected(
            snapshot, pages = emptyList(),
            expectedCode = "snapshot_verified_pages_required", expectedField = "verifiedPages",
        )
    }

    @Test
    fun declaredPagesMustStartAtZeroBeOrderedAndHaveUniqueIds() {
        val first = bindingFor(verifiedPage())
        val second = first.copy(pageIndex = 1)
        for ((pages, field) in listOf(
            listOf(second.copy(pageIndex = 1, pageId = "p001")) to "pages[0].pageIndex",
            listOf(first.copy(pageIndex = 1)) to "pages[0].pageIndex",
            listOf(first, first.copy(pageIndex = 1)) to "pages[1].pageId",
        )) {
            rejected(snapshotOf(verifiedPage()).copy(pages = pages), expectedCode = "snapshot_page_order_or_duplicate", expectedField = field)
        }
    }

    @Test
    fun declaredPageIdentityAndHashesMustBeCompleteLowercaseHex() {
        val valid = bindingFor(verifiedPage())
        val cases = listOf(
            valid.copy(pageId = " ") to ("snapshot_page_identity_missing" to "pages[0].pageId"),
            valid.copy(sourceHash = "") to ("snapshot_page_identity_missing" to "pages[0].sourceHash"),
            valid.copy(preprocessVersion = "") to ("snapshot_page_identity_missing" to "pages[0].preprocessVersion"),
            valid.copy(sourceHash = "not-hex") to ("snapshot_page_hash_invalid" to "pages[0].sourceHash"),
            valid.copy(manifestSha256 = "A".repeat(64)) to ("snapshot_page_hash_invalid" to "pages[0].manifestSha256"),
            valid.copy(resultSha256 = "not-hex") to ("snapshot_page_hash_invalid" to "pages[0].resultSha256"),
            valid.copy(evidenceSha256 = "f".repeat(63)) to ("snapshot_page_hash_invalid" to "pages[0].evidenceSha256"),
        )
        for ((page, expected) in cases) {
            rejected(snapshotOf(verifiedPage()).copy(pages = listOf(page)), expectedCode = expected.first, expectedField = expected.second)
        }
    }

    @Test
    fun fewerOrMoreActualPagesThanDeclaredAreRejected() {
        val first = verifiedPage(0)
        val second = verifiedPage(1)
        rejected(
            snapshotOf(first, second), pages = listOf(first),
            expectedCode = "snapshot_page_count_mismatch", expectedField = "verifiedPages",
        )
        rejected(
            snapshotOf(first), pages = listOf(first, second),
            expectedCode = "snapshot_page_count_mismatch", expectedField = "verifiedPages",
        )
    }

    @Test
    fun swappedReversedOrDuplicatedActualPagesCannotPassByIdentity() {
        val first = verifiedPage(0)
        val second = verifiedPage(1)
        for ((snapshot, actual, pageIndex) in listOf(
            Triple(snapshotOf(first, second), listOf(second, first), 0),
            Triple(snapshotOf(first, second), listOf(first, first), 1),
            Triple(snapshotOf(first), listOf(second), 0),
        )) {
            rejected(
                snapshot, pages = actual,
                expectedCode = "snapshot_page_identity_mismatch", expectedField = "pages[$pageIndex].pageId",
            )
        }
    }

    @Test
    fun sourceHashOrPreprocessVersionMustMatchTheDeclaredPage() {
        val valid = bindingFor(verifiedPage())
        val cases = listOf(
            valid.copy(sourceHash = "f".repeat(64)) to ("snapshot_page_source_mismatch" to "pages[0].sourceHash"),
            valid.copy(preprocessVersion = "v21-s1-9.9") to ("snapshot_page_source_mismatch" to "pages[0].sourceHash"),
        )
        for ((page, expected) in cases) {
            rejected(snapshotOf(verifiedPage()).copy(pages = listOf(page)), expectedCode = expected.first, expectedField = expected.second)
        }
    }

    @Test
    fun eachOfTheThreePageHashesMustMatchItsDeclaredValue() {
        val valid = bindingFor(verifiedPage())
        val old = "d".repeat(64)
        for ((page, expectedField) in listOf(
            valid.copy(manifestSha256 = old) to "pages[0].manifestSha256",
            valid.copy(resultSha256 = old) to "pages[0].resultSha256",
            valid.copy(evidenceSha256 = old) to "pages[0].evidenceSha256",
        )) {
            rejected(
                snapshotOf(verifiedPage()).copy(pages = listOf(page)),
                expectedCode = "snapshot_page_hash_mismatch", expectedField = expectedField,
            )
        }
    }

    @Test
    fun verifiedPageEvidenceMustActuallyReferenceItsCanonicalResult() {
        val page = verifiedPage()
        val tampered = page.copy(evidence = page.evidence.copy(resultJsonSha256 = "f".repeat(64)))
        val snapshot = S5SnapshotBinding(
            "capture-2026-12-22-a", wholeScore.score_id, wholeScore.score_revision, listOf(bindingFor(tampered)),
        )
        rejected(
            snapshot, pages = listOf(tampered),
            expectedCode = "snapshot_page_internal_mismatch",
            expectedField = "verifiedPages[0].evidence.result_json_sha256",
        )
    }

    @Test
    fun internallyContradictoryVerifiedIdentityIsRejectedEvenWhenItsHashIsDeclared() {
        val page = verifiedPage()
        val tampered = page.copy(evidence = page.evidence.copy(pageId = "p001"))
        val snapshot = S5SnapshotBinding(
            "capture-2026-12-22-a", wholeScore.score_id, wholeScore.score_revision, listOf(bindingFor(tampered)),
        )
        rejected(
            snapshot, pages = listOf(tampered),
            expectedCode = "snapshot_page_internal_mismatch", expectedField = "verifiedPages[0]",
        )
    }

    @Test
    fun pageThatCannotBeCanonicallyHashedIsRejectedInsteadOfThrowing() {
        val valid = verifiedPage()
        val line = valid.result.lines.single()
        val measure = line.measures.single()
        val badEvent = measure.events.single().copy(confidence = Double.NaN)
        val badLine = line.copy(measures = listOf(measure.copy(events = listOf(badEvent))))
        val bad = valid.copy(result = valid.result.copy(lines = listOf(badLine)))
        rejected(
            snapshotOf(valid), pages = listOf(bad),
            expectedCode = "snapshot_page_unhashable", expectedField = "verifiedPages[0].result",
        )
    }

    @Test
    fun orderedMultiPageSnapshotPassesOnlyTheGuard() {
        val first = verifiedPage(0)
        val second = verifiedPage(1)
        val admitted = assertIs<S5SnapshotBindingResult.Admitted>(
            S5SnapshotBindingGuard.check(snapshotOf(first, second), wholeScore, listOf(first, second)),
        )
        assertEquals(listOf("p000", "p001"), admitted.verifiedPages.map { it.manifest.pageId })
    }

    @Test
    fun passingGuardDoesNotBypassV69Gate() {
        val page = verifiedPage()
        val result = assemble(snapshotOf(page), pages = listOf(page), supplements = null)

        assertIs<S5SnapshotBindingResult.Admitted>(result.binding)
        val candidate = assertNotNull(result.candidate)
        assertFalse(candidate.admitted)
        assertFalse(result.admitted)
        assertNull(result.score)
        assertTrue("missing_host_supplements" in result.gaps.map { it.code })
    }
}
