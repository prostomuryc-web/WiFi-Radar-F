package org.example.zovmonitor;

/** Russian speech for candidate BLE events; never invents signal measurements. */
public final class SpeechAlertFormatter {
    private SpeechAlertFormatter() {}

    public static String format(String category, int mhz, int tentativeLevel) {
        String kind = "FPV".equals(category) ? "FPV" :
                "DJI".equals(category) ? "DJI" : "неизвестного типа";
        StringBuilder message = new StringBuilder("Внимание! Возможный сигнал ")
                .append(kind).append(". Частота ").append(mhz)
                .append(" мегагерц.");
        if (tentativeLevel >= 0 && tentativeLevel <= 31) {
            message.append(" Уровень сигнала ").append(tentativeLevel).append(".");
        } else {
            message.append(" Уровень сигнала не определён.");
        }
        // Intentionally do NOT say "из 31", "по шкале 31" or distance.
        return message.toString();
    }

    /** Re-announcement after a >=5-step increase on this exact frequency. */
    public static String formatRising(String category, int mhz, int level) {
        String kind = "FPV".equals(category) ? "FPV" :
                "DJI".equals(category) ? "DJI" : "неизвестного типа";
        return "Внимание! " + kind + ". Частота " + mhz +
                " мегагерц. Сигнал усилился. Уровень сигнала " + level + ".";
    }

    /** Level 20 is a user-selected caution marker, NOT a proven threat metric. */
    public static String formatHigh(String category, int mhz, int level) {
        return format(category, mhz, level) +
                " Высокий уровень сигнала. Возможная опасность.";
    }
}
