package com.example.flashlight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EepromProfileImportTest {
    @Test fun sparseProfileExportRoundTrips() {
        val profiles = (0..3).map {
            ProfileConfig.default(it).copy(startupLevel = 80 + it, additionalLevel = 101 + it)
        }
        assertEquals(profiles, EepromProfileImport.read(EepromProfileExport.encode(profiles).reader()))
    }

    @Test fun fullStockRecordImportsOnlyItsProfile() {
        val stock = ":100010000200030004080A0C0014655200000000EE\n:00000001FF\n"
        val profile = EepromProfileImport.read(stock.reader()).single()
        assertEquals(3, profile.index)
        assertEquals(82, profile.startupLevel)
        assertEquals(101, profile.additionalLevel)
    }

    @Test fun truniteAndVoltmeterProfilesRequirePatched() {
        val trunite = ":0C0000000200000004000000003C6478D6\n:00000001FF\n"
        val voltmeter = ":0C0000000F00000004000000001C6478E9\n:00000001FF\n"
        for (file in listOf(trunite, voltmeter)) {
            val error = assertThrows(UnsupportedEepromProfile::class.java) {
                EepromProfileImport.read(file.reader())
            }
            assertEquals(0, error.profileIndex)
        }
    }

    @Test fun malformedSparseRecordIsRejected() {
        val partial = ":0100000002FD\n:00000001FF\n"
        val corrupt = ":100010000200030004080A0C0014655200000000EF\n:00000001FF\n"
        for (file in listOf(partial, corrupt)) {
            assertThrows(IllegalArgumentException::class.java) { EepromProfileImport.read(file.reader()) }
        }
    }
}
