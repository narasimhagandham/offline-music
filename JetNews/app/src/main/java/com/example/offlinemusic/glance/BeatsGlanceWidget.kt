package com.example.offlinemusic.glance

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.offlinemusic.R
import com.example.offlinemusic.ui.MainActivity
import com.example.offlinemusic.ui.MusicPlaybackService
import java.io.File

data class WidgetPlaybackState(
    val title: String,
    val artist: String,
    val isPlaying: Boolean,
    val hasTrack: Boolean
)

object WidgetStateStore {
    private const val PREFS = "beats_widget_state"

    fun save(context: Context, title: String, artist: String, isPlaying: Boolean, hasTrack: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("title", title)
            .putString("artist", artist)
            .putBoolean("is_playing", isPlaying)
            .putBoolean("has_track", hasTrack)
            .apply()
    }

    fun load(context: Context): WidgetPlaybackState {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return WidgetPlaybackState(
            title = p.getString("title", "").orEmpty(),
            artist = p.getString("artist", "").orEmpty(),
            isPlaying = p.getBoolean("is_playing", false),
            hasTrack = p.getBoolean("has_track", false)
        )
    }
}

class WidgetPlaybackAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val action = parameters[ACTION_KEY] ?: return
        val intent = Intent(context, MusicPlaybackService::class.java).setAction(action)
        if (action == MusicPlaybackService.ACTION_TOGGLE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.startForegroundService(intent) }
                .onFailure { context.startService(intent) }
        } else {
            context.startService(intent)
        }
    }

    companion object {
        val ACTION_KEY = ActionParameters.Key<String>("playback_action")
    }
}

class BeatsGlanceWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = WidgetStateStore.load(context)
        val artBitmap = if (state.hasTrack) {
            val f = File(context.cacheDir, MusicPlaybackService.WIDGET_ART_FILE)
            if (f.exists()) runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull() else null
        } else {
            null
        }
        provideContent {
            GlanceTheme {
                BeatsWidgetContent(state, artBitmap)
            }
        }
    }

    @Composable
    private fun BeatsWidgetContent(state: WidgetPlaybackState, artBitmap: Bitmap?) {
        Row(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(GlanceTheme.colors.surface)
                .cornerRadius(24.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp)
                .clickable(actionStartActivity<MainActivity>()),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier
                    .size(44.dp)
                    .background(GlanceTheme.colors.primaryContainer)
                    .cornerRadius(12.dp),
                contentAlignment = Alignment.Center
            ) {
                if (artBitmap != null) {
                    Image(
                        provider = ImageProvider(artBitmap),
                        contentDescription = "Album art",
                        contentScale = ContentScale.Crop,
                        modifier = GlanceModifier.fillMaxSize().cornerRadius(12.dp)
                    )
                } else {
                    Image(
                        provider = ImageProvider(R.drawable.ic_widget_music),
                        contentDescription = "Beats",
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer),
                        modifier = GlanceModifier.size(24.dp)
                    )
                }
            }
            Spacer(GlanceModifier.width(12.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = if (state.hasTrack && state.title.isNotBlank()) state.title else "Beats Music",
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Text(
                    text = when {
                        state.hasTrack && state.artist.isNotBlank() -> state.artist
                        state.hasTrack -> "Playing"
                        else -> "Tap to open library"
                    },
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                )
            }
            Spacer(GlanceModifier.width(8.dp))
            WidgetControlButton(
                iconRes = R.drawable.ic_widget_prev,
                description = "Previous",
                action = MusicPlaybackService.ACTION_PREV
            )
            WidgetControlButton(
                iconRes = if (state.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
                description = if (state.isPlaying) "Pause" else "Play",
                action = MusicPlaybackService.ACTION_TOGGLE,
                highlighted = true
            )
            WidgetControlButton(
                iconRes = R.drawable.ic_widget_next,
                description = "Next",
                action = MusicPlaybackService.ACTION_NEXT
            )
        }
    }

    @Composable
    private fun WidgetControlButton(
        iconRes: Int,
        description: String,
        action: String,
        highlighted: Boolean = false
    ) {
        Box(
            modifier = GlanceModifier
                .size(38.dp)
                .cornerRadius(19.dp)
                .background(
                    if (highlighted) GlanceTheme.colors.primaryContainer else GlanceTheme.colors.surface
                )
                .clickable(
                    actionRunCallback<WidgetPlaybackAction>(
                        actionParametersOf(WidgetPlaybackAction.ACTION_KEY to action)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                provider = ImageProvider(iconRes),
                contentDescription = description,
                colorFilter = ColorFilter.tint(
                    if (highlighted) GlanceTheme.colors.onPrimaryContainer else GlanceTheme.colors.onSurface
                ),
                modifier = GlanceModifier.size(22.dp)
            )
        }
    }
}
