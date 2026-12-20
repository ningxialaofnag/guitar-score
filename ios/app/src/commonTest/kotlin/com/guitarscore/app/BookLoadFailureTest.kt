package com.guitarscore.app

import com.guitarscore.contract.ParseErrorCode
import com.guitarscore.contract.ParseException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class BookLoadFailureTest {
    private val forbidden = listOf("parse failed", "invalid_format", "at ?", "Exception", "错误码")

    @Test
    fun every_parse_error_gets_plain_reason_without_internal_parser_text() {
        for (code in ParseErrorCode.entries) {
            val reason = bookLoadFailureReasonFor(
                ParseException(code, "debug-detail-that-users-must-not-see at ?"),
            )
            assertContains(reason, "曲谱")
            assertContains(reason, "曲库")
            for (token in forbidden) {
                assertFalse(reason.contains(token, ignoreCase = true), "$code: $reason")
            }
            assertFalse(reason.contains("debug-detail"), "$code 不应显示解析器内部消息")
        }
    }

    @Test
    fun invalid_format_explains_likely_damage_and_where_to_go_next() {
        val reason = bookLoadFailureReasonFor(
            ParseException(ParseErrorCode.INVALID_FORMAT, "根元素之前出现文本", offset = null),
        )
        assertContains(reason, "可能已损坏")
        assertContains(reason, "不是受支持的 MusicXML 格式")
        assertContains(reason, "返回曲库重新导入原文件")
    }

    @Test
    fun unknown_failure_does_not_echo_exception_name_or_message() {
        val reason = bookLoadFailureReasonFor(
            IllegalStateException("IOException: /private/secret/path"),
        )
        assertEquals(
            "这份曲谱暂时没能打开。可以先点「重试」；如果仍打不开，请返回曲库重新导入原文件。",
            reason,
        )
        assertFalse(reason.contains("IOException"))
        assertFalse(reason.contains("/private"))
    }

    @Test
    fun missing_book_file_reason_is_plain_and_does_not_echo_internal_id() {
        val reason = BOOK_LOAD_MISSING_FILE_REASON
        assertContains(reason, "已不在曲库里")
        assertContains(reason, "可能已被移动或删除")
        assertContains(reason, "返回曲库")
        assertContains(reason, "重新导入原文件")
        for (token in forbidden + listOf("找不到曲谱资源", "mx-book-", "musicxml")) {
            assertFalse(reason.contains(token, ignoreCase = true), "$token: $reason")
        }
    }
}
