# SpeakEasy Tutor — 100% Offline Android English Voice Agent (\$0)

A native Android (Kotlin + Jetpack Compose) conversational English tutor for beginners. Everything runs **on-device** for **\$0** (no API keys, no server, no Play Store fee).

## How It Works
- **Two-Way Barge-In ([`AudioCaptureEngine.kt`](app/src/main/java/com/englishtutor/offline/audio/AudioCaptureEngine.kt)):** Captures 16 kHz mono audio with `VOICE_COMMUNICATION` + hardware `AcousticEchoCanceler` and `NoiseSuppressor`. Keeps a 500 ms circular pre-roll buffer so when the learner speaks while the AI is talking, TTS stops immediately and the first word is not clipped.
- **Offline Speech-to-Text ([`VoskSttEngine.kt`](app/src/main/java/com/englishtutor/offline/speech/VoskSttEngine.kt)):** Uses Vosk (`vosk-model-small-en-us-0.15`, ~40 MB) downloaded once inside the app.
- **On-Device AI Brain ([`LocalLlmTutor.kt`](app/src/main/java/com/englishtutor/offline/llm/LocalLlmTutor.kt)):** Uses Google MediaPipe `tasks-genai` to run a quantized `.task` / `.bin` LLM locally with beginner A1–A2 tutoring prompts.
- **Offline Text-to-Speech ([`TtsSpeaker.kt`](app/src/main/java/com/englishtutor/offline/speech/TtsSpeaker.kt)):** Uses Android's built-in `TextToSpeech` with adjustable speed (`Slow 0.75x` / `Norm 0.9x`).

## How to Get the `.apk` (Free)

### Option 1: Android Studio (Local)
1. Open this folder in **Android Studio**.
2. Wait for Gradle sync to finish.
3. Click **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. Copy `app/build/outputs/apk/debug/app-debug.apk` to the Android phone and install it.

### Option 2: GitHub Actions (No Android Studio needed)
1. Push this folder to a free GitHub repository.
2. Open the **Actions** tab → **Build Android APK** → download the `SpeakEasy-Tutor-APK` artifact.

## First-Time Phone Setup
1. Open **SpeakEasy Tutor** on the Android phone.
2. Tap **Download Free Speech Model** (~40 MB, one-time).
3. Download a free MediaPipe-compatible quantized `.task` model onto the phone (for example **Gemma 3 1B** or **Gemma 2 2B** MediaPipe `.task` from Hugging Face / LiteRT) and tap **Select Model File** in the app.
4. Tap **Start Speaking Practice** and grant microphone permission.
