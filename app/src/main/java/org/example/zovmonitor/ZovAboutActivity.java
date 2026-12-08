package org.example.zovmonitor;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Manual device metadata. No undocumented read/write command to ZOV. */
public final class ZovAboutActivity extends Activity {
    public static final String PREF_FIRMWARE = "manually_entered_firmware";
    private EditText firmware;

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private TextView line(String str, int sp, boolean bold) {
        TextView v = new TextView(this);
        v.setText(str);
        v.setTextSize(sp);
        v.setTextColor(Color.rgb(30, 48, 66));
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        v.setPadding(0, dp(9), 0, dp(9));
        return v;
    }
    private void link(LinearLayout root, String text, String url) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(v -> {
            try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
            catch (RuntimeException error) {
                Toast.makeText(this, "Не удалось открыть ссылку", Toast.LENGTH_LONG).show();
            }
        });
        root.addView(b);
    }

    @Override public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        ScrollView scroll = new ScrollView(this);
        scroll.setOnApplyWindowInsetsListener((view, inset) -> {
            Insets bars = inset.getInsets(WindowInsets.Type.systemBars());
            view.setPadding(0, bars.top, 0, bars.bottom);
            return inset;
        });
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(30));
        scroll.addView(root);

        root.addView(line("О ZOV H231", 26, true));
        root.addView(line("ZOV Monitor v1.4 — экспериментальная интеграция по "
            + "Bluetooth Low Energy.\n"
            + "BLE MAC: " + getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
              .getString(ZovMonitorService.PREF_MAC, ZovMonitorService.DEFAULT_MAC)
            + "\nТекущий режим: только чтение BLE advertising, без BLE GATT.\n"
            + "Bluetooth RSSI относится к приёму телефона от детектора, "
            + "а не к сигналу FPV/DJI.", 14, false));

        root.addView(line("Версия прошивки детектора (указывается вручную)", 15, true));
        firmware = new EditText(this);
        firmware.setHint("Например 4.1b802 — проверь в меню ZOV");
        firmware.setSingleLine(true);
        firmware.setText(getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE)
            .getString(PREF_FIRMWARE, ""));
        root.addView(firmware);
        Button save = new Button(this);
        save.setText("СОХРАНИТЬ ВЕРСИЮ ПРОШИВКИ");
        save.setOnClickListener(v -> {
            String version=firmware.getText().toString().trim();
            if (version.length()>50) version=version.substring(0,50);
            getSharedPreferences(ZovMonitorService.PREFS, MODE_PRIVATE).edit()
                .putString(PREF_FIRMWARE, version).apply();
            Toast.makeText(this, "Версия записана вручную", Toast.LENGTH_SHORT).show();
        });
        root.addView(save);

        root.addView(line("Что подтверждено и что неизвестно", 16, true));
        root.addView(line("Известны BLE-пакеты с сырой категорией FPV или DIG, "
            + "частотой и дополнительным числовым полем. DIG теперь отображается "
            + "как цифровой сигнал, не как доказанный DJI.\n"
            + "Уровни 5–12 сверялись с журналами и фотографиями; "
            + "остальные уровни и последние две цифры числа требуют проверки.\n"
            + "Детектор может удерживать частоты на LCD дольше, чем телефон "
            + "получает BLE-пакеты: точный список строк LCD нам неизвестен.\n"
            + "Wi-Fi детектора используется для обновлений; поток "
            + "обнаружений через Wi-Fi не подтверждён.\n"
            + "Резервный скан PendingIntent не обещает мгновенных тревог "
            + "после завершения фонового сервиса.\n"
            + "USB не используется. Последние 250 событий сохраняются только на "
            + "телефоне, сырые BLE-пакеты — временно в памяти приложения.", 14, false));
        link(root, "ОФИЦИАЛЬНЫЕ ПРОШИВКИ И ДОКУМЕНТАЦИЯ",
            "https://asellabs.com/download.html");
        link(root, "РУКОВОДСТВО H231b (PDF)",
            "https://asellabs.com/files/h231b-manual.pdf");
        link(root, "ПОПРОСИТЬ СПЕЦИФИКАЦИЮ BLE У ASel Labs",
            "https://t.me/asel_labs_feedback_bot");
        setContentView(scroll);
    }
}
