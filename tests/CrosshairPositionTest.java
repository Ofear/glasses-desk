package org.smallview.ray;

public final class CrosshairPositionTest {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }

    public static void main(String[] args) {
        int mark = 48;
        check(CrosshairPosition.anchor(300, mark, CrosshairPosition.CENTER) == 150);
        check(CrosshairPosition.anchor(300, mark, -1) == 24);
        check(CrosshairPosition.anchor(300, mark, 1001) == 276);
        check(CrosshairPosition.at(-20, 300, mark) == 0);
        check(CrosshairPosition.at(400, 300, mark) == 1000);
        check(CrosshairPosition.at(12, 20, mark) == CrosshairPosition.CENTER);
        check(CrosshairPosition.anchor(20, mark, 0) == 10);
        int at = CrosshairPosition.at(213, 300, mark);
        check(at == 750);
        check(CrosshairPosition.anchor(1080, mark, at) == 798);
        check(CrosshairPosition.anchor(1080, mark, at)
                == CrosshairPosition.offset(1080, mark, at) + mark / 2f);
        System.out.println("Crosshair center, safe edges, drag and screen position passed.");
    }
}
