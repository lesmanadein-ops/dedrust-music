package com.dedrust.music

import android.app.Application
import android.content.Context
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
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PlayerUiState(
    val engineInfo: String = "",
    val localTracks: List<TrackItem> = emptyList(),
    val streamTracks: List<TrackItem> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val favoriteTracks: List<TrackItem> = emptyList(),
    val onlineResults: List<TrackItem> = emptyList(),
    val queue: List<TrackItem> = emptyList(),
    val currentIndex: Int = -1,
    val currentTrack: TrackItem? = null,
    val lyrics: LyricsData? = null,
    val isLyricsLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val isShuffle: Boolean = false,
    val isRepeatOne: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isLoading: Boolean = false,
    val statusMessage: String? = null,
    val apiBase: String = "https://pipedapi.kavin.rocks",
    val blockedArtistsCsv: String = "for Revenge"
)

fun cleanTrackTitle(raw: String): String {
    var t = raw.trim()
    val prefixes = listOf("vidssave.com ", "vidssave.com_", "ytmp3_", "y2mate.com - ")
    for (p in prefixes) {
        if (t.startsWith(p, ignoreCase = true)) {
            t = t.substring(p.length).trim()
        }
    }
    return t.replace("_", " ").ifBlank { raw }
}

class MusicViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("dedrust_prefs", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null

    init {
        val info = runCatching { RustBridge.engineVersion() }.getOrDefault("DedRust Core v0.3")
        val savedApi = prefs.getString("api_base", "https://pipedapi.kavin.rocks") ?: "https://pipedapi.kavin.rocks"
        val savedBlock = prefs.getString("blocked_artists", "for Revenge") ?: "for Revenge"
        val savedStreams = loadTrackList("streams_json")
        val savedFavs = loadTrackList("favorites_json")

        _state.value = _state.value.copy(
            engineInfo = info,
            apiBase = savedApi,
            blockedArtistsCsv = savedBlock,
            streamTracks = savedStreams,
            favoriteTracks = savedFavs,
            favoriteIds = savedFavs.map { it.id }.toSet()
        )
        connectController()
        startProgressLoop()
        scanDefaultMusicFolder()
    }

    private fun saveTrackList(key: String, list: List<TrackItem>) {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("uri", t.uri)
                    put("thumbnail", t.thumbnail)
                    put("durationMs", t.durationMs)
                    put("source", t.source)
                    put("format", t.format)
                }
            )
        }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    private fun loadTrackList(key: String): List<TrackItem> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        TrackItem(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            artist = o.optString("artist"),
                            uri = o.optString("uri"),
                            thumbnail = o.optString("thumbnail"),
                            durationMs = o.optLong("durationMs", 0L),
                            source = o.optString("source", "LOCAL"),
                            format = o.optString("format", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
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
                    if (playbackState == Player.STATE_ENDED) {
                        if (_state.value.isRepeatOne) {
                            mc.seekTo(0)
                            mc.play()
                        } else {
                            playNext()
                        }
                    }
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
                delay(350)
            }
        }
    }

    fun scanDefaultMusicFolder() {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true)
            val musicDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).absolutePath
            val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath
            val block = _state.value.blockedArtistsCsv
            val tracks = withContext(Dispatchers.IO) {
                runCatching {
                    (RustBridge.scanLocal(musicDir) + RustBridge.scanLocal(dlDir))
                        .distinctBy { it.uri }
                        .map { it.copy(title = cleanTrackTitle(it.title)) }
                        .filterNot { RustBridge.isBlocked(it.artist, it.title, block) }
                }.getOrDefault(emptyList())
            }
            _state.value = _state.value.copy(
                localTracks = tracks,
                isLoading = false,
                statusMessage = if (tracks.isEmpty()) "Ketuk Pindai untuk memuat lagu lokal" else null
            )
        }
    }

    fun toggleFavorite(track: TrackItem) {
        val current = _state.value.favoriteTracks
        val exists = current.any { it.id == track.id }
        val updated = if (exists) current.filterNot { it.id == track.id } else listOf(track) + current
        saveTrackList("favorites_json", updated)
        _state.value = _state.value.copy(
            favoriteTracks = updated,
            favoriteIds = updated.map { it.id }.toSet(),
            statusMessage = if (exists) "Dihapus dari Favorit" else "Disimpan ke Favorit"
        )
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
        val updatedStreams = listOf(item) + _state.value.streamTracks.filterNot { it.id == item.id }
        saveTrackList("streams_json", updatedStreams)
        _state.value = _state.value.copy(
            streamTracks = updatedStreams,
            statusMessage = null
        )
        playFromList(item, updatedStreams)
    }

    fun updateSettings(newApiBase: String, newBlockedCsv: String) {
        val api = newApiBase.trim().ifBlank { "https://pipedapi.kavin.rocks" }
        val blk = newBlockedCsv.trim()
        prefs.edit()
            .putString("api_base", api)
            .putString("blocked_artists", blk)
            .apply()
        _state.value = _state.value.copy(
            apiBase = api,
            blockedArtistsCsv = blk,
            statusMessage = "Pengaturan disimpan"
        )
        scanDefaultMusicFolder()
    }

    fun searchOnline(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, statusMessage = "Mencari $q...")
            val base = _state.value.apiBase
            val block = _state.value.blockedArtistsCsv
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    RustBridge.searchOnline(q, base)
                        .filterNot { RustBridge.isBlocked(it.artist, it.title, block) }
                }.getOrDefault(emptyList())
            }
            _state.value = _state.value.copy(
                onlineResults = items,
                isLoading = false,
                statusMessage = if (items.isEmpty()) "Tidak ada hasil. Coba kata kunci lain atau cek instance API." else null
            )
        }
    }

    fun downloadTrack(track: TrackItem) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, statusMessage = "Mengunduh ${track.title}...")
            val resolvedUrl = if (track.source == "ONLINE" && track.uri.isBlank()) {
                withContext(Dispatchers.IO) {
                    runCatching { RustBridge.resolveOnlineUrl(track.id, _state.value.apiBase) }.getOrDefault("")
                }
            } else {
                track.uri
            }
            if (!resolvedUrl.startsWith("http")) {
                _state.value = _state.value.copy(isLoading = false, statusMessage = "Lagu ini sudah tersimpan lokal")
                return@launch
            }
            val safeName = track.title.replace(Regex("[^a-zA-Z0-9._ -]"), "_").take(60)
            val ext = if (track.format.equals("MP3", true)) "mp3" else "m4a"
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "DedRust")
            val dest = File(dir, "$safeName.$ext").absolutePath
            val res = withContext(Dispatchers.IO) {
                runCatching { RustBridge.download(resolvedUrl, dest) }.getOrDefault(DownloadOutcome(false, "", 0L, "error"))
            }
            _state.value = _state.value.copy(
                isLoading = false,
                statusMessage = if (res.ok) "Tersimpan di Music/DedRust (${res.bytes / 1024} KB)" else "Gagal unduh: ${res.error}"
            )
            if (res.ok) scanDefaultMusicFolder()
        }
    }

    fun playFromList(track: TrackItem, list: List<TrackItem>) {
        val q = if (list.isNotEmpty()) list else listOf(track)
        val idx = q.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        _state.value = _state.value.copy(queue = q, currentIndex = idx)
        playTrack(track)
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
                    _state.value = _state.value.copy(statusMessage = "Gagal mengambil stream audio")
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
            val playingTrack = track.copy(uri = targetUri)
            _state.value = _state.value.copy(
                currentTrack = playingTrack,
                lyrics = null,
                statusMessage = null
            )
            loadLyricsFor(playingTrack)
        }
    }

    private fun loadLyricsFor(track: TrackItem) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLyricsLoading = true)
            val data = withContext(Dispatchers.IO) {
                runCatching { RustBridge.getLyrics(track.title, track.artist) }.getOrNull()
            }
            if (_state.value.currentTrack?.id == track.id) {
                _state.value = _state.value.copy(lyrics = data, isLyricsLoading = false)
            }
        }
    }

    fun playNext() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        val nextIdx = if (st.isShuffle && st.queue.size > 1) {
            st.queue.indices.filter { it != st.currentIndex }.random()
        } else {
            (st.currentIndex + 1) % st.queue.size
        }
        _state.value = st.copy(currentIndex = nextIdx)
        playTrack(st.queue[nextIdx])
    }

    fun playPrevious() {
        val st = _state.value
        if (st.queue.isEmpty()) return
        if ((controller?.currentPosition ?: 0L) > 3500L) {
            seekTo(0L)
            return
        }
        val prevIdx = if (st.currentIndex <= 0) st.queue.lastIndex else st.currentIndex - 1
        _state.value = st.copy(currentIndex = prevIdx)
        playTrack(st.queue[prevIdx])
    }

    fun toggleShuffle() {
        _state.value = _state.value.copy(isShuffle = !_state.value.isShuffle)
    }

    fun toggleRepeatOne() {
        _state.value = _state.value.copy(isRepeatOne = !_state.value.isRepeatOne)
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
