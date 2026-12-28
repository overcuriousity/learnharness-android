package io.github.overcuriousity.learnharness

import java.security.MessageDigest

/** SHA-256 of the whole certificate, written the way openssl and browsers show it. */
fun fingerprint(certificateDer: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(certificateDer).joinToString(":") { "%02X".format(it) }

sealed interface CertificateDecision {
    data object Accept : CertificateDecision
    data object Refuse : CertificateDecision
    data object AskFirst : CertificateDecision
    data class AskChanged(val old: String) : CertificateDecision
}

/**
 * What to do with a certificate Android does not trust by itself. Only the
 * configured [server] can ever be confirmed, and only with exactly the
 * certificate the user has seen ([pinned]).
 */
fun decideCertificate(
    server: ServerAddress,
    host: String,
    port: Int,
    seen: String,
    pinned: String?,
): CertificateDecision = when {
    !isServer(server, host, port) -> CertificateDecision.Refuse
    pinned == null -> CertificateDecision.AskFirst
    pinned == seen -> CertificateDecision.Accept
    else -> CertificateDecision.AskChanged(pinned)
}
