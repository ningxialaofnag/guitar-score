package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SetlistsTest {
    private fun sample() = listOf(
        Setlist("setlist-1", "晚间练习", listOf("a", "b", "c")),
        Setlist("setlist-3", "演出曲目"),
    )

    @Test
    fun validatesNameByTrimCollapseLengthAndDuplicate() {
        val existing = listOf(Setlist("one", "晚间练习"), Setlist("two", "Recital"))
        assertEquals(SetlistNameError.EMPTY, validateSetlistName("  \n ", existing))
        assertEquals(SetlistNameError.TOO_LONG, validateSetlistName("字".repeat(41), existing))
        assertEquals(SetlistNameError.DUPLICATE, validateSetlistName(" 晚间练习 ", existing))
        assertEquals(SetlistNameError.DUPLICATE, validateSetlistName("recital", existing))
        assertNull(validateSetlistName("晚间练习", existing, editingId = "one"))
        assertNull(validateSetlistName("新 名", existing))
        assertEquals("新 名", cleanSetlistName("  新\n 名  "))
    }

    @Test
    fun newIdTakesNextPositiveSuffixEvenAfterGapOrClockFreeData() {
        assertEquals("setlist-1", newSetlistId(emptyList()))
        assertEquals("setlist-2", newSetlistId(listOf(Setlist("setlist-1", "一"))))
        assertEquals("setlist-4", newSetlistId(sample()))
        assertEquals("setlist-1", newSetlistId(listOf(Setlist("custom", "一"))))
    }

    @Test
    fun addingTwiceOrEmptyIdDoesNotDuplicateOrReuseAnotherSetlist() {
        val once = addScoreToSetlist(sample(), "setlist-1", "d")
        assertEquals(listOf("a", "b", "c", "d"), once.first().scoreIds)
        assertEquals(once, addScoreToSetlist(once, "setlist-1", "d"))
        assertEquals(once, addScoreToSetlist(once, "setlist-1", ""))
        assertEquals(sample(), addScoreToSetlist(sample(), "missing", "d"))
    }

    @Test
    fun moveChangesOrderOnlyInsideTargetSetlistAndRejectsBoundaries() {
        val moved = moveSetlistScore(sample(), "setlist-1", 2, -1)
        assertEquals(listOf("a", "c", "b"), moved.first().scoreIds)
        assertEquals(listOf("b", "a", "c"), moveSetlistScore(sample(), "setlist-1", 0, 1).first().scoreIds)
        assertEquals(sample(), moveSetlistScore(sample(), "setlist-1", 0, -1))
        assertEquals(sample(), moveSetlistScore(sample(), "setlist-1", 2, 1))
        assertEquals(sample(), moveSetlistScore(sample(), "setlist-1", 99, -1))
        assertEquals(emptyList<String>(), moved.last().scoreIds)
        assertEquals(sample(), moveSetlistScore(sample(), "missing", 1, -1))
    }

    @Test
    fun removeAndPruneNeverTouchOtherSetlists() {
        val removed = removeScoreFromSetlist(sample(), "setlist-1", "b")
        assertEquals(listOf("a", "c"), removed.first().scoreIds)
        assertEquals(listOf("a", "c"), pruneSetlistScores(sample(), setOf("a", "c", "z")).first().scoreIds)
        assertEquals(sample(), pruneSetlistScores(sample(), setOf("a", "b", "c", "z")))
        assertEquals(sample(), removeScoreFromSetlist(sample(), "missing", "b"))
    }

    @Test
    fun renameDeleteAndStrictNameGuard() {
        val renamed = renameSetlist(sample(), "setlist-3", "  周六 演出 ")
        assertEquals("周六 演出", renamed.last().name)
        assertEquals(sample(), renameSetlist(sample(), "setlist-3", "晚间练习"))
        assertEquals(sample(), renameSetlist(sample(), "setlist-3", "  "))
        assertEquals(sample(), renameSetlist(sample(), "missing", "另一个名字"))
        assertEquals(listOf("setlist-3"), deleteSetlist(sample(), "setlist-1").map { it.id })
    }

    @Test
    fun codecRoundTripsUnicodeSpacesEmptyMembersAndKeepsOrder() {
        val list = listOf(
            Setlist("setlist-1", "晚间 练习 🎸", listOf("score-a", "含 空格", "x")),
            Setlist("setlist-2", "空的", emptyList()),
        )
        val encoded = encodeSetlists(list)
        assertTrue(encoded.startsWith(SETLISTS_FORMAT + "\n"))
        assertEquals(list, decodeSetlists(encoded))
        assertEquals(emptyList(), decodeSetlists(null))
        assertEquals(emptyList(), decodeSetlists(""))
        assertEquals(emptyList(), decodeSetlists("bad\n"))
        assertEquals(emptyList(), decodeSetlists(encoded.replace("GSSL1", "GSSL2")))
    }

    @Test
    fun codecRejectsDuplicateIdsAndDirtyMembers() {
        assertNull(decodeSetlistsStrict("bad\n"))
        val record = encodeSetlists(listOf(Setlist("setlist-1", "一", listOf("a")))).lines()[1]
        val duplicateMembers = record.split(' ').let { it[0] + " " + it[1] + " " + it[2] + "," + it[2] }
        assertNull(decodeSetlistsStrict("GSSL1\n$duplicateMembers\n"))
        val emptyMember = record.split(' ').let { it[0] + " " + it[1] + " " }
        assertNull(decodeSetlistsStrict("GSSL1\n$emptyMember\n"))
        val duplicateIds = encodeSetlists(
            listOf(Setlist("setlist-1", "一"), Setlist("setlist-1", "二")),
        )
        assertNull(decodeSetlistsStrict(duplicateIds))
        assertEquals(emptyList(), decodeSetlists(duplicateIds))
        assertNull(decodeSetlistsStrict("GSSL1\nc2V0bGlzdC0x  -\n"))
    }

}
