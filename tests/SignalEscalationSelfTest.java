import org.example.zovmonitor.SignalEscalation;
import org.example.zovmonitor.SignalEscalation.Decision;

public final class SignalEscalationSelfTest {
    private static void eq(Object actual, Object want, String label) {
        if (!actual.equals(want)) throw new AssertionError(
            label + ": got " + actual + ", expected " + want);
    }

    public static void main(String[] args) {
        SignalEscalation same = new SignalEscalation();
        eq(same.observe(7, 1, true, 1000, true), Decision.FIRST,
            "first detected frequency");
        eq(same.observe(9, 1, true, 1200, false), Decision.NONE,
            "two-level rise ignored");
        eq(same.observe(11, 1, true, 1500, false), Decision.NONE,
            "four-level rise ignored");
        eq(same.observe(12, 1, true, 4700, false), Decision.RISING,
            "five-level rise announced");
        eq(same.observe(14, 1, true, 4850, false), Decision.NONE,
            "no repeat on adjacent packets");
        eq(same.observe(17, 1, true, 8500, false), Decision.RISING,
            "second five-level rise announced");
        eq(same.observe(19, 1, true, 8700, false), Decision.NONE,
            "less than five");
        eq(same.observe(20, 1, true, 9000, false), Decision.HIGH,
            "twenty priority even if rise smaller than step");
        eq(same.observe(21, 1, true, 9300, false), Decision.NONE,
            "high not repeated");
        eq(same.observe(18, 1, true, 11000, false), Decision.NONE,
            "dip ignored");
        eq(same.observe(20, 1, true, 15000, false), Decision.NONE,
            "recovered level does not re-alert");
        eq(same.observe(25, 1, true, 19000, false), Decision.RISING,
            "high event followed by further five-step increase");
        eq(same.observe(26, 1, true, 20000, false), Decision.NONE,
            "no spam");
        eq(same.observe(20, 1, true, 50000, true), Decision.HIGH,
            "a new episode can announce high again");

        SignalEscalation otherFrequency = new SignalEscalation();
        eq(otherFrequency.observe(8, 1, true, 8500, true), Decision.FIRST,
            "separate frequency has independent state");

        SignalEscalation onlyFpv = new SignalEscalation();
        eq(onlyFpv.observe(20, 1, false, 1000, true), Decision.NONE,
            "disabled DJI must be silent even at 20");
        eq(onlyFpv.observe(12, 15, true, 1200, false), Decision.NONE,
            "below user threshold");
        eq(onlyFpv.observe(-1, 15, true, 1600, false), Decision.NONE,
            "unrecognized BLE level");
        eq(onlyFpv.observe(15, 15, true, 2000, false), Decision.FIRST,
            "crossing selected threshold");
        eq(onlyFpv.observe(20, 15, true, 2200, false), Decision.HIGH,
            "urgent high alert bypasses repeat cooldown");
        eq(onlyFpv.observe(20, 15, true, 2400, false), Decision.NONE,
            "no high spam");
        onlyFpv.reset();
        eq(onlyFpv.observe(12, 10, true, 3000, false), Decision.FIRST,
            "setting changes can restart alert baseline");
        eq(onlyFpv.observe(17, 10, true, 3200, false), Decision.NONE,
            "rate limit rising alert");
        eq(onlyFpv.observe(17, 10, true, 7000, false), Decision.RISING,
            "delayed rising alert kept until cooldown");

        System.out.println("OK — five-step escalation, threshold 20, mute, per-frequency, no repeats");
    }
}
