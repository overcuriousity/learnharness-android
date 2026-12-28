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
private val NUMBER = Regex("[0-9]+|0x[0-9a-f]*")
private val IPV4 = Regex("""(0|[1-9]\d{0,2})(\.(0|[1-9]\d{0,2})){3}""")
private val IPV6_GROUP = Regex("[0-9a-f]{1,4}")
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
    val spelled = (if (host.startsWith("[")) ipv6(host.removeSurrounding("[", "]")) else named(host)) ?: return INVALID
    if (port !in 1..65535) return INVALID
    return AddressResult.Ok(ServerAddress(spelled, port))
}

/** A name or an IPv4 address. Web engines take everything that ends in a number for the latter. */
private fun named(host: String): String? {
    val labels = host.split('.')
    val valid = if (NUMBER.matches(labels.last())) IPV4.matches(host) && labels.all { it.toInt() <= 255 } else labels.all(HOST_LABEL::matches)
    return host.takeIf { valid }
}

/** The address in the one spelling web engines use (RFC 5952), or null if it is none. */
private fun ipv6(text: String): String? {
    val halves = text.split("::")
    val (before, after) = when (halves.size) {
        1 -> halves[0].split(':') to emptyList()
        2 -> halves.map { if (it.isEmpty()) emptyList() else it.split(':') }.let { it[0] to it[1] }
        else -> return null
    }
    val given = before + after
    val left = 8 - given.size
    if (!given.all(IPV6_GROUP::matches) || (if (halves.size == 1) left != 0 else left < 1)) return null
    val groups = (before + List(left) { "0" } + after).map { it.toInt(16) }

    // The longest row of zeros, the first of equal ones, becomes "::".
    fun zerosFrom(start: Int) = groups.drop(start).takeWhile { it == 0 }.size
    val start = groups.indices.maxBy(::zerosFrom)
    val zeros = zerosFrom(start)
    fun hex(part: List<Int>) = part.joinToString(":") { it.toString(16) }
    return if (zeros < 2) "[${hex(groups)}]" else "[${hex(groups.take(start))}::${hex(groups.drop(start + zeros))}]"
}
