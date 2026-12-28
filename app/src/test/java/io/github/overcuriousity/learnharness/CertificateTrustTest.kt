package io.github.overcuriousity.learnharness

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Base64

class CertificateTrustTest {
    private val server = ServerAddress("learn.example.org", 443)

    private fun decide(host: String = "learn.example.org", port: Int = 443, pinned: String?) =
        decideCertificate(server, host, port, seen = "AA:BB", pinned = pinned)

    @Test
    fun asksForTheServersFirstCertificate() = assertEquals(CertificateDecision.AskFirst, decide(pinned = null))

    @Test
    fun acceptsTheConfirmedCertificate() = assertEquals(CertificateDecision.Accept, decide(pinned = "AA:BB"))

    @Test
    fun hostNamesIgnoreCase() = assertEquals(CertificateDecision.Accept, decide(host = "Learn.Example.org", pinned = "AA:BB"))

    @Test
    fun asksAgainForAnotherCertificate() = assertEquals(CertificateDecision.AskChanged("CC:DD"), decide(pinned = "CC:DD"))

    @Test
    fun refusesEveryOtherServer() {
        for (pinned in listOf(null, "AA:BB", "CC:DD")) {
            assertEquals(CertificateDecision.Refuse, decide(host = "other.example.org", pinned = pinned))
            assertEquals(CertificateDecision.Refuse, decide(port = 8443, pinned = pinned))
        }
    }

    /** Expected value: openssl x509 -noout -fingerprint -sha256 */
    @Test
    fun fingerprintMatchesOpenssl() = assertEquals(
        "A1:B8:CD:59:B9:11:44:2A:73:D5:93:E7:A1:55:C7:30:44:9F:F2:86:22:C2:21:C0:A3:97:06:C8:4C:5C:BF:AB",
        fingerprint(Base64.getDecoder().decode(CERTIFICATE)),
    )

    private companion object {
        const val CERTIFICATE =
            "MIIDGTCCAgGgAwIBAgIUBUOyPOM5IFnnul/i6OUlkYvgnkUwDQYJKoZIhvcNAQELBQAwHDEaMBgGA1UEAwwRbGVhcm4uZXhhbXBs" +
            "ZS5vcmcwHhcNMjYxMjI4MTU0OTMyWhcNMzYxMjI1MTU0OTMyWjAcMRowGAYDVQQDDBFsZWFybi5leGFtcGxlLm9yZzCCASIwDQYJ" +
            "KoZIhvcNAQEBBQADggEPADCCAQoCggEBAKC+jciEEvY+CvVmkhVx/OFkaUix6vzFyBlP7KD5rQyXMhhJzDSy7soPcbqhxdP3kkk9" +
            "NpnFw89xjC3OEVfyatGtXg5TbRVEN6Vvsz2OKV88mtM970Y2EbBGlqn7lP4Vbg31TN3CUVebV78p3TKVerMy0GHbD8agGLaAXdmo" +
            "Ws8RBDwzwLB1Rxj9oNgzhuDKwflHjUgO9L1X7Q0/W/iqmpOY+C82XjBUHr5HSvuYcj5WnMgURM1L2aOYEZt5LZ3gb4DkHfPj5PrU" +
            "AA1dMUdWPqRe6JitVpMELtIWD00rW7POh6Xdm+zN6EZUU4gbxfgh7vp7oUFbCYqF/eUCx0t/SMMCAwEAAaNTMFEwHQYDVR0OBBYE" +
            "FDYX0ILhywu9V5BHYPogUCMze7URMB8GA1UdIwQYMBaAFDYX0ILhywu9V5BHYPogUCMze7URMA8GA1UdEwEB/wQFMAMBAf8wDQYJ" +
            "KoZIhvcNAQELBQADggEBAAWxU81doUmB/yAglfG9iC1ly2Ehbg8NgMS6CN/SlF87zzlIDKOIbULIO11Zzh1aABImMVVOMgxfbYgU" +
            "do03hINcd7wcjeudH3Ji1MPQRgd3wUXhNaEgKrV+4cgTVi4LrLt5Jg0YDudXY0K22DB/YdHl0QZFmdzETcqf/yfeH/MFGpEuvFzU" +
            "kbR4TbeHD5yc8NkOUfX2mRTkzNup1mTjENFx97rmkwd6ffN8fPGPch9gfvmDPaEVlTO01ImkPyrPAD9bvmghj1tjVU5vOP3IZXuQ" +
            "a0sYHMEVC9YW7Yq8Xkdiy909M/yETRBQ4ttn5lQIN4d9pHnorYFltHo99me2c9E="
    }
}
