use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::fs;
use std::path::Path;
use std::time::Duration;
use url::Url;

const DEFAULT_PIPED_INSTANCES: &[&str] = &[
    "https://pipedapi.kavin.rocks",
    "https://api.piped.private.coffee",
    "https://pipedapi.tokhmi.xyz",
    "https://pipedapi.moomoo.me",
];

#[derive(Debug, Serialize)]
pub struct StreamValidation {
    pub ok: bool,
    pub normalized_url: String,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct OnlineTrack {
    pub id: String,
    pub title: String,
    pub artist: String,
    pub thumbnail: String,
    pub duration_ms: u64,
    pub source: String,
}

#[derive(Debug, Serialize)]
pub struct LyricLine {
    pub time_ms: u64,
    pub text: String,
}

#[derive(Debug, Serialize)]
pub struct LyricsResult {
    pub ok: bool,
    pub synced: bool,
    pub lines: Vec<LyricLine>,
}

#[derive(Debug, Serialize)]
pub struct DownloadResult {
    pub ok: bool,
    pub path: String,
    pub bytes: u64,
    pub error: Option<String>,
}

#[derive(Debug, Deserialize)]
struct PipedSearchResponse {
    items: Option<Vec<PipedItem>>,
}

#[derive(Debug, Deserialize)]
struct PipedItem {
    url: Option<String>,
    title: Option<String>,
    #[serde(rename = "uploaderName")]
    uploader_name: Option<String>,
    thumbnail: Option<String>,
    duration: Option<i64>,
    #[serde(rename = "type")]
    item_type: Option<String>,
}

#[derive(Debug, Deserialize)]
struct PipedStreamResponse {
    #[serde(rename = "audioStreams")]
    audio_streams: Option<Vec<PipedAudioStream>>,
}

#[derive(Debug, Deserialize)]
struct PipedAudioStream {
    url: Option<String>,
    bitrate: Option<u64>,
    #[serde(rename = "mimeType")]
    mime_type: Option<String>,
}

#[derive(Debug, Deserialize)]
struct LrcLibItem {
    #[serde(rename = "syncedLyrics")]
    synced_lyrics: Option<String>,
    #[serde(rename = "plainLyrics")]
    plain_lyrics: Option<String>,
}

fn http_client(timeout_secs: u64) -> Result<reqwest::Client, reqwest::Error> {
    reqwest::Client::builder()
        .timeout(Duration::from_secs(timeout_secs))
        .user_agent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36")
        .build()
}

pub fn validate_stream_url(raw: &str) -> StreamValidation {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return StreamValidation {
            ok: false,
            normalized_url: String::new(),
            error: Some("URL kosong".to_string()),
        };
    }

    match Url::parse(trimmed) {
        Ok(u) if u.scheme() == "http" || u.scheme() == "https" => StreamValidation {
            ok: true,
            normalized_url: u.to_string(),
            error: None,
        },
        Ok(_) => StreamValidation {
            ok: false,
            normalized_url: String::new(),
            error: Some("Gunakan URL http:// atau https://".to_string()),
        },
        Err(e) => StreamValidation {
            ok: false,
            normalized_url: String::new(),
            error: Some(format!("Format URL tidak valid: {}", e)),
        },
    }
}

// ---------------- HYBRID ONLINE ENGINE (InnerTube primary -> Piped fallback) ----------------

pub async fn search_online_hybrid(query: &str, preferred_base: &str) -> Vec<OnlineTrack> {
    let q = query.trim();
    if q.is_empty() {
        return Vec::new();
    }
    let innertube_items = search_innertube_music(q).await;
    if !innertube_items.is_empty() {
        return innertube_items;
    }
    search_piped_with_fallback(q, preferred_base).await
}

pub async fn resolve_audio_hybrid(video_id: &str, preferred_base: &str) -> Option<String> {
    let id = video_id.trim();
    if id.is_empty() {
        return None;
    }
    if let Some(url) = resolve_innertube_audio(id).await {
        return Some(url);
    }
    resolve_piped_audio_with_fallback(id, preferred_base).await
}

async fn search_innertube_music(query: &str) -> Vec<OnlineTrack> {
    let client = match http_client(10) {
        Ok(c) => c,
        Err(_) => return Vec::new(),
    };

    let body = json!({
        "context": {
            "client": {
                "clientName": "WEB_REMIX",
                "clientVersion": "1.20241120.01.00",
                "hl": "id",
                "gl": "ID"
            }
        },
        "query": query,
        "params": "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D"
    });

    let resp = match client
        .post("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")
        .header("Origin", "https://music.youtube.com")
        .header("Referer", "https://music.youtube.com/")
        .json(&body)
        .send()
        .await
    {
        Ok(r) if r.status().is_success() => r,
        _ => return Vec::new(),
    };

    let root: Value = match resp.json().await {
        Ok(v) => v,
        Err(_) => return Vec::new(),
    };

    let mut out = Vec::new();
    let mut seen = std::collections::HashSet::new();
    collect_music_items(&root, &mut out, &mut seen);
    out
}

