package com.example.flashlight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EepromProfileImportTest {
    private val defaults = (0..3).map(ProfileConfig::default)

    @Test fun exportedProfilesRoundTripIncludingTruniteFlagBits() {
        val profiles = defaults.toMutableList()
        profiles[1] = profiles[1].copy(
            truniteEnabled = true, truniteStartup = TruniteStartup.MED,
            truniteMed = 77, truniteHi = 110, truniteTurbo5a = true,
            truniteMoonlight3ma = false,
        )
        val data = EepromProfileExport.encode(profiles)
        val imported = EepromProfileImport.read(data.reader(), defaults)
        assertEquals(data, EepromProfileExport.encode(imported))
        assertEquals(TruniteStartup.MED, imported[1].truniteStartup)
    }

    @Test fun completeStockRecordImportsOnlyItsProfile() {
        val stock = ":100010000200030004080A0C0014655200000000EE\n:00000001FF\n"
        val imported = EepromProfileImport.read(stock.reader(), defaults).single()
        assertEquals(3, imported.index)
        assertEquals(82, imported.startupLevel)
        assertEquals(101, imported.additionalLevel)
        assertEquals(listOf(2, 0, 3, 0, 4, 8, 10, 12, 0), imported.buttonActions)
    }

    @Test fun rejectsBadChecksumPartialProfileAndMissingEnd() {
        val data = EepromProfileExport.encode(defaults)
        val records = data.lines()
        for (invalid in listOf(
            data.replace(":0C000000", ":0C000001"),
            ":0100000002FD\n:00000001FF\n",
            records.take(4).joinToString("\n"),
        )) {
            assertThrows(IllegalArgumentException::class.java) {
                EepromProfileImport.read(invalid.reader(), defaults)
            }
        }
    }
}
