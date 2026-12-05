package com.codex.mediadownloader;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;

/** Bounded JSON roots from public HTML scripts, independent of script IDs and assignment names. */
final class PublicPageJson {
    private static final Pattern SCRIPT = Pattern.compile(
        "<script\\b[^>]*>(.*?)</script\\s*>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern JSON_PARSE = Pattern.compile(
        "\\bJSON\\s*\\.\\s*parse\\s*\\(\\s*(['\"])");

    private PublicPageJson() { }

    static List<JSONObject> objects(String html, int maxPageChars) {
        List<JSONObject> roots = new ArrayList<>();
        if (html == null || html.length() > maxPageChars) return roots;
        Matcher scripts = SCRIPT.matcher(html);
        int seen = 0;
        while (scripts.find() && seen++ < 80 && roots.size() < 80) {
            String body = scripts.group(1);
            if (body.length() > maxPageChars) continue;
            decodedJsonParse(body, maxPageChars, roots);
            int offset = 0;
            int attempts = 0;
            while (attempts++ < 8 && roots.size() < 80) {
                int open = body.indexOf('{', offset);
                if (open < 0) break;
                int end = objectEnd(body, open);
                if (end < 0 || end - open > maxPageChars) break;
                String candidate = body.substring(open, end);
                try {
                    roots.add(new JSONObject(candidate));
                    offset = end;
                } catch (Exception malformed) {
                    try {
                        roots.add(new JSONObject(candidate.replaceAll(":undefined(?=[,}])", ":null")));
                        offset = end;
                    } catch (Exception ignored) { offset = open + 1; }
                }
            }
        }
        return roots;
    }

    private static void decodedJsonParse(String body, int maxChars, List<JSONObject> roots) {
        Matcher calls = JSON_PARSE.matcher(body);
        int seen = 0;
        parseCall: while (calls.find() && seen++ < 8 && roots.size() < 80) {
            char quote = body.charAt(calls.end() - 1);
            StringBuilder decoded = new StringBuilder();
            int pos = calls.end();
            boolean closed = false;
            while (pos < body.length() && decoded.length() <= maxChars) {
                char c = body.charAt(pos++);
                if (c == quote) { closed = true; break; }
                if (c != '\\') { decoded.append(c); continue; }
                if (pos >= body.length()) break;
                char escaped = body.charAt(pos++);
                switch (escaped) {
                    case 'n': decoded.append('\n'); break;
                    case 'r': decoded.append('\r'); break;
                    case 't': decoded.append('\t'); break;
                    case 'b': decoded.append('\b'); break;
                    case 'f': decoded.append('\f'); break;
                    case '\n': break; // JavaScript line continuation.
                    case 'u':
                    case 'x': {
                        int digits = escaped == 'u' ? 4 : 2;
                        if (pos + digits > body.length()) continue parseCall;
                        try {
                            decoded.append((char) Integer.parseInt(body.substring(pos, pos + digits), 16));
                        } catch (NumberFormatException invalid) { continue parseCall; }
                        pos += digits;
                        break;
                    }
                    default: decoded.append(escaped);
                }
            }
            while (closed && pos < body.length() && Character.isWhitespace(body.charAt(pos))) pos++;
            if (!closed || pos >= body.length() || body.charAt(pos) != ')' ||
                decoded.length() > maxChars) continue;
            String value = decoded.toString().trim();
            try {
                if (value.startsWith("{")) roots.add(new JSONObject(value));
                else if (value.startsWith("[")) {
                    JSONArray array = new JSONArray(value);
                    for (int i = 0; i < array.length() && roots.size() < 80; i++) {
                        JSONObject object = array.optJSONObject(i);
                        if (object != null) roots.add(object);
                    }
                }
            } catch (Exception ignored) { /* A later public script may contain the exact post. */ }
        }
    }

    private static int objectEnd(String text, int open) {
        int depth = 0;
        boolean quoted = false;
        boolean escape = false;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (escape) escape = false;
                else if (c == '\\') escape = true;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return i + 1;
        }
        return -1;
    }
}
