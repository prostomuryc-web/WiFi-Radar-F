package org.example.zovmonitor;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * User-started foreground BLE receiver for ZOV H231.
 * Not a verified safety-critical alert mechanism. Android/OEM may restrict scanning.
 */
public class ZovMonitorService extends Service {
    public static final String ACTION_START = "org.example.zovmonitor.START";
    public static final String ACTION_STOP = "org.example.zovmonitor.STOP";
    public static final String ACTION_SOUND = "org.example.zovmonitor.SOUND";
    public static final String EXTRA_MAC = "mac";
    public static final String EXTRA_SOUND = "sound";
    public static final String PREFS = "zovmonitor-v04";
    public static final String PREF_MAC = "mac";
    public static final String PREF_SOUND = "sound";
    public static final String PREF_DJI = "alert_dji";
    public static final String PREF_FPV = "alert_fpv";
    public static final String PREF_THRESHOLD = "alert_threshold";
    public static final String PREF_LIVE_ONLY = "display_only_recent_ble";
    // Existing alerts remain enabled unless user explicitly adjusts the slider.
    public static final int DEFAULT_THRESHOLD = 1;
    public static final String DEFAULT_MAC = "48:CA:43:BB:68:06";

    private static final String MONITOR_CHANNEL = "zov_monitor_running_04";
    private static final String ALERT_CHANNEL = "zov_monitor_alert_04";
    private static final int SERVICE_NOTIFICATION_ID = 114;
    private static final int MAX_LOG = 5000;
    private static final int MAX_EVENTS = 75; // in-memory subset; 250 events persist on device
    public static final long FRESH_MS = 30000L;

    private static volatile ZovMonitorService instance;
    private static volatile Snapshot stoppedSnapshot = Snapshot.empty();
    private static volatile String stoppedLog = "";
    private static volatile List<BleSample> stoppedSamples = Collections.emptyList();

    public static final class Detection {
        public final String rawKind;
        public final String displayKind;
        public final int frequencyMhz;
        public final String extra;
        public final int tentativeLevel;
        public final long lastElapsed;
        public final long lastTime;
        public final int packets;

        Detection(String rawKind, String displayKind, int mhz, String extra,
                  int level, long lastElapsed, long lastTime, int packets) {
            this.rawKind = rawKind;
            this.displayKind = displayKind;
            this.frequencyMhz = mhz;
            this.extra = extra;
            this.tentativeLevel = level;
            this.lastElapsed = lastElapsed;
            this.lastTime = lastTime;
            this.packets = packets;
        }
    }

    public static final class Snapshot {
        public final boolean running;
        public final boolean scanning;
        public final String status;
        public final String mac;
        public final int packets;
        public final int changes;
        public final int eventsCount;
        public final long lastElapsed;
        public final int bleRssiDbm;
        public final String latestLine;
        public final List<Detection> detections;
        public final List<String> events;

        Snapshot(boolean running, boolean scanning, String status, String mac,
                 int packets, int changes, int eventsCount, long lastElapsed,
                 int bleRssiDbm, String latestLine,
                 List<Detection> detections, List<String> events) {
            this.running = running;
            this.scanning = scanning;
            this.status = status;
            this.mac = mac;
            this.packets = packets;
            this.changes = changes;
            this.eventsCount = eventsCount;
            this.lastElapsed = lastElapsed;
            this.bleRssiDbm = bleRssiDbm;
            this.latestLine = latestLine;
            this.detections = Collections.unmodifiableList(detections);
            this.events = Collections.unmodifiableList(events);
        }

        static Snapshot empty() {
            return new Snapshot(false, false, "Мониторинг не запущен",
                    DEFAULT_MAC, 0, 0, 0, 0L, BleLinkQuality.NO_RSSI,
                    "Пакетов нет", new ArrayList<>(), new ArrayList<>());
        }
    }

