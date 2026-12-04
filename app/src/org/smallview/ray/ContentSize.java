package org.smallview.ray;

final class ContentSize {
    private ContentSize() {}

    static int[] pixels(
            int width, int height, int percent, int referenceWidth, int referenceHeight) {
        double referenceArea = (double) Math.max(1, referenceWidth) * Math.max(1, referenceHeight);
        double area = (double) Math.max(1, width) * Math.max(1, height);
        double factor =
                Math.sqrt(referenceArea / area) * 100 / Math.max(40, Math.min(150, percent));
        // Bound the display buffer on large screens. Both axes must use the same scale.
        factor = Math.min(factor, 4096d / Math.max(1, Math.max(width, height)));
        return new int[] {
            Math.max(1, (int) Math.round(width * factor)),
            Math.max(1, (int) Math.round(height * factor))
        };
    }
}
