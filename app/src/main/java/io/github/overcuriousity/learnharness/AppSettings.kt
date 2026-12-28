package io.github.overcuriousity.learnharness

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/**
 * What the app remembers, except the login. What the user decides is written
 * at once, because forgetting something ends the app's process right after.
 */
class AppSettings(context: Context) {
    private val credentials = CredentialStore(context)
    private val store: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Another server starts from nothing: certificate, login and last page belong to the old one. */
    var server: ServerAddress?
        get() = store.getString("host", null)?.let { ServerAddress(it, store.getInt("port", 443)) }
        set(value) {
            if (value == server) return
            credentials.delete()
            store.edit(commit = true) {
                remove("certificate")
                remove("lastPath")
                if (value == null) {
                    remove("host")
                    remove("port")
                } else {
                    putString("host", value.host)
                    putInt("port", value.port)
                }
            }
        }

    /** SHA-256 of the certificate the user has confirmed. */
    var pinnedFingerprint: String?
        get() = store.getString("certificate", null)
        set(value) = store.edit(commit = true) { putString("certificate", value) }

    var lastPath: String
        get() = store.getString("lastPath", null) ?: "/"
        set(value) = store.edit { putString("lastPath", value) }

    var textPercent: Int
        get() = store.getInt("textPercent", 100)
        set(value) = store.edit(commit = true) { putInt("textPercent", value) }

    var ePaperLook: Boolean
        get() = store.getBoolean("ePaperLook", true)
        set(value) = store.edit(commit = true) { putBoolean("ePaperLook", value) }
}
