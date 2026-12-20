package com.dedrust.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.dedrust.music.LyricsData
import com.dedrust.music.MusicViewModel
import com.dedrust.music.TrackItem
import java.util.Calendar
import kotlin.math.abs

@Composable
fun DedrustApp(vm: MusicViewModel, onRequestAudioPermission: () -> Unit) {
    val state by vm.state.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var activeFilter by remember { mutableStateOf("Semua") }
    var showStreamDialog by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showNowPlaying by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(OledBlack)) {
        Scaffold(
            containerColor = OledBlack,
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, OledBlack.copy(alpha = 0.96f), OledBlack)
                            )
                        )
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
                                onClick = { selectedTab = idx },
                                icon = {
                                    Icon(
                                        imageVector = if (isSelected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(OledBlack)
                    .padding(padding)
            ) {
                if (state.isLoading) {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(2.dp),
                        color = AccentGreen,
                        trackColor = CardDark
                    )
                }

                when (selectedTab) {
                    0 -> HomeTab(
                        localTracks = state.localTracks,
                        streamTracks = state.streamTracks,
                        favoriteTracks = state.favoriteTracks,
                        onlineResults = state.onlineResults,
                        currentTrack = state.currentTrack,
                        activeFilter = activeFilter,
                        statusMessage = state.statusMessage,
                        onFilterChange = { activeFilter = it },
                        onScanLocal = {
                            onRequestAudioPermission()
                            vm.scanDefaultMusicFolder()
                        },
                        onAddStream = { showStreamDialog = true },
                        onOpenSettings = { showSettingsDialog = true },
                        onPlay = { track, list -> vm.playFromList(track, list) },
                        onGoSearch = { selectedTab = 1 }
                    )
                    1 -> SearchTab(
                        results = state.onlineResults,
                        currentTrack = state.currentTrack,
                        statusMessage = state.statusMessage,
                        onSearch = { vm.searchOnline(it) },
                        onDownload = { vm.downloadTrack(it) },
                        onPlay = { track, list -> vm.playFromList(track, list) }
                    )
                    2 -> LibraryTab(
                        favoriteTracks = state.favoriteTracks,
                        localTracks = state.localTracks,
                        streamTracks = state.streamTracks,
                        currentTrack = state.currentTrack,
                        engineInfo = state.engineInfo,
                        onScanLocal = {
                            onRequestAudioPermission()
                            vm.scanDefaultMusicFolder()
                        },
                        onAddStream = { showStreamDialog = true },
                        onOpenSettings = { showSettingsDialog = true },
                        onPlay = { track, list -> vm.playFromList(track, list) }
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showNowPlaying && state.currentTrack != null,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
        ) {
            state.currentTrack?.let { current ->
                NowPlayingScreen(
                    track = current,
                    isFavorite = state.favoriteIds.contains(current.id),
                    isPlaying = state.isPlaying,
                    isShuffle = state.isShuffle,
                    isRepeatOne = state.isRepeatOne,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    lyrics = state.lyrics,
                    isLyricsLoading = state.isLyricsLoading,
                    onToggleFav = { vm.toggleFavorite(current) },
                    onDownload = { vm.downloadTrack(current) },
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

    if (showStreamDialog) {
        AddStreamDialog(
            onDismiss = { showStreamDialog = false },
            onAdd = { title, url ->
                vm.addDirectStream(title, url)
                showStreamDialog = false
            }
        )
    }

    if (showSettingsDialog) {
        SettingsDialog(
            apiBase = state.apiBase,
            blockedCsv = state.blockedArtistsCsv,
            engineInfo = state.engineInfo,
            onDismiss = { showSettingsDialog = false },
            onSave = { api, blk ->
                vm.updateSettings(api, blk)
                showSettingsDialog = false
            }
        )
    }
}

@Composable
private fun HomeTab(
    localTracks: List<TrackItem>,
    streamTracks: List<TrackItem>,
    favoriteTracks: List<TrackItem>,
    onlineResults: List<TrackItem>,
    currentTrack: TrackItem?,
    activeFilter: String,
    statusMessage: String?,
    onFilterChange: (String) -> Unit,
    onScanLocal: () -> Unit,
    onAddStream: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlay: (TrackItem, List<TrackItem>) -> Unit,
    onGoSearch: () -> Unit
) {
    val allCombined = when (activeFilter) {
        "Lokal" -> localTracks
        "Favorit" -> favoriteTracks
        "Stream" -> streamTracks
        "Online" -> onlineResults
        else -> (favoriteTracks + streamTracks + localTracks + onlineResults).distinctBy { it.id }
    }
    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 4..10 -> "Selamat pagi"
            in 11..14 -> "Selamat siang"
            in 15..18 -> "Selamat sore"
            else -> "Selamat malam"
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(AccentGreen),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("D", color = OledBlack, fontWeight = FontWeight.Black, fontSize = 16.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = greeting,
                        color = TextPrimary,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onAddStream) {
                        Icon(Icons.Outlined.AddLink, contentDescription = "Stream URL", tint = TextPrimary)
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Pengaturan", tint = TextPrimary)
                    }
                }
            }
        }

        // Filter Chips
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Semua", "Favorit", "Lokal", "Stream", "Online").forEach { chip ->
                    val selected = activeFilter == chip
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (selected) AccentGreen else CardElevated)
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

        // Speed Dial 2x3 Grid (Spotify/dedmusic style)
        if (allCombined.isNotEmpty()) {
            val quickItems = allCombined.take(6)
            item {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickItems.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            pair.forEach { track ->
                                QuickGridTile(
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
                Spacer(Modifier.height(24.dp))
            }
        }

        // Empty state
        if (allCombined.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MusicNote,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = statusMessage ?: "Belum ada lagu di filter ini",
                        color = TextMuted,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = when (activeFilter) {
                            "Stream" -> onAddStream
                            "Online" -> onGoSearch
                            else -> onScanLocal
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OledBlack),
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = when (activeFilter) {
                                "Stream" -> "Tambah URL"
                                "Online" -> "Cari Online"
                                else -> "Pindai Lokal"
                            },
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Putar Cepat horizontal carousel
        if (localTracks.isNotEmpty() && (activeFilter == "Semua" || activeFilter == "Lokal")) {
            item {
                Text(
                    text = "Putar Cepat",
                    color = TextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    items(localTracks.take(10)) { track ->
                        SquareTrackCard(
                            track = track,
                            onClick = { onPlay(track, localTracks) }
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
            }
        }

        // Full Track List
        if (allCombined.isNotEmpty()) {
            item {
                Text(
                    text = when (activeFilter) {
                        "Favorit" -> "Lagu Favorit"
                        "Stream" -> "Stream & Radio"
                        "Online" -> "Hasil Online"
                        "Lokal" -> "Semua Lagu Lokal"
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
                    track = track,
                    isActive = currentTrack?.id == track.id,
                    onClick = { onPlay(track, allCombined) }
                )
            }
        }
    }
}

@Composable
private fun SearchTab(
    results: List<TrackItem>,
    currentTrack: TrackItem?,
    statusMessage: String?,
    onSearch: (String) -> Unit,
    onDownload: (TrackItem) -> Unit,
    onPlay: (TrackItem, List<TrackItem>) -> Unit
) {
    var query by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Cari",
            color = TextPrimary,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )

        TextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Lagu, artis, atau album apa?", color = OledBlack.copy(alpha = 0.65f)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = OledBlack) },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Hapus", tint = OledBlack)
                    }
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
            Text(
                text = it,
                color = TextMuted,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }

        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(results) { track ->
                TrackListRow(
                    track = track,
                    isActive = currentTrack?.id == track.id,
                    onDownload = { onDownload(track) },
                    onClick = { onPlay(track, results) }
                )
            }
        }
    }
}

@Composable
private fun LibraryTab(
    favoriteTracks: List<TrackItem>,
    localTracks: List<TrackItem>,
    streamTracks: List<TrackItem>,
    currentTrack: TrackItem?,
    engineInfo: String,
    onScanLocal: () -> Unit,
    onAddStream: () -> Unit,
    onOpenSettings: () -> Unit,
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
                    IconButton(onClick = onAddStream) {
                        Icon(Icons.Outlined.AddLink, contentDescription = "Tambah Stream", tint = TextPrimary)
                    }
                    IconButton(onClick = onScanLocal) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Pindai", tint = TextPrimary)
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Pengaturan", tint = TextPrimary)
                    }
                }
            }
            Text(
                text = "$engineInfo",
                color = AccentGreen,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Text(
                text = "${favoriteTracks.size} favorit  •  ${localTracks.size} lokal  •  ${streamTracks.size} stream",
                color = TextMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = DividerSubtle)
        }
        if (favoriteTracks.isNotEmpty()) {
            item {
                Text(
                    "Favorit Disimpan",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            items(favoriteTracks) { TrackListRow(it, currentTrack?.id == it.id) { onPlay(it, favoriteTracks) } }
        }
        if (streamTracks.isNotEmpty()) {
            item {
                Text(
                    "Stream URL & Radio",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                )
            }
            items(streamTracks) { TrackListRow(it, currentTrack?.id == it.id) { onPlay(it, streamTracks) } }
        }
        item {
            Text(
                "Musik Lokal",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
        items(localTracks) { TrackListRow(it, currentTrack?.id == it.id) { onPlay(it, localTracks) } }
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
            modifier = Modifier
                .size(size)
                .clip(RoundedCornerShape(cornerRadius))
                .background(Brush.linearGradient(listOf(pair.first, pair.second))),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = letter,
                color = Color.White.copy(alpha = 0.92f),
                fontWeight = FontWeight.Black,
                fontSize = (size.value * 0.4f).sp
            )
        }
    }
}

