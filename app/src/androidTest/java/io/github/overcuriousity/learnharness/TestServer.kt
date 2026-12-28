package io.github.overcuriousity.learnharness

import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/** An HTTPS server on this device whose certificate nobody trusts yet. */
class TestServer(port: Int = 0, answer: (RecordedRequest) -> MockResponse? = { null }) : AutoCloseable {
    private val certificate = HeldCertificate.Builder()
        .commonName("Test server ${counter++}")
        .addSubjectAlternativeName("localhost")
        .duration(365, TimeUnit.DAYS)
        .build()
    private val server = MockWebServer()

    /** Everything asked for except the icon a web engine requests by itself. */
    val requests = CopyOnWriteArrayList<RecordedRequest>()

    init {
        server.useHttps(HandshakeCertificates.Builder().heldCertificate(certificate).build().sslSocketFactory())
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.target == "/favicon.ico") return MockResponse.Builder().code(404).build()
                requests.add(request)
                return answer(request) ?: page("Page ${request.target}")
            }
        }
        server.start(InetAddress.getByName("localhost"), port)
    }

    val port get() = server.port
    val address get() = ServerAddress("localhost", port)
    val fingerprint get() = fingerprint(certificate.certificate.encoded)
    val name: String get() = certificate.certificate.subjectX500Principal.name.removePrefix("CN=")

    fun count(target: String) = requests.count { it.target == target }

    override fun close() = server.close()

    companion object {
        private var counter = 1

        fun page(text: String, body: String = ""): MockResponse = html(
            """<!doctype html><html><head><meta name="viewport" content="width=device-width, initial-scale=1"></head>
            <body><h1 id="text">$text</h1>$body</body></html>""",
        )

        fun html(html: String): MockResponse =
            MockResponse.Builder().addHeader("Content-Type", "text/html; charset=utf-8").body(html).build()
    }
}
