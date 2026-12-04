package org.smallview.ray;

final class WindowText {
    private WindowText() {}

    static int density(int base, int percent, int width, int height, int screenWidth, int screenHeight) {
        int wide = Math.min(screenWidth, Math.round(screenHeight * 16f / 9));
        float relative = Math.min(width / (float)Math.max(1, wide), height / Math.max(1f, wide * 9f / 16));
        // At the usual two-thirds picture size, keep the user's previous text setting.
        float landscape = base * percent / 100f * relative / 0.67f;
        float phone = width * 160f / 390 * percent / 65f;
        float portrait = Math.max(0, Math.min(1, (height / (float)Math.max(1,width) - 1f) * 2f));
        return Math.max(72, Math.round(landscape + portrait * (phone - landscape)));
    }
}
