# NEXORA AI 6.0 Local

Private Android floating assistant connected to Ollama on the same phone. No NVIDIA API key, hosted model endpoint, or laptop server.

## Setup

Install and open Termux, install Ollama at its standard executable path ($PREFIX/bin/ollama), and edit ~/.termux/termux.properties to contain:

    allow-external-apps = true

Run termux-reload-settings in Termux. This enables command execution for apps explicitly granted Termux's RUN_COMMAND permission, so grant it only to trusted apps. In NEXORA Settings tap "Allow automatic Ollama startup", approve the Android permission (under App permissions > Additional permissions if necessary), then tap Fetch models. NEXORA starts a fixed Ollama command in Termux's background, with loopback binding and cloud features disabled, and waits for the local API. When the server is already running, it is reused. If the server stops, the next fetch or chat attempts to restart it. No root or boot service is needed.

With the local server running, download the model once in Termux:

    ollama pull qwen3:0.6b

Fetch models again and select qwen3:0.6b. Save/check connection. The server is started on demand rather than at boot; Android may stop Termux under memory pressure, and may restrict background launches. If a launch is blocked, open NEXORA Settings and tap Fetch models. Use a trusted local Ollama server only; an existing server should also be configured with OLLAMA_NO_CLOUD=1. The model is downloaded separately, not bundled in the APK. Model download needs internet; local chat works offline once installed. Speech recognition may still use the phone's configured speech engine and internet.

## Features

- Existing orange/black floating overlay, drag, expand, voice input and default assistant activation.
- Streaming native Ollama chat with thinking disabled, 2,048-token context and up to 256 generated tokens.
- Full local Room chat history; only a bounded recent window and up to three matching memories are passed to the model.
- Optional local memory for short preferences and explicit remember requests, with simple keyword recall and best-effort sensitive-data filtering. No model calls for memory.
- JSON backup, import and clear operations. Existing database and exports remain compatible.

## Build and install

GitHub Actions provisions Java 17, Android SDK 36 and Gradle 9.6.1 and uploads the debug APK as Nexora-AI. Run locally with Gradle:

    gradle :app:assembleDebug

The app retains the package ID com.nexora.quickai; Android requires an APK signed with the same key to update in place. Export your data before uninstalling if the previous signing key differs. Install the APK, set NEXORA as Digital Assistant, and grant overlay permission.

## Privacy and limitations

NEXORA uses a fixed loopback endpoint with no redirects or API credentials. The Ollama server should stay bound to the loopback address with cloud features disabled. Ollama still runs in Termux independently of the Android app. The app can start it through a fixed command after explicit permission; prompts never become shell commands. A small model can be wrong or slow and may be stopped by Android under memory pressure. Chat and memory are saved locally, and exports are readable JSON. Do not store secrets in conversations or memories. Legacy cloud credentials are removed from preferences when the local configuration is initialized.
