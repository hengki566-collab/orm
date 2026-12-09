package com.orm.typokeyboard

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceSymbolsTest {
    private fun v(s: String) = VoiceSymbols.apply(s)

    @Test fun tilde() {
        assertEquals("좋아~", v("좋아 물결"))
        assertEquals("고마워~~", v("고마워 물결 물결"))
        assertEquals("좋아요~ 내일 봐요", v("좋아요 물결표 내일 봐요"))
    }

    @Test fun emoji() {
        assertEquals("오늘 수고했어 😊", v("오늘 수고했어 웃음 표시"))
        assertEquals("좋네 👍", v("좋네 따봉"))
        assertEquals("최고 👍", v("최고 엄지척"))
        assertEquals("사랑해 ❤️", v("사랑해 하트"))
    }

    @Test fun userExample() {
        assertEquals("와우~\n수고하셨습니다 👍", v("와우 물결 엔터 수고하셨습니다 따봉"))
        assertEquals("네\n알겠어요", v("네 줄 바꿈 알겠어요"))
    }

    @Test fun punctuation() {
        assertEquals("정말? 대박!", v("정말 물음표 대박 느낌표"))
    }

    @Test fun normalWordsUntouched() {
        assertEquals("물결무늬 셔츠", v("물결무늬 셔츠"))
        assertEquals("하트모양 쿠키", v("하트모양 쿠키"))
        assertEquals("안녕하세요", v("안녕하세요"))
    }

    @Test fun endCommand() {
        assertEquals("오늘 늦어요", VoiceSymbols.stripEndCommand("오늘 늦어요 끝"))
        assertEquals("", VoiceSymbols.stripEndCommand("끝"))
        assertEquals("알겠어요", VoiceSymbols.stripEndCommand("알겠어요 끝."))
        assertEquals(null, VoiceSymbols.stripEndCommand("이제 다 끝났어"))
        assertEquals(null, VoiceSymbols.stripEndCommand("끝까지 해 볼게"))
    }
}
