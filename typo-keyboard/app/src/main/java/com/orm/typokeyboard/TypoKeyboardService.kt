package com.orm.typokeyboard

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.SpannableString
import android.text.Spanned
import android.text.method.ScrollingMovementMethod
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors

/**
 * 천지인 한글 키보드 + 음성 입력 + AI 편집 + AI 번역 + 크게 보기.
 */
class TypoKeyboardService : InputMethodService() {

    private enum class Mode { KO, EN, SYM, NUM }

    private data class KeyDef(
        val label: String,
        val weight: Float = 1f,
        val fn: Boolean = false,
        val textSize: Float = 21f,
        val repeat: Boolean = false,
        val action: () -> Unit,
    )

    /** 입력창 내용 스냅샷. offset<0 이면 커서 앞/뒤 글자 수(before/after)로만 다룰 수 있다. */
    private data class Field(val text: String, val offset: Int, val cursor: Int, val before: Int, val after: Int)

    private lateinit var settings: Settings
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val cheonjiin = CheonjiinComposer()
    private val dubeol = DubeolComposer()
    /** 설정에서 고른 한글 자판 (키보드가 뜰 때마다 다시 읽는다) */
    private var qwertyKo = false
    private val composer: HangulInput get() = if (qwertyKo) dubeol else cheonjiin

    private var mode = Mode.KO
    private var textMode = Mode.KO
    private var shift = false
    private var punctIdx = -1
    private var requestSeq = 0
    private var repeater: Runnable? = null

    private var root: LinearLayout? = null
    private lateinit var panel: LinearLayout
    private lateinit var panelTitle: TextView
    private lateinit var panelText: TextView
    private lateinit var panelButtons: LinearLayout
    private lateinit var strip: LinearLayout
    private lateinit var stripScroll: HorizontalScrollView
    private lateinit var micBtn: FrameLayout
    private lateinit var micIcon: ImageView
    private lateinit var micLabel: TextView
    private lateinit var recDot: View
    private var recBlink: ObjectAnimator? = null
    private lateinit var editBtn: TextView
    private lateinit var bigBox: LinearLayout
    private lateinit var bigScroll: ScrollView
    private lateinit var bigText: TextView
    private lateinit var bigBtn: FrameLayout
    private lateinit var bigIcon: ImageView
    private var bigMode = false
    private var bigTall = false
    private lateinit var bigSizeBtn: TextView
    private var bigField: Field? = null
    private lateinit var keys: LinearLayout

    private var recognizer: SpeechRecognizer? = null
    /** 사용자가 정지를 누르기 전까지 true (말이 끊겨도 계속 받아 적음) */
    private var listening = false
    /** 정지 후 늦게 도착하는 콜백을 무시하기 위한 세대 번호 */
    private var voiceGen = 0
    /** 이번 문장 앞에 붙일 띄어쓰기 (" " 또는 "") */
    private var segPrefix = ""
    private var restartFailures = 0

