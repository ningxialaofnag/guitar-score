package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertSame

class ScanPageOrderTest {

    private fun photo(id: Int) = ByteArray(4) { id.toByte() }

    @Test
    fun moveToLaterPageChangesOnlyThatOnePosition() {
        val p1 = photo(1)
        val p2 = photo(2)
        val p3 = photo(3)
        val pages = listOf(p1, p2, p3)

        val moved = moveScanPage(pages, fromIndex = 0, toIndex = 1)

        assertEquals(3, moved.size)
        assertSame(p2, moved[0])
        assertSame(p1, moved[1])
        assertSame(p3, moved[2])
    }

    @Test
    fun moveBackwardCarriesTheWholePhotoToTheEarlierPosition() {
        val pages = listOf(photo(1), photo(2), photo(3), photo(4))

        val moved = moveScanPage(pages, fromIndex = 3, toIndex = 1)

        assertContentEquals(listOf(1, 4, 2, 3), moved.map { it[0].toInt() })
    }

    @Test
    fun moveAtEdgesOrWithInvalidIndexLeavesTheSameListUntouched() {
        val pages = listOf(photo(1), photo(2), photo(3))

        assertSame(pages, moveScanPage(pages, fromIndex = 0, toIndex = 0))
        assertSame(pages, moveScanPage(pages, fromIndex = 0, toIndex = -1))
        assertSame(pages, moveScanPage(pages, fromIndex = 2, toIndex = 3))
        assertSame(pages, moveScanPage(pages, fromIndex = 8, toIndex = 0))
        val empty = emptyList<ByteArray>()
        assertSame(empty, moveScanPage(empty, fromIndex = 0, toIndex = 0))
    }

    @Test
    fun removeDropsOnlyTheChosenPhotoAndKeepsOrder() {
        val pages = listOf(photo(1), photo(2), photo(3))

        val remaining = removeScanPage(pages, index = 1)

        assertContentEquals(listOf(1, 3), remaining.map { it[0].toInt() })
    }

    @Test
    fun removingOutOfRangeOrTheLastPhotoIsANoOp() {
        val one = listOf(photo(7))
        val two = listOf(photo(1), photo(2))

        assertSame(one, removeScanPage(one, index = 0))
        assertSame(two, removeScanPage(two, index = -1))
        assertSame(two, removeScanPage(two, index = 2))
    }

    @Test
    fun removingUntilOneLeftStillAllowsReorderingIt() {
        var pages: List<ByteArray> = listOf(photo(1), photo(2))
        pages = removeScanPage(pages, index = 0)
        assertEquals(1, pages.size)
        assertSame(pages, removeScanPage(pages, index = 0))
        assertSame(pages, moveScanPage(pages, fromIndex = 0, toIndex = 0))
    }
}
