package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.audio.VoiceCommands
import com.mocuscuk.yoldaingilizce.data.ErrorBook
import com.mocuscuk.yoldaingilizce.data.Languages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ItalianTest {
    @After
    fun backToEnglish() {
        Languages.current = Languages.EN
    }

    @Test
    fun `accents and apostrophes do not stop a match`() {
        assertTrue(ErrorBook.same("Perché sei qui?", "perche sei qui"))
        assertTrue(ErrorBook.same("È l'amico di Marco.", "e l'amico di marco"))
        assertFalse(ErrorBook.same("Ho mangiato.", "Ho mangiata."))
    }

    @Test
    fun `english sentences compare as before`() {
        assertEquals("i'm at home", ErrorBook.normalize("I’m at home!"))
        assertEquals("she is 25", ErrorBook.normalize("She is 25."))
    }

    @Test
    fun `an italian sentence said back counts`() {
        Languages.current = Languages.IT
        val fixed = "Ieri sono andata al lavoro."
        val said = "Ieri ho andato al lavoro."
        assertTrue(closeEnough("ieri sono andata al lavoro", fixed, said))
        assertFalse(closeEnough("ieri ho andato al lavoro", fixed, said))
    }

    @Test
    fun `an italian word counts without its article`() {
        Languages.current = Languages.IT
        assertTrue(matchesWord("il tempo", listOf("tempo")))
        assertTrue(matchesWord("l'acqua", listOf("acqua")))
        assertTrue(matchesWord("la città", listOf("la citta")))
        assertFalse(matchesWord("il tempo", listOf("la tempesta")))
    }

    @Test
    fun `english words keep their own articles`() {
        assertTrue(matchesWord("the time", listOf("time")))
        assertTrue(matchesWord("to go", listOf("go")))
    }

    @Test
    fun `italian words end the conversation only in italian`() {
        assertFalse(VoiceCommands.isEndOfChat("Basta così"))
        Languages.current = Languages.IT
        assertTrue(VoiceCommands.isEndOfChat("Basta così"))
        assertTrue(VoiceCommands.isEndOfChat("bitir"))
        assertFalse(VoiceCommands.isEndOfChat("Vado a casa"))
    }

    @Test
    fun `a spoken language switches before the lesson`() {
        assertEquals("lang:it:journey", Lessons.fromSearch("Yolda İtalyanca çal"))
        assertEquals("lang:it:grammar", Lessons.fromSearch("italyanca gramer"))
        assertEquals("lang:en:vocab", Lessons.fromSearch("İngilizce kelime çal"))
        assertEquals(Lessons.GRAMMAR, Lessons.fromSearch("gramer çal"))
        assertEquals(Lessons.GRAMMAR, Lessons.fromSearch("Yolda İngilizce'de gramer çal"))
        assertEquals(Lessons.GRAMMAR, Lessons.fromSearch("Yolda Öğren'de gramer çal"))
        assertEquals("lang:it:grammar", Lessons.fromSearch("Yolda Öğren'de İtalyanca gramer çal"))
        assertEquals("lang:it:journey", Lessons.fromSearch("Yolda Öğren'de İtalyanca çal"))
    }

    @Test
    fun `language ids split into code and lesson`() {
        assertEquals("it" to Lessons.JOURNEY, Lessons.splitLanguage("lang:it"))
        assertEquals("it" to Lessons.GRAMMAR, Lessons.splitLanguage("lang:it:grammar"))
        val (code, lesson) = Lessons.splitLanguage(Lessons.VOCAB)
        assertNull(code)
        assertEquals(Lessons.VOCAB, lesson)
    }
}
