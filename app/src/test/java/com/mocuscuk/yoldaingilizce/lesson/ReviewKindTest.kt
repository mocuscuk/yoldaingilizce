package com.mocuscuk.yoldaingilizce.lesson

import com.mocuscuk.yoldaingilizce.data.ErrorEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewKindTest {
    private fun entry(said: String, fixed: String, tr: String = "Dün işe gittim.", rule: String = "chat", box: Int = 1) =
        ErrorEntry(id = fixed.lowercase(), said = said, fixed = fixed, tr = tr, rule = rule, box = box)

    @Test
    fun `a real correction alternates the two kinds`() {
        val e = entry("Yesterday I go to work.", "Yesterday I went to work.")
        assertTrue(isCorrection(e.said, e.fixed))
        assertEquals(ReviewKind.JUDGE, reviewKind(e))
        assertEquals(ReviewKind.RECALL, reviewKind(e.copy(box = 2)))
    }

    @Test
    fun `a misheard word is never read back as is it correct`() {
        val e = entry("bread", "bridge", tr = "köprü", rule = WORD_MISTAKE)
        assertEquals(ReviewKind.RECALL, reviewKind(e))
        assertFalse(isCorrection(e.said, e.fixed))
    }

    @Test
    fun `something unrelated that was heard is asked by its meaning`() {
        val e = entry("okay okay what", "I would like a coffee, please.", tr = "Bir kahve istiyorum lütfen.")
        assertFalse(isCorrection(e.said, e.fixed))
        assertEquals(ReviewKind.RECALL, reviewKind(e))
    }

    @Test
    fun `without a Turkish meaning only is it correct is possible`() {
        assertEquals(ReviewKind.JUDGE, reviewKind(entry("okay okay what", "I would like a coffee.", tr = "", box = 0)))
    }
}
