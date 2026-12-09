package com.orm.typokeyboard

import android.content.Context

enum class Provider(val id: String, val label: String, val defaultModel: String, val keyHint: String) {
    CLAUDE("claude", "Claude (Anthropic)", "claude-opus-5-5", "sk-ant-…  (console.anthropic.com)"),
    OPENAI("openai", "ChatGPT (OpenAI)", "gpt-4.1-mini", "sk-…  (platform.openai.com)"),
    GEMINI("gemini", "Gemini (Google)", "gemini-2.5-flash", "AIza…  (aistudio.google.com)"),
    CUSTOM("custom", "기타 AI (OpenRouter · DeepSeek · Grok 등)", "", "해당 서비스의 API 키");

    companion object {
        fun of(id: String?) = entries.firstOrNull { it.id == id } ?: CLAUDE
    }
}

/** 앱 설정. 키보드와 설정 화면이 같은 저장소를 쓴다. 키는 이 휴대폰 앱 내부에만 저장된다. */
class Settings(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("typo_keyboard", Context.MODE_PRIVATE)

    var provider: Provider
        get() = Provider.of(p.getString("provider", null))
        set(v) = p.edit().putString("provider", v.id).apply()

    fun apiKey(pr: Provider = provider): String = p.getString("key_${pr.id}", "") ?: ""
    fun setApiKey(pr: Provider, v: String) = p.edit().putString("key_${pr.id}", v.trim()).apply()

    fun model(pr: Provider = provider): String =
        (p.getString("model_${pr.id}", "") ?: "").ifBlank { pr.defaultModel }
    fun setModel(pr: Provider, v: String) = p.edit().putString("model_${pr.id}", v.trim()).apply()

    var customBaseUrl: String
        get() = p.getString("custom_base", "") ?: ""
        set(v) = p.edit().putString("custom_base", v.trim()).apply()

    var aiProofread: Boolean
        get() = p.getBoolean("ai_proofread", false)
        set(v) = p.edit().putBoolean("ai_proofread", v).apply()

    var checkAfterVoice: Boolean
        get() = p.getBoolean("check_after_voice", true)
        set(v) = p.edit().putBoolean("check_after_voice", v).apply()

    var recentLanguages: List<String>
        get() = (p.getString("recent_langs", "en,ko,ja,zh") ?: "").split(',').filter { it.isNotBlank() }
        set(v) = p.edit().putString("recent_langs", v.joinToString(",")).apply()

    fun rememberLanguage(code: String) {
        recentLanguages = (listOf(code) + recentLanguages.filter { it != code }).take(4)
    }

    fun aiReady(): Boolean {
        val pr = provider
        if (apiKey(pr).isBlank()) return false
        if (pr == Provider.CUSTOM && (customBaseUrl.isBlank() || model(pr).isBlank())) return false
        return true
    }
}
