package com.gigaflow.voice.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// Without a handler, a damaged file would crash the app on every start.
private val Context.settingsDataStore by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

data class Settings(
    /** The user accepted the in-app disclosure about the accessibility service. */
    val accessibilityConsent: Boolean = false,
    /** Add a space before the inserted text when the field is not empty. */
    val autoSpace: Boolean = true,
    /** Capitalize the first letter at the start of text / after .!?. */
    val autoCapitalize: Boolean = true,
    /** Show the bubble at all times, not only when the keyboard is open. */
    val bubbleAlwaysVisible: Boolean = false,
    /** Bubble docked to the right edge (false — to the left). */
    val bubbleOnRight: Boolean = true,
    /** Vertical bubble position as a fraction of the screen height. */
    val bubbleYFraction: Float = 0.45f,
)

class SettingsStore(private val context: Context) {

    val settings: Flow<Settings> = context.settingsDataStore.data.map { p ->
        Settings(
            accessibilityConsent = p[ACCESSIBILITY_CONSENT] ?: false,
            autoSpace = p[AUTO_SPACE] ?: true,
            autoCapitalize = p[AUTO_CAPITALIZE] ?: true,
            bubbleAlwaysVisible = p[BUBBLE_ALWAYS] ?: false,
            bubbleOnRight = p[BUBBLE_RIGHT] ?: true,
            bubbleYFraction = p[BUBBLE_Y] ?: 0.45f,
        )
    }

    suspend fun acceptAccessibilityDisclosure() =
        context.settingsDataStore.edit { it[ACCESSIBILITY_CONSENT] = true }

    suspend fun setAutoSpace(value: Boolean) =
        context.settingsDataStore.edit { it[AUTO_SPACE] = value }

    suspend fun setAutoCapitalize(value: Boolean) =
        context.settingsDataStore.edit { it[AUTO_CAPITALIZE] = value }

    suspend fun setBubbleAlwaysVisible(value: Boolean) =
        context.settingsDataStore.edit { it[BUBBLE_ALWAYS] = value }

    suspend fun setBubblePosition(onRight: Boolean, yFraction: Float) =
        context.settingsDataStore.edit {
            it[BUBBLE_RIGHT] = onRight
            it[BUBBLE_Y] = yFraction.coerceIn(0.05f, 0.92f)
        }

    private companion object {
        val ACCESSIBILITY_CONSENT = booleanPreferencesKey("accessibility_consent")
        val AUTO_SPACE = booleanPreferencesKey("auto_space")
        val AUTO_CAPITALIZE = booleanPreferencesKey("auto_capitalize")
        val BUBBLE_ALWAYS = booleanPreferencesKey("bubble_always_visible")
        val BUBBLE_RIGHT = booleanPreferencesKey("bubble_on_right")
        val BUBBLE_Y = floatPreferencesKey("bubble_y_fraction")
    }
}
