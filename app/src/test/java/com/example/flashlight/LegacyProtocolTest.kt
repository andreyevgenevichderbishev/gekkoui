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
            for (i in 1..9) config[i] = random.nextInt(16)
            for (i in 10..13) config[i] = random.nextInt(2)
            config[14] = 1 + random.nextInt(120)
            config[15] = 1 + random.nextInt(120)
            compare(config)
        }
    }

    @Test fun truniteWritesTurboMoonlightAndVoltmeterToEachProfile() {
        for ((index, address) in listOf(0, 0x30, 0x20, 0x10).withIndex()) {
            for (startup in TruniteStartup.entries) {
                val profile = ProfileConfig.default(index).copy(
                    buttonActions = listOf(3, 1, 2, 9, 15, 0, 5, 0, 15),
                    beaconEnabled = true,
                    backlightEnabled = false,
                    discreteAdjustment = true,
                    memoryEnabled = false,
                    truniteEnabled = true,
                    truniteStartup = startup,
                    truniteMed = 87,
                    truniteHi = 112,
                )
                for (slot in 0..3) {
                    val configured = profile.copy(truniteTurbo5a = slot and 1 != 0, truniteMoonlight3ma = slot and 2 == 0)
                    val frames = LegacyProtocol.getConfigBin(configured).filterNot(Char::isWhitespace).chunked(11)
                    val data = frames.dropLast(1).map { it.substring(1, 9).reversed().toInt(2) }
                    val check = frames.last().drop(1).reversed().toInt(2)
                    val flags = 0x31 or (startup.flagValue shl 6)
                    assertEquals(listOf(0, 4, address, 0, slot, 0, 0, 0, 15, 0, 5, 0, 15, flags, 112, 87), data)
                    assertEquals(0, (data.sum() + check) and 0xFF)
                }
                assertEquals(
                    LegacyProtocol.getConfigBin(profile.copy(truniteEnabled = false)),
                    LegacyProtocol.getConfigBin(profile.copy(
                        truniteEnabled = false, truniteStartup = TruniteStartup.LOW,
                        truniteTurbo5a = true, truniteMoonlight3ma = true,
                    )),
                )
            }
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
