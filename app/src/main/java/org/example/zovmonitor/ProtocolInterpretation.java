package org.example.zovmonitor;

/** Conservative BLE diagnostics: observations are not proof of an LCD state. */
public final class ProtocolInterpretation {
    private ProtocolInterpretation() {}

    public static String kindLabel(String rawKind) {
        if ("DIG".equals(rawKind)) return "DIG (DJI?)";
        if ("FPV".equals(rawKind)) return "FPV";
        return rawKind == null || rawKind.isEmpty() ? "неизвестен" : rawKind;
    }

    /** These level values have examples in the supplied ZOV field log/photos. */
    public static String levelEvidence(int level) {
        if (level < 0 || level > 31) return "не расшифрован";
        if (level >= 5 && level <= 12) return "наблюдался в журнале";
        return "предположение, не проверено";
    }

    public static String screenState(boolean scanning, boolean recent, boolean known) {
        if (!known) return "нет BLE-пакета";
        if (!scanning) return "история (мониторинг выключен)";
        return recent ? "BLE-пакет недавно; LCD неизвестен" :
                "BLE-пакет устарел; LCD неизвестен";
    }
}
