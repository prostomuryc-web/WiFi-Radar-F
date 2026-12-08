# ZOV Monitor 0.3 — experimental BLE viewer

**Diagnostic prototype only, not a validated drone warning system.**
This app does not directly detect aircraft; it displays BLE broadcasts received from a ZOV H231. False negatives and false positives are possible. Scanning stops when app leaves the foreground. Do not rely on it for safety-critical decisions.

## Observed Bluetooth sample packets

* Normal frame: company ID A2 31; status 00 00; ASCII 4BB6804.
* Reported screen alert: A2 31; status 02 00; ASCII DIG 5745 830.
* Second display entry: A2 31; status 01 00; ASCII FPV 8160 723.
* The meaning of the final numeric field is unknown. DIG is kept verbatim because an explicit protocol mapping to DJI has not been validated. RSSI is phone Bluetooth signal strength, not drone distance.

## v0.3
* Separate DIG and FPV cards, showing frequency (MHz), last-received time, and unknown numeric field.
* Each type has its own new-event detection; repeated alternating BLE advertisements do not trigger repeated sound. A gap of 30 seconds or a frequency change starts a new event.
* Journal of last 15 first-seen events and export of entire RAW BLE advertisement log as TXT.
* Optional single tone + Russian speech + vibration per new event. Default OFF. Manual mute and audio test.
* Android 15/16 system bar insets prevent the status clock from covering title.
* Does not run in background or guarantee detection.

## Build
GitHub Actions workflow on branch zov-monitor-apk-build compiles with Java 17, Android SDK 35, Gradle 8.9 and executes plain Java BLE parser tests for normal, DIG, FPV and malformed packets. Download the latest artifact zov-monitor-v03-apk, extract app-debug.apk and install. Version code is 3 with applicationId org.example.zovmonitor. A debug signing key may change between CI runs, requiring uninstall of prior versions (export log first).

Note: No automatic response or enforcement action is performed; no telemetry is sent to any server.
