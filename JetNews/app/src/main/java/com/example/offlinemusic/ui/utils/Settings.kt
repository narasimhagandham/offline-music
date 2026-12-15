package com.example.offlinemusic.ui

import android.content.Context
import android.net.Uri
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
    val skipSilence: Boolean = false,
    val autoBackup: Boolean = true,
    val seekAndSpeedAllSongs: Boolean = false,
    val audioLangFollowingOnly: Boolean = true,
    val lowPower: Boolean = false,
    val offlineSongs: Boolean = true,
    val audioQuality: AudioQuality = AudioQuality.MEDIUM,
    val preferredAudioLanguage: String = "en",
    val musicLanguages: Set<String> = emptySet(),
    val enabledSearchSources: Set<String> = OnlineSource.entries.map { it.name }.toSet(),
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

data class ImportedSettingsBackup(
    val settings: AppSettings,
    val fx: FxSettings?,
    val favoriteIds: Set<Long>? = null,
    val onlineFavorites: List<Song>? = null,
    val playlists: List<Playlist>? = null,
    val onlineCatalog: List<Song>? = null
)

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

private fun encodeOnlineSongsJsonArray(songs: List<Song>): JSONArray = JSONArray().also { arr ->
    songs.distinctBy { it.id }.forEach { s ->
        if (s.remote == null || s.remoteKey.isBlank()) return@forEach
        arr.put(
            JSONObject()
                .put("remote", s.remote)
                .put("key", s.remoteKey)
                .put("title", s.title)
                .put("artist", s.artist)
                .put("duration", s.duration)
                .put("art", s.artUri.toString())
                .put("published", s.published)
                .put("publishedText", s.publishedText)
                .put("url", s.remoteUrl.orEmpty())
        )
    }
}

private fun decodeOnlineSongsJsonArray(arr: JSONArray?, isFavorite: Boolean): List<Song> {
    if (arr == null) return emptyList()
    return (0 until arr.length()).mapNotNull { i ->
        val o = arr.optJSONObject(i) ?: return@mapNotNull null
        val remote = o.optString("remote")
        val songKey = o.optString("key")
        val source = OnlineSource.entries.firstOrNull { it.name == remote } ?: return@mapNotNull null
        if (songKey.isBlank()) return@mapNotNull null
        val art = o.optString("art")
        Song(
            id = onlineSongId(source, songKey),
            title = o.optString("title"),
            artist = o.optString("artist"),
            album = source.label,
            duration = o.optLong("duration"),
            uri = Uri.EMPTY,
            artUri = if (art.isBlank()) Uri.EMPTY else Uri.parse(art),
            published = o.optLong("published"),
            publishedText = o.optString("publishedText"),
            remote = remote,
            remoteKey = songKey,
            remoteUrl = o.optString("url").takeIf { it.isNotBlank() },
            isFavorite = isFavorite
        )
    }
}

private fun encodeChannels(list: List<FollowedChannel>): String = encodeChannelsJsonArray(list).toString()

private fun decodeChannels(raw: String?): List<FollowedChannel> = runCatching {
    decodeChannelsJsonArray(JSONArray(raw ?: "[]"))
}.getOrDefault(emptyList())

