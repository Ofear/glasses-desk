package org.smallview.ray;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.MotionEvent;
import android.view.View;
import java.util.function.Consumer;

/** The pad owns touch only while the user is arranging this window. */
final class ArrangePad extends View {
    private final Consumer<Rect> change;
    private final Rect box = new Rect(), start = new Rect();
    private final Rect visible = new Rect();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final WindowShape shape;
    private final int hit;
    private float x0, y0, span0, anchorX, anchorY;
    private int first = -1, second = -1, edges;
    private boolean inside;
    private long revision, awaitingSince;
    private Rect pending, corrected;

    ArrangePad(Context context, Rect initial, WindowShape shape, Consumer<Rect> change) {
        super(context);
        box.set(initial);
        visible.set(initial);
        this.shape = shape;
        this.change = change;
        hit = dp(16);
        setContentDescription("Window layout. Drag to move, pinch to resize, or drag an edge.");
    }

    private int dp(float value) { return Math.round(getResources().getDisplayMetrics().density*value); }

    void measured(Rect request, Rect actual) {
        if (request.equals(pending)) pending = null;
        if (!box.equals(request)) return;
        if (inside) corrected = new Rect(actual);
        else setBox(actual);
    }

    boolean fingerDown() { return inside; }

    boolean onHandle(float x, float y) {
        int radius = dp(10);
        boolean nearX = Math.abs(x-visible.left) <= radius || Math.abs(x-visible.right) <= radius;
        boolean nearY = Math.abs(y-visible.top) <= radius || Math.abs(y-visible.bottom) <= radius;
        return nearX && (nearY || Math.abs(y-visible.centerY()) <= radius)
                || nearY && Math.abs(x-visible.centerX()) <= radius;
    }

    long revision() { return revision; }

    void showFrame(Rect frame, long snapshot) {
        if (snapshot != revision || inside || frame == null) return;
        if (pending != null && android.os.SystemClock.uptimeMillis() - awaitingSince < 1800) return;
        visible.set(frame);
        invalidate();
    }

    void reset(Rect center) { setBox(center); }

    private void setBox(Rect value) {
        box.set(value);
        visible.set(value);
        revision++;
        invalidate();
    }

    private void apply(Rect value) {
        if (value.equals(box)) return;
        corrected = null;
        setBox(value);
        send();
    }

    private void send() {
        pending = new Rect(box);
        awaitingSince = android.os.SystemClock.uptimeMillis();
        change.accept(box);
    }

    void half(boolean right) { apply(shape.half(right, dp(4))); }

    private void rebase(MotionEvent e, int skip, boolean detectEdge) {
        int a = -1, b = -1;
        for (int i = 0; i < e.getPointerCount(); i++) {
            if (i == skip) continue;
            if (a < 0) a = i;
            else { b = i; break; }
        }
        first = a < 0 ? -1 : e.getPointerId(a);
        second = b < 0 ? -1 : e.getPointerId(b);
        if (a < 0) return;
        start.set(box);
        x0 = e.getX(a); y0 = e.getY(a);
        Rect handles = visible.isEmpty() ? start : visible;
        edges = detectEdge ? shape.edgeAt(handles, x0, y0, hit) : 0;
        if (b >= 0) {
            span0 = Math.max(1f, span(e, a, b));
            x0 = (x0 + e.getX(b)) / 2;
            y0 = (y0 + e.getY(b)) / 2;
            anchorX = start.left + (x0 - handles.left) * start.width() / Math.max(1, handles.width());
            anchorY = start.top + (y0 - handles.top) * start.height() / Math.max(1, handles.height());
        }
    }

    private static float span(MotionEvent e, int a, int b) {
        return (float)Math.hypot(e.getX(a)-e.getX(b), e.getY(a)-e.getY(b));
    }

    private void move(MotionEvent e) {
        int a = e.findPointerIndex(first);
        if (!inside || a < 0) return;
        int b = second < 0 ? -1 : e.findPointerIndex(second);
        if (b >= 0) {
            float x = (e.getX(a)+e.getX(b))/2, y = (e.getY(a)+e.getY(b))/2;
            apply(shape.pinch(start, anchorX + x - x0, anchorY + y - y0, anchorX, anchorY, span(e,a,b)/span0));
        } else apply(shape.drag(start, edges, e.getX(a)-x0, e.getY(a)-y0));
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                float x = e.getX(), y = e.getY();
                corrected = null;
                inside = !visible.isEmpty() && x >= visible.left-hit && x <= visible.right+hit
                        && y >= visible.top-hit && y <= visible.bottom+hit;
                if (inside) requestUnbufferedDispatch(e);
                rebase(e, -1, true);
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (inside) rebase(e,-1,false);
                break;
            case MotionEvent.ACTION_MOVE:
                move(e);
                break;
            case MotionEvent.ACTION_POINTER_UP:
                move(e);
                rebase(e, e.getActionIndex(), false);
                break;
            case MotionEvent.ACTION_UP:
                move(e);
                if (corrected != null) setBox(corrected);
                inside = false;
                revision++;
                break;
            case MotionEvent.ACTION_CANCEL:
                if (inside && corrected != null) setBox(corrected);
                inside = false;
                revision++;
                break;
            default: break;
        }
        return true;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (visible.isEmpty()) return;
        paint.setColor(0xffcab8ff);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        canvas.drawRoundRect(visible.left+1,visible.top+1,visible.right-1,visible.bottom-1,dp(5),dp(5),paint);
        paint.setStyle(Paint.Style.FILL);
        for (int x : new int[]{visible.left,visible.right}) {
            for (int y : new int[]{visible.top,visible.bottom}) canvas.drawCircle(x,y,dp(5),paint);
            canvas.drawRoundRect(x-dp(2),visible.centerY()-dp(11),x+dp(2),visible.centerY()+dp(11),dp(2),dp(2),paint);
        }
        for (int y : new int[]{visible.top,visible.bottom})
            canvas.drawRoundRect(visible.centerX()-dp(11),y-dp(2),visible.centerX()+dp(11),y+dp(2),dp(2),dp(2),paint);
    }
}
