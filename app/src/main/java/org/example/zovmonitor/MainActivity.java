package org.example.zovmonitor;

import android.Manifest;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.net.Uri;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputType;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Experimental ZOV H231 BLE advertisement logger with candidate-alert decoding.
 * Only one sample of the candidate status code has been observed.
 * Not a verified life-safety or drone warning system.
 */
public class MainActivity extends Activity {
    private static final String DEFAULT_DEVICE = "48:CA:43:BB:68:06";
    private static final int REQUEST_PERMISSIONS = 10;
    private static final int REQUEST_EXPORT = 11;
    private static final int MAX_PACKETS = 40000;
    private BluetoothLeScanner scanner;
    private boolean scanning;
    private EditText macField;
    private TextView status, details, recent;
    private Button startBtn;
    private CheckBox soundCheck;
    private TextView alarmInfo;
    private TextToSpeech tts;
    private boolean ttsReady;
    private ToneGenerator tone;
    private Vibrator vibrator;
    private boolean previousCandidate;
    private int candidateCount = 0;
    private String latestDecoded = "—";
    private String latestAlarmState = "Нет данных";
    private final StringBuilder log = new StringBuilder();
    private byte[] lastPacket;
    private int count = 0, changes = 0;
    private long lastRender = 0;
    private String latestLine = "Пакетов пока нет.";

