# NEXORA AI 6.0 Local

Private Android floating assistant connected to Ollama on the same phone. No NVIDIA API key, hosted model endpoint, or laptop server.

## Setup

Install Ollama in Termux on the phone, then start it in one Termux session:

    OLLAMA_HOST=127.0.0.1:11434 OLLAMA_NO_CLOUD=1 ollama serve

In another Termux session, download the default model:

    ollama pull qwen3:0.6b

Leave the server running. In NEXORA Settings, fetch local models, select qwen3:0.6b, and save/check connection. Start Ollama again after reboot or if Android stops Termux. The model is downloaded separately, not bundled in the APK. Model download needs internet; local chat works offline once installed. Speech recognition may still use the phone's configured speech engine and internet.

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

NEXORA uses a fixed loopback endpoint with no redirects or API credentials. The Ollama server should stay bound to the loopback address with cloud features disabled. It runs independently of the Android app. A small model can be wrong or slow and may be stopped by Android under memory pressure. Chat and memory are saved locally, and exports are readable JSON. Do not store secrets in conversations or memories. Legacy cloud credentials are removed from preferences when the local configuration is initialized.
