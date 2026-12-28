package io.github.overcuriousity.learnharness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageScriptTest {
    @Test
    fun callsTheScriptWithWidthAndStyle() = assertEquals(
        """(page)({"width":930,"css":"a { b: c }"});""",
        buildPageScript("page", "a { b: c }", layoutWidth = 930, look = true),
    )

    @Test
    fun leavesTheStyleOutWithoutTheLook() = assertEquals(
        """(page)({"width":1240,"css":null});""",
        buildPageScript("page", "a { b: c }", layoutWidth = 1240, look = false),
    )

    @Test
    fun anyStyleSurvives() {
        val script = buildPageScript("page", "a::before { content: \"\\201C\" }\n\t</script>\u2028\r\u0001", 930, true)
        assertTrue(script, """"css":"a::before { content: \"\\201C\" }\n\t\u003c/script>\u2028\r\u0001"""" in script)
        assertFalse("</script" in script)
        assertEquals(1, script.lines().size)
    }
}
