package org.example.zovmonitor;

/** Russian speech for candidate BLE events; never claims distance or imminent danger. */
public final class SpeechAlertFormatter {
    private SpeechAlertFormatter() {}
    private static String kind(String category) {
        if ("FPV".equals(category)) return "FPV";
        if ("DIG".equals(category)) return "цифрового типа (DIG)";
        if ("DJI".equals(category)) return "DJI";
        return "неизвестного типа";
    }

    public static String format(String category, int mhz, int tentativeLevel) {
        StringBuilder message = new StringBuilder("Возможный сигнал ")
                .append(kind(category)).append(". Частота ").append(mhz)
                .append(" мегагерц.");
        if (tentativeLevel >= 0 && tentativeLevel <= 31)
            message.append(" Предположительный уровень ").append(tentativeLevel).append(".");
        else
            message.append(" Уровень не определён.");
        return message.toString();
    }

    public static String formatRising(String category, int mhz, int level) {
        return "Сигнал " + kind(category) + ". Частота " + mhz +
                " мегагерц. Предположительный уровень увеличился до " + level + ".";
    }

    /** Level 20 is an uncalibrated numeric marker, NOT a threat metric. */
    public static String formatHigh(String category, int mhz, int level) {
        return format(category, mhz, level) +
                " Повышенное числовое значение по предварительной расшифровке.";
    }
}
