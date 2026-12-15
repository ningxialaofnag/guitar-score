package com.guitarscore.app.tuner

import com.guitarscore.app.audio.PlatformAudioCapture
import com.guitarscore.core.audio.AudioCaptureConfig
import com.guitarscore.core.audio.CapturedPcmBlock
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.sound.sampled.AudioSystem
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 调音器真实录音回放（T-0303，JVM 专用）。
 *
 * 合成拨弦测试（commonTest 的 TunerTest）只验证算法在已知波形上的表现；这里用真实
 * 尼龙弦古典吉他的六根空弦 × 3 个动态层录音走一遍 App 同一个 TunerEngine：
 * AudioPipeline（直流阻断/55 Hz 高通/50 Hz 陷波/自适应噪声门）→ PitchDetector（概率 YIN）
 * → TunerCore（中位数平滑 + 自动选弦）。
 *
 * 语料：[Meta Open Sound](https://github.com/facebookincubator/Meta-open-sound) 的
 * Meta Nylon Guitar（CC0 1.0，48 kHz 单声道 OGG 预览）。外部语料不进仓库；只有设置
 * `TUNER_REAL_AUDIO_DIR` 指向解码后的 WAV 目录时才运行，CI/G0 没设置时直接跳过。
 * 文件命名：`INSGuitarNylon_<StringZone>_<Layer>_<Note>_01.wav`（ffmpeg 解码后的名字）。
 *
 * 注意：这里**不假设录音一定在 A=440**。吉他本身的空弦音高就是被测对象；断言的是
 * 检出、选对弦、以及同一根弦三个动态层读数的一致性。相对标准音高的偏差在报告里列出。
 */
class TunerRealAudioTest {

    @Test
    fun real_open_string_plucks_are_detected_on_the_right_string() {
        val dir = System.getenv("TUNER_REAL_AUDIO_DIR")?.let(::File)
        if (dir == null || !dir.isDirectory) {
            println("[tuner-real] 跳过：未设置 TUNER_REAL_AUDIO_DIR")
            return
        }
        val files = dir.listFiles { f ->
            f.isFile && f.name.startsWith("INSGuitarNylon_") && f.name.endsWith(".wav")
        }?.sortedBy { it.name } ?: emptyList()
        assertTrue(files.isNotEmpty(), "TUNER_REAL_AUDIO_DIR=$dir 下没有 INSGuitarNylon_*.wav")

        val results = files.map { file ->
            val info = parseName(file.name)
            val expected = StandardTuning.byNumber.getValue(info.stringNumber)
            val (samples, sampleRateHz) = readMonoWav(file)
            val readings = replayThroughEngine(samples, sampleRateHz)
            val settled = readings.filter { it.first >= SETTLE_SECONDS }.map { it.second }
            assertTrue(
                settled.isNotEmpty(),
                "${file.name}：${settled.size} 个稳定读数（${readings.size} 个总读数），未检出",
            )
            val frequencies = settled.map { it.frequencyHz }.sorted()
            val medianHz = frequencies[frequencies.size / 2]
            val cents = centsBetween(medianHz, expected.frequencyHz)
            val targetCounts = settled.groupingBy { it.target.number }.eachCount()
            val modeTarget = targetCounts.maxByOrNull { it.value }!!.key
            val targets = targetCounts.entries.joinToString("/") { "${it.key}:${it.value}" }
            SampleResult(
                info = info,
                expected = expected,
                readings = readings.size,
                settled = settled.size,
                medianHz = medianHz,
                cents = cents,
                modeTarget = modeTarget,
                targetCounts = targets,
                inTuneReadings = settled.count { it.inTune },
            )
        }

        println("[tuner-real] 真实古典吉他空弦录音（Meta Open Sound / CC0）→ TunerEngine")
        println(
            "%-5s %-12s %8s %8s %7s %7s %-8s %-12s %s".format(
                "弦", "层", "中位Hz", "音分", "读数", "稳定", "选弦", "目标分布", "在准帧",
            ),
        )
        for (r in results.sortedWith(compareBy({ it.expected.number }, { it.info.layerIndex }))) {
            println(
                "%-5s %-12s %8.2f %+8.1f %7d %7d %-8s %-12s %d".format(
                    r.expected.label,
                    r.info.layer,
                    r.medianHz,
                    r.cents,
                    r.readings,
                    r.settled,
                    "${r.modeTarget}/${r.expected.number}",
                    r.targetCounts,
                    r.inTuneReadings,
                ),
            )
        }

        for (r in results) {
            assertEquals(
                r.expected.number,
                r.modeTarget,
                "${r.info.layer} ${r.expected.label} 选错弦：${r.targetCounts}",
            )
            // 不把 A=440 当录音真值（真实吉他可能本来就有几音分偏差），但排除八度/邻弦级的粗错。
            assertTrue(
                abs(r.cents) <= 50.0,
                "${r.info.layer} ${r.expected.label} 偏差 ${round1(r.cents)} 音分过大",
            )
            assertTrue(
                r.settled >= 8,
                "${r.info.layer} ${r.expected.label} 只有 ${r.settled} 个稳定读数",
            )
        }
        // 同一根弦三个动态层读数一致：取中位数极差，容忍 5 音分（录音/拨法差异）。
        for (string in StandardTuning.strings) {
            val group = results.filter { it.expected.number == string.number }
            assertTrue(group.size >= 2, "${string.label} 至少需要两个动态层")
            val spread = group.maxOf { it.cents } - group.minOf { it.cents }
            assertTrue(
                spread <= LAYER_SPREAD_CENTS,
                "${string.label} 三个动态层读数极差 ${round1(spread)} 音分 > $LAYER_SPREAD_CENTS：" +
                    group.joinToString { "${it.info.layer} ${round1(it.cents)}" },
            )
        }
    }

    private data class SampleInfo(val zone: String, val layer: String, val note: String, val stringNumber: Int, val layerIndex: Int)

    private data class SampleResult(
        val info: SampleInfo,
        val expected: GuitarString,
        val readings: Int,
        val settled: Int,
        val medianHz: Double,
        val cents: Double,
        val modeTarget: Int,
        val targetCounts: String,
        val inTuneReadings: Int,
    )

    /** 用一个只读 PCM 文件的假采集器驱动真实的 [TunerEngine]；同步回调，测试完成后不再有线程。 */
    private class FileCapture(
        private val samples: FloatArray,
        private val sampleRateHz: Int,
    ) : PlatformAudioCapture {
        override val platformName: String = "real-audio-file"
        override val estimatedLatencyMillis: Double? = null

        lateinit var engine: TunerEngine
        val readings = mutableListOf<Pair<Double, TunerReading>>()

        override fun start(
            config: AudioCaptureConfig,
            onBlock: (CapturedPcmBlock) -> Unit,
            onError: (String) -> Unit,
        ): Boolean {
            val limit = minOf(samples.size, (MAX_SECONDS * sampleRateHz).toInt())
            var position = 0
            while (position < limit) {
                val end = minOf(position + BLOCK_SAMPLES, limit)
                val block = samples.copyOfRange(position, end)
                onBlock(
                    CapturedPcmBlock(
                        samples = block,
                        sampleRateHz = sampleRateHz,
                        channelCount = 1,
                        startTimeSeconds = position.toDouble() / sampleRateHz,
                    ),
                )
                val timeSeconds = end.toDouble() / sampleRateHz
                engine.snapshot().reading?.let { readings += timeSeconds to it }
                position = end
            }
            return true
        }

        override fun stop() = Unit
    }

    private fun replayThroughEngine(samples: FloatArray, sampleRateHz: Int): List<Pair<Double, TunerReading>> {
        val capture = FileCapture(samples, sampleRateHz)
        val engine = TunerEngine(platform = capture)
        capture.engine = engine
        engine.start()
        engine.stop()
        return capture.readings
    }

    /** 读取 ffmpeg 解码后的 16-bit 小端单声道 WAV；只用于本测试，不参与 App 代码。 */
    private fun readMonoWav(file: File): Pair<FloatArray, Int> {
        AudioSystem.getAudioInputStream(file).use { input ->
            val format = input.format
            require(format.channels == 1) { "${file.name} 不是单声道：${format.channels}" }
            require(format.sampleSizeInBits == 16) { "${file.name} 不是 16-bit：${format.sampleSizeInBits}" }
            require(!format.isBigEndian) { "${file.name} 不是小端 PCM" }
            val bytes = input.readAllBytes()
            val count = bytes.size / 2
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val samples = FloatArray(count) { buffer.getShort() / 32768.0f }
            return samples to format.sampleRate.toInt()
        }
    }

    private fun parseName(name: String): SampleInfo {
        val match = NAME.matchEntire(name) ?: error("不符合预期的样本名：$name")
        val zone = match.groupValues[1]
        val layer = match.groupValues[2]
        val note = match.groupValues[3]
        val stringNumber = checkNotNull(NOTE_STRING[note]) { "未知空弦音名：$note" }
        val layerIndex = when (layer) {
            "Vel01Finger" -> 1
            "Vel02Pick" -> 2
            "Vel03Pick" -> 3
            else -> error("未知动态层：$layer")
        }
        return SampleInfo(zone, layer, note, stringNumber, layerIndex)
    }

    private fun round1(v: Double): String = String.format("%.1f", v)

    private companion object {
        const val BLOCK_SAMPLES = 512
        const val MAX_SECONDS = 4.0
        const val SETTLE_SECONDS = 0.35
        const val LAYER_SPREAD_CENTS = 5.0

        val NOTE_STRING = mapOf("E2" to 6, "A2" to 5, "D3" to 4, "G3" to 3, "B3" to 2, "E4" to 1)

        val NAME = Regex(
            "INSGuitarNylon_(StringLowE|StringA|StringD|StringG|StringB|StringHighE)_" +
                "(Vel01Finger|Vel02Pick|Vel03Pick)_(E2|A2|D3|G3|B3|E4)_01\\.wav",
        )
    }
}
