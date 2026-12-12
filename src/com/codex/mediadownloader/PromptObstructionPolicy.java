package com.codex.mediadownloader;

/** Geometry-only check for a centered action prompt with no accessible post behind it. */
final class PromptObstructionPolicy {
    private PromptObstructionPolicy() {}

    static boolean isPrompt(int windowLeft, int windowTop, int windowRight, int windowBottom,
                            int left, int top, int right, int bottom,
                            int actionsInside, int actionsOutside, int textInside,
                            int actionsNearBottom) {
        int width = windowRight - windowLeft;
        int height = windowBottom - windowTop;
        int panelWidth = right - left;
        int panelHeight = bottom - top;
        if (width <= 0 || height <= 0 || panelWidth <= 0 || panelHeight <= 0) return false;
        if (panelWidth * 100 < width * 35 || panelWidth * 100 > width * 90 ||
            panelHeight * 100 < height * 18 || panelHeight * 100 > height * 75) return false;
        if (left < windowLeft + width / 20 || right > windowRight - width / 20 ||
            top < windowTop + height / 10 || bottom > windowBottom - height / 10) return false;
        if (Math.abs(left + right - windowLeft - windowRight) > width / 3 ||
            Math.abs(top + bottom - windowTop - windowBottom) > height / 3) return false;
        return actionsInside >= 2 && actionsInside <= 4 && actionsOutside == 0 &&
            textInside >= 2 && actionsNearBottom >= 2;
    }
}
