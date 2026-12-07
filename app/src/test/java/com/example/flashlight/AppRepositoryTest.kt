package com.example.flashlight

import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppRepositoryTest {
    private val prefs get() = RuntimeEnvironment.getApplication().getSharedPreferences("test", Context.MODE_PRIVATE)

    @Test fun wrongPreferenceTypesDoNotCrash() {
        prefs.edit().putInt("UI0", 12).putString("duration_ns", "broken")
            .putString("T_ns", "wrong type").putBoolean("DT", true).apply()
        val repo = AppRepository(prefs)
        assertEquals(ProfileConfig.default(0), repo.profile(0))
        assertEquals(30_000_000L, repo.settings().offNanos)
        assertEquals(30_000_000L, repo.settings().onNanos)
    }

    @Test fun malformedProfilesRecoverToDefaults() {
        for (bad in listOf("", "1,2,3", "a,".repeat(16), "9,".repeat(16), "0,".repeat(14) + "999,120,")) {
            prefs.edit().putString("UI0", bad).apply()
            assertEquals(ProfileConfig.default(0), AppRepository(prefs).profile(0))
        }
    }

    @Test fun legacyZeroBrightnessLevelsAreRestoredAsLevelOne() {
        val old = ProfileConfig.default(0).toLegacyValues().apply { this[1] = 3; this[14] = 0; this[15] = 0 }
        prefs.edit().putString("UI0", old.joinToString(",")).apply()
        val expected = old.copyOf().apply { this[14] = 1; this[15] = 1 }
        assertArrayEquals(expected, AppRepository(prefs).profile(0).toLegacyValues())
        assertArrayEquals(expected, ProfileConfig.restore(0, old).toLegacyValues())
    }

    @Test fun corruptedLongTimingsCannotOverflowOnStartup() {
        prefs.edit().putLong("duration_ns", Long.MAX_VALUE).putLong("correction_ns", Long.MIN_VALUE)
            .putLong("preparation_ns", -1).putLong("T_ns", Long.MAX_VALUE).apply()
        val settings = AppRepository(prefs).settings()
        assertEquals(30_000_000L, settings.offNanos)
        assertEquals(30_000_000L, settings.onNanos)
    }

    @Test fun validProfilesAndTimingsRoundTripWithoutChangingBytePositions() {
        val repo = AppRepository(prefs)
        val profile = ProfileConfig.default(2).copy(additionalLevel = 37, startupLevel = 84)
        repo.saveProfile(profile)
        assertEquals(profile, repo.profile(2))
        assertEquals("2,2,0,3,5,4,6,10,14,11,0,1,0,1,37,84,", prefs.getString("UI2", null))
        val settings = TransmissionSettings.parse("9.5", "1", "2.5")
        repo.saveSettings(settings)
        assertEquals(settings, repo.settings())
        assertEquals(10_000_000L, prefs.getLong("T_ns", 0))
    }

    @Test fun freshInstallDefaultsToThirtyMillisecondsButSavedValuesRemain() {
        val repo = AppRepository(prefs)
        assertEquals(TransmissionSettings(30_000_000L, 0, 4_000_000_000L), repo.settings())
        prefs.edit().putLong("T_ns", 10_000_000L).putLong("DT_ns", 9_000_000L).apply()
        assertEquals(10_000_000L, repo.settings().offNanos)
        assertEquals(9_000_000L, repo.settings().onNanos)
    }

    @Test fun truniteSettingsRoundTripPerProfileWithLegacyLevelsIntact() {
        val repo = AppRepository(prefs)
        val alternate = ProfileConfig.default(2).copy(startupLevel = 90, additionalLevel = 104,
            buttonActions = listOf(2, 0, 15, 0, 4, 6, 10, 14, 11),
            truniteEnabled = true, truniteStartup = TruniteStartup.HI, truniteMed = 82, truniteHi = 111,
            truniteTurbo5a = true, truniteMoonlight3ma = true)
        repo.saveProfile(alternate)
        assertEquals(alternate, repo.profile(2))
        assertEquals(ProfileConfig.default(1), repo.profile(1))
        val disabled = alternate.copy(truniteEnabled = false)
        repo.saveProfile(disabled)
        assertEquals(disabled, repo.profile(2))
        val oldFormat = alternate.toStoredValues().copyOf(20)
        assertEquals(alternate.copy(truniteTurbo5a = false, truniteMoonlight3ma = false),
            ProfileConfig.restore(2, oldFormat))
    }

    @Test fun savedToggleActionsBecomeUnassignedWithoutResettingTheProfile() {
        val expected = ProfileConfig.default(2).copy(
            buttonActions = listOf(2, 0, 15, 0, 4, 6, 10, 14, 11),
            truniteEnabled = true, truniteStartup = TruniteStartup.HI, truniteMed = 82, truniteHi = 111,
            truniteTurbo5a = true, truniteMoonlight3ma = true,
        )
        val previous = expected.toStoredValues().apply { this[2] = 16; this[4] = 17 }
        prefs.edit().putString("UI2", previous.joinToString(",")).apply()

        assertEquals(expected, AppRepository(prefs).profile(2))
        assertEquals(expected, ProfileConfig.restore(2, previous))
    }
}
