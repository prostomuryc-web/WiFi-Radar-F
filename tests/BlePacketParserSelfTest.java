import org.example.zovmonitor.BlePacketParser;

public class BlePacketParserSelfTest {
    private static byte[] hex(String src) {
        byte[] out = new byte[src.length()/2];
        for (int i=0; i<out.length; i++) {
            out[i] = (byte)Integer.parseInt(src.substring(i*2, i*2+2),16);
        }
        return out;
    }
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        BlePacketParser.Packet normal = BlePacketParser.parse(hex(
            "0201060CFFA23100003442423638303400000000"));
        require(normal != null && normal.normal && !normal.candidate
            && "0000".equals(normal.status), "normal packet");
        BlePacketParser.Packet dig = BlePacketParser.parse(hex(
            "02010611FFA23102004449472035373435203833300000000000"));
        require(dig != null && dig.candidate && "DIG".equals(dig.kind)
            && dig.frequencyMhz == 5745 && "830".equals(dig.unknownValue),
            "DIG packet");
        BlePacketParser.Packet fpv = BlePacketParser.parse(hex(
            "02010611FFA23101004650562038313630203732330000000000"));
        require(fpv != null && fpv.candidate && "FPV".equals(fpv.kind)
            && fpv.frequencyMhz == 8160 && "723".equals(fpv.unknownValue),
            "FPV packet");
        require(BlePacketParser.parse(hex("020106")) == null, "empty payload");
        require(BlePacketParser.parse(hex("02010611FFA2310200444947")) == null,
            "truncated packet");
        System.out.println("OK — normal, DIG, FPV and malformed BLE frames");
    }
}
