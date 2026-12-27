//! Messages sealed with a phrase that both people know. The format is the one of Veilgram for Windows, so the
//! two apps read each other.
//!
//! key     = scrypt(phrase, chat, N = 2^16, r = 8, p = 1)
//! message = AES-256-GCM with a key and a nonce of its own, both from HMAC-SHA256(key, label + random salt)
//! text    = "🔐veil1:" + base64(salt + sealed + tag)

use aes_gcm::aead::{Aead, KeyInit, Payload};
use aes_gcm::{Aes256Gcm, Key, Nonce};
use base64::alphabet::STANDARD;
use base64::engine::{DecodePaddingMode, Engine, GeneralPurpose, GeneralPurposeConfig};
use hmac::{Hmac, Mac};
use sha2::Sha256;
use unicode_normalization::UnicodeNormalization;
use zeroize::Zeroizing;

pub const PREFIX: &str = "\u{1F510}veil1:";
pub const KEY: usize = 32;
const SALT: usize = 16;
const NONCE: usize = 12;
const TAG: usize = 16;

const BASE64: GeneralPurpose = GeneralPurpose::new(
    &STANDARD,
    GeneralPurposeConfig::new()
        .with_encode_padding(false)
        .with_decode_padding_mode(DecodePaddingMode::Indifferent),
);

fn mac(key: &[u8], label: &[u8], salt: &[u8]) -> Zeroizing<[u8; 32]> {
    // HMAC takes a key of any length, so this cannot fail.
    let mut mac = <Hmac<Sha256> as Mac>::new_from_slice(key).expect("any length");
    mac.update(label);
    mac.update(salt);
    Zeroizing::new(mac.finalize().into_bytes().into())
}

/// The same phrase can be typed with other spaces or in another Unicode form.
pub fn derive(phrase: &str, chat: &[u8]) -> Option<Zeroizing<Vec<u8>>> {
    let spaced = Zeroizing::new(phrase.split_whitespace().collect::<Vec<_>>().join(" "));
    let text = Zeroizing::new(spaced.nfkc().collect::<String>());
    if text.is_empty() {
        return None;
    }
    let params = scrypt::Params::new(16, 8, 1, KEY).ok()?;
    let mut key = Zeroizing::new(vec![0u8; KEY]);
    scrypt::scrypt(text.as_bytes(), chat, &params, &mut key).ok()?;
    Some(key)
}

fn cipher(key: &[u8], salt: &[u8]) -> (Aes256Gcm, [u8; NONCE]) {
    let message = mac(key, b"key", salt);
    let mut nonce = [0u8; NONCE];
    nonce.copy_from_slice(&mac(key, b"nonce", salt)[..NONCE]);
    (Aes256Gcm::new(Key::<Aes256Gcm>::from_slice(&message[..])), nonce)
}

pub fn seal(key: &[u8], data: &[u8]) -> Option<String> {
    if key.len() != KEY {
        return None;
    }
    let mut salt = [0u8; SALT];
    getrandom::getrandom(&mut salt).ok()?;
    let (cipher, nonce) = cipher(key, &salt);
    let sealed = cipher.encrypt(Nonce::from_slice(&nonce), Payload { msg: data, aad: &salt }).ok()?;
    let mut all = Vec::with_capacity(SALT + sealed.len());
    all.extend_from_slice(&salt);
    all.extend_from_slice(&sealed);
    Some(format!("{PREFIX}{}", BASE64.encode(all)))
}

pub fn unseal(key: &[u8], text: &str) -> Option<Vec<u8>> {
    if key.len() != KEY {
        return None;
    }
    let all = BASE64.decode(text.strip_prefix(PREFIX)?.trim()).ok()?;
    if all.len() < SALT + TAG {
        return None;
    }
    let (salt, sealed) = all.split_at(SALT);
    let (cipher, nonce) = cipher(key, salt);
    cipher.decrypt(Nonce::from_slice(&nonce), Payload { msg: sealed, aad: salt }).ok()
}

/// Four groups that two people can compare aloud.
pub fn fingerprint(key: &[u8]) -> String {
    let hash = mac(key, b"fingerprint", b"");
    let hex: String = hash[..8].iter().map(|byte| format!("{byte:02X}")).collect();
    (0..4).map(|i| &hex[i * 4..i * 4 + 4]).collect::<Vec<_>>().join(" ")
}

#[cfg(test)]
mod tests {
    use super::*;

    const CHAT: &[u8] = b"veilgram-chat-v1:u:1:2";

    #[test]
    fn a_message_comes_back_only_with_the_same_key() {
        let key = derive("  correct   horse ", CHAT).unwrap();
        assert_eq!(key, derive("correct horse", CHAT).unwrap());
        let other = derive("correct horse", b"veilgram-chat-v1:u:1:3").unwrap();
        assert_ne!(key, other);

        let data = "{\"t\":\"привет\"}".as_bytes();
        let sealed = seal(&key, data).unwrap();
        assert!(sealed.starts_with(PREFIX));
        assert_ne!(sealed, seal(&key, data).unwrap(), "every message has a salt of its own");
        assert_eq!(unseal(&key, &sealed).unwrap(), data);
        assert_eq!(unseal(&key, &format!("{sealed}\n")).unwrap(), data);
        assert!(unseal(&other, &sealed).is_none());
        assert!(unseal(&key, "hello").is_none());
        assert!(unseal(&key, PREFIX).is_none());
        assert!(unseal(&key[..31], &sealed).is_none());
    }

    #[test]
    fn any_changed_letter_is_noticed() {
        let key = derive("correct horse", CHAT).unwrap();
        let sealed = seal(&key, b"0123456789").unwrap();
        for at in PREFIX.len()..sealed.len() - 1 {
            let mut bytes = sealed.clone().into_bytes();
            bytes[at] = if bytes[at] == b'A' { b'B' } else { b'A' };
            assert!(unseal(&key, std::str::from_utf8(&bytes).unwrap()).is_none(), "letter {at}");
        }
    }

    /// The numbers were made with Python's own scrypt and HMAC, not with this code.
    #[test]
    fn the_key_is_the_one_other_programs_get() {
        let key = derive("correct horse", CHAT).unwrap();
        let hex: String = key.iter().map(|byte| format!("{byte:02x}")).collect();
        assert_eq!(hex, include_str!("../tests/key.txt").trim());
        assert_eq!(fingerprint(&key), include_str!("../tests/fingerprint.txt").trim());
        assert_eq!(unseal(&key, include_str!("../tests/sealed.txt").trim()).unwrap(), "{\"s\":\"1\",\"t\":\"привет\",\"g\":[]}".as_bytes());
    }
}
