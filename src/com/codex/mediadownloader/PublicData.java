package com.codex.mediadownloader;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Small data readers for public pages. No scripts are executed. */
final class PublicData {
    private static final Pattern ELEMENT = Pattern.compile("(?i)<(meta|link)\\b([^>]{1,15000})>");
    private static final Pattern ATTRIBUTE = Pattern.compile("(?i)\\b([a-z:-]+)\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)')");
    private static final Pattern ENTITY = Pattern.compile("&#(x?[a-fA-F0-9]{1,8});");

    private PublicData() { }

    static String entity(String text) {
        String s = text.replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ");
        Matcher match = ENTITY.matcher(s);
        StringBuffer out = new StringBuffer();
        while (match.find()) {
            try {
                String number = match.group(1);
                int cp = number.startsWith("x") ? Integer.parseInt(number.substring(1), 16) :
                    Integer.parseInt(number);
                match.appendReplacement(out, Matcher.quoteReplacement(new String(Character.toChars(cp))));
            } catch (IllegalArgumentException ignored) { }
        }
        match.appendTail(out);
        return out.toString();
    }

    static String attribute(String tag, String name) {
        Matcher attrs = ATTRIBUTE.matcher(tag);
        while (attrs.find()) {
            if (name.equalsIgnoreCase(attrs.group(1)))
                return entity(attrs.group(2) == null ? attrs.group(3) : attrs.group(2));
        }
        return "";
    }

    static Map<String, String> head(String page) {
        Map<String, String> result = new HashMap<>();
        Matcher elements = ELEMENT.matcher(page);
        elements.region(0, Math.min(page.length(), 160000));
        while (elements.find()) {
            Matcher attrs = ATTRIBUTE.matcher(elements.group(2));
            String key = "", val = "";
            while (attrs.find()) {
                String value = attrs.group(2) == null ? attrs.group(3) : attrs.group(2);
                if ("property".equalsIgnoreCase(attrs.group(1)) || "rel".equalsIgnoreCase(attrs.group(1))) key = value;
                if ("content".equalsIgnoreCase(attrs.group(1)) || "href".equalsIgnoreCase(attrs.group(1))) val = value;
            }
            if (key.equals("canonical") || key.startsWith("og:") || key.equals("article:published_time"))
                result.put(key, entity(val));
        }
        return result;
    }

    static String canonical(String html) {
        Map<String, String> info = head(html);
        return info.getOrDefault("canonical", info.getOrDefault("og:url", ""));
    }

    static String text(JSONObject object, String... fields) {
        if (object != null) for (String key : fields) {
            Object value = object.opt(key);
            if (!(value instanceof String || value instanceof Number)) continue;
            String text = String.valueOf(value).trim();
            if (!text.isEmpty() && !"null".equals(text)) return text;
        }
        return "";
    }

    static JSONObject child(JSONObject object, String... path) {
        for (String key : path) {
            if (object == null) return null;
            object = object.optJSONObject(key);
        }
        return object;
    }

    static JSONArray list(JSONObject object, String... keys) {
        if (object != null) for (String key : keys) {
            JSONArray values = object.optJSONArray(key);
            if (values != null && values.length() > 0) return values;
        }
        return null;
    }

    static long time(String value) {
        if (value == null || value.isEmpty()) return 0;
        try {
            if (value.matches("[0-9]{10,13}")) {
                long n = Long.parseLong(value);
                return n > 100000000000L ? n / 1000 : n;
            }
            if (value.matches("[A-Za-z]{3}, .*"))
                return Math.max(0, OffsetDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toEpochSecond());
            if (value.matches("[A-Za-z]{3} [A-Za-z]{3} .*"))
                return Math.max(0, OffsetDateTime.parse(value,
                    DateTimeFormatter.ofPattern("EEE MMM d HH:mm:ss Z yyyy", Locale.ENGLISH)).toEpochSecond());
            if (value.matches(".+[+-][0-9]{4}"))
                value = value.substring(0, value.length() - 2) + ":" + value.substring(value.length() - 2);
            return Math.max(0, OffsetDateTime.parse(value).toEpochSecond());
        } catch (Exception missing) { return 0; }
    }

    static JSONObject assignment(String html, Pattern start) {
        Matcher assignment = start.matcher(html);
        if (!assignment.find()) return null;
        int end = html.indexOf("</script", assignment.end());
        if (end < 0 || end - assignment.end() > 4 * 1024 * 1024) return null;
        return object(html.substring(assignment.end(), end));
    }

    static JSONObject object(String literal) {
        if (literal == null || literal.length() > 6 * 1024 * 1024) return null;
        try {
            Object value = new JSONTokener(literal).nextValue();
            if (value instanceof JSONObject) return (JSONObject) value;
        } catch (Exception bad) { /* Responses may contain private URL parameters. */ }
        return null;
    }
}
