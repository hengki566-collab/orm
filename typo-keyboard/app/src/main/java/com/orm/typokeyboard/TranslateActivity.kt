package com.orm.typokeyboard

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * 받은 메시지 번역 창.
 *  - 카톡 등에서 메시지를 길게 눌러 '공유' → '번역' (ACTION_SEND)
 *  - 글자를 선택하면 뜨는 메뉴의 '번역' (ACTION_PROCESS_TEXT)
 */
class TranslateActivity : Activity() {

    private lateinit var settings: Settings
    private lateinit var resultView: TextView
    private lateinit var buttons: LinearLayout
    private var source = ""
    private var result: String? = null
    private var seq = 0
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private fun dp(v: Float) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        source = when (intent?.action) {
            Intent.ACTION_PROCESS_TEXT -> intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            Intent.ACTION_SEND -> intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
            else -> null
        }.orEmpty().trim()

        if (source.isBlank()) {
            Toast.makeText(this, "번역할 글이 없어요", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18f), dp(16f), dp(18f), dp(12f))
        }
        setContentView(col)

        col.addView(TextView(this).apply {
            text = "번역"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTypeface(null, Typeface.BOLD)
            setTextColor(Ui.BRAND_TEXT)
        })
        col.addView(TextView(this).apply {
            text = source
            maxLines = 4
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(Ui.SUB)
            setPadding(0, dp(6f), 0, dp(10f))
        })

        if (!settings.aiReady()) {
            col.addView(TextView(this).apply {
                text = "번역하려면 먼저 '오타검색 키보드' 앱에서 AI를 연결해 주세요."
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(Ui.TEXT)
            })
            col.addView(Ui.chip(this, "AI 연결하러 가기", accent = true) {
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12f) })
            return
        }

        val langs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (l in Languages.ordered(listOf("ko") + settings.recentLanguages)) {
            langs.addView(Ui.chip(this, l.label) { translate(l) },
                LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(6f), 0) })
        }
        col.addView(HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(langs)
        })

        resultView = TextView(this).apply {
            text = "어느 나라 말로 번역할까요?"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(Ui.TEXT)
            setTextIsSelectable(true)
            setPadding(0, dp(14f), 0, dp(10f))
        }
        col.addView(ScrollView(this).apply { addView(resultView) },
            LinearLayout.LayoutParams(-1, -2).apply { height = dp(220f) })

        buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; visibility = View.GONE }
        buttons.addView(Ui.chip(this, "복사", accent = true) {
            getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("번역", result))
            Toast.makeText(this, "복사했어요", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8f), 0) })
        val readOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        if (intent.action == Intent.ACTION_PROCESS_TEXT && !readOnly) {
            buttons.addView(Ui.chip(this, "이걸로 바꾸기") {
                setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, result))
                finish()
            }, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8f), 0) })
        }
        buttons.addView(Ui.chip(this, "닫기") { finish() })
        col.addView(buttons)
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun translate(lang: Language) {
        settings.rememberLanguage(lang.code)
        val mySeq = ++seq
        resultView.text = "${lang.label}(으)로 번역 중…"
        buttons.visibility = View.GONE
        io.execute {
            val (ok, text) = try {
                true to AiClient.complete(settings, Languages.translatePrompt(lang), Languages.wrap(source))
            } catch (e: Exception) {
                false to "⚠ ${e.message}"
            }
            main.post {
                if (mySeq != seq || isFinishing) return@post
                resultView.text = text
                result = if (ok) text else null
                buttons.visibility = if (ok) View.VISIBLE else View.GONE
            }
        }
    }
}
