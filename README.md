# ZOV Monitor — BLE diagnostic Android app

**This is a diagnostic BLE advertising packet recorder, not a drone or threat detector.**
It cannot identify alarm signals until the BLE protocol of the ZOV H231 is verified.

- Works on Android 12–16 (minSdk 31).
- Scans BLE advertisements without GATT connect.
- Defaults to 48:CA:43:BB:68:06 (editable).
- Shows packet counts, RSSI, hexadecimal advertisement data and changes.
- Exports entire received packets log to a local TXT file.
- Scans only while the app screen is visible. There is no background protection or siren.

## APK through GitHub Actions
In GitHub open **Actions** > **Build ZOV Monitor APK**. A push to the
`zov-monitor-apk-build` branch should start the workflow automatically.
After success, open the run's **Artifacts** and download
`zov-monitor-ble-test-apk`. Extract the ZIP and install app-debug.apk.

## Test
Turn on BLE in ZOV H231, give Android Nearby devices permission,
and press 'Начать запись'. Log a normal safe test, then export TXT.
Do not rely on the app for safety-critical warnings.

The exact BLE alarm protocol is not known or implemented.
