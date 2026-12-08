package org.example.zovmonitor;

import android.Manifest;
import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Foreground UI of ZOV Monitor v1.4. BLE is owned by a user-started service. */
public class MainActivity extends Activity {
    private static final int REQUEST_PERMISSIONS = 100;
    private static final int REQUEST_EXPORT = 101;
    private static final int BLUE = Color.rgb(28, 91, 147);
    private static final int INK = Color.rgb(26, 42, 59);
    private static final int MUTED = Color.rgb(96, 111, 124);
    private static final int RED = Color.rgb(175, 40, 43);
    private static final int BG = Color.rgb(244, 247, 251);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private EditText macField;
    private TextView statusView, statsView, eventView, packetView, bleLinkView;
    private ProgressBar bleLinkBars;
    private LinearLayout detectionContainer;
    private Button startBtn;
    private CheckBox audioCheck;
    private CheckBox fpvCheck, djiCheck, liveOnlyCheck, reserveCheck;
    private TextView reserveInfo;
    private String pendingExportFormat = "txt";
    private SeekBar thresholdSeek;
    private TextView thresholdText, thresholdCaution;
    private boolean isRendering;
    private final Runnable refresher = new Runnable() {
        @Override public void run() {
            showSnapshot();
            handler.postDelayed(this, 1500);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        makeUi();
    }

    private int dp(int px) {
        return Math.round(px * getResources().getDisplayMetrics().density);
    }

    private TextView text(String content, int size, int color, boolean bold) {
        TextView out = new TextView(this);
        out.setText(content);
        out.setTextSize(size);
        out.setTextColor(color);
        if (bold) out.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return out;
    }

    private GradientDrawable background(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(14));
        return bg;
    }

