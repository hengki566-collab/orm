package com.orm.typokeyboard

/** 한글 자판 조합기가 키보드에 보여 주는 공통 기능 */
interface HangulInput {
    fun isEmpty(): Boolean
    fun clear()
    fun backspace(): Boolean
    fun text(): String
    /** 천지인의 '자음 분리'. 두벌식은 쓰지 않는다. */
    fun separate(): Boolean = false
}

/**
 * 두벌식(쿼티) 한글 조합기.
 *
 * 누른 자모를 쌓아 두고 매번 처음부터 다시 조합한다.
 * 받침 이동(각+ㅏ → 가가), 겹모음(ㅗ+ㅏ=ㅘ), 겹받침(ㄹ+ㄱ=ㄺ)을 같은 규칙으로 처리하고,
 * 지울 때는 마지막에 누른 자모 하나만 지운다.
 */
class DubeolComposer : HangulInput {
    private val jamo = mutableListOf<Char>()

    fun add(j: Char) {
        require(isConsonant(j) || isVowel(j)) { "자모가 아님: $j" }
        jamo.add(j)
    }

    override fun isEmpty() = jamo.isEmpty()
    override fun clear() = jamo.clear()
    override fun backspace(): Boolean {
        if (jamo.isEmpty()) return false
        jamo.removeAt(jamo.size - 1)
        return true
    }

    override fun text(): String {
        val out = StringBuilder()
        var i = 0
        val n = jamo.size
        fun at(k: Int) = if (k < n) jamo[k] else null
        while (i < n) {
            val c = jamo[i]
            if (isConsonant(c) && at(i + 1)?.let(::isVowel) == true && CHO.indexOf(c) >= 0) {
                // 초성 + 중성
                var v = jamo[i + 1]
                var k = i + 2
                at(k)?.let { nx -> combineVowel(v, nx)?.let { v = it; k++ } }
                // 받침: 다음 글자의 초성이 될 자음은 받침으로 두지 않는다
                var jong = ' '
                val c1 = at(k)
                if (c1 != null && isConsonant(c1) && JONG.indexOf(c1) > 0 && at(k + 1)?.let(::isVowel) != true) {
                    jong = c1
                    k++
                    val c2 = at(k)
                    val both = c2?.let { combineJong(c1, it) }
                    if (both != null && at(k + 1)?.let(::isVowel) != true) {
                        jong = both
                        k++
                    }
                }
                out.append(compose(c, v, jong))
                i = k
            } else if (isVowel(c)) {
                // 초성 없는 모음 (겹모음은 합친다)
                val both = at(i + 1)?.let { combineVowel(c, it) }
                if (both != null) { out.append(both); i += 2 } else { out.append(c); i++ }
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    companion object {
        const val CHO = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
        const val JUNG = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"
        const val JONG = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"

        /** 자판 세 줄 (윗줄 → 아랫줄) */
        val ROWS = listOf("ㅂㅈㄷㄱㅅㅛㅕㅑㅐㅔ", "ㅁㄴㅇㄹㅎㅗㅓㅏㅣ", "ㅋㅌㅊㅍㅠㅜㅡ")
        /** Shift를 누르면 바뀌는 글자 */
        val SHIFTED = mapOf('ㅂ' to 'ㅃ', 'ㅈ' to 'ㅉ', 'ㄷ' to 'ㄸ', 'ㄱ' to 'ㄲ', 'ㅅ' to 'ㅆ', 'ㅐ' to 'ㅒ', 'ㅔ' to 'ㅖ')

        private val VOWEL_PAIRS = mapOf(
            "ㅗㅏ" to 'ㅘ', "ㅗㅐ" to 'ㅙ', "ㅗㅣ" to 'ㅚ',
            "ㅜㅓ" to 'ㅝ', "ㅜㅔ" to 'ㅞ', "ㅜㅣ" to 'ㅟ', "ㅡㅣ" to 'ㅢ',
        )
        private val JONG_PAIRS = mapOf(
            "ㄱㅅ" to 'ㄳ', "ㄴㅈ" to 'ㄵ', "ㄴㅎ" to 'ㄶ', "ㄹㄱ" to 'ㄺ', "ㄹㅁ" to 'ㄻ', "ㄹㅂ" to 'ㄼ',
            "ㄹㅅ" to 'ㄽ', "ㄹㅌ" to 'ㄾ', "ㄹㅍ" to 'ㄿ', "ㄹㅎ" to 'ㅀ', "ㅂㅅ" to 'ㅄ',
        )

        fun isVowel(c: Char) = JUNG.indexOf(c) >= 0
        fun isConsonant(c: Char) = c in 'ㄱ'..'ㅎ' && !isVowel(c)
        private fun combineVowel(a: Char, b: Char) = VOWEL_PAIRS["$a$b"]
        private fun combineJong(a: Char, b: Char) = JONG_PAIRS["$a$b"]

        private fun compose(cho: Char, jung: Char, jong: Char): Char =
            (0xAC00 + (CHO.indexOf(cho) * 21 + JUNG.indexOf(jung)) * 28 + JONG.indexOf(jong)).toChar()
    }
}
