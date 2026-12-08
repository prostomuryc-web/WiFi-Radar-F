# ZOV Monitor v0.2 — experimental BLE alert candidate test

Android APK for **ZOV H231 BLE advertising packet diagnostics**. This is **not a verified drone detector or a reliable warning system**. Do not rely on the app for safety-critical warnings.

## What was observed in the user's test logs

* At rest, packets included manufacturer ID `A2 31`, status `00 00`, ASCII `4BB6804`.
* During a reported detector alarm, packets included manufacturer ID `A2 31`, status `02 00`, ASCII `DIG 5732 827` or `DIG 5732 819`.
* Only a small sample from one alarm was observed; the precise protocol and meanings of the numeric fields are **unknown**. RSSI is phone Bluetooth signal strength, not drone distance.

## Functions

* BLE scan by configurable device MAC (default `48:CA:43:BB:68:06`).
* Decode manufacturer AD structure `0xFF` for `A2 31`. Show the first two following status bytes and ASCII text.
* Visually mark **possible activation** only on `02 00` and ASCII text starting with `DIG `.
* **Optional** alarm tone, Russian TTS speech and vibration when transitioning to a candidate alert. Disabled by default.
* Test audio button; count received packets and possible transitions.
* Save the full RAW BLE log to TXT for comparison.
* Scan only while the app screen is visible; no background protection. It may miss signals when the screen is off, and produce false positives.

## Build and installation

Android 12–16 (minSdk 31; targetSdk 35). GitHub Actions on branch `zov-monitor-apk-build` compiles the debug APK.

1. Open Actions > Build ZOV Monitor APK > latest successful run.
2. Download `zov-monitor-ble-test-apk` under Artifacts and extract `app-debug.apk`.
3. Install APK and allow Nearby devices.
4. Enable BLE on H231, open app, start scanning and inspect packets.
5. For **safe bench tests only**, optionally enable experimental sound after testing it manually.

**Important:** there is no validated alarm protocol and no connection to the detector via GATT. The app scans BLE advertisements only. It cannot reliably indicate drone type, distance or a true threat.
