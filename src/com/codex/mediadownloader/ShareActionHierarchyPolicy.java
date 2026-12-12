package com.codex.mediadownloader;

/** A nested Share label and its own semantic Share button represent one action. */
final class ShareActionHierarchyPolicy {
    private ShareActionHierarchyPolicy() { }

    static boolean useParent(int childLeft, int childTop, int childRight, int childBottom,
                             int parentLeft, int parentTop, int parentRight, int parentBottom,
                             int parentShareScore) {
        long childArea = (long) (childRight - childLeft) * (childBottom - childTop);
        long parentArea = (long) (parentRight - parentLeft) * (parentBottom - parentTop);
        return parentShareScore > 0 && childArea > 0 && parentArea >= childArea &&
            parentArea <= childArea * 4 && parentLeft <= childLeft &&
            parentTop <= childTop && parentRight >= childRight &&
            parentBottom >= childBottom;
    }
}
