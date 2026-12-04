package org.smallview.ray;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

public final class HomePreview extends View {
    private final Bitmap photo;
    private final Bitmap atmosphere;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF frame = new RectF();
    private final Path clip = new Path();
    private final float dp;
    private double scale;

    public HomePreview(Context context, AttributeSet attrs) {
        super(context, attrs);
        dp = getResources().getDisplayMetrics().density;
        photo = BitmapFactory.decodeResource(getResources(), R.drawable.home_alpine);
        atmosphere = BitmapFactory.decodeResource(getResources(), R.drawable.home_alpine_soft);
    }

    void setScale(double scale) {
        this.scale = scale;
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        int height = Math.round(width * 9f / 16);
        android.content.res.Configuration config = getResources().getConfiguration();
        if (config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
            height = Math.min(height, Math.round(config.screenHeightDp * .33f * dp));
        setMeasuredDimension(width, resolveSize(height, heightSpec));
    }

    @Override protected void onDraw(Canvas canvas) {
        int w = getWidth(), h = getHeight();
        frame.set(0, 0, w, h);
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(Color.WHITE);
        canvas.drawBitmap(atmosphere, null, frame, ink);
        canvas.drawColor(0x700e0b1b);

        int canvasWidth = Math.min(w, h * 16 / 9);
        int canvasHeight = Math.round(canvasWidth * 9f / 16);
        int[] b = Picture.centered(canvasWidth, canvasHeight, scale);
        int dx = (w - canvasWidth) / 2, dy = (h - canvasHeight) / 2;
        b[0] += dx; b[2] += dx; b[1] += dy; b[3] += dy;
        frame.set(b[0], b[1], b[2], b[3]);
        float radius = 4 * dp;
        clip.rewind();
        clip.addRoundRect(frame, radius, radius, Path.Direction.CW);
        canvas.save();
        canvas.clipPath(clip);
        canvas.drawBitmap(photo, null, frame, ink);
        canvas.restore();
        ink.setStyle(Paint.Style.STROKE);
        ink.setColor(0x70ffffff);
        ink.setStrokeWidth(dp);
        canvas.drawRoundRect(frame, radius, radius, ink);

        float gap = 3 * dp, arm = Math.min(11 * dp, frame.width() / 7);
        ink.setColor(0xfff8efff);
        ink.setStrokeWidth(1.6f * dp);
        ink.setStrokeCap(Paint.Cap.ROUND);
        for (int y : new int[]{1, -1}) {
            for (int x : new int[]{1, -1}) {
                float cx = x > 0 ? frame.left - gap : frame.right + gap;
                float cy = y > 0 ? frame.top - gap : frame.bottom + gap;
                canvas.drawLine(cx, cy, cx + x * arm, cy, ink);
                canvas.drawLine(cx, cy, cx, cy + y * arm, ink);
            }
        }
    }
}
