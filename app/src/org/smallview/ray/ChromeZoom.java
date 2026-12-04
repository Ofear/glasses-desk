package org.smallview.ray;

final class ChromeZoom {
    private ChromeZoom() {}

    static boolean usesWindowSize(String pkg, int androidApi) {
        return androidApi >= 33 && ("com.android.chrome".equals(pkg) || "org.chromium.chrome".equals(pkg));
    }
}
