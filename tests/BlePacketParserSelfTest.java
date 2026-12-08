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
            && "DIG".equals(dig.displayKind) && dig.frequencyMhz==5745
            && dig.tentativeLevel==8 && "827".equals(dig.extra), "raw DIG retained and level 8");
        BlePacketParser.Packet fpv = BlePacketParser.parse(hex(
            "02010611FFA2310100465056203831363020373233000000000000"));
        ensure(fpv!=null && fpv.candidate && "FPV".equals(fpv.displayKind)
            && fpv.frequencyMhz==8160 && fpv.tentativeLevel==7, "FPV level 7");
        BlePacketParser.Packet dig2=BlePacketParser.parse(hex(
            "02010611FFA23102004449472035383030203833310000000000"));
        ensure(dig2!=null && dig2.frequencyMhz==5800, "multiple DIG freq");
        // Previously observed level 5 pattern: FPV 3240 527.
        BlePacketParser.Packet level5=BlePacketParser.parse(hex(
            "02010611FFA2310100465056203332343020353237000000000000"));
        ensure(level5!=null && level5.candidate
            && level5.tentativeLevel==5, "tentative level 5");
        // Actual ZOV v0.7 BLE captures corresponding to 10, 11 and 12.
        BlePacketParser.Packet level10=BlePacketParser.parse(hex(
            "02010612FFA2310200444947203537373020313034370000000000"));
        ensure(level10!=null && level10.candidate && level10.frequencyMhz==5770
            && level10.tentativeLevel==10, "DIG 5770 1047 -> 10");
        BlePacketParser.Packet level11=BlePacketParser.parse(hex(
            "02010612FFA2310200444947203537373020313136360000000000"));
        ensure(level11!=null && level11.tentativeLevel==11, "DIG 5770 1166 -> 11");
        BlePacketParser.Packet level12=BlePacketParser.parse(hex(
            "02010612FFA2310200444947203537373020313236370000000000"));
        ensure(level12!=null && level12.tentativeLevel==12, "DIG 5770 1267 -> 12");
        // This is a hypothetical future packet. Not yet verified against the device.
        BlePacketParser.Packet level15=BlePacketParser.parse(hex(
            "02010612FFA2310200444947203537373020313530300000000000"));
        ensure(level15!=null && level15.tentativeLevel==15, "future 15xx hypothesis");
        BlePacketParser.Packet invalidLevel=BlePacketParser.parse(hex(
            "02010612FFA2310200444947203537373020393939390000000000"));
        ensure(invalidLevel!=null && invalidLevel.tentativeLevel==-1,
            "out-of-range field must not be interpreted");
        ensure(BlePacketParser.parse(hex("020106"))==null,"no vendor");
        ensure(BlePacketParser.parse(hex("02010611FFA2310200444947"))==null,
            "truncated");
        System.out.println("OK — BLE packets, raw DIG retained, tentative levels, FPV, malformed frames");
    }
}
