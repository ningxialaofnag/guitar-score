package com.guitarscore.tools.omrcorpus

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermission
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class HomrPipelineTest {
    private val minimalMusicXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <score-partwise version="4.0">
          <part-list><score-part id="P1"><part-name>Guitar</part-name></score-part></part-list>
          <part id="P1"><measure number="1">
            <attributes>
              <divisions>2</divisions>
              <key><fifths>0</fifths></key>
              <time><beats>4</beats><beat-type>4</beat-type></time>
              <clef><sign>G</sign><line>2</line><clef-octave-change>-1</clef-octave-change></clef>
            </attributes>
            <!-- 真实 homr 在 8vb 谱号下已把八度折进 pitch：书写 E3/B4 会输出 E2/B3，并保留 8vb 谱号 -->
            <note><pitch><step>E</step><octave>2</octave></pitch><duration>2</duration><voice>1</voice><type>quarter</type></note>
            <note><pitch><step>B</step><octave>3</octave></pitch><duration>2</duration><voice>1</voice><type>quarter</type></note>
          </measure></part>
        </score-partwise>
    """.trimIndent()

    private fun fakeHomr(dir: Path, xml: String, exitCode: Int = 0): Path {
        val script = dir.resolve("fake-homr.sh")
        val content = "#!/bin/sh\n" +
            "for last; do :; done\n" +
            "base=\"\${last%.*}\"\n" +
            "cat > \"\${base}.musicxml\" <<'XML'\n" +
            xml + "\n" +
            "XML\n" +
            "exit $exitCode\n"
        Files.writeString(script, content)
        Files.setPosixFilePermissions(
            script,
            setOf(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE,
            ),
        )
        return script
    }

    private fun tempImage(dir: Path): Path {
        val page = dir.resolve("page.png")
        Files.write(page, byteArrayOf(1, 2, 3))
        return page
    }

    @Test
    fun runsHomrAndParsesMusicXmlIntoInternalScore() {
        val dir = Files.createTempDirectory("omr-homr-test")
        val fake = fakeHomr(dir, minimalMusicXml)
        val page = tempImage(dir)
        val out = dir.resolve("out/page.musicxml")
        val tsv = dir.resolve("out/page.tsv")
        val library = dir.resolve("library")

        val code = homr(
            listOf(
                "--page", page.toString(),
                "--out", out.toString(),
                "--tsv", tsv.toString(),
                "--library", library.toString(),
                "--id", "t1",
                "--homr", fake.toString(),
            ),
        )

        assertEquals(0, code)
        assertTrue(Files.isRegularFile(out))
        val text = Files.readString(tsv)
        assertTrue(text.contains("PAGE\tt1"), text)
        // homr 原始输出 E2/B3（已带 8vb 折减）→ 适配器还原为书写 E3/B4 → 内部发声音高 40/59。
        assertTrue(text.contains("\t0\t40\tE\t3\t0\tQUARTER\t0"), text)
        assertTrue(text.contains("\t0\t59\tB\t4\t0\tQUARTER\t0"), text)
        // 落盘的是标准 MusicXML：书写音高 E3/B4，8vb 谱号保留。
        val written = Files.readString(out)
        assertTrue(written.contains("<octave>3</octave>"), written)
        assertTrue(written.contains("<octave>4</octave>"), written)
        assertTrue(written.contains("<clef-octave-change>-1</clef-octave-change>"), written)
        val score = MusicXmlScoreParser().parse(Files.readAllBytes(out), ScoreFormat.MUSICXML)
        assertEquals(1, score.measures.size)
        assertEquals(2, score.measures.single().voices.sumOf { v -> v.events.count { !it.is_rest } })
        // 曲库目录里落的是 <score_id>.musicxml，文件名与内部 score_id 一致。
        val libFile = library.resolve("${score.score_id}.musicxml")
        assertTrue(Files.isRegularFile(libFile), "缺少曲库文件：$libFile")
    }

    @Test
    fun normalizationLeavesPlainClefUntouched() {
        val plain = """
            <score-partwise version="4.0"><part id="P1"><measure number="1">
              <attributes><clef><sign>G</sign><line>2</line></clef></attributes>
              <note><pitch><step>C</step><octave>4</octave></pitch><duration>2</duration><voice>1</voice></note>
            </measure></part></score-partwise>
        """.trimIndent().toByteArray()
        assertEquals(String(plain), String(normalizeHomrClefOctaves(plain)))
    }

    @Test
    fun reportsHomrFailureWithLogTail() {
        val dir = Files.createTempDirectory("omr-homr-fail-test")
        val fake = fakeHomr(dir, minimalMusicXml, exitCode = 1)
        val page = tempImage(dir)
        val out = dir.resolve("out/page.musicxml")
        val code = homr(
            listOf("--page", page.toString(), "--out", out.toString(), "--homr", fake.toString()),
        )
        assertEquals(1, code)
    }

    @Test
    fun timeoutKillsHomr() {
        val dir = Files.createTempDirectory("omr-homr-timeout-test")
        val script = dir.resolve("slow-homr.sh")
        Files.writeString(script, "#!/bin/sh\nsleep 5\n")
        Files.setPosixFilePermissions(
            script,
            setOf(
                PosixFilePermission.OWNER_READ,
                PosixFilePermission.OWNER_WRITE,
                PosixFilePermission.OWNER_EXECUTE,
            ),
        )
        val page = tempImage(dir)
        val runner = HomrRunner(script.toString(), timeoutSeconds = 1)
        assertFailsWith<HomrException> { runner.run(page) }
    }
}
