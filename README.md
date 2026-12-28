# VISION Native AI (v11 - Offline Hyper-Realistic Neural Voice Engine)

## Naye Features (v11)
- **Offline Neural Voice Engine (`OfflineNeuralTtsManager.kt`):** Powered by **Sherpa-ONNX v2.0.4** + **Supertonic 3 INT8** (99M params, 24 kHz studio-quality neural TTS, **UTMOS ~4.52**).
- **100% Offline After One-Time Download (~123 MB):** Ek baar app ke andar **DOWNLOAD VOICE (123 MB)** tap karein — uske baad bina internet ke super-realistic Hindi (`hi`) aur English (`en`) voice directly phone ke CPU par chalti hai!
- **10 Studio Voices (F1–F5 Female, M1–M5 Male):** Default `M2 • Male (Deep AI / Jarvis)` voice.
- **3-Tier Smart Engine Priority:** Offline Neural (Supertonic 3) -> ElevenLabs Cloud (optional backup) -> Android System TTS fallback.
- **Real-Time Streaming Playback + Instant Barge-In:** `AudioTrack` PCM streaming with immediate `stop()` interrupt.
- **Live Voice-Reactive Hologram (`VisionHologramView.kt`):** Hologram ki aankhein aur mouth waveform real neural voice ke RMS amplitude ke saath sync hokar animate hoti hain!
- **Voice Controls in Main Screen:** Engine Mode, Speaker Voice (10 presets), Language (`Auto HI/EN`, `Hindi`, `English`), Quality (`Fast 5 steps`, `Realistic 8 steps`, `Ultra Studio 12 steps`), Speech Speed (`0.75x`–`1.45x`), aur **TEST VOICE** button.

## v10 Features (Preserved)
- Live 3D Holographic Humanoid UI (`VisionHologramView.kt`)
- Direct In-App Command Bar (`etQuickCmd` + `SEND`)
- Floating Overlay Orb + Accessibility Phone Control + Notification Reader + Camera Vision

## GitHub Actions Build
Artifact name: **`Vision-Native-AI-APK-v11-Offline-Neural-Voice`**
`sherpa-onnx-2.0.4.aar` Gradle build ke dauran automatically download aur cache ho jaata hai.
