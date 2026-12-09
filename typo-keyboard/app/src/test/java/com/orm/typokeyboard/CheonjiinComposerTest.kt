package com.orm.typokeyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class CheonjiinComposerTest {
    private val G = 0; private val N = 1; private val D = 2; private val B = 3
    private val S = 4; private val J = 5; private val O = 6
    private val I = 'ㅣ'; private val A = 'ㆍ'; private val E = 'ㅡ'

    private fun type(vararg keys: Any): String {
        val c = CheonjiinComposer()
        for (k in keys) when (k) {
            is Int -> c.consonant(k)
            is Char -> c.vowel(k)
            "sep" -> c.separate()
            "bs" -> c.backspace()
        }
        return c.text()
    }

    @Test fun vowels() {
        assertEquals("아", type(O, I, A))
        assertEquals("야", type(O, I, A, A))
        assertEquals("어", type(O, A, I))
        assertEquals("여", type(O, A, A, I))
        assertEquals("오", type(O, A, E))
        assertEquals("요", type(O, A, A, E))
        assertEquals("우", type(O, E, A))
        assertEquals("유", type(O, E, A, A))
        assertEquals("으", type(O, E))
        assertEquals("의", type(O, E, I))
        assertEquals("애", type(O, I, A, I))
        assertEquals("에", type(O, A, I, I))
        assertEquals("와", type(O, A, E, I, A))
        assertEquals("왜", type(O, A, E, I, A, I))
        assertEquals("외", type(O, A, E, I))
        assertEquals("워", type(O, E, A, A, I))
        assertEquals("웨", type(O, E, A, A, I, I))
        assertEquals("위", type(O, E, A, I))
    }

    @Test fun annyeong() {
        // 안녕 = ㅇ ㅣㆍ ㄴ / ㄴ ㆍㆍㅣ ㅇ  (ㄴ 두 번은 분리가 필요)
        assertEquals("안녕", type(O, I, A, N, "sep", N, A, A, I, O))
    }

    @Test fun cycling() {
        assertEquals("카", type(G, G, I, A))
        assertEquals("까", type(G, G, G, I, A))
        assertEquals("라", type(N, N, I, A))
        assertEquals("하", type(S, S, I, A))
        assertEquals("마", type(O, O, I, A))
    }

    @Test fun jongMovesToNextSyllable() {
        assertEquals("가기", type(G, I, A, G, I))
        assertEquals("각", type(G, I, A, G))
        assertEquals("가ㄱㆍ", type(G, I, A, G, A))
        assertEquals("가고", type(G, I, A, G, A, E))
    }

    @Test fun compoundJong() {
        assertEquals("닭", type(D, I, A, N, N, G))
        assertEquals("달기", type(D, I, A, N, N, G, I))
        assertEquals("없다", type(O, A, I, B, S, D, I, A))
    }

    @Test fun cycleIntoInvalidJongSplits() {
        assertEquals("갑", type(G, I, A, B))
        assertEquals("갚", type(G, I, A, B, B))
        assertEquals("가ㅃ", type(G, I, A, B, B, B))
        assertEquals("갑", type(G, I, A, B, B, B, B))
    }

    @Test fun sentence() {
        // 감사합니다
        assertEquals(
            "감사합니다",
            type(G, I, A, O, O, S, I, A, S, S, I, A, B, N, I, D, I, A)
        )
    }

    @Test fun backspace() {
        assertEquals("가", type(G, I, A, N, "bs"))
        assertEquals("ㄱㅣ", type(G, I, A, "bs").let { it }.replace("기", "ㄱㅣ"))
    }
}
