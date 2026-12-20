use serde::{Deserialize, Serialize};
use std::time::Duration;
use url::Url;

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

fn http_client() -> Result<reqwest::Client, reqwest::Error> {
    reqwest::Client::builder()
        .timeout(Duration::from_secs(10))
        .user_agent("DedRustMusic/0.1")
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

pub async fn search_piped(query: &str, api_base: &str) -> Vec<OnlineTrack> {
    let q = query.trim();
    if q.is_empty() {
        return Vec::new();
    }
    let base = api_base.trim().trim_end_matches('/');
    if base.is_empty() {
        return Vec::new();
    }

    let client = match http_client() {
        Ok(c) => c,
        Err(_) => return Vec::new(),
    };

    let endpoint = format!("{}/search", base);
    let resp = match client
        .get(&endpoint)
        .query(&[("q", q), ("filter", "music_songs")])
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

pub async fn resolve_piped_audio_url(video_id: &str, api_base: &str) -> Option<String> {
    let id = video_id.trim();
    let base = api_base.trim().trim_end_matches('/');
    if id.is_empty() || base.is_empty() {
        return None;
    }

    let client = http_client().ok()?;
    let endpoint = format!("{}/streams/{}", base, id);
    let resp = client.get(&endpoint).send().await.ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let data: PipedStreamResponse = resp.json().await.ok()?;
    let streams = data.audio_streams?;

    // Prioritize high-bitrate Opus/WebM or M4A audio stream for clean sound + low data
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

fn extract_video_id(raw: &str) -> String {
    if let Some(pos) = raw.find("v=") {
        let slice = &raw[pos + 2..];
        return slice.split('&').next().unwrap_or("").to_string();
    }
    raw.trim_start_matches('/').to_string()
}
