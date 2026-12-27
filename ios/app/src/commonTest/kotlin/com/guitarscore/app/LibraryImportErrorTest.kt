package com.guitarscore.app

import com.guitarscore.contract.ParseErrorCode
import com.guitarscore.contract.ParseException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryImportErrorTest {
    private val forbidden = listOf("parse failed", "invalid_format", "at ?", "Exception", "错误码")

    @Test
    fun every_parse_error_gets_a_curated_title_and_actionable_message() {
        for (code in ParseErrorCode.entries) {
            val failure = libraryImportFailureFor(
                ParseException(code, "debug-detail-that-users-must-not-see at ?"),
            )
            assertTrue(failure.title.isNotBlank())
            assertTrue(failure.message.length > 10)
            for (token in forbidden) {
                assertFalse(failure.title.contains(token, ignoreCase = true), "$code: ${failure.title}")
                assertFalse(failure.message.contains(token, ignoreCase = true), "$code: ${failure.message}")
            }
            assertFalse(failure.message.contains("debug-detail"), "$code 不应显示解析器内部消息")
        }
    }

    @Test
    fun unknown_failure_does_not_echo_exception_name_or_message() {
        val failure = libraryImportFailureFor(IllegalStateException("IOException: /private/secret/path"))
        assertEquals("导入没有完成", failure.title)
        assertFalse(failure.message.contains("IOException"))
        assertFalse(failure.message.contains("/private"))
    }

    @Test
    fun unsafe_internal_identifier_is_explained_without_raw_require_text() {
        val failure = libraryImportFailureFor(IllegalArgumentException("score_id 只允许字母..."))
        assertEquals("这份乐谱的曲目信息无法保存", failure.title)
        assertFalse(failure.message.contains("score_id"))
        assertFalse(failure.message.contains("只允许"))
    }
}
