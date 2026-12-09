package com.orm.typokeyboard

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class AiException(message: String) : Exception(message)

/**
 * 사용자가 고른 AI(Claude / ChatGPT / Gemini / OpenAI 호환)에 글 하나를 보내고 답을 받는다.
 * 여러 회사를 한 앱에서 바꿔 쓰기 위해 각 회사의 HTTP API를 직접 호출한다.
 * 네트워크를 쓰므로 반드시 백그라운드 스레드에서 호출할 것.
 */
object AiClient {

    private val FALLBACK_MODELS = setOf(
        "claude-opus-5-5", "claude-opus-5", "claude-fable-5-2", "claude-fable-5-1", "claude-sonnet-5-5",
    )

    fun complete(settings: Settings, system: String, user: String): String {
        val pr = settings.provider
        val key = settings.apiKey(pr)
        if (key.isBlank()) throw AiException("AI 키가 없어요. 앱에서 AI를 연결해 주세요.")
        val model = settings.model(pr)
        return when (pr) {
            Provider.CLAUDE -> claude(key, model, system, user)
            Provider.OPENAI -> openAiCompatible("https://api.openai.com/v1", key, model, system, user)
            Provider.GEMINI -> gemini(key, model, system, user)
            Provider.CUSTOM -> {
                if (settings.customBaseUrl.isBlank()) throw AiException("기타 AI의 주소를 입력해 주세요.")
                if (model.isBlank()) throw AiException("기타 AI의 모델 이름을 입력해 주세요.")
                openAiCompatible(settings.customBaseUrl.trimEnd('/'), key, model, system, user)
            }
        }.trim()
    }

    // ── Claude (Anthropic Messages API) ──────────────────────
    private fun claude(key: String, model: String, system: String, user: String): String {
        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 16000)
            .put("system", system)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", user)))
        if (!model.contains("haiku-4")) {
            // 번역·교정은 짧은 작업이라 빠르게 답하도록 낮은 effort
            body.put("output_config", JSONObject().put("effort", "low"))
        }
        val headers = mutableMapOf(
            "x-api-key" to key,
            "anthropic-version" to "2026-10-21",
        )
        if (model in FALLBACK_MODELS) {
            // 안전 분류기가 거절하면 서버가 다른 모델로 다시 시도
            headers["anthropic-beta"] = "server-side-fallback-2026-07-01"
            body.put("fallbacks", "default")
        }
        val json = post("https://api.anthropic.com/v1/messages", headers, body)
        if (json.optString("stop_reason") == "refusal") {
            throw AiException("AI가 이 글의 처리를 거절했어요.")
        }
        val content = json.optJSONArray("content") ?: throw AiException("AI 응답을 읽지 못했어요.")
        val sb = StringBuilder()
        for (i in 0 until content.length()) {
            val block = content.getJSONObject(i)
            if (block.optString("type") == "text") sb.append(block.optString("text"))
        }
        if (sb.isBlank()) throw AiException("AI가 빈 답을 보냈어요.")
        return sb.toString()
    }

    // ── OpenAI 및 호환 서비스 (Chat Completions) ─────────────
    private fun openAiCompatible(base: String, key: String, model: String, system: String, user: String): String {
        val body = JSONObject()
            .put("model", model)
            .put(
                "messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", system))
                    .put(JSONObject().put("role", "user").put("content", user))
            )
        val json = post("$base/chat/completions", mapOf("Authorization" to "Bearer $key"), body)
        val choice = json.optJSONArray("choices")?.optJSONObject(0)
            ?: throw AiException("AI 응답을 읽지 못했어요.")
        val text = choice.optJSONObject("message")?.optString("content").orEmpty()
        if (text.isBlank()) throw AiException("AI가 빈 답을 보냈어요.")
        return text
    }

    // ── Google Gemini ───────────────────────────────────────
    private fun gemini(key: String, model: String, system: String, user: String): String {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put(
                "contents", JSONArray().put(
                    JSONObject().put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", user)))
                )
            )
        val url = "https://generativelanguage.googleapis.com/v1beta/models/" +
            URLEncoder.encode(model, "UTF-8") + ":generateContent"
        val json = post(url, mapOf("x-goog-api-key" to key), body)
        val parts = json.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts")
            ?: throw AiException("AI 응답을 읽지 못했어요.")
        val sb = StringBuilder()
        for (i in 0 until parts.length()) sb.append(parts.getJSONObject(i).optString("text"))
        if (sb.isBlank()) throw AiException("AI가 빈 답을 보냈어요.")
        return sb.toString()
    }

    // ── HTTP ────────────────────────────────────────────────
    private fun post(url: String, headers: Map<String, String>, body: JSONObject): JSONObject {
        val conn = try {
            URL(url).openConnection() as HttpURLConnection
        } catch (e: Exception) {
            throw AiException("주소가 올바르지 않아요: $url")
        }
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 90_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            for ((k, v) in headers) conn.setRequestProperty(k, v)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw AiException(describeError(code, text))
            return try {
                JSONObject(text)
            } catch (e: Exception) {
                throw AiException("AI 응답을 읽지 못했어요.")
            }
        } catch (e: IOException) {
            throw AiException("인터넷 연결을 확인해 주세요. (${e.javaClass.simpleName})")
        } finally {
            conn.disconnect()
        }
    }

    private fun describeError(code: Int, body: String): String {
        val detail = try {
            val j = JSONObject(body)
            j.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: j.optString("message")
        } catch (e: Exception) {
            ""
        }
        val head = when (code) {
            400 -> "요청이 거부됐어요 (모델 이름을 확인해 주세요)"
            401, 403 -> "API 키가 맞지 않거나 권한이 없어요"
            404 -> "모델이나 주소를 찾을 수 없어요"
            429 -> "사용량 한도에 걸렸어요. 잠시 후 다시 시도해 주세요"
            in 500..599 -> "AI 서버에 문제가 있어요. 잠시 후 다시 시도해 주세요"
            else -> "AI 요청 실패 ($code)"
        }
        return if (detail.isNullOrBlank()) head else "$head\n$detail"
    }
}
