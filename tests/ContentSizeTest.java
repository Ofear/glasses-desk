package org.smallview.ray;

public final class ContentSizeTest {
    private static void check(int w, int h, int p, int x, int y) {
        int[] result = ContentSize.pixels(w, h, p, w, h);
        if (result[0] != x || result[1] != y) throw new AssertionError(x + " x " + y);
    }

    public static void main(String[] args) {
        check(800, 600, 100, 800, 600);
        check(800, 600, 50, 1600, 1200);
        check(320, 600, 40, 800, 1500);
        check(600, 900, 150, 400, 600);
        check(4096, 2048, 40, 4096, 2048);
        int[] small = ContentSize.pixels(400, 300, 50, 800, 600);
        if (small[0] != 1600 || small[1] != 1200)
            throw new AssertionError("Resize keeps the layout");
        int[] tall = ContentSize.pixels(300, 400, 50, 800, 600);
        if (tall[0] != 1200 || tall[1] != 1600) throw new AssertionError("Portrait shape");
        checkRelative(1380, 776, 100, 1380, 776);
        checkRelative(690, 388, 100, 1380, 776);
        checkRelative(690, 388, 150, 920, 517);
        checkRelative(388, 690, 100, 776, 1380);
        System.out.println("Whole content sizes, aspect ratio and buffer limit passed.");
    }

    private static void checkRelative(int w, int h, int percent, int expectedWidth, int expectedHeight) {
        int[] result = ContentSize.pixels(w, h, percent, 1380, 776);
        if (result[0] != expectedWidth || result[1] != expectedHeight)
            throw new AssertionError("Content must scale with the window and Text setting");
    }
}
