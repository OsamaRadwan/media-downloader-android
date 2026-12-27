package com.codex.mediadownloader;

import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.codex.mediadownloader.StreamResolver.*;

final class XResolver {
    private static final Pattern SIZE = Pattern.compile("/(\\d{2,5})x(\\d{2,5})/");
    private static final Pattern IMAGE = Pattern.compile("/media/([A-Za-z0-9_-]{4,100})(?:\\.(jpe?g|png|webp))?");
    private static final Pattern FORMAT = Pattern.compile("(?:^|&)format=(jpe?g|png|webp)(?:&|$)");

    static final String ANIMATION = "x-animation";

    private XResolver() { }

    static Result resolve(PublicLink item, PublicRequest client) throws Exception {
        String query = "https://cdn.syndication.twimg.com/tweet-result?id=" + item.id +
            "&lang=en&token=" + widgetParameter(item.id);
        return parse(item, client.json(query));
    }

    /** Public embed parameter derived solely from the status ID. See Vercel react-tweet's
     * fetch-tweet.ts. Reproduce the browser's base-36 rounding without loading a JS runtime. */
    static String widgetParameter(String id) {
        double value = Double.parseDouble(id) / 1e15 * Math.PI;
        long whole = (long) value;
        double remaining = value - whole;
        double tolerance = Math.ulp(value) / 2;
        StringBuilder digits = new StringBuilder(Long.toString(whole, 36));
        for (int i = 0; i < 30 && remaining >= tolerance; i++) {
            remaining *= 36;
            tolerance *= 36;
            int digit = (int) remaining;
            remaining -= digit;
            digits.append(Character.forDigit(digit, 36));
            if ((remaining > 0.5 || remaining == 0.5 && digit % 2 == 1) && 1 - remaining < tolerance) {
                int at = digits.length() - 1;
                while (at >= 0 && digits.charAt(at) == 'z') at--;
                if (at < 0) return "1";
                digits.setLength(at + 1);
                digits.setCharAt(at, Character.forDigit(Character.digit(digits.charAt(at), 36) + 1, 36));
                break;
            }
        }
        return digits.toString().replace("0", "");
    }

    static Result parse(PublicLink item, JSONObject status) throws IOException {
        if (status == null || !item.id.equals(PublicData.text(status, "id_str", "id")))
            throw new IOException("X did not return the selected public post");
        JSONObject user = status.optJSONObject("user");
        if (user != null && user.optBoolean("protected") || status.optBoolean("isStaleEdit"))
            throw new IOException("This X post is not available in the selected version");
        JSONArray media = PublicData.list(status, "mediaDetails");
        if (media == null) media = PublicData.list(status.optJSONObject("extended_entities"), "media");
        if (media == null || media.length() > 100)
            throw new IOException("This X post has no public attachments");
        String name = PublicData.text(user, "screen_name");
        PublicLink full = PublicLink.parse("https://x.com/" + name + "/status/" + item.id);
        PublicPost post = new PublicPost(full == null ? item : full);
        post.account = PublicData.text(user, "id_str", "id");
        post.caption = PublicData.text(status, "full_text", "text");
        post.published = PublicData.time(PublicData.text(status, "created_at"));
        for (int i = 0; i < media.length(); i++) {
            JSONObject row = media.optJSONObject(i);
            if (row == null) throw new IOException("Missing X attachment");
            String available = PublicData.text(row.optJSONObject("ext_media_availability"), "status");
            if (!available.isEmpty() && !"Available".equalsIgnoreCase(available))
                throw new IOException("An X attachment is not publicly available");
            PublicLink parent = PublicLink.parse(PublicData.text(row, "expanded_url"));
            if (parent != null && !item.key().equals(parent.key())) throw new IOException("Unrelated X attachment");
            String cover = PublicData.text(row, "media_url_https", "media_url");
            if (i == 0) post.cover = cover;
            JSONObject size = row.optJSONObject("original_info");
            int w = size != null ? size.optInt("width") : 0;
            int h = size != null ? size.optInt("height") : 0;
            String key = PublicData.text(row, "media_key", "id_str");
            if (key.isEmpty()) key = item.id + "/" + i;
            String type = PublicData.text(row, "type");
            if ("photo".equals(type)) {
                post.photo(key, w, h, original(post.asset(cover)));
            } else if ("video".equals(type) || "animated_gif".equals(type)) {
                boolean gif = "animated_gif".equals(type);
                boolean silent = gif || Boolean.FALSE.equals(row.opt("has_audio"));
                JSONArray variants = PublicData.list(row.optJSONObject("video_info"), "variants");
                List<Candidate> clips = new ArrayList<>();
                for (int j = 0; variants != null && j < Math.min(48, variants.length()); j++) {
                    JSONObject option = variants.optJSONObject(j);
                    if (option == null || !"video/mp4".equalsIgnoreCase(option.optString("content_type"))) continue;
                    String url = post.asset(PublicData.text(option, "url"));
                    if (url.isEmpty() || !"video.twimg.com".equals(URI.create(url).getHost())) continue;
                    Matcher dimensions = SIZE.matcher(URI.create(url).getRawPath());
                    boolean known = dimensions.find();
                    int width = known ? Integer.parseInt(dimensions.group(1)) : option.optInt("width", gif ? w : 0);
                    int height = known ? Integer.parseInt(dimensions.group(2)) : option.optInt("height", gif ? h : 0);
                    post.addVideo(clips, url, width, height, option.optInt("bitrate"), silent,
                        gif ? ANIMATION : "public");
                }
                post.video(key, clips);
            } else throw new IOException("Unrecognized X attachment type");
        }
        return post.finish(media.length());
    }

    private static String original(String url) throws IOException {
        URI parsed = URI.create(url);
        Matcher path = IMAGE.matcher(parsed.getRawPath());
        if (!"pbs.twimg.com".equals(parsed.getHost()) || !path.matches())
            throw new IOException("Missing X image original");
        String extension = path.group(2);
        if (extension == null && parsed.getRawQuery() != null) {
            Matcher query = FORMAT.matcher(parsed.getRawQuery());
            if (query.find()) extension = query.group(1);
        }
        if (extension == null) throw new IOException("Unidentified X image type");
        return "https://pbs.twimg.com/media/" + path.group(1) + "?format=" + extension + "&name=orig";
    }
}
