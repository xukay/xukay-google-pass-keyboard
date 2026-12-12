package dev.passkeyboard

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Walks through the setup steps and gives two fields to try the keyboard in. */
class SetupActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        fun text(s: String, sp: Float = 15f) = TextView(this).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
            setPadding(0, pad / 2, 0, pad / 2)
        }.also { col.addView(it) }

        fun button(s: String, onTap: () -> Unit) = Button(this).apply {
            text = s
            setOnClickListener { onTap() }
        }.also { col.addView(it) }

        text("Pass Keyboard setup", 22f)

        text("1. Turn on Pass Keyboard in the keyboard list.")
        button("Open keyboard settings") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        text("2. Switch to Pass Keyboard (or use 🌐 / the keyboard icon in the nav bar).")
        button("Choose keyboard") {
            getSystemService(InputMethodManager::class.java)?.showInputMethodPicker()
        }

        text(
            "3. Make Google your autofill service: Settings › Passwords, passkeys & accounts " +
                "(older Android: System › Languages & input › Autofill service) › Google.",
        )
        button("Open system settings") { startActivity(Intent(Settings.ACTION_SETTINGS)) }

        text(
            "On a login screen your saved Google logins show as chips at the top of the " +
                "keyboard. Tap one to fill it. If there are none, tap 🔑 to open Google " +
                "Password Manager, copy the password, come back and tap 📋.",
        )

        text("Try it:", 17f)
        col.addView(EditText(this).apply { hint = "username" })
        col.addView(
            EditText(this).apply {
                hint = "password"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            },
        )

        setContentView(ScrollView(this).apply { addView(col) })
    }
}
