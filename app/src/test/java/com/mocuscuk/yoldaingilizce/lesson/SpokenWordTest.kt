package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.data.Languages
import com.mocuscuk.yoldaingilizce.data.SpokenMatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SpokenWordTest {
    @Before
    fun english() {
        Languages.current = Languages.EN
    }

    @Test
    fun `a word that sounds the same counts`() {
        assertTrue(matchesWord("know", listOf("no")))
        assertTrue(matchesWord("meet", listOf("meat")))
        assertTrue(matchesWord("wait", listOf("weight")))
        assertTrue(matchesWord("new", listOf("knew")))
        assertTrue(matchesWord("see", listOf("sea")))
        assertTrue(matchesWord("to write", listOf("right")))
    }

    @Test
    fun `numbers written as digits count`() {
        assertTrue(matchesWord("four", listOf("4")))
        assertTrue(matchesWord("twenty", listOf("20")))
    }

    @Test
    fun `any of the candidates may be the right one`() {
        assertTrue(matchesWord("hope", listOf("hop", "hope it")))
        assertTrue(matchesWord("year", listOf("ear", "near", "the year")))
    }

    @Test
    fun `small slips in longer words are forgiven`() {
        assertTrue(matchesWord("plan", listOf("plane")))
        assertTrue(matchesWord("late", listOf("lake")))
        assertTrue(matchesWord("restaurant", listOf("restaurent")))
        assertTrue(matchesWord("ice cream", listOf("icecream")))
        assertTrue(matchesWord("the time", listOf("it is time")))
    }

    @Test
    fun `a different word still does not count`() {
        assertFalse(matchesWord("food", listOf("good")))
        assertFalse(matchesWord("car", listOf("cat")))
        assertFalse(matchesWord("big", listOf("bag")))
        assertFalse(matchesWord("time", listOf("I don't have much time today")))
        assertFalse(matchesWord("know", listOf("I don't know")))
    }

    @Test
    fun `contractions and numbers in sentences compare equal`() {
        assertTrue(sameAnswer("I'm going to buy 2 tickets.", "I am going to buy two tickets"))
        assertTrue(sameAnswer("I don't like it", "I do not like it."))
        assertTrue(sameAnswer("It's late", "it is late"))
        assertTrue(sameAnswer("I can't swim", "I cannot swim"))
        assertFalse(sameAnswer("I go to work", "I went to work"))
    }

    @Test
    fun `other languages keep their own words`() {
        assertEquals("ho 2 anni", SpokenMatch.words("Ho 2 anni", "it"))
        Languages.current = Languages.IT
        assertTrue(matchesWord("il tempo", listOf("tempo")))
        assertFalse(matchesWord("il tempo", listOf("la tempesta")))
        Languages.current = Languages.EN
    }
}
