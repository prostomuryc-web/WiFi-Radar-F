import org.example.zovmonitor.SpeechAlertFormatter;

public class SpeechAlertFormatterSelfTest {
    private static void require(boolean passed, String label) {
        if (!passed) throw new AssertionError(label);
    }
    public static void main(String[] args) {
        String fpv = SpeechAlertFormatter.format("FPV", 8160, 7);
        String dji = SpeechAlertFormatter.format("DJI", 5825, 8);
        require(fpv.equals("Внимание! Возможный сигнал FPV. Частота 8160 мегагерц. Уровень сигнала 7."), "FPV voice");
        require(dji.equals("Внимание! Возможный сигнал DJI. Частота 5825 мегагерц. Уровень сигнала 8."), "DJI voice");
        require(!fpv.contains("из 31") && !dji.contains("из 31"), "no maximum in speech");
        require(SpeechAlertFormatter.format("FPV", 3240, -1).contains("не определён"), "unknown level");
        require(SpeechAlertFormatter.format("FPV", 3240, 31).endsWith("Уровень сигнала 31."), "full range formatting");
        require(SpeechAlertFormatter.format("DJI", 5770, 10).endsWith("Уровень сигнала 10."), "actual detected 10");
        require(SpeechAlertFormatter.format("DJI", 5770, 12).endsWith("Уровень сигнала 12."), "actual detected 12");
        System.out.println("OK — Russian speech includes type, frequency, level only");
    }
}
