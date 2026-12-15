package org.smallview.ray;

import java.util.List;

final class CarouselLayout {
    static final int LEFT = -1;
    static final int CENTER = 0;
    static final int RIGHT = 1;
    static final int OFFSCREEN = 2;

    static int step(List<Integer> open, int center, int direction) {
        if (open.isEmpty()) return -1;
        int current = open.indexOf(center);
        return current < 0 ? open.get(0) : open.get(Math.floorMod(current + direction, open.size()));
    }

    static int slot(List<Integer> open, int center, int id) {
        if (!open.contains(id)) return OFFSCREEN;
        if (id == center) return CENTER;
        if (id == step(open, center, 1)) return RIGHT;
        return id == step(open, center, -1) ? LEFT : OFFSCREEN;
    }

    static boolean canPin(List<Integer> open, int center) {
        return open.size() <= RIGHT - LEFT + 1 && open.contains(center);
    }

    static int turn(int slot) {
        return -slot * 44;
    }

    static int sideCenter(int slot, int stageWidth, int middleLeft, int middleRight, int sideWidth) {
        int outerMargin = Math.round(sideWidth * .48f);
        int behindEdge = Math.round(sideWidth * .21f);
        return slot == LEFT ? Math.max(outerMargin, middleLeft - behindEdge)
                : Math.min(stageWidth - outerMargin, middleRight + behindEdge);
    }

    static int swipe(float x, float y, float threshold) {
        if (Math.abs(x) < threshold || Math.abs(x) <= Math.abs(y)) return 0;
        return x < 0 ? 1 : -1;
    }
}
