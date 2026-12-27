//! What the app calls: io.github.rostgram.core.Rost. A null means "did not work", nothing here throws.

pub mod links;
pub mod seal;
pub mod theme;

use jni::objects::{JByteArray, JClass, JString};
use jni::sys::{jbyteArray, jstring};
use jni::JNIEnv;
use std::ptr::null_mut;
use zeroize::Zeroizing;

fn string(env: &mut JNIEnv, value: &JString) -> Option<String> {
    if value.is_null() {
        return None;
    }
    env.get_string(value).ok().map(Into::into)
}

fn bytes(env: &JNIEnv, value: &JByteArray) -> Option<Zeroizing<Vec<u8>>> {
    if value.is_null() {
        return None;
    }
    env.convert_byte_array(value).ok().map(Zeroizing::new)
}

fn give_string(env: &JNIEnv, value: Option<String>) -> jstring {
    value.and_then(|text| env.new_string(text).ok()).map_or(null_mut(), |text| text.into_raw())
}

fn give_bytes(env: &JNIEnv, value: Option<&[u8]>) -> jbyteArray {
    value.and_then(|data| env.byte_array_from_slice(data).ok()).map_or(null_mut(), |data| data.into_raw())
}

#[no_mangle]
pub extern "system" fn Java_io_github_rostgram_core_Rost_derive(mut env: JNIEnv, _: JClass, phrase: JString, chat: JString) -> jbyteArray {
    let phrase = string(&mut env, &phrase).map(Zeroizing::new);
    let chat = string(&mut env, &chat);
    let key = phrase.zip(chat).and_then(|(phrase, chat)| seal::derive(&phrase, chat.as_bytes()));
    give_bytes(&env, key.as_ref().map(|key| key.as_slice()))
}

#[no_mangle]
pub extern "system" fn Java_io_github_rostgram_core_Rost_seal(env: JNIEnv, _: JClass, key: JByteArray, data: JByteArray) -> jstring {
    let sealed = bytes(&env, &key).zip(bytes(&env, &data)).and_then(|(key, data)| seal::seal(&key, &data));
    give_string(&env, sealed)
}

#[no_mangle]
pub extern "system" fn Java_io_github_rostgram_core_Rost_unseal(mut env: JNIEnv, _: JClass, key: JByteArray, text: JString) -> jbyteArray {
    let text = string(&mut env, &text);
    let opened = bytes(&env, &key).zip(text).and_then(|(key, text)| seal::unseal(&key, &text)).map(Zeroizing::new);
    give_bytes(&env, opened.as_ref().map(|data| data.as_slice()))
}

#[no_mangle]
pub extern "system" fn Java_io_github_rostgram_core_Rost_fingerprint(env: JNIEnv, _: JClass, key: JByteArray) -> jstring {
    let text = bytes(&env, &key).map(|key| seal::fingerprint(&key));
    give_string(&env, text)
}

#[no_mangle]
pub extern "system" fn Java_io_github_rostgram_core_Rost_clean(mut env: JNIEnv, _: JClass, link: JString) -> jstring {
    let link = string(&mut env, &link).map(|link| links::clean(&link));
    give_string(&env, link)
}

#[no_mangle]
pub extern "system" fn Java_io_github_rostgram_core_Rost_theme(env: JNIEnv, _: JClass, file: JByteArray) -> jstring {
    let text = bytes(&env, &file).and_then(|file| theme::read(&file)).map(|theme| theme::text(&theme));
    give_string(&env, text)
}
