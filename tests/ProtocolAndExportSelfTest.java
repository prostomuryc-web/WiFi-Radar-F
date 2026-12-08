import org.example.zovmonitor.BleSample;
import org.example.zovmonitor.ProtocolInterpretation;

public final class ProtocolAndExportSelfTest {
    private static void ok(boolean value, String test) {
        if (!value) throw new AssertionError(test);
    }
    public static void main(String[] args) {
        ok(ProtocolInterpretation.kindLabel("DIG").contains("Цифровой"), "DIG != DJI");
        ok(ProtocolInterpretation.levelEvidence(12).contains("предварительно"), "field evidence");
        ok(ProtocolInterpretation.levelEvidence(20).contains("предположение"), "untested high");
        ok(ProtocolInterpretation.bandLabel(5800).contains("5,8 ГГц"), "5.8 band");
        ok(ProtocolInterpretation.bandLabel(2412).contains("2,4 ГГц"), "2.4 band");
        ok(!ProtocolInterpretation.bandLabel(5800).contains("DJI"), "frequency not manufacturer");
        ok(ProtocolInterpretation.screenState(true,true,true).contains("LCD неизвестен"), "LCD not proven");
        ok(ProtocolInterpretation.screenState(true,false,true).contains("устарел"), "stale");
        ok(ProtocolInterpretation.screenState(false,false,true).contains("история"), "history");
        BleSample sample = new BleSample(1796720000000L, "BLE", -67, "DIG", "DIG",
                5770, 10, "0200", "1047", "DIG 5770 1047", "02010612FFA2", "");
        ok(sample.csvRow().contains("5770,10"), "numeric fields");
        ok(sample.jsonObject().contains("\"tentative_level\":10"), "json level");
        ok(sample.jsonObject().contains("\"origin\":\"BLE\""), "json source");
        ok(sample.jsonObject().contains("\"raw_kind\":\"DIG\""), "preserve raw kind");
        BleSample manual = new BleSample(1796720000000L, "LCD_MANUAL",
                Integer.MIN_VALUE, "DIG", "DIG", 5770, 10,
                "LCD_NOTE", "", "", "", "экран ZOV");
        ok(manual.jsonObject().contains("\"rssi_dbm\":null"), "LCD observation != BLE RSSI");
        ok(manual.csvRow().contains("LCD_MANUAL"), "label manual");
        BleSample malformed = new BleSample(1796720000000L, "BLE",
                -84, "FPV", "FPV", 3200, -1,
                "0100", "", "=HYPERLINK(\"bad\")", "ABCDEF", "");
        ok(malformed.csvRow().contains("'=HYPERLINK"), "CSV formula neutralization");
        ok(malformed.jsonObject().contains("\\\"bad\\\""), "json escaping");
        ok(malformed.jsonObject().contains("\"tentative_level\":null"), "unknown isn't zero");
        System.out.println("OK — BLE evidence, RF bands, LCD state, structured export");
    }
}
