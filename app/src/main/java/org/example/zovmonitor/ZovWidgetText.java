package org.example.zovmonitor;

/** Small, plain formatter that can be unit tested without an Android runtime. */
public final class ZovWidgetText {
    private ZovWidgetText() {}
    public static String line(String kind, int mhz, int level, boolean fresh) {
        String category = "FPV".equals(kind) ? "FPV" :
                "DJI".equals(kind) ? "DJI?" : "?";
        String display = level >= 0 && level <= 31 ? Integer.toString(level) : "?";
        return (fresh ? "● " : "○ ") + category + "  " + mhz
                + " МГц   ур. " + display;
    }
}
