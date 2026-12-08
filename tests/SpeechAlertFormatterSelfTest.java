import org.example.zovmonitor.SpeechAlertFormatter;

public final class SpeechAlertFormatterSelfTest {
    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        String fpv = SpeechAlertFormatter.format("FPV", 8160, 7);
        String dig = SpeechAlertFormatter.format("DIG", 5825, 8);
        require(fpv.contains("сигнал FPV") && fpv.contains("8160 мегагерц"), "FPV voice");
        require(dig.contains("сигнал цифрового типа (DIG)") && dig.contains("5825"), "DIG voice");
        require(!dig.contains("DJI"), "never claim DJI from DIG");
        require(SpeechAlertFormatter.format("FPV", 3240, -1).contains("не определён"), "unknown");
        require(SpeechAlertFormatter.format("DIG", 5770, 10).contains("уровень 10"), "known 10");
        require(SpeechAlertFormatter.formatRising("DIG", 5770, 12).contains("увеличился до 12"),
            "increase wording");
        String high = SpeechAlertFormatter.formatHigh("FPV", 3240, 20);
        require(high.contains("предварительной расшифровке"), "uncertain level high");
        require(!high.contains("опасност"), "no ungrounded danger claims");
        require(!dig.contains("из 31"), "no maximum in speech");
        System.out.println("OK — Russian DIG/FPV speech, no dangerous-distance inference");
    }
}
