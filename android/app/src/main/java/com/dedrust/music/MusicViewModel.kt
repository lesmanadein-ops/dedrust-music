package com.dedrust.music

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import android.os.Environment
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlayerUiState(
    val engineInfo: String = "",
    val localTracks: List<TrackItem> = emptyList(),
    val streamTracks: List<TrackItem> = emptyList(),
    val onlineResults: List<TrackItem> = emptyList(),
    val currentTrack: TrackItem? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isLoading: Boolean = false,
    val statusMessage: String? = null,
    val apiBase: String = "https://pipedapi.kavin.rocks"
)

class MusicViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null

    init {
        val info = runCatching { RustBridge.engineVersion() }.getOrDefault("Rust engine unavailable")
        _state.value = _state.value.copy(engineInfo = info)
        connectController()
        startProgressLoop()
    }

    private fun connectController() {
        val token = SessionToken(getApplication(), ComponentName(getApplication(), PlaybackService::class.java))
        val future = MediaController.Builder(getApplication(), token).buildAsync()
        future.addListener({
            val mc = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = mc
            mc.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.value = _state.value.copy(isPlaying = isPlaying)
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    _state.value = _state.value.copy(
                        durationMs = mc.duration.coerceAtLeast(0L)
                    )
                }
            })
        }, MoreExecutors.directExecutor())
    }

    private fun startProgressLoop() {
        viewModelScope.launch {
            while (true) {
                val mc = controller
                if (mc != null && mc.isPlaying) {
                    _state.value = _state.value.copy(
                        positionMs = mc.currentPosition.coerceAtLeast(0L),
                        durationMs = mc.duration.coerceAtLeast(0L)
                    )
                }
                delay(500)
            }
        }
    }

    fun scanDefaultMusicFolder() {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, statusMessage = "Memindai folder Music...")
            val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).absolutePath
            val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
            val tracks = withContext(Dispatchers.IO) {
                (RustBridge.scanLocal(musicDir) + RustBridge.scanLocal(dlDir)).distinctBy { it.uri }
            }
            _state.value = _state.value.copy(
                localTracks = tracks,
                isLoading = false,
                statusMessage = if (tracks.isEmpty()) "Tidak ada file audio ditemukan" else "${tracks.size} lagu lokal ditemukan"
            )
        }
    }

    fun addDirectStream(title: String, rawUrl: String) {
        val check = RustBridge.checkStreamUrl(rawUrl)
        if (!check.ok) {
            _state.value = _state.value.copy(statusMessage = check.error ?: "URL tidak valid")
            return
        }
        val item = TrackItem(
            id = check.normalizedUrl,
            title = title.ifBlank { "Stream URL" },
            artist = "Direct Stream",
            uri = check.normalizedUrl,
            source = "STREAM",
            format = "HTTP"
        )
        _state.value = _state.value.copy(
            streamTracks = listOf(item) + _state.value.streamTracks,
            statusMessage = "Stream ditambahkan"
        )
        playTrack(item)
    }

    fun updateApiBase(newBase: String) {
        _state.value = _state.value.copy(apiBase = newBase.trim())
    }

    fun searchOnline(query: String) {
        if (query.isBlank()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, statusMessage = "Mencari "$query"...")
            val base = _state.value.apiBase
            val items = withContext(Dispatchers.IO) {
                runCatching { RustBridge.searchOnline(query, base) }.getOrDefault(emptyList())
            }
            _state.value = _state.value.copy(
                onlineResults = items,
                isLoading = false,
                statusMessage = if (items.isEmpty()) "Tidak ada hasil / coba ganti instance API" else "${items.size} lagu ditemukan"
            )
        }
    }

    fun playTrack(track: TrackItem) {
        viewModelScope.launch {
            val targetUri = if (track.source == "ONLINE" && track.uri.isBlank()) {
                _state.value = _state.value.copy(isLoading = true, statusMessage = "Menyiapkan stream audio...")
                val resolved = withContext(Dispatchers.IO) {
                    runCatching { RustBridge.resolveOnlineUrl(track.id, _state.value.apiBase) }.getOrDefault("")
                }
                _state.value = _state.value.copy(isLoading = false)
                if (resolved.isBlank()) {
                    _state.value = _state.value.copy(statusMessage = "Gagal mengambil stream audio dari API")
                    return@launch
                }
                resolved
            } else {
                track.uri
            }

            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setArtworkUri(track.thumbnail.takeIf { it.isNotBlank() }?.let { Uri.parse(it) })
                .build()

            val mediaItem = MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(targetUri)
                .setMediaMetadata(metadata)
                .build()

            controller?.apply {
                setMediaItem(mediaItem)
                prepare()
                play()
            }
            _state.value = _state.value.copy(
                currentTrack = track.copy(uri = targetUri),
                statusMessage = null
            )
        }
    }

    fun togglePlayPause() {
        controller?.let {
            if (it.isPlaying) it.pause() else it.play()
        }
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        _state.value = _state.value.copy(positionMs = ms)
    }

    override fun onCleared() {
        controller?.release()
        controller = null
        super.onCleared()
    }
}
