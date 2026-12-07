package com.wifiradarf.app;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.net.wifi.ScanResult;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.tts.TextToSpeech;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {
    private static final long SCAN_INTERVAL = 35000L;
    private static final String DEFAULT_PATTERNS = "TELLO-, BEBOPDRONE, ARDRONE2, FPV, DRONE, UAV";
    private static final int BG = Color.rgb(9, 15, 27);
    private static final int PANEL = Color.rgb(19, 30, 48);
    private static final int WHITE = Color.rgb(234, 243, 255);
    private static final int MUTED = Color.rgb(155, 176, 199);
    private static final int MINT = Color.rgb(90, 237, 177);
    private static final int AMBER = Color.rgb(255, 195, 91);

    private WifiManager wifi;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Set<String> observedBssids = new HashSet<>();
    private final Set<String> alreadyAlertedMatches = new HashSet<>();
    private boolean running = false;
    private boolean baselineEstablished = false;
    private boolean receiverRegistered = false;
    private boolean ttsReady = false;
    private ToneGenerator tone;
    private TextToSpeech tts;
    private TextView status, summary, alertLabel;
    private LinearLayout resultsBox;
    private Button startButton;
    private EditText patternInput;

    private final android.content.BroadcastReceiver wifiReceiver = new android.content.BroadcastReceiver() {
        @Override public void onReceive(Context context, android.content.Intent intent) {
            if (WifiManager.SCAN_RESULTS_AVAILABLE_ACTION.equals(intent.getAction()) && running) {
                readResults();
            }
        }
    };
    private final Runnable scanTask = new Runnable() {
        @Override public void run() {
            if (!running) return;
            doScan();
            handler.postDelayed(this, SCAN_INTERVAL);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        try { tone = new ToneGenerator(AudioManager.STREAM_ALARM, 100); } catch (Exception ignored) {}
        tts = new TextToSpeech(this, code -> {
            if (code == TextToSpeech.SUCCESS) {
                int ok = tts.setLanguage(new Locale("ru", "RU"));
                ttsReady = ok != TextToSpeech.LANG_MISSING_DATA && ok != TextToSpeech.LANG_NOT_SUPPORTED;
            }
        });
        drawScreen();
        android.content.IntentFilter filter = new android.content.IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(wifiReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(wifiReceiver, filter);
        }
        receiverRegistered = true;
    }

    private int dp(int value) {
        return (int)(getResources().getDisplayMetrics().density * value + 0.5f);
    }

    private GradientDrawable shape(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(value);
        t.setTextColor(color);
        t.setTextSize(size);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private LinearLayout panel() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(15), dp(16), dp(15));
        l.setBackground(shape(PANEL, 18));
        return l;
    }

    private void addGap(LinearLayout parent, int height) {
        View space = new View(this);
        parent.addView(space, new LinearLayout.LayoutParams(1, dp(height)));
    }

    private Button button(String name, int background, int foreground) {
        Button b = new Button(this);
        b.setText(name);
        b.setAllCaps(false);
        b.setTextColor(foreground);
        b.setTextSize(15);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(shape(background, 13));
        b.setMinHeight(dp(52));
        return b;
    }

    private void drawScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(28), dp(16), dp(24));
        if (Build.VERSION.SDK_INT >= 35) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
                root.setPadding(dp(16), bars.top + dp(16), dp(16), bars.bottom + dp(24));
                return insets;
            });
        }
        scroll.addView(root);
        setContentView(scroll);

        TextView eyebrow = text("●  WIFI • MONITOR", 13, MINT, true);
        root.addView(eyebrow);
        addGap(root, 9);
        root.addView(text("WiFi Radar F", 29, WHITE, true));
        addGap(root, 4);
        root.addView(text("Поиск новых беспроводных сетей", 14, MUTED, false));
        addGap(root, 19);

        LinearLayout stateCard = panel();
        alertLabel = text("РАДАР ОСТАНОВЛЕН", 16, MUTED, true);
        stateCard.addView(alertLabel);
        addGap(stateCard, 6);
        status = text("Включите Wi-Fi и геолокацию, затем нажмите «Начать поиск».", 13, MUTED, false);
        stateCard.addView(status);
        addGap(stateCard, 13);
        startButton = button("▶  Начать поиск", MINT, BG);
        startButton.setOnClickListener(v -> {
            if (running) stopMonitoring(); else beginWithPermissions();
        });
        stateCard.addView(startButton);
        addGap(stateCard, 9);
        Button manual = button("Обновить сети сейчас", Color.rgb(39, 59, 78), WHITE);
        manual.setOnClickListener(v -> {
            if (!running) beginWithPermissions();
            else doScan();
        });
        stateCard.addView(manual);
        addGap(stateCard, 9);
        Button test = button("Проверить звуковую тревогу", Color.rgb(39, 59, 78), WHITE);
        test.setOnClickListener(v -> soundAlert("Проверка сигнала Wi-Fi радара", false));
        stateCard.addView(test);
        root.addView(stateCard);
        addGap(root, 15);

        LinearLayout patterns = panel();
        patterns.addView(text("Контроль названий сетей", 17, WHITE, true));
        addGap(patterns, 7);
        patterns.addView(text("Совпадение по имени — только признак, не доказательство наличия дрона.", 13, MUTED, false));
        addGap(patterns, 11);
        patternInput = new EditText(this);
        patternInput.setTextColor(WHITE);
        patternInput.setHintTextColor(MUTED);
        patternInput.setTextSize(14);
        patternInput.setSingleLine(false);
        patternInput.setMinLines(2);
        patternInput.setBackground(shape(Color.rgb(32, 47, 67), 10));
        patternInput.setPadding(dp(10), dp(9), dp(10), dp(9));
        SharedPreferences p = getSharedPreferences("prefs", MODE_PRIVATE);
        patternInput.setText(p.getString("patterns", DEFAULT_PATTERNS));
        patterns.addView(patternInput);
        addGap(patterns, 9);
        Button save = button("Сохранить ключевые слова", Color.rgb(39, 59, 78), MINT);
        save.setOnClickListener(v -> {
            p.edit().putString("patterns", patternInput.getText().toString()).apply();
            Toast.makeText(this, "Список сохранён", Toast.LENGTH_SHORT).show();
        });
        patterns.addView(save);
        root.addView(patterns);
        addGap(root, 15);

        summary = text("Найдено сетей: —", 17, WHITE, true);
        root.addView(summary);
        addGap(root, 10);
        resultsBox = new LinearLayout(this);
        resultsBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(resultsBox);
        LinearLayout first = panel();
        first.addView(text("После начала поиска здесь появятся SSID, уровень сигнала и частота сети.", 13, MUTED, false));
        resultsBox.addView(first);
        addGap(root, 17);
        root.addView(text("⚠  Wi-Fi сканер не является детектором FPV. Некоторые видеоканалы и дроны не создают Wi-Fi-сетей. Приложение сканирует только при открытом экране.", 12, MUTED, false));
    }

    private boolean hasPermissions() {
        boolean fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        boolean nearby = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED;
        return fine && nearby;
    }

    private void beginWithPermissions() {
        if (!hasPermissions()) {
            List<String> needed = new ArrayList<>();
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.ACCESS_FINE_LOCATION);
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES) != PackageManager.PERMISSION_GRANTED) needed.add(Manifest.permission.NEARBY_WIFI_DEVICES);
            requestPermissions(needed.toArray(new String[0]), 14);
            return;
        }
        if (!wifi.isWifiEnabled()) {
            status.setText("Wi-Fi выключен. Включите его в настройках.");
            return;
        }
        if (Build.VERSION.SDK_INT >= 28) {
            LocationManager lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            if (lm != null && !lm.isLocationEnabled()) {
                status.setText("Для результатов сканирования Android требует включённую геолокацию.");
                return;
            }
        }
        if (!running) {
            running = true;
            baselineEstablished = false;
            observedBssids.clear();
            alreadyAlertedMatches.clear();
            startButton.setText("■  Остановить поиск");
            startButton.setBackground(shape(Color.rgb(226, 85, 100), 13));
            startButton.setTextColor(Color.WHITE);
            alertLabel.setText("●  РАДАР АКТИВЕН");
            alertLabel.setTextColor(MINT);
            handler.removeCallbacks(scanTask);
            scanTask.run();
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        if (code == 14) {
            if (hasPermissions()) beginWithPermissions();
            else status.setText("Нет разрешения на сканирование Wi-Fi. Разрешите точную геолокацию и поиск устройств поблизости.");
        }
    }

    private void doScan() {
        if (!running || !hasPermissions()) return;
        status.setText("Сканирование запрошено. Android может ограничивать частоту обновления.");
        try {
            if (!wifi.startScan()) {
                status.setText("Android ограничил новый поиск; показаны последние доступные результаты.");
                readResults();
            }
        } catch (SecurityException ex) {
            status.setText("Ошибка доступа к Wi-Fi: проверьте разрешения.");
        } catch (Exception ex) {
            status.setText("Не удалось запустить поиск Wi-Fi.");
        }
    }

    private void readResults() {
        if (!running || !hasPermissions()) return;
        List<ScanResult> found;
        try {
            found = new ArrayList<>(wifi.getScanResults());
        } catch (SecurityException ex) {
            status.setText("Нет доступа к Wi-Fi результатам. Включите точную геолокацию.");
            return;
        }
        if (found.isEmpty()) {
            status.setText("Сети не найдены. Проверьте Wi-Fi и геолокацию.");
            return;
        }
        Collections.sort(found, (a, b) -> Integer.compare(b.level, a.level));
        Set<String> current = new HashSet<>();
        boolean anyNew = false;
        boolean matched = false;
        int potential = 0;
        for (ScanResult r : found) {
            String bssid = (r.BSSID == null || r.BSSID.isEmpty()) ? r.SSID + "@" + r.frequency : r.BSSID;
            current.add(bssid);
            boolean signature = resemblesDroneName(r.SSID);
            if (signature) potential++;
            if (signature && !alreadyAlertedMatches.contains(bssid)) {
                matched = true;
                alreadyAlertedMatches.add(bssid);
            }
            if (baselineEstablished && !observedBssids.contains(bssid)) anyNew = true;
        }
        observedBssids.addAll(current);
        if (matched) soundAlert("Внимание. Обнаружено имя сети, похожее на сеть дрона.", true);
        else if (anyNew) soundAlert("Внимание. Новая сеть вай фай.", false);
        baselineEstablished = true;
        summary.setText("Найдено сетей: " + found.size() + "   •   Совпадений: " + potential);
        status.setText("Обновлено: " + new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new java.util.Date()) +
            ". Следующее сканирование примерно через 35 секунд.");
        resultsBox.removeAllViews();
        int max = Math.min(found.size(), 35);
        for (int i = 0; i < max; i++) {
            ScanResult r = found.get(i);
            boolean candidate = resemblesDroneName(r.SSID);
            LinearLayout card = panel();
            if (candidate) card.setBackground(shape(Color.rgb(69, 54, 38), 16));
            String ssid = (r.SSID == null || r.SSID.isEmpty()) ? "(скрытая сеть)" : r.SSID;
            card.addView(text((candidate ? "⚠  " : "◉  ") + ssid, 16, candidate ? AMBER : WHITE, true));
            addGap(card, 6);
            String band = r.frequency >= 4900 ? "5 ГГц" : "2,4 ГГц";
            card.addView(text("Сигнал: " + r.level + " dBm   •   " + band + " (" + r.frequency + " МГц)", 12, MUTED, false));
            card.addView(text("BSSID: " + (r.BSSID == null ? "—" : r.BSSID), 12, MUTED, false));
            if (candidate) {
                addGap(card, 5);
                card.addView(text("Совпадение имени — требуется проверка", 12, AMBER, true));
            }
            resultsBox.addView(card);
            addGap(resultsBox, 8);
        }
        if (found.size() > max) resultsBox.addView(text("Показано первых " + max + " сетей.", 12, MUTED, false));
    }

    private boolean resemblesDroneName(String value) {
        if (value == null || value.isEmpty()) return false;
        String upper = value.toUpperCase(Locale.ROOT);
        String[] parts = getSharedPreferences("prefs", MODE_PRIVATE).getString("patterns", DEFAULT_PATTERNS).split(",");
        for (String part : parts) {
            String needle = part.trim().toUpperCase(Locale.ROOT);
            if (needle.length() >= 3 && upper.contains(needle)) return true;
        }
        return false;
    }

    private void soundAlert(String message, boolean warning) {
        alertLabel.setText(warning ? "⚠  ВОЗМОЖНОЕ СОВПАДЕНИЕ" : "⚠  НОВАЯ WI-FI СЕТЬ");
        alertLabel.setTextColor(AMBER);
        try {
            if (tone != null) {
                tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 1700);
            }
            Vibrator vib = (Vibrator) getSystemService(VIBRATOR_SERVICE);
            if (vib != null && vib.hasVibrator()) {
                vib.vibrate(VibrationEffect.createWaveform(new long[]{0, 330, 160, 400}, -1));
            }
            if (ttsReady && tts != null) tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "wifi-radar-alert");
        } catch (Exception ignored) {}
    }

    private void stopMonitoring() {
        running = false;
        handler.removeCallbacks(scanTask);
        startButton.setText("▶  Начать поиск");
        startButton.setBackground(shape(MINT, 13));
        startButton.setTextColor(BG);
        alertLabel.setText("РАДАР ОСТАНОВЛЕН");
        alertLabel.setTextColor(MUTED);
        status.setText("Поиск остановлен.");
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(scanTask);
    }

    @Override protected void onResume() {
        super.onResume();
        if (running) {
            handler.removeCallbacks(scanTask);
            handler.postDelayed(scanTask, 1200);
        }
    }

    @Override protected void onDestroy() {
        stopMonitoring();
        if (receiverRegistered) unregisterReceiver(wifiReceiver);
        if (tone != null) tone.release();
        if (tts != null) tts.shutdown();
        super.onDestroy();
    }
}
