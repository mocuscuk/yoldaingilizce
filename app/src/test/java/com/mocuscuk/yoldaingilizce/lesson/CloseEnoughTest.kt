package com.mocuscuk.yoldaingilizce.lesson

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloseEnoughTest {
    private val fixed = "Yesterday I went to work."
    private val said = "Yesterday I go to work."

    @Test
    fun `the right sentence counts, punctuation and capitals aside`() {
        assertTrue(closeEnough("yesterday i went to work", fixed, said))
    }

    @Test
    fun `the old mistake does not count`() {
        assertFalse(closeEnough("yesterday I go to work", fixed, said))
    }

    @Test
    fun `a dropped small word still counts in a long sentence`() {
        val long = "I have been working at this company for five years now."
        assertTrue(closeEnough("I have been working at company for five years now", long, "I am working at this company since five years."))
    }

    @Test
    fun `a long sentence missing the corrected word does not count`() {
        val long = "I have been working at this company for five years now."
        assertFalse(closeEnough("I am working at this company for five years now", long, "I am working at this company for five years now."))
    }

    @Test
    fun `silence or noise does not count`() {
        assertFalse(closeEnough("", fixed, said))
        assertFalse(closeEnough("went", fixed, said))
    }
}