@Composable
private fun QuickGridTile(
    track: TrackItem,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(CardElevated.copy(alpha = 0.85f))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArtwork(track, size = 58.dp, cornerRadius = 0.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = track.title,
            color = if (isActive) AccentGreen else TextPrimary,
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
    Column(
        modifier = Modifier
            .width(136.dp)
            .clickable(onClick = onClick)
    ) {
        TrackArtwork(track, size = 136.dp, cornerRadius = 8.dp)
        Spacer(Modifier.height(8.dp))
        Text(
            text = track.title,
            color = TextPrimary,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            lineHeight = 16.sp,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = listOfNotNull(track.artist, track.format.takeIf { it.isNotBlank() }).joinToString(" • "),
            color = TextMuted,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TrackListRow(
    track: TrackItem,
    isActive: Boolean,
    onDownload: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TrackArtwork(track, size = 50.dp, cornerRadius = 6.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = if (isActive) AccentGreen else TextPrimary,
                fontSize = 15.sp,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = listOfNotNull(
                    track.format.takeIf { it.isNotBlank() },
                    track.artist,
                    if (track.durationMs > 0) formatMs(track.durationMs) else null
                ).joinToString(" • "),
                color = TextMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (onDownload != null && track.source != "LOCAL") {
            IconButton(onClick = onDownload, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Outlined.Download, contentDescription = "Unduh", tint = TextMuted, modifier = Modifier.size(20.dp))
            }
        }
        Icon(
            imageVector = if (isActive) Icons.Filled.GraphicEq else Icons.Filled.MoreVert,
            contentDescription = null,
            tint = if (isActive) AccentGreen else TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun MiniPlayerBar(
    track: TrackItem,
    isPlaying: Boolean,
    progress: Float,
    onToggle: () -> Unit,
    onNext: () -> Unit,
    onClick: () -> Unit
) {
    val tint = ArtPalette[abs(track.title.hashCode()) % ArtPalette.size].first.copy(alpha = 0.94f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 7.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArtwork(track, size = 40.dp, cornerRadius = 6.dp)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onToggle, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = Color.White
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = Color.White)
            }
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = Color.White,
            trackColor = Color.White.copy(alpha = 0.25f)
        )
    }
}

@Composable
private fun NowPlayingScreen(
    track: TrackItem,
    isFavorite: Boolean,
    isPlaying: Boolean,
    isShuffle: Boolean,
    isRepeatOne: Boolean,
    positionMs: Long,
    durationMs: Long,
    lyrics: LyricsData?,
    isLyricsLoading: Boolean,
    onToggleFav: () -> Unit,
    onDownload: () -> Unit,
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
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(bgTop, OledBlack, OledBlack)))
            .systemBarsPadding()
            .padding(horizontal = 24.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Tutup", tint = Color.White, modifier = Modifier.size(30.dp))
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("SEDANG DIPUTAR", color = Color.White.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                Text(
                    text = listOfNotNull(track.source, track.format.takeIf { it.isNotBlank() }, "PCM 16-bit").joinToString(" • "),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            IconButton(onClick = { showLyrics = !showLyrics }) {
                Icon(
                    imageVector = Icons.Outlined.Lyrics,
                    contentDescription = "Lirik",
                    tint = if (showLyrics) AccentGreen else Color.White
                )
            }
        }

        if (showLyrics) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(16.dp)
            ) {
                when {
                    isLyricsLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = AccentGreen)
                    }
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
            TrackArtwork(track, size = 285.dp, cornerRadius = 12.dp)
            Spacer(Modifier.weight(1f))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = Color.White,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = track.artist,
                    color = TextMuted,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row {
                if (track.source != "LOCAL") {
                    IconButton(onClick = onDownload) {
                        Icon(Icons.Outlined.Download, contentDescription = "Unduh", tint = Color.White)
                    }
                }
                IconButton(onClick = onToggleFav) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = "Favorit",
                        tint = if (isFavorite) AccentGreen else Color.White
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        val maxDur = durationMs.coerceAtLeast(1L).toFloat()
        Slider(
            value = positionMs.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat(),
            onValueChange = { onSeek(it.toLong()) },
            valueRange = 0f..maxDur,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
            )
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatMs(positionMs), color = TextMuted, fontSize = 11.sp)
            Text(formatMs(durationMs), color = TextMuted, fontSize = 11.sp)
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onShuffle) {
                Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle", tint = if (isShuffle) AccentGreen else TextMuted)
            }
            IconButton(onClick = onPrev, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.SkipPrevious, contentDescription = "Prev", tint = Color.White, modifier = Modifier.size(38.dp))
            }
            IconButton(
                onClick = onToggle,
                modifier = Modifier.size(68.dp).clip(CircleShape).background(Color.White)
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = OledBlack,
                    modifier = Modifier.size(36.dp)
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(38.dp))
            }
            IconButton(onClick = onRepeat) {
                Icon(
                    imageVector = if (isRepeatOne) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    contentDescription = "Repeat",
                    tint = if (isRepeatOne) AccentGreen else TextMuted
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AddStreamDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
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
            Button(
                onClick = { onAdd(title, url) },
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OledBlack),
                shape = RoundedCornerShape(50)
            ) { Text("Putar", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = TextMuted) }
        }
    )
}

@Composable
private fun SettingsDialog(
    apiBase: String,
    blockedCsv: String,
    engineInfo: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var api by remember { mutableStateOf(apiBase) }
    var blocked by remember { mutableStateOf(blockedCsv) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SurfaceDark,
        title = { Text("Pengaturan DedRust", color = TextPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(engineInfo, color = AccentGreen, fontSize = 12.sp)
                OutlinedTextField(
                    value = blocked,
                    onValueChange = { blocked = it },
                    label = { Text("Artis Diblokir (pisahkan koma)") },
                    singleLine = false
                )
                OutlinedTextField(
                    value = api,
                    onValueChange = { api = it },
                    label = { Text("Instance Piped API utama") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(api, blocked) },
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OledBlack),
                shape = RoundedCornerShape(50)
            ) { Text("Simpan", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tutup", color = TextMuted) }
        }
    )
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0L)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}
