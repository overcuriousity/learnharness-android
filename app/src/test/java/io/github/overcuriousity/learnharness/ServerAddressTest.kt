package io.github.overcuriousity.learnharness

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerAddressTest {
    private fun origin(input: String) = when (val result = parseServerAddress(input)) {
        is AddressResult.Ok -> result.address.origin
        is AddressResult.Invalid -> error("refused: ${result.message}")
    }

    private fun message(input: String) = when (val result = parseServerAddress(input)) {
        is AddressResult.Ok -> error("accepted as ${result.address.origin}")
        is AddressResult.Invalid -> result.message
    }

    @Test
    fun cleansUpWhatPeopleType() {
        assertEquals("https://learn.example.org", origin("learn.example.org"))
        assertEquals("https://learn.example.org", origin("  HTTPS://Learn.Example.org/ "))
        assertEquals("https://learn.example.org", origin("https://learn.example.org:443"))
        assertEquals("https://192.168.1.5:8443", origin("192.168.1.5:8443"))
        assertEquals("https://[fd00::1]", origin("[fd00::1]"))
        assertEquals("https://[fd00::1]:8443", origin("https://[FD00::1]:8443/"))
        assertEquals("https://learn", origin("learn"))
    }

    /** The web engine names servers in its own spelling, and only an equal one is recognised. */
    @Test
    fun writesIpAddressesTheWayTheEngineDoes() {
        assertEquals("https://[fd00::1]", origin("[fd00:0:0:0:0:0:0:1]"))
        assertEquals("https://[fd00:0:0:1::a]:8443", origin("[fd00:0000:0:1:0:0:0:000a]:8443"))
        assertEquals("https://[1::2:0:0:3:4]", origin("[1:0:0:2:0:0:3:4]"))
        assertEquals("https://[1:0:2:3:4:5:6:7]", origin("[1::2:3:4:5:6:7]"))
        assertEquals("https://[fd00::]", origin("[fd00::]"))
        assertEquals("https://[::1]", origin("[::1]"))
        assertEquals("https://10.0.0.255", origin("10.0.0.255"))
        assertEquals("https://1.learn.example", origin("1.learn.example"))
    }

    @Test
    fun refusesImpossibleIpAddresses() {
        for (input in listOf(
            "192.168.1.256", "192.168.1", "192.168.1.2.3", "192.168.001.005", "1234", "0x7f.1", "learn.5", "learn.0x5",
            "[fe80:1]", "[1:2:3:4:5:6:7:8:9]", "[1::2::3]", "[12345::1]", "[1:2:3:4:5:6:7:8::]", "[:1]", "[::1:]", "[:::]",
        )) assertEquals(input, "This is not a valid address.", message(input))
    }

    @Test
    fun keepsHostAndPortApart() {
        assertEquals(AddressResult.Ok(ServerAddress("learn.example.org", 443)), parseServerAddress("learn.example.org"))
        assertEquals(AddressResult.Ok(ServerAddress("192.168.1.5", 8443)), parseServerAddress("192.168.1.5:8443"))
    }

    @Test
    fun refusesOtherSchemes() {
        assertEquals("Only https:// addresses work.", message("http://a.example"))
        assertEquals("Only https:// addresses work.", message("ftp://a.example"))
    }

    @Test
    fun refusesAPath() {
        for (input in listOf("a.example/chat/1", "https://a.example/?x=1", "a.example/#top", "a.example?x=1"))
            assertEquals(input, "Enter only the address, without a path.", message(input))
    }

    @Test
    fun refusesWhatIsNoAddress() {
        for (input in listOf("", "   ", "a b", "user@a.example", "a.example:0", "a.example:70000", "a.example:x", "https://", ":443", "a..example", "-a.example", "a_b.example", "[fd00::zz]"))
            assertEquals(input, "This is not a valid address.", message(input))
    }
}
