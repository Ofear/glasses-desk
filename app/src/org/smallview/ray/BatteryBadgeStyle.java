package org.smallview.ray;

final class BatteryBadgeStyle {
    static final int MIN_OPACITY = 35;
    static final int DEFAULT_OPACITY = 70;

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
}
