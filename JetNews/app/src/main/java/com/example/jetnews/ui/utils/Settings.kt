package com.example.jetnews.ui

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

enum class ThemeMode(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
    AMOLED("AMOLED black")
}

enum class AudioQuality(val label: String, val saavnSuffix: String, val targetKbps: Int) {
    LOW("Low (96 kbps)", "_96.mp4", 96),
    MEDIUM("Medium (160 kbps)", "_160.mp4", 160),
    HIGH("High (320 kbps)", "_320.mp4", 320)
}

val AUDIO_LANGUAGE_OPTIONS: List<Pair<String, String>> = listOf(
    "en" to "English",
    "original" to "Original",
    "hi" to "Hindi",
    "te" to "Telugu",
    "ta" to "Tamil",
    "kn" to "Kannada",
    "ml" to "Malayalam",
    "es" to "Spanish",
    "ko" to "Korean"
)

fun audioLanguageLabel(code: String): String =
    AUDIO_LANGUAGE_OPTIONS.firstOrNull { it.first.equals(code, ignoreCase = true) }?.second
        ?: java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.ENGLISH)
            .takeIf { it.isNotBlank() } ?: code.uppercase()

data class AppSettings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val minDurationSec: Int = 0,
    val hiddenFolders: Set<String> = emptySet(),
    val defaultSort: SortOrder = SortOrder.TITLE,
    val resumeOnLaunch: Boolean = true,
    val lowPower: Boolean = false,
    val reduceAnimations: Boolean = false,
    val offlineSongs: Boolean = true,
    val audioQuality: AudioQuality = AudioQuality.MEDIUM,
    val preferredAudioLanguage: String = "en",
    val musicLanguages: Set<String> = emptySet(),
    val followedChannels: List<FollowedChannel> = emptyList()
)

val MUSIC_LANGUAGES = listOf(
    "Telugu",
    "Tamil",
    "Hindi",
    "Punjabi",
    "English",
    "Kannada",
    "Malayalam",
    "Bengali",
    "Marathi",
    "Spanish",
    "Korean"
)

data class FollowedChannel(val url: String, val name: String, val thumbnail: String?)

private fun encodeChannels(list: List<FollowedChannel>): String = org.json.JSONArray().also { arr ->
    list.forEach {
        arr.put(org.json.JSONObject().put("url", it.url).put("name", it.name).put("thumb", it.thumbnail ?: ""))
    }
}.toString()

private fun decodeChannels(raw: String?): List<FollowedChannel> = runCatching {
    val arr = org.json.JSONArray(raw ?: "[]")
    (0 until arr.length()).map {
        val o = arr.getJSONObject(it)
        FollowedChannel(o.getString("url"), o.getString("name"), o.optString("thumb").ifBlank { null })
    }
}.getOrDefault(emptyList())

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val d = AppSettings()
        val rawQuality = prefs.getString("audio_quality", null) ?: prefs.getString("saavn_quality", null)
        return AppSettings(
            theme = runCatching { ThemeMode.valueOf(prefs.getString("theme", null).orEmpty()) }.getOrDefault(d.theme),
            dynamicColor = prefs.getBoolean("dynamic_color", d.dynamicColor),
            minDurationSec = prefs.getInt("min_duration", d.minDurationSec),
            hiddenFolders = prefs.getStringSet("hidden_folders", emptySet())?.toSet() ?: emptySet(),
            defaultSort = runCatching { SortOrder.valueOf(prefs.getString("sort", null).orEmpty()) }
                .getOrDefault(d.defaultSort),
            resumeOnLaunch = prefs.getBoolean("resume", d.resumeOnLaunch),
            lowPower = prefs.getBoolean("low_power", d.lowPower),
            reduceAnimations = prefs.getBoolean("reduce_animations", d.reduceAnimations),
            offlineSongs = prefs.getBoolean("offline_songs", d.offlineSongs),
            audioQuality = runCatching { AudioQuality.valueOf(rawQuality.orEmpty()) }
                .getOrDefault(d.audioQuality),
            preferredAudioLanguage = prefs.getString("preferred_audio_lang", d.preferredAudioLanguage)
                ?.ifBlank { d.preferredAudioLanguage } ?: d.preferredAudioLanguage,
            musicLanguages = prefs.getStringSet("music_languages", emptySet())?.toSet() ?: emptySet(),
            followedChannels = decodeChannels(prefs.getString("followed_channels", null))
        )
    }

    fun save(s: AppSettings) {
        prefs.edit()
            .putString("theme", s.theme.name)
            .putBoolean("dynamic_color", s.dynamicColor)
            .putInt("min_duration", s.minDurationSec)
            .putStringSet("hidden_folders", s.hiddenFolders)
            .putString("sort", s.defaultSort.name)
            .putBoolean("resume", s.resumeOnLaunch)
            .putBoolean("low_power", s.lowPower)
            .putBoolean("reduce_animations", s.reduceAnimations)
            .putBoolean("offline_songs", s.offlineSongs)
            .putString("audio_quality", s.audioQuality.name)
            .putString("preferred_audio_lang", s.preferredAudioLanguage)
            .putStringSet("music_languages", s.musicLanguages)
            .putString("followed_channels", encodeChannels(s.followedChannels))
            .apply()
    }
}

fun buildColorScheme(ctx: Context, settings: AppSettings, dark: Boolean): ColorScheme {
    val dynamic = settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val base = when {
        dynamic && dark -> dynamicDarkColorScheme(ctx)
        dynamic -> dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    return if (dark && settings.theme == ThemeMode.AMOLED) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainer = Color.Black,
            surfaceContainerLow = Color(0xFF0A0A0A),
            surfaceContainerHigh = Color(0xFF121212)
        )
    } else {
        base
    }
}