    private static final class MutableDetection {
        String rawKind;
        String displayKind;
        int frequencyMhz;
        int tentativeLevel;
        String extra;
        long lastElapsed;
        long lastTime;
        int packets;
        final SignalEscalation escalation = new SignalEscalation();
        Detection freeze() {
            return new Detection(rawKind, displayKind, frequencyMhz, extra,
                    tentativeLevel, lastElapsed, lastTime, packets);
        }
    }

    private final Object lock = new Object();
    private final LinkedHashMap<String, MutableDetection> detections = new LinkedHashMap<>();
    private final ArrayDeque<String> events = new ArrayDeque<>();
    private final ArrayDeque<String> packetLines = new ArrayDeque<>();
    private final ArrayDeque<BleSample> samples = new ArrayDeque<>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean widgetUpdatePending;
    private long lastWidgetUpdateElapsed;
    private static final long WIDGET_UPDATE_INTERVAL_MS = 3500L;
    private final Runnable widgetFlush = new Runnable() {
        @Override public void run() {
            synchronized (ZovMonitorService.this) {
                widgetUpdatePending = false;
                lastWidgetUpdateElapsed = SystemClock.elapsedRealtime();
            }
            try { ZovWidgetProvider.updateAll(ZovMonitorService.this); }
            catch (RuntimeException ignored) {
                // A missing or restricted launcher widget must not interrupt BLE.
            }
        }
    };

    /** Coalesce bursts: at most one widget refresh approximately each 3.5 seconds. */
    private synchronized void requestWidgetUpdate() {
        if (widgetUpdatePending) return;
        long elapsed = SystemClock.elapsedRealtime() - lastWidgetUpdateElapsed;
        long wait = lastWidgetUpdateElapsed == 0 ? 0
                : Math.max(0, WIDGET_UPDATE_INTERVAL_MS - elapsed);
        widgetUpdatePending = true;
        handler.postDelayed(widgetFlush, wait);
    }
    private BluetoothLeScanner bleScanner;
    private boolean scanning;
    private String mac = DEFAULT_MAC;
    private String status = "Запуск мониторинга";
    private byte[] lastPacket;
    private long lastPacketElapsed;
    private int bleRssiDbm = BleLinkQuality.NO_RSSI;
    private int packets, changes, eventsCount;
    private int alertId = 2000;
    private String latestLine = "Пакетов нет";
    private boolean soundEnabled;
    private volatile boolean djiAlerts = true;
    private volatile boolean fpvAlerts = true;
    private volatile int alertThreshold = DEFAULT_THRESHOLD;
    private ToneGenerator tone;
    private Vibrator vibrator;
    private TextToSpeech tts;
    private boolean ttsReady;

    private final Runnable maintenance = new Runnable() {
        @Override public void run() {
            if (instance != ZovMonitorService.this) return;
            if (!scanning) startScan();
            if (scanning && lastPacketElapsed > 0 &&
                    SystemClock.elapsedRealtime() - lastPacketElapsed > 60000) {
                status = "BLE сканируется, но пакеты давно не поступали";
            }
            updateOngoingNotification();
            requestWidgetUpdate(); // Age old rows even when BLE becomes quiet.
            handler.postDelayed(this, 10000);
        }
    };

