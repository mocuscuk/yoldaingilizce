package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.VoiceCommands
import com.mocuscuk.yoldaingilizce.data.ErrorBook
import com.mocuscuk.yoldaingilizce.data.Languages
import com.mocuscuk.yoldaingilizce.data.plain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GreekTest {
    @After
    fun backToEnglish() {
        Languages.current = Languages.EN
    }

    @Test
    fun `accents, final sigma and the greek question mark do not stop a match`() {
        assertEquals("πωσ σε λενε", plain("Πώς σε λένε;"))
        assertTrue(ErrorBook.same("Πού μένεις;", "που μενεις"))
        assertTrue(ErrorBook.same("ΤΟ ΣΠΙΤΙ ΕΙΝΑΙ ΜΕΓΑΛΟ", "Το σπίτι είναι μεγάλο."))
        assertFalse(ErrorBook.same("Ο φίλος μου", "Η φίλη μου"))
    }

    @Test
    fun `a greek sentence said back counts`() {
        Languages.current = Languages.EL
        val fixed = "Χθες πήγα στη δουλειά."
        val said = "Χθες πηγαίνω στη δουλειά."
        assertTrue(closeEnough("χθες πήγα στη δουλειά", fixed, said))
        assertFalse(closeEnough("χθες πηγαίνω στη δουλειά", fixed, said))
    }

    @Test
    fun `a greek word counts without its article`() {
        Languages.current = Languages.EL
        assertTrue(matchesWord("το σπίτι", listOf("σπίτι")))
        assertTrue(matchesWord("η θάλασσα", listOf("θαλασσα")))
        assertTrue(matchesWord("ο δρόμος", listOf("Ο ΔΡΟΜΟΣ")))
        assertFalse(matchesWord("το σπίτι", listOf("το σχολείο")))
    }

    @Test
    fun `greek words end the conversation only in greek`() {
        assertFalse(VoiceCommands.isEndOfChat("Τέλος"))
        Languages.current = Languages.EL
        assertTrue(VoiceCommands.isEndOfChat("Τέλος"))
        assertTrue(VoiceCommands.isEndOfChat("τελος για σημερα"))
        assertTrue(VoiceCommands.isEndOfChat("bitir"))
        assertFalse(VoiceCommands.isEndOfChat("Πάω σπίτι"))
    }

    @Test
    fun `a spoken request can switch to greek`() {
        assertEquals("lang:el:journey", Lessons.fromSearch("Yunanca çal"))
        assertEquals("lang:el:grammar", Lessons.fromSearch("yunanca gramer"))
        assertEquals("lang:el:vocab", Lessons.fromSearch("Yunanca kelime çal"))
    }
}
