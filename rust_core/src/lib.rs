mod scanner;
mod sources;

use jni::objects::{JClass, JString};
use jni::sys::jstring;
use jni::JNIEnv;
use once_cell::sync::Lazy;
use tokio::runtime::Runtime;

pub(crate) static RUNTIME: Lazy<Runtime> = Lazy::new(|| {
    tokio::runtime::Builder::new_multi_thread()
        .worker_threads(2)
        .enable_all()
        .build()
        .expect("Failed to create Tokio runtime")
});

fn jstring_to_string(env: &mut JNIEnv, input: JString) -> String {
    env.get_string(&input)
        .map(|s| s.into())
        .unwrap_or_default()
}

fn to_jstring(env: &JNIEnv, value: &str) -> jstring {
    env.new_string(value)
        .expect("Failed to allocate JNI string")
        .into_raw()
}

#[no_mangle]
pub extern "system" fn Java_com_dedrust_music_RustBridge_engineVersion(
    env: JNIEnv,
    _class: JClass,
) -> jstring {
    to_jstring(&env, "DedRust Core v0.1.0 (Rust + Symphonia + Rustls)")
}

#[no_mangle]
pub extern "system" fn Java_com_dedrust_music_RustBridge_scanLocalFolder(
    mut env: JNIEnv,
    _class: JClass,
    folder_path: JString,
) -> jstring {
    let path = jstring_to_string(&mut env, folder_path);
    let tracks = scanner::scan_directory(&path);
    let json = serde_json::to_string(&tracks).unwrap_or_else(|_| "[]".to_string());
    to_jstring(&env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_dedrust_music_RustBridge_validateStreamUrl(
    mut env: JNIEnv,
    _class: JClass,
    raw_url: JString,
) -> jstring {
    let url = jstring_to_string(&mut env, raw_url);
    let res = sources::validate_stream_url(&url);
    let json = serde_json::to_string(&res).unwrap_or_else(|_| r#"{"ok":false,"error":"serialize"}"#.to_string());
    to_jstring(&env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_dedrust_music_RustBridge_searchOnlineTracks(
    mut env: JNIEnv,
    _class: JClass,
    query: JString,
    api_base: JString,
) -> jstring {
    let q = jstring_to_string(&mut env, query);
    let base = jstring_to_string(&mut env, api_base);
    let json = RUNTIME.block_on(async move {
        let result = sources::search_piped(&q, &base).await;
        serde_json::to_string(&result).unwrap_or_else(|_| "[]".to_string())
    });
    to_jstring(&env, &json)
}

#[no_mangle]
pub extern "system" fn Java_com_dedrust_music_RustBridge_resolveOnlineStreamUrl(
    mut env: JNIEnv,
    _class: JClass,
    video_id: JString,
    api_base: JString,
) -> jstring {
    let id = jstring_to_string(&mut env, video_id);
    let base = jstring_to_string(&mut env, api_base);
    let url = RUNTIME.block_on(async move {
        sources::resolve_piped_audio_url(&id, &base).await.unwrap_or_default()
    });
    to_jstring(&env, &url)
}
