package com.example.flashlight

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IndigoCalibrationTest {
    @Test fun measuredVoltageBecomesALittleEndianPendingRecord() {
        val word = requireNotNull(IndigoCalibration.voltageRequest("4,083"))
        assertEquals(0x8ff3, word)
        assertEquals(word, IndigoCalibration.voltageRequest("4.083"))
        assertEquals(0x8a00, IndigoCalibration.voltageRequest("2.560"))
        assertEquals(0x90ff, IndigoCalibration.voltageRequest("4.351"))
        assertNull(IndigoCalibration.voltageRequest("2.559"))
        assertNull(IndigoCalibration.voltageRequest("4.352"))
        assertNull(IndigoCalibration.voltageRequest("4.0831"))
        assertArrayEquals(intArrayOf(0, 4, 0x0e, 0, 0xf3, 0x8f, 0x6c),
            packetBytes(IndigoCalibration.VOLTAGE_ADDRESS, word))
    }

    private fun packetBytes(address: Int, word: Int): IntArray =
        LegacyProtocol.writeEepromWord(address, word).split(" ").map { frame ->
            assertEquals(11, frame.length)
            assertEquals("0", frame.take(1))
            assertEquals("11", frame.takeLast(2))
            frame.substring(1, 9).reversed().toInt(2)
        }.toIntArray()
}
