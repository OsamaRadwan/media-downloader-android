package com.codex.mediadownloader;

import android.content.res.Resources;
import android.view.accessibility.AccessibilityNodeInfo;

/** Read the live button's regular click action. Never inspect pixels or persist its wording. */
final class ShareButton {
    private ShareButton() { }

    static void configure(Resources resources) {
        // Framework and OEM translations vary. These optional hints are resolved
        // only on service connection or language change, never during a lookup.
        GenericSharePolicy.localizedShare(systemWord(resources, "share"));
        ControlNames.localizedCopy(systemWord(resources, "copy_link"),
            resources.getString(android.R.string.copyUrl), resources.getString(android.R.string.copy));
    }

    private static String systemWord(Resources resources, String name) {
        try {
            int id = resources.getIdentifier(name, "string", "android");
            return id == 0 ? "" : resources.getString(id);
        } catch (Resources.NotFoundException unavailable) {
            return "";
        }
    }

    static String description(AccessibilityNodeInfo node) {
        String description = ControlWindow.string(node.getContentDescription());
        // Preserve a conflicting visible role on a reused ID. For an icon or a
        // counter, Android can expose the role on the click itself or a tooltip.
        if (!node.isClickable() || !neutral(description) || !neutral(ControlWindow.string(node.getText())))
            return description;
        for (AccessibilityNodeInfo.AccessibilityAction action : node.getActionList()) {
            if (action.getId() != AccessibilityNodeInfo.ACTION_CLICK) continue;
            String command = ControlWindow.string(action.getLabel());
            if (!command.isEmpty()) return command;
        }
        String tip = ControlWindow.string(node.getTooltipText());
        return tip.isEmpty() ? description : tip;
    }

    private static boolean neutral(String value) {
        return value.isEmpty() || GenericSharePolicy.count(value.trim());
    }
}
