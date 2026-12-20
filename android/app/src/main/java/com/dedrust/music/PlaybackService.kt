package com.dedrust.music

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import java.io.IOException

object AudioFxManager {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var sessionId: Int = 0

    var enabled: Boolean = false
    var presetIndex: Int = 0
    var bassStrength: Int = 0

    private val presetCurves = listOf(
        intArrayOf(0, 0, 0, 0, 0),
        intArrayOf(6, 4, 0, 0, 2),
        intArrayOf(-1, 2, 4, 2, -1),
        intArrayOf(5, 2, -1, 3, 5),
        intArrayOf(-2, 0, 4, 4, 1),
        intArrayOf(6, 3, -1, 2, 5)
    )

    fun attach(newSessionId: Int) {
        if (newSessionId <= 0 || newSessionId == sessionId) return
        release()
        sessionId = newSessionId
        runCatching {
            equalizer = Equalizer(0, newSessionId).apply { this.enabled = this@AudioFxManager.enabled }
            bassBoost = BassBoost(0, newSessionId).apply { this.enabled = this@AudioFxManager.enabled }
            applySettings()
        }
    }

    fun update(isEnabled: Boolean, preset: Int, bass: Int) {
        enabled = isEnabled
        presetIndex = preset.coerceIn(0, presetCurves.lastIndex)
        bassStrength = bass.coerceIn(0, 1000)
        applySettings()
    }

    private fun applySettings() {
        runCatching {
            equalizer?.let { eq ->
                eq.enabled = enabled
                if (enabled) {
                    val range = eq.bandLevelRange
                    val minLv = range[0].toInt()
                    val maxLv = range[1].toInt()
                    val curve = presetCurves[presetIndex]
                    val bands = eq.numberOfBands.toInt()
                    for (b in 0 until bands) {
                        val curveIdx = (b * curve.size / bands.coerceAtLeast(1)).coerceIn(0, curve.lastIndex)
                        val targetMb = (curve[curveIdx] * 100).coerceIn(minLv, maxLv)
                        eq.setBandLevel(b.toShort(), targetMb.toShort())
                    }
                }
            }
            bassBoost?.let { bb ->
                bb.enabled = enabled && bassStrength > 0
                if (bb.strengthSupported) {
                    bb.setStrength(bassStrength.toShort())
                }
            }
        }
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
        sessionId = 0
    }
}

/**
 * Transparent sequential Range-chunked DataSource for googlevideo.com streams.
 * Requests bounded 2 MB slices via HTTP Range headers (avoiding HTTP 403)
 * and seamlessly advances to the next slice until real EOF / total length.
 */
