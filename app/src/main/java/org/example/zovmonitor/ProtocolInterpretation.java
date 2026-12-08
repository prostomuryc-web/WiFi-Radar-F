package org.example.zovmonitor;

/** Conservative BLE diagnostics: observations are not proof of an LCD state. */
public final class ProtocolInterpretation {
    private ProtocolInterpretation() {}

    /** DIG is the actual BLE code; DJI is only an unverified LCD correlation. */
    public static String kindLabel(String rawKind) {
        if ("DIG".equals(rawKind)) return "Цифровой (DIG)";
        if ("FPV".equals(rawKind)) return "FPV";
        return rawKind == null || rawKind.isEmpty() ? "неизвестен" : rawKind;
    }

    /** Bands overlap across manufacturers; never identify a drone by MHz alone. */
    public static String bandLabel(int mhz) {
        if (mhz >= 5700 && mhz <= 5900)
            return "5,8 ГГц · общая полоса FPV и цифровых систем";
        if (mhz >= 2400 && mhz <= 2500)
            return "2,4 ГГц · общая полоса разных радиосистем";
        if (mhz >= 3200 && mhz <= 3500) return "3,3 ГГц · полоса FPV";
        if (mhz >= 4850 && mhz <= 5350) return "4,9–5,3 ГГц";
        if (mhz >= 5530 && mhz <= 6200) return "5,5–6,2 ГГц";
        if (mhz > 6200 && mhz <= 7500) return "6,2–7,5 ГГц";
        if (mhz > 7500 && mhz <= 9200) return "7,5–9,2 ГГц";
        if (mhz >= 850 && mhz <= 1000) return "Около 900 МГц";
        if (mhz >= 1300 && mhz <= 1500) return "Около 1,4 ГГц";
        return "Тип радиолинии по частоте не установлен";
    }

    /** Estimates checked against some photos/logs, not an official BLE spec. */
    public static String levelEvidence(int level) {
        if (level < 0 || level > 31) return "не расшифрован";
        if (level >= 5 && level <= 12) return "сверялся с наблюдениями, предварительно";
        return "предположение, не проверено";
    }

    public static String screenState(boolean scanning, boolean recent, boolean known) {
        if (!known) return "нет BLE-пакета";
        if (!scanning) return "история (мониторинг выключен)";
        return recent ? "BLE-пакет недавно; LCD неизвестен" :
                "BLE-пакет устарел; LCD неизвестен";
    }
}
