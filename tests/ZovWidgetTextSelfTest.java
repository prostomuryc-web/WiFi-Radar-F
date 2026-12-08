import org.example.zovmonitor.ZovWidgetText;

public final class ZovWidgetTextSelfTest {
    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        String fpv = ZovWidgetText.line("FPV", 8160, 7, true);
        String dji = ZovWidgetText.line("DJI", 5770, 12, true);
        String stale = ZovWidgetText.line("DJI", 5825, 8, false);
        require(fpv.contains("FPV") && fpv.contains("8160") && fpv.contains("ур. 7"), "FPV");
        require(dji.contains("DJI") && dji.contains("5770") && dji.contains("ур. 12"), "DJI");
        require(fpv.startsWith("● ") && stale.startsWith("○ "), "freshness");
        require(ZovWidgetText.line("FPV", 3240, -1, false).contains("ур. ?"), "unknown");
        require(!dji.contains("из 31"), "no long voice-like text");
        System.out.println("OK — five-row widget format for type, frequency, level and stale data");
    }
}
