package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MetadataTranslationTest {

    private val sor = LibraryEntry(
        id = "sor",
        title = "Estudio en Do mayor (Op. 60 No. 1)",
        composer = "Fernando Sor（1778–1839）",
        summary = "C 大调 · 4/4 · 16 小节",
        source = LibrarySource.BUNDLED,
    )
    private val tarrega = LibraryEntry(
        id = "tarrega",
        title = "Lágrima (Preludio)",
        composer = "Fernando Sor（1778–1839）",
        summary = "3/4 · 16 小节",
        source = LibrarySource.BUNDLED,
    )
    private val chinese = LibraryEntry(
        id = "cn",
        title = "茉莉花",
        composer = "未知作曲家",
        summary = "用户导入",
        source = LibrarySource.USER,
    )

    @Test
    fun parses_mymemory_json_and_unescapes_unicode() {
        val json = """{"responseData":{"translatedText":"C\u5927\u8c03\u7ec3\u4e60\u66f2\uff08Op. 60\uff09","match":0.9},"responseStatus":200}"""
        assertEquals("C大调练习曲（Op. 60）", parseMetadataTranslationJson(json))
        assertEquals("He said \"hi\"", parseMetadataTranslationJson("""{"responseData":{"translatedText":"He said \"hi\""}}"""))
        assertNull(parseMetadataTranslationJson(null))
        assertNull(parseMetadataTranslationJson(""))
        assertNull(parseMetadataTranslationJson("""{"responseStatus":200}"""))
        assertNull(parseMetadataTranslationJson("""{"responseData":{"translatedText":""}}"""))
        assertNull(
            parseMetadataTranslationJson(
                """{"responseData":{"translatedText":"PLEASE SELECT TWO DISTINCT LANGUAGES"},"responseStatus":403}""",
            ),
        )
        assertNull(
            parseMetadataTranslationJson(
                """{"responseData":{"translatedText":"PLEASE SELECT TWO DISTINCT LANGUAGES"},"responseStatus":200}""",
            ),
        )
    }

    @Test
    fun query_encoding_and_request_url_are_percent_encoded() {
        val encoded = percentEncodeQuery("Estudio en Do mayor (Op. 60 No. 1)")
        assertEquals("Estudio%20en%20Do%20mayor%20%28Op.%2060%20No.%201%29", encoded)
        assertTrue(metadataTranslationRequestUrl("Lágrima").contains("L%C3%A1grima"))
        assertTrue(metadataTranslationRequestUrl("x").endsWith("&langpair=autodetect%7Czh-CN"))
    }

    @Test
    fun modes_parse_and_display_original_translation_or_both() {
        for (mode in MetadataTranslationMode.entries) {
            assertEquals(mode, metadataTranslationModeFromWire(mode.wire))
        }
        assertEquals(MetadataTranslationMode.ORIGINAL, metadataTranslationModeFromWire(null))
        assertEquals(MetadataTranslationMode.ORIGINAL, metadataTranslationModeFromWire("bogus"))

        val tr = MetadataTranslation(title = "C大调练习曲", composer = "费尔南多·索尔")
        assertEquals(sor.title, displayTranslatedTitle(sor, MetadataTranslationMode.ORIGINAL, tr))
        assertEquals(sor.composer, displayTranslatedComposer(sor, MetadataTranslationMode.ORIGINAL, tr))
        assertEquals("${sor.title}\nC大调练习曲", displayTranslatedTitle(sor, MetadataTranslationMode.BILINGUAL, tr))
        assertEquals("${sor.composer}\n费尔南多·索尔", displayTranslatedComposer(sor, MetadataTranslationMode.BILINGUAL, tr))
        assertEquals("C大调练习曲", displayTranslatedTitle(sor, MetadataTranslationMode.TRANSLATED, tr))
        assertEquals("费尔南多·索尔", displayTranslatedComposer(sor, MetadataTranslationMode.TRANSLATED, tr))
        // 没有译文/翻译失败时退回原文。
        assertEquals(sor.title, displayTranslatedTitle(sor, MetadataTranslationMode.TRANSLATED, null))
        assertEquals(
            sor.title,
            displayTranslatedTitle(sor, MetadataTranslationMode.TRANSLATED, MetadataTranslation(title = null)),
        )
        // 译文与原文相同（例如 C141_0-p1）时不重复显示原文。
        assertEquals(
            sor.title,
            displayTranslatedTitle(sor, MetadataTranslationMode.BILINGUAL, MetadataTranslation(title = sor.title)),
        )
        assertEquals(
            sor.title,
            displayTranslatedTitle(sor, MetadataTranslationMode.TRANSLATED, MetadataTranslation(title = sor.title)),
        )
        assertEquals(tarrega.composer, displayTranslatedComposer(tarrega, MetadataTranslationMode.BILINGUAL, null))
    }

    @Test
    fun missing_translation_calls_each_text_once_and_skips_chinese() {
        val calls = ArrayList<String>()
        val translator = MetadataTranslator { text ->
            calls.add(text)
            when (text) {
                sor.title -> "C大调练习曲（作品60号第1首）"
                tarrega.title -> "泪（前奏曲）"
                "Fernando Sor" -> "费尔南多·索尔"
                else -> null
            }
        }
        val batch = translateMissingMetadata(listOf(sor, tarrega, chinese), emptyMap(), translator)
        assertEquals(4, batch.attempted, "两个标题 + 两位作曲家字段（相同作曲家只请求一次）")
        assertEquals(0, batch.failed)
        assertEquals(2, batch.cache.size, "纯中文条目不写缓存")
        assertEquals(3, calls.size, "相同作曲家复用本次结果，只请求一次")
        assertEquals("C大调练习曲（作品60号第1首）", batch.cache["sor"]?.title)
        assertEquals("费尔南多·索尔（1778–1839）", batch.cache["sor"]?.composer)
        assertEquals("泪（前奏曲）", batch.cache["tarrega"]?.title)
        assertNull(batch.cache["cn"])

        val again = translateMissingMetadata(listOf(sor, tarrega, chinese), batch.cache, translator)
        assertEquals(0, again.attempted, "已有缓存的条目不重复请求")
        assertEquals(3, calls.size)
    }

    @Test
    fun failed_translation_keeps_no_cache_and_raw_text_stays() {
        val translator = MetadataTranslator { text ->
            if (text == sor.title) null else "费尔南多·索尔（1778–1839）"
        }
        val batch = translateMissingMetadata(listOf(sor), emptyMap(), translator)
        assertEquals(2, batch.attempted)
        assertEquals(1, batch.failed)
        assertTrue(batch.cache.isEmpty(), "标题失败时整首不缓存，下次重试")
        assertEquals(sor.title, displayTranslatedTitle(sor, MetadataTranslationMode.TRANSLATED, batch.cache["sor"]))
        assertEquals(
            "${sor.title}\n${sor.composer}",
            displayTranslatedTitle(sor, MetadataTranslationMode.BILINGUAL, null) + "\n" +
                displayTranslatedComposer(sor, MetadataTranslationMode.BILINGUAL, null),
        )

        // 部分成功后全部成功：下一次补齐后才会缓存。
        val ok = translateMissingMetadata(
            listOf(sor),
            emptyMap(),
            MetadataTranslator { "译:$it" },
        )
        assertEquals(0, ok.failed)
        assertEquals("译:${sor.title}", ok.cache["sor"]?.title)
    }

    @Test
    fun cancellationStopsFurtherRequestsAndMissingCountIgnoresPureChinese() {
        val pending = entriesNeedingMetadataTranslation(listOf(sor, tarrega, chinese), emptyMap())
        assertEquals(2, pending.size, "纯中文条目不进入待翻译数")
        assertEquals(
            1,
            entriesNeedingMetadataTranslation(
                listOf(sor, tarrega, chinese),
                mapOf("sor" to MetadataTranslation(title = "已有")),
            ).size,
        )

        val calls = ArrayList<String>()
        var active = true
        val translator = MetadataTranslator { text ->
            calls.add(text)
            active = false // 第一次请求返回后模拟用户切回原文/离开。
            "译:$text"
        }
        val batch = translateMissingMetadata(
            listOf(sor, tarrega),
            emptyMap(),
            translator,
            isActive = { active },
        )
        assertEquals(1, calls.size, "取消后不应再发作曲家或下一首的请求")
        assertEquals(1, batch.attempted)
        assertTrue(batch.cache.isEmpty(), "半首结果不写入缓存")
        assertEquals(0, batch.translatedEntries)
    }

    @Test
    fun cancelledBatchReportsCompletedEntriesSoTheyCanBePersisted() {
        val calls = ArrayList<String>()
        val snapshots = ArrayList<MetadataTranslationBatch>()
        var active = true
        val translator = MetadataTranslator { text ->
            calls.add(text)
            if (text == "Fernando Sor") {
                // 第一首的两个字段都已返回，但第二首还没开始：模拟用户此时切回原文。
                active = false
            }
            "译:$text"
        }
        val batch = translateMissingMetadata(
            listOf(sor, tarrega),
            emptyMap(),
            translator,
            { active },
            { snapshots.add(it) },
        )
        assertEquals(1, snapshots.size, "完成一首就应回传快照")
        assertEquals("译:Estudio en Do mayor (Op. 60 No. 1)", snapshots.single().cache["sor"]?.title)
        assertEquals("译:Fernando Sor（1778–1839）", snapshots.single().cache["sor"]?.composer)
        assertEquals(1, snapshots.single().translatedEntries)
        assertEquals(1, batch.cache.size)
        assertEquals(2, calls.size, "取消后不应再发下一首的请求")
    }

    @Test
    fun mixed_chinese_text_is_not_sent_and_dates_are_kept_outside_translation() {
        val calls = ArrayList<String>()
        val translator = MetadataTranslator { text ->
            calls.add(text)
            "译:$text"
        }
        assertTrue(!needsMetadataTranslation("Adelita (Mazurca) — 教学改编"), "含中文的标题不发请求")
        assertTrue(needsMetadataTranslation(sor.composer), "只含拉丁字母与年份括号的作曲家需要翻译")
        val batch = translateMissingMetadata(
            listOf(
                sor,
                LibraryEntry(
                    id = "mixed",
                    title = "Adelita (Mazurca) — 教学改编",
                    composer = "未知作曲家",
                    summary = "用户导入",
                    source = LibrarySource.USER,
                ),
            ),
            emptyMap(),
            translator,
        )
        assertEquals(2, batch.attempted, "标题 + 作曲家（标题括号不是生卒年）")
        assertEquals(0, batch.failed)
        assertEquals(
            "译:Fernando Sor（1778–1839）",
            batch.cache["sor"]?.composer,
            "只发送姓名，成功后再拼回生卒年",
        )
        assertTrue(calls.contains("Fernando Sor"), "作曲家请求应去掉年份括号")
        assertTrue(calls.none { it.contains("教学改编") }, "混合中文标题不发送")
        assertNull(batch.cache["mixed"])
    }

    @Test
    fun cache_round_trips_and_corruption_falls_back_to_empty() {
        val cache = mapOf(
            "sor" to MetadataTranslation("C大调练习曲", "费尔南多·索尔"),
            "only-title" to MetadataTranslation(title = "只有标题"),
            "empty" to MetadataTranslation(),
        )
        val encoded = encodeMetadataTranslationCache(cache)
        assertEquals(cache, decodeMetadataTranslationCache(encoded))
        assertTrue(decodeMetadataTranslationCache(null).isEmpty())
        assertTrue(decodeMetadataTranslationCache("garbage").isEmpty())
        assertTrue(decodeMetadataTranslationCache("MTR1\nnot-a-valid-line").isEmpty())
    }

    @Test
    fun bundled_scores_have_curated_accurate_translations() {
        val ids = BundledLibrary.entries.map { it.id }.toSet()
        assertEquals(ids, bundledMetadataTranslations.keys, "五首内置示范曲都应有核对译文")
        assertEquals(
            "B小调练习曲（据索尔）",
            bundledMetadataTranslations["sor-b-minor-study"]?.title,
            "Si menor 应译 B 小调，不能交给机器译成降B小调",
        )
        for (entry in BundledLibrary.entries) {
            val tr = bundledMetadataTranslations.getValue(entry.id)
            assertTrue(!tr.title.isNullOrBlank() && !tr.composer.isNullOrBlank())
        }
    }

    @Test
    fun in_memory_settings_remember_translation_mode_and_cache() {
        val settings = InMemoryScoreAnnotationSettings()
        assertEquals(MetadataTranslationMode.ORIGINAL, metadataTranslationModeFromWire(settings.loadTranslationMode()))
        settings.saveTranslationMode(MetadataTranslationMode.BILINGUAL.wire)
        assertEquals(MetadataTranslationMode.BILINGUAL, metadataTranslationModeFromWire(settings.loadTranslationMode()))
        assertNull(settings.loadTranslationCache())
        val text = encodeMetadataTranslationCache(mapOf("sor" to MetadataTranslation(title = "C大调练习曲")))
        settings.saveTranslationCache(text)
        assertEquals(text, settings.loadTranslationCache())
    }
}
