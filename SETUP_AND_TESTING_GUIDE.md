# ANYADIVE — Setup & Real-Device Testing Guide

## Architecture & Persistence Overview
- **Cloud AI & TTS**: Firebase AI Logic (`firebase-ai`) + App Check (no hardcoded API keys).
- **Local-Network AI (Optional)**: Ollama server reachable over Wi-Fi (configured inside the **ANYADIVE** tab).
- **Offline Voice**:
  - Permanent cached neural clip replay (Gemini TTS clips saved locally after first play).
  - Bundled `sherpa-onnx` v2.0.4 engine with in-app downloadable models (Kokoro-82M / Piper VITS).
  - Android system `TextToSpeech` fallback.
- **Local Storage**: Room (`voiceEvaluations` benchmarks) + DataStore (persistent voice profile, overlay preferences, Ollama endpoint). **No sign-in is required.** Firestore cloud sync is not enabled in this build.
- **Adaptive Launcher Icon**: Custom foreground (`ic_skydive_anya_icon_1797944457597`) + solid `#0B0E17` background + PNG fallbacks (standard & circular) across `mdpi` through `xxxhdpi`.

## API Keys / Secrets
If you configure any optional third-party API keys, enter them in the **Secrets panel in AI Studio** (never commit keys to source files or `local.properties`). Firebase AI Logic requires no manual Gemini API key.

## Vivo T4 5G / FuntouchOS & Android 15–16 Setup
1. **Allow Restricted Settings (if Accessibility is greyed out after sideloading)**:
   - Open **App Info** → tap **⋮** (top right) → **Allow restricted settings**.
   - Return to **Settings → Accessibility → ANYADIVE** and toggle it **On**.
2. **Keep Floating Anya Alive in the Background**:
   - **App Info → Battery** → choose **Unrestricted** (or enable *High background power consumption*).
   - Enable **Autostart / Background Start** in App Info or iManager.
   - Lock **ANYADIVE** in the Recents switcher.
3. **Display Over Other Apps & Notifications**:
   - Grant **Display over other apps** for the draggable WindowManager overlay, travel FX, and camera blanket peek mode.
   - Allow **Notifications** on Android 13+ for quick *Float / Peek / Stop* controls in the notification shade.
4. **Optional Ollama LAN Mode**:
   - Start Ollama on your laptop/PC on the same Wi-Fi network (`OLLAMA_HOST=0.0.0.0 ollama serve`).
   - Open the **ANYADIVE** tab, enter `http://<YOUR_LAN_IP>:11434`, and tap **Test LAN**.

## Real-Device Acceptance Checklist
1. **Voice Studio**: Preview Sweet Neural (Gemini), On-Device Neural (`sherpa-onnx`), and Android TTS; confirm saving persists across app restarts.
2. **Emotions & Lip-Sync**: Tap multiple expressions and confirm smooth transitions + live PCM RMS bounce.
3. **Floating Overlay & Physics**: Start Floating Anya, drag freely (confirm no snap-back), tap head/cheek/body/feet for distinct reactions, and shake the phone hard to trigger fainted `"STOP!!!"`.
4. **Camera Blanket Peek (DND)**: Say/type `"hide"` or `"don't disturb"` — verify Anya tucks directly beneath the round center front camera cutout under her blanket; tap blanket or say `"come out"` to return.
5. **ANYADIVE Web & YouTube Fact-Check**:
   - Say `"open chrome and search youtube"`.
   - Say `"open youtube and search <topic> and click the 2nd video and check in chrome if it was real"`.
6. **Playful Travel & Tap**: Say `"tap <label>"` while Floating Anya is running — watch her walk (occasionally rock-trip and cry until patted), rocket up, crash/retry, parachute, or slide to the target before tapping.
7. **Rocket Launch Countdown**: Say `"anya get ready it's time to flight"` (space suit + rocket on launch pad + steam puffs), then `"3 2 1"` (or `"blast off"`) to launch upward and parachute back down.
8. **Safety Gate & Emergency STOP**: Verify sensitive actions pause for approval and tapping **Emergency STOP** halts everything immediately.
