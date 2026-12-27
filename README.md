# VISION Native AI (v9 - Live Sci-Fi HUD + Response/Control Fix)

## Naye Features & Fixes (v9)
- **Live Animated Sci-Fi HUD (`VisionHudView.kt`):** Main screen ab rotating cyan/green radar arcs, futuristic grid background, aur live pulsing waveform bars ke saath aata hai.
- **No-Response Bug Fixed (`VisionBrain.kt`):**
  - Clean JSON stripping (` ```json ` wrapper hata kar parse karta hai).
  - Agar model plain text bheje toh crash/silent hone ki jagah direct bolkar sunata hai.
  - OkHttp timeout 20s/30s set kiya hai aur HTTP error codes (e.g., 400/403/429) exact Toast mein dikhte hain.
- **Live Permission Diagnostic:** Main screen par real-time status dikhta hai: `Overlay: ON/OFF | Accessibility: ON/OFF | Notif: ON/OFF`.

## GitHub Actions Build
Artifact name: **`Vision-Native-AI-APK-v9-SciFiHUD-Fix`**
