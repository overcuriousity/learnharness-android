package io.github.overcuriousity.learnharness

import android.content.Context
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.isGone
import androidx.core.view.isVisible
import java.security.cert.X509Certificate
import java.text.DateFormat

/** The plain page that covers the web view whenever the app itself has something to say. */
class MessageScreen(context: Context, attributes: AttributeSet? = null) : ScrollView(context, attributes) {
    class Action(val label: Int, val run: () -> Unit)

    private val title: TextView
    private val text: TextView
    private val details: TextView
    private val input: EditText
    private val user: EditText
    private val password: EditText
    private val primary: Button
    private val secondary: Button

    init {
        LayoutInflater.from(context).inflate(R.layout.message_screen, this, true)
        title = findViewById(R.id.title)
        text = findViewById(R.id.text)
        details = findViewById(R.id.details)
        input = findViewById(R.id.input)
        user = findViewById(R.id.user)
        password = findViewById(R.id.password)
        primary = findViewById(R.id.primary)
        secondary = findViewById(R.id.secondary)
        setBackgroundColor(context.getColor(R.color.white))
        isFillViewport = true
        isClickable = true
        isGone = true
    }

    private fun show(title: String, text: String?, details: String?, primary: Action?, secondary: Action?) {
        this.title.text = title
        this.text.setOrHide(text)
        this.details.setOrHide(details)
        for (field in listOf(input, user, password)) field.isGone = true
        password.text = null
        this.primary.setAction(primary)
        this.secondary.setAction(secondary)
        isVisible = true
        scrollTo(0, 0)
    }

    fun hide() {
        if (isGone) return
        isGone = true
        context.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(windowToken, 0)
    }

    fun showAddress(current: String, onAddress: (ServerAddress) -> Unit) {
        val submit = {
            when (val result = parseServerAddress(input.text.toString())) {
                is AddressResult.Ok -> onAddress(result.address)
                is AddressResult.Invalid -> text.text = result.message
            }
        }
        show(string(R.string.server_address), string(R.string.server_address_text), null, Action(R.string.connect, submit), null)
        input.isVisible = true
        input.setText(current)
        input.setSelection(current.length)
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
    }

    /** Says what is going on, but only if it takes long enough to be worth redrawing the screen. */
    fun showConnecting(server: ServerAddress, settings: Action) =
        show(string(R.string.connecting, server.shown), null, null, null, settings)

    fun showCertificate(server: ServerAddress, certificate: X509Certificate, old: String?, trust: () -> Unit, cancel: () -> Unit) {
        val details = string(
            R.string.trust_details,
            server.shown,
            certificate.subjectX500Principal.name,
            DateFormat.getDateInstance(DateFormat.LONG).format(certificate.notAfter),
            fingerprint(certificate.encoded),
        )
        if (old == null) {
            show(string(R.string.trust_title), string(R.string.trust_text), details, Action(R.string.trust_button, trust), Action(R.string.cancel, cancel))
        } else {
            show(
                string(R.string.changed_title), string(R.string.changed_text), string(R.string.changed_details, details, old),
                Action(R.string.changed_button, trust), Action(R.string.cancel, cancel),
            )
        }
    }

    fun showCertificateRefused(tryAgain: Action, settings: Action) =
        show(string(R.string.changed_title), string(R.string.changed_refused), null, tryAgain, settings)

    fun showLogin(rejected: Login?, onLogin: (Login) -> Unit, cancel: () -> Unit) {
        val submit = { onLogin(Login(user.text.toString(), password.text.toString())) }
        show(
            string(R.string.login_title), string(if (rejected == null) R.string.login_text else R.string.login_rejected), null,
            Action(R.string.login_button, submit), Action(R.string.cancel, cancel),
        )
        user.isVisible = true
        password.isVisible = true
        user.setText(rejected?.user.orEmpty())
        password.setOnEditorActionListener { _, _, _ -> submit(); true }
        (if (rejected == null) user else password).requestFocus()
    }

    fun showLoginMissing(tryAgain: Action, settings: Action) =
        show(string(R.string.login_missing_title), string(R.string.login_missing_text), null, tryAgain, settings)

    fun showRefused(server: ServerAddress, tryAgain: Action, settings: Action) =
        show(string(R.string.refused_title), string(R.string.refused_text, server.origin), null, tryAgain, settings)

    fun showOldEngine(installed: String?, tryAgain: Action, settings: Action) = show(
        string(R.string.old_engine_title), string(R.string.old_engine_text, NEEDED_ENGINE),
        string(R.string.old_engine_installed, installed ?: "–"), tryAgain, settings,
    )

    fun showUnreachable(server: ServerAddress, reason: String, tryAgain: Action, settings: Action) =
        show(string(R.string.unreachable_title), string(R.string.unreachable_text, server.shown), reason, tryAgain, settings)

    fun showProviderFailed(provider: String, reason: String, tryAgain: Action, settings: Action) =
        show(string(R.string.provider_failed_title), string(R.string.provider_failed_text, provider), reason, tryAgain, settings)

    private fun string(id: Int, vararg arguments: Any) = context.getString(id, *arguments)

    private fun TextView.setOrHide(value: String?) {
        text = value
        isVisible = value != null
    }

    private fun Button.setAction(action: Action?) {
        isVisible = action != null
        if (action != null) {
            setText(action.label)
            setOnClickListener { action.run() }
        }
    }
}
