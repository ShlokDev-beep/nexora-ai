## 6.0 Local

- Replaced cloud inference with local Ollama streaming and Qwen3 0.6B default.
- Removed NVIDIA key requirements, bounded the prompt and output, disabled thinking.
- Local keyword-based memory; existing database and backup format retained.
- Unchanged Android assistant service, overlay and build toolchain.

# Changelog

## v5.0 (2026-12-22) — Independent Edition

### Architecture
- **Removed** Open WebUI dependency entirely
- **Added** Direct NVIDIA NIM integration (OpenAI-compatible API)
- **Added** Local Room database for chats, messages, memories
- **Added** Intelligent memory system with LLM-based extraction

### Networking
- **New** `NimApiClient` with OkHttp + SSE streaming
- **New** Model fetching from `/v1/models`
- **New** Streaming chat completions via `/v1/chat/completions`
- **New** Graceful error handling (auth, rate limits, network)

### Persistence
- **New** `PhoneChat` singleton conversation (id: `phone_chat`)
- **New** Full message history survives process death & reboot
- **New** Parent-message threading for context management
- **New** Context window limiting (last 20 messages sent to API)

### Memory System
- **New** `MemoryManager` with selective extraction
- **New** Categories: preference, personal, technical, general
- **New** Confidence scoring (0.0–1.0)
- **New** Keyword pre-filtering + LLM relevance ranking
- **New** Duplicate detection (Jaccard similarity > 0.85)
- **New** Access tracking for relevance decay
- **New** Explicit add/delete/clear via Settings

### UI/UX
- **Redesigned** Pill-shaped compact overlay (~56dp height)
- **New** Dynamic vertical expansion (up to 72% screen height)
- **New** Content-driven height (measures rendered messages)
- **New** Auto-scroll to latest, older messages scrollable
- **New** Single thinking indicator during streaming
- **New** Markdown rendering during streaming (Markwon + Tables)
- **New** Drag anywhere on pill/header
- **New** Settings screen (Compose) with model picker, import/export

### Assistant Integration
- **Preserved** `VoiceInteractionService` + `VoiceInteractionSessionService`
- **Preserved** Moto Shake / default assistant activation
- **Preserved** `RecognitionService` stub for metadata compliance
- **Preserved** Voice input via system recognizer

### Security
- **Preserved** Android Keystore AES-GCM for API key
- **New** HTTPS-only to `integrate.api.nvidia.com`
- **New** No cleartext traffic, no cert pinning bypass
- **New** Memory operations validated before apply

### Build
- **minSdk** 28 (was 34)
- **targetSdk** 36
- **AGP** 9.3.1, Kotlin 2.3.21
- **Room** 2.6.1 (KSP)
- **OkHttp** 4.12.0
- **Coroutines** 1.8.1

## v4.1 (Previous) — Native Overlay

- Open WebUI API integration
- Server-side chat/memory
- Hardcoded Tailscale IP
- Rectangular overlay with title bar
- Basic markdown rendering

## Known Limitations

- Memory extraction uses same model as chat (may be slow on large models)
- No TTS (by design)
- No WebView — pure native Views
- Import format requires manual transformation from Open WebUI export
- Model capabilities not auto-detected (tool calling, structured output)