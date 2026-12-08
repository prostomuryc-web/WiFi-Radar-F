import org.example.zovmonitor.ZovWidgetText;

public final class ZovWidgetTextSelfTest {
    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        String fpv = ZovWidgetText.line("FPV", 8160, 7, true);
        String dig = ZovWidgetText.line("DIG", 5770, 12, true);
        String stale = ZovWidgetText.line("DIG", 5825, 8, false);
        require(fpv.contains("FPV") && fpv.contains("8160") && fpv.contains("≈7"), "FPV");
        require(dig.contains("DIG") && dig.contains("5770") && dig.contains("≈12"), "DIG");
        require(!dig.contains("DJI"), "do not identify DJI from DIG");
        require(fpv.startsWith("● ") && stale.startsWith("○ "), "freshness");
        require(ZovWidgetText.line("FPV", 3240, -1, false).contains("≈?"), "unknown");
        System.out.println("OK — five-row widget shows type, MHz, tentative level, freshness");
    }
}