    private void makeUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars());
            view.setPadding(0, bars.top, 0, bars.bottom);
            return insets;
        });
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(14), dp(16), dp(22));
        scroll.addView(root);

        root.addView(text("ZOV Monitor", 27, INK, true));
        TextView subtitle = text("H231 · Bluetooth v1.4", 14, BLUE, true);
        subtitle.setPadding(0, 0, 0, dp(10));
        root.addView(subtitle);

        TextView disclaimer = text(
            "BLE-код DIG означает цифровой сигнал; связь с надписью DJI на экране ещё проверяется. "
            + "Уровни BLE предварительные, частота не доказывает модель дрона. "
            + "Мониторинг зависит от Bluetooth и ограничений Android.",
            13, MUTED, false);
        disclaimer.setPadding(0, 0, 0, dp(12));
        root.addView(disclaimer);

        TextView label = text("Bluetooth-адрес ZOV H231", 14, INK, true);
        root.addView(label);
        macField = new EditText(this);
        macField.setTextSize(15);
        macField.setSingleLine(true);
        macField.setText(getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
            .getString(ZovMonitorService.PREF_MAC, ZovMonitorService.DEFAULT_MAC));
        root.addView(macField);

        startBtn = new Button(this);
        startBtn.setText("НАЧАТЬ ФОНОВЫЙ МОНИТОРИНГ");
        startBtn.setOnClickListener(v -> {
            if (ZovMonitorService.snapshot().running) stopMonitoring();
            else beginMonitoring();
        });
        root.addView(startBtn);

        statusView = text("Мониторинг не запущен", 15, BLUE, true);
        statusView.setPadding(0, dp(8), 0, dp(12));
        root.addView(statusView);

        bleLinkView = text("BLE ZOV: нет данных", 15, INK, true);
        bleLinkView.setPadding(dp(13), dp(12), dp(13), dp(7));
        bleLinkView.setBackground(background(Color.WHITE));
        root.addView(bleLinkView);

        bleLinkBars = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bleLinkBars.setMax(4);
        bleLinkBars.setProgress(0);
        bleLinkBars.setProgressTintList(ColorStateList.valueOf(Color.rgb(38, 135, 96)));
        bleLinkBars.setProgressBackgroundTintList(ColorStateList.valueOf(
            Color.rgb(214, 225, 233)));
        LinearLayout.LayoutParams bleBarsParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(9));
        bleBarsParams.topMargin = dp(6);
        bleBarsParams.bottomMargin = dp(10);
        root.addView(bleLinkBars, bleBarsParams);

        TextView title = text("ОБНАРУЖЕНИЯ ПО BLE", 13, MUTED, true);
        title.setPadding(0, 0, 0, dp(7));
        root.addView(title);

        liveOnlyCheck = new CheckBox(this);
        liveOnlyCheck.setText("Только активные BLE-сигналы (6 секунд); отключи для истории текущей сессии");
        liveOnlyCheck.setChecked(getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
            .getBoolean(ZovMonitorService.PREF_LIVE_ONLY, true));
        liveOnlyCheck.setOnCheckedChangeListener((btn, enabled) -> {
            getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE).edit()
                .putBoolean(ZovMonitorService.PREF_LIVE_ONLY, enabled).apply();
            ZovWidgetProvider.updateAll(this);
            showSnapshot();
        });
        root.addView(liveOnlyCheck);
        TextView liveNote = text("Это фильтр свежих BLE-пакетов, а не точная "
            + "копия строк на дисплее ZOV. Старые сигналы остаются в журнале.",
            12, MUTED, false);
        liveNote.setPadding(0, 0, 0, dp(8));
        root.addView(liveNote);

        detectionContainer = new LinearLayout(this);
        detectionContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(detectionContainer);

        Button diagnosticButton = new Button(this);
        diagnosticButton.setText("ДИАГНОСТИКА BLE И СРАВНЕНИЕ С ЭКРАНОМ ZOV");
        diagnosticButton.setOnClickListener(v -> startActivity(
            new Intent(this, ZovDiagnosticsActivity.class)));
        root.addView(diagnosticButton);

        TextView settingsTitle = text("НАСТРОЙКА ОПОВЕЩЕНИЙ", 15, INK, true);
        settingsTitle.setPadding(0, dp(12), 0, dp(7));
        root.addView(settingsTitle);

        thresholdText = text("", 17, BLUE, true);
        root.addView(thresholdText);
        thresholdSeek = new SeekBar(this);
        thresholdSeek.setMin(1);
        thresholdSeek.setMax(31);
        int preset = getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
            .getInt(ZovMonitorService.PREF_THRESHOLD, ZovMonitorService.DEFAULT_THRESHOLD);
        thresholdSeek.setProgress(preset);
        root.addView(thresholdSeek);
        thresholdCaution = text("", 12, MUTED, false);
        root.addView(thresholdCaution);
        updateThresholdUi(preset);
        thresholdSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                updateThresholdUi(value);
                if (fromUser) ZovMonitorService.setThreshold(MainActivity.this, value);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });

        fpvCheck = new CheckBox(this);
        fpvCheck.setText("FPV — оповещать");
        fpvCheck.setChecked(getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
            .getBoolean(ZovMonitorService.PREF_FPV, true));
        fpvCheck.setOnCheckedChangeListener((button, on) ->
            ZovMonitorService.setTypeAlert(this, "FPV", on));
        root.addView(fpvCheck);

        djiCheck = new CheckBox(this);
        djiCheck.setText("DIG (цифровые) — оповещать");
        djiCheck.setChecked(getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
            .getBoolean(ZovMonitorService.PREF_DJI, true));
        djiCheck.setOnCheckedChangeListener((button, on) ->
            ZovMonitorService.setTypeAlert(this, "DIG", on));
        root.addView(djiCheck);

        audioCheck = new CheckBox(this);
        audioCheck.setText("Голос и вибрация при новом сигнале (эксперимент)");
        audioCheck.setChecked(getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
            .getBoolean(ZovMonitorService.PREF_SOUND, false));
        audioCheck.setOnCheckedChangeListener((button, checked) -> {
            if (!isRendering) ZovMonitorService.setAudio(this, checked);
        });
        root.addView(audioCheck);
        TextView riseHint = text("Голос при усилении той же частоты на +5 предполагаемых уровней. " +
                "От 20 — сообщение о повышенном числе, не об угрозе или дистанции. " +
                "Уровни не откалиброваны.", 12, MUTED, false);
        riseHint.setPadding(0, 0, 0, dp(7));
        root.addView(riseHint);

        reserveCheck = new CheckBox(this);
        reserveCheck.setText("Резервный приём BLE (эксперимент, расход батареи)");
        reserveCheck.setChecked(getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
            .getBoolean(ZovWakeScan.PREF_ENABLED, false));
        reserveCheck.setOnCheckedChangeListener((btn, enabled) -> {
            if (enabled && !ZovMonitorService.snapshot().running) {
                Toast.makeText(this, "Сначала запусти мониторинг",
                    Toast.LENGTH_LONG).show();
                reserveCheck.setChecked(false);
                return;
            }
            ZovWakeScan.setEnabled(this, enabled);
            if (enabled && !getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
                    .getBoolean(ZovWakeScan.PREF_ENABLED, false)) {
                reserveCheck.setChecked(false);
                Toast.makeText(this, "Резервный BLE-скан не запустился",
                    Toast.LENGTH_LONG).show();
            }
            if (reserveInfo != null) reserveInfo.setText(ZovWakeScan.getStatus(this));
        });
        root.addView(reserveCheck);
        reserveInfo = text("Резервное сканирование не заменяет фоновый сервис. "
            + "Если Android остановит приложение, возможна запись последнего пакета, "
            + "но голосовые тревоги не гарантируются.", 12, MUTED, false);
        root.addView(reserveInfo);

        Button muteButton = new Button(this);
        muteButton.setText("ВЫКЛЮЧИТЬ ГОЛОС И ВИБРАЦИЮ");
        muteButton.setOnClickListener(v -> {
            audioCheck.setChecked(false);
            ZovMonitorService.setAudio(this, false);
        });
        root.addView(muteButton);

        Button testButton = new Button(this);
        testButton.setText("ТЕСТ ЗВУКА");
        testButton.setOnClickListener(v -> {
            if (ZovMonitorService.snapshot().running) ZovMonitorService.testSound(this);
            else Toast.makeText(this, "Сначала запусти мониторинг",
                Toast.LENGTH_LONG).show();
        });
        root.addView(testButton);

        Button settingsButton = new Button(this);
        settingsButton.setText("НАСТРОЙКИ УВЕДОМЛЕНИЙ И БАТАРЕИ");
        settingsButton.setOnClickListener(v -> {
            Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + getPackageName()));
            startActivity(intent);
        });
        root.addView(settingsButton);
        Button aboutButton = new Button(this);
        aboutButton.setText("О ПРИБОРЕ, ПРОШИВКЕ И BLE-ПРОТОКОЛЕ");
        aboutButton.setOnClickListener(v ->
            startActivity(new Intent(this, ZovAboutActivity.class)));
        root.addView(aboutButton);

        statsView = text("", 13, INK, false);
        statsView.setPadding(0, dp(12), 0, dp(12));
        root.addView(statsView);

        TextView eventsTitle = text("ИСТОРИЯ СОБЫТИЙ (ЛОКАЛЬНО ДО 250)", 14, INK, true);
        root.addView(eventsTitle);
        eventView = text("Нет записей", 13, INK, false);
        eventView.setTextIsSelectable(true);
        eventView.setPadding(dp(12), dp(12), dp(12), dp(12));
        eventView.setBackground(background(Color.WHITE));
        root.addView(eventView);
        Button historyExportBtn = new Button(this);
        historyExportBtn.setText("СОХРАНИТЬ ИСТОРИЮ СОБЫТИЙ TXT");
        historyExportBtn.setOnClickListener(v -> exportLog("events"));
        root.addView(historyExportBtn);

        Button exportBtn = new Button(this);
        exportBtn.setText("СОХРАНИТЬ ЖУРНАЛ TXT");
        exportBtn.setOnClickListener(v -> exportLog("txt"));
        root.addView(exportBtn);
        Button csvBtn = new Button(this);
        csvBtn.setText("СОХРАНИТЬ ЖУРНАЛ CSV (ТАБЛИЦА)");
        csvBtn.setOnClickListener(v -> exportLog("csv"));
        root.addView(csvBtn);
        Button jsonBtn = new Button(this);
        jsonBtn.setText("СОХРАНИТЬ ЖУРНАЛ JSON (ДИАГНОСТИКА)");
        jsonBtn.setOnClickListener(v -> exportLog("json"));
        root.addView(jsonBtn);
        Button clearBtn = new Button(this);
        clearBtn.setText("ОЧИСТИТЬ ЖУРНАЛ");
        clearBtn.setOnClickListener(v -> {
            PersistentEventLog.clear(this);
            ZovMonitorService.clearData();
            showSnapshot();
        });
        root.addView(clearBtn);

        TextView lastLabel = text("ПОСЛЕДНИЙ BLE-ПАКЕТ", 12, MUTED, true);
        lastLabel.setPadding(0, dp(10), 0, dp(8));
        root.addView(lastLabel);
        packetView = text("", 12, INK, false);
        packetView.setTextIsSelectable(true);
        root.addView(packetView);
        setContentView(scroll);
        showSnapshot();
    }

    private void updateThresholdUi(int value) {
        thresholdText.setText("Порог оповещения: от " + value + " из 31");
        thresholdCaution.setText(value > 12 ?
            "Уровень 13–31 в BLE пока не подтверждён: предупреждение "
              + "при таком пороге может не сработать." :
            "Уровни 5–12 сверялись с журналами ZOV, но протокол "
              + "полностью ещё не опубликован.");
    }

    private boolean bluetoothAllowed() {
        return checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)
                    == PackageManager.PERMISSION_GRANTED &&
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                    == PackageManager.PERMISSION_GRANTED;
    }

    private void beginMonitoring() {
        List<String> missing = new ArrayList<>();
        if (!bluetoothAllowed()) {
            missing.add(Manifest.permission.BLUETOOTH_SCAN);
            missing.add(Manifest.permission.BLUETOOTH_CONNECT);
        }
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
            missing.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (!missing.isEmpty()) {
            requestPermissions(missing.toArray(new String[0]), REQUEST_PERMISSIONS);
            return;
        }
        launchService();
    }

    private void launchService() {
        if (!bluetoothAllowed()) {
            Toast.makeText(this, "Нужен Bluetooth-доступ", Toast.LENGTH_LONG).show();
            return;
        }
        String mac = macField.getText().toString().trim().toUpperCase(Locale.ROOT);
        if (!mac.matches("[0-9A-F]{2}(:[0-9A-F]{2}){5}")) {
            Toast.makeText(this, "Проверь MAC-адрес", Toast.LENGTH_LONG).show();
            return;
        }
        getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE).edit()
                .putString(ZovMonitorService.PREF_MAC, mac).apply();
        try {
            Intent intent = new Intent(this, ZovMonitorService.class);
            intent.setAction(ZovMonitorService.ACTION_START);
            intent.putExtra(ZovMonitorService.EXTRA_MAC, mac);
            startForegroundService(intent);
            showSnapshot();
        } catch (RuntimeException error) {
            Toast.makeText(this, "Не удалось запустить службу: " +
                error.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void stopMonitoring() {
        ZovWakeScan.setEnabled(this, false); // explicit stop means stop BOTH scans
        if (reserveCheck != null) reserveCheck.setChecked(false);
        Intent intent = new Intent(this, ZovMonitorService.class);
        stopService(intent);
        showSnapshot();
    }

    private void showSnapshot() {
        if (statusView == null) return;
        ZovMonitorService.Snapshot snapshot = ZovMonitorService.snapshot();
        startBtn.setText(snapshot.running ? "ОСТАНОВИТЬ МОНИТОРИНГ"
            : "НАЧАТЬ ФОНОВЫЙ МОНИТОРИНГ");
        macField.setEnabled(!snapshot.running);
        String status = snapshot.running ? snapshot.status
            : "Мониторинг остановлен";
        statusView.setText(status);
        statusView.setTextColor(snapshot.scanning ? Color.rgb(22, 111, 75) : BLUE);

        long now = SystemClock.elapsedRealtime();
        boolean linkFresh = BleLinkQuality.isFresh(snapshot.running,
            snapshot.scanning, now, snapshot.lastElapsed);
        bleLinkView.setText(BleLinkQuality.format(snapshot.bleRssiDbm, linkFresh)
            + "\nЭто приём Bluetooth от ZOV, а не сила сигнала FPV/DJI.");
        bleLinkView.setTextColor(linkFresh ? Color.rgb(22, 111, 75) : MUTED);
        bleLinkBars.setProgress(linkFresh
            ? BleLinkQuality.bars(snapshot.bleRssiDbm) : 0);
        if (reserveInfo != null) reserveInfo.setText(ZovWakeScan.getStatus(this) +
            "\nРезервный скан только фиксирует BLE; голос может не работать после "
            + "закрытия процесса.");

        renderDetectionCards(snapshot, now);

        statsView.setText("Получено пакетов: " + snapshot.packets
            + " · Изменений: " + snapshot.changes
            + " · Новых событий за запуск: " + snapshot.eventsCount
            + "\nСохраняются последние 250 событий. Сырые BLE-пакеты хранятся "
            + "в оперативной памяти только до закрытия процесса.");
        StringBuilder e = new StringBuilder();
        int i = 0;
        List<String> displayEvents = snapshot.running ? snapshot.events :
            PersistentEventLog.read(this);
        for (String event : displayEvents) {
            if (i++ >= 20) break;
            e.append(event).append("\n");
        }
        eventView.setText(e.length() == 0 ? "Нет событий" : e.toString().trim());
        packetView.setText(snapshot.latestLine);
        if (Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
            statusView.append("\nРазреши уведомления для экрана блокировки");
        }
    }

    /** "Active" means a fresh BLE packet, not necessarily a visible ZOV LCD line. */
    private void renderDetectionCards(ZovMonitorService.Snapshot snapshot, long now) {
        detectionContainer.removeAllViews();
        boolean liveOnly = liveOnlyCheck != null && liveOnlyCheck.isChecked();
        List<ZovMonitorService.Detection> active = new ArrayList<>();
        List<ZovMonitorService.Detection> old = new ArrayList<>();
        if (snapshot.running && snapshot.scanning) {
            for (ZovMonitorService.Detection d : snapshot.detections) {
                if (ActiveSignalFilter.isRecent(now, d.lastElapsed)) active.add(d);
                else old.add(d);
            }
        } else {
            old.addAll(snapshot.detections);
        }
        if (active.isEmpty()) {
            detectionContainer.addView(emptySignal("Нет активных BLE-сигналов за 6 секунд"));
        } else {
            addSignalHeader("АКТИВНЫЕ · свежие BLE-пакеты");
            for (int i=0; i<Math.min(24, active.size()); i++)
                addDetectionCard(active.get(i), true);
        }
        if (!liveOnly) {
            addSignalHeader("ИСТОРИЯ ОБНАРУЖЕНИЙ ТЕКУЩЕГО ЗАПУСКА");
            if (old.isEmpty()) {
                detectionContainer.addView(emptySignal("Старых обнаружений нет. События прошлых запусков — ниже."));
            } else {
                for (int i=0; i<Math.min(24,old.size()); i++)
                    addDetectionCard(old.get(i), false);
            }
        }
    }

    private TextView emptySignal(String message) {
        TextView empty = text(message, 14, MUTED, false);
        empty.setBackground(background(Color.WHITE));
        empty.setPadding(dp(14), dp(14), dp(14), dp(14));
        return empty;
    }

    private void addSignalHeader(String header) {
        TextView title = text(header, 12, BLUE, true);
        title.setPadding(0, dp(9), 0, dp(7));
        detectionContainer.addView(title);
    }

    private void addDetectionCard(ZovMonitorService.Detection detection, boolean fresh) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(background(Color.WHITE));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        cardParams.bottomMargin = dp(10);
        detectionContainer.addView(card, cardParams);

        TextView label = text(ProtocolInterpretation.kindLabel(detection.rawKind)
            + "  ·  " + detection.frequencyMhz + " МГц", 21,
            fresh ? RED : INK, true);
        card.addView(label);
        card.addView(text(ProtocolInterpretation.bandLabel(detection.frequencyMhz),
            12, MUTED, false));

        boolean tentative = detection.tentativeLevel >= 0
            && detection.tentativeLevel <= 31;
        TextView level = text(tentative
            ? "Уровень (предварительно): ≈" + detection.tentativeLevel + " / 31"
            : "Уровень: не расшифрован", 15, INK, true);
        level.setPadding(0, dp(8), 0, dp(6));
        card.addView(level);

        ProgressBar bar = new ProgressBar(this, null,
            android.R.attr.progressBarStyleHorizontal);
        bar.setMax(31);
        bar.setProgress(tentative ? detection.tentativeLevel : 0);
        bar.setProgressTintList(ColorStateList.valueOf(fresh ? RED : BLUE));
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(Color.rgb(223, 229, 234)));
        card.addView(bar, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(11)));

        String timestamp = new SimpleDateFormat("HH:mm:ss", Locale.ROOT)
            .format(new Date(detection.lastTime));
        TextView details = text((fresh ? "Свежий BLE" : "Прошлое обнаружение")
            + " · Последний пакет: " + timestamp
            + "\nИсходное BLE: " + detection.rawKind + " "
            + detection.frequencyMhz + " " + detection.extra
            + " · пакетов: " + detection.packets
            + "\nУровень: " + ProtocolInterpretation.levelEvidence(detection.tentativeLevel)
            + ". Наличие строки на LCD не доказано.",
            12, MUTED, false);
        details.setPadding(0, dp(8), 0, 0);
        card.addView(details);
    }

    private String exportPayload(String format) {
        if ("events".equals(format)) {
            StringBuilder sb = new StringBuilder("ZOV Monitor v1.4 — локальная история BLE-событий\n");
            for (String line : PersistentEventLog.read(this)) sb.append(line).append('\n');
            return sb.toString();
        }
        return "txt".equals(format) ? ZovMonitorService.logText() :
            ZovMonitorService.structuredExport(format);
    }

    private void exportLog(String format) {
        String payload = exportPayload(format);
        if (payload.isEmpty()) {
            Toast.makeText(this, "Журнал пока пуст", Toast.LENGTH_SHORT).show();
            return;
        }
        pendingExportFormat = format;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.setType("csv".equals(format) ? "text/csv" :
            "json".equals(format) ? "application/json" : "text/plain");
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.putExtra(Intent.EXTRA_TITLE, "zov-" +
            ("events".equals(format) ? "events" : "ble") + "-v14-" +
            System.currentTimeMillis() + "." + ("events".equals(format) ? "txt" : format));
        startActivityForResult(intent, REQUEST_EXPORT);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode,
                                             Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_EXPORT && resultCode == RESULT_OK
                && data != null && data.getData() != null) {
            try (OutputStream out = getContentResolver()
                    .openOutputStream(data.getData())) {
                if (out == null) throw new IllegalStateException("Нет файла");
                String payload = exportPayload(pendingExportFormat);
                out.write(payload.getBytes(StandardCharsets.UTF_8));
                Toast.makeText(this, "Журнал " + pendingExportFormat.toUpperCase(
                    Locale.ROOT) + " сохранён", Toast.LENGTH_LONG).show();
            } catch (Exception error) {
                Toast.makeText(this, "Не удалось сохранить: " +
                    error.getMessage(), Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions,
                                                     int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        if (code == REQUEST_PERMISSIONS) {
            if (bluetoothAllowed()) {
                if (Build.VERSION.SDK_INT >= 33 &&
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                    Toast.makeText(this, "Без разрешения уведомления о событиях "
                        + "могут не появляться на экране блокировки.",
                        Toast.LENGTH_LONG).show();
                }
                launchService();
            } else {
                Toast.makeText(this, "Нет доступа к Bluetooth",
                    Toast.LENGTH_LONG).show();
            }
        }
    }

    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(refresher);
        handler.post(refresher);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(refresher);
        super.onPause();
        // Intentionally DO NOT stop foreground BLE service.
    }
}
