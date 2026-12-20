package com.dedrust.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.dedrust.music.LyricsData
import com.dedrust.music.MusicViewModel
import com.dedrust.music.PlaylistItem
import com.dedrust.music.TrackItem
import java.util.Calendar
import kotlin.math.abs

@Composable
fun DedrustApp(vm: MusicViewModel, onRequestAudioPermission: () -> Unit) {
    val state by vm.state.collectAsState()
    val accent = MaterialTheme.colorScheme.primary

    var selectedTab by remember { mutableIntStateOf(0) }
    var activeFilter by remember { mutableStateOf("Semua") }
    var showStreamDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showEqDialog by remember { mutableStateOf(false) }
    var showSleepDialog by remember { mutableStateOf(false) }
    var showQueueDialog by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var renameTargetPlaylist by remember { mutableStateOf<PlaylistItem?>(null) }
    var openedPlaylistId by remember { mutableStateOf<String?>(null) }
    var menuTrack by remember { mutableStateOf<TrackItem?>(null) }
    var menuTrackPlaylistId by remember { mutableStateOf<String?>(null) }
    var playlistPickerTrack by remember { mutableStateOf<TrackItem?>(null) }
    var confirmDeleteLocal by remember { mutableStateOf<TrackItem?>(null) }
    var showNowPlaying by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Scaffold(
            containerColor = OledBlack,
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, OledBlack.copy(alpha = 0.96f), OledBlack)))
                ) {
                    state.currentTrack?.let { current ->
                        MiniPlayerBar(
                            track = current,
                            isPlaying = state.isPlaying,
                            progress = if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs.toFloat()).coerceIn(0f, 1f) else 0f,
                            onToggle = { vm.togglePlayPause() },
                            onNext = { vm.playNext() },
                            onClick = { showNowPlaying = true }
                        )
                    }
                    NavigationBar(containerColor = OledBlack, tonalElevation = 0.dp) {
                        val navItems = listOf(
                            Triple(0, "Home", Pair(Icons.Filled.Home, Icons.Outlined.Home)),
                            Triple(1, "Cari", Pair(Icons.Filled.Search, Icons.Outlined.Search)),
                            Triple(2, "Koleksi", Pair(Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic))
                        )
                        navItems.forEach { (idx, label, icons) ->
                            val isSelected = selectedTab == idx
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = {
                                    selectedTab = idx
                                    if (idx != 2) openedPlaylistId = null
                                },
                                icon = { Icon(if (isSelected) icons.first else icons.second, contentDescription = label) },
                                label = {
                                    Text(label, fontSize = 11.sp, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal)
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = TextPrimary,
                                    selectedTextColor = TextPrimary,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                    indicatorColor = Color.Transparent
                                )
                            )
                        }
                    }
                }
            }
        ) { padding ->
            Column(modifier = Modifier.fillMaxSize().background(OledBlack).padding(padding)) {
                if (state.isLoading) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp), color = accent, trackColor = CardDark)
                }

                state.statusMessage?.let { msg ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(CardElevated)
                            .clickable { vm.clearStatus() }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(msg, color = TextPrimary, fontSize = 12.sp, maxLines = 2, modifier = Modifier.weight(1f))
                        Text("✕", color = TextMuted, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                    }
                }

                when (selectedTab) {
                    0 -> HomeTab(
                        accent = accent,
                        localTracks = state.localTracks,
                        streamTracks = state.streamTracks,
                        trendingTracks = state.trendingTracks,
                        historyTracks = state.historyTracks,
                        favoriteTracks = state.favoriteTracks,
                        onlineResults = state.onlineResults,
                        currentTrack = state.currentTrack,
                        activeFilter = activeFilter,
                        sleepRemainingSec = state.sleepRemainingSec,
                        onFilterChange = { activeFilter = it },
                        onScanLocal = {
                            onRequestAudioPermission()
                            vm.scanDefaultMusicFolder()
                        },
                        onRefreshTrending = { vm.loadTrendingIndonesia() },
                        onAddStream = { showStreamDialog = true },
                        onOpenEq = { showEqDialog = true },
                        onOpenSleep = { showSleepDialog = true },
                        onOpenSettings = { showSettingsDialog = true },
                        onPlay = { track, list -> vm.playFromList(track, list) },
                        onMenu = { track -> menuTrack = track; menuTrackPlaylistId = null },
                        onGoSearch = { selectedTab = 1 }
                    )
                    1 -> SearchTab(
                        results = state.onlineResults,
                        trending = state.trendingTracks,
                        currentTrack = state.currentTrack,
                        statusMessage = state.statusMessage,
                        onSearch = { vm.searchOnline(it) },
                        onMenu = { track -> menuTrack = track; menuTrackPlaylistId = null },
                        onPlay = { track, list -> vm.playFromList(track, list) }
                    )
                    2 -> {
                        val opened = state.playlists.firstOrNull { it.id == openedPlaylistId }
                        if (opened != null) {
                            PlaylistDetailView(
                                accent = accent,
                                playlist = opened,
                                currentTrack = state.currentTrack,
                                onBack = { openedPlaylistId = null },
                                onRename = { renameTargetPlaylist = opened },
                                onDelete = {
                                    vm.deletePlaylist(opened.id)
                                    openedPlaylistId = null
                                },
                                onPlayAll = {
                                    if (opened.tracks.isNotEmpty()) vm.playFromList(opened.tracks.first(), opened.tracks)
                                },
                                onPlay = { t -> vm.playFromList(t, opened.tracks) },
                                onMenu = { t -> menuTrack = t; menuTrackPlaylistId = opened.id }
                            )
                        } else {
                            LibraryTab(
                                accent = accent,
                                favoriteTracks = state.favoriteTracks,
                                playlists = state.playlists,
                                historyTracks = state.historyTracks,
                                localTracks = state.localTracks,
                                streamTracks = state.streamTracks,
                                currentTrack = state.currentTrack,
                                engineInfo = state.engineInfo,
                                onCreatePlaylist = { showCreatePlaylistDialog = true },
                                onOpenPlaylist = { openedPlaylistId = it.id },
                                onClearHistory = { vm.clearHistory() },
                                onScanLocal = {
                                    onRequestAudioPermission()
                                    vm.scanDefaultMusicFolder()
                                },
                                onAddStream = { showStreamDialog = true },
                                onOpenSettings = { showSettingsDialog = true },
                                onMenu = { t -> menuTrack = t; menuTrackPlaylistId = null },
                                onPlay = { track, list -> vm.playFromList(track, list) }
                            )
                        }
                    }
                }
            }
        }

        // Now Playing Fullscreen Overlay
        AnimatedVisibility(
            visible = showNowPlaying && state.currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            state.currentTrack?.let { current ->
                NowPlayingScreen(
                    accent = accent,
                    track = current,
                    audioQuality = state.audioQuality,
                    isFavorite = state.favoriteIds.contains(current.id),
                    isPlaying = state.isPlaying,
                    isShuffle = state.isShuffle,
                    isRepeatOne = state.isRepeatOne,
                    sleepRemainingSec = state.sleepRemainingSec,
                    eqEnabled = state.eqEnabled,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    lyrics = state.lyrics,
                    isLyricsLoading = state.isLyricsLoading,
                    onToggleFav = { vm.toggleFavorite(current) },
                    onAddPlaylist = { playlistPickerTrack = current },
                    onDownload = { vm.downloadTrack(current) },
                    onOpenEq = { showEqDialog = true },
                    onOpenSleep = { showSleepDialog = true },
                    onOpenQueue = { showQueueDialog = true },
                    onToggle = { vm.togglePlayPause() },
                    onNext = { vm.playNext() },
                    onPrev = { vm.playPrevious() },
                    onShuffle = { vm.toggleShuffle() },
                    onRepeat = { vm.toggleRepeatOne() },
                    onSeek = { vm.seekTo(it) },
                    onDismiss = { showNowPlaying = false }
                )
            }
        }
    }

    // Dialogs
    menuTrack?.let { track ->
        TrackActionDialog(
            track = track,
            isFavorite = state.favoriteIds.contains(track.id),
            inPlaylist = menuTrackPlaylistId != null,
            onDismiss = { menuTrack = null },
            onPlay = {
                vm.playTrack(track)
                menuTrack = null
            },
            onToggleFav = {
                vm.toggleFavorite(track)
                menuTrack = null
            },
            onAddToPlaylist = {
                playlistPickerTrack = track
                menuTrack = null
            },
            onRemoveFromPlaylist = {
                menuTrackPlaylistId?.let { vm.removeTrackFromPlaylist(it, track.id) }
                menuTrack = null
            },
            onDownload = {
                vm.downloadTrack(track)
                menuTrack = null
            },
            onDelete = {
                if (track.source == "STREAM") {
                    vm.deleteStream(track.id)
                } else if (track.source == "LOCAL") {
                    confirmDeleteLocal = track
                }
                menuTrack = null
            }
        )
    }

    confirmDeleteLocal?.let { track ->
        AlertDialog(
            onDismissRequest = { confirmDeleteLocal = null },
            containerColor = SurfaceDark,
            title = { Text("Hapus File Lokal?", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text("File \"${track.title}\" akan dihapus permanen dari penyimpanan HP.", color = TextMuted) },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteLocalTrack(track)
                        confirmDeleteLocal = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935), contentColor = Color.White)
                ) { Text("Hapus") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteLocal = null }) { Text("Batal", color = TextMuted) } }
        )
    }

    playlistPickerTrack?.let { track ->
        PlaylistPickerDialog(
            accent = accent,
            playlists = state.playlists,
            onDismiss = { playlistPickerTrack = null },
            onPick = { pl ->
                vm.addTrackToPlaylist(pl.id, track)
                playlistPickerTrack = null
            },
            onCreateNew = {
                showCreatePlaylistDialog = true
            }
        )
    }

    if (showCreatePlaylistDialog) {
        TextInputDialog(
            accent = accent,
            title = "Buat Playlist Baru",
            label = "Nama playlist",
            initial = "",
            confirmText = "Buat",
            onDismiss = { showCreatePlaylistDialog = false },
            onConfirm = { name ->
                vm.createPlaylist(name)
                showCreatePlaylistDialog = false
            }
        )
    }

    renameTargetPlaylist?.let { pl ->
        TextInputDialog(
            accent = accent,
            title = "Ganti Nama Playlist",
            label = "Nama baru",
            initial = pl.name,
            confirmText = "Simpan",
            onDismiss = { renameTargetPlaylist = null },
            onConfirm = { name ->
                vm.renamePlaylist(pl.id, name)
                renameTargetPlaylist = null
            }
        )
    }

    if (showStreamDialog) {
        AddStreamDialog(
            accent = accent,
            onDismiss = { showStreamDialog = false },
            onAdd = { title, url ->
                vm.addDirectStream(title, url)
                showStreamDialog = false
            }
        )
    }

    if (showEqDialog) {
        EqualizerDialog(
            accent = accent,
            enabled = state.eqEnabled,
            preset = state.eqPreset,
            bass = state.bassStrength,
            onApply = { en, p, b -> vm.updateEqualizer(en, p, b) },
            onDismiss = { showEqDialog = false }
        )
    }

    if (showSleepDialog) {
        SleepTimerDialog(
            accent = accent,
            remainingSec = state.sleepRemainingSec,
            onSelectMinutes = { mins ->
                vm.setSleepTimer(mins)
                showSleepDialog = false
            },
            onDismiss = { showSleepDialog = false }
        )
    }

    if (showQueueDialog) {
        QueueManagerDialog(
            accent = accent,
            queue = state.queue,
            currentIndex = state.currentIndex,
            autoplayRadio = state.autoplayRadio,
            onToggleAutoplay = { vm.setAutoplayRadio(it) },
            onJump = { vm.jumpToQueueIndex(it) },
            onMoveUp = { idx -> if (idx > 0) vm.moveQueueItem(idx, idx - 1) },
            onMoveDown = { idx -> if (idx < state.queue.lastIndex) vm.moveQueueItem(idx, idx + 1) },
            onRemove = { vm.removeQueueItem(it) },
            onDismiss = { showQueueDialog = false }
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            accent = accent,
            apiBase = state.apiBase,
            blockedCsv = state.blockedArtistsCsv,
            audioQuality = state.audioQuality,
            accentHex = state.accentHex,
            autoplayRadio = state.autoplayRadio,
            islandEnabled = state.islandEnabled,
            engineInfo = state.engineInfo,
            onToggleAutoplay = { vm.setAutoplayRadio(it) },
            onToggleIsland = { want ->
                val ok = vm.setIslandEnabled(want)
                if (!ok) {
                    val i = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                    ctx.startActivity(i)
                }
            },
            onExportBackup = { vm.exportBackup() },
            onImportBackup = { vm.importBackup() },
            onDismiss = { showSettingsDialog = false },
            onSave = { api, blk, q, hex ->
                vm.updateSettings(api, blk, q, hex)
                showSettingsDialog = false
            }
        )
    }
}

