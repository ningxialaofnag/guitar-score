package com.guitarscore.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LibrarySearchTest {
    @Test
    fun ignoresCaseAndLatinAccents() {
        assertEquals("francisco tarrega", librarySearchText("Francisco Tárrega"))
        assertTrue(librarySearchText("Lágrima (Preludio)").contains(librarySearchText("Lagrima")))
        assertTrue(librarySearchText("Tárrega").contains(librarySearchText("TARREGA")))
        assertEquals("c141_0-p1", librarySearchText("C141_0-p1"))
    }
}
