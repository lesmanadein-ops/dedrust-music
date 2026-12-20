package com.dedrust.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.dedrust.music.MusicViewModel
import com.dedrust.music.TrackItem

@Composable
fun DedrustApp(vm: MusicViewModel, onRequestAudioPermission: () -> Unit) {
    val state by vm.state.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) }
    var showStreamDialog by remember { mutableStateOf(false) }
    var showNowPlaying by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = OledBlack,
        bottomBar = {
            Column(modifier = Modifier.background(OledBlack)) {
                state.currentTrack?.let { current ->
                    MiniPlayerBar(
                        track = current,
                        isPlaying = state.isPlaying,
                        onToggle = { vm.togglePlayPause() },
                        onClick = { showNowPlaying = true }
                    )
                }
                NavigationBar(containerColor = OledBlack, tonalElevation = 0.dp) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                        label = { Text("Home") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AccentGreen,
                            selectedTextColor = TextPrimary,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted,
                            indicatorColor = CardElevated
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.Search, contentDescription = "Cari") },
                        label = { Text("Cari") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AccentGreen,
                            selectedTextColor = TextPrimary,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted,
                            indicatorColor = CardElevated
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.LibraryMusic, contentDescription = "Koleksi") },
                        label = { Text("Koleksi") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = AccentGreen,
                            selectedTextColor = TextPrimary,
                            unselectedIconColor = TextMuted,
                            unselectedTextColor = TextMuted,
                            indicatorColor = CardElevated
                        )
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(OledBlack)
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "DedRust",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                FilledTonalIconButton(
                    onClick = { showStreamDialog = true },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = CardElevated)
                ) {
                    Icon(Icons.Default.AddLink, contentDescription = "Tambah Stream", tint = AccentGreen)
                }
            }

            if (state.isLoading) {
                Spacer(modifier = Modifier.height(8.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
                    color = AccentGreen,
                    trackColor = CardElevated
                )
            }

            state.statusMessage?.let { msg ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(msg, style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }

            Spacer(modifier = Modifier.height(12.dp))

            when (selectedTab) {
                0 -> HomeTab(
                    localTracks = state.localTracks,
                    streamTracks = state.streamTracks,
                    engineInfo = state.engineInfo,
                    onScanLocal = {
                        onRequestAudioPermission()
                        vm.scanDefaultMusicFolder()
                    },
                    onAddStream = { showStreamDialog = true },
                    onPlay = { vm.playTrack(it) }
                )
                1 -> SearchTab(
                    results = state.onlineResults,
                    apiBase = state.apiBase,
                    onApiChange = { vm.updateApiBase(it) },
                    onSearch = { vm.searchOnline(it) },
                    onPlay = { vm.playTrack(it) }
                )
                2 -> LibraryTab(
                    localTracks = state.localTracks,
                    streamTracks = state.streamTracks,
                    onScanLocal = {
                        onRequestAudioPermission()
                        vm.scanDefaultMusicFolder()
                    },
                    onPlay = { vm.playTrack(it) }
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

    if (showNowPlaying && state.currentTrack != null) {
        NowPlayingDialog(
            track = state.currentTrack!!,
            isPlaying = state.isPlaying,
            positionMs = state.positionMs,
            durationMs = state.durationMs,
            onToggle = { vm.togglePlayPause() },
            onSeek = { vm.seekTo(it) },
            onDismiss = { showNowPlaying = false }
        )
    }
}

@Composable
private fun HomeTab(
    localTracks: List<TrackItem>,
    streamTracks: List<TrackItem>,
    engineInfo: String,
    onScanLocal: () -> Unit,
    onAddStream: () -> Unit,
    onPlay: (TrackItem) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                QuickCard(
                    modifier = Modifier.weight(1f),
                    title = "Scan Musik Lokal",
                    subtitle = "${localTracks.size} lagu",
                    onClick = onScanLocal
                )
                QuickCard(
                    modifier = Modifier.weight(1f),
                    title = "Stream URL",
                    subtitle = "${streamTracks.size} tersimpan",
                    onClick = onAddStream
                )
            }
        }
        item {
            Text(
                text = engineInfo,
                style = MaterialTheme.typography.labelSmall,
                color = AccentGreen,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        if (streamTracks.isNotEmpty()) {
            item { SectionTitle("Stream & Radio") }
            items(streamTracks) { track -> TrackRow(track, onClick = { onPlay(track) }) }
        }
        if (localTracks.isNotEmpty()) {
            item { SectionTitle("Baru Dipindai") }
            items(localTracks.take(15)) { track -> TrackRow(track, onClick = { onPlay(track) }) }
        }
    }
}

@Composable
private fun SearchTab(
    results: List<TrackItem>,
    apiBase: String,
    onApiChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onPlay: (TrackItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var showApi by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Cari lagu atau artis...", color = TextMuted) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            trailingIcon = {
                IconButton(onClick = { onSearch(query) }) {
                    Icon(Icons.Default.Search, contentDescription = "Cari", tint = AccentGreen)
                }
            },
            shape = RoundedCornerShape(14.dp)
        )
        TextButton(onClick = { showApi = !showApi }) {
            Text(if (showApi) "Sembunyikan API instance" else "Atur instance API online", color = TextMuted)
        }
        if (showApi) {
            OutlinedTextField(
                value = apiBase,
                onValueChange = onApiChange,
                label = { Text("Piped API URL") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results) { track -> TrackRow(track, onClick = { onPlay(track) }) }
        }
    }
}

@Composable
private fun LibraryTab(
    localTracks: List<TrackItem>,
    streamTracks: List<TrackItem>,
    onScanLocal: () -> Unit,
    onPlay: (TrackItem) -> Unit
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Button(
                onClick = onScanLocal,
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OledBlack),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Pindai Ulang Folder Music & Download", fontWeight = FontWeight.SemiBold)
            }
        }
        if (streamTracks.isNotEmpty()) {
            item { SectionTitle("Stream URL (${streamTracks.size})") }
            items(streamTracks) { TrackRow(it, onClick = { onPlay(it) }) }
        }
        item { SectionTitle("Lagu Lokal (${localTracks.size})") }
        items(localTracks) { TrackRow(it, onClick = { onPlay(it) }) }
    }
}

