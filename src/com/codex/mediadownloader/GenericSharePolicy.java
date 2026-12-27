package com.codex.mediadownloader;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Conservative, source-independent semantic rules for Share control discovery. */
final class GenericSharePolicy {
    private GenericSharePolicy() { }

    static final int EXACT = 50, DESCRIBED = 45, SEND = 42, RESOURCE = 35;

    // Match the role at a word boundary, not a list of media names or count formats.
    // Apps may use a different language from Android. These verbs cover common
    // app overrides. The service also supplies the phone's own Share action.
    private static final Pattern ACTION = Pattern.compile(
        "^(?:share|مشاركة|شارك|compartir|partager|compartilhar|teilen|paylaş|condividi|поделиться|bagikan)" +
        "(?![\\p{L}\\p{M}])|^(?:分享|共有|공유)");
    private static final Pattern CONFLICT = Pattern.compile(
        "(?<![\\p{L}\\p{M}])(?:with|to|via|using|as|on|your|now|immediately|publicly|privately|" +
        "and|send|post now|publish|repost|delete|archive|save|settings?|location|friends?|group|" +
        "messages?|contacts?|copy|likes?|comments?|bookmark|report|disabled|unavailable|" +
        "مع|عبر|إلى|الى|الآن|الان|نشر|إعجاب|حذف|إرسال|con|avec|mit|com|ahora|agora|maintenant|" +
        "jetzt|şimdi|ile|para|vers|en|sur|an|auf|in)(?![\\p{L}\\p{M}])|分享到|分享给|分享至|立即分享|发布|删除");
    private static final Pattern NUMBER = Pattern.compile(
        "\\p{Nd}++(?:[.,\\u066b\\u066c\\p{Zs}]\\p{Nd}++)*+[kKmMbB万亿]?");
    private static final Pattern CAMEL_CASE = Pattern.compile("([a-z])([A-Z])");
    private static volatile String localizedShare = "";

    static void localizedShare(String action) {
        localizedShare = normalize(action);
    }

    static String normalize(String value) {
        if (value == null || value.length() > 160) return "";
        return value.replace('\u00a0', ' ').replace('\u202f', ' ').replace('\u200e', ' ')
            .replace('\u200f', ' ').replace('\u061c', ' ').trim().toLowerCase(Locale.ROOT);
    }

    // A resource ID can stand on its own when a button exposes only a counter.
    // A different action on a recycled ID must win over both ID and caption.
    static int buttonScore(String description, String text, String id) {
        String primary = description == null ? "" : description.trim();
        String secondary = text == null ? "" : text.trim();
        if (primary.length() > 160 || secondary.length() > 160) return 0;
        int action = labelScore(primary);
        if (action == 0 && !primary.isEmpty() && !count(primary)) return 0;
        if (!secondary.isEmpty() && !secondary.equals(primary) && !count(secondary)) {
            int caption = labelScore(secondary);
            if (caption == 0) return 0;
            // A retained feed's Send command can still show "Share" as its text.
            if (action == 0) action = caption;
        }
        return action != 0 ? action : idScore(id);
    }

    static int score(String description, String text, String viewId,
                     int left, int top, int right, int bottom,
                     int windowLeft, int windowTop, int windowRight, int windowBottom) {
        if (!validBounds(left, top, right, bottom, windowLeft, windowTop, windowRight, windowBottom)) return 0;
        return buttonScore(description, text, viewId);
    }

    static boolean validBounds(int left, int top, int right, int bottom,
                               int windowLeft, int windowTop, int windowRight, int windowBottom) {
        return right > left && bottom > top && windowRight > windowLeft && windowBottom > windowTop &&
            left >= windowLeft && top >= windowTop && right <= windowRight && bottom <= windowBottom &&
            right - left <= (windowRight - windowLeft) * 3 / 4 &&
            bottom - top <= (windowBottom - windowTop) / 3;
    }

