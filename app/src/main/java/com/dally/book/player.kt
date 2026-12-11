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

sealed class AudioLoadState {
    object Idle : AudioLoadState()
    data class Loading(val progress: Float) : AudioLoadState()
    object Ready : AudioLoadState()
    object Playing : AudioLoadState()
    data class Error(val message: String) : AudioLoadState()
}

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

    private val _loadState = MutableStateFlow<AudioLoadState>(AudioLoadState.Idle)
    val loadState: StateFlow<AudioLoadState> = _loadState.asStateFlow()
    private var currentAudioPath: String? = null

    init {
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playing.value = isPlaying
                if (isPlaying) _loadState.value = AudioLoadState.Playing
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    val dur = player.duration
                    if (dur != C.TIME_UNSET && dur > 0) _duration.value = dur
                    if (_loadState.value !is AudioLoadState.Playing) _loadState.value = AudioLoadState.Ready
                }
                if (state == Player.STATE_ENDED) {
                    _playing.value = false
                    _loadState.value = AudioLoadState.Ready
                }
            }
        })
        startPositionUpdater()
    }

    private fun startPositionUpdater() {
        scope.launch {
            while (true) {
                val pos = player.currentPosition
                if (pos != C.TIME_UNSET && pos >= 0) _currentPosition.value = pos
                delay(500)
            }
        }
    }

    fun playFromCloud(audioPath: String, onProgress: ((Float) -> Unit)? = null) {
        if (currentAudioPath == audioPath && _playing.value) return
        currentAudioPath = audioPath
        _loadState.value = AudioLoadState.Loading(0f)
        
        scope.launch {
            val manager = cacheManager
            if (manager == null) {
                _loadState.value = AudioLoadState.Error("CacheManager не подключён")
                return@launch
            }

            // ✅ ИСПРАВЛЕНИЕ: убираем "audio/" из начала, чтобы не получилось "audio/audio/story.mp3"
            val cleanFileName = audioPath.removePrefix("audio/")

            val cachedPath = manager.getCachedPath("audio", cleanFileName)
            val localPath = if (cachedPath != null) {
                cachedPath
            } else {
                manager.downloadFile("audio", cleanFileName) { progress ->
                    _loadState.value = AudioLoadState.Loading(progress)
                }
            }

            if (localPath == null) {
                _loadState.value = AudioLoadState.Error("Файл не найден: audio/$cleanFileName")
                return@launch
            }

            try {
                val mediaItem = MediaItem.Builder()
                    .setUri("file://$localPath")
                    .setMediaId(audioPath)
                    .build()
                player.setMediaItem(mediaItem)
                player.prepare()
                player.play()
            } catch (e: Exception) {
                _loadState.value = AudioLoadState.Error(e.message ?: "Ошибка плеера")
            }
        }
    }

    fun pause() {
        player.pause()
        if (_loadState.value is AudioLoadState.Playing) _loadState.value = AudioLoadState.Ready
    }

    fun seekTo(positionMs: Long) { player.seekTo(positionMs.coerceAtLeast(0)) }
    
    fun skipForward() {
        val pos = player.currentPosition
        if (pos != C.TIME_UNSET && pos >= 0) player.seekTo(pos + 10000)
    }
    
    fun skipBackward() {
        val pos = player.currentPosition
        if (pos != C.TIME_UNSET && pos >= 0) player.seekTo((pos - 10000).coerceAtLeast(0))
    }

    fun stop() {
        player.pause()
        player.seekTo(0)
        currentAudioPath = null
        _loadState.value = AudioLoadState.Idle
    }

    fun release() { 
        scope.cancel()
        player.release() 
    }

    fun playPlaylist(tracks: List<String>) {
        scope.launch {
            val manager = cacheManager ?: return@launch
            val mediaItems = mutableListOf<MediaItem>()
            
            for ((index, path) in tracks.withIndex()) {
                // ✅ ИСПРАВЛЕНИЕ: и здесь убираем префикс
                val cleanFileName = path.removePrefix("audio/")
                
                val cachedPath = manager.getCachedPath("audio", cleanFileName)
                val localPath = if (cachedPath != null) {
                    cachedPath
                } else {
                    manager.downloadFile("audio", cleanFileName) { progress ->
                        _loadState.value = AudioLoadState.Loading((index + progress) / tracks.size)
                    }
                }
                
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
}