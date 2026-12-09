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
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors

/**
 * 천지인 한글 키보드 + 오타 검색 + 음성 입력 + AI 번역.
 */
class TypoKeyboardService : InputMethodService() {

    private enum class Mode { KO, EN, SYM }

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
    private val composer = CheonjiinComposer()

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
    private lateinit var micBtn: TextView
    private lateinit var editBtn: TextView
    private lateinit var bigBox: LinearLayout
    private lateinit var bigScroll: ScrollView
    private lateinit var bigText: TextView
    private lateinit var bigBtn: TextView
    private var bigMode = false
    private var bigTall = false
    private lateinit var bigSizeBtn: TextView
    private var bigField: Field? = null
    private lateinit var keys: LinearLayout

    private var recognizer: SpeechRecognizer? = null
    private var listening = false

    private fun dp(v: Float) = Ui.dp(this, v)
    private fun ic() = currentInputConnection

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
    }

    override fun onDestroy() {
        stopVoice()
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
        micBtn = Ui.chip(this, "🎤") { toggleVoice() }
        bar.addView(micBtn, barLp(0f))
        bar.addView(Ui.chip(this, "✓ 오타 검색", accent = true) { runCheck() }.small(), barLp(1f))
        bar.addView(Ui.chip(this, "🌐 번역") { showLanguagePicker() }.small(), barLp(0.85f))
        editBtn = Ui.chip(this, editLabel()) { aiEdit(EditStyle.TIDY, null, null) }.small()
        bar.addView(editBtn, barLp(1.15f))
        bigBtn = Ui.chip(this, "⤢") { toggleBig() }
        bar.addView(bigBtn, barLp(0f))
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
    }

    /** 고른 AI가 Claude면 '클로드 편집', 다른 AI면 'AI 편집' */
    private fun editLabel() = if (settings.provider == Provider.CLAUDE) "✨ 클로드 편집" else "✨ AI 편집"

    private fun renderKeys() {
        if (root == null) return
        keys.removeAllViews()
        when (mode) {
            Mode.KO -> koreanRows()
            Mode.EN -> englishRows()
            Mode.SYM -> symbolRows()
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

    private fun koreanRows() {
        fun v(c: Char) = KeyDef(c.toString(), textSize = 24f) { onVowel(c) }
        fun c(i: Int) = KeyDef(CheonjiinComposer.KEY_LABELS[i], textSize = 21f) { onConsonant(i) }
        row(v(CheonjiinComposer.I), v(CheonjiinComposer.DOT), v(CheonjiinComposer.EU), backspaceKey())
        row(c(0), c(1), c(2), spaceKey())
        row(c(3), c(4), c(5), KeyDef(".,?!", fn = true, textSize = 17f) { onPunct() })
        row(symKey(), langKey(), c(6), enterKey())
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
        composer.clear()
        punctIdx = -1
        val cls = (info?.inputType ?: 0) and EditorInfo.TYPE_MASK_CLASS
        mode = if (cls == EditorInfo.TYPE_CLASS_NUMBER || cls == EditorInfo.TYPE_CLASS_PHONE) Mode.SYM else textMode
        renderKeys()
        if (root != null) {
            clearStrip()
            hidePanel()
            editBtn.text = editLabel()
            refreshBig()
        }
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
        composer.consonant(k)
        ic()?.setComposingText(composer.text(), 1)
    }

    private fun onVowel(s: Char) {
        endPunct()
        composer.vowel(s)
        ic()?.setComposingText(composer.text(), 1)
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
    private fun closeChip() = Ui.chip(this, "✕") { clearStrip(); hidePanel() }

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

    private fun mapCursor(cursor: Int, applied: List<TypoChecker.Issue>): Int {
        var delta = 0
        for (i in applied.sortedBy { it.start }) {
            if (i.end <= cursor) delta += i.replacement.length - (i.end - i.start)
            else if (i.start < cursor) return i.start + delta + i.replacement.length
        }
        return cursor + delta
    }

    // ───────────────────────── 크게 보기 ─────────────────────────

    private fun toggleBig() {
        bigMode = !bigMode
        bigBox.visibility = if (bigMode) View.VISIBLE else View.GONE
        bigBtn.text = if (bigMode) "⤡" else "⤢"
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
        sb.setSpan(ForegroundColorSpan(Ui.BRAND), c, c + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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

    // ───────────────────────── 오타 검색 ─────────────────────────

    private fun runCheck() {
        if (isBlockedField()) return
        commitAll()
        hidePanel()
        val f = readField() ?: return
        if (f.text.isBlank()) {
            showMsg("검사할 글이 없어요")
            return
        }
        val useAi = settings.aiProofread && settings.aiReady()
        showIssues(TypoChecker.check(f.text), aiPending = useAi, aiCorrected = null)
        if (useAi) {
            val seq = ++requestSeq
            runAi(Languages.PROOFREAD_PROMPT, Languages.wrap(f.text), seq) { corrected ->
                val cur = readField()
                if (cur != null && cur.text == f.text) {
                    showIssues(TypoChecker.check(cur.text), aiPending = false,
                        aiCorrected = corrected.takeIf { it != cur.text })
                }
            }
        }
    }

    private fun showIssues(issues: List<TypoChecker.Issue>, aiPending: Boolean, aiCorrected: String?) {
        val views = mutableListOf<View>()
        if (issues.size > 1) views += Ui.chip(this, "모두 고치기 (${issues.size})", accent = true) { fixAll() }
        for (i in issues) views += issueChip(i)
        if (aiCorrected != null) views += Ui.chip(this, "✨ AI 교정 보기", accent = true) { showAiProofread(aiCorrected) }
        if (aiPending) views += label("AI 검사 중…")
        if (views.isEmpty()) views += label("✓ 오타를 찾지 못했어요")
        views += closeChip()
        setStrip(views)
    }

    private fun visible(s: String) = if (s.isBlank()) "␣".repeat(s.length.coerceAtLeast(1)) else s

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
        main.postDelayed({ recheckRulesOnly() }, 200)
    }

    private fun fixAll() {
        val f = readField() ?: return
        val issues = TypoChecker.check(f.text)
        if (issues.isEmpty()) {
            showMsg("✓ 오타를 찾지 못했어요")
            return
        }
        replaceField(f, TypoChecker.apply(f.text, issues), mapCursor(f.cursor, issues))
        main.postDelayed({ recheckRulesOnly(fixedCount = issues.size) }, 200)
    }

    private fun recheckRulesOnly(fixedCount: Int = 0) {
        val f = readField() ?: return
        val issues = TypoChecker.check(f.text)
        if (issues.isEmpty()) {
            setStrip(listOf(label(if (fixedCount > 0) "✓ ${fixedCount}곳을 고쳤어요" else "✓ 다 고쳤어요"), closeChip()))
        } else {
            showIssues(issues, aiPending = false, aiCorrected = null)
        }
    }

    private fun showAiProofread(corrected: String) {
        val original = readField()?.text ?: return
        showPanel("✨ AI 교정본", corrected, listOf(
            Ui.chip(this, "이걸로 바꾸기", accent = true) {
                val f = readField()
                if (f != null && f.text == original) {
                    replaceField(f, corrected, corrected.length)
                    hidePanel()
                    setStrip(listOf(label("✓ AI 교정을 적용했어요"),
                        Ui.chip(this, "되돌리기") { undo(corrected, original) }, closeChip()))
                } else {
                    showMsg("글이 바뀌었어요. 다시 검사해 주세요")
                    hidePanel()
                }
            },
            Ui.chip(this, "닫기") { hidePanel() },
        ))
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

    // ───────────────────────── 클로드(AI) 편집 ─────────────────────────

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
                showEditDone(source, result, style)
            } else {
                clearStrip()
                showPanel("✨ ${style.label} 고친 글", result, resultButtons(result))
            }
        }
    }

    private fun showEditDone(original: String, edited: String, style: EditStyle) {
        val views = mutableListOf<View>(
            label("✓ ${style.label} 고쳤어요"),
            Ui.chip(this, "되돌리기") { undo(edited, original) },
        )
        for (s in EditStyle.entries) {
            if (s != style) views += Ui.chip(this, s.label) { aiEdit(s, original, edited) }
        }
        views += closeChip()
        setStrip(views)
    }

    // ───────────────────────── 번역 ─────────────────────────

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

    private fun toggleVoice() {
        if (listening) {
            recognizer?.stopListening()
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
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = showMsg("🎙 듣고 있어요… 말씀하세요")
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() = showMsg("알아듣는 중…")
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrEmpty()) ic()?.setComposingText(t, 1)
            }

            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!t.isNullOrEmpty()) ic()?.commitText(t, 1) else ic()?.finishComposingText()
                stopVoice()
                if (!t.isNullOrEmpty() && settings.checkAfterVoice) main.postDelayed({ runCheck() }, 250)
                else clearStrip()
            }

            override fun onError(error: Int) {
                ic()?.finishComposingText()
                stopVoice()
                showMsg(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "잘 못 알아들었어요. 다시 말씀해 주세요"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "말소리가 들리지 않아 멈췄어요"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한이 필요해요"
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "인터넷 연결을 확인해 주세요"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "음성 인식이 바빠요. 잠시 후 다시 눌러 주세요"
                    else -> "음성 인식 오류 ($error)"
                })
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (textMode == Mode.EN) "en-US" else "ko-KR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        listening = true
        micBtn.text = "⏹"
        micBtn.setTypeface(null, Typeface.BOLD)
        r.startListening(intent)
    }

    private fun stopVoice() {
        listening = false
        recognizer?.let {
            it.cancel()
            it.destroy()
        }
        recognizer = null
        if (root != null) {
            micBtn.text = "🎤"
            micBtn.setTypeface(null, Typeface.NORMAL)
        }
    }

    companion object {
        private const val PUNCT = ".,?!"
        private const val CURSOR = "▏"
    }
}
