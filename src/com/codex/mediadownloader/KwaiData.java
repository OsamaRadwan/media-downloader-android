package com.codex.mediadownloader;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** Decode only data literals and scalar aliases in a bounded Kwai Nuxt payload. */
final class KwaiData {
    private static final Pattern START = Pattern.compile(
        "window\\.__NUXT__\\s*=\\s*\\(function\\s*\\(([\\w,$\\s]{0,8192})\\)\\s*\\{");
    private static final Pattern SCALAR = Pattern.compile(
        "(?:-?(?:\\d+\\.?\\d*|\\.\\d+)(?:[eE][+-]?\\d+)?|true|false|null|void 0|undefined|Array\\(\\d+\\))");

    private KwaiData() { }

    static JSONObject selected(String page, String id) throws IOException {
        Matcher header = START.matcher(page);
        if (!header.find()) return null;
        int first = header.end(), limit = page.indexOf("</script", first);
        if (limit < first || limit - first > 2400000) throw invalid();
        String body = page.substring(first, limit);
        int end = closing(body);
        Map<String, String> values = arguments(header.group(1).split(","), body, end + 1);
        // Find the owning object, ignoring braces, names and links embedded in strings.
        int[] stack = new int[64];
        int depth = 0, marked = -1, count = 0;
        JSONObject selected = null;
        for (int i = 0; i < end; i++) {
            char c = body.charAt(i);
            if (c == '"') {
                i = quoted(body, i);
            } else if (c == '{') {
                if (depth >= stack.length) throw invalid();
                stack[depth++] = i;
            } else if (c == '}') {
                if (depth <= 0) throw invalid();
                if (marked == depth) {
                    if (++count > 100) throw invalid();
                    JSONObject row = literal(body, stack[depth - 1], i + 1, values);
                    if (row != null && id.equals(PublicData.text(row, "photo_id_str", "photoIdStr", "photo_id"))) {
                        if (selected != null) throw new IOException("Ambiguous Kwai item data");
                        selected = row;
                    }
                    marked = -1;
                }
                depth--;
            } else if (depth > 0 && (body.startsWith("photo_id_str:", i) || body.startsWith("photoIdStr:", i) ||
                body.startsWith("photo_id:", i))) {
                marked = depth;
            }
        }
        return selected;
    }

    private static int closing(String s) throws IOException {
        int depth = 1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') i = quoted(s, i);
            else if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return i;
        }
        throw invalid();
    }

    private static int quoted(String s, int start) throws IOException {
        for (int i = start + 1; i < s.length(); i++) {
            if (s.charAt(i) == '\\') i++;
            else if (s.charAt(i) == '"') return i;
        }
        throw invalid();
    }

    private static Map<String, String> arguments(String[] names, String body, int at) throws IOException {
        Map<String, String> values = new HashMap<>();
        if (names.length > 2048) throw invalid();
        if (at < body.length() && body.charAt(at) == ')') at++;
        for (int i = 0; i < names.length; i++) {
            at = spaces(body, at);
            if (at >= body.length() || body.charAt(at++) != (i == 0 ? '(' : ',')) throw invalid();
            at = spaces(body, at);
            if (at >= body.length()) throw invalid();
            int from = at;
            if (body.charAt(at) == '"') at = quoted(body, at) + 1;
            else {
                Matcher atom = SCALAR.matcher(body).region(at, body.length());
                if (!atom.lookingAt()) throw invalid();
                at = atom.end();
            }
            String arg = body.substring(from, at);
            if (arg.startsWith("Array(") || arg.equals("void 0") || arg.equals("undefined")) arg = "null";
            String name = names[i].trim();
            if (name.isEmpty() || values.put(name, number(arg)) != null) throw invalid();
        }
        at = spaces(body, at);
        if (at >= body.length() || body.charAt(at) != ')') throw invalid();
        return values;
    }

    private static int spaces(String body, int at) {
        while (at < body.length() && Character.isWhitespace(body.charAt(at))) at++;
        return at;
    }

    private static String number(String token) {
        if (token.startsWith("-.")) return "-0" + token.substring(1);
        return token.startsWith(".") ? "0" + token : token;
    }

    private static JSONObject literal(String s, int start, int end, Map<String, String> aliases) throws IOException {
        if (end - start > 500000) throw invalid();
        StringBuilder json = new StringBuilder();
        int depth = 0;
        for (int at = start; at < end;) {
            if (json.length() > 1000000) throw invalid();
            char c = s.charAt(at);
            if (c == '"') {
                int after = quoted(s, at) + 1;
                json.append(s, at, after);
                at = after;
            } else if (Character.isLetter(c) || c == '_' || c == '$') {
                int from = at++;
                while (at < end && Character.isJavaIdentifierPart(s.charAt(at))) at++;
                String word = s.substring(from, at);
                int next = spaces(s, at);
                if (next < end && s.charAt(next) == ':') json.append(JSONObject.quote(word));
                else if (aliases.containsKey(word)) json.append(aliases.get(word));
                else if ("true".equals(word) || "false".equals(word) || "null".equals(word)) json.append(word);
                else return null;
            } else if (c == '-' || c == '.' || Character.isDigit(c)) {
                Matcher literal = SCALAR.matcher(s).region(at, end);
                if (!literal.lookingAt()) return null;
                json.append(number(literal.group()));
                at = literal.end();
            } else {
                if ("[]{}:,".indexOf(c) < 0 && !Character.isWhitespace(c)) return null;
                if ((c == '[' || c == '{') && ++depth > 48) throw invalid();
                if (c == ']' || c == '}') depth--;
                json.append(c);
                at++;
            }
        }
        return PublicData.object(json.toString());
    }

    private static IOException invalid() { return new IOException("Unrecognized Kwai video listing"); }
}
