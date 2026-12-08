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
        String growing = SpeechAlertFormatter.formatRising("DJI", 5770, 12);
        require(growing.equals("Внимание! DJI. Частота 5770 мегагерц. " +
                "Сигнал усилился. Уровень сигнала 12."), "five-step spoken increase");
        String high = SpeechAlertFormatter.formatHigh("FPV", 3240, 20);
        require(high.contains("Частота 3240 мегагерц."), "high frequency in speech");
        require(high.contains("Уровень сигнала 20."), "high value in speech");
        require(high.contains("Возможная опасность."), "high warning in speech");
        require(!growing.contains("из 31") && !high.contains("из 31"),
                "voice never mentions scale maximum");
        System.out.println("OK — Russian FPV/DJI speech, frequency, rising value, level-20 warning");
    }
}
