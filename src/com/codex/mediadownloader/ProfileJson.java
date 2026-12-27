package com.codex.mediadownloader;

import java.util.HashSet;
import org.json.JSONException;
import org.json.JSONObject;

/** Android's JSON reader also accepts comments, unquoted values and duplicate
 * keys. Check the smaller portable grammar before constructing any definitions. */
final class ProfileJson {
    static final int MAX_BYTES = 65536;
    private final String text;
    private int at;
    private ProfileJson(String value) { text = value; }

    static JSONObject read(String text) throws JSONException {
        if (text == null || text.length() > MAX_BYTES ||
            text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new JSONException("Profile is too large");
        ProfileJson parser = new ProfileJson(text);
        parser.value(0);
        parser.space();
        if (parser.at != text.length()) throw new JSONException("Extra data in profile");
        return new JSONObject(text);
    }

    private void space() {
        while (at < text.length() && " \n\r\t".indexOf(text.charAt(at)) >= 0) at++;
    }
    private boolean take(char expected) {
        space();
        if (at == text.length() || text.charAt(at) != expected) return false;
        at++;
        return true;
    }
    private void require(boolean valid) throws JSONException {
        if (!valid) throw new JSONException("Invalid profile syntax");
    }
    private void value(int depth) throws JSONException {
        require(depth < 10);
        if (take('{')) {
            if (take('}')) return;
            HashSet<String> keys = new HashSet<>();
            do {
                int start = at;
                string();
                String key = text.substring(start, at).trim();
                require(key.indexOf('\\') < 0 && keys.add(key) && take(':'));
                value(depth + 1);
            } while (take(','));
            require(take('}'));
        } else if (take('[')) {
            if (take(']')) return;
            do { value(depth + 1); } while (take(','));
            require(take(']'));
        } else if (at < text.length() && text.charAt(at) == '"') string();
        else {
            if (text.startsWith("true", at)) { at += 4; return; }
            if (text.startsWith("false", at)) { at += 5; return; }
            int start = at;
            while (at < text.length() && text.charAt(at) >= '0' && text.charAt(at) <= '9') at++;
            require(at > start && at - start <= 19 && (at == start + 1 || text.charAt(start) != '0'));
        }
    }
    private void string() throws JSONException {
        require(take('"'));
        while (at < text.length()) {
            char ch = text.charAt(at++);
            if (ch == '"') return;
            require(ch >= 32);
            if (ch == '\\') {
                require(at < text.length());
                char escape = text.charAt(at++);
                if (escape == 'u') {
                    for (int i = 0; i < 4; i++)
                        require(at < text.length() && Character.digit(text.charAt(at++), 16) >= 0);
                } else require("\"\\/bfnrt".indexOf(escape) >= 0);
            }
        }
        throw new JSONException("Incomplete profile string");
    }
}
