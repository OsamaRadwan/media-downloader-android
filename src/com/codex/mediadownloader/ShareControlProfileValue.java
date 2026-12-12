package com.codex.mediadownloader;

/** Versioned, device-local value for a successful source-screen Share capture. */
final class ShareControlProfileValue {
    private static final String REVISION = "2";

    private ShareControlProfileValue() { }

    static String encode(long appVersion, String deviceId, String viewId) {
        if (appVersion < 0 || deviceId == null || deviceId.isEmpty() ||
            deviceId.contains("|") || viewId == null || viewId.isEmpty() ||
            viewId.length() > 180 || viewId.contains("|")) return "";
        return REVISION + "|" + appVersion + "|" + deviceId + "|" + viewId;
    }

    static String eligibleId(String value, long appVersion, String deviceId) {
        if (value == null || appVersion < 0 || deviceId == null ||
            deviceId.isEmpty()) return "";
        String[] fields = value.split("\\|", 4);
        if (fields.length != 4 || !REVISION.equals(fields[0]) ||
            !Long.toString(appVersion).equals(fields[1]) ||
            !deviceId.equals(fields[2])) return "";
        String id = fields[3];
        return id.isEmpty() || id.length() > 180 || id.contains("|") ? "" : id;
    }
}
