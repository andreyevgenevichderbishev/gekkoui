package com.example.flashlight

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Random

class LegacyProtocolTest {
    private val reference = LegacyJavaReference()

    @Test fun binaryEncodingMatchesJavaIncluding256() {
        for (value in 0..256) {
            assertEquals("value=$value", reference.getinBin(value), LegacyProtocol.getinBin(value))
        }
        assertEquals("000000001", LegacyProtocol.getinBin(256))
    }

    @Test fun profilesAndRandomConfigurationsMatchOriginalJava() {
        val defaults = arrayOf(
            "0,2,0,0,0,4,0,0,0,0,0,0,1,1,100,120",
            "1,1,0,0,0,4,0,0,13,0,0,1,0,1,100,120",
            "2,2,0,3,5,4,6,10,14,11,0,1,0,1,100,120",
            "3,2,0,3,0,4,8,10,12,0,0,0,1,0,100,120")
        for (profile in defaults) compare(profile.split(',').map { it.toInt() }.toIntArray())
        val random = Random(20261024L)
        repeat(10000) {
            val config = IntArray(16)
            config[0] = it % 4
            for (i in 1..9) config[i] = random.nextInt(15)
            for (i in 10..13) config[i] = random.nextInt(2)
            config[14] = 1 + random.nextInt(120)
            config[15] = 1 + random.nextInt(120)
            compare(config)
        }
    }

    @Test fun checksum256RemainsUnchanged() {
        // 4 + 16 + 116 + 120 = 256: preserve the original ninth checksum bit.
        val config = IntArray(16)
        config[14] = 116
        config[15] = 120
        compare(config)
        assertEquals("000000001", LegacyProtocol.getConfigBin(ProfileConfig.restore(config[0], config)).takeLast(9))
    }

    private fun compare(config: IntArray) {
        assertEquals(config.contentToString(), reference.getConfigBin(config), LegacyProtocol.getConfigBin(ProfileConfig.restore(config[0], config)))
    }
}
