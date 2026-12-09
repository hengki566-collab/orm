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

    const val PROOFREAD_PROMPT =
        "You proofread chat messages. Fix spelling mistakes, typos and spacing in the text inside the <text> tags, " +
            "in whatever language it is written. Keep the meaning, tone, slang, emoji and line breaks; " +
            "do not rephrase, translate or add anything. Reply with the corrected text only."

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

    fun wrap(text: String) = "<text>\n$text\n</text>"
}
