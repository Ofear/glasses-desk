package org.smallview.ray;

public final class WindowTextTest {
    public static void main(String[] args) {
        int full = WindowText.density(420, 65, 1286, 724, 2340, 1080);
        int half = WindowText.density(420, 65, 643, 362, 2340, 1080);
        if (full != 273 || Math.abs(full - half*2) > 1) throw new AssertionError(full + " " + half);
        if (WindowText.density(420, 100, 643, 362, 2340, 1080) <= half) throw new AssertionError("app override");
        if (WindowText.density(420, 40, 1, 1, 2340, 1080) != 72) throw new AssertionError("floor");
        int square = WindowText.density(420,65,800,800,2340,1080);
        if (Math.abs(square - WindowText.density(420,65,800,801,2340,1080)) > 1)
            throw new AssertionError("a one-pixel resize changed the scale");
        for (int width : new int[]{340, 440, 620}) {
            int dpi = WindowText.density(420, 65, width, 980, 2340, 1080);
            int logicalWidth = Math.round(width * 160f / dpi);
            if (Math.abs(logicalWidth - 390) > 2) throw new AssertionError("portrait viewport " + logicalWidth);
        }
        for (int[] box : new int[][]{{1500,844}, {900,506}, {500,900}}) {
            int normal = WindowText.density(420,100,box[0],box[1],2340,1080);
            int smallerMenu = WindowText.density(420,50,box[0],box[1],2340,1080);
            int smallerWindow = WindowText.density(420,100,box[0]/2,box[1]/2,2340,1080);
            if (Math.abs(normal - smallerMenu*2) > 2 || Math.abs(normal - smallerWindow*2) > 2)
                throw new AssertionError("Menu scale must follow both the slider and the window");
        }
        System.out.println("Text scales with the smaller window axis and the app setting.");
    }
}
