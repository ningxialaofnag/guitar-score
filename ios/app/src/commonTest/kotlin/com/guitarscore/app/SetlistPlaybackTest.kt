package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals

class SetlistPlaybackTest {
    @Test
    fun only_a_non_looping_score_with_a_next_fingered_member_continues() {
        assertEquals(
            ReaderPlaybackEndAction.CONTINUE_NEXT_SCORE,
            readerPlaybackEndAction(ReaderLoopMode.OFF, "user-next-score"),
        )
        assertEquals(
            ReaderPlaybackEndAction.STOP,
            readerPlaybackEndAction(ReaderLoopMode.WHOLE, "user-next-score"),
        )
        assertEquals(
            ReaderPlaybackEndAction.STOP,
            readerPlaybackEndAction(ReaderLoopMode.PAGE, "user-next-score"),
        )
    }

    @Test
    fun last_member_and_original_next_member_never_auto_start_audio() {
        assertEquals(
            ReaderPlaybackEndAction.STOP,
            readerPlaybackEndAction(ReaderLoopMode.OFF, null),
        )
        assertEquals(
            ReaderPlaybackEndAction.NEXT_ORIGINAL_NEEDS_MANUAL_TURN,
            readerPlaybackEndAction(
                ReaderLoopMode.OFF,
                setlistOriginalMemberId("pdf-next"),
            ),
        )
        assertEquals(
            ReaderPlaybackEndAction.STOP,
            readerPlaybackEndAction(
                ReaderLoopMode.WHOLE,
                setlistOriginalMemberId("pdf-next"),
            ),
        )
    }
}
