package com.orm.typokeyboard

/** AI 편집 말투 */
enum class EditStyle(val label: String, val instruction: String) {
    TIDY("깔끔하게", ""),
    POLITE("공손하게", "Make it polite and respectful (in Korean, use 존댓말 such as -요 or -습니다). "),
    SHORT("짧게", "Make it as short and concise as possible while keeping every key point. "),
    FRIENDLY("친근하게", "Make it warm and friendly, in a casual tone. "),
}

data class Language(val code: String, val label: String, val englishName: String)

object Languages {
    val ALL = listOf(
        Language("ko", "🇰🇷 한국어", "Korean"),
        Language("en", "🇺🇸 English", "English"),
        Language("ja", "🇯🇵 日本語", "Japanese"),
        Language("zh", "🇨🇳 中文(简体)", "Simplified Chinese"),
        Language("zh-TW", "🇹🇼 中文(繁體)", "Traditional Chinese"),
        Language("vi", "🇻🇳 Tiếng Việt", "Vietnamese"),
        Language("th", "🇹🇭 ภาษาไทย", "Thai"),
        Language("id", "🇮🇩 Indonesia", "Indonesian"),
        Language("tl", "🇵🇭 Filipino", "Filipino"),
        Language("mn", "🇲🇳 Монгол", "Mongolian"),
        Language("ru", "🇷🇺 Русский", "Russian"),
        Language("es", "🇪🇸 Español", "Spanish"),
        Language("fr", "🇫🇷 Français", "French"),
        Language("de", "🇩🇪 Deutsch", "German"),
        Language("it", "🇮🇹 Italiano", "Italian"),
        Language("pt", "🇧🇷 Português", "Portuguese"),
        Language("tr", "🇹🇷 Türkçe", "Turkish"),
        Language("ar", "🇸🇦 العربية", "Arabic"),
        Language("hi", "🇮🇳 हिन्दी", "Hindi"),
    )

    fun byCode(code: String?) = ALL.firstOrNull { it.code == code }

    /** 최근에 쓴 언어를 앞으로 */
    fun ordered(recent: List<String>): List<Language> {
        val first = recent.mapNotNull { byCode(it) }
        return first + ALL.filter { it !in first }
    }

    fun translatePrompt(target: Language) =
        "You translate chat messages. Translate the text inside the <text> tags into ${target.englishName}. " +
            "Reply with the translation only: no quotes, notes, explanations or romanization. " +
            "Keep the tone (casual or polite), emoji, line breaks, names and numbers. " +
            "If the text is already in ${target.englishName}, return it unchanged."

    fun editPrompt(style: EditStyle) =
        "You edit chat messages before they are sent. Rewrite the text inside the <text> tags so it reads clearly " +
            "and naturally and is well organized, fixing typos, spacing and grammar. " +
            "Keep the same language, the writer's meaning and every fact, name, number, date and emoji. " +
            "Do not add new information, greetings or sign-offs. " +
            (style.instruction.ifEmpty {
                "Keep roughly the same tone and formality, and about the same length (shorter only if it repeats itself). "
            }) +
            "Use line breaks or a short list only if the message covers several separate items. " +
            "Reply with the edited text only."

    /**
     * 받은 메시지에 보낼 답장을 쓴다. 바로 전송할 수 있는 한국어 답장 하나만 돌려준다.
     */
    fun replyPrompt(tone: ReplyTone, stance: ReplyStance, received: String) =
        "You help the user reply to a chat message (KakaoTalk) they received. The received message is inside the <text> tags. " +
            "Write ONE reply in Korean that the user can send as-is. " +
            stance.instruction + " " + tone.instruction + " " +
            "Length: the reply must be at least ${replyMinChars(received)} characters long " +
            "(about two thirds of the received message or more), and not much longer than the received message. " +
            "Keep it natural like a real chat message. " +
            "Do not invent specific facts, times or promises that are not implied by the message. " +
            "Reply with the message text only: no quotes, labels or explanations."

    /** 답장 최소 글자 수: 받은 메시지 글자 수(공백 빼고)의 3분의 2, 최소 5자 */
    fun replyMinChars(received: String): Int {
        val n = received.count { !it.isWhitespace() }
        return maxOf(5, (n * 2 + 2) / 3)
    }

