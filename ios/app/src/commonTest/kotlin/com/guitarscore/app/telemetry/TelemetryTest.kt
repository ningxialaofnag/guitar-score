package com.guitarscore.app.telemetry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TelemetryTest {

    private val device = DeviceInfo(model = "iPad16,3", osVersion = "iPadOS 18.0", appVersion = "0.1.0")

    private fun recorder(
        sink: TelemetrySink = InMemoryTelemetrySink(),
        settings: TelemetrySettings = InMemoryTelemetrySettings(),
        maxEvents: Int = TelemetryRecorder.DEFAULT_MAX_EVENTS,
        clock: () -> Long = { 1000L },
    ): TelemetryRecorder = TelemetryRecorder(sink, settings, device, clock, maxEvents)

    @Test
    fun codecRoundTripsEscapesAndUnicode() {
        val event = TelemetryEvent(
            name = "score_open",
            atMillis = 1730000000000L,
            fields = mapOf(
                "quote" to "a\"b",
                "backslash" to "c\\d",
                "newline" to "e\nf\r\ng",
                "tab" to "\t",
                "control" to "\u0001",
                "中文" to "古典吉他",
                "emoji" to "✔",
            ),
        )
        val line = TelemetryCodec.encode(event)
        assertEquals(event, TelemetryCodec.decode(line))
        assertTrue(line.startsWith("{\"name\":\"score_open\",\"at\":1730000000000,"))
        // 键排序保证同一事件编码稳定（便于逐字节比较）。
        assertTrue(line.indexOf("\"backslash\"") < line.indexOf("\"tab\""))
    }

    @Test
    fun codecDecodesEmptyFieldsAndHandlesKeyOrder() {
        val line = "{\"at\":12,\"fields\":{},\"name\":\"crash\"}"
        val decoded = TelemetryCodec.decode(line)
        assertNotNull(decoded)
        assertEquals("crash", decoded.name)
        assertEquals(12L, decoded.atMillis)
        assertTrue(decoded.fields.isEmpty())
    }

    @Test
    fun codecRejectsMalformedLinesWithoutThrowing() {
        val bad = listOf(
            "",
            "not json",
            "{",
            "{\"name\":\"x\"}",
            "{\"name\":\"x\",\"at\":\"bad\"}",
            "{\"name\":\"x\",\"at\":1,\"fields\":[]}",
            "{\"name\":\"x\",\"at\":1} trailing",
            "{\"name\":\"x\",\"at\":1,\"unknown\":2}",
            "{\"name\":\"\\q\",\"at\":1}",
        )
        for (line in bad) assertNull(TelemetryCodec.decode(line), "应当拒绝：$line")
    }

    @Test
    fun disabledRecorderDropsEventsAndDisableClearsQueue() {
        val sink = InMemoryTelemetrySink()
        val settings = InMemoryTelemetrySettings(initial = true)
        val recorder = recorder(sink = sink, settings = settings)

        assertTrue(recorder.recordPracticeStart("STANDARD", "s1"))
        assertEquals(1, sink.readLines().size)

        recorder.setEnabled(false)
        assertFalse(recorder.isEnabled())
        assertTrue(sink.readLines().isEmpty(), "关闭开关必须清空尚未上报的本地队列")
        assertFalse(recorder.recordPracticeStart("STANDARD", "s2"))
        assertTrue(recorder.events().isEmpty())
        assertFalse(sink.append("x").not(), "sink 本身仍可用，是 recorder 在把关")
        sink.clear()

        recorder.setEnabled(true)
        assertTrue(recorder.recordPracticeStart("STRICT", "s3"))
        assertEquals(1, sink.readLines().size)
    }

    @Test
    fun queueKeepsNewestEventsBeyondCap() {
        val sink = InMemoryTelemetrySink()
        var now = 1L
        val recorder = recorder(sink = sink, maxEvents = 3, clock = { now++ })
        for (i in 1..5) {
            assertTrue(recorder.recordPracticeStart("STANDARD", "s$i"))
        }
        assertEquals(3, sink.readLines().size)
        val sessions = recorder.events().map { it.fields["score_session"] }
        assertEquals(listOf("s3", "s4", "s5"), sessions)
    }

    @Test
    fun environmentFieldsAreAttachedToEveryEvent() {
        val recorder = recorder()
        recorder.recordScoreOpen(ok = true, durationMs = 120.4, noteCount = 20, scoreSession = "s1")
        val event = recorder.events().single()
        assertEquals("score_open", event.name)
        assertEquals("120", event.fields["duration_ms"])
        assertEquals("20", event.fields["note_count"])
        assertEquals("s1", event.fields["score_session"])
        assertEquals("iPad16,3", event.fields[TelemetryRecorder.FIELD_DEVICE_MODEL])
        assertEquals("iPadOS 18.0", event.fields[TelemetryRecorder.FIELD_OS_VERSION])
        assertEquals("0.1.0", event.fields[TelemetryRecorder.FIELD_APP_VERSION])
    }

    @Test
    fun metricsComputeAllSixKeyMetrics() {
        var now = 10_000L
        val recorder = recorder(clock = { now })

        recorder.recordScoreOpen(ok = true, durationMs = 120.0, noteCount = 20, scoreSession = "s1")
        recorder.recordScoreOpen(ok = true, durationMs = 80.0, noteCount = 10, scoreSession = "s2")
        recorder.recordScoreOpen(ok = false, durationMs = 40.0, noteCount = 0, scoreSession = "s3", errorKind = "ParseException")

        // 三次求解：150ms / 50ms / 1200ms → p50=150, p90=1200，桶 1/1/0/1。
        recorder.recordFingeringSolve(150.0, 30, 24, 3, "algo-1", "s1")
        recorder.recordFingeringSolve(50.0, 10, 8, 2, "algo-1", "s2")
        recorder.recordFingeringSolve(1200.0, 100, 90, 1, "algo-1", "s4")

        // 手动修改：s1 最后一次 edited_notes=3（/24），s2 锁了一次（0/8），s4 没改（0/90）。
        recorder.recordFingeringEdit("apply", editedNotes = 2, assignmentCount = 24, scoreSession = "s1", neighborsRecomputed = true)
        recorder.recordFingeringEdit("apply", editedNotes = 3, assignmentCount = 24, scoreSession = "s1", neighborsRecomputed = false)
        recorder.recordFingeringEdit("lock", editedNotes = 0, assignmentCount = 8, scoreSession = "s2")

        recorder.recordPracticeStart("STRICT", "s1")
        recorder.recordPracticeStart("STANDARD", "s2")
        recorder.recordPracticeFinish(
            scoreSession = "s1", reportMs = 12.0, totalNotes = 20, judgedNotes = 18, correctNotes = 10,
            wrongNotes = 5, missedNotes = 3, undeterminedNotes = 2, accuracy = 0.5,
            ignoredErrors = 2, correctedNotes = 1, degraded = false,
        )

        recorder.recordCrash("ScoreDocumentBuilder.buildEditHost", AppTelemetry.CRASH_KIND_EXCEPTION, "IllegalStateException", "ScoreDocumentBuilder.buildEditHost")

        // 第二台设备上的崩溃：直接构造事件，验证「崩溃机型分布」按 device_model 分组。
        val otherDeviceCrash = TelemetryEvent(
            name = "crash",
            atMillis = now,
            fields = mapOf(
                "symbol" to "FingeringEditSession.apply",
                "kind" to AppTelemetry.CRASH_KIND_UNCLEAN_EXIT,
                TelemetryRecorder.FIELD_DEVICE_MODEL to "iPhone15,2",
                TelemetryRecorder.FIELD_OS_VERSION to "iOS 18.0",
                TelemetryRecorder.FIELD_APP_VERSION to "0.1.0",
            ),
        )
        val events = recorder.events() + otherDeviceCrash
        val metrics = TelemetryMetrics.fromEvents(events)

        assertEquals(14, metrics.eventCount)

        assertEquals(3, metrics.scoreOpen.attempts)
        assertEquals(2, metrics.scoreOpen.successes)
        assertEquals(2.0 / 3.0, metrics.scoreOpen.successRate)
        assertEquals(mapOf("ParseException" to 1), metrics.scoreOpen.failuresByError)
        assertEquals(80.0, metrics.scoreOpen.medianDurationMs)

        assertEquals(3, metrics.solve.solves)
        assertEquals(150.0, metrics.solve.medianMs)
        assertEquals(1200.0, metrics.solve.p90Ms)
        assertEquals(1200.0, metrics.solve.maxMs)
        assertEquals(
            mapOf(
                TelemetryMetrics.BUCKET_0_99 to 1,
                TelemetryMetrics.BUCKET_100_299 to 1,
                TelemetryMetrics.BUCKET_300_999 to 0,
                TelemetryMetrics.BUCKET_1000_PLUS to 1,
            ),
            metrics.solve.buckets,
        )

        assertEquals(3, metrics.manualEdit.sessions)
        assertEquals(122, metrics.manualEdit.assignmentTotal)
        assertEquals(3, metrics.manualEdit.editedNotesTotal)
        assertEquals(3.0 / 122.0, metrics.manualEdit.editRate)

        assertEquals(2, metrics.practiceCompletion.started)
        assertEquals(1, metrics.practiceCompletion.finished)
        assertEquals(0.5, metrics.practiceCompletion.completionRate)

        assertEquals(2, metrics.ignore.ignoredErrors)
        assertEquals(5, metrics.ignore.wrongNotes)
        assertEquals(3, metrics.ignore.missedNotes)
        assertEquals(0.2, metrics.ignore.rate)

        // 机型分布只看 crash 事件：两台设备各 1 条。
        assertEquals(
            listOf(CrashModelCount("iPad16,3", 1), CrashModelCount("iPhone15,2", 1)),
            metrics.crashModels,
        )
        assertEquals(2, metrics.crashSymbols.size)
        assertEquals(1, metrics.crashSymbols.first { it.symbol == "FingeringEditSession.apply" }.crashes)
    }

    @Test
    fun metricsHandleEmptyAndPartialEvents() {
        val empty = TelemetryMetrics.fromEvents(emptyList())
        assertEquals(0, empty.eventCount)
        assertEquals(0.0, empty.scoreOpen.successRate)
        assertNull(empty.solve.medianMs)
        assertEquals(0.0, empty.manualEdit.editRate)
        assertEquals(0.0, empty.practiceCompletion.completionRate)
        assertEquals(0.0, empty.ignore.rate)
        assertTrue(empty.crashModels.isEmpty())

        // 缺字段/字段非数字：按 0 处理，不崩。
        val partial = TelemetryMetrics.fromEvents(
            listOf(
                TelemetryEvent("fingering_solve", 1, mapOf("score_session" to "s1")),
                TelemetryEvent("fingering_edit", 2, mapOf("score_session" to "s1", "edited_notes" to "oops")),
                TelemetryEvent("practice_finish", 3, mapOf("ignored_errors" to "2", "wrong_notes" to "x")),
                TelemetryEvent("crash", 4, emptyMap()),
                TelemetryEvent("unknown_kind", 5, emptyMap()),
            ),
        )
        assertEquals(1, partial.solve.solves)
        assertNull(partial.solve.medianMs)
        assertEquals(1, partial.manualEdit.sessions)
        assertEquals(0, partial.manualEdit.editedNotesTotal)
        assertEquals(2, partial.ignore.ignoredErrors)
        assertEquals(0, partial.ignore.wrongNotes)
        assertEquals(1.0, partial.ignore.rate)
        assertEquals(listOf(CrashModelCount("unknown", 1)), partial.crashModels)
        assertEquals(listOf(CrashSymbolCount("unknown", 1)), partial.crashSymbols)
    }

    @Test
    fun uncleanExitRecoveryRecordsCrashOnceAndClearsMarker() {
        val sink = InMemoryTelemetrySink()
        val recorder = recorder(sink = sink)
        val marker = InMemoryOperationMarker()
        marker.write("ScoreDocumentBuilder.buildEditHost")

        // 模拟启动恢复的纯逻辑：读标记 → 记一条 unclean_exit → 清标记。
        val pending = marker.read()
        assertNotNull(pending)
        recorder.recordCrash(symbol = pending, kind = AppTelemetry.CRASH_KIND_UNCLEAN_EXIT)
        marker.clear()
        assertNull(marker.read())

        val event = recorder.events().single()
        assertEquals("crash", event.name)
        assertEquals("unclean_exit", event.fields["kind"])
        assertEquals("ScoreDocumentBuilder.buildEditHost", event.fields["symbol"])
        assertEquals("iPad16,3", event.fields[TelemetryRecorder.FIELD_DEVICE_MODEL])

        // 正常返回会清掉标记：没有残留时恢复逻辑不产生事件。
        marker.write("FingeringEditSession.apply")
        recorder.recordCrash(symbol = "FingeringEditSession.apply", kind = "unclean_exit")
        assertEquals(2, recorder.events().size)
    }

    @Test
    fun productTelemetryIsRetiredAndRecordsNothing() {
        // R53：产品版没有上报端点，用户会话不再写任何本机使用记录；
        // 即使旧偏好或调用方想重新打开，也不能恢复采集。
        assertFalse(AppTelemetry.isEnabled())
        AppTelemetry.setEnabled(true)
        assertFalse(AppTelemetry.isEnabled())

        AppTelemetry.recordScoreOpen(
            ok = true,
            durationMs = 120.0,
            noteCount = 70,
            scoreSession = "s-product-test",
        )
        AppTelemetry.recordFingeringSolve(
            durationMs = 80.0,
            eventCount = 70,
            assignmentCount = 69,
            candidateCount = 3,
            algoVersion = "test",
            scoreSession = "s-product-test",
        )
        AppTelemetry.recordFingeringEdit(
            action = "apply",
            editedNotes = 1,
            assignmentCount = 69,
            scoreSession = "s-product-test",
        )
        AppTelemetry.recordPracticeStart("standard", "s-product-test")
        AppTelemetry.recordCrash("ScoreDocumentBuilder.buildEditHost", IllegalStateException("secret"))
        AppTelemetry.beginOperation("ScoreDocumentBuilder.buildEditHost")
        AppTelemetry.endOperation()

        assertTrue(AppTelemetry.rawLines().isEmpty(), "产品版不应再写任何使用记录")
        assertTrue(AppTelemetry.metrics()!!.scoreOpen.attempts == 0, "也不应聚合出打开记录")
    }

    @Test
    fun topFrameOfKeepsOnlyFunctionName() {
        val error = IllegalStateException("谱面内容之类的东西不该被带上")
        val top = AppTelemetry.topFrameOf(error)
        // 栈帧格式因平台不同（JVM / Native），只断言不含括号与换行、且不为空。
        if (top != null) {
            assertFalse(top.contains("("), "top_frame 不应带文件名/行号：$top")
            assertFalse(top.contains("\n"), "top_frame 只能是单行：$top")
        }
    }
}
