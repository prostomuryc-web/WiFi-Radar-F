package org.example.zovmonitor;

import android.Manifest;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;

import java.util.Collections;
import java.util.Locale;

/**
 * Opt-in low-power PendingIntent scan. It persists discovery diagnostics if
 * the normal process is killed. Does NOT bypass Android service restrictions
 * and does NOT promise live speech from a stopped process.
 */
public final class ZovWakeScan {
    public static final String PREF_ENABLED = "wake_scan_enabled";
    public static final String PREF_STATUS = "wake_scan_status";
    public static final String PREF_LAST_TEXT = "wake_scan_last";
    public static final String PREF_LAST_EPOCH = "wake_scan_epoch";
    public static final String PREF_COUNT = "wake_scan_count";
    public static final String ACTION = "org.example.zovmonitor.WAKE_SCAN_RESULT";

    private ZovWakeScan() {}

    private static PendingIntent callbackIntent(Context context) {
        Intent intent = new Intent(context, ZovWakeReceiver.class).setAction(ACTION);
        // BluetoothLeScanner must be able to populate the callback intent extras.
        return PendingIntent.getBroadcast(context, 901, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
    }

    private static BluetoothLeScanner scanner(Context context) {
        BluetoothManager manager = context.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        return adapter != null && adapter.isEnabled() ? adapter.getBluetoothLeScanner() : null;
    }

    public static boolean start(Context context) {
        if (context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                != PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                != PackageManager.PERMISSION_GRANTED) {
            setStatus(context, "Не хватает разрешений Bluetooth");
            return false;
        }
        try {
            BluetoothLeScanner ble = scanner(context);
            if (ble == null) {
                setStatus(context, "Bluetooth выключен");
                return false;
            }
            String mac = context.getSharedPreferences(ZovMonitorService.PREFS,
                    Context.MODE_PRIVATE).getString(
                    ZovMonitorService.PREF_MAC, ZovMonitorService.DEFAULT_MAC)
                    .toUpperCase(Locale.ROOT);
            ScanFilter filter = new ScanFilter.Builder().setDeviceAddress(mac).build();
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
                    .setReportDelay(0L).build();
            int error = ble.startScan(Collections.singletonList(filter),
                    settings, callbackIntent(context));
            if (error != 0) {
                setStatus(context, "BLE резервный скан: ошибка " + error);
                return false;
            }
            setStatus(context, "Резервный BLE-скан зарегистрирован");
            return true;
        } catch (RuntimeException error) {
            setStatus(context, "Ошибка резервного скана: " + error.getClass().getSimpleName());
            return false;
        }
    }

    public static void stop(Context context) {
        try {
            BluetoothLeScanner ble = scanner(context);
            if (ble != null && context.checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED)
                ble.stopScan(callbackIntent(context));
        } catch (RuntimeException ignored) {
            // Bluetooth may already have turned off.
        }
        setStatus(context, "Резервный скан выключен");
    }

    public static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences(ZovMonitorService.PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(PREF_ENABLED, enabled).apply();
        if (enabled && !start(context)) {
            context.getSharedPreferences(ZovMonitorService.PREFS, Context.MODE_PRIVATE)
                    .edit().putBoolean(PREF_ENABLED, false).apply();
        }
        if (!enabled) stop(context);
    }

    public static String getStatus(Context context) {
        return context.getSharedPreferences(ZovMonitorService.PREFS, Context.MODE_PRIVATE)
                .getString(PREF_STATUS, "Резервный скан не включён");
    }

    static void setStatus(Context context, String status) {
        context.getSharedPreferences(ZovMonitorService.PREFS, Context.MODE_PRIVATE)
                .edit().putString(PREF_STATUS, status).apply();
    }
}
