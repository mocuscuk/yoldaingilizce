package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorBookTest {
    private val day = 20_000L

    private fun withOne(): MemoryState =
        ErrorBook.add(MemoryState(), "Yesterday I go to work.", "Yesterday I went to work.", "Geçmiş zaman", "Dün işe gittim.", "past simple", day)

    @Test
    fun `a new correction is due the next day`() {
        val m = withOne()
        val e = m.errors.single()
        assertEquals("yesterday i went to work", e.id)
        assertEquals(0, e.box)
        assertEquals(day + 1, e.due)
        assertTrue(ErrorBook.due(m, day, 10).isEmpty())
        assertEquals(1, ErrorBook.due(m, day + 1, 10).size)
    }

    @Test
    fun `nothing is noted when the sentence was already right`() {
        val m = MemoryState()
        assertSame(m, ErrorBook.add(m, "I went home.", "I went home", "", "", "", day))
        assertSame(m, ErrorBook.add(m, "I went home.", "", "", "", "", day))
        assertSame(m, ErrorBook.add(m, " ", "I went home.", "", "", "", day))
    }

    @Test
    fun `the same mistake again is counted once and starts over`() {
        var m = withOne()
        m = ErrorBook.grade(m, "yesterday i went to work", true, day + 1)
        assertEquals(1, m.errors.single().box)
        m = ErrorBook.add(m, "Yesterday I goed to work", "Yesterday, I went to work!", "", "", "", day + 2)
        val e = m.errors.single()
        assertEquals(2, e.count)
        assertEquals(0, e.box)
        assertEquals("Yesterday I goed to work", e.said)
        assertEquals("Dün işe gittim.", e.tr) // kept when the new one has none
    }

    @Test
    fun `right answers climb the boxes until learned, a wrong one starts over`() {
        var m = withOne()
        val id = m.errors.single().id
        var today = day + 1
        repeat(ErrorBook.MASTERED - 1) {
            m = ErrorBook.grade(m, id, true, today)
            today = m.errors.single().due
        }
        assertFalse(m.errors.single().mastered)
        m = ErrorBook.grade(m, id, false, today)
        assertEquals(0, m.errors.single().box)
        repeat(ErrorBook.MASTERED) { m = ErrorBook.grade(m, id, true, today) }
        assertTrue(m.errors.single().mastered)
        assertEquals(0, m.openErrors)
        assertEquals(1, m.masteredErrors)
        assertTrue(ErrorBook.due(m, today + 1000, 10).isEmpty())
    }

    @Test
    fun `no answer keeps the box and asks tomorrow`() {
        var m = withOne()
        val id = m.errors.single().id
        m = ErrorBook.grade(m, id, true, day + 1)
        m = ErrorBook.grade(m, id, null, day + 5)
        assertEquals(1, m.errors.single().box)
        assertEquals(day + 6, m.errors.single().due)
    }

    @Test
    fun `the notebook keeps at most the newest open sentences`() {
        var m = MemoryState()
        for (i in 0 until ErrorBook.MAX_OPEN + 20) {
            m = ErrorBook.add(m, "I has $i apples", "I have $i apples", "", "", "", day + i)
        }
        assertEquals(ErrorBook.MAX_OPEN, m.errors.size)
        assertTrue(m.errors.none { it.fixed == "I have 0 apples" })
        assertTrue(m.errors.any { it.fixed == "I have ${ErrorBook.MAX_OPEN + 19} apples" })
    }

    @Test
    fun `remove and focus`() {
        var m = withOne()
        m = ErrorBook.add(m, "She go home", "She goes home", "", "", "", day + 3)
        assertEquals("She goes home", ErrorBook.focus(m, 1).single().fixed)
        m = ErrorBook.remove(m, "she goes home")
        assertEquals(1, m.errors.size)
    }

    @Test
    fun `a trip saved twice is kept once`() {
        var m = MemoryState()
        m = ErrorBook.saveTrip(m, TripSummary(id = 5, words = 3))
        m = ErrorBook.saveTrip(m, TripSummary(id = 5, words = 8))
        m = ErrorBook.saveTrip(m, TripSummary(id = 6, words = 1))
        assertEquals(listOf(8, 1), m.trips.map { it.words })
        repeat(ErrorBook.MAX_TRIPS + 5) { m = ErrorBook.saveTrip(m, TripSummary(id = 100L + it, words = 1)) }
        assertEquals(ErrorBook.MAX_TRIPS, m.trips.size)
    }
}
