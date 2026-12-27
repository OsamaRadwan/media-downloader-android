package com.codex.mediadownloader;

import java.util.Locale;
import static com.codex.mediadownloader.ControlRequest.Step;

/** Semantic operations. A changed label takes precedence over a recycled ID. */
final class ControlNames {
    private ControlNames() { }

    private static volatile String systemLink = "", systemUrl = "", systemCopy = "";

    static void localizedCopy(String link, String url, String copy) {
        systemLink = GenericSharePolicy.normalize(link);
        systemUrl = GenericSharePolicy.normalize(url);
        systemCopy = GenericSharePolicy.normalize(copy);
    }

    /** Ephemeral identity for a lone Copy control without its own resource ID.
     * A position and an unscoped caption cannot identify a menu action. */
    static String copyInGroup(String group, String description, String text) {
        if (group.isEmpty() || !matches(Step.COPY, "", description, text, false)) return "";
        String label = description.trim().isEmpty() ? text : description;
        if (label.length() > 256 || (!text.trim().isEmpty() && !description.trim().isEmpty() &&
            !matches(Step.COPY, "", "", text, false))) return "";
        return "group:" + group + "|" + label.trim();
    }

    /** A second visible caption cannot silently disagree with the spoken
     * action. A share count is supporting text and never an action by itself. */
    static boolean consistent(Step role, String id, String description, String text, boolean chooser) {
        return matches(role, id, description, text, chooser) &&
            (description.trim().isEmpty() || text.trim().isEmpty() ||
            matches(role, "", "", text, chooser) ||
            role == Step.SHARE && GenericSharePolicy.count(text.trim()));
    }

    // Some sheets put the Copy operation on a clickable layout, with its
    // only caption on a separate non-clickable child. The caption alone is
    // ambiguous and must never identify an app destination or recipient.
    static boolean copyChannelId(String id) {
        return id != null && id.endsWith(":id/ll_channel_copy_link");
    }

    static boolean systemCopyId(String id) {
        return "android:id/chooser_copy_button".equals(id) ||
            "com.android.intentresolver:id/chooser_copy_button".equals(id) ||
            "com.google.android.intentresolver:id/chooser_copy_button".equals(id);
    }

    static boolean copyChannelCaption(String id, String label) {
        if (!copyChannelId(id) || label.trim().isEmpty()) return false;
        return "copylink and share".equalsIgnoreCase(label.trim()) ||
            matches(Step.COPY, "", "", label, false);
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
                return text.equalsIgnoreCase("Share") && GenericSharePolicy.decoratedAction(name) ||
                    GenericSharePolicy.buttonScore(description, text, id) > 0;
            case VIA:
                return name.equals("share via") || name.equals("share via…") ||
                    name.equals("share via...") || name.equals("share using") ||
                    name.equals("مشاركة عبر") || name.equals("通过其他应用分享");
            case COPY:
                if (name.isEmpty()) return chooser && systemCopyId(id) || GenericSharePolicy.isCopyLinkId(id);
                return name.equals("copy link") || name.startsWith("copy link,") ||
                    name.equals("copy url") || name.equals("نسخ الرابط") ||
                    name.equals("نسخ رابط") || name.equals("复制链接") ||
                    name.equals("copiar enlace") || name.equals("copier le lien") ||
                    name.equals("copiar link") || name.equals("link kopieren") ||
                    name.equals("bağlantıyı kopyala") || name.equals("copia link") ||
                    name.equals("копировать ссылку") || name.equals("リンクをコピー") ||
                    name.equals("링크 복사") || name.equals("salin tautan") ||
                    name.equals(systemLink) || name.equals(systemUrl) ||
                    chooser && (name.equals("copy") || name.equals("نسخ") || name.equals("复制") ||
                        name.equals(systemCopy));
            case RECEIVE:
                return chooser && (name.equals("media downloader") || name.equals("download with media downloader"));
            default: return false;
        }
    }
}
