package com.mocuscuk.yoldaingilizce.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandsTest {
    @Test
    fun leavingTheTestIsUnderstood() {
        for (said in listOf("çık", "testten çık", "testi bırak", "bitir")) {
            assertEquals(said, VoiceCommands.Command.END, VoiceCommands.parse(listOf(said)))
        }
    }

    @Test
    fun answersStillWork() {
        assertEquals(VoiceCommands.Command.YES, VoiceCommands.parse(listOf("evet")))
        assertEquals(VoiceCommands.Command.NO, VoiceCommands.parse(listOf("hayır")))
    }
}