fn collect_music_items(
    node: &Value,
    out: &mut Vec<OnlineTrack>,
    seen: &mut std::collections::HashSet<String>,
) {
    if out.len() >= 25 {
        return;
    }
    match node {
        Value::Object(map) => {
            if let Some(item) = map.get("musicResponsiveListItemRenderer") {
                if let Some(track) = parse_music_list_item(item) {
                    if seen.insert(track.id.clone()) {
                        out.push(track);
                    }
                }
            }
            for v in map.values() {
                collect_music_items(v, out, seen);
            }
        }
        Value::Array(arr) => {
            for v in arr {
                collect_music_items(v, out, seen);
            }
        }
        _ => {}
    }
}

fn parse_music_list_item(item: &Value) -> Option<OnlineTrack> {
    let video_id = item
        .pointer("/playlistItemData/videoId")
        .and_then(|v| v.as_str())
        .or_else(|| {
            item.pointer("/overlay/musicItemThumbnailOverlayRenderer/content/musicPlayButtonRenderer/playNavigationEndpoint/watchEndpoint/videoId")
                .and_then(|v| v.as_str())
        })?;

    let cols = item.pointer("/flexColumns")?.as_array()?;
    let title = extract_runs_text(cols.first()?.pointer("/musicResponsiveListItemFlexColumnRenderer/text")?)?;

    let mut artist = String::new();
    let mut duration_ms = 0u64;
    if let Some(sub_runs) = cols
        .get(1)
        .and_then(|c| c.pointer("/musicResponsiveListItemFlexColumnRenderer/text/runs"))
        .and_then(|v| v.as_array())
    {
        for r in sub_runs {
            let txt = r.get("text").and_then(|v| v.as_str()).unwrap_or("").trim();
            if txt.is_empty() || txt == "•" || txt == "·" || txt == "," || txt == "&" {
                continue;
            }
            if let Some(ms) = parse_duration_text(txt) {
                duration_ms = ms;
            } else if artist.is_empty()
                && !txt.eq_ignore_ascii_case("Song")
                && !txt.eq_ignore_ascii_case("Lagu")
                && !txt.eq_ignore_ascii_case("Video")
            {
                artist = txt.to_string();
            }
        }
    }
    if artist.is_empty() {
        artist = "YouTube Music".to_string();
    }

    let thumbnail = item
        .pointer("/thumbnail/musicThumbnailRenderer/thumbnail/thumbnails")
        .and_then(|v| v.as_array())
        .and_then(|arr| arr.last())
        .and_then(|t| t.get("url"))
        .and_then(|v| v.as_str())
        .unwrap_or("")
        .to_string();

    Some(OnlineTrack {
        id: video_id.to_string(),
        title,
        artist,
        thumbnail,
        duration_ms,
        source: "ONLINE".to_string(),
    })
}

fn extract_runs_text(val: &Value) -> Option<String> {
    let runs = val.get("runs")?.as_array()?;
    let mut s = String::new();
    for r in runs {
        if let Some(t) = r.get("text").and_then(|v| v.as_str()) {
            s.push_str(t);
        }
    }
    let trimmed = s.trim().to_string();
    if trimmed.is_empty() { None } else { Some(trimmed) }
}

fn parse_duration_text(txt: &str) -> Option<u64> {
    if !txt.contains(':') || !txt.chars().all(|c| c.is_ascii_digit() || c == ':') {
        return None;
    }
    let parts: Vec<u64> = txt.split(':').filter_map(|p| p.parse::<u64>().ok()).collect();
    match parts.as_slice() {
        [m, s] => Some((m * 60 + s) * 1000),
        [h, m, s] => Some((h * 3600 + m * 60 + s) * 1000),
        _ => None,
    }
}

