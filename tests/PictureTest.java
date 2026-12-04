package org.smallview.ray;

import java.util.Arrays;

public final class PictureTest {
    public static void main(String[] args) {
        check(Picture.scale(15, 36) == 2.0 / 3, "default 67%");
        check(Picture.scale(20, 36) < Picture.scale(15, 36), "depth shrinks the picture");
        check(Picture.scale(15, 42) < Picture.scale(15, 36), "wider field shrinks the picture");
        check(Picture.scale(10, 12) == 0.96, "upper limit");
        check(Picture.scale(40, 50) == 0.25, "lower limit");
        for (int percent = 25; percent <= 96; percent++) {
            int[] pair = Picture.forPercent(percent, 36);
            check(Math.round(100 * Picture.scale(pair[0], pair[1])) == percent, "quick width " + percent);
        }
        int[] b = Picture.centered(1920, 1080, Picture.scale(15, 36));
        check(Arrays.equals(b, new int[]{320,180,1600,900}), "black around all four sides");
        for (int depth = 10; depth <= 40; depth++) {
            for (int fov = 12; fov <= 50; fov++) {
                int[] r = Picture.centered(1919, 1079, Picture.scale(depth, fov));
                check(r[0] > 0 && r[1] > 0 && r[2] < 1919 && r[3] < 1079, "edges inside");
                check(Math.abs(r[0] - (1919-r[2])) <= 1, "horizontal center");
                check(Math.abs(r[1] - (1079-r[3])) <= 1, "vertical center");
            }
        }
        System.out.println("PASS: both controls, default, limits and all 1209 settings on an odd-sized display.");
    }

    static void check(boolean value, String why) {
        if (!value) throw new AssertionError(why);
    }
}
