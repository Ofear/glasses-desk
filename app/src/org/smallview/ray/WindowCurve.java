package org.smallview.ray;

final class WindowCurve {
    private static final float INNER_INSET = .12f;
    private static final float WIDTH_SHIFT = INNER_INSET / (2 - INNER_INSET);

    static final String PICTURE_COORDINATES =
            "float2 bend(float2 p, float side) {"
            + "  float distance = side < 0. ? 1.-p.x : p.x;"
            + "  float scale = 1.-" + INNER_INSET + "*(1.-distance*distance);"
            + "  float u = distance+" + WIDTH_SHIFT + "*distance*(1.-distance);"
            + "  return float2(side < 0. ? 1.-u : u,(p.y-.5)/scale+.5); }";

    private WindowCurve() {}

    static float height(float x, int side) {
        if (side == 0) return 1;
        float inside = Math.max(0, Math.min(1, x));
        float distance = outsideDistance(inside, side);
        return 1 - INNER_INSET * (1 - distance * distance);
    }

    static float sourceX(float x, int side) {
        if (side == 0 || x <= 0 || x >= 1) return x;
        float distance = outsideDistance(x, side);
        float sample = distance + WIDTH_SHIFT * distance * (1 - distance);
        return side < 0 ? 1 - sample : sample;
    }

    private static float outsideDistance(float x, int side) {
        return side < 0 ? 1 - x : x;
    }

    static float sourceY(float x, float y, int side) {
        return (y - .5f) / height(x, side) + .5f;
    }
}
