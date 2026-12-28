package io.github.overcuriousity.learnharness

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import kotlin.system.exitProcess

/** The app's own settings. The main screen looks at them when it is shown again. */
class SettingsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.settings_screen)
        val settings = AppSettings(this)

        val address = findViewById<EditText>(R.id.address)
        val note = findViewById<TextView>(R.id.address_note)
        if (savedInstanceState == null) address.setText(settings.server?.shown)
        val save = {
            note.text = when (val result = parseServerAddress(address.text.toString())) {
                is AddressResult.Invalid -> result.message
                is AddressResult.Ok -> {
                    val changed = settings.server != result.address
                    settings.server = result.address
                    if (changed) restart()
                    address.setText(result.address.shown)
                    getString(R.string.saved)
                }
            }
        }
        findViewById<Button>(R.id.save).setOnClickListener { save() }
        address.setOnEditorActionListener { _, _, _ -> save(); false }

        val sizes = findViewById<RadioGroup>(R.id.text_size)
        for (percent in TEXT_SIZES) {
            val choice = layoutInflater.inflate(R.layout.text_size, sizes, false) as RadioButton
            choice.id = percent
            choice.text = if (percent == 100) getString(R.string.text_size_normal) else getString(R.string.text_size_percent, percent)
            sizes.addView(choice)
        }
        sizes.check(settings.textPercent)
        sizes.setOnCheckedChangeListener { _, percent -> settings.textPercent = percent }

        val look = findViewById<CheckBox>(R.id.look)
        look.isChecked = settings.ePaperLook
        look.setOnCheckedChangeListener { _, on -> settings.ePaperLook = on }

        findViewById<Button>(R.id.forget_login).setOnClickListener {
            CredentialStore(this).delete()
            restart()
        }
        findViewById<Button>(R.id.forget_certificate).setOnClickListener {
            settings.pinnedFingerprint = null
            restart()
        }
        findViewById<TextView>(R.id.version).text = getString(R.string.version, BuildConfig.VERSION_NAME)
    }

    /**
     * The web view keeps accepted logins, certificates and open connections
     * until its process ends, and would use them without asking.
     */
    private fun restart() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        exitProcess(0)
    }

    private companion object {
        val TEXT_SIZES = listOf(100, 110, 125, 150)
    }
}
