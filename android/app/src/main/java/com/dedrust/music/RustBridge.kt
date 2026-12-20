package com.dedrust.music

import org.json.JSONArray
import org.json.JSONObject

data class TrackItem(
    val id: String,
    val title: String,
    val artist: String,
    val uri: String = "",
    val thumbnail: String = "",
    val durationMs: Long = 0L,
    val source: String = "LOCAL", // LOCAL | STREAM | ONLINE
    val format: String = ""
)

data class StreamCheckResult(
    val ok: Boolean,
    val normalizedUrl: String,
    val error: String?
)

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class LyricsData(
    val ok: Boolean,
    val synced: Boolean,
    val lines: List<LyricLine>
)

data class DownloadOutcome(
    val ok: Boolean,
    val path: String,
    val bytes: Long,
    val error: String?
)

object RustBridge {
    init {
        System.loadLibrary("dedrust_core")
    }

    external fun engineVersion(): String
    private external fun scanLocalFolder(folderPath: String): String
    private external fun validateStreamUrl(rawUrl: String): String
    private external fun searchOnlineTracks(query: String, apiBase: String): String
    private external fun resolveOnlineStreamUrl(videoId: String, apiBase: String): String
    private external fun fetchLyrics(title: String, artist: String): String
    private external fun downloadAudioFile(url: String, destPath: String): String
    private external fun isBlockedArtist(artist: String, title: String, blocklistCsv: String): String

    fun scanLocal(folderPath: String): List<TrackItem> {
        val raw = scanLocalFolder(folderPath)
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    TrackItem(
                        id = o.optString("id"),
                        title = o.optString("title", "Unknown Title"),
                        artist = o.optString("artist", "Local Audio"),
                        uri = o.optString("uri"),
                        durationMs = o.optLong("duration_ms", 0L),
                        source = o.optString("source", "LOCAL"),
                        format = o.optString("format", "")
                    )
                )
            }
        }
    }

    fun checkStreamUrl(rawUrl: String): StreamCheckResult {
        val o = JSONObject(validateStreamUrl(rawUrl))
        return StreamCheckResult(
            ok = o.optBoolean("ok", false),
            normalizedUrl = o.optString("normalized_url", ""),
            error = if (o.isNull("error")) null else o.optString("error")
        )
    }

    fun searchOnline(query: String, apiBase: String): List<TrackItem> {
        val raw = searchOnlineTracks(query, apiBase)
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    TrackItem(
                        id = o.optString("id"),
                        title = o.optString("title", "Untitled"),
                        artist = o.optString("artist", "Online Audio"),
                        thumbnail = o.optString("thumbnail", ""),
                        durationMs = o.optLong("duration_ms", 0L),
                        source = "ONLINE",
                        format = "OPUS"
                    )
                )
            }
        }
    }

    fun resolveOnlineUrl(videoId: String, apiBase: String): String {
        return resolveOnlineStreamUrl(videoId, apiBase)
    }

    fun getLyrics(title: String, artist: String): LyricsData {
        val o = JSONObject(fetchLyrics(title, artist))
        val arr = o.optJSONArray("lines") ?: JSONArray()
        val lines = buildList {
            for (i in 0 until arr.length()) {
                val item = arr.getJSONObject(i)
                add(LyricLine(item.optLong("time_ms", 0L), item.optString("text", "")))
            }
        }
        return LyricsData(
            ok = o.optBoolean("ok", false),
            synced = o.optBoolean("synced", false),
            lines = lines
        )
    }

    fun download(url: String, destPath: String): DownloadOutcome {
        val o = JSONObject(downloadAudioFile(url, destPath))
        return DownloadOutcome(
            ok = o.optBoolean("ok", false),
            path = o.optString("path", ""),
            bytes = o.optLong("bytes", 0L),
            error = if (o.isNull("error")) null else o.optString("error")
        )
    }

    fun isBlocked(artist: String, title: String, blocklistCsv: String): Boolean {
        return isBlockedArtist(artist, title, blocklistCsv) == "true"
    }
}
