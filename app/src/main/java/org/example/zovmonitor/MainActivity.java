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
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.view.WindowInsets;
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** ZOV H231 v0.3: experimental, foreground-only diagnostics. NOT a safety alarm. */
public class MainActivity extends Activity {
    private static final String DEFAULT_DEVICE = "48:CA:43:BB:68:06";
    private static final int REQUEST_PERMISSIONS = 10;
    private static final int REQUEST_EXPORT = 11;
    private static final int MAX_PACKETS = 40000;
    private static final long FRESH_MS = 30000L;
    private static final int BLUE = Color.rgb(32, 87, 136);
    private static final int TEXT = Color.rgb(32, 45, 59);
    private static final int MUTED = Color.rgb(107, 118, 130);
    private static final int RED = Color.rgb(172, 37, 45);
    private static final int GREEN = Color.rgb(28, 114, 81);

    private BluetoothLeScanner scanner;
    private boolean scanning;
    private EditText macField;
    private Button startBtn;
    private CheckBox audioCheck;
    private TextView statusView, statsView, lastView, eventView;
    private final Channel dig = new Channel("DIG", "DIG (название из BLE)");
    private final Channel fpv = new Channel("FPV", "FPV");
    private TextToSpeech tts;
    private boolean speechReady;
    private ToneGenerator tone;
    private Vibrator vibrator;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (scanning) {
                render();
                handler.postDelayed(this, 2000L);
            }
        }
    };

    private final StringBuilder packetLog = new StringBuilder();
    private final ArrayDeque<String> recentEvents = new ArrayDeque<>();
    private byte[] lastPacket;
    private int packetCount = 0;
    private int changedCount = 0;
    private int alertEventCount = 0;
    private long lastPacketElapsed = 0L;
    private String latestPacketText = "Пакетов пока нет.";

    private static final class Channel {
        final String key;
        final String label;
        TextView title;
        TextView frequency;
        TextView meta;
        LinearLayout card;
        long seenAt;
        long seenWallTime;
        int frequencyMhz;
        String unknownValue = "";
        Channel(String key, String label) {
            this.key = key;
            this.label = label;
        }
        void clear() {
            seenAt = 0L;
            seenWallTime = 0L;
            frequencyMhz = 0;
            unknownValue = "";
        }
    }

    private final ScanCallback callback = new ScanCallback() {
        @Override public void onScanResult(int callbackType, ScanResult result) {
            runOnUiThread(() -> handleResult(result));
        }
        @Override public void onBatchScanResults(List<ScanResult> results) {
            runOnUiThread(() -> {
                for (ScanResult result : results) handleResult(result);
            });
        }
        @Override public void onScanFailed(int code) {
            runOnUiThread(() -> {
                stopScan();
                statusView.setText("Ошибка BLE-сканирования: " + code);
            });
        }
    };

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        setupUi();
        initAudio();
    }

    private void initAudio() {
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        try {
            tone = new ToneGenerator(AudioManager.STREAM_ALARM, 95);
        } catch (RuntimeException ignored) {
            tone = null;
        }
        try {
            tts = new TextToSpeech(this, code -> {
                if (code == TextToSpeech.SUCCESS && tts != null) {
                    int lang = tts.setLanguage(new Locale("ru", "RU"));
                    speechReady = lang != TextToSpeech.LANG_MISSING_DATA
                            && lang != TextToSpeech.LANG_NOT_SUPPORTED;
                }
            });
        } catch (RuntimeException ignored) {
            speechReady = false;
        }
    }

    private void sound(String message) {
        try {
            if (tone != null) tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1700);
        } catch (RuntimeException ignored) { }
        try {
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createWaveform(
                    new long[]{0, 250, 150, 300, 150, 350}, -1));
            }
        } catch (RuntimeException ignored) { }
        if (tts != null && speechReady) {
            tts.speak(message, TextToSpeech.QUEUE_ADD, null,
                "zov-" + SystemClock.elapsedRealtime());
        }
    }

    private void mute() {
        if (audioCheck != null) audioCheck.setChecked(false);
        try { if (tone != null) tone.stopTone(); } catch (RuntimeException ignored) { }
        try { if (tts != null) tts.stop(); } catch (RuntimeException ignored) { }
        try { if (vibrator != null) vibrator.cancel(); } catch (RuntimeException ignored) { }
    }

    private static GradientDrawable bg(int color, int radius) {
        GradientDrawable result = new GradientDrawable();
        result.setColor(color);
        result.setCornerRadius(radius);
        return result;
    }

    private int dp(int px) {
        return Math.round(px * getResources().getDisplayMetrics().density);
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView result = new TextView(this);
        result.setText(value);
        result.setTextSize(size);
        result.setTextColor(color);
        if (bold) result.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return result;
    }

    private void addChannelCard(LinearLayout root, Channel channel) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(bg(Color.WHITE, dp(14)));
        LinearLayout.LayoutParams outer = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        outer.bottomMargin = dp(12);
        root.addView(card, outer);
        channel.card = card;

        channel.title = text(channel.label, 17, TEXT, true);
        card.addView(channel.title);
        channel.frequency = text("— МГц", 30, BLUE, true);
        channel.frequency.setPadding(0, dp(7), 0, dp(5));
        card.addView(channel.frequency);
        channel.meta = text("Нет полученных пакетов", 13, MUTED, false);
        card.addView(channel.meta);
    }

    private void setupUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.rgb(245, 248, 251));
        scroll.setClipToPadding(false);

        // targetSdk 35 / Android 15+ edge-to-edge: keep content below status bar.
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            view.setPadding(0, bars.top, 0, bars.bottom);
            return insets;
        });

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(20));
        scroll.addView(root);

        TextView heading = text("ZOV Monitor", 26, TEXT, true);
        root.addView(heading);
        TextView subheading = text("H231 · BLE v0.3 · эксперимент", 14, BLUE, true);
        subheading.setPadding(0, dp(3), 0, dp(12));
        root.addView(subheading);

        TextView disclaimer = text(
            "Сканирование только при открытом приложении. Возможны ложные тревоги и пропуски. "
            + "Типы и частоты показываются по данным детектора, а не проверяются телефоном. "
            + "Не использовать как единственный источник предупреждения.",
            13, MUTED, false);
        disclaimer.setPadding(0, 0, 0, dp(14));
        root.addView(disclaimer);

        TextView label = text("Bluetooth-адрес ZOV H231", 14, TEXT, true);
        root.addView(label);
        macField = new EditText(this);
        macField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        macField.setSingleLine(true);
        macField.setText(DEFAULT_DEVICE);
        macField.setTextSize(15);
        root.addView(macField);

        startBtn = new Button(this);
        startBtn.setText("НАЧАТЬ ЗАПИСЬ");
        startBtn.setOnClickListener(v -> {
            if (scanning) stopScan(); else startScan();
        });
        root.addView(startBtn);

        statusView = text("Готов к сканированию", 15, BLUE, true);
        statusView.setPadding(0, dp(8), 0, dp(14));
        root.addView(statusView);

        TextView cardLabel = text("ПОСЛЕДНИЕ ОБНАРУЖЕНИЯ ПО BLE", 13, MUTED, true);
        cardLabel.setPadding(0, dp(3), 0, dp(8));
        root.addView(cardLabel);
        addChannelCard(root, dig);
        addChannelCard(root, fpv);

        audioCheck = new CheckBox(this);
        audioCheck.setText("Звук и голос при новом сигнале (эксперимент)");
        audioCheck.setChecked(false);
        root.addView(audioCheck);

        Button muteButton = new Button(this);
        muteButton.setText("ОТКЛЮЧИТЬ ЗВУК");
        muteButton.setOnClickListener(v -> mute());
        root.addView(muteButton);
        Button soundTest = new Button(this);
        soundTest.setText("ПРОВЕРИТЬ ЗВУК И ВИБРАЦИЮ");
        soundTest.setOnClickListener(v ->
            sound("Проверка оповещения ZOV Monitor. Это тест."));
        root.addView(soundTest);

        statsView = text("", 14, TEXT, false);
        statsView.setPadding(0, dp(14), 0, dp(8));
        root.addView(statsView);

        TextView eventsTitle = text("ЖУРНАЛ НОВЫХ СОБЫТИЙ", 14, TEXT, true);
        eventsTitle.setPadding(0, dp(6), 0, dp(8));
        root.addView(eventsTitle);
        eventView = text("Событий пока нет", 14, TEXT, false);
        eventView.setTextIsSelectable(true);
        eventView.setPadding(dp(12), dp(12), dp(12), dp(12));
        eventView.setBackground(bg(Color.WHITE, dp(12)));
        root.addView(eventView);

        Button saveButton = new Button(this);
        saveButton.setText("СОХРАНИТЬ ПОЛНЫЙ ЖУРНАЛ (.TXT)");
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        saveParams.topMargin = dp(10);
        root.addView(saveButton, saveParams);
        saveButton.setOnClickListener(v -> exportLog());

        Button clearButton = new Button(this);
        clearButton.setText("ОЧИСТИТЬ ЖУРНАЛ");
        clearButton.setOnClickListener(v -> {
            packetLog.setLength(0);
            recentEvents.clear();
            packetCount = 0;
            changedCount = 0;
            alertEventCount = 0;
            lastPacket = null;
            lastPacketElapsed = 0;
            dig.clear();
            fpv.clear();
            latestPacketText = "Пакетов пока нет.";
            render();
        });
        root.addView(clearButton);

        TextView rawTitle = text("ПОСЛЕДНИЙ ПАКЕТ", 13, MUTED, true);
        rawTitle.setPadding(0, dp(12), 0, dp(8));
        root.addView(rawTitle);
        lastView = text("", 12, TEXT, false);
        lastView.setTextIsSelectable(true);
        root.addView(lastView);

        setContentView(scroll);
        render();
    }

    private boolean havePermissions() {
        return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED
            && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
    }

    private void startScan() {
        if (!havePermissions()) {
            requestPermissions(new String[]{
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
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
            statusView.setText("Включи Bluetooth на телефоне");
            return;
        }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            statusView.setText("BLE-сканер недоступен");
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
            startBtn.setText("ОСТАНОВИТЬ ЗАПИСЬ");
            handler.removeCallbacks(ticker);
            handler.postDelayed(ticker, 2000L);
            render();
        } catch (SecurityException | IllegalArgumentException e) {
            statusView.setText("Ошибка запуска: " + e.getMessage());
        }
    }

    private void handleResult(ScanResult result) {
        if (!scanning || result == null || result.getScanRecord() == null) return;
        if (packetCount >= MAX_PACKETS) {
            stopScan();
            statusView.setText("Лимит пакетов. Сохрани журнал.");
            return;
        }
        byte[] raw = result.getScanRecord().getBytes();
        if (raw == null) return;
        boolean changed = lastPacket != null && !Arrays.equals(lastPacket, raw);
        if (changed) changedCount++;
        lastPacket = Arrays.copyOf(raw, raw.length);
        packetCount++;
        long now = SystemClock.elapsedRealtime();
        lastPacketElapsed = now;
        String stamp = dateStamp();
        BlePacketParser.Packet packet = BlePacketParser.parse(raw);
        String parsed = "";
        if (packet != null) {
            parsed = " | status=" + packet.status + " text=" + packet.text;
            if (packet.candidate) {
                Channel channel = "DIG".equals(packet.kind) ? dig : fpv;
                // Separate episode state for each type. Alternating types must not
                // retrigger previously active types with every advertisement.
                boolean newEvent = channel.seenAt == 0
                    || now - channel.seenAt > FRESH_MS
                    || channel.frequencyMhz != packet.frequencyMhz;
                channel.frequencyMhz = packet.frequencyMhz;
                channel.unknownValue = packet.unknownValue;
                channel.seenAt = now;
                channel.seenWallTime = System.currentTimeMillis();
                if (newEvent) {
                    alertEventCount++;
                    String event = stamp + "  " + channel.key
                        + "  " + packet.frequencyMhz + " МГц";
                    recentEvents.addFirst(event);
                    while (recentEvents.size() > 15) recentEvents.removeLast();
                    packetLog.append("EVENT possible BLE detection: ").append(event).append('\n');
                    if (audioCheck.isChecked()) {
                        sound("Внимание! Возможный сигнал БПЛА. Частота "
                              + packet.frequencyMhz + " мегагерц.");
                    }
                }
                parsed += " | POSSIBLE_EVENT:" + channel.key;
            } else if (packet.normal) {
                parsed += " | NORMAL";
            }
        }
        latestPacketText = stamp + " | RSSI " + result.getRssi() + " dBm | "
            + toHex(raw) + parsed + (changed ? " | CHANGE" : "");
        packetLog.append(latestPacketText).append('\n');
        render();
    }

    private static String toHex(byte[] bytes) {
        char[] chars = "0123456789ABCDEF".toCharArray();
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            builder.append(chars[(b >>> 4) & 15]).append(chars[b & 15]);
        }
        return builder.toString();
    }

    private static String dateStamp() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
                .format(new Date());
    }

    private void renderChannel(Channel c) {
        if (c.title == null) return;
        if (c.seenAt == 0) {
            c.frequency.setText("— МГц");
            c.meta.setText("Пакетов этого типа ещё не было");
            c.frequency.setTextColor(BLUE);
            c.card.setBackground(bg(Color.WHITE, dp(14)));
            return;
        }
        long age = SystemClock.elapsedRealtime() - c.seenAt;
        boolean fresh = scanning && age <= FRESH_MS;
        c.frequency.setText(c.frequencyMhz + " МГц");
        c.frequency.setTextColor(fresh ? RED : MUTED);
        c.card.setBackground(bg(fresh ? Color.rgb(255, 242, 240) : Color.WHITE, dp(14)));
        String seen = new SimpleDateFormat("HH:mm:ss", Locale.ROOT)
                .format(new Date(c.seenWallTime));
        c.meta.setText((fresh ? "Получен недавно" : "Нет свежего пакета")
            + " · Последний: " + seen
            + "\nДоп. значение: " + c.unknownValue + " (значение не расшифровано)");
    }

    private void render() {
        if (statsView == null) return;
        renderChannel(dig);
        renderChannel(fpv);
        String current;
        if (!scanning) {
            current = "Запись остановлена · Экран должен быть открыт";
        } else if (packetCount == 0) {
            current = "Сканирование BLE · Ожидание пакетов";
        } else {
            long age = SystemClock.elapsedRealtime() - lastPacketElapsed;
            current = age < FRESH_MS ? "Получаем BLE-пакеты"
                : "Не поступают новые пакеты · Проверь BLE";
        }
        statusView.setText(current);
        statusView.setTextColor(scanning ? GREEN : BLUE);
        statsView.setText("Пакетов: " + packetCount
            + "  ·  Изменений: " + changedCount
            + "  ·  Новых событий: " + alertEventCount
            + "\nОповещение только при появлении типа/частоты или после паузы 30 с.");
        StringBuilder events = new StringBuilder();
        for (String line : recentEvents) {
            if (events.length() > 0) events.append('\n');
            events.append(line);
        }
        eventView.setText(events.length() == 0 ? "Событий пока нет" : events.toString());
        lastView.setText(latestPacketText);
    }

    private void stopScan() {
        handler.removeCallbacks(ticker);
        if (scanner != null && havePermissions()) {
            try { scanner.stopScan(callback); } catch (SecurityException ignored) { }
        }
        scanning = false;
        macField.setEnabled(true);
        if (startBtn != null) startBtn.setText("НАЧАТЬ ЗАПИСЬ");
        render();
    }

    private void exportLog() {
        if (packetLog.length() == 0) {
            Toast.makeText(this, "Журнал пока пуст", Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("text/plain");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_TITLE, "zov-ble-v03-" + System.currentTimeMillis() + ".txt");
        startActivityForResult(intent, REQUEST_EXPORT);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_EXPORT && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            try (OutputStream stream = getContentResolver().openOutputStream(uri)) {
                if (stream == null) throw new Exception("Файл недоступен");
                String header = "ZOV Monitor v0.3 experimental BLE diagnostic log.\n"
                    + "Not a reliable detection or warning system.\n"
                    + "MAC: " + macField.getText().toString().trim()
                    + "\nPackets: " + packetCount
                    + "\nPossible event starts: " + alertEventCount + "\n\n";
                stream.write(header.getBytes(StandardCharsets.UTF_8));
                stream.write(packetLog.toString().getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this, "Журнал сохранён", Toast.LENGTH_LONG).show();
            } catch (Exception e) {
                Toast.makeText(this, "Ошибка: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == REQUEST_PERMISSIONS) {
            if (havePermissions()) startScan();
            else statusView.setText("Разреши доступ к устройствам поблизости");
        }
    }

    @Override protected void onStop() {
        super.onStop();
        if (scanning) stopScan();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacks(ticker);
        mute();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (tone != null) tone.release();
    }
}