    /** 사용자가 직접 적은 요청대로 답장을 쓴다 */
    const val CUSTOM_REPLY_PROMPT =
        "You help the user reply to a chat message (KakaoTalk) they received. The received message is inside the <message> tags. " +
            "The user's own instructions for the reply are inside the <request> tags: they may describe the tone, content, length " +
            "or key points, or be a rough draft to polish. Follow them closely (for example the number of lines and the feeling asked for). " +
            "Write the reply in Korean unless the request asks for another language. " +
            "Do not invent specific facts, times or promises that neither the message nor the request implies. " +
            "Reply with the message text only, ready to send: no quotes, labels or explanations."

    fun customReplyInput(message: String, request: String) =
        "<message>\n$message\n</message>\n<request>\n$request\n</request>"

    /** 한글 비율로 대충 한국어 글인지 본다 (글자만 센다) */
    fun looksKorean(text: String): Boolean {
        val letters = text.filter { it.isLetter() }
        if (letters.isEmpty()) return true
        val hangul = letters.count { it in '\uAC00'..'\uD7A3' || it in '\u3131'..'\u318E' }
        return hangul * 2 >= letters.length
    }

    /**
     * 받은 메시지가 어느 나라 말인지 글자 모양으로 짐작한다 (인터넷 없이).
     * 알파벳만 쓰고 특별한 글자가 없으면 영어로 본다. 모르면 null.
     */
    fun detect(text: String): Language? {
        val t = text.lowercase()
        fun has(range: CharRange) = t.any { it in range }
        fun hasAny(chars: String) = t.any { it in chars }
        val code = when {
            looksKorean(text) && t.any { it.isLetter() } -> "ko"
            has('\u3040'..'\u30FF') -> "ja"                       // 히라가나·가타카나
            has('\u4E00'..'\u9FFF') -> "zh"                       // 한자
            has('\u0E00'..'\u0E7F') -> "th"
            has('\u0600'..'\u06FF') -> "ar"
            has('\u0900'..'\u097F') -> "hi"
            hasAny("өү") -> "mn"
            has('\u0400'..'\u04FF') -> "ru"
            hasAny("ơưđăạảấầẩẫậắằẳẵặẹẻẽếềểễệỉịọỏốồổỗộớờởỡợụủứừửữựỳỵỷỹ") -> "vi"
            hasAny("ğşı") -> "tr"
            hasAny("ãõ") -> "pt"
            hasAny("ñ¿¡") -> "es"
            hasAny("ßäöü") -> "de"
            hasAny("çœèêëîïôûù") -> "fr"
            t.any { it in 'a'..'z' } -> "en"
            else -> null
        }
        return byCode(code)
    }

    /** 받은 메시지 번역 대상: 외국어면 한국어로, 한국어면 최근에 쓴 외국어로 */
    fun autoTarget(text: String, recent: List<String>): Language =
        if (!looksKorean(text)) ALL.first { it.code == "ko" }
        else ordered(recent).firstOrNull { it.code != "ko" } ?: ALL.first { it.code == "en" }

    fun wrap(text: String) = "<text>\n$text\n</text>"
}

/** 답장 모드 (누르면 이 말투로 답장을 쓴다) */
enum class ReplyTone(val label: String, val instruction: String) {
    COMPANY("💼 회사 모드",
        "Mode: workplace. Write in polite, professional Korean (존댓말 such as -습니다/-요), courteous, clear and to the point, " +
            "as to a boss, colleague or client. Use almost no emoji or emoticons (no ㅎㅎ, ^^ or emoji)."),
    FRIEND("🍻 친구 모드",
        "Mode: close friends. Write casual 반말 like guys chatting with their best friend: playful, blunt, a little rough and teasing, " +
            "with natural chat slang such as ㅋㅋ, ㅇㅇ or ㄱㄱ where it fits. Keep it friendly: no slurs or genuinely hurtful insults."),
    SWEET("💕 다정한 연인",
        "Mode: affectionate partner. Write warm, sweet and caring 반말 to a romantic partner, gentle and loving; " +
            "a heart or cute emoji is fine."),
    WITTY("😜 위트 있는 연인",
        "Mode: witty partner. Write playful, flirty and funny 반말 to a romantic partner with a light joke or clever twist, " +
            "while still sounding affectionate."),
}

/** 답장 방향 (먼저 골라 두는 선택, 안 고르면 알아서) */
enum class ReplyStance(val label: String, val instruction: String) {
    YES("👍 긍정", "Answer positively: agree, accept or say yes to what the message asks or proposes."),
    NO("🙅 부정", "Answer negatively but kindly: decline or say no, softening it in the way that fits the mode."),
    AUTO("💬 알아서", "Write the most natural, appropriate reply to the message."),
}
