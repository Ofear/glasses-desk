package org.smallview.ray;

public final class RoomLayoutTest {
    private static final int WIDTH = 2316;
    private static final int HEIGHT = 1080;

    private static void near(double actual, double expected, String name) {
        if (Math.abs(actual - expected) > .001) throw new AssertionError(name + ": " + actual);
    }

    public static void main(String[] args) {
        RoomLayout.Spot middle = new RoomLayout.Spot(0, 0);
        RoomLayout.Spot left = new RoomLayout.Spot(-34, 12);
        RoomLayout.Spot right = new RoomLayout.Spot(34, -15);
        for (RoomLayout.Spot spot : new RoomLayout.Spot[]{middle, left, right}) {
            RoomLayout.Point centered = RoomLayout.project(spot, spot.yaw, spot.pitch, WIDTH, HEIGHT);
            near(centered.x, WIDTH / 2d, "look left or right to the spot");
            near(centered.y, HEIGHT / 2d, "look up or down to the spot");
        }
        for (double heading : new double[]{-178, -35, 0, 35, 178}) {
            for (double elevation : new double[]{-40, 0, 40}) {
                RoomLayout.Spot drop = RoomLayout.spotAt(770, 290, heading, elevation, WIDTH, HEIGHT);
                RoomLayout.Point held = RoomLayout.project(drop, heading, elevation, WIDTH, HEIGHT);
                near(held.x, 770, "drop stays under the same horizontal point");
                near(held.y, 290, "drop stays under the same vertical point");
                RoomLayout.Point returnView = RoomLayout.project(drop, heading + 360, elevation, WIDTH, HEIGHT);
                near(returnView.x, held.x, "turn around and return to the same spot");
                near(returnView.y, held.y, "height stays fixed after a turn");
            }
        }
        RoomLayout.Spot drag = RoomLayout.spotAt(WIDTH / 2d, HEIGHT / 2d, 80, 25, WIDTH, HEIGHT);
        near(drag.yaw, 80, "follow the head while holding the window");
        near(drag.pitch, 25, "save the new height");
        near(middle.yaw, 0, "dragging one window leaves the other in place");
        if (RoomLayout.project(drag, -100, -25, WIDTH, HEIGHT) != null)
            throw new AssertionError("a window behind the head must stay hidden");
        System.out.println("Independent room spots, left/right/up/down and drag/drop projection passed.");
    }
}
