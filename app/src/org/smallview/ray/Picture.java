package org.smallview.ray;

final class Picture {
    static final int DEFAULT_DEPTH = 15; // Tenths of the starting distance.
    static final int DEFAULT_FOV = 36;

    static double scale(int depth, int fov) {
        double cameraRatio = Math.tan(Math.toRadians(DEFAULT_FOV / 2.0))
                / Math.tan(Math.toRadians(fov / 2.0));
        return Math.max(0.25, Math.min(0.96, cameraRatio * 10 / depth));
    }

    static int[] forPercent(int percent, int preferredFov) {
        double goal = Math.max(25, Math.min(96, percent)) / 100.0;
        double best = Double.MAX_VALUE;
        int bestDepth = DEFAULT_DEPTH;
        int bestFov = DEFAULT_FOV;
        for (int field = 12; field <= 50; field++) {
            for (int depth = 10; depth <= 40; depth++) {
                double error = Math.abs(scale(depth, field) - goal);
                if (error < best || (error == best && Math.abs(field-preferredFov) < Math.abs(bestFov-preferredFov))) {
                    best = error;
                    bestDepth = depth;
                    bestFov = field;
                }
            }
        }
        return new int[]{bestDepth, bestFov};
    }

    static int[] centered(int width, int height, double scale) {
        int w = (int) Math.round(width * scale);
        int h = (int) Math.round(height * scale);
        int x = (width - w) / 2;
        int y = (height - h) / 2;
        return new int[]{x, y, x + w, y + h};
    }
}
