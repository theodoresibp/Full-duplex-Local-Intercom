package com.localintercom.app.data.audio

import android.content.Context

/**
 * Per-device audio processing preferences. Changes are read when the WebRTC audio
 * engine is created, so users should rejoin the room after changing them.
 */
data class AudioProcessingSettings(
    val noiseSuppressionEnabled: Boolean = true,
    val autoGainControlEnabled: Boolean = true
) {
    companion object {
        private const val PREFERENCES_NAME = "intercom_audio_processing"
        private const val KEY_NOISE_SUPPRESSION = "noise_suppression_enabled"
        private const val KEY_AUTO_GAIN_CONTROL = "auto_gain_control_enabled"

        fun load(context: Context): AudioProcessingSettings {
            val preferences = context.applicationContext.getSharedPreferences(
                PREFERENCES_NAME,
                Context.MODE_PRIVATE
            )
            return AudioProcessingSettings(
                noiseSuppressionEnabled = preferences.getBoolean(KEY_NOISE_SUPPRESSION, true),
                autoGainControlEnabled = preferences.getBoolean(KEY_AUTO_GAIN_CONTROL, true)
            )
        }

        fun save(context: Context, settings: AudioProcessingSettings) {
            context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_NOISE_SUPPRESSION, settings.noiseSuppressionEnabled)
                .putBoolean(KEY_AUTO_GAIN_CONTROL, settings.autoGainControlEnabled)
                .apply()
        }
    }
}