@Composable
private fun HomeTab(
    accent: Color,
    localTracks: List<TrackItem>,
    streamTracks: List<TrackItem>,
    trendingTracks: List<TrackItem>,
    historyTracks: List<TrackItem>,
    favoriteTracks: List<TrackItem>,
    onlineResults: List<TrackItem>,
    currentTrack: TrackItem?,
    activeFilter: String,
    sleepRemainingSec: Int,
    onFilterChange: (String) -> Unit,
    onScanLocal: () -> Unit,
    onRefreshTrending: () -> Unit,
    onAddStream: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlay: (TrackItem, List<TrackItem>) -> Unit,
    onMenu: (TrackItem) -> Unit,
    onGoSearch: () -> Unit
) {
    val allCombined = when (activeFilter) {
        "Lokal" -> localTracks
        "Favorit" -> favoriteTracks
        "Stream" -> streamTracks
        "Online" -> (onlineResults + trendingTracks).distinctBy { it.id }
        else -> (historyTracks + favoriteTracks + streamTracks + localTracks + trendingTracks).distinctBy { it.id }
    }
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 4..10 -> "Selamat pagi"
            in 11..14 -> "Selamat siang"
            in 15..18 -> "Selamat sore"
            else -> "Selamat malam"
        }
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(34.dp).clip(CircleShape).background(accent),
                        contentAlignment = Alignment.Center
                    ) { Text("D", color = OledBlack, fontWeight = FontWeight.Black, fontSize = 16.sp) }
                    Spacer(Modifier.width(12.dp))
                    Text(greeting, color = TextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Row {
                    IconButton(onClick = onOpenEq) { Icon(Icons.Outlined.Equalizer, contentDescription = "EQ", tint = TextPrimary) }
                    IconButton(onClick = onOpenSleep) {
                        Icon(
                            Icons.Outlined.Bedtime,
                            contentDescription = "Sleep",
                            tint = if (sleepRemainingSec > 0) accent else TextPrimary
                        )
                    }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, contentDescription = "Pengaturan", tint = TextPrimary) }
                }
            }
        }

        // Filter Chips
        item {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Semua", "Favorit", "Lokal", "Stream", "Online").forEach { chip ->
                    val selected = activeFilter == chip
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) accent else CardElevated)
                            .clickable { onFilterChange(chip) }
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = chip,
                            color = if (selected) OledBlack else TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        // 2x3 Speed Dial
        if (allCombined.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    allCombined.take(6).chunked(2).forEach { pair ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { track ->
                                QuickGridTile(
                                    accent = accent,
                                    track = track,
                                    isActive = currentTrack?.id == track.id,
                                    modifier = Modifier.weight(1f),
                                    onClick = { onPlay(track, allCombined) }
                                )
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        // Trending Indonesia Online Feed
        if (activeFilter == "Semua" || activeFilter == "Online") {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Trending Indonesia", color = TextPrimary, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (trendingTracks.isEmpty()) "Muat" else "Segarkan",
                        color = accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { onRefreshTrending() }.padding(4.dp)
                    )
                }
                if (trendingTracks.isNotEmpty()) {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(trendingTracks.take(12)) { track ->
                            SquareTrackCard(track = track, onClick = { onPlay(track, trendingTracks) })
                        }
                    }
                } else {
                    Text(
                        text = "Ketuk Segarkan untuk memuat rekomendasi lagu Indonesia online.",
                        color = TextMuted,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                    )
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        // Recently Played
        if (historyTracks.isNotEmpty() && activeFilter == "Semua") {
            item {
                Text(
                    "Baru Diputar",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(historyTracks.take(10)) { track ->
                        SquareTrackCard(track = track, onClick = { onPlay(track, historyTracks) })
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        // Empty State
        if (allCombined.isEmpty()) {
            item {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Outlined.MusicNote, contentDescription = null, tint = TextMuted, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Belum ada lagu di filter ini", color = TextMuted)
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = when (activeFilter) {
                            "Stream" -> onAddStream
                            "Online" -> onGoSearch
                            else -> onScanLocal
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = OledBlack),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            when (activeFilter) {
                                "Stream" -> "Tambah URL"
                                "Online" -> "Cari Online"
                                else -> "Pindai Lokal"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        } else {
            item {
                Text(
                    text = when (activeFilter) {
                        "Favorit" -> "Lagu Favorit"
                        "Stream" -> "Stream & Radio"
                        "Online" -> "Lagu Online"
                        "Lokal" -> "Musik Lokal"
                        else -> "Daftar Lagu"
                    },
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            items(allCombined) { track ->
                TrackListRow(
                    accent = accent,
                    track = track,
                    isActive = currentTrack?.id == track.id,
                    onMenu = { onMenu(track) },
                    onClick = { onPlay(track, allCombined) }
                )
            }
        }
    }
}

@Composable
private fun SearchTab(
    results: List<TrackItem>,
    trending: List<TrackItem>,
    currentTrack: TrackItem?,
    statusMessage: String?,
    onSearch: (String) -> Unit,
    onMenu: (TrackItem) -> Unit,
    onPlay: (TrackItem, List<TrackItem>) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    var query by remember { mutableStateOf("") }
    val showList = if (results.isNotEmpty()) results else trending

    Column(modifier = Modifier.fillMaxSize()) {
        Text("Cari", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp))
        TextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Lagu, artis, atau album apa?", color = OledBlack.copy(alpha = 0.65f)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = OledBlack) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, contentDescription = "Hapus", tint = OledBlack) }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(8.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White,
                focusedTextColor = OledBlack,
                unfocusedTextColor = OledBlack,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
        )
        statusMessage?.let {
            Text(it, color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        Spacer(Modifier.height(6.dp))
        if (results.isEmpty() && trending.isNotEmpty()) {
            Text(
                "Populer di Indonesia",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(showList) { track ->
                TrackListRow(
                    accent = accent,
                    track = track,
                    isActive = currentTrack?.id == track.id,
                    onMenu = { onMenu(track) },
                    onClick = { onPlay(track, showList) }
                )
            }
        }
    }
}

@Composable
private fun LibraryTab(
    accent: Color,
    favoriteTracks: List<TrackItem>,
    playlists: List<PlaylistItem>,
    historyTracks: List<TrackItem>,
    localTracks: List<TrackItem>,
    streamTracks: List<TrackItem>,
    currentTrack: TrackItem?,
    engineInfo: String,
    onCreatePlaylist: () -> Unit,
    onOpenPlaylist: (PlaylistItem) -> Unit,
    onClearHistory: () -> Unit,
    onScanLocal: () -> Unit,
    onAddStream: () -> Unit,
    onOpenSettings: () -> Unit,
    onMenu: (TrackItem) -> Unit,
    onPlay: (TrackItem, List<TrackItem>) -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Koleksi Kamu", color = TextPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Row {
                    IconButton(onClick = onCreatePlaylist) { Icon(Icons.Outlined.PlaylistAdd, contentDescription = "Playlist Baru", tint = accent) }
                    IconButton(onClick = onAddStream) { Icon(Icons.Outlined.AddLink, contentDescription = "Tambah Stream", tint = TextPrimary) }
                    IconButton(onClick = onScanLocal) { Icon(Icons.Outlined.Refresh, contentDescription = "Pindai", tint = TextPrimary) }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, contentDescription = "Pengaturan", tint = TextPrimary) }
                }
            }
            Text(engineInfo, color = accent, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
            Text(
                "${playlists.size} playlist  •  ${favoriteTracks.size} favorit  •  ${localTracks.size} lokal  •  ${streamTracks.size} stream",
                color = TextMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = DividerSubtle)
        }

        // Playlists Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Playlist Kamu", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("+ Buat", color = accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { onCreatePlaylist() })
            }
        }
        if (playlists.isEmpty()) {
            item {
                Text("Belum ada playlist. Ketuk + Buat untuk membuat playlist baru.", color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
        } else {
            items(playlists) { pl ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenPlaylist(pl) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(CardElevated),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.QueueMusic, contentDescription = null, tint = accent) }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(pl.name, color = TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${pl.tracks.size} lagu", color = TextMuted, fontSize = 12.sp)
                    }
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = TextMuted)
                }
            }
        }

        // Favorites
        if (favoriteTracks.isNotEmpty()) {
            item {
                Text("Favorit Disimpan", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
            items(favoriteTracks) { TrackListRow(accent, it, currentTrack?.id == it.id, onMenu = { onMenu(it) }) { onPlay(it, favoriteTracks) } }
        }

        // History
        if (historyTracks.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Riwayat Putar", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Bersihkan", color = TextMuted, fontSize = 12.sp, modifier = Modifier.clickable { onClearHistory() })
                }
            }
            items(historyTracks.take(8)) { TrackListRow(accent, it, currentTrack?.id == it.id, onMenu = { onMenu(it) }) { onPlay(it, historyTracks) } }
        }

        // Stream URLs
        if (streamTracks.isNotEmpty()) {
            item {
                Text("Stream URL & Radio", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
            }
            items(streamTracks) { TrackListRow(accent, it, currentTrack?.id == it.id, onMenu = { onMenu(it) }) { onPlay(it, streamTracks) } }
        }

        // Local
        item {
            Text("Musik Lokal", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        }
        items(localTracks) { TrackListRow(accent, it, currentTrack?.id == it.id, onMenu = { onMenu(it) }) { onPlay(it, localTracks) } }
    }
}

@Composable
private fun PlaylistDetailView(
    accent: Color,
    playlist: PlaylistItem,
    currentTrack: TrackItem?,
    onBack: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onPlayAll: () -> Unit,
    onPlay: (TrackItem) -> Unit,
    onMenu: (TrackItem) -> Unit
) {
    LazyColumn(modifier = Modifier.fillMaxSize()) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Kembali", tint = TextPrimary) }
                Row {
                    IconButton(onClick = onRename) { Icon(Icons.Outlined.Edit, contentDescription = "Ubah Nama", tint = TextPrimary) }
                    IconButton(onClick = onDelete) { Icon(Icons.Outlined.Delete, contentDescription = "Hapus", tint = Color(0xFFE53935)) }
                }
            }
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text(playlist.name, color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text("${playlist.tracks.size} lagu", color = TextMuted, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                if (playlist.tracks.isNotEmpty()) {
                    Button(
                        onClick = onPlayAll,
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = OledBlack),
                        shape = RoundedCornerShape(50)
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Putar Semua", fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
        }
        if (playlist.tracks.isEmpty()) {
            item {
                Text("Playlist masih kosong. Tambahkan lagu lewat tombol ⋮ di lagu mana saja.", color = TextMuted, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
            }
        } else {
            items(playlist.tracks) { track ->
                TrackListRow(accent, track, currentTrack?.id == track.id, onMenu = { onMenu(track) }) { onPlay(track) }
            }
        }
    }
}

@Composable
private fun TrackArtwork(track: TrackItem, size: Dp, cornerRadius: Dp = 6.dp) {
    if (track.thumbnail.isNotBlank()) {
        AsyncImage(
            model = track.thumbnail,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(RoundedCornerShape(cornerRadius))
        )
    } else {
        val pair = ArtPalette[abs(track.title.hashCode()) % ArtPalette.size]
        val letter = track.title.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "D"
        Box(
            modifier = Modifier.size(size).clip(RoundedCornerShape(cornerRadius)).background(Brush.linearGradient(listOf(pair.first, pair.second))),
            contentAlignment = Alignment.Center
        ) {
            Text(letter, color = Color.White.copy(alpha = 0.92f), fontWeight = FontWeight.Black, fontSize = (size.value * 0.4f).sp)
        }
    }
}

@Composable
private fun QuickGridTile(accent: Color, track: TrackItem, isActive: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier.height(58.dp).clip(RoundedCornerShape(6.dp)).background(CardElevated.copy(alpha = 0.85f)).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArtwork(track, size = 58.dp, cornerRadius = 0.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = track.title,
            color = if (isActive) accent else TextPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            lineHeight = 15.sp,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = 8.dp)
        )
    }
}

