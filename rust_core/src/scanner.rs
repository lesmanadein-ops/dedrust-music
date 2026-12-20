use serde::Serialize;
use std::fs::File;
use std::path::Path;
use symphonia::core::formats::FormatOptions;
use symphonia::core::io::MediaSourceStream;
use symphonia::core::meta::MetadataOptions;
use symphonia::core::probe::Hint;
use walkdir::WalkDir;

#[derive(Debug, Clone, Serialize)]
pub struct LocalTrack {
    pub id: String,
    pub title: String,
    pub artist: String,
    pub uri: String,
    pub duration_ms: u64,
    pub source: String,
    pub format: String,
}

const AUDIO_EXTS: &[&str] = &["mp3", "flac", "opus", "ogg", "m4a", "aac", "wav"];

pub fn scan_directory(root: &str) -> Vec<LocalTrack> {
    let mut results = Vec::new();
    let root_path = Path::new(root);
    if !root_path.exists() {
        return results;
    }

    for entry in WalkDir::new(root_path)
        .follow_links(false)
        .max_depth(5)
        .into_iter()
        .filter_map(|e| e.ok())
    {
        if !entry.file_type().is_file() {
            continue;
        }
        let path = entry.path();
        let ext = match path.extension().and_then(|e| e.to_str()) {
            Some(e) => e.to_ascii_lowercase(),
            None => continue,
        };
        if !AUDIO_EXTS.contains(&ext.as_str()) {
            continue;
        }

        let (mut title, mut artist, duration_ms) = probe_metadata(path, &ext);
        if title.is_empty() {
            title = path
                .file_stem()
                .and_then(|s| s.to_str())
                .unwrap_or("Unknown Title")
                .to_string();
        }
        if artist.is_empty() {
            artist = "Local Audio".to_string();
        }

        let uri = format!("file://{}", path.to_string_lossy());
        results.push(LocalTrack {
            id: uri.clone(),
            title,
            artist,
            uri,
            duration_ms,
            source: "LOCAL".to_string(),
            format: ext.to_ascii_uppercase(),
        });
    }

    results.sort_by(|a, b| a.title.to_lowercase().cmp(&b.title.to_lowercase()));
    results
}

fn probe_metadata(path: &Path, ext: &str) -> (String, String, u64) {
    let file = match File::open(path) {
        Ok(f) => f,
        Err(_) => return (String::new(), String::new(), 0),
    };
    let mss = MediaSourceStream::new(Box::new(file), Default::default());
    let mut hint = Hint::new();
    hint.with_extension(ext);

    let mut probed = match symphonia::default::get_probe().format(
        &hint,
        mss,
        &FormatOptions::default(),
        &MetadataOptions::default(),
    ) {
        Ok(p) => p,
        Err(_) => return (String::new(), String::new(), 0),
    };

    let mut title = String::new();
    let mut artist = String::new();

    if let Some(meta) = probed.format.metadata().current() {
        for tag in meta.tags() {
            let key = tag.key.to_ascii_uppercase();
            if key == "TITLE" && title.is_empty() {
                title = tag.value.to_string();
            } else if key == "ARTIST" && artist.is_empty() {
                artist = tag.value.to_string();
            }
        }
    }

    let mut duration_ms = 0u64;
    if let Some(track) = probed.format.default_track() {
        let params = &track.codec_params;
        if let (Some(n_frames), Some(tb)) = (params.n_frames, params.time_base) {
            let time = tb.calc_time(n_frames);
            duration_ms = time.seconds.saturating_mul(1000) + (time.frac * 1000.0) as u64;
        }
    }

    (title, artist, duration_ms)
}
