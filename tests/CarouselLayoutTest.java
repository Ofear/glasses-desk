package org.smallview.ray;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class CarouselLayoutTest {
    private static void check(boolean yes, String name) {
        if (!yes) throw new AssertionError(name);
    }

    public static void main(String[] args) {
        List<Integer> apps = Arrays.asList(21, 42, 63, 84);
        check(CarouselLayout.slot(apps, 21, 21) == CarouselLayout.CENTER, "center stays active");
        check(CarouselLayout.slot(apps, 21, 42) == CarouselLayout.RIGHT, "next app is on the right");
        check(CarouselLayout.slot(apps, 21, 84) == CarouselLayout.LEFT, "previous app wraps around");
        check(CarouselLayout.slot(apps, 21, 63) == CarouselLayout.OFFSCREEN, "fourth app stays in the list");
        check(CarouselLayout.step(apps, 84, 1) == 21, "last wraps to first");
        check(CarouselLayout.step(apps, 42, -1) == 21, "previous returns to the original task");
        check(CarouselLayout.step(Arrays.asList(21, 63, 84), 42, 1) == 21, "closed center picks a remaining app");
        check(CarouselLayout.slot(Arrays.asList(21, 42), 42, 21) == CarouselLayout.RIGHT,
                "show one copy when two apps are open");
        check(!CarouselLayout.canPin(Collections.emptyList(), 21), "there is no app to pin");
        check(CarouselLayout.canPin(Collections.singletonList(21), 21), "one live app can be pinned");
        check(CarouselLayout.canPin(Arrays.asList(21, 42), 21), "both open apps can be pinned");
        check(CarouselLayout.canPin(Arrays.asList(21, 42, 63), 21), "all three open apps can be pinned");
        check(!CarouselLayout.canPin(apps, 21), "the fourth app has no visible slot");
        check(!CarouselLayout.canPin(Arrays.asList(42, 63), 21), "closing the center ends pin");
        check(CarouselLayout.step(Collections.emptyList(), 42, 1) < 0, "no open apps");
        check(CarouselLayout.swipe(-62, 15, 30) == 1, "left swipe advances");
        check(CarouselLayout.swipe(62, 15, 30) == -1, "right swipe goes back");
        check(CarouselLayout.swipe(40, 65, 30) == 0, "vertical motion does not switch");
        check(CarouselLayout.swipe(12, 2, 30) == 0, "a tap is not a swipe");
        int left = CarouselLayout.sideCenter(CarouselLayout.LEFT, 2400, 552, 1848, 960);
        int right = CarouselLayout.sideCenter(CarouselLayout.RIGHT, 2400, 552, 1848, 960);
        check(left + right == 2400, "side positions are mirrored");
        check(left + 960 / 4 > 552, "left screen extends under the middle");
        check(right - 960 / 4 < 1848, "right screen extends under the middle");
        check(CarouselLayout.turn(CarouselLayout.LEFT) >= 40, "left screen has a clear turn");
        check(CarouselLayout.turn(CarouselLayout.RIGHT) == -CarouselLayout.turn(CarouselLayout.LEFT),
                "side screens turn in opposite directions");
        check(CarouselLayout.turn(CarouselLayout.CENTER) == 0, "middle screen faces forward");
        System.out.println("Carousel order, wrap, side slots and swipe direction passed.");
    }
}
