# Setup

## 1. PC server (Windows 11, Python 3.11+)

```powershell
cd pc-server
python -m venv .venv
.venv\Scripts\pip install -e ".[dev]"
copy actions.example.yaml actions.yaml
.venv\Scripts\python -m desk_server --config actions.yaml
```

- The server prints the detected LAN addresses, a **QR code** (single use, valid 5 minutes) and the same data as text for manual entry. Press **Enter** for a fresh QR.
- Several network adapters (VPN, WSL, VMware)? Force the right address: `--host 192.168.1.20`.
- First start: allow Python through Windows Firewall on **private networks** (inbound TCP 8765), or the phone cannot connect.
- Edit `actions.yaml` to add buttons, then restart the server. Only actions listed there can ever run. Scripts must sit in `pc-server/scripts/`.
- Paired phones are stored hashed in `pc-server/devices.json`. Delete the file (or an entry) to revoke.

Run the tests: `.venv\Scripts\python -m pytest`

## 2. Android app (Galaxy S21 FE, Android 14+)

Requirements: JDK 17, Android SDK (platform 36). `android-app/local.properties` must contain `sdk.dir=...` (Android Studio creates it).

```powershell
cd android-app
.\gradlew.bat assembleDebug testDebugUnitTest
```

Install on the phone (enable Developer options → USB debugging, plug it in, accept the RSA prompt):

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\debug\app-debug.apk
```

On-device tests (phone connected): `.\gradlew.bat connectedDebugAndroidTest`

Phone and PC must be on the **same Wi-Fi network**.

## 3. First run

1. Start the server, open **Desk Companion** on the phone.
2. Tap **Scan QR code**, scan the QR in the PC terminal (or type address, port and pairing code).
3. The Stream Deck appears. Tap a button.

## 4. PC stats and "process finished" alerts

- Stats work out of the box (CPU and RAM through psutil). GPU numbers need an **NVIDIA GPU with its driver installed** (NVML ships with the driver). Without one, the PC tab shows "No NVIDIA GPU" and everything else keeps working. CPU temperature is shown as `n/a`: Windows exposes no CPU sensor to psutil.
- To get an alert when a long job ends, add to `actions.yaml` and restart the server:

```yaml
watch:
  - {name: Training run, match: train.py}   # substring of the process name or command line, case-insensitive
```

- Only processes that ran at least 60 s alert. Events are sent to phones connected at that moment; they are not replayed later.
- Open the **PC** tab on the phone. Gauges show "PC offline" whenever the connection drops and resume by themselves.

## 5. Posture & fatigue coach

1. **Download the two MediaPipe model files** (about 9 MB in total, not stored in git) before building the app:

```powershell
cd android-app
powershell -ExecutionPolicy Bypass -File scripts\download-models.ps1
```

   The script writes `face_landmarker.task` and `pose_landmarker_lite.task` into `app/src/main/assets/` and records/verifies their SHA-256 in `scripts/models.sha256`. Then rebuild and reinstall the app. Without the files the Coach tab says exactly which are missing.
2. Update the server so it can show toasts: `pc-server\.venv\Scripts\pip install -e ".[dev]"` (adds `windows-toasts`).
3. Open the **Coach** tab, switch **Monitor my posture and fatigue** on and allow the camera. Put the phone on its stand facing you, plugged in.
4. Tap **Calibrate** and sit the way you *want* to sit for 10 s. A 3 s countdown lets you sit back first. You should see your mirror image with points on your face and shoulders, and "I can see you". The image is only displayed, never saved or sent.
5. Alerts need a calibration. Tuning knobs (thresholds, dwell, cooldown, break length) are all in `coach/baseline/CoachConstants.kt`; they are starting values to adjust after a few days of use.
6. **Also notify my PC** sends the same alert text to a Windows toast (at most one per 10 s). Off by default.

Known limits: low light with a bright monitor behind you, or a camera far off your axis, reduce accuracy. The camera only runs while the app is in the foreground and monitoring is on; it pauses when the phone gets hot.
