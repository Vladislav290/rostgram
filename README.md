<p align="center"><img src="docs/avatar.png" width="128" alt="RostGram"></p>

# RostGram

**English** · [Русский](README.ru.md)

An unofficial Telegram client for Android, written from scratch in Kotlin, Jetpack Compose and Material 3. The connection is kept by TDLib, the official library of Telegram; the cipher for private chats, the themes and the cleaning of links are written in Rust.

> This is an early version. It builds and passes its tests, and signing in and chats work on a phone. In 2.1.0 the sound of calls was rebuilt: it was checked between two call engines on a computer, not yet between two phones. What it lacks is written below.

<p align="center">
  <img src="docs/screens/chats.webp" width="19%" alt="chats">
  <img src="docs/screens/chat.webp" width="19%" alt="chat">
  <img src="docs/screens/chat-black.webp" width="19%" alt="chat-black">
  <img src="docs/screens/look.webp" width="19%" alt="look">
  <img src="docs/screens/call.webp" width="19%" alt="call">
  <img src="docs/screens/cards.webp" width="19%" alt="cards">
  <img src="docs/screens/servers.webp" width="19%" alt="servers">
  <img src="docs/screens/icons.webp" width="19%" alt="icons">
  <img src="docs/screens/chroma.webp" width="19%" alt="chroma">
  <img src="docs/screens/settings.webp" width="19%" alt="settings">
  <img src="docs/screens/lookup.webp" width="19%" alt="lookup">
  <img src="docs/screens/trace.webp" width="19%" alt="trace">
</p>

The pictures are real screens of the app, the people and the messages are invented.

## What it has

**Chats**
- Messages, replies, editing, forwarding with and without the author, deleting for yourself and for everyone, reactions, pinned messages, drafts, folders, archive, search
- Photos, videos, GIFs, files, music, voice messages, round videos, polls, buttons of bots
- Stickers: sets, recent, favourite, animated
- Voice calls, with four emoji to compare the key. They go through the servers of Telegram, so the other side does not learn your IP address; a direct connection is a choice in the settings
- Up to five accounts at once, each with a database, a key and a way through Tor of its own

- Translation of a message, ready answers in the “+” menu
- Lookup: a phone number (country, and region and operator where the plan of numbers has them, read on the phone itself, and the person in Telegram if they allow it), a mail address (open Gravatar profile), a site (how old it is and who registered it)
- Search by nickname: public pages of 900 sites, with a report you can save. Only nicknames: no phone numbers, no leaked data, no sites about health, faith, politics or intimate life. The sites see your IP address, unless Tor or your server is on. The lists come from [WhatsMyName](https://github.com/WebBreacher/WhatsMyName) and [Maigret](https://github.com/soxoj/maigret)
- Send later or without a sound, export of a chat to a page, text or JSON, a backup of the settings with a password
- In the background always connected, seldom, or not at all

**Encryption**
- Secret chats of Telegram: only the two phones have the key, messages and photos can disappear
- A phrase for two: the texts of any chat are encrypted on the phone before they are sent, scrypt and AES-256-GCM. RostGram and [Veilgram for Windows](https://github.com/Vladislav290/veilgram-desktop) read them
- The database on the phone is encrypted, its key is in the protected storage of Android

**Privacy**
- Tor inside: messages and files go through it, and nothing leaves until it is connected. Where Tor is blocked: Snowflake, obfs4 and your own bridges from @GetBridgesBot
- Own servers without a VPN for the whole phone: VLESS, Reality, XHTTP, VMess, Trojan, Shadowsocks, Hysteria 2, TUIC, AnyTLS, WireGuard, OpenVPN, OpenConnect, SOCKS5 and MTProto proxies, by link, subscription or file, also before signing in. The free servers of Riseup (Bitmask) are in the list from the start; that is plain OpenVPN, which is often blocked in Russia
- A lock on single chats
- Ghost mode: read receipts and typing are not sent. The counter at the chat still goes, because you have read it
- An invented phone: Telegram is told a model, a version of Android, a language and a time zone that are not yours. The name of the app is the real one
- Your own number can be hidden or replaced on your screen. In Telegram it stays the same
- A warning about root, see [below](#root)
- The app does not ask for contacts, the SIM card, the number, the location, the camera or the list of apps. A test checks this in every build
- The place and the camera are taken out of photos, tracking marks out of links
- A lock with a finger, a face or the code of the phone, no screenshots, notifications without text
- No analytics, no ads, no Google services

**Look**
- Nine themes of its own, the colours of the wallpaper, a black background for AMOLED
- Themes of other Telegram apps, `.attheme` and `.tdesktop-theme`: the colours are carried over, and a text that could not be read is repaired
- Size of the text, space between lines and letters, corners of messages: with a live example
- Three layouts, ten icons, an icon of your own as a shortcut, colours of the app after the icon
- A running rainbow on the round edge of the message field: never, now and then, or always
- Animations, each with a switch of its own: messages that jump out, a wave of chats, a living background, confetti and hearts, four ways between screens
- English, Russian, Ukrainian, Belarusian and German
- Refresh rate of 60, 90 or 120 Hz, whatever the phone has

## What it does not have

- Video calls, stories, topics in groups and mini apps
- Stickers that are videos stand still for now
- Calls do not go through Tor: it cannot carry them. Calls are closed while Tor is on, you can allow them past it
- The phrase encrypts only texts. Files are not sent into a chat with a phrase
- Notifications come while the app itself stays connected. It does not work through Google

Telegram always knows the number of the account, and who writes to whom and when. It keeps the usual chats on its servers. RostGram does not pretend to be the official app.

## Root

If the phone has root, also one that lasts only until a restart, RostGram works in **unsafe mode**: a red warning stands above the chats, and texts of messages stay out of notifications.

This is not a punishment, but the truth: a program with root can read the chats of any app out of the memory, whatever the cipher is. Tor, the phrase and the encrypted database do not help against it. You should know that you are not fully safe.

If you know the risk, switch the warning off: *Settings › Privacy › Warn about root*, code **7384**. The code is no secret. It is there so that nobody does this by accident or without having read these lines. The phone does not become safer by it.

RostGram looks for traces of root, asks for no root itself and does not read the list of apps. A root that hides itself well is not found, so “No root found” is no guarantee.

## Install

Android 12 or newer, arm64. Take the file from [Releases](https://github.com/Vladislav290/rostgram/releases/latest). After that the app updates itself and installs only files with the same signature.

## Build

You need JDK 21, Android SDK 37 with an NDK, Rust and PowerShell 7.

```sh
rustup target add aarch64-linux-android
pwsh tools/get-tdlib.ps1
pwsh tools/build-rust.ps1 -Tests
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

The keys come from [my.telegram.org](https://my.telegram.org) and go into `keys.properties`:

```properties
API_ID=12345
API_HASH=0123456789abcdef0123456789abcdef
```

| Folder | What is inside |
| --- | --- |
| `app/core` | the line to TDLib, chats, sending, keys, Tor |
| `app/ui` | screens and themes |
| `app/call` | calls |
| `app/phone` | notifications, recording and sound |
| `rust` | the cipher, themes, links |

## License

GPL 3.0, see [LICENSE](LICENSE). What the app is made of is written in [LEGAL.md](LEGAL.md). The project is not connected with Telegram.
