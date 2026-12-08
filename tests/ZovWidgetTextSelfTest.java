import org.example.zovmonitor.ZovWidgetText;

public final class ZovWidgetTextSelfTest {
    private static void ensure(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        ensure("● FPV  3240 МГц   ур. 6".equals(
            ZovWidgetText.line("FPV", 3240, 6, true)), "FPV is fresh");
        ensure("○ DJI  5770 МГц   ур. 10".equals(
            ZovWidgetText.line("DJI", 5770, 10, false)), "stale DJI 10");
        ensure(ZovWidgetText.line("DJI", 5806, -1, true).endsWith("ур. ?"),
            "unknown BLE level is not invented");
        ensure(ZovWidgetText.line("FPV", 3295, 31, true).endsWith("ур. 31"),
            "31 in widget range");
        System.out.println("OK — five-row widget entry formatting");
    }
}
