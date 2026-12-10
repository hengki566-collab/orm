package com.orm.typokeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test

class LanguagesTest {
    @Test fun editPromptKeepsToneByDefaultAndAppliesStyles() {
        val tidy = Languages.editPrompt(EditStyle.TIDY)
        assertTrue(tidy.contains("same tone"))
        val polite = Languages.editPrompt(EditStyle.POLITE)
        assertTrue(polite.contains("존댓말"))
        assertFalse(polite.contains("same tone"))
        for (s in EditStyle.entries) assertTrue(Languages.editPrompt(s).endsWith("Reply with the edited text only."))
    }

    @Test fun recentLanguagesComeFirst() {
        val ordered = Languages.ordered(listOf("ja", "en"))
        assertTrue(ordered[0].code == "ja" && ordered[1].code == "en")
        assertTrue(ordered.size == Languages.ALL.size)
    }

    @Test fun autoTargetForReceivedMessages() {
        assertEquals("ko", Languages.autoTarget("Hello, how are you?", listOf("en", "ja")).code)
        assertEquals("ko", Languages.autoTarget("こんにちは", listOf("en")).code)
        assertEquals("ja", Languages.autoTarget("안녕하세요 반가워요", listOf("ko", "ja", "en")).code)
        assertEquals("en", Languages.autoTarget("안녕", emptyList()).code)
    }
}
