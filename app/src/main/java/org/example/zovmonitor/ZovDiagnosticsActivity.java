package org.example.zovmonitor;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.WindowInsets;
import android.graphics.Insets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

/** Packet diagnostics with manually labelled LCD comparisons. */
public final class ZovDiagnosticsActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView latest, comparisonInfo;
    private EditText frequency, level;
    private CheckBox isFpv;
    private final Runnable updater = new Runnable() {
        @Override public void run() {
            refresh();
            handler.postDelayed(this, 2200L);
        }
    };

    private int dp(int px) {
        return Math.round(px * getResources().getDisplayMetrics().density);
    }

    private TextView label(String content, int sp, boolean bold) {
        TextView t = new TextView(this);
        t.setText(content);
        t.setTextSize(sp);
        t.setTextColor(Color.rgb(28, 48, 65));
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setPadding(0, dp(7), 0, dp(7));
        return t;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setOnApplyWindowInsetsListener((view, inset) -> {
            Insets bars = inset.getInsets(WindowInsets.Type.systemBars());
            view.setPadding(0, bars.top, 0, bars.bottom);
            return inset;
        });
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(17), dp(12), dp(17), dp(24));
        root.setBackgroundColor(Color.rgb(245, 248, 251));
        scroll.addView(root);

        root.addView(label("Диагностика ZOV · BLE", 24, true));
        root.addView(label("Здесь видны оригинальные коды. DIG → DJI остаётся "
            + "рабочей гипотезой; какие строки показаны на LCD, из BLE пока неизвестно.",
            14, false));

        Button about = new Button(this);
        about.setText("О ПРИБОРЕ И ПРОШИВКЕ");
        about.setOnClickListener(v -> startActivity(
            new Intent(this, ZovAboutActivity.class)));
        root.addView(about);

        root.addView(label("СРАВНИТЬ С ДИСПЛЕЕМ ZOV", 15, true));
        root.addView(label("Введи частоту и уровень с экрана в момент проверки. "
            + "Нажатие создаёт запись LCD_MANUAL, а не пакет Bluetooth.",
            12, false));

        isFpv = new CheckBox(this);
        isFpv.setText("Это FPV (иначе DIG / предположительно DJI)");
        root.addView(isFpv);
        frequency = new EditText(this);
        frequency.setHint("Частота на LCD, МГц (например, 5785)");
        frequency.setSingleLine(true);
        frequency.setInputType(InputType.TYPE_CLASS_NUMBER);
        root.addView(frequency);
        level = new EditText(this);
        level.setHint("Уровень на LCD, 0–31 (например, 8)");
        level.setSingleLine(true);
        level.setInputType(InputType.TYPE_CLASS_NUMBER);
        root.addView(level);
        Button capture = new Button(this);
        capture.setText("ЗАПИСАТЬ ПОКАЗАНИЕ LCD");
        capture.setOnClickListener(v -> addLcdNote());
        root.addView(capture);

        comparisonInfo = label("", 13, false);
        root.addView(comparisonInfo);

        root.addView(label("ПОСЛЕДНИЕ ПАКЕТЫ И НАБЛЮДЕНИЯ", 16, true));
        latest = label("Журнал пуст", 12, false);
        latest.setTextIsSelectable(true);
        root.addView(latest);
        setContentView(scroll);
        refresh();
    }

    private void addLcdNote() {
        int mhz, value;
        try {
            mhz = Integer.parseInt(frequency.getText().toString().trim());
            value = Integer.parseInt(level.getText().toString().trim());
        } catch (NumberFormatException ignored) {
            Toast.makeText(this, "Введи частоту и уровень числами",
                Toast.LENGTH_LONG).show();
            return;
        }
        boolean saved = ZovMonitorService.recordScreenObservation(
            isFpv.isChecked() ? "FPV" : "DIG", mhz, value);
        Toast.makeText(this, saved ? "Наблюдение записано как LCD_MANUAL" :
            "Запусти мониторинг; частота 1–20000, уровень 0–31",
            Toast.LENGTH_LONG).show();
        refresh();
    }

    private void refresh() {
        if (latest == null) return;
        ZovMonitorService.Snapshot s = ZovMonitorService.snapshot();
        long now = SystemClock.elapsedRealtime();
        StringBuilder head = new StringBuilder();
        head.append(s.running ? "Мониторинг запущен" : "Мониторинг остановлен")
            .append(s.scanning ? " · сканирует\n" : " · сканирование неактивно\n")
            .append("BLE MAC: ").append(s.mac)
            .append("\nПолучено пакетов: ").append(s.packets)
            .append("\nRSSI: ").append(BleLinkQuality.format(s.bleRssiDbm,
                BleLinkQuality.isFresh(s.running, s.scanning, now, s.lastElapsed)))
            .append("\nРезервный режим: ").append(ZovWakeScan.getStatus(this))
            .append("\nПоследний резервный пакет: ").append(
                getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
                  .getString(ZovWakeScan.PREF_LAST_TEXT, "нет"))
            .append("\n\nСтатусы частот (пакет ≠ строка LCD):\n");

        for (ZovMonitorService.Detection d : s.detections) {
            head.append(ProtocolInterpretation.kindLabel(d.rawKind)).append(" ")
                .append(d.frequencyMhz).append(" МГц  уровень ")
                .append(d.tentativeLevel >= 0 ? Integer.toString(d.tentativeLevel) : "?")
                .append(" (").append(ProtocolInterpretation.levelEvidence(d.tentativeLevel))
                .append(")\n   ")
                .append(ProtocolInterpretation.screenState(s.scanning,
                    ActiveSignalFilter.isRecent(now, d.lastElapsed), true))
                .append(" · код ").append(d.extra).append('\n');
        }

        comparisonInfo.setText(head.toString());

        List<BleSample> samples = ZovMonitorService.recentSamples(35);
        StringBuilder body = new StringBuilder();
        if (samples.isEmpty()) body.append("Нет записей. Запусти мониторинг.");
        for (BleSample sample : samples) {
            body.append(sample.brief()).append('\n');
            if (!sample.rawHex.isEmpty()) body.append("HEX ")
                .append(sample.rawHex).append('\n');
            body.append('\n');
        }
        latest.setText(body.toString());
    }

    @Override protected void onResume() {
        super.onResume();
        handler.removeCallbacks(updater);
        handler.post(updater);
    }
    @Override protected void onPause() {
        handler.removeCallbacks(updater);
        super.onPause();
    }
}
