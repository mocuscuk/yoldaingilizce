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

class GermanTest {
    @After
    fun backToEnglish() {
        Languages.current = Languages.EN
    }

    @Test
    fun `umlauts and the sharp s do not stop a match`() {
        assertEquals("die strasse ist fur mich zu lang", plain("Die Straße ist für mich zu lang!"))
        assertTrue(ErrorBook.same("Ich heiße Müller.", "ich heisse muller"))
        assertFalse(ErrorBook.same("Ich sehe den Mann", "Ich sehe der Mann"))
    }

    @Test
    fun `a german sentence said back counts`() {
        Languages.current = Languages.DE
        val fixed = "Gestern bin ich ins Kino gegangen."
        val said = "Gestern habe ich ins Kino gegangen."
        assertTrue(closeEnough("gestern bin ich ins kino gegangen", fixed, said))
        assertFalse(closeEnough("gestern habe ich ins kino gegangen", fixed, said))
    }

    @Test
    fun `a german word counts without its article`() {
        Languages.current = Languages.DE
        assertTrue(matchesWord("der Bahnhof", listOf("Bahnhof")))
        assertTrue(matchesWord("die Straße", listOf("die strasse")))
        assertTrue(matchesWord("das Brötchen", listOf("ein brötchen")))
        assertFalse(matchesWord("der Bahnhof", listOf("die Schule")))
    }

    @Test
    fun `german words end the conversation only in german`() {
        assertFalse(VoiceCommands.isEndOfChat("Tschüss"))
        Languages.current = Languages.DE
        assertTrue(VoiceCommands.isEndOfChat("Tschüss"))
        assertTrue(VoiceCommands.isEndOfChat("tschuss, bis morgen"))
        assertTrue(VoiceCommands.isEndOfChat("Das ist alles"))
        assertTrue(VoiceCommands.isEndOfChat("bitir"))
        assertFalse(VoiceCommands.isEndOfChat("Das Essen ist fertig"))
        assertFalse(VoiceCommands.isEndOfChat("Ich fahre nach Hause"))
    }

    @Test
    fun `a spoken request can switch to german`() {
        assertEquals("lang:de:journey", Lessons.fromSearch("Almanca çal"))
        assertEquals("lang:de:grammar", Lessons.fromSearch("almanca gramer"))
        assertEquals("lang:de:vocab", Lessons.fromSearch("Yolda Öğren'de Almanca kelime çal"))
        assertEquals("lang:de:topic:business", Lessons.fromSearch("iş almancası çal"))
    }
}
