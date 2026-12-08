# ZOV Monitor v0.4 — experimental BLE receiver

This app is a diagnostic display for ZOV H231 BLE advertisements, **not a validated drone detector or a reliable warning system**. BLE may miss packets even while the background service is running. It should not be used for safety-critical decision-making.

## New in 0.4
* The observed BLE text prefix "DIG" is displayed as "DJI" at the user's request. This is a **UI label mapping only**, not a verified official protocol definition. RAW logs preserve DIG.
* Manufacturer ID A2 31; status 0200/DIG and 0100/FPV from observed logs.
* Each type+frequency pair has its own entry, e.g. DIG:5834, DIG:5800, FPV:8160. An event triggers on first packet or after 30 seconds without packets from the **same pair**.
* A digit from the additional field is displayed as **tentative detector level**: DIG 5745 827 → 8; FPV 8160 723 → 7. The correspondence is inferred from sample display photos and is not officially documented. Remaining digits remain uninterpreted. Bluetooth RSSI is not drone signal strength.
* User-started Android foreground service using \`connectedDevice\` service type keeps BLE scans active when you leave the app or lock screen, while Android/OEM allows. Persistent notification with STOP button.
* Separate high-priority public alert notifications are intended to be visible on a locked screen, if user permission and device lockscreen notification settings allow. Alert sound/TTS/vibration require opt-in; disabled initially.
* Same package ID as earlier versions; background service stores last 5000 RAW packets and up to 75 events (all in memory; service termination or device reboot can lose data).
* The app does not auto-run after reboot.

## Setup on Xiaomi/Poco
1. Give app **Nearby devices** and **Notifications** permission.
2. Tap **НАЧАТЬ ФОНОВЫЙ МОНИТОРИНГ** while the app is visible. Check the persistent ZOV notification.
3. In Phone Settings > Apps > ZOV Monitor > Battery, select **No restrictions** or the equivalent (wording varies). In Notifications, enable alerts and *Show on lock screen*.
4. You can lock the screen. Android may still throttle scans or stop the service due to battery policies; do not assume guaranteed continuous monitoring.
5. For test only, enable audio. Alert notifications are based on BLE candidate patterns and can be false.

## Build
GitHub Actions \`zov-monitor-apk-build\` produces \`zov-monitor-v04-apk\` including \`app-debug.apk\` after parser self-tests. If the debug signature changes between CI builds, uninstall the earlier build after exporting its log.

## Risks
Only candidate BLE patterns have been reverse-engineered from a handful of samples. Neither the displayed aircraft classification nor level indicates independently verified drone type, distance, direction, or danger. Lock-screen visibility depends on Android permissions and Poco HyperOS settings.