    private final ScanCallback callback = new ScanCallback() {
        @Override public void onScanResult(int callbackType, ScanResult result) {
            runOnUiThread(() -> handleResult(result));
        }
        @Override public void onBatchScanResults(List<ScanResult> results) {
            runOnUiThread(() -> { for (ScanResult result : results) handleResult(result); });
        }
        @Override public void onScanFailed(int code) {
            runOnUiThread(() -> {
                scanning = false;
                macField.setEnabled(true);
                status.setText("Ошибка сканирования: " + code);
                startBtn.setText("Начать запись");
            });
        }
    };

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        setupUi();
        initAudio();
    }

    private void initAudio() {
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        try {
            tone = new ToneGenerator(AudioManager.STREAM_ALARM, 100);
        } catch (RuntimeException ignored) {
            tone = null;
        }
        try {
            tts = new TextToSpeech(this, code -> {
                if (code == TextToSpeech.SUCCESS && tts != null) {
                    int result = tts.setLanguage(new Locale("ru", "RU"));
                    ttsReady = result != TextToSpeech.LANG_MISSING_DATA &&
                        result != TextToSpeech.LANG_NOT_SUPPORTED;
                }
            });
        } catch (RuntimeException ignored) {
            ttsReady = false;
        }
    }

    private void playWarning() {
        try {
            if (tone != null) tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1800);
        } catch (RuntimeException ignored) {}
        try {
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createWaveform(
                    new long[]{0, 250, 140, 250, 140, 350}, -1));
            }
        } catch (RuntimeException ignored) {}
        if (ttsReady && tts != null) {
            tts.speak("Внимание! Возможный сигнал БПЛА!",
                TextToSpeech.QUEUE_FLUSH, null, "zov-candidate-alert");
        }
    }

    private void setupUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(244,247,250));
        root.setPadding(dp(18), dp(18), dp(18), dp(14));
        TextView heading = new TextView(this);
        heading.setText("ZOV Monitor — BLE v0.2");
        heading.setTextSize(22);
        heading.setTextColor(Color.rgb(23,39,58));
        heading.setTypeface(null, 1);
        root.addView(heading);
        TextView subtitle = new TextView(this);
        subtitle.setText("ЭКСПЕРИМЕНТ: код 0200 + DIG в пакете может означать срабатывание. Возможны пропуски и ложные тревоги. Запись только при открытом приложении. Не используйте для защиты.");
        subtitle.setTextColor(Color.rgb(88,97,108));
        subtitle.setPadding(0, dp(8), 0, dp(16));
        root.addView(subtitle);
        TextView label = new TextView(this);
        label.setText("Адрес устройства (MAC)");
        root.addView(label);
        macField = new EditText(this);
        macField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        macField.setSingleLine(true);
        macField.setText(DEFAULT_DEVICE);
        root.addView(macField);
        startBtn = new Button(this);
        startBtn.setText("Начать запись");
        startBtn.setOnClickListener(v -> { if (scanning) stopScan(); else startScan(); });
        root.addView(startBtn);
        soundCheck = new CheckBox(this);
        soundCheck.setText("Звуковая тревога (эксперимент, по умолчанию выкл.)");
        soundCheck.setChecked(false);
        root.addView(soundCheck);
        Button trySoundBtn = new Button(this);
        trySoundBtn.setText("Проверить звук и вибрацию");
        trySoundBtn.setOnClickListener(v -> playWarning());
        root.addView(trySoundBtn);
        Button saveBtn = new Button(this);
        saveBtn.setText("Сохранить полный журнал (.txt)");
        saveBtn.setOnClickListener(v -> exportLog());
        root.addView(saveBtn);
        Button clearBtn = new Button(this);
        clearBtn.setText("Очистить журнал");
        clearBtn.setOnClickListener(v -> {
            log.setLength(0); count = 0; changes = 0; lastPacket = null;
            previousCandidate = false; candidateCount = 0;
            latestDecoded = "—"; latestAlarmState = "Нет данных";
            latestLine = "Пакетов пока нет."; render();
        });
        root.addView(clearBtn);
        status = new TextView(this);
        status.setText("Готов к сканированию");
        status.setTextSize(16);
        status.setTextColor(Color.rgb(20,80,115));
        status.setPadding(0, dp(12), 0, dp(12));
        root.addView(status);
        alarmInfo = new TextView(this);
        alarmInfo.setTextSize(20);
        alarmInfo.setTypeface(null, 1);
        alarmInfo.setPadding(0, dp(8), 0, dp(12));
        root.addView(alarmInfo);
        details = new TextView(this);
        details.setTextColor(Color.DKGRAY);
        root.addView(details);
        recent = new TextView(this);
        recent.setTextIsSelectable(true);
        recent.setTextColor(Color.BLACK);
        recent.setTextSize(13);
        recent.setPadding(0, dp(12), 0, 0);
        root.addView(recent);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(root);
        setContentView(scroll);
        render();
    }

    private int dp(int px) {
        return Math.round(px * getResources().getDisplayMetrics().density);
    }

    private boolean havePermissions() {
        return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
            && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
    }

    private void startScan() {
        if (!havePermissions()) {
            requestPermissions(new String[]{
                Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT
            }, REQUEST_PERMISSIONS);
            return;
        }
        String mac = macField.getText().toString().trim().toUpperCase(Locale.ROOT);
        if (!mac.matches("[0-9A-F]{2}(:[0-9A-F]{2}){5}")) {
            Toast.makeText(this, "Проверь Bluetooth-адрес", Toast.LENGTH_LONG).show();
            return;
        }
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            status.setText("Включи Bluetooth в настройках телефона");
            return;
        }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            status.setText("BLE-сканер недоступен");
            return;
        }
        List<ScanFilter> filters = new ArrayList<>();
        filters.add(new ScanFilter.Builder().setDeviceAddress(mac).build());
        ScanSettings settings = new ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .build();
        try {
            scanner.startScan(filters, settings, callback);
            scanning = true;
            macField.setEnabled(false);
            startBtn.setText("Остановить запись");
            status.setText("Запись пакетов... (экран приложения открыт)");
        } catch (SecurityException | IllegalArgumentException e) {
            status.setText("Ошибка запуска: " + e.getMessage());
        }
    }

    private void handleResult(ScanResult r) {
        if (!scanning || r == null || r.getScanRecord() == null) return;
        if (count >= MAX_PACKETS) {
            stopScan();
            status.setText("Достигнут лимит. Сохрани журнал.");
            return;
        }
        byte[] raw = r.getScanRecord().getBytes();
        if (raw == null) return;
        boolean changed = lastPacket != null && !Arrays.equals(lastPacket, raw);
        if (changed) changes++;
        lastPacket = Arrays.copyOf(raw, raw.length);
        count++;
        Packet packet = decodeAdvertisement(raw);
        if (packet != null) {
            latestDecoded = packet.message;
            if (packet.candidate && !previousCandidate) {
                candidateCount++;
                if (soundCheck != null && soundCheck.isChecked()) playWarning();
            }
            previousCandidate = packet.candidate;
            latestAlarmState = packet.candidate
                ? "ВОЗМОЖНОЕ СРАБАТЫВАНИЕ (не подтверждено)"
                : packet.normal ? "Обычный пакет" : "Неизвестный статус";
        }
        String stamp = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(new Date());
        latestLine = stamp + " | RSSI " + r.getRssi() + " dBm | " + toHex(raw)
            + (packet == null ? "" : " | status=" + packet.status
                + " text=" + packet.message + (packet.candidate ? " | ВОЗМОЖНОЕ СРАБАТЫВАНИЕ" : ""))
            + (changed ? " | ИЗМЕНЕНИЕ ПАКЕТА" : "");
        log.append(latestLine).append('\n');
        long now = SystemClock.elapsedRealtime();
        if (now - lastRender > 500) {
            lastRender = now;
            render();
        }
    }

    /** Parse standard BLE AD structures; ignore trailing zero padding from ScanRecord. */
    private static Packet decodeAdvertisement(byte[] raw) {
        int p = 0;
        while (p < raw.length) {
            int length = raw[p] & 0xFF;
            if (length == 0 || p + 1 + length > raw.length) break;
            int type = raw[p + 1] & 0xFF;
            if (type == 0xFF && length >= 5
                && (raw[p + 2] & 0xFF) == 0xA2
                && (raw[p + 3] & 0xFF) == 0x31) {
                int statusA = raw[p + 4] & 0xFF;
                int statusB = raw[p + 5] & 0xFF;
                int textStart = p + 6;
                int textEnd = p + 1 + length;
                while (textEnd > textStart && raw[textEnd - 1] == 0) textEnd--;
                String msg = new String(raw, textStart, textEnd - textStart,
                    StandardCharsets.US_ASCII).trim();
                boolean normal = statusA == 0x00 && statusB == 0x00;
                boolean candidate = statusA == 0x02 && statusB == 0x00
                    && msg.startsWith("DIG ");
                return new Packet(String.format(Locale.ROOT, "%02X%02X",
                    statusA, statusB), msg, normal, candidate);
            }
            p += 1 + length;
        }
        return null;
    }

    private static class Packet {
        final String status;
        final String message;
        final boolean normal, candidate;
        Packet(String status, String message, boolean normal, boolean candidate) {
            this.status = status;
            this.message = message;
            this.normal = normal;
            this.candidate = candidate;
        }
    }

    private static String toHex(byte[] bytes) {
        char[] chars = "0123456789ABCDEF".toCharArray();
        StringBuilder b = new StringBuilder(bytes.length * 2);
        for (byte x : bytes) {
            b.append(chars[(x >>> 4) & 15]).append(chars[x & 15]);
        }
        return b.toString();
    }

    private void render() {
        if (details == null) return;
        if (alarmInfo != null) {
            alarmInfo.setText("Последний пакет: " + latestAlarmState);
            alarmInfo.setTextColor(previousCandidate
                ? Color.rgb(190, 22, 38) : Color.rgb(20, 91, 62));
        }
        details.setText("Пакетов: " + count + " | Изменений RAW: " + changes
            + " | Возможных срабатываний: " + candidateCount
            + "\nРасшифровано: " + latestDecoded
            + "\nЭто тест по двум образцам, не надёжная система оповещения.");
        recent.setText("Последний пакет:\n" + latestLine);
    }

    private void stopScan() {
        if (scanner != null && havePermissions()) {
            try { scanner.stopScan(callback); } catch (SecurityException ignored) {}
        }
        scanning = false;
        macField.setEnabled(true);
        startBtn.setText("Начать запись");
        status.setText("Запись остановлена. Можно сохранить журнал.");
        render();
    }

    private void exportLog() {
        if (log.length() == 0) {
            Toast.makeText(this, "Журнал пуст", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("text/plain");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_TITLE, "zov-ble-log-" + System.currentTimeMillis() + ".txt");
        startActivityForResult(intent, REQUEST_EXPORT);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_EXPORT && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            try (OutputStream stream = getContentResolver().openOutputStream(uri)) {
                if (stream == null) throw new Exception("Не удалось открыть файл");
                String header = "ZOV Monitor v0.2 experimental candidate-alert decoding (not verified).\n"
                    + "MAC: " + macField.getText().toString().trim() + "\n"
                    + "Packets: " + count + "\n\n";
                stream.write(header.getBytes(StandardCharsets.UTF_8));
                stream.write(log.toString().getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this, "Журнал сохранён", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Ошибка сохранения: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == REQUEST_PERMISSIONS) {
            if (havePermissions()) startScan();
            else status.setText("Разреши доступ к устройствам поблизости");
        }
    }

    @Override protected void onStop() {
        super.onStop();
        if (scanning) stopScan();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (tone != null) tone.release();
    }
}
