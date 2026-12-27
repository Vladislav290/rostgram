<p align="center"><img src="docs/avatar.png" width="128" alt="RostGram"></p>

# RostGram

**English** · [Русский](README.ru.md)

An unofficial Telegram client for Android, written from scratch in Kotlin, Jetpack Compose and Material 3. The connection is kept by TDLib, the official library of Telegram; the cipher for private chats, the themes and the cleaning of links are written in Rust.

> This is an early version. It builds and passes its tests, but has not been checked with a real account on a phone yet. What it lacks is written below.

<p align="center">
  <img src="docs/screens/chats.webp" width="19%" alt="chats">
  <img src="docs/screens/chat.webp" width="19%" alt="chat">
  <img src="docs/screens/chat-black.webp" width="19%" alt="chat-black">
  <img src="docs/screens/look.webp" width="19%" alt="look">
  <img src="docs/screens/call.webp" width="19%" alt="call">
</p>

The pictures are real screens of the app, the people and the messages are invented.

## What it has

**Chats**
- Messages, replies, editing, forwarding with and without the author, deleting for yourself and for everyone, reactions, pinned messages, drafts, folders, archive, search
- Photos, videos, GIFs, files, music, voice messages, round videos, polls, buttons of bots
- Stickers: sets, recent, favourite, animated
- Voice calls, with four emoji to compare the key

**Encryption**
- Secret chats of Telegram: only the two phones have the key, messages and photos can disappear
- A phrase for two: the texts of any chat are encrypted on the phone before they are sent, scrypt and AES-256-GCM. RostGram and [Veilgram for Windows](https://github.com/Vladislav290/veilgram-desktop) read them
- The database on the phone is encrypted, its key is in the protected storage of Android

**Privacy**
- Tor inside: messages and files go through it, and nothing leaves until it is connected
- Ghost mode: read receipts and typing are not sent
- The app does not ask for contacts, the SIM card, the number, the location, the camera or the list of apps. A test checks this in every build
- The place and the camera are taken out of photos, tracking marks out of links
- A lock with a finger, a face or the code of the phone, no screenshots, notifications without text
- No analytics, no ads, no Google services

**Look**
- Nine themes of its own, the colours of the wallpaper, a black background for AMOLED
- Themes of other Telegram apps, `.attheme` and `.tdesktop-theme`: the colours are carried over, and a text that could not be read is repaired
- Size of the text, space between lines and letters, corners of messages: with a live example
- Refresh rate of 60, 90 or 120 Hz, whatever the phone has

## What it does not have

- Video calls, stories, topics in groups, several accounts, mini apps and bridges for Tor
- Stickers that are videos stand still for now
- Calls do not go through Tor: it cannot carry them. Calls are closed while Tor is on, you can allow them past it
- The phrase encrypts only texts. Files are not sent into a chat with a phrase
- Notifications come while the app itself stays connected. It does not work through Google

Telegram always knows the number of the account, and who writes to whom and when. It keeps the usual chats on its servers. RostGram does not pretend to be the official app.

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
