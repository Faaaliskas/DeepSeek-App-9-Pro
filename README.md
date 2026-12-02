# DeepSeek for Xiaomi Smart Band 9 Pro

An unofficial DeepSeek AI client for **Xiaomi Smart Band 9 Pro** (VelaOS, `336×480`), consisting of a lightweight VelaOS Quick App and a zero-dependency Android Companion app with an LSPosed hook and native Proof-of-Work (`librscrypto.so`) solver.

## Features

### Watch App (VelaOS)
- **Chat List & History**: Browse your recent DeepSeek chats (up to 15) and start new conversations directly from your wrist.
- **DeepThink & Web Search**: Toggle DeepThink reasoning and Web Search per message, including a searched-sites counter badge.
- **Full On-Watch Keyboard**:
  - Horizontal-scrollable **EN** and **RU** QWERTY/ЙЦУКЕН layouts, **123** numpad, and **symbols** layout.
  - Fixed bottom bar (`Shift`, `Space`, `Backspace`), blinking `|` cursor, tap-anywhere cursor placement, and automatic preview scrolling when wrapping lines.
- **Bilingual UI (RU / EN)**: Instant language switching synced across all pages.

### Android Companion App
- **Material You UI**: Built without Gradle or AndroidX dependencies using `aapt2`, `javac`, `r8/d8`, and `uber-apk-signer`.
- **Local Watch Bridge (`127.0.0.1:18766`)**: Bridges VelaOS Interconnect HTTP requests from the band to `chat.deepseek.com`.
- **LSPosed Auth Hook**: Extracts your active DeepSeek session token from the official DeepSeek Android app (`com.deepseek.chat`).
- **Native PoW Solver**: Solves DeepSeek's Proof-of-Work challenge locally via `librscrypto.so` (`arm64-v8a`).
- **Persistent Background Service**: Foreground service with `PARTIAL_WAKE_LOCK`, `WifiLock`, and automatic restart on task removal.

## Architecture

```text
┌────────────────────────┐       Interconnect       ┌──────────────────────────┐
│  Mi Band 9 Pro (Vela)  │ ◄──────────────────────► │  Android Companion App   │
│  watch/ (.ux pages)    │   HTTP :18766 (local)    │  KeepAliveService        │
└────────────────────────┘                          │  LocalWatchServer        │
                                                    │  PowCalculator (.so)     │
                                                    └────────────┬─────────────┘
                                                                 │
                         LSPosed Token Hook                      ▼
              ┌───────────────────────┐             ┌──────────────────────────┐
              │ com.deepseek.chat     │ ──────────► │   chat.deepseek.com      │
              └───────────────────────┘             └──────────────────────────┘
```

## Requirements

- **Watch**: Xiaomi Smart Band 9 Pro (VelaOS, `minPlatformVersion: 1200`).
- **Phone**: Android 11+ (API 30+), `arm64-v8a`.
- **Root / LSPosed**: Required to hook `com.deepseek.chat` and provide the session token to the companion app.
- **Official DeepSeek App**: Installed and logged in (`com.deepseek.chat`).

## Setup & Installation

1. **Install the Companion APK** on your Android phone.
2. **Enable the LSPosed Module**:
   - Open LSPosed Manager → Modules → enable **DeepSeek Companion**.
   - Ensure `com.deepseek.chat` is checked in the module scope.
   - Force-stop and reopen the official DeepSeek app once so the hook can capture your token.
3. **Disable Battery Optimization** for DeepSeek Companion (use the in-app *Battery Settings* button) so the background bridge stays alive when the screen is off.
4. **Install the Watch App (`.rpk`)** onto your Xiaomi Smart Band 9 Pro using your preferred VelaOS / Mi Fitness installer tool.

## Building from Source

### Watch App (`watch/`)
Requires Node.js and `aiot-toolkit` (`2.0.5+`):

```bash
cd watch
npm install
npx aiot build
```

The compiled `.rpk` will be generated in `watch/dist/`.

### Android Companion (`companion/`)
Requires JDK 17, Android SDK `android.jar` (API 32+), `aapt2`, `r8.jar`, and `uber-apk-signer.jar` (paths are configured at the top of `companion/build.sh`):

```bash
cd companion
# Create your own keystore (deepseek-release.jks) or adjust signing flags in build.sh
./build.sh
```

## Project Structure

```text
.
├── watch/                  # VelaOS Quick App source
│   ├── src/
│   │   ├── app.ux
│   │   ├── manifest.json
│   │   ├── common/         # Bridge client, i18n, icons
│   │   └── pages/          # index (chats), chat, keyboard
│   └── package.json
├── companion/              # Zero-dependency Android Companion + LSPosed module
│   ├── app/src/main/
│   │   ├── AndroidManifest.xml
│   │   ├── assets/xposed_init
│   │   ├── java/           # Bridge server, KeepAliveService, DeepSeekHook, UI
│   │   ├── jniLibs/        # arm64-v8a/librscrypto.so
│   │   └── res/
│   ├── build.sh
│   └── xposed-api-82.jar
├── .gitignore
└── README.md
```

## Credits & Disclaimer

- Created by **visEXE** ([Faaaliskas](https://github.com/Faaaliskas)).
- This is an **unofficial** project and is not affiliated with DeepSeek or Xiaomi. Use at your own risk with your own DeepSeek account.
