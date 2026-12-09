package com.orm.typokeyboard

/**
 * 음성 받아쓰기에서 "물결", "웃음 표시", "따봉" 같은 말을 기호·이모지로 바꾼다.
 * 문장부호(~ ! ? . ,)는 앞말에 붙이고, 이모지는 한 칸 띄운다.
 */
object VoiceSymbols {

    data class Entry(val words: List<String>, val symbol: String)

    /** 화면 도움말에도 이 목록을 그대로 보여 준다 */
    val ENTRIES = listOf(
        Entry(listOf("엔터", "줄 바꿈", "줄바꿈", "다음 줄"), "\n"),
        Entry(listOf("물결표", "물결 표시", "물결"), "~"),
        Entry(listOf("느낌표"), "!"),
        Entry(listOf("물음표"), "?"),
        Entry(listOf("마침표"), "."),
        Entry(listOf("쉼표"), ","),
        Entry(listOf("웃음 표시", "웃음표시", "웃는 얼굴", "웃는 표정", "스마일"), "😊"),
        Entry(listOf("크게 웃음", "빵 터짐", "빵터짐"), "😂"),
        Entry(listOf("울음 표시", "울음표시", "우는 얼굴", "우는 표정"), "😢"),
        Entry(listOf("따봉", "엄지 척", "엄지척", "엄지 표시"), "👍"),
        Entry(listOf("하트 표시", "하트표시", "하트"), "❤️"),
        Entry(listOf("박수 표시", "박수표시"), "👏"),
        Entry(listOf("윙크 표시", "윙크"), "😉"),
    )

    private val PUNCT = setOf("~", "!", "?", ".", ",")

    // 긴 말부터 먼저 찾는다 ("물결표"가 "물결"보다 먼저)
    private val rules: List<Pair<Regex, String>> = ENTRIES
        .flatMap { e -> e.words.map { it to e.symbol } }
        .sortedByDescending { it.first.length }
        .map { (word, symbol) ->
            val spaced = word.split(' ').joinToString("\\s*") { Regex.escape(it) }
            // 앞뒤가 다른 한글 낱말에 붙어 있지 않을 때만 (예: '물결무늬'는 그대로)
            Regex("(?<![가-힣])$spaced(?![가-힣])") to symbol
        }

    private val END_COMMAND = Regex("""(^|\s)끝[.!。]?\s*$""")

    /**
     * 말끝에 따로 떨어진 "끝"이 있으면 녹음을 끝내라는 뜻.
     * "끝"을 뺀 나머지 글을 돌려주고, 없으면 null. ("끝났어"처럼 붙은 말은 그대로)
     */
    fun stripEndCommand(heard: String): String? {
        val m = END_COMMAND.find(heard) ?: return null
        return heard.substring(0, m.range.first).trimEnd()
    }

    fun apply(text: String): String {
        var s = text
        for ((re, symbol) in rules) {
            s = re.replace(s) { symbol }
        }
        // 문장부호는 앞 글자에 붙이고, 뒤에는 한 칸만
        for (p in PUNCT) {
            s = s.replace(Regex("[ \t]+" + Regex.escape(p)), p)
        }
        // 줄바꿈 앞뒤의 띄어쓰기는 지운다
        s = s.replace(Regex("[ \t]*\n[ \t]*"), "\n")
        return s.replace(Regex(" {2,}"), " ")
    }
}
