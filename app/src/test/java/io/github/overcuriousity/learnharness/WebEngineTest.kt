package io.github.overcuriousity.learnharness

import org.junit.Assert.assertEquals
import org.junit.Test

class WebEngineTest {
    @Test
    fun needsChrome111() {
        assertEquals(false, isEngineNewEnough("110.0.5481.153"))
        assertEquals(true, isEngineNewEnough("111.0.5563.15"))
        assertEquals(true, isEngineNewEnough("143.0.7499.34"))
        assertEquals(false, isEngineNewEnough("74.0.3729.185"))
        for (unknown in listOf(null, "", "x")) assertEquals(unknown, false, isEngineNewEnough(unknown))
    }
}
