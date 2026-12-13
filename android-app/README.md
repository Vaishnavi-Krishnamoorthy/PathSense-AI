# PathSense AI — Android Application

Accessible Android pedestrian hazard detection app for visually impaired users, built with Kotlin, Jetpack Compose, CameraX, ONNX Runtime Mobile, Android GPS (`LocationManager`), Text-to-Speech, and Retrofit.

## Project Structure

- `app/src/main/java/com/pathsense/ai/ai/` — Member 1 ONNX Runtime Mobile engine (`OnnxHazardDetector`, `OnnxModelManager`, `LetterboxPreprocessor`, `YoloPostProcessor`, `AlertPrioritizer`, `HazardSpeechFormatter`)
- `app/src/main/java/com/pathsense/ai/camera/` — CameraX `ImageAnalysis` pipeline (`HazardImageAnalyzer`)
- `app/src/main/java/com/pathsense/ai/location/` — Native Android GPS & Network location provider (`AndroidGpsProvider`)
- `app/src/main/java/com/pathsense/ai/accessibility/` — `TextToSpeech` + `VibrationEffect` engines (`HazardTtsEngine`, `HapticAlertManager`)
- `app/src/main/java/com/pathsense/ai/data/` — Retrofit API integration with the FastAPI backend (`PathSenseApiService`, `AuthRepository`, `HazardRepository`, `SessionPreferences`)
- `app/src/main/java/com/pathsense/ai/ui/` — TalkBack-first, high-contrast Compose screens (`AuthScreen`, `HomeScreen`, `LiveDetectionScreen`, `NearbyHazardsScreen`, `ReportHazardScreen`, `AccessibilitySettingsScreen`)

## Member 1 ONNX Model Integration

Per `ai-engine/docs/ANDROID.md` and `ai-engine/configs/classes.yaml`:
- Expected input tensor: `[1, 3, 640, 640]` float32 RGB normalized `[0, 1]`, letterboxed with fill `114`.
- Supported classes (index order):
  `open_manhole`, `pothole`, `broken_pavement`, `parked_motorcycle`, `construction_barrier`, `stairs`, `other_sidewalk_obstacle`.
- Place Member 1's exported `best.onnx` in `app/src/main/assets/models/best.onnx` before building, **or** import a `.onnx` file directly on the phone under **Accessibility & Settings → Import Member 1 ONNX Model (.onnx)**.
- No fake or mocked AI predictions are ever generated when a model is absent.

## Build & Unit Tests

```powershell
cd android-app
.\gradlew.bat testDebugUnitTest assembleDebug
```

See [docs/PHYSICAL_DEVICE_TESTING.md](docs/PHYSICAL_DEVICE_TESTING.md) for physical Android device installation and end-to-end validation steps.
