use once_cell::sync::Lazy;
use serde::{Deserialize, Serialize};
use serde_json::{json, Value};
use std::collections::HashMap;
use std::fs;
use std::path::Path;
use std::sync::Mutex;
use std::time::{Duration, Instant};
use url::Url;

const DEFAULT_PIPED_INSTANCES: &[&str] = &[
    "https://pipedapi.kavin.rocks",
    "https://api.piped.private.coffee",
    "https://pipedapi.tokhmi.xyz",
    "https://pipedapi.adminforge.de",
];

const DEFAULT_INVIDIOUS_INSTANCES: &[&str] = &[
    "https://invidious.nerdvpn.de",
    "https://inv.nadeko.net",
    "https://yewtu.be",
];

const MOBILE_UA: &str = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";

static SHARED_CLIENT: Lazy<reqwest::Client> = Lazy::new(|| {
    reqwest::Client::builder()
        .timeout(Duration::from_secs(6))
        .connect_timeout(Duration::from_secs(4))
        .pool_max_idle_per_host(8)
        .tcp_keepalive(Duration::from_secs(30))
        .user_agent(MOBILE_UA)
        .build()
        .expect("Failed to build shared HTTP client")
});

static STREAM_CACHE: Lazy<Mutex<HashMap<String, (String, Instant)>>> =
    Lazy::new(|| Mutex::new(HashMap::new()));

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

// ---------------- HYBRID ONLINE ENGINE ----------------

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
    if let Ok(cache) = STREAM_CACHE.lock() {
        if let Some((url, ts)) = cache.get(id) {
            if ts.elapsed() < Duration::from_secs(7200) {
                return Some(url.clone());
            }
        }
    }

    // 1. Primary: IOS 20.10.4 (verified OK | audio=5 | url=True on user network)
    let clients = [
        (
            "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            json!({
                "context": {
                    "client": {
                        "clientName": "IOS",
                        "clientVersion": "20.10.4",
                        "deviceModel": "iPhone16,2",
                        "osName": "iPhone",
                        "osVersion": "18.3.2.22D82",
                        "hl": "id",
                        "gl": "ID"
                    }
                },
                "videoId": id
            }),
        ),
        (
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
            json!({
                "context": {
                    "client": {
                        "clientName": "ANDROID_VR",
                        "clientVersion": "1.60.19",
                        "androidSdkVersion": 32,
                        "osName": "Android",
                        "osVersion": "12",
                        "hl": "id",
                        "gl": "ID"
                    }
                },
                "videoId": id
            }),
        ),
    ];

    for (ua, body) in clients {
        if let Ok(resp) = SHARED_CLIENT
            .post("https://www.youtube.com/youtubei/v1/player?prettyPrint=false")
            .header("User-Agent", ua)
            .json(&body)
            .send()
            .await
        {
            if resp.status().is_success() {
                if let Ok(data) = resp.json::<Value>().await {
                    if let Some(url) = pick_best_audio_format(&data) {
                        if let Ok(mut cache) = STREAM_CACHE.lock() {
                            cache.insert(id.to_string(), (url.clone(), Instant::now()));
                        }
                        return Some(url);
                    }
                }
            }
        }
    }

    // 2. Fallback Piped only if both direct clients failed
    let fb = resolve_piped_audio_with_fallback(id, preferred_base).await;
    if let Some(ref url) = fb {
        if let Ok(mut cache) = STREAM_CACHE.lock() {
            cache.insert(id.to_string(), (url.clone(), Instant::now()));
        }
    }
    fb
}

async fn search_innertube_music(query: &str) -> Vec<OnlineTrack> {
    let body = json!({
        "context": {
            "client": {
                "clientName": "WEB_REMIX",
                "clientVersion": "1.20250101.01.00",
                "hl": "id",
                "gl": "ID"
            }
        },
        "query": query,
        "params": "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D"
    });

    let resp = match SHARED_CLIENT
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

async fn resolve_innertube_parallel(video_id: &str) -> Option<String> {
    let configs = vec![
        (
            "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            json!({
                "clientName": "ANDROID_VR",
                "clientVersion": "1.60.19",
                "androidSdkVersion": 32,
                "osName": "Android",
                "osVersion": "12",
                "hl": "id",
                "gl": "ID"
            }),
            "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        ),
        (
            "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            json!({
                "clientName": "IOS",
                "clientVersion": "19.45.4",
                "deviceModel": "iPhone16,2",
                "osName": "iPhone",
                "osVersion": "18.1.0.22B83",
                "hl": "id",
                "gl": "ID"
            }),
            "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X;)",
        ),
        (
            "https://www.youtube.com/youtubei/v1/player?prettyPrint=false",
            json!({
                "clientName": "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                "clientVersion": "2.0",
                "hl": "id",
                "gl": "ID"
            }),
            MOBILE_UA,
        ),
    ];

    let mut handles = Vec::new();
    for (endpoint, client_ctx, ua) in configs {
        let id = video_id.to_string();
        let client = SHARED_CLIENT.clone();
        handles.push(tokio::spawn(async move {
            let body = json!({
                "context": {
                    "client": client_ctx,
                    "thirdParty": {
                        "embedUrl": "https://www.youtube.com/"
                    }
                },
                "videoId": id,
                "contentCheckOk": true,
                "racyCheckOk": true
            });
            let resp = client
                .post(endpoint)
                .header("User-Agent", ua)
                .json(&body)
                .send()
                .await
                .ok()?;
            if !resp.status().is_success() {
                return None;
            }
            let data: Value = resp.json().await.ok()?;
            pick_best_audio_format(&data)
        }));
    }

    for h in handles {
        if let Ok(Some(url)) = h.await {
            return Some(url);
        }
    }
    None
}

