package com.example.flashlight

import android.content.SharedPreferences

/** All preference decoding and legacy migration live outside the Activity. */
class AppRepository(private val preferences: SharedPreferences) {
    fun modelId(): String? = preferences.all["flashlight_model_id"] as? String

    fun saveModelId(id: String) {
        require(id.isNotBlank())
        preferences.edit().putString("flashlight_model_id", id).apply()
    }

    fun profile(index: Int): ProfileConfig = ProfileConfig.decode(index, preferences.all["UI$index"])

    fun saveProfile(profile: ProfileConfig) = saveProfiles(listOf(profile))

    fun saveProfiles(profiles: List<ProfileConfig>) {
        val editor = preferences.edit()
        for (profile in profiles) {
            val encoded = profile.toLegacyValues().joinToString(",", postfix = ",")
            editor.putString("UI${profile.index}", encoded)
        }
        editor.apply()
    }

    fun settings(): TransmissionSettings {
        val stored = preferences.all
        fun number(key: String): Long? = when (val value = stored[key]) {
            is Long -> value
            is Int -> value.toLong()
            else -> null
        }
        fun legacy(key: String, fallback: Int): Long {
            val nanos = number("${key}_ns")
                ?: number(key)?.takeIf { it in 1..Int.MAX_VALUE.toLong() }?.times(1_000_000L)
            return nanos?.takeIf { it in 1..TransmissionSettings.MAX_NANOS } ?: fallback.toLong() * 1_000_000L
        }
        val legacy = TransmissionSettings.fromLegacy(legacy("T", 30), legacy("DT", 30))
        val duration = number("duration_ns") ?: return legacy
        return try {
            TransmissionSettings(duration, number("correction_ns") ?: 0,
                number("preparation_ns") ?: 4_000_000_000L)
        } catch (_: TransmissionSettings.ValidationError) { legacy }
    }

    fun saveSettings(settings: TransmissionSettings) {
        preferences.edit().putLong("duration_ns", settings.duration).putLong("correction_ns", settings.correction)
            .putLong("preparation_ns", settings.preparation).putLong("T_ns", settings.offNanos)
            .putLong("DT_ns", settings.onNanos).apply()
    }
}
