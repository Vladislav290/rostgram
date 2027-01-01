# RostGram for AI assistants

Read this before you change anything. It is short on purpose; the code has comments where something is not obvious.

RostGram is an unofficial Telegram client for Android: Kotlin, Jetpack Compose (Material 3 Expressive), TDLib, Rust. Android 12+, arm64 only. One module `app`, plus `tdlib` (prebuilt) and the crate `rust`.

## Build and check

```sh
./gradlew :app:testDebugUnitTest      # all tests, also draws every screen into shots/
./gradlew :app:assembleRelease
pwsh tools/build-rust.ps1 -Tests
pwsh tools/check-servers.ps1 -SingBox sing-box -Xray xray   # after the tests
```

`keys.properties`, `release.jks` and the files in `jniLibs` are not in the repository. Never commit, print or invent them.

## Where things are

| File | What it does |
| --- | --- |
| `core/Td.kt` | The only door to TDLib. `Line` is one account, `Td.active` the one on the screen. `Td.ask` throws, `Td.call` gives null, `Td.act` shows the failure to the person |
| `core/Store.kt` | What TDLib has told so far. Written on TDLib's thread only |
| `core/Talk.kt`, `core/Send.kt` | An open chat, sending |
| `core/Phrases.kt`, `core/Rost.kt` | Texts sealed with a phrase, the bridge to Rust |
| `core/Tunnel.kt` | Own servers. `Gate` is asked by everything that opens a connection |
| `core/Servers.kt`, `core/Bitmask.kt` | Links and files into settings for sing-box and Xray. No Android inside |
| `core/TorLink.kt` | Tor and its bridges |
| `core/Mask.kt`, `core/Guard.kt` | The invented phone, the warning about root |
| `core/Prefs.kt` | Settings, followed by the screens by themselves |
| `core/Tongue.kt`, `assets/words.txt` | Languages |
| `call/Calls.kt`, `call/Wire.kt` | Voice calls over ntgcalls; the microphone and the speaker of a call are our own |
| `core/Trace.kt`, `tools/sites.py` | The search by nickname and its list of sites |
| `ui/Motion.kt`, `ui/Chroma.kt` | Animations, each with a switch in `Prefs`; the rainbow |
| `phone/` | Notifications, background, recording |
| `ui/Root.kt` | Places and the way between them. `ui/Style.kt` has the three layouts, `ui/Theme.kt` the colours |

## Rules that must not break

1. **Nothing goes around the chosen way.** While Tor or a server is on and not ready, the network of every account is `NetworkTypeNone`. A new connection of the app itself takes its proxy from `Gate.java()`. Fail closed.
2. **Accounts do not mix.** Work that lasts longer than one call runs in `Td.act` or gets `on = line`, so that it stays with its account.
3. **Secrets do not touch the disk in the open.** Keys, phrases and servers go through `Vault`; the settings of sing-box and Xray go through a pipe. Nothing about people, texts or addresses is written to the log.
4. **No new permissions** without a reason that the person would accept. A test compares the list.
5. **Honest towards Telegram and people.** The app never says that it is the official one. It does not get around the protection of content, bans or limits. The README says what does not work.
6. **Calls**: an empty `customParameters` breaks the engine, see `Calls.parameters`. Relay only, unless the person allows a direct connection.

## Style of the code

- Small functions, plain names, no layers for their own sake. No dependency for something that takes twenty lines.
- A comment says why, not what. No dead code, no TODO.
- Every text for the person is `say("по-русски", "in English")` and has a line in `words.txt`: `English|Ukrainian|Belarusian|German`, `{}` for a value. A test finds missing ones.
- A new setting: a property in `Prefs`, a row in `ui/Settings.kt`, one line in the README if people should know.
- Logic without Android gets a unit test, a new screen gets a line in `ShotTest`. Look at the picture.
- Animations stop when `Prefs.still`, photos wait when not `Prefs.photosNow`.

## Not known to work until tried on a phone

Say so plainly instead of guessing: calls between two phones, sing-box and Xray as programs on Android, bridges in a blocked network, how Android treats the background modes.
