package com.example.flashlight

import android.content.SharedPreferences

/** All preference decoding and legacy migration live outside the Activity. */
class AppRepository(private val preferences: SharedPreferences) {
    fun modelId(): String? = preferences.all["flashlight_model_id"] as? String

    fun saveModelId(id: String) {
        require(id.isNotBlank())
        preferences.edit().putString("flashlight_model_id", id).apply()
    }

    fun active() = preferences.getInt("p4.active",0).coerceIn(0,3)
    fun saveActive(index: Int) {
        require(index in 0..3)
        preferences.edit().putInt("p4.active",index).apply()
    }

    fun profile(index: Int): ProfileConfig {
        val raw = preferences.getString("p4.$index", null) ?: return ProfileConfig.default(index)
        return try {
            ProfileConfig.parse(index, raw.split(',').map(String::toInt).toIntArray())
        } catch (_: IllegalArgumentException) { ProfileConfig.default(index) }
    }
    fun saveProfile(profile: ProfileConfig) = saveProfiles(listOf(profile))
    fun saveProfiles(profiles: List<ProfileConfig>, active: Int? = null) {
        val editor = preferences.edit()
        if (active != null) editor.putInt("p4.active",active)
        for (p in profiles) editor.putString("p4.${p.index}",p.bytes(0).joinToString(","))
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
