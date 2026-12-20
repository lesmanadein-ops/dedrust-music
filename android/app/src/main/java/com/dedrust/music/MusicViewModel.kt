package com.dedrust.music

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class PlaylistItem(
    val id: String,
    val name: String,
    val tracks: List<TrackItem>
)

data class PlayerUiState(
    val engineInfo: String = "",
    val localTracks: List<TrackItem> = emptyList(),
    val streamTracks: List<TrackItem> = emptyList(),
    val trendingTracks: List<TrackItem> = emptyList(),
    val historyTracks: List<TrackItem> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val favoriteTracks: List<TrackItem> = emptyList(),
    val playlists: List<PlaylistItem> = emptyList(),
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
    val sleepRemainingSec: Int = 0,
    val eqEnabled: Boolean = false,
    val eqPreset: Int = 0,
    val bassStrength: Int = 0,
    val accentHex: String = "#1DB954",
    val audioQuality: String = "HIGH",
    val autoplayRadio: Boolean = true,
    val islandEnabled: Boolean = false,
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
    private var sleepJob: Job? = null

    init {
        val info = runCatching { RustBridge.engineVersion() }.getOrDefault("DedRust Core v0.5")
        val savedApi = prefs.getString("api_base", "https://pipedapi.kavin.rocks") ?: "https://pipedapi.kavin.rocks"
        val savedBlock = prefs.getString("blocked_artists", "for Revenge") ?: "for Revenge"
        val savedAccent = prefs.getString("accent_hex", "#1DB954") ?: "#1DB954"
        val savedQuality = prefs.getString("audio_quality", "HIGH") ?: "HIGH"
        val savedAutoplay = prefs.getBoolean("autoplay_radio", true)
        val savedIsland = prefs.getBoolean("island_enabled", false)
        val eqOn = prefs.getBoolean("eq_enabled", false)
        val eqPreset = prefs.getInt("eq_preset", 0)
        val bass = prefs.getInt("bass_strength", 0)

        val savedStreams = loadTrackList("streams_json")
        val savedFavs = loadTrackList("favorites_json")
        val savedHistory = loadTrackList("history_json")
        val savedPlaylists = loadPlaylists()

        AudioFxManager.update(eqOn, eqPreset, bass)

        _state.value = _state.value.copy(
            engineInfo = info,
            apiBase = savedApi,
            blockedArtistsCsv = savedBlock,
            accentHex = savedAccent,
            audioQuality = savedQuality,
            autoplayRadio = savedAutoplay,
            islandEnabled = savedIsland,
            eqEnabled = eqOn,
            eqPreset = eqPreset,
            bassStrength = bass,
            streamTracks = savedStreams,
            favoriteTracks = savedFavs,
            favoriteIds = savedFavs.map { it.id }.toSet(),
            historyTracks = savedHistory,
            playlists = savedPlaylists
        )

        IslandStateBridge.onTogglePlay = { togglePlayPause() }
        IslandStateBridge.onNext = { playNext() }
        connectController()
        startProgressLoop()
        scanDefaultMusicFolder()
        loadTrendingIndonesia()
    }

    private fun trackToJson(t: TrackItem): JSONObject = JSONObject().apply {
        put("id", t.id)
        put("title", t.title)
        put("artist", t.artist)
        put("uri", t.uri)
        put("thumbnail", t.thumbnail)
        put("durationMs", t.durationMs)
        put("source", t.source)
        put("format", t.format)
    }

    private fun jsonToTrack(o: JSONObject): TrackItem = TrackItem(
        id = o.optString("id"),
        title = o.optString("title"),
        artist = o.optString("artist"),
        uri = o.optString("uri"),
        thumbnail = o.optString("thumbnail"),
        durationMs = o.optLong("durationMs", 0L),
        source = o.optString("source", "LOCAL"),
        format = o.optString("format", "")
    )

    private fun saveTrackList(key: String, list: List<TrackItem>) {
        val arr = JSONArray()
        list.forEach { arr.put(trackToJson(it)) }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    private fun loadTrackList(key: String): List<TrackItem> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList { for (i in 0 until arr.length()) add(jsonToTrack(arr.getJSONObject(i))) }
        }.getOrDefault(emptyList())
    }

    private fun savePlaylists(list: List<PlaylistItem>) {
        val arr = JSONArray()
        list.forEach { pl ->
            val tArr = JSONArray()
            pl.tracks.forEach { tArr.put(trackToJson(it)) }
            arr.put(JSONObject().apply {
                put("id", pl.id)
                put("name", pl.name)
                put("tracks", tArr)
            })
        }
        prefs.edit().putString("playlists_json", arr.toString()).apply()
    }

    private fun loadPlaylists(): List<PlaylistItem> {
        val raw = prefs.getString("playlists_json", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val tArr = o.optJSONArray("tracks") ?: JSONArray()
                    val tracks = buildList {
                        for (j in 0 until tArr.length()) add(jsonToTrack(tArr.getJSONObject(j)))
                    }
                    add(PlaylistItem(o.optString("id"), o.optString("name"), tracks))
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
                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    _state.value = _state.value.copy(
                        isLoading = false,
                        isPlaying = false,
                        statusMessage = "Error audio: ${error.errorCodeName}"
                    )
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.value = _state.value.copy(isPlaying = isPlaying)
                    _state.value.currentTrack?.let { IslandStateBridge.refresh(it.title, isPlaying, _state.value.accentHex) }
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

    fun clearStatus() {
        _state.value = _state.value.copy(statusMessage = null)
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
            _state.value = _state.value.copy(localTracks = tracks, isLoading = false)
        }
    }

    fun loadTrendingIndonesia() {
        viewModelScope.launch {
            val base = _state.value.apiBase
            val block = _state.value.blockedArtistsCsv
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    RustBridge.searchOnline("Top Hits Indonesia terbaru", base)
                        .filterNot { RustBridge.isBlocked(it.artist, it.title, block) }
                }.getOrDefault(emptyList())
            }
            if (items.isNotEmpty()) {
                _state.value = _state.value.copy(trendingTracks = items)
            }
        }
    }

    // ---- Playlist CRUD ----
    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val newPl = PlaylistItem(UUID.randomUUID().toString(), clean, emptyList())
        val updated = listOf(newPl) + _state.value.playlists
        savePlaylists(updated)
        _state.value = _state.value.copy(playlists = updated, statusMessage = "Playlist \"$clean\" dibuat")
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        val updated = _state.value.playlists.map { if (it.id == playlistId) it.copy(name = clean) else it }
        savePlaylists(updated)
        _state.value = _state.value.copy(playlists = updated, statusMessage = "Playlist diubah menjadi \"$clean\"")
    }

    fun deletePlaylist(playlistId: String) {
        val updated = _state.value.playlists.filterNot { it.id == playlistId }
        savePlaylists(updated)
        _state.value = _state.value.copy(playlists = updated, statusMessage = "Playlist dihapus")
    }

    fun addTrackToPlaylist(playlistId: String, track: TrackItem) {
        val updated = _state.value.playlists.map { pl ->
            if (pl.id == playlistId) {
                if (pl.tracks.any { it.id == track.id }) pl
                else pl.copy(tracks = pl.tracks + track)
            } else pl
        }
        savePlaylists(updated)
        _state.value = _state.value.copy(playlists = updated, statusMessage = "Ditambahkan ke playlist")
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        val updated = _state.value.playlists.map { pl ->
            if (pl.id == playlistId) pl.copy(tracks = pl.tracks.filterNot { it.id == trackId }) else pl
        }
        savePlaylists(updated)
        _state.value = _state.value.copy(playlists = updated, statusMessage = "Dihapus dari playlist")
    }

    // ---- Favorites & Streams & Delete ----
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
        _state.value = _state.value.copy(streamTracks = updatedStreams, statusMessage = "Stream ditambahkan")
        playFromList(item, updatedStreams)
    }

    fun deleteStream(streamId: String) {
        val updated = _state.value.streamTracks.filterNot { it.id == streamId }
        saveTrackList("streams_json", updated)
        _state.value = _state.value.copy(streamTracks = updated, statusMessage = "Stream dihapus")
    }

    fun deleteLocalTrack(track: TrackItem) {
        viewModelScope.launch {
            val path = track.uri.removePrefix("file://")
            val ok = withContext(Dispatchers.IO) {
                runCatching { File(path).delete() }.getOrDefault(false)
            }
            if (ok) {
                _state.value = _state.value.copy(
                    localTracks = _state.value.localTracks.filterNot { it.id == track.id },
                    favoriteTracks = _state.value.favoriteTracks.filterNot { it.id == track.id },
                    favoriteIds = _state.value.favoriteIds - track.id,
                    statusMessage = "File lokal dihapus"
                )
                saveTrackList("favorites_json", _state.value.favoriteTracks)
            } else {
                _state.value = _state.value.copy(statusMessage = "Gagal menghapus file (izin penyimpanan)")
            }
        }
    }

    // ---- Equalizer & Sleep Timer & Settings ----
    fun updateEqualizer(enabled: Boolean, preset: Int, bass: Int) {
        prefs.edit()
            .putBoolean("eq_enabled", enabled)
            .putInt("eq_preset", preset)
            .putInt("bass_strength", bass)
            .apply()
        AudioFxManager.update(enabled, preset, bass)
        _state.value = _state.value.copy(eqEnabled = enabled, eqPreset = preset, bassStrength = bass)
    }

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _state.value = _state.value.copy(sleepRemainingSec = 0, statusMessage = "Sleep timer dimatikan")
            return
        }
        val totalSec = minutes * 60
        _state.value = _state.value.copy(sleepRemainingSec = totalSec, statusMessage = "Sleep timer aktif: $minutes menit")
        sleepJob = viewModelScope.launch {
            var remain = totalSec
            while (remain > 0) {
                delay(1000)
                remain--
                _state.value = _state.value.copy(sleepRemainingSec = remain)
            }
            controller?.pause()
            _state.value = _state.value.copy(statusMessage = "Sleep timer selesai — musik dijeda")
        }
    }

    fun setAccentHex(hex: String) {
        prefs.edit().putString("accent_hex", hex).apply()
        _state.value = _state.value.copy(accentHex = hex)
    }

    fun updateSettings(newApiBase: String, newBlockedCsv: String, newQuality: String, newAccent: String) {
        val api = newApiBase.trim().ifBlank { "https://pipedapi.kavin.rocks" }
        val blk = newBlockedCsv.trim()
        prefs.edit()
            .putString("api_base", api)
            .putString("blocked_artists", blk)
            .putString("audio_quality", newQuality)
            .putString("accent_hex", newAccent)
            .apply()
        _state.value = _state.value.copy(
            apiBase = api,
            blockedArtistsCsv = blk,
            audioQuality = newQuality,
            accentHex = newAccent,
            statusMessage = "Pengaturan disimpan"
        )
        scanDefaultMusicFolder()
        loadTrendingIndonesia()
    }

    fun clearHistory() {
        saveTrackList("history_json", emptyList())
        _state.value = _state.value.copy(historyTracks = emptyList(), statusMessage = "Riwayat dibersihkan")
    }

    private fun recordHistory(track: TrackItem) {
        val updated = (listOf(track) + _state.value.historyTracks.filterNot { it.id == track.id }).take(30)
        saveTrackList("history_json", updated)
        _state.value = _state.value.copy(historyTracks = updated)
    }

    // ---- Online Search & Download ----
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
                statusMessage = if (items.isEmpty()) "Tidak ada hasil. Coba kata kunci lain." else null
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

    // ---- Playback ----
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
            recordHistory(playingTrack)
            IslandStateBridge.refresh(playingTrack.title, true, _state.value.accentHex)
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
        if (!st.isShuffle && st.autoplayRadio && st.currentIndex >= st.queue.lastIndex) {
            triggerAutoplayRadio()
            return
        }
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
        controller?.let { if (it.isPlaying) it.pause() else it.play() }
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        _state.value = _state.value.copy(positionMs = ms)
    }


    // ---- Queue Manager ----
    fun moveQueueItem(fromIdx: Int, toIdx: Int) {
        val st = _state.value
        if (fromIdx !in st.queue.indices || toIdx !in st.queue.indices || fromIdx == toIdx) return
        val mutable = st.queue.toMutableList()
        val moved = mutable.removeAt(fromIdx)
        mutable.add(toIdx, moved)
        val curId = st.currentTrack?.id
        val newCurIdx = mutable.indexOfFirst { it.id == curId }.coerceAtLeast(0)
        _state.value = st.copy(queue = mutable, currentIndex = newCurIdx)
    }

    fun removeQueueItem(index: Int) {
        val st = _state.value
        if (index !in st.queue.indices) return
        val mutable = st.queue.toMutableList()
        mutable.removeAt(index)
        val curId = st.currentTrack?.id
        val newCurIdx = if (mutable.isEmpty()) -1 else mutable.indexOfFirst { it.id == curId }.coerceAtLeast(0)
        _state.value = st.copy(queue = mutable, currentIndex = newCurIdx)
    }

    fun jumpToQueueIndex(index: Int) {
        val st = _state.value
        if (index !in st.queue.indices) return
        _state.value = st.copy(currentIndex = index)
        playTrack(st.queue[index])
    }

    // ---- Autoplay Radio ----
    fun setAutoplayRadio(enabled: Boolean) {
        prefs.edit().putBoolean("autoplay_radio", enabled).apply()
        _state.value = _state.value.copy(
            autoplayRadio = enabled,
            statusMessage = if (enabled) "Autoplay Radio aktif" else "Autoplay Radio dimatikan"
        )
    }

    private fun triggerAutoplayRadio() {
        val current = _state.value.currentTrack ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(statusMessage = "Autoplay Radio mencari lagu serupa...")
            val query = "${current.artist} ${current.title} song"
            val base = _state.value.apiBase
            val block = _state.value.blockedArtistsCsv
            val existing = _state.value.queue.map { it.id }.toSet()
            val found = withContext(Dispatchers.IO) {
                runCatching {
                    RustBridge.searchOnline(query, base)
                        .filterNot { it.id in existing || RustBridge.isBlocked(it.artist, it.title, block) }
                }.getOrDefault(emptyList())
            }
            if (found.isNotEmpty()) {
                val updatedQueue = _state.value.queue + found.take(10)
                val nextIdx = _state.value.queue.size
                _state.value = _state.value.copy(queue = updatedQueue, currentIndex = nextIdx, statusMessage = null)
                playTrack(updatedQueue[nextIdx])
            } else {
                _state.value = _state.value.copy(statusMessage = "Akhir antrean")
            }
        }
    }

    // ---- Dynamic Island Overlay ----
    fun setIslandEnabled(enabled: Boolean): Boolean {
        val app = getApplication<Application>()
        if (enabled && !Settings.canDrawOverlays(app)) {
            _state.value = _state.value.copy(statusMessage = "Izinkan tampil di atas aplikasi lain untuk Dynamic Island")
            return false
        }
        prefs.edit().putBoolean("island_enabled", enabled).apply()
        _state.value = _state.value.copy(islandEnabled = enabled)
        val intent = Intent(app, DynamicIslandService::class.java)
        if (enabled) {
            app.startService(intent)
        } else {
            app.stopService(intent)
        }
        return true
    }

    // ---- Backup & Restore JSON ----
    fun exportBackup() {
        viewModelScope.launch {
            val st = _state.value
            val root = JSONObject().apply {
                put("version", 1)
                put("apiBase", st.apiBase)
                put("blockedArtistsCsv", st.blockedArtistsCsv)
                put("accentHex", st.accentHex)
                put("audioQuality", st.audioQuality)
                put("autoplayRadio", st.autoplayRadio)
                put("favorites", JSONArray().apply { st.favoriteTracks.forEach { put(trackToJson(it)) } })
                put("streams", JSONArray().apply { st.streamTracks.forEach { put(trackToJson(it)) } })
                put("history", JSONArray().apply { st.historyTracks.forEach { put(trackToJson(it)) } })
                put("playlists", JSONArray().apply {
                    st.playlists.forEach { pl ->
                        put(JSONObject().apply {
                            put("id", pl.id)
                            put("name", pl.name)
                            put("tracks", JSONArray().apply { pl.tracks.forEach { put(trackToJson(it)) } })
                        })
                    }
                })
            }
            val dest = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "dedrust-backup.json")
            val ok = withContext(Dispatchers.IO) {
                runCatching { dest.writeText(root.toString(2)) }.isSuccess
            }
            _state.value = _state.value.copy(
                statusMessage = if (ok) "Backup disimpan: Download/dedrust-backup.json" else "Gagal menyimpan backup"
            )
        }
    }

    fun importBackup() {
        viewModelScope.launch {
            val src = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "dedrust-backup.json")
            if (!src.exists()) {
                _state.value = _state.value.copy(statusMessage = "File Download/dedrust-backup.json tidak ditemukan")
                return@launch
            }
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val root = JSONObject(src.readText())
                    val favs = buildList {
                        val a = root.optJSONArray("favorites") ?: JSONArray()
                        for (i in 0 until a.length()) add(jsonToTrack(a.getJSONObject(i)))
                    }
                    val streams = buildList {
                        val a = root.optJSONArray("streams") ?: JSONArray()
                        for (i in 0 until a.length()) add(jsonToTrack(a.getJSONObject(i)))
                    }
                    val history = buildList {
                        val a = root.optJSONArray("history") ?: JSONArray()
                        for (i in 0 until a.length()) add(jsonToTrack(a.getJSONObject(i)))
                    }
                    val pls = buildList {
                        val a = root.optJSONArray("playlists") ?: JSONArray()
                        for (i in 0 until a.length()) {
                            val o = a.getJSONObject(i)
                            val tArr = o.optJSONArray("tracks") ?: JSONArray()
                            val ts = buildList { for (j in 0 until tArr.length()) add(jsonToTrack(tArr.getJSONObject(j))) }
                            add(PlaylistItem(o.optString("id"), o.optString("name"), ts))
                        }
                    }
                    saveTrackList("favorites_json", favs)
                    saveTrackList("streams_json", streams)
                    saveTrackList("history_json", history)
                    savePlaylists(pls)
                    val api = root.optString("apiBase", _state.value.apiBase)
                    val blk = root.optString("blockedArtistsCsv", _state.value.blockedArtistsCsv)
                    val acc = root.optString("accentHex", _state.value.accentHex)
                    val q = root.optString("audioQuality", _state.value.audioQuality)
                    val ap = root.optBoolean("autoplayRadio", true)
                    prefs.edit()
                        .putString("api_base", api)
                        .putString("blocked_artists", blk)
                        .putString("accent_hex", acc)
                        .putString("audio_quality", q)
                        .putBoolean("autoplay_radio", ap)
                        .apply()
                    _state.value = _state.value.copy(
                        favoriteTracks = favs,
                        favoriteIds = favs.map { it.id }.toSet(),
                        streamTracks = streams,
                        historyTracks = history,
                        playlists = pls,
                        apiBase = api,
                        blockedArtistsCsv = blk,
                        accentHex = acc,
                        audioQuality = q,
                        autoplayRadio = ap
                    )
                }.isSuccess
            }
            _state.value = _state.value.copy(
                statusMessage = if (ok) "Backup berhasil dipulihkan!" else "Gagal membaca file backup"
            )
        }
    }

    override fun onCleared() {
        sleepJob?.cancel()
        controller?.release()
        controller = null
        super.onCleared()
    }
}
