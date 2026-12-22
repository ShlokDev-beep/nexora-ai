# NEXORA AI v5

Private, cloud-powered Android AI assistant. Floating overlay interface backed by NVIDIA NIM.

## Features

- **Floating pill overlay** — Compact, draggable, dynamically expands with conversation
- **NVIDIA NIM integration** — Direct HTTPS API, streaming responses, model selection
- **Persistent PhoneChat** — Single conversation survives reboots, process death
- **Intelligent local memory** — Selective extraction, relevance-ranked retrieval, no external embeddings
- **Secure credentials** — API key encrypted via Android Keystore (AES-GCM)
- **Voice activation** — Moto Shake / default assistant integration
- **Markdown rendering** — Headings, code blocks, tables, lists via Markwon
- **Import/Export** — JSON migration from Open WebUI or backup

## Requirements

- Android 9+ (API 28)
- NVIDIA NIM API key (get one at https://build.nvidia.com)
- Overlay permission (granted on first launch)
- Microphone permission (for voice input)

## Build

### Code On The Go (on device)

1. Import project folder
2. Edit project files in COTG. KSP2 may not compile locally on COTG.
3. Push to GitHub Actions to compile and install the resulting APK.

### GitHub Actions / CLI

The workflow provisions Gradle 9.6.1, Java 17 and Android SDK 36. The source archive does not include a complete Gradle wrapper.

```bash
gradle :app:assembleDebug
```

## Setup

1. Launch app → grants overlay permission
2. Tap floating pill → Settings (gear icon)
3. Enter your NVIDIA NIM API key
4. Fetch models → select one
5. Optionally enable automatic memory, then tap Connect. Reopen the overlay after closing Settings.

## Usage

- **Moto Shake** (or long-press power/home) → opens overlay
- **Tap pill** → type or voice input
- **Auto-expands** → shows history, scrolls to latest
- **Drag** → move anywhere on screen
- **Settings** → gear icon in expanded view
- **Close** → X closes the overlay; the up-arrow collapses to the pill

## Architecture

```
NexoraOverlayService (Foreground Service)
    ├── WindowManager overlay (View-based)
    ├── NexoraOverlayViewModel (Lifecycle-aware)
    ├── NexoraRepository (Room DAOs)
    │   ├── Chat (PhoneChat singleton)
    │   ├── Message (local persistence)
    │   └── Memory (local facts)
    ├── NimApiClient (OkHTTP + SSE streaming)
    └── MemoryManager (LLM-based extraction + keyword relevance)
```

## Data Storage

All data stored locally in Room database (`nexora_database`):
- `chats` — PhoneChat metadata
- `messages` — Full conversation history
- `memories` — Extracted facts with confidence scores

API key encrypted in `SharedPreferences` via Android Keystore.

## Migration from Open WebUI

1. Export conversations/memories from Open WebUI as JSON
2. Transform to NEXORA format (see `MIGRATION.md`)
3. In Settings → Import Data (select JSON file)

## Privacy

- No telemetry, no tracking
- Conversations + relevant memories sent to NVIDIA NIM only
- API key is encrypted at rest; it is sent in the HTTPS Authorization header to NVIDIA for authentication
- Automatic memory is opt-in. The Room database and exported JSON are not encrypted by the app.
- No local model execution

## License

Personal project. Not for commercial distribution.