private class ChunkedRangeDataSource(
    private val upstreamFactory: HttpDataSource.Factory,
    private val chunkSizeBytes: Long = 2L * 1024L * 1024L
) : DataSource {

    private var activeSource: HttpDataSource? = null
    private var baseDataSpec: DataSpec? = null
    private var currentPos: Long = 0L
    private var bytesRemainingTotal: Long = C.LENGTH_UNSET.toLong()
    private var totalKnownLength: Long = C.LENGTH_UNSET.toLong()
    private var currentChunkRemaining: Long = 0L
    private var transferListeners = mutableListOf<TransferListener>()
    private var openedUri: Uri? = null

    override fun addTransferListener(transferListener: TransferListener) {
        transferListeners.add(transferListener)
        activeSource?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        baseDataSpec = dataSpec
        openedUri = dataSpec.uri
        currentPos = dataSpec.position
        bytesRemainingTotal = dataSpec.length
        totalKnownLength = C.LENGTH_UNSET.toLong()
        return openNextChunk(isInitial = true)
    }

    private fun openNextChunk(isInitial: Boolean): Long {
        closeActive()
        val spec = baseDataSpec ?: throw IOException("DataSpec is null")

        val requestedLen = when {
            bytesRemainingTotal != C.LENGTH_UNSET.toLong() -> minOf(bytesRemainingTotal, chunkSizeBytes)
            totalKnownLength != C.LENGTH_UNSET.toLong() -> {
                val left = totalKnownLength - currentPos
                if (left <= 0L) return 0L
                minOf(left, chunkSizeBytes)
            }
            else -> chunkSizeBytes
        }

        val chunkSpec = spec.buildUpon()
            .setPosition(currentPos)
            .setLength(requestedLen)
            .build()

        val http = upstreamFactory.createDataSource()
        for (l in transferListeners) {
            http.addTransferListener(l)
        }
        val openedLen = http.open(chunkSpec)
        activeSource = http
        currentChunkRemaining = openedLen

        // Parse real total file length from Content-Range: bytes start-end/TOTAL
        val contentRange = http.responseHeaders["Content-Range"]?.firstOrNull()
            ?: http.responseHeaders["content-range"]?.firstOrNull()
        if (contentRange != null) {
            val slash = contentRange.lastIndexOf('/')
            if (slash in 1 until contentRange.length - 1) {
                val totalStr = contentRange.substring(slash + 1).trim()
                totalStr.toLongOrNull()?.let { parsed ->
                    if (parsed > 0L) totalKnownLength = parsed
                }
            }
        }

        if (isInitial) {
            return when {
                bytesRemainingTotal != C.LENGTH_UNSET.toLong() -> bytesRemainingTotal
                totalKnownLength != C.LENGTH_UNSET.toLong() -> (totalKnownLength - currentPos).coerceAtLeast(0L)
                else -> C.LENGTH_UNSET.toLong()
            }
        }
        return openedLen
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemainingTotal == 0L) return C.RESULT_END_OF_INPUT
        if (totalKnownLength != C.LENGTH_UNSET.toLong() && currentPos >= totalKnownLength) {
            return C.RESULT_END_OF_INPUT
        }

        while (true) {
            val src = activeSource ?: run {
                val nextLen = openNextChunk(isInitial = false)
                if (nextLen == 0L) return C.RESULT_END_OF_INPUT
                activeSource ?: return C.RESULT_END_OF_INPUT
            }

            val read = src.read(buffer, offset, length)
            if (read != C.RESULT_END_OF_INPUT) {
                currentPos += read
                if (bytesRemainingTotal != C.LENGTH_UNSET.toLong()) {
                    bytesRemainingTotal = (bytesRemainingTotal - read).coerceAtLeast(0L)
                }
                if (currentChunkRemaining != C.LENGTH_UNSET.toLong()) {
                    currentChunkRemaining = (currentChunkRemaining - read).coerceAtLeast(0L)
                }
                return read
            }

            // Current chunk finished — check if we actually reached real EOF
            val reachedTotal = totalKnownLength != C.LENGTH_UNSET.toLong() && currentPos >= totalKnownLength
            val reachedRequested = bytesRemainingTotal == 0L
            if (reachedTotal || reachedRequested) {
                return C.RESULT_END_OF_INPUT
            }

            // Otherwise seamlessly open next 2 MB slice
            val nextLen = openNextChunk(isInitial = false)
            if (nextLen == 0L) {
                return C.RESULT_END_OF_INPUT
            }
        }
    }

    override fun getUri(): Uri? = activeSource?.uri ?: openedUri

    override fun getResponseHeaders(): Map<String, List<String>> =
        activeSource?.responseHeaders ?: emptyMap()

    private fun closeActive() {
        runCatching { activeSource?.close() }
        activeSource = null
    }

    override fun close() {
        closeActive()
        baseDataSpec = null
    }
}

private class SmartDataSourceFactory(
    private val context: android.content.Context,
    private val httpFactory: HttpDataSource.Factory
) : DataSource.Factory {
    private val defaultFactory = DefaultDataSource.Factory(context, httpFactory)

    override fun createDataSource(): DataSource {
        val delegate = defaultFactory.createDataSource()
        return object : DataSource {
            private var active: DataSource? = null
            private val listeners = mutableListOf<TransferListener>()

            override fun addTransferListener(transferListener: TransferListener) {
                listeners.add(transferListener)
                active?.addTransferListener(transferListener)
            }

            override fun open(dataSpec: DataSpec): Long {
                val isGoogleVideo = dataSpec.uri.host?.contains("googlevideo.com", ignoreCase = true) == true
                val chosen: DataSource = if (isGoogleVideo && dataSpec.length == C.LENGTH_UNSET.toLong()) {
                    ChunkedRangeDataSource(httpFactory)
                } else {
                    delegate
                }
                for (l in listeners) chosen.addTransferListener(l)
                active = chosen
                return chosen.open(dataSpec)
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                return active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT
            }

            override fun getUri(): Uri? = active?.uri

            override fun getResponseHeaders(): Map<String, List<String>> =
                active?.responseHeaders ?: emptyMap()

            override fun close() {
                runCatching { active?.close() }
                active = null
            }
        }
    }
}

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8000)
            .setReadTimeoutMs(15000)
            .setDefaultRequestProperties(
                mapOf(
                    "Accept" to "*/*",
                    "Connection" to "keep-alive"
                )
            )

        val smartFactory = SmartDataSourceFactory(this, httpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(smartFactory)

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioFxManager.attach(audioSessionId)
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e("DedRustPlayback", "Player error: ${error.errorCodeName} - ${error.message}", error)
            }
        })

        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        AudioFxManager.release()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }
}
