package com.example.howl

import org.junit.Assert.*
import org.junit.Test

class RecentFileBookTest {
    private var ids = 0
    private fun book() = RecentFileBook(emptyList(), { "opaque-${ids++}" })
    @Test fun openingAgainKeepsIdentityAndAliasWhileMovingToFront() {
        val book = book()
        book.opened("content://one", "one.hwl")
        val first = book.entries.single()
        book.opened("content://two", "two.hwl")
        book.opened("content://one", "renamed.hwl")
        assertEquals(first.id, book.entries.first().id)
        assertEquals(first.number, book.entries.first().number)
        assertEquals(2, book.entries.size)
    }
    @Test fun boundedHistoryDoesNotReuseEvictedAliases() {
        val book = book()
        repeat(25) { book.opened("content://$it", "$it.hwl") }
        assertEquals(20, book.entries.size)
        assertEquals(25, book.entries.first().number)
        assertFalse(book.entries.any { it.uri == "content://0" })
    }
    @Test fun reconstructionKeepsNumbersAndAvailability() {
        val book = book()
        book.opened("content://one", "one.hwl")
        val id = book.entries.single().id
        book.unavailable(id)
        val restored = RecentFileBook(book.entries, { "new" })
        assertFalse(restored.entries.single().available)
        restored.opened("content://two", "two.hwl")
        assertEquals(2, restored.entries.first().number)
        restored.opened("content://one", "one.hwl")
        assertTrue(restored.entries.first().available)
        assertEquals(id, restored.entries.first().id)
    }
    @Test fun publicDisplayNamesNeverContainDirectoriesOrControlCharacters() {
        val book = book()
        book.opened("content://private/location", "C:\\private\\subfolder\\name\n.hwl")
        assertEquals("name.hwl", book.entries.single().name)
        book.opened("content://other", "a/" + "x".repeat(100))
        assertEquals(80, book.entries.first().name.length)
    }
    @Test fun forgetAndClearRemovePrivateReferences() {
        val book = book()
        book.opened("content://one", "one.hwl")
        book.forget(book.entries.single().id)
        assertTrue(book.entries.isEmpty())
        book.opened("content://two", "two.hwl")
        book.clear()
        assertTrue(book.entries.isEmpty())
    }
}
