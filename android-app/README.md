# PathSense AI — Android Application (Phase 3: Voice-First Accessibility)

Voice-first Android pedestrian hazard detection and navigation app for blind and visually impaired users, built with Kotlin, Jetpack Compose, CameraX, ONNX Runtime Mobile, Android GPS (`LocationManager`), Compass (`SensorManager`), Speech-to-Text (`SpeechRecognizer`), Text-to-Speech (`TextToSpeech`), and Retrofit.

## Voice-First Architecture

- **Persistent Voice Command Dock** (`app/src/main/java/com/pathsense/ai/ui/components/VoiceCommandDock.kt`): Pinned across all screens (`Auth`, `Home`, `Live Detection`, `Nearby Hazards`, `Route Guidance`, `Report Hazard`, `Profile`, `Accessibility & Settings`), providing a single 60dp+ **Speak Command** button, **Help** button, live speech status, and keyboard shortcuts (`F1`, `MediaRecord`, `Alt + V`).
- **Speech-to-Text Manager** (`app/src/main/java/com/pathsense/ai/voice/VoiceRecognitionManager.kt`):
  - Uses Android `SpeechRecognizer.createOnDeviceSpeechRecognizer` on Android 12+ (`API 31+`) when on-device recognition is installed, falling back to `SpeechRecognizer.createSpeechRecognizer` with `RecognizerIntent.EXTRA_PREFER_OFFLINE`.
  - Runs on demand only (never records continuously in the background) and waits for TTS prompt utterances to complete before opening the microphone.
  - Monitors live `onRmsChanged` dB to detect noisy environments and maps recognition errors (`ERROR_NO_MATCH`, `ERROR_SPEECH_TIMEOUT`, `ERROR_NETWORK`, `ERROR_INSUFFICIENT_PERMISSIONS`) to clear spoken recovery prompts.
- **Natural-Language Parser & Multi-Turn Dialogue** (`VoiceCommandParser.kt`, `VoiceDialogueManager.kt`):
  - Parses natural-language navigation, hazard search, conversational reporting, route guidance, speech controls, and confirmed emergency assistance.
  - Enforces a two-step spoken confirmation gate for hazard report submission (`"Should I submit this report?"`) and emergency assistance (`"Confirm emergency"`).
- **Text-to-Speech Engine** (`app/src/main/java/com/pathsense/ai/accessibility/HazardTtsEngine.kt`):
  - Uses Android `TextToSpeech` with `AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY`, `QUEUE_FLUSH` preemption for high-severity hazards, and configurable **Speech Speed** (`0.8x–1.6x`), **Volume** (`20%–100%`), **Pitch**, and device **Language**.
- **Accessible Route Navigation** (`RouteNavigationEngine.kt`, `CompassHeadingProvider.kt`, `DestinationLookupHelper.kt`, `RouteNavigationScreen.kt`):
  - Real GPS Haversine distance + bearing + rotation-vector compass relative turn instructions, route-corridor hazard alerts from `/api/hazards/nearby`, GPS accuracy warnings, and an explicit non-safety-guarantee disclaimer.
- **On-Device AI Hazard Detection** (`OnnxHazardDetector.kt`, `LetterboxPreprocessor.kt`, `YoloPostProcessor.kt`, `AlertPrioritizer.kt`):
  - Coordinates with Member 1's `[1, 3, 640, 640]` ONNX YOLO contract (zero synthetic predictions when no `.onnx` model is present).

## Supported Voice Commands

| Voice Command Examples | Action | Offline? |
| --- | --- | --- |
| `"Open home"`, `"Go back"` | Navigate home or return to previous screen | Yes |
| `"Help me"`, `"Repeat instructions"`, `"Repeat"` | Speak available commands, screen instructions, or last alert | Yes |
| `"Start detection"`, `"Open camera"` | Open CameraX + ONNX live hazard scanner | Yes |
| `"Start navigation"`, `"Navigate to <place>"`, `"Stop navigation"`, `"Where am I"` | Spoken turn-by-turn or Guided Walk route guidance | Guided Walk: Yes; Address lookup: Network |
| `"Find nearby hazards"`, `"Are there any potholes nearby?"`, `"Tell me about the next hazard"` | Query `/api/hazards/nearby` and step through results | Requires Network |
| `"Report a hazard"`, `"Report a pothole"` | Conversational reporting (category → description → `"Yes"` confirm → submit) | Requires Network + Login |
| `"Open my profile"`, `"Open settings"` | Open Profile (with spoken summary) or Accessibility Settings | Yes |
| `"Speak faster"`, `"Speak slower"`, `"Louder"`, `"Quieter"`, `"Mute voice"` | Adjust TTS rate, volume, or mute state | Yes |
| `"Emergency assistance"` → `"Confirm emergency"` | Announce GPS coordinates & emergency guidance (confirmation-gated) | Yes |

## Accessibility & Privacy Controls

- **TalkBack & Screen-Reader Support**: Semantic `contentDescription`, `heading()`, `Role`, `stateDescription`, polite/assertive `liveRegion` banners, TalkBack coordination mode, large 60dp–94dp touch targets, Ultra High-Contrast black/yellow theme, Large Text scale boost, and keyboard submission (`ImeAction.Done`) / shortcut triggers.
- **Permissions Used**:
  - `CAMERA` — Live sidewalk obstacle scanning.
  - `RECORD_AUDIO` — On-demand voice commands (no raw audio saved or uploaded to backend).
  - `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` — Real GPS coordinates for nearby hazards, reports, and route guidance.
  - `INTERNET` / `ACCESS_NETWORK_STATE` — FastAPI backend sync and optional address geocoding.
  - `VIBRATE` — Haptic hazard patterns.
- **Privacy Safeguards**: Never stores raw voice audio, never uploads audio recordings, redacts `Authorization`/`Cookie` headers from HTTP logs, never fabricates AI detections or GPS coordinates, and requires explicit voice confirmation before submitting reports or announcing emergency guidance.

## Offline Limitations

- **Works offline**: Help, Back, Repeat, Home, Profile, Settings, Live Camera ONNX detection (when `best.onnx` is loaded), Guided Walk compass/GPS warnings, and confirmed Emergency GPS readout.
- **Device-dependent offline STT**: Offline speech recognition relies on Android 12+ on-device recognition (`SpeechRecognizer.isOnDeviceRecognitionAvailable`) or an installed system offline speech pack; if neither is installed on the phone, the app reports the network requirement clearly and keeps all TalkBack/touch controls usable.
- **Requires network**: Community hazard search (`/api/hazards/nearby`), hazard report submission (`/api/reports`), authentication, and street address geocoding.

## Installation & Testing

1. Open `android-app/` in Android Studio or run from PowerShell:
   ```powershell
   cd android-app
   .\gradlew.bat testDebugUnitTest lintDebug assembleDebug --no-daemon
   ```
2. For physical device installation (`adb devices` showing your phone):
   ```powershell
   .\gradlew.bat installDebug
   ```
   See [docs/PHYSICAL_DEVICE_TESTING.md](docs/PHYSICAL_DEVICE_TESTING.md) for backend USB reverse forwarding (`adb reverse tcp:8000 tcp:8000`) and Member 1 `.onnx` model placement.
