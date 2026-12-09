package com.orm.typokeyboard

/**
 * 삼성 천지인 방식 한글 조합기.
 *
 * 입력을 "토큰"(자음 키 / 모음 획)으로 쌓아 두고, 매번 처음부터 다시 조합해서
 * 화면에 보일 글자를 만든다. 그래서 받침 이동(각+ㅣ → 가기), 자음 순환(ㄱ→ㅋ→ㄲ)으로
 * 받침이 불가능해지는 경우(갑→갚→가ㅃ) 등을 모두 같은 규칙으로 처리할 수 있다.
 */
class CheonjiinComposer : HangulInput {

    private sealed class Tok {
        data class C(val key: Int, var idx: Int) : Tok()
        data class V(val stroke: Char) : Tok()
    }

    private val toks = mutableListOf<Tok>()
    private var canCycle = false

    override fun isEmpty() = toks.isEmpty()

    override fun clear() {
        toks.clear()
        canCycle = false
    }

    /** 자음 키(0..6). 같은 키를 이어 누르면 ㄱ→ㅋ→ㄲ→ㄱ 처럼 순환한다. */
    fun consonant(key: Int) {
        val last = toks.lastOrNull()
        if (canCycle && last is Tok.C && last.key == key) {
            last.idx = (last.idx + 1) % KEYS[key].length
        } else {
            toks.add(Tok.C(key, 0))
        }
        canCycle = true
    }

    /** 모음 획: 'ㅣ', 'ㆍ', 'ㅡ' */
    fun vowel(stroke: Char) {
        require(stroke == I || stroke == DOT || stroke == EU)
        toks.add(Tok.V(stroke))
        canCycle = false
    }

    /**
     * 같은 자음을 연달아 쓰고 싶을 때(ㄱ 다음 ㄱ) 쓰는 분리.
     * 삼성 천지인처럼 자음 직후 스페이스를 누르면 띄어쓰기 대신 분리만 한다.
     * 분리했으면 true.
     */
    override fun separate(): Boolean {
        if (canCycle) {
            canCycle = false
            return true
        }
        return false
    }

    override fun backspace(): Boolean {
        if (toks.isEmpty()) return false
        toks.removeAt(toks.size - 1)
        canCycle = false
        return true
    }

    override fun text(): String = render()

    private fun render(): String {
        val out = StringBuilder()
        var cho: Char? = null
        var vow = ""
        val jong = mutableListOf<Char>()

        fun flush() {
            out.append(syllable(cho, vow, jong))
            cho = null; vow = ""; jong.clear()
        }

        for (t in toks) {
            when (t) {
                is Tok.C -> {
                    val c = KEYS[t.key][t.idx]
                    val v = VOWELS[vow]
                    if (cho == null && vow.isEmpty()) {
                        cho = c
                    } else if (cho != null && v != null && v != DOT && v != DOTDOT) {
                        if (jong.isEmpty() && c in JONG_SINGLE) jong.add(c)
                        else if (jong.size == 1 && COMPOUND_JONG.containsKey("${jong[0]}$c")) jong.add(c)
                        else { flush(); cho = c }
                    } else {
                        flush(); cho = c
                    }
                }
                is Tok.V -> {
                    if (jong.isNotEmpty()) {
                        val moved = jong.removeAt(jong.size - 1)
                        flush()
                        cho = moved
                        vow = t.stroke.toString()
                    } else if (vow.isNotEmpty()) {
                        val nv = vow + t.stroke
                        if (VOWELS.containsKey(nv)) vow = nv
                        else { flush(); vow = t.stroke.toString() }
                    } else {
                        vow = t.stroke.toString()
                    }
                }
            }
        }
        if (cho != null || vow.isNotEmpty()) flush()
        return out.toString()
    }

    companion object {
        const val I = 'ㅣ'
        const val DOT = 'ㆍ'
        const val EU = 'ㅡ'
        const val DOTDOT = 'ᆢ'

        /** 천지인 자음 키: 누를 때마다 순환 */
        val KEYS = listOf("ㄱㅋㄲ", "ㄴㄹ", "ㄷㅌㄸ", "ㅂㅍㅃ", "ㅅㅎㅆ", "ㅈㅊㅉ", "ㅇㅁ")
        val KEY_LABELS = listOf("ㄱㅋ", "ㄴㄹ", "ㄷㅌ", "ㅂㅍ", "ㅅㅎ", "ㅈㅊ", "ㅇㅁ")

        /** 획 조합 → 모음 */
        val VOWELS: Map<String, Char> = mapOf(
            "ㅣ" to 'ㅣ', "ㆍ" to DOT, "ㆍㆍ" to DOTDOT, "ㅡ" to 'ㅡ',
            "ㅣㆍ" to 'ㅏ', "ㅣㆍㆍ" to 'ㅑ', "ㆍㅣ" to 'ㅓ', "ㆍㆍㅣ" to 'ㅕ',
            "ㆍㅡ" to 'ㅗ', "ㆍㆍㅡ" to 'ㅛ', "ㅡㆍ" to 'ㅜ', "ㅡㆍㆍ" to 'ㅠ',
            "ㅡㅣ" to 'ㅢ',
            "ㅣㆍㅣ" to 'ㅐ', "ㅣㆍㆍㅣ" to 'ㅒ', "ㆍㅣㅣ" to 'ㅔ', "ㆍㆍㅣㅣ" to 'ㅖ',
            "ㆍㅡㅣ" to 'ㅚ', "ㆍㅡㅣㆍ" to 'ㅘ', "ㆍㅡㅣㆍㅣ" to 'ㅙ',
            "ㅡㆍㅣ" to 'ㅟ', "ㅡㆍㆍㅣ" to 'ㅝ', "ㅡㆍㆍㅣㅣ" to 'ㅞ',
        )

        private const val CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
        private const val JUNG = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
        private const val JONG = "\u0000ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"
        private const val JONG_SINGLE = "ㄱㄲㄴㄷㄹㅁㅂㅅㅆㅇㅈㅊㅋㅌㅍㅎ"
        private val COMPOUND_JONG = mapOf(
            "ㄱㅅ" to 'ㄳ', "ㄴㅈ" to 'ㄵ', "ㄴㅎ" to 'ㄶ', "ㄹㄱ" to 'ㄺ', "ㄹㅁ" to 'ㄻ',
            "ㄹㅂ" to 'ㄼ', "ㄹㅅ" to 'ㄽ', "ㄹㅌ" to 'ㄾ', "ㄹㅍ" to 'ㄿ', "ㄹㅎ" to 'ㅀ', "ㅂㅅ" to 'ㅄ',
        )

        private fun syllable(cho: Char?, vow: String, jong: List<Char>): String {
            val v = VOWELS[vow]
            if (cho == null) return v?.toString() ?: ""
            if (v == null) return cho.toString()
            if (v == DOT || v == DOTDOT) return "$cho$v"
            val j = when (jong.size) {
                0 -> 0
                1 -> JONG.indexOf(jong[0])
                else -> JONG.indexOf(COMPOUND_JONG.getValue("${jong[0]}${jong[1]}"))
            }
            val code = 0xAC00 + (CHO.indexOf(cho) * 21 + JUNG.indexOf(v)) * 28 + j
            return code.toChar().toString()
        }
    }
}
