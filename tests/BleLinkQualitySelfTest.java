import org.example.zovmonitor.BleLinkQuality;

public final class BleLinkQualitySelfTest {
    private static void test(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
    }

    public static void main(String[] args) {
        test(BleLinkQuality.bars(BleLinkQuality.NO_RSSI) == 0, "missing");
        test(BleLinkQuality.bars(-49) == 4, "excellent");
        test(BleLinkQuality.bars(-60) == 4, "boundary excellent");
        test(BleLinkQuality.bars(-61) == 3, "good");
        test(BleLinkQuality.bars(-70) == 3, "boundary good");
        test(BleLinkQuality.bars(-71) == 2, "medium");
        test(BleLinkQuality.bars(-82) == 2, "boundary medium");
        test(BleLinkQuality.bars(-83) == 1, "weak");
        test(BleLinkQuality.isFresh(true, true, 100000L, 90000L), "recent");
        test(!BleLinkQuality.isFresh(true, true, 110001L, 90000L), "old sample");
        test(!BleLinkQuality.isFresh(true, false, 100000L, 90000L), "scan stopped");
        test(!BleLinkQuality.isFresh(false, true, 100000L, 90000L), "service stopped");
        test(!BleLinkQuality.isFresh(true, true, 100000L, 0L), "never scanned");
        test(BleLinkQuality.format(-67, true).contains("-67 dBm"), "actual RSSI");
        test(BleLinkQuality.format(-67, true).contains("хороший"), "band");
        test(BleLinkQuality.format(-67, false).contains("нет свежих пакетов"), "old RSSI marked stale");
        test(BleLinkQuality.format(BleLinkQuality.NO_RSSI, false).contains("нет данных"),
                "no RSSI must not invent strength");
        System.out.println("OK — BLE RSSI strength, age, status and display bands");
    }
}
