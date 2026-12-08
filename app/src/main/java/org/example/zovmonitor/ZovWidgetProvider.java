package org.example.zovmonitor;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.SystemClock;
import android.view.View;
import android.widget.RemoteViews;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.List;

/** Five latest ZOV frequency entries. Push-updated by the existing BLE service. */
public final class ZovWidgetProvider extends AppWidgetProvider {
    private static final int[] ROW_IDS = {
            R.id.zov_widget_row1, R.id.zov_widget_row2,
            R.id.zov_widget_row3, R.id.zov_widget_row4,
            R.id.zov_widget_row5
    };
    private static final int FRESH_COLOR = Color.rgb(234, 247, 255);
    private static final int STALE_COLOR = Color.rgb(140, 166, 183);

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) manager.updateAppWidget(id, buildView(context));
    }

    /** App widgets do not start a BLE scan; this reads the user-started service. */
    public static void updateAll(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        int[] ids = manager.getAppWidgetIds(
                new ComponentName(context, ZovWidgetProvider.class));
        if (ids.length == 0) return;
        RemoteViews view = buildView(context);
        for (int id : ids) manager.updateAppWidget(id, view);
    }

    private static RemoteViews buildView(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.zov_widget);
        Intent open = new Intent(context, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap = PendingIntent.getActivity(context, 701, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        views.setOnClickPendingIntent(R.id.zov_widget_root, tap);

        ZovMonitorService.Snapshot snap = ZovMonitorService.snapshot();
        long now = SystemClock.elapsedRealtime();
        boolean linkFresh = BleLinkQuality.isFresh(snap.running,
                snap.scanning, now, snap.lastElapsed);
        if (linkFresh) {
            views.setTextViewText(R.id.zov_widget_status,
                    BleLinkQuality.format(snap.bleRssiDbm, true));
        } else if (snap.running && snap.scanning) {
            views.setTextViewText(R.id.zov_widget_status,
                    BleLinkQuality.format(snap.bleRssiDbm, false));
        } else if (snap.running) {
            views.setTextViewText(R.id.zov_widget_status,
                    "BLE не сканирует · нет свежих данных");
        } else {
            views.setTextViewText(R.id.zov_widget_status,
                    "Мониторинг остановлен · старые данные");
        }

        boolean liveOnly = context.getSharedPreferences(ZovMonitorService.PREFS,
                Context.MODE_PRIVATE).getBoolean(ZovMonitorService.PREF_LIVE_ONLY, true);
        List<ZovMonitorService.Detection> shown = ActiveSignalFilter.select(
                snap.detections, d -> d.lastElapsed, liveOnly,
                snap.running && snap.scanning, now, ROW_IDS.length);
        int count = 0;
        for (ZovMonitorService.Detection detection : shown) {
            if (count == ROW_IDS.length) break;
            boolean fresh = snap.running && snap.scanning
                    && now >= detection.lastElapsed
                    && ActiveSignalFilter.isRecent(now, detection.lastElapsed);
            views.setViewVisibility(ROW_IDS[count], View.VISIBLE);
            views.setTextViewText(ROW_IDS[count], ZovWidgetText.line(
                    detection.displayKind, detection.frequencyMhz,
                    detection.tentativeLevel, fresh));
            views.setTextColor(ROW_IDS[count], fresh ? FRESH_COLOR : STALE_COLOR);
            count++;
        }
        for (int i = count; i < ROW_IDS.length; i++) {
            views.setViewVisibility(ROW_IDS[i], View.GONE);
        }
        views.setViewVisibility(R.id.zov_widget_no_data,
                count == 0 ? View.VISIBLE : View.GONE);
        views.setTextViewText(R.id.zov_widget_no_data,
                liveOnly ? "Нет свежих сигналов за 6 секунд" :
                    snap.running ? "Нет обнаружений в BLE" : "Запусти мониторинг ZOV");
        views.setTextViewText(R.id.zov_widget_footer,
                liveOnly ? "Только свежие BLE · не точная копия экрана ZOV" :
                    "● свежие   ○ история · уровни ZOV (прибл.)");
        return views;
    }
}