async fn resolve_innertube_audio(video_id: &str) -> Option<String> {
    let client = http_client(10).ok()?;

    // Try ANDROID_VR first (often returns direct adaptiveFormats URLs without signature cipher), then IOS
    let clients = [
        json!({
            "clientName": "ANDROID_VR",
            "clientVersion": "1.60.19",
            "androidSdkVersion": 32,
            "osName": "Android",
            "osVersion": "12",
            "hl": "id",
            "gl": "ID"
        }),
        json!({
            "clientName": "IOS",
            "clientVersion": "19.29.1",
            "deviceModel": "iPhone16,2",
            "osName": "iPhone",
            "osVersion": "17.5.1.21F90",
            "hl": "id",
            "gl": "ID"
        }),
    ];

    for client_ctx in clients {
        let body = json!({
            "context": { "client": client_ctx },
            "videoId": video_id,
            "contentCheckOk": true,
            "racyCheckOk": true
        });
        let resp = match client
            .post("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .json(&body)
            .send()
            .await
        {
            Ok(r) if r.status().is_success() => r,
            _ => continue,
        };
        let data: Value = match resp.json().await {
            Ok(v) => v,
            Err(_) => continue,
        };
        if let Some(url) = pick_best_audio_format(&data) {
            return Some(url);
        }
    }
    None
}

fn pick_best_audio_format(player_json: &Value) -> Option<String> {
    let formats = player_json
        .pointer("/streamingData/adaptiveFormats")
        .and_then(|v| v.as_array())?;

    let mut best_score = 0u64;
    let mut best_url: Option<String> = None;

    for f in formats {
        let mime = f.get("mimeType").and_then(|v| v.as_str()).unwrap_or("");
        if !mime.starts_with("audio/") {
            continue;
        }
        let url = match f.get("url").and_then(|v| v.as_str()) {
            Some(u) if !u.is_empty() => u,
            _ => continue,
        };
        let bitrate = f.get("bitrate").and_then(|v| v.as_u64()).unwrap_or(0);
        let opus_bonus = if mime.contains("opus") || mime.contains("webm") {
            50_000
        } else {
            0
        };
        let score = bitrate + opus_bonus;
        if score > best_score {
            best_score = score;
            best_url = Some(url.to_string());
        }
    }
    best_url
}

// ---------------- PIPED FALLBACK ----------------

fn instance_candidates(preferred: &str) -> Vec<String> {
    let mut list = Vec::new();
    let p = preferred.trim().trim_end_matches('/');
    if !p.is_empty() {
        list.push(p.to_string());
    }
    for inst in DEFAULT_PIPED_INSTANCES {
        let s = inst.to_string();
        if !list.contains(&s) {
            list.push(s);
        }
    }
    list
}

async fn search_piped_with_fallback(query: &str, preferred_base: &str) -> Vec<OnlineTrack> {
    for base in instance_candidates(preferred_base) {
        let items = search_piped(query, &base).await;
        if !items.is_empty() {
            return items;
        }
    }
    Vec::new()
}

async fn search_piped(query: &str, api_base: &str) -> Vec<OnlineTrack> {
    let client = match http_client(8) {
        Ok(c) => c,
        Err(_) => return Vec::new(),
    };

    let endpoint = format!("{}/search", api_base);
    let resp = match client
        .get(&endpoint)
        .query(&[("q", query), ("filter", "music_songs")])
        .send()
        .await
    {
        Ok(r) if r.status().is_success() => r,
        _ => return Vec::new(),
    };

    let data: PipedSearchResponse = match resp.json().await {
        Ok(d) => d,
        Err(_) => return Vec::new(),
    };

    let mut out = Vec::new();
    for item in data.items.unwrap_or_default() {
        if item.item_type.as_deref() == Some("channel") {
            continue;
        }
        let raw_url = match item.url {
            Some(u) => u,
            None => continue,
        };
        let video_id = extract_video_id(&raw_url);
        if video_id.is_empty() {
            continue;
        }
        out.push(OnlineTrack {
            id: video_id,
            title: item.title.unwrap_or_else(|| "Untitled".to_string()),
            artist: item.uploader_name.unwrap_or_else(|| "Online Audio".to_string()),
            thumbnail: item.thumbnail.unwrap_or_default(),
            duration_ms: item.duration.unwrap_or(0).max(0) as u64 * 1000,
            source: "ONLINE".to_string(),
        });
    }
    out
}

async fn resolve_piped_audio_with_fallback(video_id: &str, preferred_base: &str) -> Option<String> {
    for base in instance_candidates(preferred_base) {
        if let Some(url) = resolve_piped_audio_url(video_id, &base).await {
            return Some(url);
        }
    }
    None
}

async fn resolve_piped_audio_url(video_id: &str, api_base: &str) -> Option<String> {
    let client = http_client(8).ok()?;
    let endpoint = format!("{}/streams/{}", api_base, video_id);
    let resp = client.get(&endpoint).send().await.ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let data: PipedStreamResponse = resp.json().await.ok()?;
    let streams = data.audio_streams?;

    streams
        .into_iter()
        .filter(|s| s.url.as_ref().map(|u| !u.is_empty()).unwrap_or(false))
        .max_by_key(|s| {
            let opus_bonus = if s
                .mime_type
                .as_deref()
                .map(|m| m.contains("webm") || m.contains("opus"))
                .unwrap_or(false)
            {
                50_000
            } else {
                0
            };
            s.bitrate.unwrap_or(0) + opus_bonus
        })
        .and_then(|s| s.url)
}

// ---------------- LRCLIB SYNCED LYRICS ----------------

pub async fn fetch_lrclib_lyrics(title: &str, artist: &str) -> LyricsResult {
    let client = match http_client(8) {
        Ok(c) => c,
        Err(_) => {
            return LyricsResult {
                ok: false,
                synced: false,
                lines: Vec::new(),
            }
        }
    };

    let clean_t = title.trim();
    let clean_a = artist.trim();
    if clean_t.is_empty() {
        return LyricsResult {
            ok: false,
            synced: false,
            lines: Vec::new(),
        };
    }

    let query = if clean_a.is_empty() || clean_a.eq_ignore_ascii_case("Local Audio") {
        clean_t.to_string()
    } else {
        format!("{} {}", clean_a, clean_t)
    };

    let resp = match client
        .get("https://lrclib.net/api/search")
        .query(&[("q", query.as_str())])
        .send()
        .await
    {
        Ok(r) if r.status().is_success() => r,
        _ => {
            return LyricsResult {
                ok: false,
                synced: false,
                lines: Vec::new(),
            }
        }
    };

    let items: Vec<LrcLibItem> = match resp.json().await {
        Ok(v) => v,
        Err(_) => {
            return LyricsResult {
                ok: false,
                synced: false,
                lines: Vec::new(),
            }
        }
    };

    for item in items {
        if let Some(synced) = item.synced_lyrics {
            let lines = parse_lrc(&synced);
            if !lines.is_empty() {
                return LyricsResult {
                    ok: true,
                    synced: true,
                    lines,
                };
            }
        }
        if let Some(plain) = item.plain_lyrics {
            let lines: Vec<LyricLine> = plain
                .lines()
                .map(|l| l.trim())
                .filter(|l| !l.is_empty())
                .map(|l| LyricLine {
                    time_ms: 0,
                    text: l.to_string(),
                })
                .collect();
            if !lines.is_empty() {
                return LyricsResult {
                    ok: true,
                    synced: false,
                    lines,
                };
            }
        }
    }

    LyricsResult {
        ok: false,
        synced: false,
        lines: Vec::new(),
    }
}

fn parse_lrc(raw: &str) -> Vec<LyricLine> {
    let mut out = Vec::new();
    for line in raw.lines() {
        let trimmed = line.trim();
        if !trimmed.starts_with('[') {
            continue;
        }
        if let Some(end) = trimmed.find(']') {
            let tag = &trimmed[1..end];
            let text = trimmed[end + 1..].trim();
            if text.is_empty() {
                continue;
            }
            let parts: Vec<&str> = tag.split(':').collect();
            if parts.len() == 2 {
                let mins = parts[0].trim().parse::<u64>().unwrap_or(0);
                let secs = parts[1].trim().parse::<f64>().unwrap_or(0.0);
                let time_ms = mins.saturating_mul(60_000) + (secs * 1000.0) as u64;
                out.push(LyricLine {
                    time_ms,
                    text: text.to_string(),
                });
            }
        }
    }
    out
}

// ---------------- OFFLINE DOWNLOADER ----------------

pub async fn download_to_file(url: &str, dest_path: &str) -> DownloadResult {
    let client = match http_client(30) {
        Ok(c) => c,
        Err(e) => {
            return DownloadResult {
                ok: false,
                path: String::new(),
                bytes: 0,
                error: Some(e.to_string()),
            }
        }
    };

    let resp = match client.get(url).send().await {
        Ok(r) if r.status().is_success() => r,
        Ok(r) => {
            return DownloadResult {
                ok: false,
                path: String::new(),
                bytes: 0,
                error: Some(format!("HTTP {}", r.status())),
            }
        }
        Err(e) => {
            return DownloadResult {
                ok: false,
                path: String::new(),
                bytes: 0,
                error: Some(e.to_string()),
            }
        }
    };

    let bytes = match resp.bytes().await {
        Ok(b) => b,
        Err(e) => {
            return DownloadResult {
                ok: false,
                path: String::new(),
                bytes: 0,
                error: Some(e.to_string()),
            }
        }
    };

    let target = Path::new(dest_path);
    if let Some(parent) = target.parent() {
        let _ = fs::create_dir_all(parent);
    }

    match fs::write(target, &bytes) {
        Ok(_) => DownloadResult {
            ok: true,
            path: dest_path.to_string(),
            bytes: bytes.len() as u64,
            error: None,
        },
        Err(e) => DownloadResult {
            ok: false,
            path: String::new(),
            bytes: 0,
            error: Some(e.to_string()),
        },
    }
}

fn extract_video_id(raw: &str) -> String {
    if let Some(pos) = raw.find("v=") {
        let slice = &raw[pos + 2..];
        return slice.split('&').next().unwrap_or("").to_string();
    }
    raw.trim_start_matches('/').to_string()
}
