package com.dally.book
import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class StoryPlayer(private val context: Context) {
    private val player = ExoPlayer.Builder(context).build()
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    var cacheManager: MediaCacheManager? = null
    private val _playing = MutableStateFlow(false)
    val playing: StateFlow<Boolean> = _playing.asStateFlow()
    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()
    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playing.value = isPlaying
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    val dur = player.duration
                    if (dur != C.TIME_UNSET && dur > 0) {
                        _duration.value = dur
                    }
                }
                if (state == Player.STATE_ENDED) {
                    _playing.value = false
                }
            }
        })
        startPositionUpdater()
    }

    private fun startPositionUpdater() {
        scope.launch {
            while (true) {
                val pos = player.currentPosition
                if (pos != C.TIME_UNSET && pos >= 0) {
                    _currentPosition.value = pos
                }
                delay(500)
            }
        }
    }

    fun toggle(audioPath: String) {
        if (player.isPlaying && player.currentMediaItem?.mediaId == audioPath) {
            player.pause()
        } else {
            playFromCloud(audioPath)
        }
    }

    fun play(audioPath: String) {
        playFromCloud(audioPath)
    }

    fun switchTo(audioPath: String) {
        playFromCloud(audioPath)
    }

    fun prepare(audioPath: String) {
        playFromCloud(audioPath)
    }

    fun playFromCloud(audioPath: String, onProgress: ((Float) -> Unit)? = null) {
        scope.launch {
            val manager = cacheManager ?: return@launch
            val cachedPath = manager.getCachedPath("audio", audioPath)
            val localPath = if (cachedPath != null) cachedPath else manager.downloadFile("audio", audioPath, onProgress)
            if (localPath != null) {
                val mediaItem = MediaItem.Builder()
                    .setUri("file://$localPath")
                    .setMediaId(audioPath)
                    .build()
                player.setMediaItem(mediaItem)
                player.prepare()
                player.play()
            }
        }
    }

    fun pause() { player.pause() }

    fun playPlaylist(tracks: List<String>) {
        scope.launch {
            val manager = cacheManager ?: return@launch
            val mediaItems = mutableListOf<MediaItem>()
            for (path in tracks) {
                val cachedPath = manager.getCachedPath("audio", path)
                val localPath = if (cachedPath != null) cachedPath else manager.downloadFile("audio", path)
                if (localPath != null) {
                    mediaItems.add(MediaItem.Builder()
                        .setUri("file://$localPath")
                        .setMediaId(path)
                        .build())
                }
            }
            if (mediaItems.isNotEmpty()) {
                player.setMediaItems(mediaItems)
                player.prepare()
                player.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        player.seekTo(positionMs.coerceAtLeast(0))
    }

    fun skipForward() {
        val pos = player.currentPosition
        if (pos != C.TIME_UNSET && pos >= 0) {
            player.seekTo(pos + 10000)
        }
    }

    fun skipBackward() {
        val pos = player.currentPosition
        if (pos != C.TIME_UNSET && pos >= 0) {
            player.seekTo((pos - 10000).coerceAtLeast(0))
        }
    }

    fun stop() {
        player.pause()
        player.seekTo(0)
    }

    fun release() {
        scope.cancel()
        player.release()
    }
}