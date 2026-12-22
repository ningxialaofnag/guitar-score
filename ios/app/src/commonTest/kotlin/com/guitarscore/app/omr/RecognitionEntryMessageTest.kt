package com.guitarscore.app.omr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class RecognitionEntryMessageTest {
    @Test
    fun everyRecognitionSourceShowsUnavailableOrFailedReason() {
        for (source in RecognitionSource.entries) {
            assertEquals(
                "${source.label}不可用：没有权限",
                recognitionPickFailureMessage(source, RecognitionPickResult.Unavailable("没有权限")),
            )
            assertEquals(
                "${source.label}失败：读取失败",
                recognitionPickFailureMessage(source, RecognitionPickResult.Failed("读取失败")),
            )
        }
    }

    @Test
    fun sourceCancelStaysSilentAndPickedHandsOffToNewRecognition() {
        val picked = RecognitionPickResult.Picked(PickedRecognitionFile("page.png", byteArrayOf(1)))
        for (source in RecognitionSource.entries) {
            assertNull(recognitionPickFailureMessage(source, RecognitionPickResult.Cancelled))
            assertNull(recognitionPickFailureMessage(source, picked))
        }
    }
}
