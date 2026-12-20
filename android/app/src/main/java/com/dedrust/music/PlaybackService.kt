package com.dedrust.music

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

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

class PlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(8000)
            .setReadTimeoutMs(12000)

        val dataSourceFactory = DefaultDataSource.Factory(this, httpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioFxManager.attach(audioSessionId)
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