    /** A label is useful only when its own control or a nearby parent can be tapped. */
    static boolean actionContainsCandidate(int left, int top, int right, int bottom,
                                           int actionLeft, int actionTop,
                                           int actionRight, int actionBottom,
                                           int windowWidth, int windowHeight) {
        if (right <= left || bottom <= top || actionRight <= actionLeft ||
            actionBottom <= actionTop || windowWidth <= 0 || windowHeight <= 0)
            return false;
        if (actionLeft > left || actionTop > top || actionRight < right ||
            actionBottom < bottom) return false;
        int maxWidth = Math.max((right - left) * 4, windowWidth / 6);
        int maxHeight = Math.max((bottom - top) * 4, windowHeight / 12);
        return actionRight - actionLeft <= maxWidth &&
            actionBottom - actionTop <= maxHeight;
    }

    static boolean decoratedAction(String name) {
        return name.endsWith(" share") && !name.startsWith("share ") && !CONFLICT.matcher(name).find();
    }

    static int labelScore(String value) {
        String label = normalize(value);
        if (label.isEmpty()) return 0;
        if (label.equals("share") || label.equals("مشاركة") || label.equals("分享") ||
            label.equals(localizedShare)) return EXACT;
        // Some controls explicitly describe opening the menu. Accept the
        // complete command only. A destination, publish or send suffix is unsafe.
        if (label.equals("open share menu") || label.equals("فتح قائمة المشاركة") ||
            label.equals("开启分享菜单") || label.equals("打开分享菜单")) return DESCRIBED;
        String translated = localizedShare;
        if (!translated.isEmpty() && label.startsWith(translated) && label.length() > translated.length() &&
            count(label.substring(translated.length()).trim())) return DESCRIBED;
        if (label.startsWith("إرسال المنشور") || label.startsWith("إرسال ريلز") ||
            label.equals("send post") || label.equals("send reel") ||
            label.startsWith("send post.") || label.startsWith("send reel.")) return SEND;
        Matcher action = ACTION.matcher(label);
        if (!action.find()) return 0;
        String suffix = label.substring(action.end()).trim();
        if (suffix.isEmpty()) return EXACT;
        // Ignore accessibility instructions only after identifying the action.
        // Keep checking their remaining text for an explicit destination.
        if (CONFLICT.matcher(label.replace("double tap to share", "")).find() ||
            suffix.indexOf('@') >= 0 || suffix.contains("://") ||
            suffix.contains("..") && !suffix.endsWith("...")) return 0;
        // "Share, 17 friends" is not an accessible action count. A spoken
        // count after a comma needs evidence of what was counted.
        if ((suffix.startsWith(",") || suffix.startsWith("，")) &&
            !count(suffix.substring(1).trim()) && !suffix.contains("share") &&
            !suffix.contains("分享") && !suffix.contains("مشارك")) return 0;
        if (suffix.endsWith("shares") && !hasDigit(suffix)) return 0;
        return DESCRIBED;
    }

    private static boolean hasDigit(String text) {
        for (int i = 0; i < text.length(); i++)
            if (Character.isDigit(text.charAt(i))) return true;
        return false;
    }

    static boolean count(String s) {
        return !s.isEmpty() && s.length() <= 24 && Character.isDigit(s.charAt(0)) &&
            NUMBER.matcher(s).matches();
    }

    // The same exact names can be queried through Android's view ID index.
    static final List<String> SHARE_IDS = Collections.unmodifiableList(Arrays.asList(
        "share_button", "share", "action_share", "share_btn", "section_share",
        "share_video", "share_post", "share_photo", "share_action", "ll_share"));

    static int idScore(String value) {
        if (value == null || value.isEmpty() || value.length() > 256) return 0;
        String part = value.substring(value.lastIndexOf('/') + 1);
        String id = CAMEL_CASE.matcher(part).replaceAll("$1_$2").toLowerCase(Locale.ROOT);
        if (SHARE_IDS.contains(id) || id.endsWith("_button_share") || id.endsWith("_share_button") ||
            id.endsWith("_share_btn") || id.endsWith("_share_action")) return RESOURCE;
        return 0;
    }

    static boolean isCopyLinkId(String value) {
        if (value == null) return false;
        String part = value.substring(value.lastIndexOf('/') + 1);
        String id = CAMEL_CASE.matcher(part).replaceAll("$1_$2").toLowerCase(Locale.ROOT);
        return id.equals("copy_link") || id.equals("copy_link_button") ||
            id.equals("copy_link_action") || id.endsWith("_copy_link_button") ||
            id.endsWith("_copy_link_action");
    }
}
