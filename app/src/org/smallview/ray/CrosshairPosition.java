package org.smallview.ray;

final class CrosshairPosition {
    private static final int END = 1000;
    static final int CENTER = END / 2;

    private CrosshairPosition() {}

    static int clamp(int position) {
        return Math.max(0, Math.min(END, position));
    }

    static int offset(int span, int mark, int position) {
        return Math.round(Math.max(0, span - mark) * (clamp(position) / (float) END));
    }

    static int at(float pointer, int span, int mark) {
        int travel = span - mark;
        if (travel <= 0) return CENTER;
        return clamp(Math.round((pointer - mark / 2f) / travel * END));
    }

    static float anchor(int span, int mark, int position) {
        int fitted = Math.min(span, mark);
        return offset(span, fitted, position) + fitted / 2f;
    }
}
