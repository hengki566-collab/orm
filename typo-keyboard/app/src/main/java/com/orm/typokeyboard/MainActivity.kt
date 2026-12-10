package com.orm.typokeyboard

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/** 설치 후 처음 여는 화면: 키보드 켜기, 마이크 권한, AI 연결, 연습장. */
class MainActivity : Activity() {

    private lateinit var settings: Settings
    private lateinit var enableStatus: TextView
    private lateinit var micStatus: TextView
    private lateinit var keyEdit: EditText
    private lateinit var modelEdit: EditText
    private lateinit var baseEdit: EditText
    private lateinit var baseLabel: TextView
    private lateinit var presetRow: LinearLayout
    private lateinit var aiStatus: TextView
    private var selected = Provider.CLAUDE
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private fun dp(v: Float) = Ui.dp(this, v)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        selected = settings.provider

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(24f), dp(20f), dp(40f))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Ui.BG); addView(col) })

        col.addView(text("AI 키보드", 24f, bold = true, color = Ui.BRAND_TEXT))
        col.addView(text("천지인·쿼티 자판 · 오타 검색 · 음성 입력 · 크게 보기 · AI 편집/번역", 14f, color = Ui.SUB))

        // 1. 키보드 켜기
        col.addView(section("1. 키보드 켜기"))
        enableStatus = text("", 14f)
        col.addView(enableStatus)
        col.addView(button("키보드 설정 열기 → 'AI 키보드' 켜기") {
            startActivity(Intent(AndroidSettings.ACTION_INPUT_METHOD_SETTINGS))
        })
        col.addView(button("지금 쓰는 키보드 바꾸기") {
            getSystemService(InputMethodManager::class.java).showInputMethodPicker()
        })

        // 한글 자판 고르기
        col.addView(section("한글 자판 고르기"))
        val layoutGroup = RadioGroup(this)
        val opts = listOf(false to "천지인 (삼성 기본 3×4 자판)", true to "쿼티 (두벌식, 컴퓨터 자판과 같은 배열)")
        for ((qwerty, label) in opts) {
            layoutGroup.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = label
                isChecked = settings.qwertyKorean == qwerty
                setOnClickListener { settings.qwertyKorean = qwerty }
            })
        }
        col.addView(layoutGroup)
        col.addView(text("바꾼 자판은 다음에 키보드를 열 때부터 적용돼요.", 13f, color = Ui.SUB))

        // 2. 마이크
        col.addView(section("2. 음성 입력용 마이크 권한"))
        micStatus = text("", 14f)
        col.addView(micStatus)
        col.addView(button("마이크 권한 허용") { requestMic() })

        // 3. AI 연결
        col.addView(section("3. 내가 쓰는 AI 연결 (번역 · AI 편집)"))
        col.addView(text(
            "각자 쓰는 AI를 고르고, 그 회사에서 받은 본인의 API 키를 넣어 주세요. " +
                "사용료는 키 주인의 계정에서 나가고, 키는 이 휴대폰 안에만 저장돼요.", 13f, color = Ui.SUB))
        col.addView(text(
            "※ ChatGPT Plus, Claude Pro 같은 월 구독은 다른 앱에서 쓸 수 없게 되어 있어요. " +
                "각 회사 개발자 페이지에서 API 키를 따로 만들어야 하고, 쓴 만큼 요금이 나가요.", 13f, color = Ui.BRAND_TEXT))
        val group = RadioGroup(this)
        for (p in Provider.entries) {
            group.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = p.label
                isChecked = p == selected
                setOnClickListener { saveFields(); selected = p; loadFields() }
            })
        }
        col.addView(group)
        col.addView(text("AI별 연결 방법 (눌러서 펼치기)", 13f, bold = true).apply { setPadding(0, dp(10f), 0, dp(2f)) })
        for (p in Provider.entries) col.addView(guideRow(AiGuides.of(p)))
        col.addView(text("API 키", 13f).apply { setPadding(0, dp(10f), 0, 0) })
        keyEdit = edit("", password = true)
        col.addView(keyEdit)
        col.addView(text("모델 (비워 두면 기본값)", 13f))
        modelEdit = edit("")
        col.addView(modelEdit)
        baseLabel = text("주소 (아래에서 고르거나 직접 입력. 모델 이름은 그 서비스 안내를 보고 넣어 주세요)", 13f)
        col.addView(baseLabel)
        baseEdit = edit("https://…/v1")
        col.addView(baseEdit)
        presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((name, url) in PRESETS) {
            presetRow.addView(Ui.chip(this, name) { baseEdit.setText(url) },
                LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, dp(4f), dp(6f), dp(4f)) })
        }
        col.addView(android.widget.HorizontalScrollView(this).apply { addView(presetRow) })
        col.addView(button("저장하고 이 AI 사용") {
            saveFields()
            settings.provider = selected
            refreshAiStatus()
            Toast.makeText(this, "${selected.label} 저장했어요", Toast.LENGTH_SHORT).show()
        })
        col.addView(android.widget.CheckBox(this).apply {
            text = "받은 메시지를 복사하면 답장 대신 바로 번역해서 보여 주기"
            setTextColor(Ui.TEXT)
            isChecked = settings.autoClipTranslate
            setOnCheckedChangeListener { _, on -> settings.autoClipTranslate = on }
        })
        col.addView(text("꺼 두면(기본) 메시지를 복사했을 때 '답장 쓰기'와 '🌐 번역' 버튼이 뜨고, 누를 때만 AI를 써요. 켜면 복사할 때마다 번역해서 AI 요금이 조금씩 나가요.", 12.5f, color = Ui.SUB))
        col.addView(button("연결 테스트 (\"안녕\" → English)") { testAi() })
        aiStatus = text("", 14f)
        col.addView(aiStatus)

        // 4. 연습
        col.addView(section("4. 여기서 써 보세요"))
        col.addView(EditText(this).apply {
            hint = "예: 내일 할께요 몇일 뒤에 봬요 → ✨ 편집을 눌러 보세요"
            minLines = 3
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        })

        col.addView(section("사용법"))
        col.addView(text(HELP, 14f))

        loadFields()
        if (intent?.getBooleanExtra(EXTRA_REQUEST_MIC, false) == true) requestMic()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onPause() {
        super.onPause()
        saveFields()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun refreshStatus() {
        val imm = getSystemService(InputMethodManager::class.java)
        val enabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        enableStatus.text = if (enabled) "✓ 켜져 있어요" else "✗ 아직 꺼져 있어요"
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        micStatus.text = if (mic) "✓ 허용됨" else "✗ 아직 허용 안 됨"
        refreshAiStatus()
    }

    private fun refreshAiStatus() {
        aiStatus.text = if (settings.aiReady()) "✓ 사용 중: ${settings.provider.label} · ${settings.model()}"
        else "✗ 아직 연결 안 됨 (편집·번역은 AI를 연결해야 쓸 수 있어요)"
    }

    private fun loadFields() {
        keyEdit.setText(settings.apiKey(selected))
        keyEdit.hint = selected.keyHint
        modelEdit.setText(if (settings.model(selected) == selected.defaultModel) "" else settings.model(selected))
        modelEdit.hint = selected.defaultModel.ifBlank { "모델 이름 (필수)" }
        val custom = selected == Provider.CUSTOM
        baseEdit.visibility = if (custom) View.VISIBLE else View.GONE
        baseLabel.visibility = baseEdit.visibility
        presetRow.visibility = baseEdit.visibility
        baseEdit.setText(settings.customBaseUrl)
    }

    private fun saveFields() {
        if (!::keyEdit.isInitialized) return
        settings.setApiKey(selected, keyEdit.text.toString())
        settings.setModel(selected, modelEdit.text.toString())
        if (selected == Provider.CUSTOM) settings.customBaseUrl = baseEdit.text.toString()
    }

    private fun testAi() {
        saveFields()
        settings.provider = selected
        aiStatus.text = "테스트 중…"
        val en = Languages.byCode("en")!!
        io.execute {
            val msg = try {
                "✓ 성공: " + AiClient.complete(settings, Languages.translatePrompt(en), Languages.wrap("안녕"))
            } catch (e: Exception) {
                "✗ 실패: ${e.message}"
            }
            main.post { aiStatus.text = msg }
        }
    }

    private fun requestMic() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 1)
        } else {
            Toast.makeText(this, "이미 허용돼 있어요", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        refreshStatus()
    }

    private fun text(s: String, size: Float, bold: Boolean = false, color: Int = Ui.TEXT) = TextView(this).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        if (bold) setTypeface(null, Typeface.BOLD)
        setPadding(0, dp(4f), 0, dp(4f))
    }

    private fun section(s: String) = text(s, 18f, bold = true).apply { setPadding(0, dp(24f), 0, dp(6f)) }

    /** 누르면 펼쳐지는 AI 연결 안내 한 줄 */
    private fun guideRow(g: AiGuide): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@MainActivity, Ui.KEY_FN, 10f)
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(4f), 0, dp(4f)) }
        }
        val head = text("▸  ${g.title}", 14f, bold = true)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        body.addView(text(g.steps, 13.5f).apply {
            setPadding(0, dp(8f), 0, dp(4f))
            setLineSpacing(0f, 1.2f)
            setTextIsSelectable(true)
        })
        for ((name, url) in g.links) {
            body.addView(button("🔗 $name") {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                } catch (e: Exception) {
                    Toast.makeText(this, "브라우저를 열 수 없어요: $url", Toast.LENGTH_LONG).show()
                }
            })
        }
        head.setOnClickListener {
            val open = body.visibility != View.VISIBLE
            body.visibility = if (open) View.VISIBLE else View.GONE
            head.text = (if (open) "▾  " else "▸  ") + g.title
        }
        box.addView(head)
        box.addView(body)
        return box
    }

    private fun button(s: String, onClick: () -> Unit) = Button(this).apply {
        text = s
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun edit(hint: String, password: Boolean = false) = EditText(this).apply {
        this.hint = hint
        isSingleLine = true
        inputType = if (password) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
    }

    companion object {
        const val EXTRA_REQUEST_MIC = "request_mic"

        /** OpenAI 호환 주소를 주는 서비스들 */
        private val PRESETS = listOf(
            "OpenRouter (여러 AI)" to "https://openrouter.ai/api/v1",
            "DeepSeek" to "https://api.deepseek.com/v1",
            "Grok (xAI)" to "https://api.x.ai/v1",
            "Mistral" to "https://api.mistral.ai/v1",
            "Groq" to "https://api.groq.com/openai/v1",
        )

        private const val HELP = """• 한글 자판은 아래 '한글 자판 고르기'에서 천지인과 쿼티(두벌식) 중에 골라요.
• 천지인: ㅣ ㆍ ㅡ 로 모음을 만들어요 (ㅣㆍ=ㅏ, ㆍㅣ=ㅓ, ㆍㅡ=ㅗ, ㅡㆍ=ㅜ).
• 같은 자음 키를 여러 번 누르면 ㄱ→ㅋ→ㄲ 로 바뀌어요.
• 같은 자음을 연달아 쓰려면(ㄴ 다음 ㄴ) 중간에 스페이스를 한 번 눌러 분리하세요.
• 123 키: 숫자 패드(1~9, 0)가 천지인 자판과 같은 크기로 나와요. 왼쪽 아래 '가'를 누르면 한글 자판으로 돌아와요.
• ✓ 오타 검색: 입력창에 쓴 글을 인터넷·AI 없이 검사해요. '할께 → 할게' 같은 칩을 누르면 그 부분만, '모두 고치기'는 전부 고쳐요.
• ✨ AI 편집: 입력창에 쓴 글을 AI가 오타까지 고쳐 깔끔하게 다시 정리해서 바로 바꿔 줘요.
  누르면 고칠 방법을 골라요: ✍️ 직접 요청 · 🧹 깔끔하게 · 💼 회사 모드 · 🍻 친구 모드 · 💕 다정한 연인 · 😜 위트 있는 연인.
  ✍️ 직접 요청을 누르면 쓰던 글을 잠시 맡아 두고, 입력창에 어떻게 고칠지 적으면(말로 해도 돼요) '➜ 이대로 고치기'로 고쳐 줘요.
  고친 뒤에는 되돌리기 · 다시 쓰기 · 모드 바꾸기를 할 수 있어요.
  (다른 AI를 연결하면 버튼 이름이 'AI 편집'으로 바뀌어요)
• ⤢(화살표 버튼) 크게 보기: 카톡 입력창이 한두 줄만 보여 불편할 때 누르면, 쓰는 글 전체가 키보드 위에 크게 보여요.
  글자를 누르면 커서가 그 자리로 가고, '더 크게'로 창을 더 키울 수 있어요. 다시 누르면 원래대로.
• 🌐 번역: 처음 한 번만 나라를 고르면, 다음부터는 누르자마자 그 나라 말로 바로 바뀌어요. 바꾸려면 '다른 언어'. '되돌리기'로 원래대로.
  외국어 메시지를 받아 번역했다면 그 나라 말을 기억해서, 답장을 쓰고 🌐를 누르면 바로 그 말로 번역돼요.
• 💬 AI 답장: 받은 카톡 메시지를 길게 눌러 '복사'하세요. 키보드 위에 답장 메뉴가 떠요.
  ✍️ 직접 요청 · 👍 긍정 · 🙅 부정 · 💼 회사 모드 · 🍻 친구 모드 · 💕 다정한 연인 · 😜 위트 있는 연인
  긍정/부정은 먼저 골라 두는 선택(안 고르면 알아서), 모드를 누르면 그 말투로 쓴 답장이 입력창에 들어가요.
  - 회사: 정중하게, 이모티콘 거의 없이 / 친구: 반말로 재밌고 털털하게 / 다정한 연인: 따뜻하고 달달하게 / 위트 있는 연인: 장난스럽고 재치 있게
  답장은 받은 메시지의 3분의 2 이상 길이로 써요. 확인하고 전송만 누르면 돼요. 마음에 안 들면 '다시 쓰기'·'모드 바꾸기'·'되돌리기'.
• ✍️ 직접 요청: 답장 줄의 '✍️ 직접 요청'을 누르고, 입력창에 원하는 답장 방향을 적으세요 (말로 해도 돼요).
  예) 정중하고 고마운 느낌으로 다섯 줄 이상 → '➜ 이대로 답장 쓰기'(또는 ✨ AI 편집)를 누르면 AI가 그대로 답장을 써 줘요.
• 받은 메시지 번역: 복사했을 때 뜨는 '🌐 뜻 보기'(외국어 메시지) 또는 '🌐 번역'을 누르세요.
  다른 나라 말이 필요하면 '다른 언어'. 또는 메시지를 길게 눌러 '공유' → '번역'으로도 돼요.
• 🎤: 말하면 글자로 입력돼요. 다 말한 뒤 ✨ 편집을 누르면 깔끔하게 정리돼요.
• 🎤 말끝에 "끝"이라고 하면 녹음이 끝나고 글이 바로 입력돼요. ("끝"은 입력되지 않아요. "끝났어"처럼 붙은 말은 그대로 써져요)
  말하면서 "물결"→~  "엔터"→줄바꿈  "웃음 표시"→😊  "따봉"→👍  "하트"→❤️  "우는 얼굴"→😢
  "크게 웃음"→😂  "박수 표시"→👏  "느낌표"→!  "물음표"→?  "마침표"→.  "쉼표"→,
  예) "와우 물결 엔터 수고하셨습니다 따봉" → 와우~ (줄바꿈) 수고하셨습니다 👍"""
    }
}
