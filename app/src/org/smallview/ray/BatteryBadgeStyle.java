package org.smallview.ray;

final class BatteryBadgeStyle {
    static final int MIN_OPACITY = 35;
    static final int DEFAULT_OPACITY = 70;
    static final int DEFAULT_HORIZONTAL = 100;
    static final int DEFAULT_VERTICAL = 0;

    private BatteryBadgeStyle() {}

    static int color(int percent) {
        if (percent <= 15) return 0xffff796e;
        if (percent <= 30) return 0xffffad63;
        if (percent <= 50) return 0xffffde77;
        return 0xffa0ee99;
    }

    static int opacity(int percent) {
        return Math.max(MIN_OPACITY, Math.min(100, percent));
    }

    static int position(int percent) {
        return Math.max(0, Math.min(100, percent));
    }

    static int offset(int span, int badgeSize, int startInset, int endInset, int percent) {
        int available = Math.max(0, span - badgeSize);
        int start = Math.min(available, startInset);
        int end = Math.max(start, available - endInset);
        return start + Math.round((end - start) * (position(percent) / 100f));
    }

    static int positionAt(float pointer, int span, int badgeSize, int inset) {
        int start = offset(span, badgeSize, inset, inset, 0);
        int end = offset(span, badgeSize, inset, inset, 100);
        return position(Math.round((pointer - badgeSize / 2f - start) * 100 / Math.max(1, end - start)));
    }
}
