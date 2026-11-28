package com.example.echo.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("echo_settings")

data class Settings(
    val animIntensity: Float = 1f,
    val idleAnim: Boolean = true,
    val musicReactions: Boolean = true,
    val theme: Int = 0,
    /** Absolute path of a user supplied GLB, or empty to use the bundled character. */
    val customModel: String = "",
    val bgMusic: Boolean = true,
)

class Prefs(private val ctx: Context) {
    private val kIntensity = floatPreferencesKey("intensity")
    private val kIdle = booleanPreferencesKey("idle")
    private val kMusic = booleanPreferencesKey("music")
    private val kTheme = intPreferencesKey("theme")
    private val kModel = stringPreferencesKey("model")
    private val kBg = booleanPreferencesKey("bg")

    val settings: Flow<Settings> = ctx.store.data.map {
        Settings(it[kIntensity] ?: 1f, it[kIdle] ?: true, it[kMusic] ?: true, it[kTheme] ?: 0, it[kModel] ?: "", it[kBg] ?: true)
    }

    suspend fun save(n: Settings) {
        ctx.store.edit {
            it[kIntensity] = n.animIntensity; it[kIdle] = n.idleAnim; it[kMusic] = n.musicReactions
            it[kTheme] = n.theme; it[kModel] = n.customModel; it[kBg] = n.bgMusic
        }
    }
}
