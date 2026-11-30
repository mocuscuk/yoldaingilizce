package com.mocuscuk.yoldaingilizce.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentCheckTest {
    @Test
    fun words() {
        assertTrue(ContentCheck.word(Word("borrow", "ödünç almak", "Can I borrow your pen?", "A2")))
        assertTrue(ContentCheck.word(Word("get on", "binmek / geçinmek", "We get on the bus at eight.", "A2")))
        assertFalse(ContentCheck.word(Word("", "ödünç almak", "Can I borrow your pen?", "A2")))
        assertFalse(ContentCheck.word(Word("borrow", " ", "Can I borrow your pen?", "A2")))
        assertFalse(ContentCheck.word(Word("borrow", "ödünç almak", "borrow", "A2")))
        assertFalse(ContentCheck.word(Word("borrow", "ödünç almak", "Can I [borrow] your pen?", "A2")))
    }

    @Test
    fun grammarItems() {
        assertTrue(ContentCheck.grammar(GrammarItem("t", "She goes to work every day.", true)))
        assertTrue(ContentCheck.grammar(GrammarItem("t", "She go to work every day.", false, "She goes to work every day.", "Üçüncü tekil şahıs -s alır.")))
        // Wrong without a fix, or a "fix" that changes nothing.
        assertFalse(ContentCheck.grammar(GrammarItem("t", "She go to work every day.", false, "", "x")))
        assertFalse(ContentCheck.grammar(GrammarItem("t", "She go to work every day.", false, "she go to work every day", "x")))
        // Marked right but carries a different sentence as fix: inconsistent.
        assertFalse(ContentCheck.grammar(GrammarItem("t", "She goes to work every day.", true, "She went to work every day.")))
        assertFalse(ContentCheck.grammar(GrammarItem("t", "Go.", true)))
    }

    @Test
    fun buildItems() {
        assertTrue(ContentCheck.build(BuildItem("t", "Dün akşam erken yattım.", "I went to bed early last night.")))
        assertFalse(ContentCheck.build(BuildItem("t", "", "I went to bed early last night.")))
        assertFalse(ContentCheck.build(BuildItem("t", "Dün akşam erken yattım.", "")))
        assertFalse(ContentCheck.build(BuildItem("t", "I went to bed early.", "I went to bed early.")))
    }
}
