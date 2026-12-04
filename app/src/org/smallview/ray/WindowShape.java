package org.smallview.ray;

import android.graphics.Rect;

/** Screen coordinates. Edges resize on one axis; a pinch keeps the starting shape. */
final class WindowShape {
    static final int LEFT = 1, RIGHT = 2, TOP = 4, BOTTOM = 8;
    final int width, height, minWidth, minHeight;

    WindowShape(int width, int height, int minWidth, int minHeight) {
        this.width = width;
        this.height = height;
        this.minWidth = Math.min(minWidth, width);
        this.minHeight = Math.min(minHeight, height);
    }

    private static int clamp(int n, int min, int max) { return Math.max(min, Math.min(max, n)); }

    Rect drag(Rect start, int edges, float dx, float dy) {
        Rect box = new Rect(start);
        int x = Math.round(dx), y = Math.round(dy);
        if (edges == 0) {
            box.offsetTo(clamp(start.left+x, 0, width-start.width()), clamp(start.top+y, 0, height-start.height()));
            return box;
        }
        if ((edges & LEFT) != 0) box.left = clamp(start.left+x, 0, start.right-minWidth);
        if ((edges & RIGHT) != 0) box.right = clamp(start.right+x, start.left+minWidth, width);
        if ((edges & TOP) != 0) box.top = clamp(start.top+y, 0, start.bottom-minHeight);
        if ((edges & BOTTOM) != 0) box.bottom = clamp(start.bottom+y, start.top+minHeight, height);
        return box;
    }

    Rect pinch(Rect start, float x, float y, float baseX, float baseY, float scale) {
        float min = Math.max((float)minWidth/start.width(), (float)minHeight/start.height());
        float max = Math.min((float)width/start.width(), (float)height/start.height());
        scale = Math.min(max, Math.max(min, scale));
        int w = Math.round(start.width()*scale), h = Math.round(start.height()*scale);
        int left = clamp(Math.round(x-(baseX-start.left)*scale), 0, width-w);
        int top = clamp(Math.round(y-(baseY-start.top)*scale), 0, height-h);
        return new Rect(left, top, left+w, top+h);
    }

    int edgeAt(Rect box, float x, float y, int hit) {
        float xHit = Math.min(hit, box.width()/4f), yHit = Math.min(hit, box.height()/4f);
        int side = x <= box.left+xHit ? LEFT : x >= box.right-xHit ? RIGHT : 0;
        if (y <= box.top+yHit) side |= TOP;
        else if (y >= box.bottom-yHit) side |= BOTTOM;
        return side;
    }

    Rect half(boolean right, int gap) {
        return new Rect(right ? width/2+gap : gap, gap, right ? width-gap : width/2-gap, height-gap);
    }
}