@Composable
private fun SquareTrackCard(track: TrackItem, onClick: () -> Unit) {
    Column(modifier = Modifier.width(136.dp).clickable(onClick = onClick)) {
        TrackArtwork(track, size = 136.dp, cornerRadius = 8.dp)
        Spacer(Modifier.height(8.dp))
        Text(track.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, lineHeight = 16.sp, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(track.artist, track.format.takeIf { it.isNotBlank() }).joinToString(" • "), color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TrackListRow(accent: Color, track: TrackItem, isActive: Boolean, onMenu: () -> Unit, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArtwork(track, size = 50.dp, cornerRadius = 6.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                track.title,
                color = if (isActive) accent else TextPrimary,
                fontSize = 15.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                listOfNotNull(track.format.takeIf { it.isNotBlank() }, track.artist, if (track.durationMs > 0) formatMs(track.durationMs) else null).joinToString(" • "),
                color = TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onMenu) {
            Icon(
                imageVector = if (isActive) Icons.Filled.GraphicEq else Icons.Filled.MoreVert,
                contentDescription = "Menu",
                tint = if (isActive) accent else TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun MiniPlayerBar(track: TrackItem, isPlaying: Boolean, progress: Float, onToggle: () -> Unit, onNext: () -> Unit, onClick: () -> Unit) {
    val tint = ArtPalette[abs(track.title.hashCode()) % ArtPalette.size].first.copy(alpha = 0.94f)
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp)).background(tint).clickable(onClick = onClick)
    ) {
        Row(modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 7.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            TrackArtwork(track, size = 40.dp, cornerRadius = 6.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = Color.White.copy(alpha = 0.78f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggle, modifier = Modifier.size(38.dp)) {
                Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Play/Pause", tint = Color.White)
            }
            IconButton(onClick = onNext, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = Color.White)
            }
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(2.dp), color = Color.White, trackColor = Color.White.copy(alpha = 0.25f))
    }
}

@Composable
private fun NowPlayingScreen(
    accent: Color,
    track: TrackItem,
    audioQuality: String,
    isFavorite: Boolean,
    isPlaying: Boolean,
    isShuffle: Boolean,
    isRepeatOne: Boolean,
    sleepRemainingSec: Int,
    eqEnabled: Boolean,
    positionMs: Long,
    durationMs: Long,
    lyrics: LyricsData?,
    isLyricsLoading: Boolean,
    onToggleFav: () -> Unit,
    onAddPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onOpenEq: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenQueue: () -> Unit,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onShuffle: () -> Unit,
    onRepeat: () -> Unit,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var showLyrics by remember { mutableStateOf(false) }
    val bgTop = ArtPalette[abs(track.title.hashCode()) % ArtPalette.size].first.copy(alpha = 0.88f)
    val listState = rememberLazyListState()
    val activeLyricIndex = remember(positionMs, lyrics) {
        if (lyrics == null || !lyrics.synced || lyrics.lines.isEmpty()) -1
        else lyrics.lines.indexOfLast { it.timeMs <= positionMs }.coerceAtLeast(0)
    }

    LaunchedEffect(activeLyricIndex, showLyrics) {
        if (showLyrics && activeLyricIndex >= 0) {
            listState.animateScrollToItem((activeLyricIndex - 2).coerceAtLeast(0))
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(bgTop, OledBlack, OledBlack))).systemBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Tutup", tint = Color.White, modifier = Modifier.size(30.dp)) }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SEDANG DIPUTAR", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Text(listOfNotNull(track.source, track.format.takeIf { it.isNotBlank() }, audioQuality).joinToString(" • "), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = { showLyrics = !showLyrics }) {
                Icon(Icons.Outlined.Lyrics, contentDescription = "Lirik", tint = if (showLyrics) accent else Color.White)
            }
        }

        if (showLyrics) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp).clip(RoundedCornerShape(16.dp)).background(Color.Black.copy(alpha = 0.35f)).padding(16.dp)
            ) {
                when {
                    isLyricsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = accent) }
                    lyrics == null || !lyrics.ok || lyrics.lines.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Lirik tidak ditemukan untuk lagu ini", color = TextMuted, textAlign = TextAlign.Center)
                    }
                    else -> LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(lyrics.lines) { idx, line ->
                            val active = idx == activeLyricIndex
                            Text(
                                text = line.text,
                                color = if (active || !lyrics.synced) Color.White else Color.White.copy(alpha = 0.42f),
                                fontSize = if (active) 20.sp else 16.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.clickable(enabled = lyrics.synced) { onSeek(line.timeMs) }
                            )
                        }
                    }
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
            TrackArtwork(track, size = 275.dp, cornerRadius = 12.dp)
            Spacer(Modifier.weight(1f))
        }

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(3.dp))
                Text(track.artist, color = TextMuted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row {
                IconButton(onClick = onAddPlaylist) { Icon(Icons.Outlined.PlaylistAdd, contentDescription = "Playlist", tint = Color.White) }
                IconButton(onClick = onToggleFav) {
                    Icon(if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, contentDescription = "Favorit", tint = if (isFavorite) accent else Color.White)
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        val maxDur = durationMs.coerceAtLeast(1L).toFloat()
        Slider(
            value = positionMs.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat(),
            onValueChange = { onSeek(it.toLong()) },
            valueRange = 0f..maxDur,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color.White.copy(alpha = 0.25f))
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatMs(positionMs), color = TextMuted, fontSize = 11.sp)
            Text(formatMs(durationMs), color = TextMuted, fontSize = 11.sp)
        }

        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            IconButton(onClick = onShuffle) { Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle", tint = if (isShuffle) accent else TextMuted) }
            IconButton(onClick = onPrev, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.SkipPrevious, contentDescription = "Prev", tint = Color.White, modifier = Modifier.size(38.dp)) }
            IconButton(onClick = onToggle, modifier = Modifier.size(66.dp).clip(CircleShape).background(Color.White)) {
                Icon(if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, contentDescription = "Play/Pause", tint = OledBlack, modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) { Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(38.dp)) }
            IconButton(onClick = onRepeat) { Icon(if (isRepeatOne) Icons.Filled.RepeatOne else Icons.Filled.Repeat, contentDescription = "Repeat", tint = if (isRepeatOne) accent else TextMuted) }
        }

        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            TextButton(onClick = onOpenEq) {
                Icon(Icons.Outlined.Equalizer, contentDescription = null, tint = if (eqEnabled) accent else TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("EQ", color = if (eqEnabled) accent else TextMuted, fontSize = 12.sp)
            }
            TextButton(onClick = onOpenSleep) {
                Icon(Icons.Outlined.Bedtime, contentDescription = null, tint = if (sleepRemainingSec > 0) accent else TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (sleepRemainingSec > 0) formatSec(sleepRemainingSec) else "Timer", color = if (sleepRemainingSec > 0) accent else TextMuted, fontSize = 12.sp)
            }
            TextButton(onClick = onOpenQueue) {
                Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("Antrean", color = TextMuted, fontSize = 12.sp)
            }
            if (track.source != "LOCAL") {
                TextButton(onClick = onDownload) {
                    Icon(Icons.Outlined.Download, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Unduh", color = TextMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun TrackActionDialog(
    track: TrackItem,
    isFavorite: Boolean,
    inPlaylist: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleFav: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onRemoveFromPlaylist: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text(track.title, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                MenuActionRow(Icons.Filled.PlayArrow, "Putar Sekarang", onPlay)
                MenuActionRow(if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder, if (isFavorite) "Hapus dari Favorit" else "Tambah ke Favorit", onToggleFav)
                MenuActionRow(Icons.Outlined.PlaylistAdd, "Tambah ke Playlist", onAddToPlaylist)
                if (inPlaylist) MenuActionRow(Icons.Outlined.RemoveCircleOutline, "Hapus dari Playlist ini", onRemoveFromPlaylist)
                if (track.source != "LOCAL") MenuActionRow(Icons.Outlined.Download, "Unduh ke HP", onDownload)
                if (track.source == "STREAM" || track.source == "LOCAL") {
                    MenuActionRow(Icons.Outlined.Delete, if (track.source == "STREAM") "Hapus Stream URL" else "Hapus File Lokal", onDelete, tint = Color(0xFFE53935))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup", color = TextMuted) } }
    )
}

@Composable
private fun MenuActionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit, tint: Color = TextPrimary) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, color = tint, fontSize = 15.sp)
    }
}

