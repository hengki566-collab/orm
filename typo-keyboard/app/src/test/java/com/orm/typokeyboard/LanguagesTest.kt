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

    @Test fun detectReceivedLanguage() {
        assertEquals("vi", Languages.detect("Xin chào, bạn có khỏe không?")?.code)
        assertEquals("ja", Languages.detect("こんにちは、元気ですか")?.code)
        assertEquals("zh", Languages.detect("你好，你今天怎么样")?.code)
        assertEquals("th", Languages.detect("สวัสดีครับ")?.code)
        assertEquals("ru", Languages.detect("Привет, как дела?")?.code)
        assertEquals("es", Languages.detect("¿Dónde estás, señor?")?.code)
        assertEquals("en", Languages.detect("See you tomorrow")?.code)
        assertEquals("ko", Languages.detect("내일 봐요")?.code)
        assertEquals(null, Languages.detect("123 !!"))
    }

    @Test fun replyLengthIsTwoThirds() {
        assertEquals(20, Languages.replyMinChars("가".repeat(30)))
        assertEquals(5, Languages.replyMinChars("안녕"))
        assertEquals(8, Languages.replyMinChars("감사합니다 오늘 반가워요"))
    }

    @Test fun toneEditUsesReplyModes() {
        for (t in ReplyTone.entries) {
            val p = Languages.toneEditPrompt(t)
            assertTrue(p.contains(t.instruction))
            assertTrue(p.contains("<text>"))
        }
        val input = Languages.customEditInput("내일 갈께", "공손하게")
        assertTrue(input.contains("<draft>\n내일 갈께\n</draft>") && input.contains("<request>\n공손하게\n</request>"))
    }
}
