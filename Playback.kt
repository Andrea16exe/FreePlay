package com.freeplay.app

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

fun Track.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setArtworkUri(image?.let { Uri.parse(it) })
            .build()
    )
    .build()

/** Ponte tra l'interfaccia e il servizio di riproduzione. Nessun limite di skip. */
class PlaybackManager(private val context: Context) {
    private var controller: MediaController? = null
    private var queue: List<Track> = emptyList()

    var current by mutableStateOf<Track?>(null)
    var isPlaying by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(0L)
    var shuffle by mutableStateOf(false)

    private fun resolve(m: MediaItem?): Track? = m?.let { item ->
        queue.firstOrNull { it.id == item.mediaId } ?: Track(
            item.mediaId,
            item.mediaMetadata.title?.toString().orEmpty(),
            item.mediaMetadata.artist?.toString().orEmpty(),
            "",
            item.localConfiguration?.uri?.toString().orEmpty(),
            item.mediaMetadata.artworkUri?.toString(),
            0,
        )
    }

    fun connect() {
        if (controller != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            val c = try {
                future.get()
            } catch (e: Exception) {
                return@addListener
            }
            controller = c
            c.repeatMode = Player.REPEAT_MODE_ALL
            shuffle = c.shuffleModeEnabled
            isPlaying = c.isPlaying
            current = resolve(c.currentMediaItem)
            c.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    current = resolve(mediaItem)
                    positionMs = 0L
                    durationMs = 0L
                }

                override fun onPlaybackStateChanged(state: Int) {
                    durationMs = c.duration.coerceAtLeast(0L)
                }

                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    shuffle = shuffleModeEnabled
                }
            })
        }, ContextCompat.getMainExecutor(context))
    }

    fun play(tracks: List<Track>, index: Int) {
        val c = controller ?: return
        queue = tracks
        c.setMediaItems(tracks.map { it.toMediaItem() }, index, 0L)
        c.prepare()
        c.play()
        current = tracks.getOrNull(index)
    }

    fun toggle() {
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun previous() {
        controller?.seekToPrevious()
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
    }

    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun tick() {
        controller?.let {
            positionMs = it.currentPosition
            durationMs = it.duration.coerceAtLeast(0L)
        }
    }

    fun release() {
        controller?.release()
        controller = null
    }
}