fun exportSettingsJson(
    settings: AppSettings,
    fx: FxSettings,
    favoriteIds: Set<Long> = emptySet(),
    onlineFavorites: List<Song> = emptyList(),
    playlists: List<Playlist> = emptyList(),
    onlineCatalog: List<Song> = emptyList()
): String {
    val root = JSONObject()
    root.put("version", 2)
    root.put(
        "settings",
        JSONObject()
            .put("theme", settings.theme.name)
            .put("dynamicColor", settings.dynamicColor)
            .put("minDurationSec", settings.minDurationSec)
            .put("hiddenFolders", JSONArray(settings.hiddenFolders.toList()))
            .put("defaultSort", settings.defaultSort.name)
            .put("resumeOnLaunch", settings.resumeOnLaunch)
            .put("skipSilence", settings.skipSilence)
            .put("autoBackup", settings.autoBackup)
            .put("seekAndSpeedAllSongs", settings.seekAndSpeedAllSongs)
            .put("audioLangFollowingOnly", settings.audioLangFollowingOnly)
            .put("lowPower", settings.lowPower)
            .put("offlineSongs", settings.offlineSongs)
            .put("audioQuality", settings.audioQuality.name)
            .put("preferredAudioLanguage", settings.preferredAudioLanguage)
            .put("musicLanguages", JSONArray(settings.musicLanguages.toList()))
            .put("enabledSearchSources", JSONArray(settings.enabledSearchSources.toList()))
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
    root.put("favorites", JSONArray(favoriteIds.toList()))
    root.put("onlineFavorites", encodeOnlineSongsJsonArray(onlineFavorites))
    root.put(
        "playlists",
        JSONArray().also { arr ->
            playlists.forEach { p ->
                arr.put(JSONObject().put("id", p.id).put("name", p.name).put("songs", JSONArray(p.songIds)))
            }
        }
    )
    root.put("onlineCatalog", encodeOnlineSongsJsonArray(onlineCatalog + onlineFavorites))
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
        skipSilence = sObj.optBoolean("skipSilence", d.skipSilence),
        autoBackup = sObj.optBoolean("autoBackup", d.autoBackup),
        seekAndSpeedAllSongs = sObj.optBoolean("seekAndSpeedAllSongs", d.seekAndSpeedAllSongs),
        audioLangFollowingOnly = sObj.optBoolean("audioLangFollowingOnly", d.audioLangFollowingOnly),
        lowPower = sObj.optBoolean("lowPower", d.lowPower),
        offlineSongs = sObj.optBoolean("offlineSongs", d.offlineSongs),
        audioQuality = runCatching { AudioQuality.valueOf(sObj.optString("audioQuality", d.audioQuality.name)) }
            .getOrDefault(d.audioQuality),
        preferredAudioLanguage = sObj.optString("preferredAudioLanguage", d.preferredAudioLanguage)
            .ifBlank { d.preferredAudioLanguage },
        musicLanguages = sObj.optJSONArray("musicLanguages").toStringSet(),
        enabledSearchSources = if (sObj.has("enabledSearchSources")) {
            sObj.optJSONArray("enabledSearchSources").toStringSet()
        } else {
            d.enabledSearchSources
        },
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

    val favoriteIds = root.optJSONArray("favorites")?.let { arr ->
        (0 until arr.length()).map { arr.getLong(it) }.toSet()
    }
    val onlineFavs = root.optJSONArray("onlineFavorites")?.let { decodeOnlineSongsJsonArray(it, isFavorite = true) }
    val playlists = root.optJSONArray("playlists")?.let { arr ->
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id")
            val name = o.optString("name")
            if (id.isBlank() || name.isBlank()) return@mapNotNull null
            val idsArr = o.optJSONArray("songs") ?: JSONArray()
            Playlist(id, name, (0 until idsArr.length()).map { idsArr.getLong(it) })
        }
    }
    val onlineCatalog = root.optJSONArray("onlineCatalog")?.let { decodeOnlineSongsJsonArray(it, isFavorite = false) }

    ImportedSettingsBackup(
        settings = importedSettings,
        fx = importedFx,
        favoriteIds = favoriteIds,
        onlineFavorites = onlineFavs,
        playlists = playlists,
        onlineCatalog = onlineCatalog
    )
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
            skipSilence = prefs.getBoolean("skip_silence", d.skipSilence),
            autoBackup = prefs.getBoolean("auto_backup", d.autoBackup),
            seekAndSpeedAllSongs = prefs.getBoolean("seek_speed_all_songs", d.seekAndSpeedAllSongs),
            audioLangFollowingOnly = prefs.getBoolean("audio_lang_following_only", d.audioLangFollowingOnly),
            lowPower = prefs.getBoolean("low_power", d.lowPower),
            offlineSongs = prefs.getBoolean("offline_songs", d.offlineSongs),
            audioQuality = runCatching { AudioQuality.valueOf(rawQuality.orEmpty()) }
                .getOrDefault(d.audioQuality),
            preferredAudioLanguage = prefs.getString("preferred_audio_lang", d.preferredAudioLanguage)
                ?.ifBlank { d.preferredAudioLanguage } ?: d.preferredAudioLanguage,
            musicLanguages = prefs.getStringSet("music_languages", emptySet())?.toSet() ?: emptySet(),
            enabledSearchSources = prefs.getStringSet("enabled_search_sources", null)?.toSet()
                ?: d.enabledSearchSources,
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
            .putBoolean("skip_silence", s.skipSilence)
            .putBoolean("auto_backup", s.autoBackup)
            .putBoolean("seek_speed_all_songs", s.seekAndSpeedAllSongs)
            .putBoolean("audio_lang_following_only", s.audioLangFollowingOnly)
            .putBoolean("low_power", s.lowPower)
            .putBoolean("offline_songs", s.offlineSongs)
            .putString("audio_quality", s.audioQuality.name)
            .putString("preferred_audio_lang", s.preferredAudioLanguage)
            .putStringSet("music_languages", s.musicLanguages)
            .putStringSet("enabled_search_sources", s.enabledSearchSources)
            .putString("followed_channels", encodeChannels(s.followedChannels))
            .apply()
    }
}

