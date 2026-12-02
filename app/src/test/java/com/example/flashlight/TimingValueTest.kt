package com.example.flashlight

import org.junit.Assert.*
import org.junit.Test

class TimingValueTest {
    @Test fun commaDotAndWholeMilliseconds() {
        assertEquals(10_200_000L, TimingValue.parse("10,2"))
        assertEquals(9_400_000L, TimingValue.parse(" 9.4 "))
        assertEquals(10_000_000L, TimingValue.parse("10"))
        assertEquals(100_000L, TimingValue.parse("0.1"))
        assertEquals(2_147_483_647_000_000L, TimingValue.parse("2147483647"))
    }

    @Test fun invalidOrOverpreciseInputIsRejected() {
        for (text in listOf("", "0", "-1", "NaN", "Infinity", "9.44", "9,44", "1e2",
            "1,2.3", "2147483647.1")) {
            try {
                TimingValue.parse(text)
                fail("Should reject: $text")
            } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun valuesRoundTripWithoutFloatingPointRounding() {
        for (tenths in 1..1000) {
            val nanos = tenths * 100_000L
            assertEquals(nanos, TimingValue.parse(TimingValue.format(nanos)))
        }
        assertEquals("26", TimingValue.format(26_000_000L))
        assertEquals("9.4", TimingValue.format(9_400_000L))
    }
}
