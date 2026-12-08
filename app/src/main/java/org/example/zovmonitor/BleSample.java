package org.example.zovmonitor;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** One structured BLE packet or an explicitly marked manual LCD observation. */
public final class BleSample {
    public final long epochMillis;
    public final String origin;
    public final int rssiDbm;
    public final String rawKind;
    public final String displayKind;
    public final int frequencyMhz;
    public final int level;
    public final String status;
    public final String extra;
    public final String rawText;
    public final String rawHex;
    public final String notes;

    public BleSample(long epochMillis, String origin, int rssiDbm,
            String rawKind, String displayKind, int frequencyMhz, int level,
            String status, String extra, String rawText, String rawHex, String notes) {
        this.epochMillis = epochMillis;
        this.origin = safe(origin);
        this.rssiDbm = rssiDbm;
        this.rawKind = safe(rawKind);
        this.displayKind = safe(displayKind);
        this.frequencyMhz = frequencyMhz;
        this.level = level;
        this.status = safe(status);
        this.extra = safe(extra);
        this.rawText = safe(rawText);
        this.rawHex = safe(rawHex);
        this.notes = safe(notes);
    }

    private static String safe(String value) { return value == null ? "" : value; }

    public String utcTime() {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format.format(new Date(epochMillis));
    }

    public static String csvHeader() {
        return "time_utc,origin,rssi_dbm,raw_kind,ui_kind,frequency_mhz,"
              + "tentative_level,level_evidence,ble_status,extra,ble_text,ble_hex,notes";
    }

    private static String csv(String data) {
        // Protect against spreadsheet formula injection from arbitrary BLE bytes.
        if (!data.isEmpty() && "=+-@\t\r".indexOf(data.charAt(0)) >= 0)
            data = "'" + data;
        return "\"" + data.replace("\"", "\"\"") + "\"";
    }

    private String number(int value, boolean known) {
        return known ? Integer.toString(value) : "";
    }

    public String csvRow() {
        return csv(utcTime()) + "," + csv(origin) + "," +
                number(rssiDbm, rssiDbm != Integer.MIN_VALUE) + "," +
                csv(rawKind) + "," + csv(displayKind) + "," +
                number(frequencyMhz, frequencyMhz > 0) + "," +
                number(level, level >= 0 && level <= 31) + "," +
                csv(ProtocolInterpretation.levelEvidence(level)) + "," +
                csv(status) + "," + csv(extra) + "," + csv(rawText) + "," +
                csv(rawHex) + "," + csv(notes);
    }

    private static String escapeJson(String value) {
        StringBuilder out = new StringBuilder();
        for (int i=0; i<value.length(); i++) {
            char c=value.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 32) out.append(String.format(Locale.ROOT, "\\u%04x", (int)c));
                    else out.append(c);
            }
        }
        return out.toString();
    }

    private static String jq(String value) { return "\"" + escapeJson(value) + "\""; }

    public String jsonObject() {
        return "{\"time_utc\":" + jq(utcTime()) + ",\"origin\":" + jq(origin) +
          ",\"rssi_dbm\":" + (rssiDbm == Integer.MIN_VALUE ? "null" : rssiDbm) +
          ",\"raw_kind\":" + jq(rawKind) + ",\"ui_kind\":" + jq(displayKind) +
          ",\"frequency_mhz\":" + (frequencyMhz > 0 ? frequencyMhz : "null") +
          ",\"tentative_level\":" + (level >= 0 && level <= 31 ? level : "null") +
          ",\"level_evidence\":" + jq(ProtocolInterpretation.levelEvidence(level)) +
          ",\"ble_status\":" + jq(status) + ",\"extra\":" + jq(extra) +
          ",\"ble_text\":" + jq(rawText) + ",\"ble_hex\":" + jq(rawHex) +
          ",\"notes\":" + jq(notes) + "}";
    }

    public String brief() {
        return utcTime() + "  " + origin + "  " + status +
                "  " + ProtocolInterpretation.kindLabel(rawKind) + "  " +
                (frequencyMhz > 0 ? frequencyMhz + " МГц" : "—") +
                (level >= 0 && level <= 31 ? "  ур. " + level : "  ур. ?") +
                (rssiDbm == Integer.MIN_VALUE ? "" : "  BLE " + rssiDbm + " dBm") +
                (extra.isEmpty() ? "" : "  доп. " + extra) +
                (notes.isEmpty() ? "" : "  " + notes);
    }
}