fn pick_best_audio_format(player_json: &Value) -> Option<String> {
    let mut best_score = 0u64;
    let mut best_url: Option<String> = None;

    for pointer in ["/streamingData/adaptiveFormats", "/streamingData/formats"] {
        let formats = match player_json.pointer(pointer).and_then(|v| v.as_array()) {
            Some(a) => a,
            None => continue,
        };
        for f in formats {
            let mime = f.get("mimeType").and_then(|v| v.as_str()).unwrap_or("");
            if pointer.contains("adaptive") && !mime.starts_with("audio/") {
                continue;
            }
            let url = match f.get("url").and_then(|v| v.as_str()) {
                Some(u) if !u.is_empty() => u,
                _ => continue,
            };
            let bitrate = f.get("bitrate").and_then(|v| v.as_u64()).unwrap_or(0);
            let bonus = if mime.contains("audio/mp4") || mime.contains("m4a") {
                80_000
            } else if mime.contains("opus") || mime.contains("webm") {
                60_000
            } else {
                0
            };
            let score = bitrate + bonus;
            if score > best_score {
                best_score = score;
                best_url = Some(url.to_string());
            }
        }
    }
    best_url
}

// ---------------- INVIDIOUS FALLBACK ----------------

async fn resolve_invidious_fallback(video_id: &str) -> Option<String> {
    let mut handles = Vec::new();
    for base in DEFAULT_INVIDIOUS_INSTANCES {
        let id = video_id.to_string();
        let url = format!("{}/api/v1/videos/{}", base, id);
        let client = SHARED_CLIENT.clone();
        handles.push(tokio::spawn(async move {
            let resp = client.get(&url).send().await.ok()?;
            if !resp.status().is_success() {
                return None;
            }
            let data: Value = resp.json().await.ok()?;
            let arr = data.get("adaptiveFormats")?.as_array()?;
            let mut best_url: Option<String> = None;
            let mut best_br = 0u64;
            for f in arr {
                let t = f.get("type").and_then(|v| v.as_str()).unwrap_or("");
                if !t.starts_with("audio/") {
                    continue;
                }
                let u = match f.get("url").and_then(|v| v.as_str()) {
                    Some(s) if !s.is_empty() => s,
                    _ => continue,
                };
                let br = f
                    .get("bitrate")
                    .and_then(|v| v.as_str())
                    .and_then(|s| s.parse::<u64>().ok())
                    .or_else(|| f.get("bitrate").and_then(|v| v.as_u64()))
                    .unwrap_or(0);
                if br >= best_br {
                    best_br = br;
                    best_url = Some(u.to_string());
                }
            }
            best_url
        }));
    }
    for h in handles {
        if let Ok(Some(u)) = h.await {
            return Some(u);
        }
    }
    None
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
    for base in instance_candidates(preferred_base).into_iter().take(2) {
        let items = search_piped(query, &base).await;
        if !items.is_empty() {
            return items;
        }
    }
    Vec::new()
}

async fn search_piped(query: &str, api_base: &str) -> Vec<OnlineTrack> {
    let endpoint = format!("{}/search", api_base);
    let resp = match SHARED_CLIENT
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
    let mut handles = Vec::new();
    for base in instance_candidates(preferred_base).into_iter().take(3) {
        let id = video_id.to_string();
        handles.push(tokio::spawn(async move {
            resolve_piped_audio_url(&id, &base).await
        }));
    }
    for h in handles {
        if let Ok(Some(u)) = h.await {
            return Some(u);
        }
    }
    None
}

async fn resolve_piped_audio_url(video_id: &str, api_base: &str) -> Option<String> {
    let endpoint = format!("{}/streams/{}", api_base, video_id);
    let resp = SHARED_CLIENT.get(&endpoint).send().await.ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let data: PipedStreamResponse = resp.json().await.ok()?;
    let streams = data.audio_streams?;

    streams
        .into_iter()
        .filter(|s| s.url.as_ref().map(|u| !u.is_empty()).unwrap_or(false))
        .max_by_key(|s| {
            let bonus = if s
                .mime_type
                .as_deref()
                .map(|m| m.contains("mp4") || m.contains("m4a"))
                .unwrap_or(false)
            {
                80_000
            } else {
                0
            };
            s.bitrate.unwrap_or(0) + bonus
        })
        .and_then(|s| s.url)
}

// ---------------- LRCLIB SYNCED LYRICS ----------------

pub async fn fetch_lrclib_lyrics(title: &str, artist: &str) -> LyricsResult {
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

    let resp = match SHARED_CLIENT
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
    let resp = match SHARED_CLIENT.get(url).send().await {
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
