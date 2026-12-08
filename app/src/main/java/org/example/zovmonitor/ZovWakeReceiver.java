package org.example.zovmonitor;

import android.appwidget.AppWidgetManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanResult;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;

/** Minimal persistent breadcrumb; no background FGS launch or voice alarms. */
public final class ZovWakeReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !ZovWakeScan.ACTION.equals(intent.getAction())) return;
        if (!context.getSharedPreferences(ZovMonitorService.PREFS, Context.MODE_PRIVATE)
                .getBoolean(ZovWakeScan.PREF_ENABLED, false)) return;

        int error = intent.getIntExtra(BluetoothLeScanner.EXTRA_ERROR_CODE, 0);
        if (error != 0) {
            ZovWakeScan.setStatus(context, "Резервный BLE: ошибка " + error);
            return;
        }
        @SuppressWarnings("deprecation")
        ArrayList<ScanResult> results = intent.getParcelableArrayListExtra(
                BluetoothLeScanner.EXTRA_LIST_SCAN_RESULT);
        if (results == null || results.isEmpty()) return;
        String expected = context.getSharedPreferences(ZovMonitorService.PREFS,
                Context.MODE_PRIVATE).getString(
                ZovMonitorService.PREF_MAC, ZovMonitorService.DEFAULT_MAC);
        for (ScanResult scan : results) {
            try {
                if (scan == null || scan.getDevice() == null ||
                        !expected.equalsIgnoreCase(scan.getDevice().getAddress()) ||
                        scan.getScanRecord() == null) continue;
                BlePacketParser.Packet packet =
                        BlePacketParser.parse(scan.getScanRecord().getBytes());
                String detail = packet == null ? "unknown advertising" :
                        packet.text.isEmpty() ? "normal BLE status=" + packet.status :
                        packet.text + " · status=" + packet.status;
                String stamp = new SimpleDateFormat("HH:mm:ss", Locale.ROOT)
                        .format(new Date());
                String text = stamp + " · ZOV BLE " + scan.getRssi() +
                        " dBm · " + detail;
                android.content.SharedPreferences pref =
                    context.getSharedPreferences(ZovMonitorService.PREFS,
                            Context.MODE_PRIVATE);
                pref.edit().putString(ZovWakeScan.PREF_LAST_TEXT, text)
                    .putLong(ZovWakeScan.PREF_LAST_EPOCH, System.currentTimeMillis())
                    .putInt(ZovWakeScan.PREF_COUNT,
                            pref.getInt(ZovWakeScan.PREF_COUNT, 0) + 1)
                    .apply();
            } catch (RuntimeException ignored) {
                // Invalid packet or missing runtime Bluetooth permission.
            }
        }
        try { ZovWidgetProvider.updateAll(context); }
        catch (RuntimeException ignored) {}
    }
}