@Composable
private fun QuickCard(modifier: Modifier, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        color = CardDark,
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, color = TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(subtitle, color = TextMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = TextPrimary,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
    )
}

@Composable
private fun TrackRow(track: TrackItem, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        color = CardDark,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (track.thumbnail.isNotBlank()) {
                AsyncImage(
                    model = track.thumbnail,
                    contentDescription = null,
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp))
                )
            } else {
                Box(
                    modifier = Modifier.size(46.dp).clip(RoundedCornerShape(8.dp)).background(CardElevated),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = AccentGreen)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = TextPrimary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = listOfNotNull(track.artist, track.format.takeIf { it.isNotBlank() }, track.source).joinToString(" • "),
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(Icons.Default.PlayArrow, contentDescription = "Putar", tint = TextMuted)
        }
    }
}

@Composable
private fun MiniPlayerBar(track: TrackItem, isPlaying: Boolean, onToggle: () -> Unit, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).clickable(onClick = onClick),
        color = CardElevated,
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, color = TextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, color = TextMuted, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggle) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = "Play/Pause",
                    tint = AccentGreen
                )
            }
        }
    }
}

@Composable
private fun AddStreamDialog(onDismiss: () -> Unit, onAdd: (String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        title = { Text("Tambah Stream URL", color = TextPrimary) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Nama Radio / Stream") }, singleLine = true)
                OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("https://...") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(title, url) },
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OledBlack)
            ) { Text("Putar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal", color = TextMuted) }
        }
    )
}

@Composable
private fun NowPlayingDialog(
    track: TrackItem,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onToggle: () -> Unit,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = OledBlack,
        title = { Text(track.title, color = TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (track.thumbnail.isNotBlank()) {
                    AsyncImage(
                        model = track.thumbnail,
                        contentDescription = null,
                        modifier = Modifier.size(180.dp).clip(RoundedCornerShape(16.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier.size(160.dp).clip(RoundedCornerShape(16.dp)).background(CardElevated),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(56.dp))
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(track.artist, color = TextMuted)
                Spacer(Modifier.height(10.dp))
                val maxDur = durationMs.coerceAtLeast(1L).toFloat()
                Slider(
                    value = positionMs.coerceIn(0L, durationMs.coerceAtLeast(1L)).toFloat(),
                    onValueChange = { onSeek(it.toLong()) },
                    valueRange = 0f..maxDur,
                    colors = SliderDefaults.colors(thumbColor = AccentGreen, activeTrackColor = AccentGreen)
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatMs(positionMs), color = TextMuted, style = MaterialTheme.typography.labelSmall)
                    Text(formatMs(durationMs), color = TextMuted, style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(10.dp))
                IconButton(
                    onClick = onToggle,
                    modifier = Modifier.size(64.dp).clip(CircleShape).background(AccentGreen)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = OledBlack,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Tutup", color = AccentGreen) }
        }
    )
}

private fun formatMs(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0L)
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}
