package com.codex.mediadownloader;

import android.view.accessibility.AccessibilityNodeInfo;

/** Visible RedNote detail clue used only during live Share checks. */
final class RedNotePostIdentity {
    private RedNotePostIdentity() { }

    static String visibleTitleAndAccount(AccessibilityNodeInfo root) {
        if (root == null) return "";
        final String[] parts = { "", "", "" };
        final boolean[] ambiguous = { false };
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            String id = node.getViewIdResourceName();
            int index = id == null ? -1 :
                id.endsWith(":id/nickNameTV") ? 0 :
                id.endsWith(":id/noteTitleTV") ? 1 :
                id.endsWith(":id/imageNoteTextView") ? 2 : -1;
            if (index < 0 || node.getText() == null) return;
            String value = node.getText().toString().trim();
            if (value.isEmpty()) return;
            if (!parts[index].isEmpty() && !parts[index].equals(value))
                ambiguous[0] = true;
            else parts[index] = value;
        });
        String content = parts[1].isEmpty() ? parts[2] : parts[1];
        return !complete || ambiguous[0] || parts[0].isEmpty() ||
            content.isEmpty() ? "" :
            parts[0] + "\u001f" + content;
    }

    static String visibleVideoCreatorCaption(AccessibilityNodeInfo root) {
        if (root == null) return "";
        final String[] parts = { "", "" };
        final boolean[] ambiguous = { false };
        boolean complete = VisibleNodeWalker.walk(root, node -> {
            if (!node.isVisibleToUser()) return;
            String id = node.getViewIdResourceName();
            int index = id == null ? -1 :
                id.endsWith(":id/matrixNickNameView") ? 0 :
                id.endsWith(":id/noteContentText") ? 1 : -1;
            if (index < 0 || node.getText() == null) return;
            String value = node.getText().toString().trim();
            if (value.isEmpty()) return;
            if (!parts[index].isEmpty() && !parts[index].equals(value))
                ambiguous[0] = true;
            else parts[index] = value;
        });
        return !complete || ambiguous[0] || parts[0].isEmpty() ||
            parts[1].isEmpty() ? "" : parts[0] + "\u001f" + parts[1];
    }
}
