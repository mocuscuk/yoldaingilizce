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

class SpanishTest {
    @After
    fun backToEnglish() {
        Languages.current = Languages.EN
    }

    @Test
    fun `accents and the opening question mark do not stop a match`() {
        assertEquals("donde esta la estacion", plain("¿Dónde está la estación?"))
        assertTrue(ErrorBook.same("¡Qué día tan bonito!", "que dia tan bonito"))
        assertFalse(ErrorBook.same("Mi amigo", "Mi amiga"))
    }

    @Test
    fun `a spanish sentence said back counts`() {
        Languages.current = Languages.ES
        val fixed = "Ayer fui al médico."
        val said = "Ayer iba al médico."
        assertTrue(closeEnough("ayer fui al medico", fixed, said))
        assertFalse(closeEnough("ayer iba al médico", fixed, said))
    }

    @Test
    fun `a spanish word counts without its article`() {
        Languages.current = Languages.ES
        assertTrue(matchesWord("el coche", listOf("coche")))
        assertTrue(matchesWord("la estación", listOf("la estacion")))
        assertTrue(matchesWord("el agua", listOf("agua")))
        assertFalse(matchesWord("el coche", listOf("la casa")))
    }

    @Test
    fun `spanish words end the conversation only in spanish`() {
        assertFalse(VoiceCommands.isEndOfChat("Adiós"))
        Languages.current = Languages.ES
        assertTrue(VoiceCommands.isEndOfChat("Adiós"))
        assertTrue(VoiceCommands.isEndOfChat("adios, hasta mañana"))
        assertTrue(VoiceCommands.isEndOfChat("Eso es todo"))
        assertTrue(VoiceCommands.isEndOfChat("bitir"))
        assertFalse(VoiceCommands.isEndOfChat("Ya está lista la cena"))
        assertFalse(VoiceCommands.isEndOfChat("Voy a casa"))
    }

    @Test
    fun `a spoken request can switch to spanish`() {
        assertEquals("lang:es:journey", Lessons.fromSearch("İspanyolca çal"))
        assertEquals("lang:es:grammar", Lessons.fromSearch("ispanyolca gramer"))
        assertEquals("lang:es:vocab", Lessons.fromSearch("Yolda Öğren'de İspanyolca kelime çal"))
        assertEquals("lang:es:topic:business", Lessons.fromSearch("iş ispanyolcası çal"))
    }
}
