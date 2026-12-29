# Skydive for Android

An open-source, safety-first Android AI screen-control assistant inspired by Skydive. Speak or type in **English, Hindi, or Hinglish**, let Skydive read the screen (with passwords redacted), draw glowing on-screen callout highlights, tap/type/scroll across apps, and pause for your approval before high-stakes actions.

## Key Features

- **Fast Offline Local Engine** — Works out of the box with zero API key required for common actions in English, Romanized Hinglish, and Hindi (Devanagari): open apps, timers, alarms, flashlight, settings panels, dialer, SMS/email drafts, battery/time checks, web search, navigation, scrolling, tapping, typing, and element highlighting.
- **Bring-Your-Own AI Brain** — Plug in **Google Gemini** (`gemini-2.5-flash` by default) or any **OpenAI-compatible** endpoint (OpenAI, Groq, OpenRouter, Ollama, LM Studio, vLLM) for multi-step screen understanding and reasoning. API keys are encrypted locally using **Android Keystore (AES-256-GCM)**.
- **Floating Overlay & On-Screen Annotations** — Draggable status bubble with live session countdown (auto-stops after 2–15 minutes), single-tap listen/cancel, double-tap close, always-visible **STOP** pill, and a non-touchable transparent canvas that draws pulsing highlight boxes and callout labels around UI elements.
- **First-Class Safety Gate (`ActionRiskClassifier`)**:
  - Password/PIN fields are redacted locally as `[REDACTED]` before leaving `AccessibilityService`, and Skydive refuses to type into them.
  - Actions touching payments/UPI, sending/posting messages, deletes/uninstalls, security/permissions, or screens with prompt-injection cues pause and ask for **Allow Once / Cancel** — both in-app and via a floating confirmation card.
  - Instant interruptibility: Stop button in the app, Stop pill on the bubble, notification Stop action, and user touch priority.
- **Voice & Hinglish Support** — Wraps Android `SpeechRecognizer` and `TextToSpeech` with script-aware voice selection (`hi-IN` for Devanagari, `en-IN`/`en-US` for English & Hinglish).
- **Activity Log** — Filterable timeline showing every executed, confirmed, blocked, cancelled, or failed action with source (`LOCAL` / `LLM`) and risk badges.

## Sample Commands

| Language | Examples |
| --- | --- |
| **English** | `Open YouTube`, `Set a 5 minute timer`, `Turn flashlight on`, `Open WiFi settings`, `Show me where Dark Mode is`, `What's on my screen?`, `Scroll down`, `Draft SMS to Rohan saying I am on my way` |
| **Hinglish** | `Camera kholo`, `Torch jalao`, `Torch band karo`, `2 min 30 sec ka timer lagao`, `shaam 7:30 baje alarm lagao`, `neeche scroll karo`, `piche jao`, `Save par click karo`, `Battery check` |
| **Hindi** | `कैमरा खोलो`, `५ मिनट टाइमर`, `स्क्रीन पढ़ो`, `नीचे स्क्रॉल` |
| **Multi-step (with API key)** | `Open YouTube and search for lo-fi study beats` |

## Architecture

```text
Voice / Text Input (EN · Hinglish · HI)
            │
            ▼
   AgentOrchestrator (StateFlow)
     ├── LocalIntentParser (offline, instant)
     └── LlmClient (Gemini / OpenAI-compatible JSON actions)
            │
            ▼
   ActionRiskClassifier (SAFE · CONFIRM_REQUIRED · BLOCKED)
     ├── Password redaction + injection heuristics
     └── In-app & floating confirmation card
            │
     ┌──────┴───────────────────────┐
     ▼                              ▼
AndroidActionExecutor      SkydiveAccessibilityService
(Apps, Alarm, Torch,       (Snapshots, Tap, Type, Scroll,
 Settings, Dial, Drafts)    Back/Home, Highlight Bounds)
```

## Download APK (GitHub Actions)

Every push to `main` runs unit tests and builds a debug APK via `.github/workflows/android-build.yml`:

1. Open the **Actions** tab on GitHub.
2. Select the latest **Android CI & APK Build** run.
3. Download the **`skydive-debug-apk`** artifact, unzip `app-debug.apk`, and install on Android 8.0+ (API 26+).

## Building Locally

Requirements: JDK 17+, Android SDK (`compileSdk 35`, `build-tools 35.0.0`), Gradle 8.8 (or Android Studio Ladybug+).

```bash
gradle testDebugUnitTest assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Permissions & Privacy

| Permission | Purpose |
| --- | --- |
| `BIND_ACCESSIBILITY_SERVICE` | Read visible non-password UI nodes and perform requested taps, typing, scrolling, and navigation |
| `SYSTEM_ALERT_WINDOW` | Show floating assistant bubble, highlight overlays, Stop pill, and confirmation cards |
| `RECORD_AUDIO` | Voice command input via Android `SpeechRecognizer` |
| `POST_NOTIFICATIONS` | Foreground service notification with Stop Task / Close Bubble actions |
| `SET_ALARM` / `CAMERA` | Timers/alarms and camera flashlight torch |
| `INTERNET` | Only used when you configure a BYO Gemini or OpenAI-compatible API key |

In **Local Only** mode, no screen content or audio leaves your device through Skydive. Cloud backup is disabled (`allowBackup="false"`).

## Roadmap

- Optional `MediaProjection` frame capture for vision-language models (VLM mode)
- On-device local LLM connector (MediaPipe / llama.cpp)
- Configurable quick-action shortcuts tile & home screen widget
- Multi-step macro replay & voice wake-word option

## License

MIT — see [LICENSE](LICENSE).
