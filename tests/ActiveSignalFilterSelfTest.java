import java.util.Arrays;
import java.util.List;
import org.example.zovmonitor.ActiveSignalFilter;

public final class ActiveSignalFilterSelfTest {
    private static void ensure(boolean good, String description) {
        if (!good) throw new AssertionError(description);
    }
    private static final class Sample {
        final String frequency;
        final long last;
        Sample(String frequency, long last) { this.frequency=frequency; this.last=last; }
    }
    public static void main(String[] args) {
        long now = 100000L;
        List<Sample> samples = Arrays.asList(
            new Sample("5785", now),
            new Sample("5813", now-3000),
            new Sample("5745", now-9000),
            new Sample("5809", now-22000));
        List<Sample> live=ActiveSignalFilter.select(samples,x->x.last,true,true,now,5);
        ensure(live.size()==2, "old discoveries disappear from main UI");
        ensure(live.get(0).frequency.equals("5785"),"first recent");
        ensure(live.get(1).frequency.equals("5813"),"second recent");
        ensure(ActiveSignalFilter.select(samples,x->x.last,true,false,now,5).isEmpty(),
            "stopped scan never shows phantom current signals");
        ensure(ActiveSignalFilter.select(samples,x->x.last,false,false,now,5).size()==4,
            "history preserved when toggle disabled");
        ensure(ActiveSignalFilter.select(samples,x->x.last,false,true,now,2).size()==2,
            "widget max rows");
        ensure(ActiveSignalFilter.isRecent(now,now-6000),"inclusive window");
        ensure(!ActiveSignalFilter.isRecent(now,now-6001),"outside window");
        ensure(!ActiveSignalFilter.isRecent(now,now+1),"future timestamp");
        System.out.println("OK — only recent BLE rows; stopped scan; retained history");
    }
}
