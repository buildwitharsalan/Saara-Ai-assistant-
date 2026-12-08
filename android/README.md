# SAARA Android

This project wraps the existing private SAARA web workspace in an Android app and adds an opt-in foreground wake-phrase service.

## Build
GitHub Actions builds a debug APK on pushes affecting `android/**` or by manually running **Build SAARA Android APK**. Download the `SAARA-Android-debug` artifact from the successful workflow run.

## Current capabilities and limits
- Loads the existing SAARA web app: https://buildwitharsalan.github.io/Saara-Ai-assistant-/
- Optional foreground microphone service listens for Hey SAARA / SAARA listen / Hello SAARA.
- Uses Android on-device speech recognition when available; otherwise Android's configured speech recognition service. Availability, language support, network use, and battery behaviour depend on the device.
- Microphone listening is opt-in, visible via an ongoing notification, and can be stopped by force-stopping the app or disabling it in the app.
- Android may stop microphone services under battery or background restrictions. This is not a guaranteed 24/7 always-on hotword engine.
- This app does not answer ordinary carrier SIM calls. That requires default-dialer/call-screening eligibility or a separate telephony provider such as a configured Exotel number.
- No API secrets are included in the Android source.