    private fun dp(v: Float) = Ui.dp(this, v)
    private fun ic() = currentInputConnection

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        // 받은 메시지를 복사하면 키보드에 '번역' 버튼을 바로 띄운다
        getSystemService(ClipboardManager::class.java)?.addPrimaryClipChangedListener(clipListener)
    }

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        main.postDelayed({ offerClipTranslate() }, 150)
    }

    override fun onDestroy() {
        stopVoice()
        getSystemService(ClipboardManager::class.java)?.removePrimaryClipChangedListener(clipListener)
        worker.shutdownNow()
        super.onDestroy()
    }

    // ───────────────────────── 화면 구성 ─────────────────────────

    override fun onCreateInputView(): View {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Ui.BG)
            setPadding(dp(3f), dp(4f), dp(3f), dp(6f))
        }

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@TypoKeyboardService, Ui.KEY, 10f)
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            visibility = View.GONE
        }
        panelTitle = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(Ui.SUB)
        }
        panelText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(Ui.TEXT)
            maxLines = 5
            movementMethod = ScrollingMovementMethod()
            setPadding(0, dp(4f), 0, dp(6f))
        }
        panelButtons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        panel.addView(panelTitle)
        panel.addView(panelText)
        panel.addView(panelButtons)
        r.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(3f), 0, dp(3f), dp(4f)) })

        // ── 크게 보기: 입력창 글 전체를 키보드 위에 크게 보여 준다 ──
        bigBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Ui.rounded(this@TypoKeyboardService, Ui.KEY, 10f)
            setPadding(dp(12f), dp(6f), dp(8f), dp(6f))
            visibility = View.GONE
        }
        val bigHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        bigHead.addView(label("크게 보기 · 글자를 누르면 커서가 그리로 가요", 12f).apply { setPadding(0, 0, 0, 0) },
            LinearLayout.LayoutParams(0, -2, 1f))
        bigSizeBtn = Ui.chip(this, "더 크게") { toggleBigSize() }.small()
        bigHead.addView(bigSizeBtn, LinearLayout.LayoutParams(-2, dp(30f)).apply { setMargins(dp(4f), 0, 0, 0) })
        bigHead.addView(Ui.chip(this, "맨 끝") { moveCursorToEnd() }.small(), LinearLayout.LayoutParams(-2, dp(30f)).apply { setMargins(dp(4f), 0, dp(4f), 0) })
        bigHead.addView(Ui.chip(this, "닫기") { toggleBig() }.small(), LinearLayout.LayoutParams(-2, dp(30f)))
        bigBox.addView(bigHead)
        bigText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(Ui.TEXT)
            setLineSpacing(0f, 1.25f)
            setPadding(0, dp(6f), 0, dp(6f))
        }
        bigText.setOnTouchListener { v, e ->
            if (e.actionMasked == MotionEvent.ACTION_UP) {
                tapBig((v as TextView).getOffsetForPosition(e.x, e.y))
            }
            true
        }
        bigScroll = ScrollView(this).apply { addView(bigText) }
        bigBox.addView(bigScroll, LinearLayout.LayoutParams(-1, dp(190f)))
        r.addView(bigBox, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(3f), 0, dp(3f), dp(4f)) })

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        micBtn = buildMicButton()
        bar.addView(micBtn, LinearLayout.LayoutParams(-2, dp(38f)).apply { setMargins(dp(3f), 0, dp(3f), 0) })
        bar.addView(Ui.chip(this, "✓ 오타 검색", accent = true) { runCheck() }.small(), barLp(1.15f))
        bar.addView(Ui.chip(this, "🌐 번역") { quickTranslate() }.small(), barLp(0.9f))
        editBtn = Ui.chip(this, editLabel()) {
            when {
                replyRequestFor != null -> runReplyRequest()
                editRequestFor != null -> runEditRequest()
                else -> showEditOptions()
            }
        }.small()
        bar.addView(editBtn, barLp(1.25f))
        bigBtn = iconButton(R.drawable.ic_expand, "크게 보기") { toggleBig() }
        bigIcon = bigBtn.getChildAt(0) as ImageView
        bar.addView(bigBtn, LinearLayout.LayoutParams(-2, dp(38f)).apply { setMargins(dp(3f), 0, dp(3f), 0) })
        r.addView(bar, LinearLayout.LayoutParams(-1, dp(46f)))

        // 검사 결과·언어 선택 등은 버튼 줄 아래 한 줄에 (내용이 있을 때만 보임)
        strip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        stripScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            visibility = View.GONE
            addView(strip, LinearLayout.LayoutParams(-2, -1))
        }
        r.addView(stripScroll, LinearLayout.LayoutParams(-1, dp(48f)))

        keys = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        r.addView(keys, LinearLayout.LayoutParams(-1, -2))

        root = r
        renderKeys()
        return r
    }

    private fun barLp(weight: Float) =
        LinearLayout.LayoutParams(if (weight == 0f) -2 else 0, dp(38f), weight).apply { setMargins(dp(3f), 0, dp(3f), 0) }

    private fun TextView.small() = apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        setPadding(dp(4f), 0, dp(4f), 0)
        maxLines = 1
        // 버튼 폭이 좁으면 글자를 9sp까지 자동으로 줄인다
        setAutoSizeTextTypeUniformWithConfiguration(9, 13, 1, TypedValue.COMPLEX_UNIT_SP)
    }

    /** 어떤 AI를 연결해도 같은 이름 */
    private fun editLabel() = "✨ AI 편집"

    private fun renderKeys() {
        if (root == null) return
        keys.removeAllViews()
        when (mode) {
            Mode.KO -> koreanRows()
            Mode.EN -> englishRows()
            Mode.SYM -> symbolRows()
            Mode.NUM -> numberRows()
        }
    }

    private fun row(vararg defs: KeyDef) {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (d in defs) {
            r.addView(if (d.label.isEmpty()) View(this) else makeKey(d), LinearLayout.LayoutParams(0, dp(52f), d.weight).apply {
                setMargins(dp(3f), dp(3f), dp(3f), dp(3f))
            })
        }
        keys.addView(r)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun makeKey(d: KeyDef): View = TextView(this).apply {
        text = d.label
        gravity = Gravity.CENTER
        setTextColor(Ui.TEXT)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, d.textSize)
        background = Ui.keyBackground(this@TypoKeyboardService, if (d.fn) Ui.KEY_FN else Ui.KEY)
        elevation = dp(1f).toFloat()
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    d.action()
                    if (d.repeat) {
                        val rep = object : Runnable {
                            override fun run() { d.action(); main.postDelayed(this, 60) }
                        }
                        repeater = rep
                        main.postDelayed(rep, 420)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    repeater?.let { main.removeCallbacks(it) }
                    repeater = null
                }
            }
            true
        }
    }

    private fun backspaceKey(weight: Float = 1f) = KeyDef("⌫", weight, fn = true, textSize = 20f, repeat = true) { onBackspace() }
    private fun enterKey(weight: Float = 1f) = KeyDef("↵", weight, fn = true, textSize = 22f) { onEnter() }
    private fun spaceKey(weight: Float = 1f, label: String = "␣") = KeyDef(label, weight, fn = true, textSize = 18f) { onSpace() }
    private fun symKey() = KeyDef("!#1", fn = true, textSize = 16f) { toSymbols() }
    private fun langKey() = KeyDef("한/영", fn = true, textSize = 16f) { toggleLanguage() }
    private fun numKey() = KeyDef("123", 0.5f, fn = true, textSize = 14f) { toNumbers() }

    private fun koreanRows() {
        if (qwertyKo) return dubeolRows()
        fun v(c: Char) = KeyDef(c.toString(), textSize = 24f) { onVowel(c) }
        fun c(i: Int) = KeyDef(CheonjiinComposer.KEY_LABELS[i], textSize = 21f) { onConsonant(i) }
        row(v(CheonjiinComposer.I), v(CheonjiinComposer.DOT), v(CheonjiinComposer.EU), backspaceKey())
        row(c(0), c(1), c(2), langKey())
        row(c(3), c(4), c(5), KeyDef(".,?!", fn = true, textSize = 17f) { onPunct() })
        row(symKey().copy(weight = 0.5f, textSize = 13f), numKey(), c(6), spaceKey(), enterKey())
    }

    /** 두벌식(쿼티) 한글 자판 */
    private fun dubeolRows() {
        fun keys(s: String) = s.map { ch ->
            val shown = if (shift) DubeolComposer.SHIFTED[ch] ?: ch else ch
            KeyDef(shown.toString(), textSize = 20f) { onJamo(shown) }
        }.toTypedArray()
        row(*keys(DubeolComposer.ROWS[0]))
        row(KeyDef("", 0.5f) {}, *keys(DubeolComposer.ROWS[1]), KeyDef("", 0.5f) {})
        row(
            KeyDef(if (shift) "⬆" else "⇧", 1.5f, fn = true, textSize = 20f) { shift = !shift; renderKeys() },
            *keys(DubeolComposer.ROWS[2]),
            backspaceKey(1.5f),
        )
        row(symKey().copy(weight = 1.3f), langKey().copy(weight = 1.1f, textSize = 14f),
            numKey().copy(weight = 1.1f, textSize = 14f), spaceKey(3.4f, "space"),
            KeyDef(".", textSize = 20f) { onText(".") }, enterKey(1.4f))
    }

    private fun englishRows() {
        fun letters(s: String) = s.map { ch ->
            val shown = if (shift) ch.uppercaseChar() else ch
            KeyDef(shown.toString(), textSize = 20f) { onText(shown.toString(), fromLetter = true) }
        }.toTypedArray()
        row(*letters("qwertyuiop"))
        row(KeyDef("", 0.5f) {}, *letters("asdfghjkl"), KeyDef("", 0.5f) {})
        row(
            KeyDef(if (shift) "⬆" else "⇧", 1.5f, fn = true, textSize = 20f) { shift = !shift; renderKeys() },
            *letters("zxcvbnm"),
            backspaceKey(1.5f),
        )
        row(symKey().copy(weight = 1.3f), langKey().copy(weight = 1.3f), spaceKey(4f, "space"),
            KeyDef(".", textSize = 20f) { onText(".") }, enterKey(1.4f))
    }

    /** 숫자 패드: 천지인 자판과 같은 4×4 크기 */
    private fun numberRows() {
        fun n(t: String) = KeyDef(t, textSize = 24f) { onText(t) }
        row(n("1"), n("2"), n("3"), backspaceKey())
        row(n("4"), n("5"), n("6"), spaceKey())
        row(n("7"), n("8"), n("9"), KeyDef(",", fn = true, textSize = 20f) { onText(",") })
        row(
            KeyDef(if (textMode == Mode.KO) "가" else "ABC", fn = true, textSize = 17f) { mode = textMode; renderKeys() },
            n("0"),
            KeyDef(".", fn = true, textSize = 20f) { onText(".") },
            enterKey(),
        )
    }

    private fun symbolRows() {
        fun keysOf(vararg s: String) = s.map { t -> KeyDef(t, textSize = 19f) { onText(t) } }.toTypedArray()
        row(*keysOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"))
        row(*keysOf("!", "@", "#", "$", "%", "&", "*", "(", ")", "-"))
        row(*keysOf("~", "^", "'", "\"", ":", ";", "/", "?", "+"), backspaceKey())
        row(
            KeyDef(if (textMode == Mode.KO) "가" else "ABC", 1.3f, fn = true, textSize = 17f) { toSymbols() },
            KeyDef(",", textSize = 20f) { onText(",") },
            spaceKey(4f, "space"),
            KeyDef(".", textSize = 20f) { onText(".") },
            enterKey(1.4f),
        )
    }

    // ───────────────────────── 입력 처리 ─────────────────────────

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        cheonjiin.clear()
        dubeol.clear()
        if (!restarting) { replyRequestFor = null; editRequestFor = null }
        qwertyKo = settings.qwertyKorean
        punctIdx = -1
        val cls = (info?.inputType ?: 0) and EditorInfo.TYPE_MASK_CLASS
        mode = if (cls == EditorInfo.TYPE_CLASS_NUMBER || cls == EditorInfo.TYPE_CLASS_PHONE) Mode.NUM else textMode
        renderKeys()
        if (root != null) {
            clearStrip()
            hidePanel()
            editBtn.text = editLabel()
            refreshBig()
            // 키보드가 닫혀 있을 때 복사했어도, 열리면 번역 버튼을 띄운다
            main.postDelayed({ offerClipTranslate() }, 200)
        }
    }

    override fun onWindowHidden() {
        super.onWindowHidden()
        // 키보드가 내려가면 마이크도 완전히 끈다
        stopVoice()
    }

    override fun onFinishInput() {
        super.onFinishInput()
        composer.clear()
        punctIdx = -1
        stopVoice()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int,
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // 사용자가 커서를 옮기면 조합 중인 글자를 확정한다
        if ((!composer.isEmpty() || punctIdx >= 0) &&
            (candidatesEnd == -1 || newSelStart != candidatesEnd || newSelEnd != candidatesEnd)
        ) {
            composer.clear()
            punctIdx = -1
            ic()?.finishComposingText()
        }
        refreshBig()
    }

    private fun onConsonant(k: Int) {
        endPunct()
        cheonjiin.consonant(k)
        ic()?.setComposingText(cheonjiin.text(), 1)
    }

    /** 두벌식: 자모 하나 입력. Shift는 한 글자 뒤 풀린다 */
    private fun onJamo(j: Char) {
        endPunct()
        dubeol.add(j)
        ic()?.setComposingText(dubeol.text(), 1)
        if (shift) { shift = false; renderKeys() }
    }

    private fun onVowel(s: Char) {
        endPunct()
        cheonjiin.vowel(s)
        ic()?.setComposingText(cheonjiin.text(), 1)
    }

    private fun commitComposer() {
        if (!composer.isEmpty()) {
            ic()?.finishComposingText()
            composer.clear()
        }
    }

    private fun endPunct() {
        if (punctIdx >= 0) {
            ic()?.finishComposingText()
            punctIdx = -1
        }
    }

    private fun commitAll() {
        commitComposer()
        endPunct()
    }

    /** 삼성 천지인처럼 .,?! 키를 누를 때마다 . → , → ? → ! 순환 */
    private fun onPunct() {
        commitComposer()
        punctIdx = if (punctIdx >= 0) (punctIdx + 1) % PUNCT.length else 0
        ic()?.setComposingText(PUNCT[punctIdx].toString(), 1)
    }

    private fun onText(t: String, fromLetter: Boolean = false) {
        commitAll()
        ic()?.commitText(t, 1)
        if (fromLetter && shift) {
            shift = false
            renderKeys()
        }
    }

    private fun onBackspace() {
        val ic = ic() ?: return
        if (punctIdx >= 0) {
            ic.commitText("", 1)
            punctIdx = -1
            return
        }
        if (composer.backspace()) {
            val t = composer.text()
            if (t.isEmpty()) ic.commitText("", 1) else ic.setComposingText(t, 1)
            return
        }
        if (!ic.getSelectedText(0).isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }
        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
    }

    private fun onSpace() {
        // 천지인: 자음 바로 뒤의 첫 스페이스는 '분리'(ㄱ 다음 또 ㄱ을 쓰기 위해)
        if (mode == Mode.KO && composer.separate()) return
        commitAll()
        ic()?.commitText(" ", 1)
    }

    private fun onEnter() {
        commitAll()
        val ei = currentInputEditorInfo
        val opts = ei?.imeOptions ?: 0
        val action = opts and EditorInfo.IME_MASK_ACTION
        val noEnterAction = opts and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic()?.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun toggleLanguage() {
        commitAll()
        textMode = if (textMode == Mode.KO) Mode.EN else Mode.KO
        mode = textMode
        shift = false
        renderKeys()
    }

    private fun toNumbers() {
        commitAll()
        mode = Mode.NUM
        renderKeys()
    }

    private fun toSymbols() {
        commitAll()
        mode = if (mode == Mode.SYM) textMode else Mode.SYM
        renderKeys()
    }

    // ───────────────────────── 툴바 / 패널 ─────────────────────────

    private fun label(text: CharSequence, size: Float = 13f) = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(Ui.SUB)
        maxLines = 2
        setPadding(dp(6f), 0, dp(6f), 0)
    }

    private fun setStrip(views: List<View>) {
        strip.removeAllViews()
        for (v in views) {
            strip.addView(v, LinearLayout.LayoutParams(-2, -2).apply {
                setMargins(dp(3f), 0, dp(3f), 0)
                gravity = Gravity.CENTER_VERTICAL
            })
        }
        stripScroll.visibility = if (views.isEmpty()) View.GONE else View.VISIBLE
        stripScroll.post { stripScroll.scrollTo(0, 0) }
    }

    private fun showMsg(t: String) = setStrip(listOf(label(t)))
    private fun clearStrip() {
        strip.removeAllViews()
        stripScroll.visibility = View.GONE
    }
    private fun closeChip() = Ui.chip(this, "✕") {
        replyRequestFor = null
        cancelEditRequest(reshow = false)
        clearStrip(); hidePanel()
    }

    private fun showPanel(title: String, text: String, buttons: List<View>) {
        panelTitle.text = title
        panelText.text = text
        panelText.scrollTo(0, 0)
        panelButtons.removeAllViews()
        for (b in buttons) panelButtons.addView(b, LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, 0, dp(8f), 0) })
        panel.visibility = View.VISIBLE
    }

    private fun hidePanel() {
        if (root != null) panel.visibility = View.GONE
    }

    private fun showError(message: String) {
        clearStrip()
        showPanel("⚠ 문제가 생겼어요", message, listOf(
            Ui.chip(this, "AI 설정 열기") { openSettings() },
            Ui.chip(this, "닫기") { hidePanel() },
        ))
    }

    private fun openSettings() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun isBlockedField(): Boolean {
        val t = currentInputEditorInfo?.inputType ?: 0
        val cls = t and EditorInfo.TYPE_MASK_CLASS
        val variation = t and EditorInfo.TYPE_MASK_VARIATION
        val password = (cls == EditorInfo.TYPE_CLASS_TEXT && (
            variation == EditorInfo.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
            (cls == EditorInfo.TYPE_CLASS_NUMBER && variation == EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD)
        if (password) showMsg("비밀번호 칸에서는 쓸 수 없어요")
        return password
    }

    // ───────────────────────── 입력창 읽기/바꾸기 ─────────────────────────

    private fun readField(): Field? {
        val ic = ic() ?: return null
        val et = ic.getExtractedText(ExtractedTextRequest().apply { hintMaxChars = 100_000; hintMaxLines = 10_000 }, 0)
        val t = et?.text
        if (t != null) {
            val s = t.toString()
            return Field(s, et.startOffset, et.selectionEnd.coerceIn(0, s.length), 0, 0)
        }
        val b = ic.getTextBeforeCursor(10_000, 0)?.toString().orEmpty()
        val a = ic.getTextAfterCursor(10_000, 0)?.toString().orEmpty()
        return Field(b + a, -1, b.length, b.length, a.length)
    }

    private fun replaceField(f: Field, newText: String, newCursor: Int) {
        val ic = ic() ?: return
        ic.beginBatchEdit()
        if (f.offset >= 0) {
            ic.setSelection(f.offset, f.offset + f.text.length)
            ic.commitText(newText, 1)
            val c = f.offset + newCursor.coerceIn(0, newText.length)
            ic.setSelection(c, c)
        } else {
            ic.deleteSurroundingText(f.before, f.after)
            ic.commitText(newText, 1)
        }
        ic.endBatchEdit()
    }

    // ───────────────────────── 크게 보기 ─────────────────────────

    private fun toggleBig() {
        bigMode = !bigMode
        bigBox.visibility = if (bigMode) View.VISIBLE else View.GONE
        bigIcon.setImageResource(if (bigMode) R.drawable.ic_collapse else R.drawable.ic_expand)
        bigBtn.contentDescription = if (bigMode) "원래 크기로" else "크게 보기"
        refreshBig()
    }

    private fun toggleBigSize() {
        bigTall = !bigTall
        bigScroll.layoutParams = bigScroll.layoutParams.apply { height = dp(if (bigTall) 320f else 190f) }
        bigSizeBtn.text = if (bigTall) "작게" else "더 크게"
        refreshBig()
    }

    /** 입력창 내용이 바뀌거나 커서가 움직일 때마다 큰 화면을 다시 그린다 */
    private fun refreshBig() {
        if (!bigMode || root == null) return
        val f = readField()
        bigField = f
        if (f == null || f.text.isEmpty()) {
            bigText.text = SpannableString("여기에 쓰는 글이 크게 보여요").apply {
                setSpan(ForegroundColorSpan(Ui.SUB), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return
        }
        val c = f.cursor.coerceIn(0, f.text.length)
        val sb = android.text.SpannableStringBuilder(f.text)
        sb.insert(c, CURSOR)
        sb.setSpan(ForegroundColorSpan(Ui.BRAND_TEXT), c, c + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sb.setSpan(android.text.style.StyleSpan(Typeface.BOLD), c, c + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        bigText.text = sb
        bigText.post {
            val layout = bigText.layout ?: return@post
            val line = layout.getLineForOffset(c)
            val y = layout.getLineTop(line) - bigScroll.height / 3
            bigScroll.scrollTo(0, y.coerceAtLeast(0))
        }
    }

    /** 큰 화면에서 누른 자리로 입력창 커서를 옮긴다 */
    private fun tapBig(offsetInView: Int) {
        val f = bigField ?: return
        if (f.offset < 0) {
            showMsg("이 앱에서는 커서를 옮길 수 없어요")
            return
        }
        val c = f.cursor.coerceIn(0, f.text.length)
        // 화면에는 커서 표시(1글자)가 끼어 있으므로 그 뒤는 1을 빼 준다
        val pos = (if (offsetInView > c) offsetInView - 1 else offsetInView).coerceIn(0, f.text.length)
        commitAll()
        ic()?.setSelection(f.offset + pos, f.offset + pos)
    }

    private fun moveCursorToEnd() {
        val f = readField() ?: return
        if (f.offset < 0) return
        commitAll()
        ic()?.setSelection(f.offset + f.text.length, f.offset + f.text.length)
    }

    // ───────────────────────── 오타 검색 (인터넷·AI 없이) ─────────────────────────

    private fun runCheck() {
        if (isBlockedField()) return
        commitAll()
        hidePanel()
        val f = readField() ?: return
        if (f.text.isBlank()) {
            showMsg("검사할 글이 없어요")
            return
        }
        showIssues(TypoChecker.check(f.text))
    }

    private fun showIssues(issues: List<TypoChecker.Issue>, fixedCount: Int = 0) {
        val views = mutableListOf<View>()
        if (issues.isEmpty()) {
            views += label(if (fixedCount > 0) "✓ ${fixedCount}곳을 고쳤어요" else "✓ 오타를 찾지 못했어요")
        } else {
            if (issues.size > 1) views += Ui.chip(this, "모두 고치기 (${issues.size})", accent = true) { fixAll() }
            for (i in issues) views += issueChip(i)
        }
        views += closeChip()
        setStrip(views)
    }

    private fun visible(s: String) = if (s.isBlank()) "␣".repeat(s.length.coerceAtLeast(1)) else s

    /** "할께 → 할게" + 작은 글씨 이유. 누르면 그 부분만 고친다 */
    private fun issueChip(i: TypoChecker.Issue): View {
        val head = "${visible(i.original)} → ${visible(i.replacement)}"
        val sp = SpannableString("$head\n${i.reason}")
        sp.setSpan(RelativeSizeSpan(0.72f), head.length + 1, sp.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        sp.setSpan(ForegroundColorSpan(Ui.SUB), head.length + 1, sp.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return Ui.chip(this, "") { fixOne(i) }.apply {
            text = sp
            setPadding(dp(10f), dp(2f), dp(10f), dp(2f))
            maxLines = 2
        }
    }

    private fun fixOne(issue: TypoChecker.Issue) {
        val f = readField() ?: return
        val match = TypoChecker.check(f.text).firstOrNull {
            it.start == issue.start && it.original == issue.original && it.replacement == issue.replacement
        }
        if (match == null) {
            runCheck()
            return
        }
        replaceField(f, TypoChecker.apply(f.text, listOf(match)), mapCursor(f.cursor, listOf(match)))
        main.postDelayed({ recheck(0) }, 200)
    }

    private fun fixAll() {
        val f = readField() ?: return
        val issues = TypoChecker.check(f.text)
        if (issues.isEmpty()) {
            showIssues(issues)
            return
        }
        replaceField(f, TypoChecker.apply(f.text, issues), mapCursor(f.cursor, issues))
        main.postDelayed({ recheck(issues.size) }, 200)
    }

    private fun recheck(fixedCount: Int) {
        val f = readField() ?: return
        showIssues(TypoChecker.check(f.text), fixedCount)
    }

    private fun mapCursor(cursor: Int, applied: List<TypoChecker.Issue>): Int {
        var delta = 0
        for (i in applied.sortedBy { it.start }) {
            if (i.end <= cursor) delta += i.replacement.length - (i.end - i.start)
            else if (i.start < cursor) return i.start + delta + i.replacement.length
        }
        return cursor + delta
    }

    private fun undo(current: String, original: String) {
        val f = readField() ?: return
        if (f.text == current) {
            replaceField(f, original, original.length)
            setStrip(listOf(label("되돌렸어요"), closeChip()))
        } else {
            showMsg("글이 바뀌어서 되돌릴 수 없어요")
        }
    }

    // ───────────────────────── AI 편집 ─────────────────────────

    /**
     * 입력창 글을 AI가 다시 정리해서 바로 바꿔 넣는다.
     * original: 다른 말투로 다시 고칠 때의 원문, expected: 그때 입력창에 있어야 할 글(직전 편집 결과)
     */
    private fun aiEdit(style: EditStyle, original: String?, expected: String?) {
        if (isBlockedField()) return
        commitAll()
        hidePanel()
        if (!settings.aiReady()) {
            setStrip(listOf(label("편집하려면 AI를 연결해 주세요"),
                Ui.chip(this, "AI 연결하기", accent = true) { openSettings() }, closeChip()))
            return
        }
        val f = readField() ?: return
        if (expected != null && f.text != expected) {
            showMsg("글이 바뀌었어요. ✨ 편집을 다시 눌러 주세요")
            return
        }
        val source = original ?: f.text
        if (source.isBlank()) {
            showMsg("정리할 글이 없어요. 입력창에 먼저 써 주세요")
            return
        }
        val before = f.text
        val seq = ++requestSeq
        showMsg("✨ ${style.label} 고치는 중…")
        runAi(Languages.editPrompt(style), Languages.wrap(source), seq) { result ->
            val cur = readField()
            if (cur != null && cur.text == before) {
                replaceField(cur, result, result.length)
                showEditDone(source, result, "✓ ${style.label} 고쳤어요") { aiEdit(style, source, null) }
            } else {
                clearStrip()
                showPanel("✨ ${style.label} 고친 글", result, resultButtons(result))
            }
        }
    }

    /** 고친 뒤 줄: 되돌리기 · 다시 쓰기 · 모드 바꾸기 */
    private fun showEditDone(original: String, edited: String, title: String, again: () -> Unit) {
        setStrip(listOf(
            label(title),
            Ui.chip(this, "되돌리기") { undo(edited, original) },
            Ui.chip(this, "다시 쓰기") {
                val f = readField()
                if (f != null && f.text == edited) { replaceField(f, original, original.length); again() }
                else showMsg("글이 바뀌었어요. ✨ AI 편집을 다시 눌러 주세요")
            },
            Ui.chip(this, "모드 바꾸기") {
                val f = readField()
                if (f != null && f.text == edited) { replaceField(f, original, original.length); showEditOptions() }
                else showMsg("글이 바뀌었어요. ✨ AI 편집을 다시 눌러 주세요")
            },
            closeChip(),
        ))
    }

    /** ✨ AI 편집: 내가 쓴 글을 어떤 모드로 고칠지 고른다 (답장 모드와 같은 목록) */
    private fun showEditOptions() {
        if (isBlockedField()) return
        commitAll()
        hidePanel()
        if (!settings.aiReady()) {
            setStrip(listOf(label("편집하려면 AI를 연결해 주세요"),
                Ui.chip(this, "AI 연결하기", accent = true) { openSettings() }, closeChip()))
            return
        }
        val f = readField() ?: return
        if (f.text.isBlank()) {
            showMsg("고칠 글이 없어요. 입력창에 먼저 써 주세요")
            return
        }
        val views = mutableListOf<View>(
            label("✨ 내 글 고치기:"),
            Ui.chip(this, "✍️ 직접 요청", accent = true) { startEditRequest() },
            Ui.chip(this, "🧹 깔끔하게") { aiEdit(EditStyle.TIDY, null, null) },
        )
        for (t in ReplyTone.entries) views += Ui.chip(this, t.label) { toneEdit(t) }
        views += closeChip()
        setStrip(views)
        stripScroll.post { stripScroll.scrollTo(0, 0) }
    }

    /** 입력창 글을 회사·친구·연인 모드 말투로 고친다 */
    private fun toneEdit(tone: ReplyTone) {
        val f = readField() ?: return
        val source = f.text
        if (source.isBlank()) return showMsg("고칠 글이 없어요. 입력창에 먼저 써 주세요")
        val seq = ++requestSeq
        val name = tone.label.substringAfter(' ')
        showMsg("✨ $name 말투로 고치는 중…")
        runAi(Languages.toneEditPrompt(tone), Languages.wrap(source), seq) { result ->
            val cur = readField()
            if (cur != null && cur.text == source) {
                replaceField(cur, result, result.length)
                showEditDone(source, result, "✓ $name 말투로 고쳤어요") { toneEdit(tone) }
            } else {
                clearStrip()
                showPanel("✨ $name 고친 글", result, resultButtons(result))
            }
        }
    }

    /** '✍️ 직접 요청' 중인 내 글(초안). 이때 입력창에 쓴 글은 '고치는 방법 요청'으로 본다. */
    private var editRequestFor: String? = null

    /** 초안을 잠시 맡아 두고 입력창을 비워, 어떻게 고칠지 쓰거나 말하게 한다 */
    private fun startEditRequest() {
        val f = readField() ?: return
        if (f.text.isBlank()) return
        editRequestFor = f.text
        replaceField(f, "", 0)
        showEditRequestStrip()
    }

    private fun showEditRequestStrip() {
        if (editRequestFor == null) return
        setStrip(listOf(
            label("✍️ 쓰신 글은 맡아 뒀어요. 어떻게 고칠지 입력창에 적으세요 (말로 해도 돼요)"),
            Ui.chip(this, "➜ 이대로 고치기", accent = true) { runEditRequest() },
            Ui.chip(this, "취소") { cancelEditRequest(reshow = true) },
        ))
        stripScroll.post { stripScroll.scrollTo(0, 0) }
    }

    /** 직접 요청을 그만두고 맡아 둔 초안을 입력창에 되돌린다 */
    private fun cancelEditRequest(reshow: Boolean) {
        val draft = editRequestFor ?: return
        editRequestFor = null
        commitAll()
        readField()?.let { replaceField(it, draft, draft.length) }
        if (reshow) showEditOptions()
    }

    private fun runEditRequest() {
        val draft = editRequestFor ?: return
        commitAll()
        val f = readField()
        if (f == null || f.text.isBlank()) {
            showMsg("입력창에 어떻게 고칠지 먼저 적어 주세요. 예) 더 공손하게, 세 줄로")
            main.postDelayed({ if (editRequestFor != null) showEditRequestStrip() }, 2500)
            return
        }
        val request = f.text
        val seq = ++requestSeq
        showMsg("✍️ 요청대로 고치는 중…")
        runAi(Languages.CUSTOM_EDIT_PROMPT, Languages.customEditInput(draft, request), seq) { result ->
            val cur = readField()
            if (cur == null || cur.text != request) {
                editRequestFor = null
                clearStrip()
                showPanel("✨ 고친 글", result, resultButtons(result))
                return@runAi
            }
            editRequestFor = null
            replaceField(cur, result, result.length)
            setStrip(listOf(
                label("✓ 요청대로 고쳤어요. 확인하고 전송하세요"),
                Ui.chip(this, "되돌리기") { undo(result, draft) },
                Ui.chip(this, "다시 쓰기") {
                    readField()?.let { c -> if (c.text == result) replaceField(c, request, request.length) }
                    editRequestFor = draft
                    runEditRequest()
                },
                Ui.chip(this, "요청 고치기") {
                    readField()?.let { c -> if (c.text == result) replaceField(c, request, request.length) }
                    editRequestFor = draft
                    showEditRequestStrip()
                },
                closeChip(),
            ))
        }
    }

    // ───────────────────────── 번역 ─────────────────────────

    /** 🌐 번역: 지난번 언어(또는 받은 메시지의 언어)가 있으면 고르지 않고 바로 번역 */
    private fun quickTranslate() {
        val last = Languages.byCode(settings.lastTarget)
        if (last == null || !settings.aiReady()) return showLanguagePicker()
        if (isBlockedField()) return
        hidePanel()
        translateTo(last)
    }

    private fun showLanguagePicker() {
        if (isBlockedField()) return
        commitAll()
        hidePanel()
        if (!settings.aiReady()) {
            setStrip(listOf(label("번역하려면 AI를 연결해 주세요"),
                Ui.chip(this, "AI 연결하기", accent = true) { openSettings() }, closeChip()))
            return
        }
        val views = mutableListOf<View>(label("어느 나라 말로?"))
        for (l in Languages.ordered(settings.recentLanguages)) {
            views += Ui.chip(this, l.label) { translateTo(l) }
        }
        views += closeChip()
        setStrip(views)
    }

    private fun translateTo(lang: Language) {
        settings.rememberLanguage(lang.code)
        if (lang.code != "ko") settings.lastTarget = lang.code
        commitAll()
        val f = readField()
        if (f == null || f.text.isBlank()) {
            translateClipboard(lang)
            return
        }
        val seq = ++requestSeq
        showMsg("${lang.label}(으)로 번역 중…")
        runAi(Languages.translatePrompt(lang), Languages.wrap(f.text), seq) { result ->
            val cur = readField()
            if (cur != null && cur.text == f.text) {
                replaceField(cur, result, result.length)
                setStrip(listOf(
                    label("✓ ${lang.label}"),
                    Ui.chip(this, "되돌리기") { undo(result, f.text) },
                    Ui.chip(this, "다른 언어") { showLanguagePicker() },
                    closeChip(),
                ))
            } else {
                clearStrip()
                showPanel("번역 (${lang.label})", result, resultButtons(result))
            }
        }
    }

    /** 마지막으로 번역 버튼을 띄운(또는 이 키보드가 복사한) 글. 같은 글로 또 띄우지 않는다. */
    private var lastClipOffered: String? = null

    private fun clipText(): Pair<String, Long>? {
        val clip = getSystemService(ClipboardManager::class.java)?.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        val text = clip.getItemAt(0).coerceToText(this)?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return null
        return text to (clip.description?.timestamp ?: 0L)
    }

    /**
     * 받은 메시지 번역을 쉽게: 메시지를 길게 눌러 '복사'만 하면 키보드 위에
     * '🌐 한국어로 번역' 버튼이 뜨고, 누르면 바로 번역을 보여 준다.
     */
    private fun offerClipTranslate() {
        if (root == null || !isInputViewShown || listening) return
        if (!settings.aiReady()) return
        val (text, stamp) = clipText() ?: return
        if (text == lastClipOffered || text.length > 3000) return
        // 3분 넘게 지난 복사는 받은 메시지 번역용이 아닐 가능성이 크다
        if (stamp > 0) {
            // 기기에 따라 기준 시계가 달라서 둘 중 말이 되는 쪽으로 본다
            val ages = listOf(android.os.SystemClock.elapsedRealtime() - stamp, System.currentTimeMillis() - stamp)
            val age = ages.filter { it >= 0 }.minOrNull() ?: 0L
            if (age > 3 * 60_000L) return
        }
        // 지금 입력창에 쓰고 있는 글을 복사한 경우는 건너뛴다
        val field = readField()?.text?.toString().orEmpty()
        if (field.isNotBlank() && field.contains(text)) return
        lastClipOffered = text
        rememberIncomingLanguage(text)
        if (settings.autoClipTranslate) {
            // 설정에서 켠 경우: 복사하자마자 바로 번역
            translateText(text, Languages.autoTarget(text, settings.recentLanguages))
            return
        }
        showReplyOptions(text)
    }

    /** 외국어 메시지를 받았으면 그 나라 말을 기억해 둔다 → 답장을 쓰고 🌐 번역을 누르면 바로 그 말로 */
    private fun rememberIncomingLanguage(text: String) {
        Languages.detect(text)?.takeIf { it.code != "ko" }?.let {
            settings.lastTarget = it.code
            settings.rememberLanguage(it.code)
        }
    }

    // ───────────────────────── 받은 메시지에 AI 답장 ─────────────────────────

    private var replyStance = ReplyStance.AUTO

    /**
     * 메시지를 복사하면 뜨는 줄:
     * [✍️ 직접 요청] [👍 긍정] [🙅 부정] [💼 회사] [🍻 친구] [💕 다정한 연인] [😜 위트 있는 연인]
     * 긍정/부정은 먼저 골라 두는 선택(안 고르면 알아서), 모드를 누르면 그 말투로 답장을 써서 입력창에 넣는다.
     */
    private fun showReplyOptions(text: String) {
        val preview = text.replace('\n', ' ').let { if (it.length > 12) it.take(12) + "…" else it }
        val views = mutableListOf<View>(
            label("📋 \"$preview\" 답장:"),
            Ui.chip(this, "✍️ 직접 요청", accent = true) { startReplyRequest(text) },
        )
        for (st in listOf(ReplyStance.YES, ReplyStance.NO)) {
            val on = replyStance == st
            views += Ui.chip(this, if (on) "✓ ${st.label}" else st.label, accent = on) {
                replyStance = if (on) ReplyStance.AUTO else st
                showReplyOptions(text)
            }
        }
        for (t in ReplyTone.entries) {
            views += Ui.chip(this, t.label) { draftReply(text, t) }
        }
        val incoming = Languages.detect(text)
        val target = Languages.autoTarget(text, settings.recentLanguages)
        if (incoming != null && incoming.code != "ko") {
            views += Ui.chip(this, "🌐 뜻 보기") { translateText(text, target) }
        } else {
            views += Ui.chip(this, "🌐 번역") { pickLanguageForClip(text) }
        }
        views += closeChip()
        setStrip(views)
        stripScroll.post { stripScroll.scrollTo(0, 0) }
    }

    /** '✍️ 직접 요청' 중인 받은 메시지. 이때 입력창에 쓴 글은 '답장 요청'으로 본다. */
    private var replyRequestFor: String? = null

    /**
     * 입력창에 원하는 답장 방향을 쓰게 한다 (예: 정중하고 고마운 느낌으로 다섯 줄 이상).
     * 다 쓰고 '➜ 이대로 답장 쓰기'나 ✨ AI 편집을 누르면, AI가 그 요청대로 답장을 써서 입력창을 바꾼다.
     */
    private fun startReplyRequest(text: String) {
        replyRequestFor = text
        hidePanel()
        showReplyRequestStrip()
    }

    private fun showReplyRequestStrip() {
        val text = replyRequestFor ?: return
        val preview = text.replace('\n', ' ').let { if (it.length > 10) it.take(10) + "…" else it }
        setStrip(listOf(
            label("✍️ \"$preview\"에 보낼 답장을 어떻게 쓸지 입력창에 적으세요 (말로 해도 돼요)"),
            Ui.chip(this, "➜ 이대로 답장 쓰기", accent = true) { runReplyRequest() },
            Ui.chip(this, "취소") { replyRequestFor = null; showReplyOptions(text) },
        ))
        stripScroll.post { stripScroll.scrollTo(0, 0) }
    }

    private fun runReplyRequest() {
        val text = replyRequestFor ?: return
        commitAll()
        val f = readField()
        if (f == null || f.text.isBlank()) {
            showMsg("입력창에 원하는 답장 방향을 먼저 적어 주세요. 예) 정중하고 고마운 느낌으로 다섯 줄 이상")
            main.postDelayed({ if (replyRequestFor != null) showReplyRequestStrip() }, 2500)
            return
        }
        val request = f.text
        val seq = ++requestSeq
        showMsg("✍️ 요청대로 답장 쓰는 중…")
        runAi(Languages.CUSTOM_REPLY_PROMPT, Languages.customReplyInput(text, request), seq) { reply ->
            replyRequestFor = null
            val cur = readField()
            if (cur == null || cur.text != request) {
                clearStrip()
                showPanel("💬 답장 제안", reply, resultButtons(reply))
                return@runAi
            }
            replaceField(cur, reply, reply.length)
            val views = mutableListOf<View>(
                label("✓ 요청대로 답장을 썼어요. 확인하고 전송하세요"),
                Ui.chip(this, "다시 쓰기") {
                    readField()?.let { c -> if (c.text == reply) replaceField(c, request, request.length) }
                    replyRequestFor = text
                    runReplyRequest()
                },
                Ui.chip(this, "요청 고치기") {
                    readField()?.let { c -> if (c.text == reply) replaceField(c, request, request.length) }
                    startReplyRequest(text)
                },
            )
            Languages.detect(text)?.takeIf { it.code != "ko" }?.let { foreign ->
                views += Ui.chip(this, "🌐 ${foreign.label.substringAfter(' ')}로 바꾸기", accent = true) { translateTo(foreign) }
            }
            views += Ui.chip(this, "되돌리기") { undo(reply, request) }
            views += closeChip()
            setStrip(views)
        }
    }

    private fun draftReply(text: String, tone: ReplyTone) {
        val stance = replyStance
        val seq = ++requestSeq
        hidePanel()
        val how = if (stance == ReplyStance.AUTO) "" else " · ${stance.label.substringAfter(' ')}"
        showMsg("💬 ${tone.label.substringAfter(' ')}$how 답장 쓰는 중…")
        runAi(Languages.replyPrompt(tone, stance, text), Languages.wrap(text), seq) { reply ->
            val f = readField()
            if (f == null) {
                clearStrip()
                showPanel("💬 답장 제안", reply, resultButtons(reply))
                return@runAi
            }
            // 입력창이 비어 있으면 그대로, 쓰던 글이 있으면 그 뒤에 넣는다
            val newText = if (f.text.isBlank()) reply else f.text.trimEnd() + " " + reply
            replaceField(f, newText, newText.length)
            val views = mutableListOf<View>(
                label("✓ 답장을 넣었어요. 확인하고 전송하세요"),
                Ui.chip(this, "다시 쓰기") {
                    readField()?.let { cur -> if (cur.text == newText) replaceField(cur, f.text, f.text.length) }
                    replyStance = stance
                    draftReply(text, tone)
                },
            )
            val foreign = Languages.detect(text)?.takeIf { it.code != "ko" }
            if (foreign != null) {
                views += Ui.chip(this, "🌐 ${foreign.label.substringAfter(' ')}로 바꾸기", accent = true) { translateTo(foreign) }
            }
            views += Ui.chip(this, "모드 바꾸기") {
                readField()?.let { cur -> if (cur.text == newText) replaceField(cur, f.text, f.text.length) }
                showReplyOptions(text)
            }
            views += Ui.chip(this, "되돌리기") { undo(newText, f.text) }
            views += closeChip()
            setStrip(views)
        }
    }

    private fun pickLanguageForClip(text: String) {
        val views = mutableListOf<View>(label("어느 나라 말로?"))
        for (l in Languages.ordered(settings.recentLanguages)) {
            views += Ui.chip(this, l.label) {
                settings.rememberLanguage(l.code)
                if (l.code != "ko") settings.lastTarget = l.code
                translateText(text, l)
            }
        }
        views += closeChip()
        setStrip(views)
    }

    /** 복사한 글을 번역해서 위 창에 보여 준다 (원문도 함께) */
    private fun translateText(text: String, lang: Language) {
        rememberIncomingLanguage(text)
        val seq = ++requestSeq
        showMsg("${lang.label}(으)로 번역 중…")
        runAi(Languages.translatePrompt(lang), Languages.wrap(text), seq) { result ->
            clearStrip()
            val original = text.replace('\n', ' ').let { if (it.length > 40) it.take(40) + "…" else it }
            showPanel("📋 $original\n→ ${lang.label}", result,
                listOf(Ui.chip(this, "💬 답장 쓰기", accent = true) { hidePanel(); showReplyOptions(text) },
                    Ui.chip(this, "다른 언어") { pickLanguageForClip(text) }) + resultButtons(result))
        }
    }

    /** 입력창이 비어 있으면 복사해 둔 글(받은 메시지 등)을 번역해서 보여 준다. */
    private fun translateClipboard(lang: Language) {
        val cm = getSystemService(ClipboardManager::class.java)
        val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (clip.isBlank()) {
            showMsg("번역할 글이 없어요. 입력창에 쓰거나, 받은 메시지를 복사한 뒤 눌러 주세요")
            return
        }
        val seq = ++requestSeq
        showMsg("복사한 글을 ${lang.label}(으)로 번역 중…")
        runAi(Languages.translatePrompt(lang), Languages.wrap(clip), seq) { result ->
            clearStrip()
            showPanel("📋 복사한 글 → ${lang.label}", result, resultButtons(result))
        }
    }

    private fun resultButtons(result: String) = listOf(
        Ui.chip(this, "입력창에 넣기", accent = true) { ic()?.commitText(result, 1); hidePanel() },
        Ui.chip(this, "복사") {
            lastClipOffered = result
            getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("번역", result))
            panelTitle.text = "복사했어요"
        },
        Ui.chip(this, "닫기") { hidePanel() },
    )

    private fun runAi(system: String, user: String, seq: Int, onOk: (String) -> Unit) {
        worker.execute {
            try {
                val r = AiClient.complete(settings, system, user)
                main.post { if (seq == requestSeq) onOk(r) }
            } catch (e: AiException) {
                main.post { if (seq == requestSeq) showError(e.message ?: "알 수 없는 오류") }
            } catch (e: Exception) {
                main.post { if (seq == requestSeq) showError("알 수 없는 오류: ${e.javaClass.simpleName}") }
            }
        }
    }

    // ───────────────────────── 음성 입력 ─────────────────────────

    /** 큰 아이콘 하나짜리 둥근 버튼 (아이콘 26dp, 키보드 글자색) */
    private fun iconButton(icon: Int, description: String, onClick: () -> Unit) = FrameLayout(this).apply {
        background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), Ui.rounded(this@TypoKeyboardService, Ui.KEY_PRESSED, 16f))
            addState(intArrayOf(), Ui.rounded(this@TypoKeyboardService, Ui.KEY, 16f, Ui.STROKE))
        }
        minimumWidth = dp(46f)
        setPadding(dp(10f), 0, dp(10f), 0)
        isClickable = true
        contentDescription = description
        setOnClickListener { onClick() }
        addView(ImageView(this@TypoKeyboardService).apply {
            setImageResource(icon)
            setColorFilter(Ui.TEXT)
        }, FrameLayout.LayoutParams(dp(26f), dp(26f), Gravity.CENTER))
    }

    /** 마이크 버튼: 선 모양 마이크 아이콘 + (녹음 중) 정지 아이콘과 깜빡이는 빨간 점 */
    private fun buildMicButton(): FrameLayout {
        val btn = FrameLayout(this).apply {
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), Ui.rounded(this@TypoKeyboardService, Ui.KEY_PRESSED, 16f))
                addState(intArrayOf(), Ui.rounded(this@TypoKeyboardService, Ui.KEY, 16f, Ui.STROKE))
            }
            minimumWidth = dp(46f)
            setPadding(dp(11f), 0, dp(11f), 0)
            isClickable = true
            contentDescription = "음성 입력"
            setOnClickListener { toggleVoice() }
        }
        micIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_mic)
            setColorFilter(Ui.TEXT)
        }
        btn.addView(micIcon, FrameLayout.LayoutParams(dp(24f), dp(24f), Gravity.CENTER))
        micLabel = TextView(this).apply {
            text = "녹음 종료"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Ui.TEXT)
            visibility = View.GONE
        }
        btn.addView(micLabel, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        recDot = View(this).apply {
            setBackgroundResource(R.drawable.rec_dot)
            visibility = View.GONE
        }
        btn.addView(recDot, FrameLayout.LayoutParams(dp(8f), dp(8f), Gravity.TOP or Gravity.END).apply {
            setMargins(0, dp(5f), -dp(5f), 0)
        })
        return btn
    }

    private fun showMicState(recording: Boolean) {
        if (root == null) return
        micLabel.visibility = View.GONE
        micIcon.visibility = View.VISIBLE
        recBlink?.cancel()
        recBlink = null
        if (recording) {
            micIcon.setImageResource(R.drawable.ic_stop)
            micBtn.contentDescription = "녹음 정지"
            recDot.alpha = 1f
            recDot.visibility = View.VISIBLE
            recBlink = ObjectAnimator.ofFloat(recDot, View.ALPHA, 1f, 0.15f).apply {
                duration = 600
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                start()
            }
        } else {
            micIcon.setImageResource(R.drawable.ic_mic)
            micBtn.contentDescription = "음성 입력"
            recDot.visibility = View.GONE
        }
    }

    /** 정지 직후 "녹음 종료"를 잠깐 보여 주고 마이크 아이콘으로 되돌린다 */
    private fun showStoppedLabel() {
        if (root == null) return
        showMicState(false)
        micIcon.visibility = View.GONE
        micLabel.visibility = View.VISIBLE
        val gen = voiceGen
        main.postDelayed({
            if (!listening && gen == voiceGen && root != null) {
                micLabel.visibility = View.GONE
                micIcon.visibility = View.VISIBLE
            }
        }, 1500)
    }

    private fun toggleVoice() {
        if (listening) {
            userStopVoice()
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            showMsg("마이크 권한을 허용해 주세요")
            startActivity(Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_REQUEST_MIC, true))
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showMsg("이 휴대폰에 음성 인식 서비스가 없어요 (Google 앱 필요)")
            return
        }
        commitAll()
        hidePanel()
        listening = true
        voiceGen++
        restartFailures = 0
        showMicState(true)
        showMsg("🔴 듣고 있어요 · 다 말하면 ■ 정지를 누르세요")
        startSegment(voiceGen)
    }

    /** 한 번의 인식 구간을 시작한다. 구간이 끝나면 정지 전까지 다시 이 함수로 이어 듣는다. */
    private fun startSegment(gen: Int) {
        if (!listening || gen != voiceGen) return
        // 앞 글자와 붙지 않게 필요하면 띄어쓰기를 넣는다 (앞 내용은 지우지 않음)
        val before = ic()?.getTextBeforeCursor(1, 0)?.toString().orEmpty()
        segPrefix = if (before.isNotEmpty() && !before[0].isWhitespace()) " " else ""

        // 인식기는 한 번 만들어 계속 쓴다. 구간마다 지우고 새로 만들면
        // 휴대폰의 음성 인식 서비스 연결이 끊겨 오류 11이 날 수 있다.
        val r = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also { recognizer = it }
        r.setRecognitionListener(object : RecognitionListener {
            private fun live() = listening && gen == voiceGen
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                if (!live()) return
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (t.isNullOrBlank()) return
                // "끝"이 들리면 4초 침묵을 기다리지 않고 바로 마무리하게 한다.
                // 최종 결과(onResults)에서 다시 확인하므로 "끝까지"처럼 이어지면 그대로 쓴다.
                if (VoiceSymbols.stripEndCommand(t) != null) recognizer?.stopListening()
                ic()?.setComposingText(voiceText(t), 1)
            }

            override fun onResults(results: Bundle?) {
                if (!live()) return
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrBlank() && finishOnEndWord(t)) return
                if (!t.isNullOrBlank()) ic()?.commitText(voiceText(t), 1) else ic()?.finishComposingText()
                restartFailures = 0
                // 말이 잠깐 끊겨 인식이 끝나도 정지 전까지는 바로 이어 듣기
                main.postDelayed({ startSegment(gen) }, 150)
            }

            override fun onError(error: Int) {
                if (!live()) return
                ic()?.finishComposingText()
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                    SpeechRecognizer.ERROR_CLIENT -> {
                        // 조용해서 끝난 것 등: 정지 전까지 계속 다시 듣는다
                        restartFailures++
                        if (restartFailures > 30) {
                            failVoice("음성 인식이 계속 끊겨서 멈췄어요. 다시 눌러 주세요")
                        } else {
                            main.postDelayed({ startSegment(gen) }, if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 600 else 200)
                        }
                    }
                    ERR_SERVER_DISCONNECTED, ERR_TOO_MANY_REQUESTS, SpeechRecognizer.ERROR_SERVER -> {
                        // 음성 인식 서비스 연결이 끊김: 인식기를 새로 만들어 다시 연결한다
                        restartFailures++
                        recognizer?.destroy()
                        recognizer = null
                        if (restartFailures > 8) {
                            failVoice("휴대폰 음성 인식 서비스가 계속 끊겨요. 잠시 뒤 다시 눌러 주세요")
                        } else {
                            main.postDelayed({ startSegment(gen) }, 800L * restartFailures)
                        }
                    }
                    ERR_LANGUAGE_NOT_SUPPORTED, ERR_LANGUAGE_UNAVAILABLE ->
                        failVoice("이 휴대폰의 음성 인식이 이 언어를 지원하지 않아요 (Google 음성 인식에서 언어를 받아 주세요)")
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> failVoice("마이크 권한이 필요해요")
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> failVoice("인터넷 연결을 확인해 주세요")
                    else -> failVoice("음성 인식 오류 ($error)")
                }
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (textMode == Mode.EN) "en-US" else "ko-KR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // 지원하는 기기에서는 말이 멈춰도 조금 더 기다린다
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4000L)
        }
        r.startListening(intent)
    }

    /** 받아쓴 말 → "물결"은 ~, "따봉"은 👍, "엔터"는 줄바꿈 등으로 바꾸고 앞 띄어쓰기를 붙인다 */
    private fun voiceText(heard: String): String {
        val t = VoiceSymbols.apply(heard)
        val attach = t.isNotEmpty() && t[0] in "~!?.,\n"
        return if (attach) t else segPrefix + t
    }

    /** 말끝에 "끝"이라고 하면: "끝"은 빼고 들은 글을 넣은 뒤 정지 버튼을 누른 것처럼 끝낸다 */
    private fun finishOnEndWord(heard: String): Boolean {
        val rest = VoiceSymbols.stripEndCommand(heard) ?: return false
        if (rest.isBlank()) ic()?.setComposingText("", 1) else ic()?.setComposingText(voiceText(rest), 1)
        userStopVoice()
        return true
    }

    /** 사용자가 ■ 정지를 눌렀을 때: 들은 데까지 입력창에 남기고 마이크를 완전히 끈다 */
    private fun userStopVoice() {
        ic()?.finishComposingText()
        releaseRecognizer()
        clearStrip()
        showStoppedLabel()
        // 직접 요청 중이었으면 말로 요청한 뒤에도 '이대로 답장 쓰기'를 다시 보여 준다
        if (replyRequestFor != null) main.postDelayed({ showReplyRequestStrip() }, 1600)
        if (editRequestFor != null) main.postDelayed({ showEditRequestStrip() }, 1600)
    }

    private fun failVoice(message: String) {
        releaseRecognizer()
        showMicState(false)
        showMsg(message)
    }

    /** 키보드가 닫힐 때 등: 조용히 완전히 끈다 */
    private fun stopVoice() {
        val wasListening = listening
        releaseRecognizer()
        if (wasListening) ic()?.finishComposingText()
        showMicState(false)
    }

    private fun releaseRecognizer() {
        listening = false
        voiceGen++
        recognizer?.let {
            it.cancel()
            it.destroy()
        }
        recognizer = null
    }

    companion object {
        // 음성 인식 오류 번호 (안드로이드 12 이상에서 추가된 것, 옛 기기에서도 쓰려고 숫자로 둔다)
        private const val ERR_TOO_MANY_REQUESTS = 10
        private const val ERR_SERVER_DISCONNECTED = 11
        private const val ERR_LANGUAGE_NOT_SUPPORTED = 12
        private const val ERR_LANGUAGE_UNAVAILABLE = 13
        private const val PUNCT = ".,?!"
        private const val CURSOR = "▏"
    }
}
