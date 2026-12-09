package com.orm.typokeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TypoCheckerTest {
    private fun fix(s: String) = TypoChecker.apply(s, TypoChecker.check(s))

    @Test fun doeDwae() {
        assertEquals("그거 안 돼요", fix("그거 안되요"))
        assertEquals("다 됐어", fix("다 됬어"))
        assertEquals("그럼 돼요", fix("그럼 되요"))
        assertEquals("그건 안 돼.", fix("그건 안돼."))
        assertEquals("내일 봬요", fix("내일 뵈요"))
    }

    @Test fun rieulGe() {
        assertEquals("내가 할게요", fix("내가 할께요"))
        assertEquals("갈게", fix("갈께"))
        assertEquals("내일 할 거야", fix("내일 할꺼야"))
        assertEquals("형님들께 드려요", fix("형님들께 드려요"))
        assertEquals("선생님께", fix("선생님께"))
    }

    @Test fun spacing() {
        assertEquals("할 수 있어", fix("할수있어"))
        assertEquals("갈 때 연락해", fix("갈때 연락해"))
        assertEquals("비 올 것 같아", fix("비 올것같아"))
        assertEquals("할수록 좋아", fix("할수록 좋아"))
        assertEquals("볼거리 많다", fix("볼거리 많다"))
    }

    @Test fun words() {
        assertEquals("며칠 뒤에", fix("몇일 뒤에"))
        assertEquals("어떡해", fix("어떻해"))
        assertEquals("오랜만이야", fix("오랫만이야"))
        assertEquals("웬만하면 와", fix("왠만하면 와"))
        assertEquals("왠지 좋아", fix("왠지 좋아"))
        assertEquals("굳이 왜", fix("구지 왜"))
    }

    @Test fun misc() {
        assertEquals("I think the cat", fix("i think teh cat"))
        assertEquals("정말 좋아요!", fix("정말  좋아요 !"))
        assertEquals("내일 만나", fix("내일 내일 만나"))
    }

    @Test fun cleanTextHasNoIssues() {
        assertTrue(TypoChecker.check("안녕하세요, 내일 회의는 3시에 해요.").isEmpty())
        assertTrue(TypoChecker.check("감사합니다 ㅎㅎ").isEmpty())
    }
}
