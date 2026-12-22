package com.guitarscore.tools.recognitioncli

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * V21-004：离线回放只验证“固定输入字节 → 固定评分/证据哈希”。
 * 真实结果中的 6/30 只是历史探针回放，不是新调用的模型成绩，也不是 K1。
 */
class ReplayBaselineTest {
    private val root = Path.of(System.getProperty("guitarScore.repoRoot") ?: error("缺少 guitarScore.repoRoot"))
    private val fixture = root.resolve("docs/recognition-v2.1/evidence/v21-004/fixture-v21-202-p000-s01")
    private val committedBaseline = root.resolve("docs/recognition-v2.1/evidence/v21-004/replay-baseline-p000-s01.json")

    @Test fun sameFixtureBytesProduceSameBaselineHashInAnyDirectory() {
        val tmp = Files.createTempDirectory("v21-004-copy-")
        try {
            Files.createDirectories(tmp.resolve("results"))
            fixture.resolve("truth.json").copyTo(tmp.resolve("truth.json"))
            fixture.resolve("results/p000-s01.json").copyTo(tmp.resolve("results/p000-s01.json"))

            val first = buildReplayBaseline(fixture)
            val second = buildReplayBaseline(fixture)
            val copied = buildReplayBaseline(tmp)

            assertEquals(first.json, second.json)
            assertEquals(first.baselineSha256, second.baselineSha256)
            assertEquals(first.json, copied.json)
            assertEquals(first.baselineSha256, copied.baselineSha256)
            assertEquals(64, first.evidenceSha256.length)
            assertEquals(64, first.benchmarkReportSha256.length)
            assertFalse(first.json.contains(fixture.toString()), "基线不得嵌入本机绝对路径")
            assertContains(first.json, "\"systems_scored\": 1")
            assertContains(first.json, "\"systems_not_run\": 3")
            assertContains(first.json, "\"reference_notes_total\": 173")
            assertContains(first.json, "\"matched\": 6")
            assertContains(first.json, "\"wrong\": 15")
            assertContains(first.json, "\"missing\": 9")
            assertContains(first.json, "\"complete\": false")
            assertContains(first.json, "\"k1_claim\": false")
            // 同一评分、只改原始结果文件的无关空白：报告哈希不变，但证据/基线哈希必须变。
            val truth = fixture.resolve("truth.json").readBytes()
            val result = fixture.resolve("results/p000-s01.json").readBytes()
            val changed = buildReplayBaselineFromBytes(truth, mapOf("p000-s01.json" to result + "\n".toByteArray()))
            assertEquals(first.benchmarkReportSha256, changed.benchmarkReportSha256)
            assertNotEquals(first.evidenceSha256, changed.evidenceSha256)
            assertNotEquals(first.baselineSha256, changed.baselineSha256)
            assertNotEquals(first.json, changed.json)
        } finally {
            tmp.toFile().deleteRecursively()
        }
    }

    @Test fun committedBaselineMatchesAndMissingResultCannotHideAsComplete() {
        val baseline = buildReplayBaseline(fixture)
        requireExpectedReplayBaseline(committedBaseline, baseline)
        assertEquals("bd8743c73024c508428b7141e3ea2f4e82e0ea094854e4f1b477586f6cc1e435", baseline.baselineSha256)
        assertEquals("72d9594deb4816b8ea82c6bd1a4f6d47786eaca515b1876b79ef2939f5d8b998", baseline.evidenceSha256)
        assertEquals("4f11c57f21f2ef97e63a7c7c2ddd682ab99bb41340a12686b04a4efdc9a5a6ec", baseline.benchmarkReportSha256)

        val withoutResult = buildReplayBaselineFromBytes(
            fixture.resolve("truth.json").readBytes(),
            emptyMap(),
        )
        assertContains(withoutResult.json, "\"systems_scored\": 0")
        assertContains(withoutResult.json, "\"systems_not_run\": 4")
        assertContains(withoutResult.json, "\"complete\": false")
        assertNotEquals(baseline.baselineSha256, withoutResult.baselineSha256)
        assertNotEquals(baseline.evidenceSha256, withoutResult.evidenceSha256)
        assertNotEquals(baseline.benchmarkReportSha256, withoutResult.benchmarkReportSha256)
    }

    @Test fun tamperedExpectationAndExistingBaselineAreNeverOverwritten() {
        val tmp = Files.createTempDirectory("v21-004-write-")
        try {
            val baseline = buildReplayBaseline(fixture)
            val output = tmp.resolve("nested/baseline.json")
            writeReplayBaseline(output, baseline)
            assertEquals(baseline.json, output.readText())
            val originalBytes = output.readBytes()

            // 同字节重复写幂等；不同内容拒绝覆盖并保留旧文件。
            writeReplayBaseline(output, baseline)
            val changed = buildReplayBaselineFromBytes(
                fixture.resolve("truth.json").readBytes(),
                mapOf("p000-s01.json" to fixture.resolve("results/p000-s01.json").readBytes() + "\n".toByteArray()),
            )
            val err = assertFailsWith<IllegalStateException> { writeReplayBaseline(output, changed) }
            assertContains(err.message ?: "", "拒绝覆盖已有不同回放基线")
            assertTrue(output.readBytes().contentEquals(originalBytes))

            // 篡改期望文件只报告不一致，不回写、不修改期望文件。
            val tampered = tmp.resolve("tampered.json")
            tampered.writeText(baseline.json.replace(baseline.baselineSha256, "0".repeat(64)))
            val tamperedBytes = tampered.readBytes()
            val mismatch = assertFailsWith<IllegalStateException> { requireExpectedReplayBaseline(tampered, baseline) }
            assertContains(mismatch.message ?: "", "回放基线与 --expect 不一致")
            assertTrue(tampered.readBytes().contentEquals(tamperedBytes))

            // 显式输出路径之外不创建产品曲库或任何其他文件。
            val created = Files.walk(tmp).use { s -> s.filter { Files.isRegularFile(it) }.map { tmp.relativize(it).toString() }.toList() }
            assertEquals(listOf("nested/baseline.json", "tampered.json"), created.sorted())
            assertEquals(originalBytes.size, output.readBytes().size)
        } finally {
            tmp.toFile().deleteRecursively()
        }
    }
}
