package com.codex.mediadownloader;

/** Status URLs encode each group of seven decimal digits as four base-62 characters.
 * Keep IDs as text so a large post number cannot be rounded by a JSON number conversion. */
final class WeiboIds {
    private static final String DIGITS = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";

    private WeiboIds() { }

    static String decimal(String value) {
        if (value == null) return "";
        if (value.matches("[1-9][0-9]{12,19}")) return value;
        if (!value.matches("[1-9a-zA-Z][0-9A-Za-z]{6,11}")) return "";
        StringBuilder result = new StringBuilder();
        for (int end = value.length(); end > 0; end -= 4) {
            int n = 0;
            for (int k = Math.max(0, end - 4); k < end; k++) n = 62 * n + DIGITS.indexOf(value.charAt(k));
            if (n >= 10000000) return "";
            String part = Integer.toString(n);
            result.insert(0, part);
            if (end > 4) for (int k = part.length(); k < 7; k++) result.insert(0, '0');
        }
        String mid = result.toString();
        return mid.matches("[1-9][0-9]{12,19}") && compact(mid).equals(value) ? mid : "";
    }

    static String compact(String mid) {
        if (mid == null || !mid.matches("[1-9][0-9]{12,19}")) return "";
        StringBuilder result = new StringBuilder();
        for (int end = mid.length(); end > 0; end -= 7) {
            int n = Integer.parseInt(mid.substring(Math.max(0, end - 7), end));
            for (int i = 0; i < 4 && (end > 7 || n != 0); i++) {
                result.insert(0, DIGITS.charAt(n % 62));
                n /= 62;
            }
        }
        return result.toString();
    }
}
