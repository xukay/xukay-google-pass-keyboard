package dev.passkeyboard

import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Size
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestion
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.widget.inline.InlineContentView
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi

/**
 * A small keyboard whose top strip shows saved logins from the phone's autofill service
 * (set it to Google to get Google Password Manager). Tapping a chip makes the autofill
 * service fill the field itself, so the password never passes through this keyboard.
 *
 * The 🔑 button opens Google Password Manager, so a password can be copied there and
 * put in the field with 📋, for fields where Google offers no suggestion.
 */
class PassKeyboardService : InputMethodService() {

    private lateinit var suggestionStrip: LinearLayout
    private lateinit var hintView: TextView
    private lateinit var keyArea: LinearLayout

    private var shifted = false
    private var symbols = false
    private var responseGeneration = 0

    private val handler = Handler(Looper.getMainLooper())

    // ---------------------------------------------------------------- views

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#ECEFF1"))
            setPadding(dp(4), dp(4), dp(4), dp(6))
        }

        // Toolbar: [🔑] [📋] [suggestions ......] [🌐]
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        toolbar.addView(
            toolButton("🔑") { openPasswordManager() }.apply {
                setOnLongClickListener { nextPasswordManagerTarget(); true }
            },
        )
        toolbar.addView(toolButton("📋") { pasteFromClipboard() })

        suggestionStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        hintView = TextView(this).apply {
            setTextColor(Color.DKGRAY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(8), 0, dp(8), 0)
        }
        val scroller = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(suggestionStrip)
        }
        toolbar.addView(scroller, LinearLayout.LayoutParams(0, dp(44), 1f))
        toolbar.addView(toolButton("🌐") { switchKeyboard() })
        root.addView(toolbar)

        keyArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(keyArea)
        buildKeys()
        showHint()
        return root
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        shifted = false
        symbols = false
        if (::keyArea.isInitialized) {
            buildKeys()
            if (!restarting) showHint()
        }
    }

    private fun showHint() {
        suggestionStrip.removeAllViews()
        hintView.text = if (isPasswordField()) {
            "No saved login here. Tap 🔑, copy it, then 📋"
        } else {
            "Saved logins appear here"
        }
        suggestionStrip.addView(hintView)
    }

    // ------------------------------------------------- inline autofill suggestions

    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest {
        val style = InlineSuggestionUi.newStyleBuilder().build()
        val styles = UiVersions.newStylesBuilder().addStyle(style).build()
        val spec = InlinePresentationSpec.Builder(
            Size(dp(80), dp(36)),
            Size(dp(260), dp(40)),
        ).setStyle(styles).build()
        // The last spec is reused for every further suggestion.
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(6)
            .build()
    }

    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        val suggestions: List<InlineSuggestion> = response.inlineSuggestions
        val generation = ++responseGeneration
        if (suggestions.isEmpty()) {
            showHint()
            return true
        }
        val views = arrayOfNulls<View>(suggestions.size)
        var pending = suggestions.size
        val size = Size(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)

        suggestions.forEachIndexed { index, suggestion ->
            suggestion.inflate(this, size, mainExecutor) { view: InlineContentView? ->
                // Throw away views from an older response.
                if (generation != responseGeneration) return@inflate
                views[index] = view
                if (--pending == 0) {
                    suggestionStrip.removeAllViews()
                    // Pinned chips (such as the service's own menu) go last.
                    val ordered = suggestions.indices.sortedBy { suggestions[it].info.isPinned }
                    for (i in ordered) {
                        val v = views[i] ?: continue
                        val lp = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                        ).apply { marginEnd = dp(6) }
                        suggestionStrip.addView(v, lp)
                    }
                    if (suggestionStrip.childCount == 0) showHint()
                }
            }
        }
        return true
    }

    // --------------------------------------------------------- toolbar actions

    /**
     * Ways to open Google Password Manager, best first. Google publishes no intent for it, so
     * this looks for exported Password Manager screens in Google Play services on this phone.
     * After those come Android's "Passwords, passkeys & accounts" settings and then the web page.
     */
    private fun passwordManagerTargets(): List<Pair<String, Intent>> {
        val targets = mutableListOf<Pair<String, Intent>>()
        try {
            @Suppress("DEPRECATION")
            val info = packageManager.getPackageInfo(GMS, PackageManager.GET_ACTIVITIES)
            info.activities.orEmpty()
                .filter { it.exported && it.enabled }
                .mapNotNull { a ->
                    val n = a.name.lowercase()
                    val score = when {
                        "passwordmanager" in n -> 0
                        "credential.manager" in n -> 1
                        "password" in n && "settings" !in n -> 2
                        else -> return@mapNotNull null
                    }
                    score to a.name
                }
                .sortedWith(compareBy({ it.first }, { it.second.length }))
                .forEach { (_, name) ->
                    targets += name.substringAfterLast('.') to Intent(Intent.ACTION_MAIN)
                        .setClassName(GMS, name)
                }
        } catch (_: Exception) {
            // Google Play services not installed or not visible.
        }
        // Android 14+: Settings › Passwords, passkeys & accounts. Tap Google there.
        targets += "Passwords & accounts settings" to Intent("android.settings.CREDENTIAL_PROVIDER")
        targets += "passwords.google.com" to
            Intent(Intent.ACTION_VIEW, Uri.parse("https://passwords.google.com"))
        return targets
    }

    /** Tap: open the saved choice, falling through to the next one on failure. */
    private fun openPasswordManager() = launchTarget(prefs.getInt(KEY_TARGET, 0), advance = false)

    /** Long-press: try the next option and remember it. */
    private fun nextPasswordManagerTarget() =
        launchTarget(prefs.getInt(KEY_TARGET, 0) + 1, advance = true)

    private fun launchTarget(start: Int, advance: Boolean) {
        val targets = passwordManagerTargets()
        for (step in targets.indices) {
            val i = (start + step) % targets.size
            val (label, intent) = targets[i]
            try {
                startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                prefs.edit().putInt(KEY_TARGET, i).apply()
                if (advance) toast("🔑 option ${i + 1}/${targets.size}: $label")
                return
            } catch (_: Exception) {
                // Try the next one.
            }
        }
        toast("Could not open Google Password Manager")
    }

    private val prefs by lazy { getSharedPreferences("pass_keyboard", MODE_PRIVATE) }

    private fun pasteFromClipboard() {
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        val clip = cm.primaryClip
        val text = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(this)?.toString()
        } else {
            null
        }
        if (text.isNullOrEmpty()) {
            toast("Clipboard is empty: copy the password first")
            return
        }
        currentInputConnection?.commitText(text, 1)
        // Clear the clipboard so the password does not stay there.
        try {
            cm.clearPrimaryClip()
        } catch (_: Exception) {
        }
        toast("Pasted, clipboard cleared")
    }

    private fun switchKeyboard() {
        if (!switchToNextInputMethod(false)) {
            getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                ?.showInputMethodPicker()
        }
    }

    // --------------------------------------------------------------- keyboard

    private fun buildKeys() {
        keyArea.removeAllViews()
        val rows = if (symbols) {
            listOf("1234567890", "@#$%&-+()/", "*\"':;!?_=")
        } else {
            listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        }

        rows.forEachIndexed { rowIndex, chars ->
            val row = newRow()
            if (rowIndex == 2) {
                row.addView(
                    key(if (symbols) "~" else if (shifted) "⬆" else "⇧", 1.5f) {
                        if (symbols) type("~") else {
                            shifted = !shifted; buildKeys()
                        }
                    },
                )
            }
            for (c in chars) {
                val label = if (shifted && !symbols) c.uppercaseChar().toString() else c.toString()
                row.addView(key(label) { type(label) })
            }
            if (rowIndex == 2) row.addView(backspaceKey())
            keyArea.addView(row)
        }

        val bottom = newRow()
        bottom.addView(key(if (symbols) "abc" else "?123", 1.5f) { symbols = !symbols; buildKeys() })
        bottom.addView(key(",") { type(",") })
        bottom.addView(key("space", 5f) { type(" ") })
        bottom.addView(key(".") { type(".") })
        bottom.addView(key("⏎", 1.5f) { enter() })
        keyArea.addView(bottom)
    }

    private fun type(text: String) {
        currentInputConnection?.commitText(text, 1)
        if (shifted && !symbols) {
            shifted = false
            buildKeys()
        }
    }

    private fun enter() {
        val ei = currentInputEditorInfo ?: return
        val action = ei.imeOptions and EditorInfo.IME_MASK_ACTION
        val noEnterAction = ei.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
        if (!noEnterAction && action != EditorInfo.IME_ACTION_NONE &&
            action != EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            currentInputConnection?.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun isPasswordField(): Boolean {
        val type = currentInputEditorInfo?.inputType ?: return false
        val variation = type and InputType.TYPE_MASK_VARIATION
        return when (type and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_TEXT -> variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun newRow() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50))
    }

    private fun keyBackground(pressed: Boolean = false) = GradientDrawable().apply {
        cornerRadius = dp(6).toFloat()
        setColor(if (pressed) Color.parseColor("#B0BEC5") else Color.WHITE)
    }

    private fun key(label: String, weight: Float = 1f, onTap: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (label.length > 1) 14f else 20f)
            background = keyBackground()
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight)
                .apply { setMargins(dp(2), dp(3), dp(2), dp(3)) }
            setOnClickListener { onTap() }
        }

    private fun backspaceKey(): TextView {
        val view = key("⌫", 1.5f) {}
        view.setOnClickListener(null)
        val repeat = object : Runnable {
            override fun run() {
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                handler.postDelayed(this, 60)
            }
        }
        view.setOnTouchListener { v, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.background = keyBackground(pressed = true)
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                    handler.postDelayed(repeat, 400)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.background = keyBackground()
                    handler.removeCallbacks(repeat)
                }
            }
            true
        }
        return view
    }

    private fun toolButton(label: String, onTap: () -> Unit) = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        typeface = Typeface.DEFAULT_BOLD
        background = keyBackground()
        layoutParams = LinearLayout.LayoutParams(dp(44), dp(40)).apply { setMargins(dp(2), 0, dp(2), 0) }
        setOnClickListener { onTap() }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val GMS = "com.google.android.gms"
        const val KEY_TARGET = "password_manager_target"
    }
}
