package com.codex.mediadownloader;

import java.util.Locale;
import static com.codex.mediadownloader.ControlRequest.Step;

/** Semantic operations. A changed label takes precedence over a recycled ID. */
final class ControlNames {
    private ControlNames() { }

    /** Ephemeral identity for a lone Copy control without its own resource ID.
     * A position and an unscoped caption cannot identify a menu action. */
    static String copyInGroup(String group, String description, String text) {
        if (group.isEmpty() || !matches(Step.COPY, "", description, text, false)) return "";
        String label = description.trim().isEmpty() ? text : description;
        if (label.length() > 256 || (!text.trim().isEmpty() && !description.trim().isEmpty() &&
            !matches(Step.COPY, "", "", text, false))) return "";
        return "group:" + group + "|" + label.trim();
    }

    static boolean matches(Step role, String id, String description, String text, boolean chooser) {
        String label = !description.trim().isEmpty() ? description : text;
        String name = label.trim().toLowerCase(Locale.ROOT);
        if (name.length() > 256) return false;
        switch (role) {
            case MORE:
                if (name.isEmpty()) return id.endsWith(":id/moreOperateIV") ||
                    id.endsWith(":id/more_options") || id.endsWith(":id/overflow");
                return name.equals("more") || name.equals("more options") ||
                    name.equals("options") || name.equals("المزيد") || name.equals("خيارات إضافية") ||
                    name.equals("更多") || name.equals("更多选项");
            case SHARE:
                if (name.isEmpty()) return GenericSharePolicy.idScore(id) > 0 ||
                    id.endsWith(":id/section_share");
                return (name.endsWith(" share") && text.equalsIgnoreCase("Share")) ||
                    (GenericSharePolicy.labelScore(name) > 0 &&
                    !name.startsWith("share via") && !name.startsWith("share using")) ||
                    name.equals("مشاركة المنشور") || name.equals("مشاركة الفيديو") ||
                    name.startsWith("إرسال المنشور") || name.startsWith("إرسال ريلز") ||
                    name.startsWith("分享视频");
            case VIA:
                return name.equals("share via") || name.equals("share via…") ||
                    name.equals("share via...") || name.equals("share using") ||
                    name.equals("مشاركة عبر") || name.equals("通过其他应用分享");
            case COPY:
                if (name.isEmpty()) return GenericSharePolicy.isCopyLinkId(id);
                return name.equals("copy link") || name.startsWith("copy link,") ||
                    name.equals("copy url") || name.equals("نسخ الرابط") ||
                    name.equals("نسخ رابط") || name.equals("复制链接") ||
                    chooser && (name.equals("copy") || name.equals("نسخ") || name.equals("复制"));
            case RECEIVE:
                return chooser && (name.equals("media downloader") || name.equals("download with media downloader"));
            default: return false;
        }
    }
}
