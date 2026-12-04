package org.smallview.ray;

public final class ChromeZoomTest {
    private static void check(boolean pass) { if (!pass) throw new AssertionError(); }

    public static void main(String[] args) {
        check(!ChromeZoom.usesWindowSize("com.android.chrome",32));
        for (int androidApi : new int[]{33,34,35,36}) {
            check(ChromeZoom.usesWindowSize("com.android.chrome",androidApi));
            check(ChromeZoom.usesWindowSize("org.chromium.chrome",androidApi));
            check(!ChromeZoom.usesWindowSize("com.android.chrome.example",androidApi));
            check(!ChromeZoom.usesWindowSize("com.netflix.mediaclient",androidApi));
            check(!ChromeZoom.usesWindowSize(null,androidApi));
        }
        System.out.println("Chrome uses one window size on Android 13 and later, without a browser version check.");
    }
}