private val BeatsLightColors = lightColorScheme(
    primary = Color(0xFF4F46E5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE0E0FF),
    onPrimaryContainer = Color(0xFF0E006A),
    secondary = Color(0xFF5D5C72),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE2E0F9),
    onSecondaryContainer = Color(0xFF1A1A2C),
    tertiary = Color(0xFFD8436E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD9E1),
    onTertiaryContainer = Color(0xFF3E001A),
    background = Color(0xFFFCF8FF),
    onBackground = Color(0xFF1B1B21),
    surface = Color(0xFFFCF8FF),
    onSurface = Color(0xFF1B1B21),
    surfaceVariant = Color(0xFFE4E1EC),
    onSurfaceVariant = Color(0xFF47464F),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F2FA),
    surfaceContainer = Color(0xFFF0ECF4),
    surfaceContainerHigh = Color(0xFFEAE7EF),
    surfaceContainerHighest = Color(0xFFE4E1E9),
    outline = Color(0xFF787680),
    outlineVariant = Color(0xFFC8C5D0)
)

private val BeatsDarkColors = darkColorScheme(
    primary = Color(0xFFBEC2FF),
    onPrimary = Color(0xFF1F1285),
    primaryContainer = Color(0xFF3730A3),
    onPrimaryContainer = Color(0xFFE0E0FF),
    secondary = Color(0xFFC6C4DD),
    onSecondary = Color(0xFF2F2F42),
    secondaryContainer = Color(0xFF454559),
    onSecondaryContainer = Color(0xFFE2E0F9),
    tertiary = Color(0xFFFFB1C3),
    onTertiary = Color(0xFF630D2E),
    tertiaryContainer = Color(0xFF832245),
    onTertiaryContainer = Color(0xFFFFD9E1),
    background = Color(0xFF131318),
    onBackground = Color(0xFFE4E1E9),
    surface = Color(0xFF131318),
    onSurface = Color(0xFFE4E1E9),
    surfaceVariant = Color(0xFF47464F),
    onSurfaceVariant = Color(0xFFC8C5D0),
    surfaceContainerLowest = Color(0xFF0E0E13),
    surfaceContainerLow = Color(0xFF1B1B21),
    surfaceContainer = Color(0xFF1F1F25),
    surfaceContainerHigh = Color(0xFF2A2930),
    surfaceContainerHighest = Color(0xFF35343B),
    outline = Color(0xFF918F9A),
    outlineVariant = Color(0xFF47464F)
)

fun buildColorScheme(ctx: Context, settings: AppSettings, dark: Boolean): ColorScheme {
    val dynamic = settings.dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val base = when {
        dynamic && dark -> dynamicDarkColorScheme(ctx)
        dynamic -> dynamicLightColorScheme(ctx)
        dark -> BeatsDarkColors
        else -> BeatsLightColors
    }
    return if (dark && settings.theme == ThemeMode.AMOLED) {
        base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0B0B0D),
            surfaceContainer = Color(0xFF111114),
            surfaceContainerHigh = Color(0xFF18181C),
            surfaceContainerHighest = Color(0xFF212126)
        )
    } else {
        base
    }
}
