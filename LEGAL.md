# What RostGram is made of

RostGram is an unofficial app. It is not connected with Telegram and is not approved by it. The name Telegram belongs to its owner.

The code in this repository is under the GNU General Public License, version 3 or later.

| Part | License | How it is used |
| --- | --- | --- |
| [TDLib](https://github.com/tdlib/td) | Boost 1.0 | in the build of [TGX-Android/tdlib](https://github.com/TGX-Android/tdlib), fetched by `tools/get-tdlib.ps1` |
| [OpenSSL](https://www.openssl.org) | Apache 2.0 | together with TDLib |
| [ntgcalls](https://github.com/pytgcalls/ntgcalls) | LGPL 3.0 | sound of calls, an unchanged library from Maven Central |
| [WebRTC](https://webrtc.org) | BSD 3-Clause | inside ntgcalls |
| [tor-android](https://github.com/guardianproject/tor-android) and [Tor](https://www.torproject.org) | BSD 3-Clause | an unchanged library from Maven Central |
| [RustCrypto](https://github.com/RustCrypto): aes-gcm, scrypt, hmac, sha2 | MIT or Apache 2.0 | the cipher of chats with a phrase |
| [Jetpack Compose, Media3](https://developer.android.com/jetpack) and [Material Icons](https://fonts.google.com/icons) | Apache 2.0 | the interface and video |
| [Coil](https://github.com/coil-kt/coil), [Lottie](https://github.com/airbnb/lottie-android), [ZXing](https://github.com/zxing/zxing) | Apache 2.0 | pictures, animated stickers, QR codes |
| [WhatsMyName](https://github.com/WebBreacher/WhatsMyName) | CC BY-SA 4.0 | the list of sites for the search by nickname, shortened by `tools/sites.py`; `assets/sites.json` stays under this license |
| [Maigret](https://github.com/soxoj/maigret) | MIT, Copyright (c) Soxoj | more sites for the same list |
| [libphonenumber](https://github.com/google/libphonenumber) | Apache 2.0 | country, region and operator of a phone number, without the network |
| [Onest](https://github.com/simpals/onest) | OFL 1.1 | the font |

This product uses software developed by the Tor Project but is not produced, sponsored or endorsed by it.

The APK also holds two programs of the Tor Project for networks where Tor is blocked: [Snowflake](https://gitlab.torproject.org/tpo/anti-censorship/pluggable-transports/snowflake) (BSD 3-Clause) and [obfs4proxy](https://gitlab.com/yawning/obfs4) (BSD 2-Clause). They are not in this repository: put them into `app/src/main/jniLibs/arm64-v8a` as `libsnowflake.so` and `libobfs4proxy.so`. Without them the app works, but has no bridges.

For own servers the APK holds the official builds of [sing-box](https://github.com/SagerNet/sing-box) 1.14.12 (GPL 3.0 or later) and [Xray](https://github.com/XTLS/Xray-core) 26.12.22 (MPL 2.0), as `libsingbox.so` and `libxray.so`. They are not in this repository either.
