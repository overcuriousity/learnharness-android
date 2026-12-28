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
