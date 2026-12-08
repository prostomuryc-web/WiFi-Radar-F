package org.example.zovmonitor;

/** RSSI of phone reception of ZOV advertisements — NOT RF signals detected by ZOV. */
public final class BleLinkQuality {
    public static final int NO_RSSI = Integer.MIN_VALUE;
    public static final long FRESH_MS = 15000L;

    private BleLinkQuality() {}

    public static boolean isFresh(boolean running, boolean scanning,
                                  long nowElapsed, long lastPacketElapsed) {
        return running && scanning && lastPacketElapsed > 0
                && nowElapsed >= lastPacketElapsed
                && nowElapsed - lastPacketElapsed <= FRESH_MS;
    }

    /** Coarse display bands only; dBm is the actual Android BLE reading. */
    public static int bars(int rssiDbm) {
        if (rssiDbm == NO_RSSI) return 0;
        if (rssiDbm >= -60) return 4;
        if (rssiDbm >= -70) return 3;
        if (rssiDbm >= -82) return 2;
        return 1;
    }

    public static String quality(int rssiDbm) {
        switch (bars(rssiDbm)) {
            case 4: return "отличный";
            case 3: return "хороший";
            case 2: return "средний";
            case 1: return "слабый";
            default: return "неизвестен";
        }
    }

    public static String format(int rssiDbm, boolean fresh) {
        if (rssiDbm == NO_RSSI) return "BLE ZOV: нет данных";
        if (!fresh) return "BLE ZOV: последнее " + rssiDbm
                + " dBm · нет свежих пакетов";
        return "BLE ZOV: " + rssiDbm + " dBm · " + quality(rssiDbm);
    }
}
