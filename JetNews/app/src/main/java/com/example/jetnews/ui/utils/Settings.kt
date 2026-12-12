package com.example.jetnews.ui

import android.content.Context
import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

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

data class ImportedSettingsBackup(val settings: AppSettings, val fx: FxSettings?)

private fun encodeChannelsJsonArray(list: List<FollowedChannel>): JSONArray = JSONArray().also { arr ->
    list.forEach {
        arr.put(JSONObject().put("url", it.url).put("name", it.name).put("thumb", it.thumbnail ?: ""))
    }
}

private fun decodeChannelsJsonArray(arr: JSONArray?): List<FollowedChannel> = runCatching {
    if (arr == null) return emptyList()
    (0 until arr.length()).mapNotNull {
        val o = arr.optJSONObject(it) ?: return@mapNotNull null
        val url = o.optString("url")
        if (url.isBlank()) return@mapNotNull null
        FollowedChannel(url, o.optString("name"), o.optString("thumb").ifBlank { null })
    }
}.getOrDefault(emptyList())

private fun encodeChannels(list: List<FollowedChannel>): String = encodeChannelsJsonArray(list).toString()

private fun decodeChannels(raw: String?): List<FollowedChannel> = runCatching {
    decodeChannelsJsonArray(JSONArray(raw ?: "[]"))
}.getOrDefault(emptyList())

fun exportSettingsJson(settings: AppSettings, fx: FxSettings): String {
    val root = JSONObject()
    root.put("version", 1)
    root.put(
        "settings",
        JSONObject()
            .put("theme", settings.theme.name)
            .put("dynamicColor", settings.dynamicColor)
            .put("minDurationSec", settings.minDurationSec)
            .put("hiddenFolders", JSONArray(settings.hiddenFolders.toList()))
            .put("defaultSort", settings.defaultSort.name)
            .put("resumeOnLaunch", settings.resumeOnLaunch)
            .put("lowPower", settings.lowPower)
            .put("reduceAnimations", settings.reduceAnimations)
            .put("offlineSongs", settings.offlineSongs)
            .put("audioQuality", settings.audioQuality.name)
            .put("preferredAudioLanguage", settings.preferredAudioLanguage)
            .put("musicLanguages", JSONArray(settings.musicLanguages.toList()))
            .put("followedChannels", encodeChannelsJsonArray(settings.followedChannels))
    )
    root.put(
        "audioFx",
        JSONObject()
            .put("enabled", fx.enabled)
            .put("bands", JSONArray(fx.bands))
            .put("bass", fx.bass)
            .put("virtualizer", fx.virtualizer)
            .put("loudnessGainMb", fx.loudnessGainMb)
            .put("preset", fx.preset)
    )
    return root.toString(2)
}

fun importSettingsJson(raw: String): ImportedSettingsBackup? = runCatching {
    val root = JSONObject(raw)
    val sObj = root.optJSONObject("settings") ?: root
    val d = AppSettings()

    fun JSONArray?.toStringSet(): Set<String> {
        if (this == null) return emptySet()
        return (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }.toSet()
    }

    val importedSettings = AppSettings(
        theme = runCatching { ThemeMode.valueOf(sObj.optString("theme", d.theme.name)) }.getOrDefault(d.theme),
        dynamicColor = sObj.optBoolean("dynamicColor", d.dynamicColor),
        minDurationSec = sObj.optInt("minDurationSec", d.minDurationSec).coerceIn(0, 120),
        hiddenFolders = sObj.optJSONArray("hiddenFolders").toStringSet(),
        defaultSort = runCatching { SortOrder.valueOf(sObj.optString("defaultSort", d.defaultSort.name)) }
            .getOrDefault(d.defaultSort),
        resumeOnLaunch = sObj.optBoolean("resumeOnLaunch", d.resumeOnLaunch),
        lowPower = sObj.optBoolean("lowPower", d.lowPower),
        reduceAnimations = sObj.optBoolean("reduceAnimations", d.reduceAnimations),
        offlineSongs = sObj.optBoolean("offlineSongs", d.offlineSongs),
        audioQuality = runCatching { AudioQuality.valueOf(sObj.optString("audioQuality", d.audioQuality.name)) }
            .getOrDefault(d.audioQuality),
        preferredAudioLanguage = sObj.optString("preferredAudioLanguage", d.preferredAudioLanguage)
            .ifBlank { d.preferredAudioLanguage },
        musicLanguages = sObj.optJSONArray("musicLanguages").toStringSet(),
        followedChannels = decodeChannelsJsonArray(sObj.optJSONArray("followedChannels"))
    )

    val fxObj = root.optJSONObject("audioFx")
    val importedFx = fxObj?.let { f ->
        val bandsArr = f.optJSONArray("bands")
        val bands = if (bandsArr != null) (0 until bandsArr.length()).map { bandsArr.optInt(it, 0) } else emptyList()
        FxSettings(
            enabled = f.optBoolean("enabled", false),
            bands = bands,
            bass = f.optInt("bass", 0).coerceIn(0, 1000),
            virtualizer = f.optInt("virtualizer", 0).coerceIn(0, 1000),
            loudnessGainMb = f.optInt("loudnessGainMb", 0).coerceIn(0, 1500),
            preset = f.optString("preset", "Flat").ifBlank { "Flat" }
        )
    }
    ImportedSettingsBackup(importedSettings, importedFx)
}.getOrNull()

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
