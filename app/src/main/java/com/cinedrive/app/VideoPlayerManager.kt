package com.cinedrive.app

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared singleton managing a single ExoPlayer instance across both the Phone UI
 * and Android Auto projection so audio and video remain synchronized without
 * recreating the underlying player.
 */
object VideoPlayerManager {

    const val DEFAULT_SAMPLE_STREAM_URL =
        "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var exoPlayer: ExoPlayer? = null
    private var appContext: Context? = null

    private var carSurface: Surface? = null
    private var phoneSurface: Surface? = null

    private val _activeVideoUri = MutableStateFlow<Uri?>(null)
    val activeVideoUri: StateFlow<Uri?> = _activeVideoUri.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playbackState = MutableStateFlow(Player.STATE_IDLE)
    val playbackState: StateFlow<Int> = _playbackState.asStateFlow()

    private val _isCarSurfaceAttached = MutableStateFlow(false)
    val isCarSurfaceAttached: StateFlow<Boolean> = _isCarSurfaceAttached.asStateFlow()

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _playbackState.value = playbackState
        }

        override fun onPlayerError(error: PlaybackException) {
            _playbackError.value = error.localizedMessage ?: "Playback error (${error.errorCodeName})"
        }
    }

    fun getOrCreatePlayer(context: Context): ExoPlayer {
        val safeContext = context.applicationContext
        appContext = safeContext

        exoPlayer?.let { return it }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(safeContext)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .also { player ->
                player.addListener(playerListener)
                exoPlayer = player
                applyBestAvailableSurface(player)
            }
    }

    fun setMediaUriAndPlay(context: Context, uri: Uri) {
        runOnMainThread {
            val player = getOrCreatePlayer(context)
            _playbackError.value = null
            _activeVideoUri.value = uri

            val mediaItem = MediaItem.fromUri(uri)
            player.setMediaItem(mediaItem)
            player.prepare()
            player.playWhenReady = true
            player.play()
            applyBestAvailableSurface(player)
        }
    }

    fun play() {
        runOnMainThread {
            val player = exoPlayer ?: appContext?.let { getOrCreatePlayer(it) } ?: return@runOnMainThread
            _playbackError.value = null

            if (player.playbackState == Player.STATE_IDLE) {
                val uri = _activeVideoUri.value ?: return@runOnMainThread
                player.setMediaItem(MediaItem.fromUri(uri))
                player.prepare()
            } else if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0)
            }

            player.playWhenReady = true
            player.play()
        }
    }

    fun pause() {
        runOnMainThread {
            exoPlayer?.let { player ->
                player.playWhenReady = false
                player.pause()
            }
        }
    }

    fun togglePlayPause() {
        runOnMainThread {
            val player = exoPlayer
            if (player != null && player.isPlaying) {
                pause()
            } else {
                play()
            }
        }
    }

    fun stop() {
        runOnMainThread {
            exoPlayer?.let { player ->
                player.playWhenReady = false
                player.stop()
            }
            _isPlaying.value = false
        }
    }

    /**
     * Called by CineDriveCarService's SurfaceCallback.onSurfaceAvailable.
     * Routes the shared ExoPlayer output directly to the Android Auto display surface.
     */
    fun attachCarSurface(surface: Surface) {
        runOnMainThread {
            carSurface = surface
            _isCarSurfaceAttached.value = true
            exoPlayer?.setVideoSurface(surface)
        }
    }

    /**
     * Called by CineDriveCarService's SurfaceCallback.onSurfaceDestroyed.
     * Clears the car surface and falls back to the phone preview surface if present.
     */
    fun detachCarSurface(surface: Surface? = null) {
        runOnMainThread {
            if (surface == null || carSurface == surface) {
                carSurface = null
                _isCarSurfaceAttached.value = false
            }

            val player = exoPlayer
            if (player != null) {
                if (surface != null) {
                    player.clearVideoSurface(surface)
                } else {
                    player.clearVideoSurface()
                }
                phoneSurface?.let { localSurface ->
                    if (localSurface.isValid) {
                        player.setVideoSurface(localSurface)
                    }
                }
            }
        }
    }

    /**
     * Attaches the local phone SurfaceView only when Android Auto is not actively
     * occupying the video output surface.
     */
    fun attachPhoneSurface(surface: Surface) {
        runOnMainThread {
            phoneSurface = surface
            if (carSurface == null && surface.isValid) {
                exoPlayer?.setVideoSurface(surface)
            }
        }
    }

    fun detachPhoneSurface(surface: Surface) {
        runOnMainThread {
            if (phoneSurface == surface) {
                phoneSurface = null
            }
            if (carSurface == null) {
                exoPlayer?.clearVideoSurface(surface)
            }
        }
    }

    fun release() {
        runOnMainThread {
            carSurface = null
            phoneSurface = null
            _isCarSurfaceAttached.value = false
            _isPlaying.value = false
            exoPlayer?.let { player ->
                player.removeListener(playerListener)
                player.clearVideoSurface()
                player.release()
            }
            exoPlayer = null
        }
    }

    private fun applyBestAvailableSurface(player: ExoPlayer) {
        val targetSurface = carSurface?.takeIf { it.isValid } ?: phoneSurface?.takeIf { it.isValid }
        if (targetSurface != null) {
            player.setVideoSurface(targetSurface)
        }
    }

    private fun runOnMainThread(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }
}
