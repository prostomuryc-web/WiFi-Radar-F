import org.example.zovmonitor.BlePacketParser;

public class BlePacketParserSelfTest {
    static byte[] hex(String src) {
        byte[] out = new byte[src.length()/2];
        for (int i=0;i<out.length;i++)
            out[i]=(byte)Integer.parseInt(src.substring(i*2,i*2+2),16);
        return out;
    }
    static void ensure(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }
    public static void main(String[] args) {
        BlePacketParser.Packet normal = BlePacketParser.parse(hex(
            "0201060CFFA23100003442423638303400000000"));
        ensure(normal!=null && normal.normal && !normal.candidate, "normal");
        BlePacketParser.Packet dig = BlePacketParser.parse(hex(
            "02010611FFA2310200444947203537343520383237000000000000"));
        ensure(dig!=null && dig.candidate && "DIG".equals(dig.rawKind)
            && "DJI".equals(dig.displayKind) && dig.frequencyMhz==5745
            && dig.tentativeLevel==8 && "827".equals(dig.extra), "DJI UI map and level 8");
        BlePacketParser.Packet fpv = BlePacketParser.parse(hex(
            "02010611FFA2310100465056203831363020373233000000000000"));
        ensure(fpv!=null && fpv.candidate && "FPV".equals(fpv.displayKind)
            && fpv.frequencyMhz==8160 && fpv.tentativeLevel==7, "FPV level 7");
        BlePacketParser.Packet dig2=BlePacketParser.parse(hex(
            "02010611FFA23102004449472035383030203833310000000000"));
        ensure(dig2!=null && dig2.frequencyMhz==5800, "multiple DJI freq");
        // Previously observed level 5 pattern: FPV 3240 527.
        BlePacketParser.Packet level5=BlePacketParser.parse(hex(
            "02010611FFA2310100465056203332343020353237000000000000"));
        ensure(level5!=null && level5.candidate
            && level5.tentativeLevel==5, "tentative level 5");
        // Unknown encoding of future multi-digit (10–31) levels stays UNKNOWN.
        BlePacketParser.Packet unknown=BlePacketParser.parse(hex(
            "02010612FFA2310100465056203332343020313233340000000000"));
        ensure(unknown!=null && unknown.candidate
            && unknown.tentativeLevel==-1, "do not invent levels above 9");
        ensure(BlePacketParser.parse(hex("020106"))==null,"no vendor");
        ensure(BlePacketParser.parse(hex("02010611FFA2310200444947"))==null,
            "truncated");
        System.out.println("OK — BLE packets, DJI name, likely level, FPV, malformed frames");
    }
}
