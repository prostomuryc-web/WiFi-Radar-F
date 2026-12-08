package org.example.zovmonitor;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Experimental decoder for observed ZOV H231 BLE advertising frames only. */
public final class BlePacketParser {
    private BlePacketParser() {}

    public static final class Packet {
        public final String status;
        public final String text;
        public final String kind;
        public final int frequencyMhz;
        public final String unknownValue;
        public final boolean normal;
        public final boolean candidate;

        Packet(String status, String text, String kind, int frequencyMhz,
               String unknownValue, boolean normal, boolean candidate) {
            this.status = status;
            this.text = text;
            this.kind = kind;
            this.frequencyMhz = frequencyMhz;
            this.unknownValue = unknownValue;
            this.normal = normal;
            this.candidate = candidate;
        }
    }

    /** Parse AD structures until zero-length padding. Never interpret RSSI as a drone measurement. */
    public static Packet parse(byte[] raw) {
        if (raw == null) return null;
        int offset = 0;
        while (offset < raw.length) {
            int length = raw[offset] & 0xFF;
            if (length == 0 || offset + 1 + length > raw.length) break;
            int type = raw[offset + 1] & 0xFF;
            if (type == 0xFF && length >= 5
                && (raw[offset + 2] & 0xFF) == 0xA2
                && (raw[offset + 3] & 0xFF) == 0x31) {
                int a = raw[offset + 4] & 0xFF;
                int b = raw[offset + 5] & 0xFF;
                int start = offset + 6;
                int end = offset + 1 + length;
                while (end > start && raw[end - 1] == 0) end--;
                String message = new String(raw, start, end - start,
                        StandardCharsets.US_ASCII).trim();
                String status = String.format(Locale.ROOT, "%02X%02X", a, b);
                boolean normal = a == 0 && b == 0;
                String[] parts = message.split("\\s+");
                if (parts.length == 3 && b == 0) {
                    boolean dig = a == 2 && "DIG".equals(parts[0]);
                    boolean fpv = a == 1 && "FPV".equals(parts[0]);
                    if ((dig || fpv) && parts[1].matches("\\d{3,5}")
                            && parts[2].matches("\\d{1,5}")) {
                        try {
                            int freq = Integer.parseInt(parts[1]);
                            if (freq > 0 && freq <= 20000) {
                                return new Packet(status, message,
                                    dig ? "DIG" : "FPV", freq, parts[2], false, true);
                            }
                        } catch (NumberFormatException ignored) {
                            // Not a supported candidate packet.
                        }
                    }
                }
                return new Packet(status, message, "", -1, "", normal, false);
            }
            offset += 1 + length;
        }
        return null;
    }
}
