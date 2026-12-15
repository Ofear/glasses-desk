package org.smallview.ray;

final class RoomLayout {
    // GT Max horizontal field of view. Scale the vertical view from the actual canvas.
    private static final double HALF_VIEW = Math.toRadians(29.5);

    static final class Spot {
        final double yaw;
        final double pitch;

        Spot(double yaw, double pitch) {
            this.yaw = yaw;
            this.pitch = pitch;
        }
    }

    static final class Point {
        final double x;
        final double y;
        final double depth;

        Point(double x, double y, double depth) {
            this.x = x;
            this.y = y;
            this.depth = depth;
        }
    }

    static Point project(Spot spot, double yaw, double pitch, int width, int height) {
        double turn = Math.toRadians(spot.yaw - yaw);
        double aim = Math.toRadians(pitch);
        double elevation = Math.toRadians(spot.pitch);
        double right = Math.cos(elevation) * Math.sin(turn);
        double up = Math.sin(elevation);
        double ahead = Math.cos(elevation) * Math.cos(turn);
        double vertical = up * Math.cos(aim) - ahead * Math.sin(aim);
        double depth = ahead * Math.cos(aim) + up * Math.sin(aim);
        if (depth <= .15) return null;
        double focal = focalLength(width);
        return new Point(width / 2d + focal * right / depth, height / 2d - focal * vertical / depth, depth);
    }

    static Spot spotAt(double x, double y, double yaw, double pitch, int width, int height) {
        double focal = focalLength(width);
        double right = (x - width / 2d) / focal;
        double vertical = (height / 2d - y) / focal;
        double aim = Math.toRadians(pitch);
        double up = vertical * Math.cos(aim) + Math.sin(aim);
        double ahead = Math.cos(aim) - vertical * Math.sin(aim);
        return new Spot(yaw + Math.toDegrees(Math.atan2(right, ahead)),
                Math.toDegrees(Math.atan2(up, Math.hypot(right, ahead))));
    }

    private static double focalLength(int width) {
        return width / (2d * Math.tan(HALF_VIEW));
    }
}
