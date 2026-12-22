# Test Results & Known Limitations

## Build Verification

**Target**: Android 17 (MistOS), POCO M7 5G. GitHub Actions builds the APK; COTG is used as an editor.

**Repair verification:** Static checks passed for XML, TOML, YAML, Kotlin delimiter balance, removal of previously reported invalid API patterns, and preservation of the original CI workflow and pinned toolchain versions. No Android SDK or Gradle is available in the repair workspace. Build and runtime checks remain pending.
**Gradle**: 9.6.1
**AGP**: 9.3.1
**Kotlin**: 2.3.21

### Compilation
- [ ] Clean build (`gradle clean :app:assembleDebug`)
- [ ] No KSP/Room annotation processor errors
- [ ] No duplicate class conflicts (Markwon, OkHttp, Coroutines)
- [ ] ProGuard/R8 release build succeeds

### Runtime Tests (Manual)

| Feature | Status | Notes |
|---------|--------|-------|
| Overlay permission grant | ⏳ Untested | Requires device |
| Pill appears at top center | ⏳ Untested | |
| Drag pill anywhere | ⏳ Untested | |
| Text input → send → stream | ⏳ Untested | |
| Streaming markdown renders | ⏳ Untested | Markwon + Tables |
| Dynamic height expansion | ⏳ Untested | Up to 72% screen |
| Auto-scroll to latest | ⏳ Untested | |
| Scroll up for history | ⏳ Untested | |
| Close (X) / collapse (up-arrow) | ⏳ Untested | |
| Voice input (system) | ⏳ Untested | |
| Moto Shake activation | ⏳ Untested | Requires ROM support |
| Settings screen opens | ⏳ Untested | Compose |
| Model fetch + select | ⏳ Untested | |
| API key save (Keystore) | ⏳ Untested | |
| PhoneChat persists reboot | ⏳ Untested | Room |
| Memory extraction runs | ⏳ Untested | Background |
| Memory retrieval works | ⏳ Untested | Keyword + LLM |
| Export to JSON file | ⏳ Untested | |
| Import from JSON file | ⏳ Untested | |
| Clear conversation | ⏳ Untested | |
| Clear memories | ⏳ Untested | |

## Known Limitations

### Memory System
- **Extraction model**: Uses same NIM model as chat (may be slow/expensive on large models)
- **Relevance filtering**: Two-stage (keyword → LLM) adds latency; keyword fallback may miss semantic matches
- **No embeddings**: Pure text similarity; no vector search
- **Confidence calibration**: Heuristic; not learned

### Networking
- **No retry/backoff**: Single attempt on stream failure
- **Request cancellation**: Flow cancellation closes SSE; device verification pending
- **Fixed timeouts**: 30s connect, 300s read
- **Model capabilities unknown**: No auto-detection of tool calling, JSON mode, etc.

### UI
- **Views + Compose mix**: Settings uses Compose; overlay uses Views
- **No landscape optimization**: Pill width fixed percentage
- **No split-screen awareness**: Overlay may overlap system UI
- **Thinking indicator**: Simple text; no animated spinner

### Persistence
- **Single chat only**: `PhoneChat` hardcoded; no multi-chat UI
- **No migration path**: v4.1 data not auto-migrated (manual JSON)
- **No backup/restore**: `android:allowBackup="false"`

### Assistant Integration
- **RecognitionService stub**: Returns `ERROR_CLIENT`; relies on system voice input activity
- **Moto Shake**: Depends on ROM implementation; not testable without device
- **Keyguard**: `supportsLaunchVoiceAssistFromKeyguard="false"`

### Security
- **No cert pinning**: Relies on system trust store
- **API key in memory**: Decrypted Keystore key held in `NimApiClient` instance
- **Memory sent to NIM**: Relevant memories included in API requests (by design)

## Recommended Next Steps

1. **Device testing** on POCO M7 5G (primary target)
2. **Add retry logic** with exponential backoff in `NimApiClient`
3. **Implement request cancellation** (coroutine job + OkHttp call cancel)
4. **Add model capability detection** (separate `/models` capability endpoint or heuristic)
5. **Optimize memory extraction** (batch, debounce, smaller model)
6. **Add animated thinking indicator** (Lottie or custom View)
7. **Test Moto Shake** on MistOS
8. **Consider pure Compose overlay** for consistency