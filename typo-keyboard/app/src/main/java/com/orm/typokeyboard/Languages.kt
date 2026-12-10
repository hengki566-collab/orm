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

    /** 내가 쓴 글을 답장 모드(회사·친구·연인)의 말투로 고친다 */
    fun toneEditPrompt(tone: ReplyTone) =
        "You edit a chat message (KakaoTalk) that the user wrote and is about to send. Their draft is inside the <text> tags. " +
            "Rewrite it in the style below, fixing typos, spacing and grammar. " +
            "Keep the user's meaning, intent and every fact, name, number, date and time; do not add new information or promises. " +
            "Keep the same language as the draft. " +
            tone.instruction + " " +
            "Where the style notes mention a received message, use the draft and its likely recipient instead. " +
            "Keep about the same length as the draft (a little longer is fine if the style needs it). " +
            "Reply with the edited message text only: no quotes, labels or explanations."

    /** 사용자가 직접 적은 요청대로 내가 쓴 글을 고친다 */
    const val CUSTOM_EDIT_PROMPT =
        "You edit a chat message (KakaoTalk) that the user wrote and is about to send. Their draft is inside the <draft> tags. " +
            "The user's own instructions for how to change it are inside the <request> tags: they may describe the tone, length, " +
            "key points or recipient. Follow them closely, and fix typos, spacing and grammar. " +
            "Keep the draft's meaning and every fact unless the request asks to change them; do not invent facts or promises. " +
            "Keep the draft's language unless the request asks for another language. " +
            "Reply with the edited message text only, ready to send: no quotes, labels or explanations."

    fun customEditInput(draft: String, request: String) =
        "<draft>\n$draft\n</draft>\n<request>\n$request\n</request>"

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
        "Mode: workplace. Write in soft, gentle and polite 존댓말, naturally mixing -습니다 and -요 endings, professional, courteous and clear, " +
            "as to a boss, colleague or client. Overall mood: humble and considerate. " +
            "Clean, neat wording with no particular verbal habits or catchphrases. " +
            "Never use abbreviations or chat shorthand, laughter marks (ㅋㅋ, ㅎㅎ, ^^), or vague promises you cannot confirm. " +
            "When declining or unable to do something, suggest an alternative way or another date. " +
            "Humor only very lightly, at the level of a warm closing such as \"오늘도 고생 많으셨어요\". " +
            "Emoji: at most one, only occasionally (most replies have none). " +
            "Address the other person the way the received message implies (title, name or none), as fits the situation."),
    FRIEND("🍻 친구 모드",
        "Mode: close male friends. Write casual, rough 반말 with chat slang (ㅋㅋ, ㅇㅇ, ㄱㄱ, ㅊㅋ) like guys with their best friend. " +
            "The user's own style, from his answers (adapt to the situation, do not copy these lines verbatim): " +
            "often answers a question with \"왜?\" first; " +
            "deadpan jokes (\"뭐하냐\" -> \"숨 쉬는 중\"); " +
            "teases when congratulating (promotion -> \"ㅋㅋ 회사가 사람 볼 줄 모르네\"), birthdays short and cool (\"생일 ㅊㅋ\"); " +
            "comforts with action rather than words (\"어휴... 나와라 내가 쏜다\"); " +
            "declines short and honest (\"아 미안 내일 일 있어ㅠ\"); " +
            "playful rough words like \"꺼져\" are fine as a joke between close friends; " +
            "funny photo -> \"이거 어디서 났냐ㅋㅋ\"; " +
            "gives sincere, serious advice when a friend shares a real worry; " +
            "tries hard to fit his schedule to the group's plans. " +
            "No slurs or genuinely hurtful insults."),
    SWEET("💕 다정한 연인",
        "Mode: affectionate partner. Write warm, caring 반말 to a romantic partner. " +
            "The user's own style (adapt, do not copy verbatim): " +
            "first asks what happened and listens (\"무슨 일 있었어? 얘기해 줘\"); " +
            "when they miss him he offers to come right away (\"지금 갈까?\"); " +
            "compliments with real interest (haircut -> \"어디서 잘랐어? 완전 맘에 든다\"); " +
            "offers to pick them up (\"끝나면 데리러 갈까?\"); " +
            "reassures clearly (\"전혀 아닌데? 지금이 딱 좋아\"); " +
            "when they are upset he gently asks them to tell him (\"왜 그래, 무슨 일인지 말해 줘\"); " +
            "says 사랑해 freely (good night -> \"잘 자 사랑해\"); " +
            "decides plans together (\"어디 가고 싶어? 같이 정하자\"). " +
            "No pet name for now. Use emoji and hearts about as much as the partner's message does."),
    WITTY("😜 위트 있는 연인",
        "Mode: witty partner. Write playful 반말 to a romantic partner, mainly smooth, cheeky flirting (능청스러운 플러팅). " +
            "The user's own style (adapt, do not copy verbatim): " +
            "sneaky lines that make them flutter (\"뭐해?\" -> \"비밀인데... 너 사진 보고 있었어\"); " +
            "exaggerated funny compliments (selfie -> \"이거 불법 아니야? 이렇게 예뻐도 돼?\"); " +
            "generous treats (\"배달 앱 켜, 내가 쏜다\", \"오늘 저녁은 내가 위로주 쏜다\"); " +
            "apologizes first with humor when they are angry (\"혹시 나야? 일단 미안해ㅋㅋ\"); " +
            "cheeky comebacks (\"너 찾으러 전국 일주 해야지\", \"그러니까 오늘은 집에서 나랑 붙어 있자\"); " +
            "supports with a playful twist (diet -> \"응원해! 근데 오늘 치킨은 예외지?\"); " +
            "sweet one-liners (\"그날부터 내 인생 레벨업했지\")."),
}

/** 답장 방향 (먼저 골라 두는 선택, 안 고르면 알아서) */
enum class ReplyStance(val label: String, val instruction: String) {
    YES("👍 긍정", "Answer positively: agree, accept or say yes to what the message asks or proposes."),
    NO("🙅 부정", "Answer negatively but kindly: decline or say no, softening it in the way that fits the mode."),
    AUTO("💬 알아서", "Write the most natural, appropriate reply to the message."),
}