@Composable
private fun PlaylistPickerDialog(
    accent: Color,
    playlists: List<PlaylistItem>,
    onDismiss: () -> Unit,
    onPick: (PlaylistItem) -> Unit,
    onCreateNew: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text("Pilih Playlist", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                MenuActionRow(Icons.Outlined.Add, "Buat Playlist Baru", onCreateNew, tint = accent)
                if (playlists.isNotEmpty()) HorizontalDivider(color = DividerSubtle)
                playlists.forEach { pl ->
                    MenuActionRow(Icons.Filled.QueueMusic, "${pl.name} (${pl.tracks.size})", { onPick(pl) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Batal", color = TextMuted) } }
    )
}

@Composable
private fun EqualizerDialog(
    accent: Color,
    enabled: Boolean,
    preset: Int,
    bass: Int,
    onApply: (Boolean, Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var en by remember { mutableStateOf(enabled) }
    var p by remember { mutableIntStateOf(preset) }
    var b by remember { mutableFloatStateOf(bass.toFloat()) }
    val presetNames = listOf("Flat", "Bass", "Pop", "Rock", "Vocal", "EDM")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Equalizer & Bass", color = TextPrimary, fontWeight = FontWeight.Bold)
                Switch(checked = en, onCheckedChange = { en = it; onApply(en, p, b.toInt()) })
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Preset Suara", color = TextMuted, fontSize = 12.sp)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presetNames.forEachIndexed { idx, name ->
                        val sel = p == idx
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) accent else CardElevated).clickable { p = idx; onApply(en, p, b.toInt()) }.padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(name, color = if (sel) OledBlack else TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                Text("Bass Boost: ${(b / 10).toInt()}%", color = TextPrimary, fontSize = 13.sp)
                Slider(
                    value = b,
                    onValueChange = { b = it },
                    onValueChangeFinished = { onApply(en, p, b.toInt()) },
                    valueRange = 0f..1000f,
                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                )
            }
        },
        confirmButton = {
            Button(onClick = { onApply(en, p, b.toInt()); onDismiss() }, colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = OledBlack), shape = RoundedCornerShape(50)) {
                Text("Selesai", fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun SleepTimerDialog(accent: Color, remainingSec: Int, onSelectMinutes: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text("Sleep Timer", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                if (remainingSec > 0) {
                    Text("Aktif: sisa ${formatSec(remainingSec)}", color = accent, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
                }
                listOf(0 to "Matikan Timer", 15 to "15 menit", 30 to "30 menit", 45 to "45 menit", 60 to "60 menit").forEach { (mins, label) ->
                    MenuActionRow(Icons.Outlined.Bedtime, label, { onSelectMinutes(mins) }, tint = if (mins == 0) TextMuted else TextPrimary)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup", color = TextMuted) } }
    )
}

@Composable
private fun TextInputDialog(
    accent: Color,
    title: String,
    label: String,
    initial: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text(title, color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = { OutlinedTextField(value = value, onValueChange = { value = it }, label = { Text(label) }, singleLine = true) },
        confirmButton = {
            Button(onClick = { onConfirm(value) }, colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = OledBlack), shape = RoundedCornerShape(50)) {
                Text(confirmText, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = TextMuted) } }
    )
}

@Composable
private fun AddStreamDialog(accent: Color, onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text("Tambah Stream URL", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nama Radio / Stream") }, singleLine = true)
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("https://...") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = { onAdd(title, url) }, colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = OledBlack), shape = RoundedCornerShape(50)) {
                Text("Putar", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = TextMuted) } }
    )
}

@Composable
private fun QueueManagerDialog(
    accent: Color,
    queue: List<TrackItem>,
    currentIndex: Int,
    autoplayRadio: Boolean,
    onToggleAutoplay: (Boolean) -> Unit,
    onJump: (Int) -> Unit,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit,
    onRemove: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Antrean (${queue.size})", color = TextPrimary, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Radio", color = TextMuted, fontSize = 11.sp)
                    Spacer(Modifier.width(4.dp))
                    Switch(checked = autoplayRadio, onCheckedChange = onToggleAutoplay)
                }
            }
        },
        text = {
            if (queue.isEmpty()) {
                Text("Antrean kosong.", color = TextMuted)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    itemsIndexed(queue) { idx, t ->
                        val active = idx == currentIndex
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onJump(idx) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(t.title, color = if (active) accent else TextPrimary, fontSize = 13.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist, color = TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onMoveUp(idx) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Naik", tint = TextMuted)
                            }
                            IconButton(onClick = { onMoveDown(idx) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Turun", tint = TextMuted)
                            }
                            IconButton(onClick = { onRemove(idx) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Filled.Close, contentDescription = "Hapus", tint = TextMuted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Tutup", color = accent) } }
    )
}

@Composable
private fun SettingsDialog(
    accent: Color,
    apiBase: String,
    blockedCsv: String,
    audioQuality: String,
    accentHex: String,
    autoplayRadio: Boolean,
    islandEnabled: Boolean,
    engineInfo: String,
    onToggleAutoplay: (Boolean) -> Unit,
    onToggleIsland: (Boolean) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String) -> Unit
) {
    var api by remember { mutableStateOf(apiBase) }
    var blocked by remember { mutableStateOf(blockedCsv) }
    var quality by remember { mutableStateOf(audioQuality) }
    var pickedHex by remember { mutableStateOf(accentHex) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text("Pengaturan DedRust", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.heightIn(max = 420.dp)) {
                Text(engineInfo, color = accent, fontSize = 11.sp)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Dynamic Island Overlay", color = TextPrimary, fontSize = 13.sp)
                    Switch(checked = islandEnabled, onCheckedChange = onToggleIsland)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Autoplay Radio", color = TextPrimary, fontSize = 13.sp)
                    Switch(checked = autoplayRadio, onCheckedChange = onToggleAutoplay)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onExportBackup, modifier = Modifier.weight(1f)) {
                        Text("Backup", fontSize = 11.sp, color = accent)
                    }
                    OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f)) {
                        Text("Restore", fontSize = 11.sp, color = TextPrimary)
                    }
                }
                Text("Warna Tema OLED", color = TextMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AccentOptions.forEach { opt ->
                        val sel = pickedHex.equals(opt.hex, true)
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(opt.color)
                                .border(if (sel) 2.5.dp else 0.dp, Color.White, CircleShape)
                                .clickable { pickedHex = opt.hex }
                        )
                    }
                }
                Text("Kualitas Audio", color = TextMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("HIGH", "MEDIUM", "LOW").forEach { q ->
                        val sel = quality == q
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (sel) accent else CardElevated).clickable { quality = q }.padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text(q, color = if (sel) OledBlack else TextPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                OutlinedTextField(value = blocked, onValueChange = { blocked = it }, label = { Text("Artis Diblokir (koma)") })
                OutlinedTextField(value = api, onValueChange = { api = it }, label = { Text("Piped API Fallback") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(onClick = { onSave(api, blocked, quality, pickedHex) }, colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = OledBlack), shape = RoundedCornerShape(50)) {
                Text("Simpan", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Tutup", color = TextMuted) } }
    )
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0L)
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}

private fun formatSec(sec: Int): String {
    val s = sec.coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}
