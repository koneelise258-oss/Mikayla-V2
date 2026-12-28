package com.example.mikayala.util

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/** Lecteur unique des vocaux. À utiliser depuis le fil principal. */
object VoicePlayer {
    data class State(
        val id: String? = null,
        val isPlaying: Boolean = false,
        val positionMs: Long = 0,
        val durationMs: Long = 0,
        val speed: Float = 1f,
        val error: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    var onFinished: ((String) -> Unit)? = null
    private var player: ExoPlayer? = null
    private var ticker: Job? = null

    private fun ensure(context: Context): ExoPlayer =
        player ?: ExoPlayer.Builder(context.applicationContext).build().also { p ->
            p.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true
            )
            p.setHandleAudioBecomingNoisy(true) // pause si on débranche le casque
            p.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.update { it.copy(isPlaying = isPlaying) }
                    ticker?.cancel()
                    if (isPlaying) {
                        ticker = scope.launch {
                            while (isActive) {
                                _state.update { it.copy(positionMs = p.currentPosition) }
                                delay(80)
                            }
                        }
                    }
                }

                override fun onPlaybackStateChanged(s: Int) {
                    if (s == Player.STATE_READY) {
                        _state.update { it.copy(durationMs = p.duration.coerceAtLeast(0)) }
                    }
                    if (s == Player.STATE_ENDED) {
                        val id = _state.value.id
                        stop()
                        if (id != null) onFinished?.invoke(id)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    _state.update { it.copy(isPlaying = false, error = true) }
                }
            })
            player = p
        }

    fun toggle(context: Context, id: String, file: File, startMs: Long = 0) {
        val p = ensure(context)
        if (_state.value.id == id && !_state.value.error) {
            if (p.isPlaying) p.pause() else p.play()
            return
        }
        _state.update { State(id = id, speed = it.speed, positionMs = startMs) }
        p.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)), startMs)
        p.setPlaybackSpeed(_state.value.speed)
        p.prepare()
        p.play()
    }

    fun pause() {
        player?.pause()
    }

    fun seekTo(ms: Long) {
        player?.seekTo(ms)
        _state.update { it.copy(positionMs = ms) }
    }

    fun setSpeed(speed: Float) {
        player?.setPlaybackSpeed(speed)
        _state.update { it.copy(speed = speed) }
    }

    fun stop() {
        ticker?.cancel()
        player?.stop()
        player?.clearMediaItems()
        _state.update { State(speed = it.speed) }
    }
}
