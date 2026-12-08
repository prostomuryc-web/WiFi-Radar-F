package org.example.zovmonitor;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToLongFunction;

/**
 * Approximation of visible ZOV entries from recent BLE advertising packets.
 * It cannot know which lines the physical LCD is displaying.
 */
public final class ActiveSignalFilter {
    public static final long LIVE_WINDOW_MS = 6000L;

    private ActiveSignalFilter() {}

    public static boolean isRecent(long now, long lastSeen) {
        return lastSeen > 0 && now >= lastSeen
                && now - lastSeen <= LIVE_WINDOW_MS;
    }

    /** Input must already be ordered by last packet descending. */
    public static <T> List<T> select(List<T> items, ToLongFunction<T> lastSeen,
                                     boolean liveOnly, boolean scannerActive,
                                     long now, int limit) {
        ArrayList<T> out = new ArrayList<>();
        if (limit <= 0 || (liveOnly && !scannerActive)) return out;
        for (T item : items) {
            if (liveOnly && !isRecent(now, lastSeen.applyAsLong(item))) continue;
            out.add(item);
            if (out.size() == limit) break;
        }
        return out;
    }
}
