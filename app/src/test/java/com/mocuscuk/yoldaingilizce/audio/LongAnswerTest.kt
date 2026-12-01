package com.mocuscuk.yoldaingilizce.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LongAnswerTest {
    @Test
    fun joinsPiecesInOrder() {
        val all = LongAnswer.join(listOf(listOf("I would like to"), listOf("book a table", "look a table")))
        assertEquals("I would like to book a table", all.first())
        assertTrue("I would like to look a table" in all)
    }

    @Test
    fun skipsEmptyPieces() {
        assertEquals(listOf("hello there"), LongAnswer.join(listOf(listOf("hello"), emptyList(), listOf("there"))))
        assertEquals(emptyList<String>(), LongAnswer.join(emptyList()))
    }

    @Test
    fun closingTamamFinishesAndIsDropped() {
        assertTrue(LongAnswer.endsWithDone("I went to the market tamam"))
        assertTrue(LongAnswer.endsWithDone("Tamamdır."))
        assertFalse(LongAnswer.endsWithDone("I went to the market"))
        assertFalse(LongAnswer.endsWithDone("tamam I went"))
        assertEquals("I went to the market", LongAnswer.stripDone("I went to the market, tamam"))
        assertEquals(listOf("I went home"), LongAnswer.join(listOf(listOf("I went"), listOf("home tamam"))))
        // Only "tamam": nothing was answered.
        assertEquals(emptyList<String>(), LongAnswer.join(listOf(listOf("tamam"))))
    }

    @Test
    fun shortCommandsAreNotContinued() {
        assertTrue(LongAnswer.isQuickCommand(listOf("bitir")))
        assertTrue(LongAnswer.isQuickCommand(listOf("tekrar")))
        assertTrue(LongAnswer.isQuickCommand(listOf("stop")))
        assertFalse(LongAnswer.isQuickCommand(listOf("I think")))
        assertFalse(LongAnswer.isQuickCommand(listOf("please stop the car here")))
    }

    @Test
    fun keepsAtMostFiveCandidates() {
        val all = LongAnswer.join(listOf(listOf("a", "b", "c"), listOf("d", "e", "f", "g")))
        assertEquals(5, all.size)
        assertEquals("a d", all.first())
    }
}
