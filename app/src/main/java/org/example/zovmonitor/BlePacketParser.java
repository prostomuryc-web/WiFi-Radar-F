package org.example.zovmonitor;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Decoder of observed BLE advertising data. Not an authoritative device protocol. */
public final class BlePacketParser {
    private BlePacketParser() {}

    public static final class Packet {
        public final String status;
        public final String text;
        public final String rawKind;
        public final String displayKind;
        public final int frequencyMhz;
        public final String extra;
        public final int tentativeLevel;
        public final boolean normal;
        public final boolean candidate;

        Packet(String status, String text, String rawKind, String displayKind,
               int frequencyMhz, String extra, int tentativeLevel,
               boolean normal, boolean candidate) {
            this.status = status;
            this.text = text;
            this.rawKind = rawKind;
            this.displayKind = displayKind;
            this.frequencyMhz = frequencyMhz;
            this.extra = extra;
            this.tentativeLevel = tentativeLevel;
            this.normal = normal;
            this.candidate = candidate;
        }
    }

    /** Parse standard BLE AD structures; ignore zero padding and unrelated vendors. */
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
                int statusA = raw[offset + 4] & 0xFF;
                int statusB = raw[offset + 5] & 0xFF;
                int start = offset + 6;
                int end = offset + 1 + length;
                while (end > start && raw[end - 1] == 0) end--;
                String msg = new String(raw, start, end - start,
                        StandardCharsets.US_ASCII).trim();
                String status = String.format(Locale.ROOT, "%02X%02X",
                        statusA, statusB);
                String[] parts = msg.split("\\s+");
                if (parts.length == 3 && statusB == 0) {
                    boolean isDig = statusA == 2 && "DIG".equals(parts[0]);
                    boolean isFpv = statusA == 1 && "FPV".equals(parts[0]);
                    if ((isDig || isFpv) && parts[1].matches("\\d{3,5}")
                            && parts[2].matches("\\d{1,5}")) {
                        try {
                            int frequency = Integer.parseInt(parts[1]);
                            if (frequency > 0 && frequency <= 20000) {
                                String extra = parts[2];
                                // Observed: 827 -> 8, 1047 -> 10, 1166 -> 11,
                                // 1267 -> 12. Last two digits are not the level.
                                // Values 13..31 are not yet verified against the LCD; retain raw extra.
                                int level = -1;
                                if (extra.length() == 3 || extra.length() == 4) {
                                    int value = Integer.parseInt(extra) / 100;
                                    if (value >= 0 && value <= 31) level = value;
                                }
                                return new Packet(status, msg, parts[0],
                                    isDig ? "DIG" : "FPV", frequency, extra, level,
                                    false, true);
                            }
                        } catch (NumberFormatException ignored) {
                            // Not one of the tested formats.
                        }
                    }
                }
                boolean normal = statusA == 0 && statusB == 0;
                return new Packet(status, msg, "", "", -1, "", -1,
                    normal, false);
            }
            offset += 1 + length;
        }
        return null;
    }
}
