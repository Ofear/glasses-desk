package org.smallview.ray;

public final class WindowCurveTest {
    private static void check(boolean pass) {
        if (!pass) throw new AssertionError();
    }

    public static void main(String[] args) {
        float innerLeft = WindowCurve.height(1, -1);
        float innerRight = WindowCurve.height(0, 1);
        check(innerLeft == innerRight && innerLeft >= .87f && innerLeft <= .91f);
        // Equal-height windows join without a corner where their inner edges meet.
        check(WindowCurve.height(.95f, -1) - innerLeft < .001f);
        check(WindowCurve.height(.05f, 1) - innerRight < .001f);
        for (int side : new int[]{-1, 1}) {
            float outer = side < 0 ? 0 : 1;
            check(WindowCurve.height(outer, side) == 1);
            check(WindowCurve.height(.5f, side) > innerLeft);
            check(WindowCurve.height(.5f, side) < .94f);
            check(WindowCurve.sourceX(0, side) == 0 && WindowCurve.sourceX(1, side) == 1);
            check(WindowCurve.sourceY(.5f, .5f, side) == .5f);
            check(WindowCurve.sourceY(.5f, .02f, side) < 0);
            check(WindowCurve.sourceY(.5f, .06f, side) > 0);
            check(WindowCurve.sourceX(1.5f, side) == 1.5f && WindowCurve.sourceX(-.5f, side) == -.5f);
            check(WindowCurve.height(1.5f, side) == WindowCurve.height(1, side));
            for (int i = 1; i <= 100; i++) {
                float x = i / 100f;
                float previous = (i - 1) / 100f;
                float mappedStep = WindowCurve.sourceX(x, side) - WindowCurve.sourceX(previous, side);
                check(mappedStep > .009f && mappedStep < .011f);
                check(side < 0 ? WindowCurve.height(x, side) < WindowCurve.height(previous, side)
                        : WindowCurve.height(x, side) > WindowCurve.height(previous, side));
                check(Math.abs(WindowCurve.height(x, side) - WindowCurve.height(1 - x, -side)) < .001f);
                check(Math.abs(WindowCurve.sourceX(x, side) + WindowCurve.sourceX(1 - x, -side) - 1) < .001f);
            }
        }
        check(WindowCurve.height(.5f, 0) == 1 && WindowCurve.sourceX(.2f, 0) == .2f);
        check(Math.abs(WindowCurve.sourceY(.2f, .3f, 0) - .3f) < .001f);
        check(WindowCurve.height(0, -1) > WindowCurve.height(1, -1));
        check(WindowCurve.height(1, 1) > WindowCurve.height(0, 1));
        System.out.println("The soft arc, matched inner edges, mirrored touch mapping and Flat passed.");
    }
}
