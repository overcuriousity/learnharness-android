package io.github.overcuriousity.learnharness

/** The one server this app talks to, always over HTTPS. [host] is lower case; IPv6 keeps its brackets. */
data class ServerAddress(val host: String, val port: Int) {
    val origin: String get() = if (port == 443) "https://$host" else "https://$host:$port"

    /** The way it is typed and shown to people. */
    val shown: String get() = origin.removePrefix("https://")
}

sealed interface AddressResult {
    data class Ok(val address: ServerAddress) : AddressResult
    data class Invalid(val message: String) : AddressResult
}

private val INVALID = AddressResult.Invalid("This is not a valid address.")
private val HOST_LABEL = Regex("[a-z0-9]([a-z0-9-]*[a-z0-9])?")
private val IPV6 = Regex("""\[[0-9a-f:.]*:[0-9a-f:.]*]""")
private val AUTHORITY = Regex("""(\[[^\[\]]*]|[^\[\]:]*)(?::(\d{1,5}))?""")

/** Reads what a person types: spaces around it, capitals, "https://" and one closing slash are all fine. */
fun parseServerAddress(input: String): AddressResult {
    val text = input.trim().lowercase()
    val scheme = text.substringBefore("://", missingDelimiterValue = "https")
    if (scheme != "https") return AddressResult.Invalid("Only https:// addresses work.")
    val rest = text.substringAfter("://").removeSuffix("/")
    if (rest.any { it == '/' || it == '?' || it == '#' }) {
        return AddressResult.Invalid("Enter only the address, without a path.")
    }
    val (host, portText) = AUTHORITY.matchEntire(rest)?.destructured ?: return INVALID
    val port = if (portText.isEmpty()) 443 else portText.toInt()
    val validHost = if (host.startsWith("[")) IPV6.matches(host) else host.split('.').all(HOST_LABEL::matches)
    if (!validHost || port !in 1..65535) return INVALID
    return AddressResult.Ok(ServerAddress(host, port))
}