    private final ScanCallback callback = new ScanCallback() {
        @Override public void onScanResult(int callbackType, ScanResult result) {
            handlePacket(result);
        }
        @Override public void onBatchScanResults(List<ScanResult> results) {
            for (ScanResult r : results) handlePacket(r);
        }
        @Override public void onScanFailed(int code) {
            scanning = false;
            status = "Сбой Bluetooth-сканирования: " + code + " (повтор)";
            bleScanner = null;
            updateOngoingNotification();
            requestWidgetUpdate();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        mac = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getString(PREF_MAC, DEFAULT_MAC);
        soundEnabled = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(PREF_SOUND, false);
        djiAlerts = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(PREF_DJI, true);
        fpvAlerts = getSharedPreferences(PREFS, MODE_PRIVATE)
                .getBoolean(PREF_FPV, true);
        alertThreshold = clampThreshold(getSharedPreferences(PREFS, MODE_PRIVATE)
                .getInt(PREF_THRESHOLD, DEFAULT_THRESHOLD));
        instance = this;
        for (String saved : PersistentEventLog.read(this)) {
            if (events.size() >= MAX_EVENTS) break;
            events.addLast(saved);
        }
        vibrator = (Vibrator) getSystemService(VIBRATOR_SERVICE);
        createChannels();
        try { tone = new ToneGenerator(AudioManager.STREAM_ALARM, 95); }
        catch (RuntimeException ignored) { tone = null; }
        try {
            tts = new TextToSpeech(this, code -> {
                if (code == TextToSpeech.SUCCESS && tts != null) {
                    int lang = tts.setLanguage(new Locale("ru", "RU"));
                    ttsReady = lang != TextToSpeech.LANG_MISSING_DATA &&
                        lang != TextToSpeech.LANG_NOT_SUPPORTED;
                }
            });
        } catch (RuntimeException ignored) { ttsReady = false; }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_STOP.equals(intent.getAction())) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putBoolean(ZovWakeScan.PREF_ENABLED, false).apply();
            ZovWakeScan.stop(this);
            stopSelf();
            return START_NOT_STICKY;
        }
        if (intent != null && ACTION_SOUND.equals(intent.getAction())) {
            setSoundEnabled(intent.getBooleanExtra(EXTRA_SOUND, false));
            return START_STICKY;
        }
        if (intent != null && intent.hasExtra(EXTRA_MAC)) {
            String requested = intent.getStringExtra(EXTRA_MAC);
            if (requested != null &&
                    requested.toUpperCase(Locale.ROOT)
                        .matches("[0-9A-F]{2}(:[0-9A-F]{2}){5}")) {
                mac = requested.toUpperCase(Locale.ROOT);
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                        .putString(PREF_MAC, mac).apply();
            }
        }
        try {
            Notification persistent = buildOngoing();
            startForeground(SERVICE_NOTIFICATION_ID, persistent,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE);
        } catch (RuntimeException error) {
            status = "Не удалось запустить фоновый сервис: " + error.getMessage();
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!scanning) startScan();
        if (getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(
                ZovWakeScan.PREF_ENABLED, false)) ZovWakeScan.start(this);
        requestWidgetUpdate();
        handler.removeCallbacks(maintenance);
        handler.postDelayed(maintenance, 10000);
        return START_STICKY;
    }

    private static int clampThreshold(int value) {
        return Math.max(1, Math.min(31, value));
    }

    /** The two detector categories are user-selectable; packet recording is unaffected. */
    public static void setTypeAlert(Context context, String kind, boolean enabled) {
        String pref = "FPV".equals(kind) ? PREF_FPV : PREF_DJI;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(pref, enabled).apply();
        ZovMonitorService active = instance;
        if (active != null) {
            synchronized (active.lock) {
                if ("FPV".equals(kind)) active.fpvAlerts = enabled;
                else active.djiAlerts = enabled;
                for (MutableDetection d : active.detections.values())
                    d.escalation.reset();
            }
        }
    }

    /** Changes notification eligibility without stopping/restarting the BLE scanner. */
    public static void setThreshold(Context context, int threshold) {
        int value = clampThreshold(threshold);
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt(PREF_THRESHOLD, value).apply();
        ZovMonitorService active = instance;
        if (active != null) {
            synchronized (active.lock) {
                active.alertThreshold = value;
                for (MutableDetection d : active.detections.values())
                    d.escalation.reset();
            }
        }
    }

    public static void setAudio(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(PREF_SOUND, enabled).apply();
        ZovMonitorService active = instance;
        if (active != null) active.setSoundEnabled(enabled);
    }

    private void setSoundEnabled(boolean enabled) {
        soundEnabled = enabled;
        if (!enabled) {
            try { if (tone != null) tone.stopTone(); } catch (RuntimeException ignored) {}
            try { if (tts != null) tts.stop(); } catch (RuntimeException ignored) {}
            try { if (vibrator != null) vibrator.cancel(); } catch (RuntimeException ignored) {}
        }
    }

    public static void testSound(Context context) {
        ZovMonitorService active = instance;
        if (active != null) {
            active.play("Проверка оповещения ZOV Monitor. Это тест.");
        }
    }

    private void play(String text) {
        play(text, false);
    }

    private void play(String text, boolean highPriority) {
        try {
            if (tone != null) tone.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD,
                    highPriority ? 1800 : 800);
        } catch (RuntimeException ignored) {}
        try {
            if (vibrator != null && vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createWaveform(
                    new long[]{0, 240, 150, 300, 150, 350}, -1));
            }
        } catch (RuntimeException ignored) {}
        if (ttsReady && tts != null) {
            tts.speak(text, highPriority ? TextToSpeech.QUEUE_FLUSH :
                    TextToSpeech.QUEUE_ADD, null,
                "zov-" + SystemClock.elapsedRealtime());
        }
    }

    private boolean haveBluetoothPermissions() {
        return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED &&
               checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
    }

    private void startScan() {
        if (!haveBluetoothPermissions()) {
            status = "Нет разрешения на устройства поблизости";
            return;
        }
        BluetoothManager manager = getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        try {
            if (adapter == null || !adapter.isEnabled()) {
                status = "Bluetooth выключен";
                return;
            }
            bleScanner = adapter.getBluetoothLeScanner();
            if (bleScanner == null) {
                status = "BLE-сканер пока недоступен";
                return;
            }
            List<ScanFilter> filters = new ArrayList<>();
            filters.add(new ScanFilter.Builder().setDeviceAddress(mac).build());
            ScanSettings settings = new ScanSettings.Builder()
                    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .setReportDelay(0)
                    .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
                    .build();
            bleScanner.startScan(filters, settings, callback);
            scanning = true;
            status = "Фоновый BLE-мониторинг запущен";
        } catch (RuntimeException error) {
            scanning = false;
            status = "Ошибка сканирования: " + error.getMessage();
        }
    }

    private void stopScan() {
        if (bleScanner != null && scanning && haveBluetoothPermissions()) {
            try { bleScanner.stopScan(callback); } catch (RuntimeException ignored) {}
        }
        bleScanner = null;
        scanning = false;
    }

    private void handlePacket(ScanResult result) {
        if (!scanning || result == null || result.getScanRecord() == null) return;
        byte[] raw = result.getScanRecord().getBytes();
        if (raw == null) return;
        BlePacketParser.Packet packet = BlePacketParser.parse(raw);
        long now = SystemClock.elapsedRealtime();
        String stamp = dateStamp();
        synchronized (lock) {
            boolean changed = lastPacket != null && !Arrays.equals(lastPacket, raw);
            if (changed) changes++;
            lastPacket = Arrays.copyOf(raw, raw.length);
            packets++;
            lastPacketElapsed = now;
            // Last signal level of ZOV Bluetooth advertising, NOT of FPV/DJI.
            bleRssiDbm = result.getRssi();
            status = "Получаем BLE-пакеты";
            String detail = packet == null ? "" :
                " | status=" + packet.status + " text=" + packet.text;
            if (packet != null && packet.candidate) {
                detail += " | candidate=" + packet.displayKind;
                processDetection(packet, now, stamp);
            }
            String rawHex = toHex(raw);
            latestLine = stamp + " | RSSI " + result.getRssi() +
                " dBm | " + rawHex + detail + (changed ? " | CHANGE" : "");
            packetLines.addLast(latestLine);
            while (packetLines.size() > MAX_LOG) packetLines.removeFirst();
            samples.addLast(new BleSample(System.currentTimeMillis(), "BLE",
                result.getRssi(),
                packet == null ? "" : packet.rawKind,
                packet == null ? "" : packet.displayKind,
                packet == null ? -1 : packet.frequencyMhz,
                packet == null ? -1 : packet.tentativeLevel,
                packet == null ? "" : packet.status,
                packet == null ? "" : packet.extra,
                packet == null ? "" : packet.text, rawHex, ""));
            while (samples.size() > MAX_LOG) samples.removeFirst();
        }
        // Coalesced refresh for all packets from ZOV, even without detection.
        requestWidgetUpdate();
    }

    private void processDetection(BlePacketParser.Packet packet, long now, String stamp) {
        String key = packet.rawKind + ":" + packet.frequencyMhz;
        MutableDetection existing = detections.get(key);
        boolean newEvent = existing == null || now - existing.lastElapsed > FRESH_MS;
        if (existing == null) {
            existing = new MutableDetection();
            existing.rawKind = packet.rawKind;
            existing.displayKind = packet.displayKind;
            existing.frequencyMhz = packet.frequencyMhz;
            detections.put(key, existing);
            if (detections.size() > 80) {
                String oldest = detections.keySet().iterator().next();
                detections.remove(oldest);
            }
        }
        boolean categoryEnabled = "FPV".equals(packet.rawKind)
                ? fpvAlerts : djiAlerts;
        // Track the tentative ZOV level (not the phone's Bluetooth RSSI) in a
        // separate episode for each kind+frequency. Do not speak on every packet.
        SignalEscalation.Decision decision = existing.escalation.observe(
                packet.tentativeLevel, alertThreshold, categoryEnabled, now, newEvent);

        existing.extra = packet.extra;
        existing.tentativeLevel = packet.tentativeLevel;
        existing.lastElapsed = now;
        existing.lastTime = System.currentTimeMillis();
        existing.packets++;
        if (newEvent) {
            eventsCount++;
            String event = stamp + "  " + packet.displayKind +
                "  " + packet.frequencyMhz + " МГц" +
                (packet.tentativeLevel >= 0 ?
                    "  · предп. уровень " + packet.tentativeLevel + "/31" : "");
            events.addFirst(event);
            PersistentEventLog.add(this, event);
            while (events.size() > MAX_EVENTS) events.removeLast();
        }

        if (decision != SignalEscalation.Decision.NONE) {
            boolean high = decision == SignalEscalation.Decision.HIGH;
            if (decision != SignalEscalation.Decision.FIRST || !newEvent) {
                String note = high ? "ПОВЫШЕННЫЙ УРОВЕНЬ (ПРЕДП.)" :
                    decision == SignalEscalation.Decision.RISING
                        ? "сигнал усилился" : "достигнут порог";
                String warningEvent = stamp + "  " + packet.displayKind + "  " +
                    packet.frequencyMhz + " МГц · " + note +
                    " · уровень≈" + packet.tentativeLevel;
                events.addFirst(warningEvent);
                PersistentEventLog.add(this, warningEvent);
            }
            while (events.size() > MAX_EVENTS) events.removeLast();

            showAlert(packet, decision);
            packetLines.addLast("ALERT " + decision.name() +
                    " threshold=" + alertThreshold + "/31 | " +
                    stamp + " | " + packet.text);
            while (packetLines.size() > MAX_LOG) packetLines.removeFirst();

            if (soundEnabled) {
                String speech = high
                    ? SpeechAlertFormatter.formatHigh(packet.displayKind,
                            packet.frequencyMhz, packet.tentativeLevel)
                    : decision == SignalEscalation.Decision.RISING
                        ? SpeechAlertFormatter.formatRising(packet.displayKind,
                            packet.frequencyMhz, packet.tentativeLevel)
                        : SpeechAlertFormatter.format(packet.displayKind,
                            packet.frequencyMhz, packet.tentativeLevel);
                play(speech, high);
            }
        }
    }

    private void createChannels() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ongoing = new NotificationChannel(
            MONITOR_CHANNEL, "Работа BLE-монитора", NotificationManager.IMPORTANCE_LOW);
        ongoing.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ongoing);

        NotificationChannel alerts = new NotificationChannel(
            ALERT_CHANNEL, "Возможные обнаружения ZOV", NotificationManager.IMPORTANCE_HIGH);
        alerts.setDescription("Экспериментальные уведомления по BLE-пакетам ZOV");
        alerts.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        alerts.setSound(null, null); // App's test tone/TTS is a separate opt-in.
        alerts.enableVibration(false);
        nm.createNotificationChannel(alerts);
    }

    private PendingIntent openAppIntent() {
        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(this, 10, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification buildOngoing() {
        Intent stop = new Intent(this, ZovMonitorService.class).setAction(ACTION_STOP);
        PendingIntent stopIntent = PendingIntent.getService(this, 11, stop,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String subtitle = status + " · порог " + alertThreshold + "/31";
        return new Notification.Builder(this, MONITOR_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("ZOV Monitor · BLE")
                .setContentText(subtitle)
                .setContentIntent(openAppIntent())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(android.R.drawable.ic_media_pause,
                        "Остановить", stopIntent)
                .build();
    }

    private void updateOngoingNotification() {
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.notify(SERVICE_NOTIFICATION_ID, buildOngoing());
        } catch (RuntimeException ignored) {}
    }

    private void showAlert(BlePacketParser.Packet packet,
                           SignalEscalation.Decision decision) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;

        boolean high = decision == SignalEscalation.Decision.HIGH;
        String title = high ? "ZOV: повышенный уровень (предп.) " + packet.displayKind :
                decision == SignalEscalation.Decision.RISING
                  ? "ZOV: сигнал усилился — " + packet.displayKind
                  : "ZOV: возможное обнаружение " + packet.displayKind;
        String text = packet.frequencyMhz + " МГц" +
                (packet.tentativeLevel >= 0
                    ? " · уровень " + packet.tentativeLevel + " (предп.)" : "") +
                (high ? " · порог 20, трактовка не подтверждена" : "");
        Notification alert = new Notification.Builder(this, ALERT_CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(
                    text + ". По данным детектора; требуется проверка."))
                .setContentIntent(openAppIntent())
                .setCategory(Notification.CATEGORY_ALARM)
                .setPriority(Notification.PRIORITY_HIGH)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setWhen(System.currentTimeMillis())
                .setShowWhen(true)
                .setTimeoutAfter(180000L)
                .build();
        try {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.notify(++alertId, alert);
        } catch (RuntimeException ignored) {}
    }

    public static Snapshot snapshot() {
        ZovMonitorService service = instance;
        return service == null ? stoppedSnapshot : service.makeSnapshot(true);
    }

    private Snapshot makeSnapshot(boolean running) {
        synchronized (lock) {
            List<Detection> items = new ArrayList<>();
            for (MutableDetection record : detections.values()) items.add(record.freeze());
            items.sort((a,b) -> Long.compare(b.lastElapsed, a.lastElapsed));
            return new Snapshot(running, scanning, status, mac,
                packets, changes, eventsCount, lastPacketElapsed,
                bleRssiDbm, latestLine, items, new ArrayList<>(events));
        }
    }

    /** Latest structured BLE samples and manually entered LCD observations. */
    public static List<BleSample> recentSamples(int limit) {
        ZovMonitorService service = instance;
        List<BleSample> records;
        if (service != null) {
            synchronized (service.lock) { records = new ArrayList<>(service.samples); }
        } else {
            records = new ArrayList<>(stoppedSamples);
        }
        Collections.reverse(records);
        return new ArrayList<>(records.subList(0, Math.min(records.size(),
            Math.max(0, limit))));
    }

    /** LCD values are labelled as user-entered evidence, never as BLE. */
    public static boolean recordScreenObservation(String kind, int mhz, int level) {
        ZovMonitorService service = instance;
        if (service == null || mhz < 1 || mhz > 20000 ||
                level < 0 || level > 31) return false;
        String rawKind = "FPV".equals(kind) ? "FPV" : "DIG";
        synchronized (service.lock) {
            long epoch = System.currentTimeMillis();
            String stamp = dateStamp();
            service.samples.addLast(new BleSample(epoch, "LCD_MANUAL",
                BleLinkQuality.NO_RSSI, rawKind,
                ProtocolInterpretation.kindLabel(rawKind), mhz, level,
                "LCD_NOTE", "", "", "", "Записано вручную с экрана ZOV"));
            while (service.samples.size() > MAX_LOG) service.samples.removeFirst();
            service.packetLines.addLast(stamp + " | LCD_MANUAL " + rawKind +
                    " " + mhz + " МГц level=" + level + " (entered by user)");
            while (service.packetLines.size() > MAX_LOG) service.packetLines.removeFirst();
            String lcdEvent = stamp + " | LCD: " + rawKind +
                    " " + mhz + " МГц level=" + level;
            service.events.addFirst(lcdEvent);
            PersistentEventLog.add(service, lcdEvent);
            while (service.events.size() > MAX_EVENTS) service.events.removeLast();
        }
        return true;
    }

    public static String structuredExport(String format) {
        ZovMonitorService service = instance;
        List<BleSample> records;
        if (service != null) {
            synchronized (service.lock) { records = new ArrayList<>(service.samples); }
        } else {
            records = new ArrayList<>(stoppedSamples);
        }
        StringBuilder out = new StringBuilder(records.size() * 180 + 200);
        if ("csv".equals(format)) {
            out.append(BleSample.csvHeader()).append('\n');
            for (BleSample sample : records) out.append(sample.csvRow()).append('\n');
        } else if ("json".equals(format)) {
            out.append("{\"app\":\"ZOV Monitor\",\"version\":\"1.4\",")
               .append("\"schema\":1,\"raw_kind_is_authoritative\":true,")
               .append("\"lcd_state_available\":false,\"records\":[\n");
            for (int i=0;i<records.size();i++) {
                if (i!=0) out.append(",\n");
                out.append("  ").append(records.get(i).jsonObject());
            }
            out.append("\n]}\n");
        }
        return out.toString();
    }

    public static String logText() {
        ZovMonitorService service = instance;
        return service == null ? stoppedLog : service.getLogText();
    }

    private String getLogText() {
        synchronized (lock) {
            StringBuilder sb = new StringBuilder(
                "ZOV Monitor v1.4. Experimental BLE data, not safety-critical.\n"
                + "MAC: " + mac + "\n"
                + "Packets received: " + packets + "\n"
                + "Events: " + eventsCount + "\n"
                + "Last ZOV BLE RSSI: " + (bleRssiDbm == BleLinkQuality.NO_RSSI
                    ? "unavailable" : bleRssiDbm + " dBm") + "\n"
                + "Log includes at most the last " + MAX_LOG + " packets.\n\n");
            for (String line : packetLines) sb.append(line).append('\n');
            return sb.toString();
        }
    }

    public static void clearData() {
        ZovMonitorService service = instance;
        if (service != null) PersistentEventLog.clear(service);
        if (service != null) {
            synchronized (service.lock) {
                service.detections.clear();
                service.events.clear();
                service.packetLines.clear();
                service.samples.clear();
                service.packets = 0;
                service.changes = 0;
                service.eventsCount = 0;
                service.lastPacketElapsed = 0;
                service.bleRssiDbm = BleLinkQuality.NO_RSSI;
                service.lastPacket = null;
                service.latestLine = "Пакетов нет";
            }
            service.requestWidgetUpdate();
        } else {
            stoppedSnapshot = Snapshot.empty();
            stoppedLog = "";
            stoppedSamples = Collections.emptyList();
        }
    }

    private static String dateStamp() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
                .format(new Date());
    }
    private static String toHex(byte[] bytes) {
        char[] chars = "0123456789ABCDEF".toCharArray();
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            builder.append(chars[(b >>> 4) & 15]).append(chars[b & 15]);
        }
        return builder.toString();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(maintenance);
        handler.removeCallbacks(widgetFlush);
        widgetUpdatePending = false;
        stoppedSnapshot = makeSnapshot(false);
        stoppedLog = getLogText();
        synchronized (lock) { stoppedSamples = new ArrayList<>(samples); }
        stopScan();
        if (instance == this) instance = null;
        try { ZovWidgetProvider.updateAll(this); }
        catch (RuntimeException ignored) {}
        try { if (tts != null) { tts.stop(); tts.shutdown(); } }
        catch (RuntimeException ignored) {}
        try { if (tone != null) tone.release(); } catch (RuntimeException ignored) {}
        super.onDestroy();
    }
}
