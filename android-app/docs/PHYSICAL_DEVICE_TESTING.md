# Physical Android Device Testing Guide

## 1. Prepare FastAPI Backend (Optional for Online Sync)

Start the FastAPI backend from the `backend/` branch on your development PC:

```powershell
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

If testing over USB with `adb`:

```powershell
adb reverse tcp:8000 tcp:8000
```

Then in the Android app's **Server Settings**, choose **USB (127.0.0.1)** (`http://127.0.0.1:8000/`). If testing over Wi-Fi, enter your PC's LAN IP (e.g. `http://192.168.1.50:8000/`).

## 2. Provide Member 1's ONNX Model

Either:
1. Copy Member 1's `best.onnx` into `android-app/app/src/main/assets/models/best.onnx` and rebuild, **or**
2. Push `best.onnx` to the phone (`adb push best.onnx /sdcard/Download/best.onnx`) and load it in **Accessibility & Settings → Import Member 1 ONNX Model (.onnx)**.

## 3. Install & Verify on Physical Phone

1. Enable **Developer Options** and **USB Debugging** on the Android device.
2. Confirm visibility: `adb devices`.
3. Install debug APK:
   ```powershell
   cd android-app
   .\gradlew.bat installDebug
   ```
4. Verify all core flows on device:
   - Grant Camera, Microphone (`RECORD_AUDIO`), and Fine Location permissions.
   - Verify welcome TTS announcement (`"Welcome to PathSense AI."`) and **Voice Command Dock** (`Speak Command` + `Help`).
   - Test voice commands: `"Find nearby hazards"`, `"Are there any potholes nearby?"`, `"Tell me about the next hazard"`, `"Report a pothole"` → describe → `"Yes"`, `"Start navigation"`, `"Open my profile"`, `"Open settings"`, `"Go back"`, `"Help me"`.
   - Test offline speech recognition by turning on Airplane Mode and saying `"Help me"`, `"Go back"`, `"Repeat"`, and `"Emergency assistance"` → `"Confirm emergency"`.
   - Confirm live CameraX preview and ONNX latency badge (`ONNX: XX ms`).
   - Confirm directional & high-severity audio alerts (`"Warning! Pothole detected ahead."`, `"Motorcycle on your right."`, `"Path blocked on your left."`, `"Step down ahead."`).
   - Enable **TalkBack** (`Settings → Accessibility → TalkBack`) and navigate Home, Route Guidance, Nearby Hazards, Report Hazard, Profile, and Settings screens.
   - Verify GPS lock outdoors and test Nearby Hazards + Community Report submission.
