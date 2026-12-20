# DedRust Music (Hybrid: 95% Rust Core + 5% Kotlin Android)

Aplikasi pemutar musik Android terpisah dari `dedmusic` (`applicationId`: `com.dedrust.music`), sehingga bisa dipasang berdampingan tanpa menimpa `dedmusic`.

## Fitur Starter (v0.1)
- **File Lokal**: Scan cepat folder `Music` & `Download` via Rust + `symphonia` (MP3, FLAC, Opus, OGG, M4A, AAC, WAV).
- **Direct URL Stream / Radio**: Validasi URL via Rust (`url` crate) dan putar langsung via Media3.
- **Streaming Online**: Pencarian & resolve audio stream (prioritas Opus/WebM bitrate tinggi) lewat Rust `reqwest` + `rustls` dengan API instance Piped yang bisa diganti.
- **Background Playback**: Layer tipis Kotlin (`PlaybackService.kt`) memakai Media3 `MediaSessionService` untuk layar mati, notifikasi media lockscreen, tombol Bluetooth, dan audio focus.
- **UI OLED Hitam ala Spotify**: Tema hitam pekat `#000000` + aksen `#1DB954`, navigasi bawah Home / Cari / Koleksi, Mini Player bar, dan Now Playing.

## Setup Cepat dari Termux (HP Only)
1. Buat repo baru di GitHub:
   ```bash
   gh repo create dedrust-music --public --clone
   cd dedrust-music
   unzip ~/storage/downloads/dedrust-music-starter.zip
   ```
2. (Opsional tapi disarankan) Buat keystore permanen khusus DedRust supaya update berikutnya tinggal timpa tanpa uninstall:
   ```bash
   keytool -genkey -v -keystore ~/dedrust.jks -keyalg RSA -keysize 2048 -validity 10000 -alias dedrust
   gh secret set DEDRUST_KEYSTORE_BASE64 < <(base64 -w 0 ~/dedrust.jks)
   gh secret set DEDRUST_KEYSTORE_PASSWORD
   gh secret set DEDRUST_KEY_ALIAS -b "dedrust"
   gh secret set DEDRUST_KEY_PASSWORD
   ```
3. Push ke GitHub untuk memicu build otomatis `arm64-v8a`:
   ```bash
   git add .
   git commit -m "Initial DedRust Music hybrid starter"
   git push -u origin main
   ```
4. Pantau build & unduh APK dari tab Actions (`dedrust-music-arm64-v8a-apk`).
