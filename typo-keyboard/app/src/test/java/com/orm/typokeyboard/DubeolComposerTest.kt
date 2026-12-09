package com.orm.typokeyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class DubeolComposerTest {
    private fun type(s: String): String {
        val c = DubeolComposer()
        s.forEach { c.add(it) }
        return c.text()
    }

    @Test fun basic() {
        assertEquals("안녕하세요", type("ㅇㅏㄴㄴㅕㅇㅎㅏㅅㅔㅇㅛ"))
        assertEquals("한글", type("ㅎㅏㄴㄱㅡㄹ"))
    }

    @Test fun jongMovesToNextSyllable() {
        assertEquals("각", type("ㄱㅏㄱ"))
        assertEquals("가가", type("ㄱㅏㄱㅏ"))
    }

    @Test fun compoundVowelAndJong() {
        assertEquals("와", type("ㅇㅗㅏ"))
        assertEquals("닭", type("ㄷㅏㄹㄱ"))
        assertEquals("달가", type("ㄷㅏㄹㄱㅏ"))
        assertEquals("없어", type("ㅇㅓㅂㅅㅇㅓ"))
        assertEquals("의사", type("ㅇㅡㅣㅅㅏ"))
    }

    @Test fun doubleConsonantsAndLoneJamo() {
        assertEquals("빵", type("ㅃㅏㅇ"))
        assertEquals("ㅋㅋㅋ", type("ㅋㅋㅋ"))
        assertEquals("ㅠㅠ", type("ㅠㅠ"))
        assertEquals("갔다", type("ㄱㅏㅆㄷㅏ"))
    }

    @Test fun backspaceRemovesLastJamo() {
        val c = DubeolComposer()
        "ㄷㅏㄹㄱ".forEach { c.add(it) }
        c.backspace()
        assertEquals("달", c.text())
        c.backspace()
        assertEquals("다", c.text())
    }
}
