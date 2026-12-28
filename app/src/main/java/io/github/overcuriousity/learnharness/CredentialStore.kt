package io.github.overcuriousity.learnharness

import android.content.Context

data class Login(val user: String, val password: String)

@Suppress("UNUSED_PARAMETER")
class CredentialStore(context: Context) {
    fun load(): Login? = null

    fun save(login: Login) = Unit

    fun delete() = Unit
}
