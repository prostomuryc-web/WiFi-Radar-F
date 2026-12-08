package org.example.zovmonitor;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Bounded local-only event history. No network, USB, or cloud access. */
public final class PersistentEventLog {
    private static final String STORE = "zov_event_history_v14";
    private static final String KEY = "events_latest_first";
    private static final int MAX_EVENTS = 250;

    private PersistentEventLog() {}

    public static synchronized List<String> read(Context context) {
        ArrayList<String> out = new ArrayList<>();
        SharedPreferences prefs = context.getSharedPreferences(STORE, Context.MODE_PRIVATE);
        try {
            JSONArray data = new JSONArray(prefs.getString(KEY, "[]"));
            for (int i = 0; i < data.length() && out.size() < MAX_EVENTS; i++) {
                String line = data.optString(i, "");
                if (!line.isEmpty()) out.add(line);
            }
        } catch (JSONException ignored) {
            // Corrupt local history should never stop the BLE monitor.
        }
        return out;
    }

    public static synchronized void add(Context context, String message) {
        if (message == null || message.isEmpty()) return;
        List<String> old = read(context);
        JSONArray next = new JSONArray();
        next.put(message);
        for (int i=0; i<old.size() && i<MAX_EVENTS-1; i++) next.put(old.get(i));
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            .edit().putString(KEY, next.toString()).apply();
    }

    public static synchronized void clear(Context context) {
        context.getSharedPreferences(STORE, Context.MODE_PRIVATE)
            .edit().remove(KEY).apply();
    }
}
