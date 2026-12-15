package org.smallview.ray;

import android.app.ActivityManager;
import android.content.Intent;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.os.*;
import android.view.*;
import android.widget.FrameLayout;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The view has a fixed frame. Its Android display can draw a larger or smaller page inside it. */
final class ContentPane extends TextureView implements TextureView.SurfaceTextureListener {
    private static final String CURVE =
            "uniform shader picture; uniform float2 size; uniform float side;"
            + WindowCurve.PICTURE_COORDINATES
            + "half4 main(float2 pos) {"
            + "  float2 uv = bend(pos / size,side);"
            + "  if (uv.y < 0. || uv.y >= 1.) return half4(0,0,0,1);"
            + "  return picture.eval(clamp(uv*size,float2(.5),size-.5)); }";
    private static final ConcurrentHashMap<String, ContentPane> pending = new ConcurrentHashMap<>();
    final MovieWindow owner;
    final ViewingWindow item;
    final String key = UUID.randomUUID().toString();
    private final Binder lifetime = new Binder();
    private volatile IBinder control;
    private volatile Surface surface;
    private volatile int[] pixels;
    private volatile int density;
    private boolean started, ended, ready, guestGone, protectedContent;
    private int sentWidth, sentHeight, sentDensity;
    private int percent;
    private final Rect browserReference;
    private int curve;
    private boolean ownCurve;
    private boolean carouselOnly;
    private Rect presentedFrame;
    private int presentedTurn;
    private float presentedAlpha;
    private boolean presenting;
    private boolean forwardingTouch;
    private Runnable afterReturn;
    private java.util.function.IntConsumer hostRefused;
    private final Runnable settleSize = this::applyWindowSize;

    ContentPane(MovieWindow owner, ViewingWindow item, int percent) {
        super(owner);
        this.owner = owner;
        this.item = item;
        this.percent = percent;
        browserReference = ChromeZoom.usesWindowSize(item.pkg,Build.VERSION.SDK_INT)
                ? owner.defaultWindow() : null;
        setOpaque(true);
        setContentDescription("App window");
        setSurfaceTextureListener(this);
        setPivotX(0);
        setPivotY(0);
        place(item.bounds);
        pending.put(key, this);
    }

    static Bundle exchange(String method, String key, Bundle extras) {
        ContentPane p = key == null ? null : pending.get(key);
        if (p == null) return null;
        java.util.concurrent.FutureTask<Bundle> request =
                new java.util.concurrent.FutureTask<>(() -> p.exchange(method, extras));
        new Handler(Looper.getMainLooper()).post(request);
        try {
            return request.get(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception unavailable) {
            request.cancel(false);
            return null;
        }
    }

    private Bundle exchange(String method, Bundle extras) {
        if ("content.frame".equals(method)) {
            Bundle frame = new Bundle();
            frame.putParcelable("frame", new Rect(item.bounds));
            frame.putBoolean("returnFullscreen", owner.returningToPhone());
            return frame;
        }
        if (ended || surface == null || !owner.sessionActive() || item.pane != this) return null;
        Bundle result = new Bundle();
        if ("content.surface".equals(method)) {
            result.putParcelable("surface", surface);
            result.putBinder("owner", lifetime);
            result.putString("package", item.pkg);
            result.putInt("uid", item.uid);
            result.putInt("task", item.id);
            result.putInt("picker", owner.getTaskId());
            result.putBoolean("carousel", carouselOnly);
            result.putParcelable("frame", new Rect(item.bounds));
            int[] size = pixels;
            result.putInt("width", size[0]);
            result.putInt("height", size[1]);
            result.putInt("density", density);
        } else if ("content.protected".equals(method)) {
            protectedContent = true;
        } else if ("content.gone".equals(method)) {
            guestGone = true;
        } else if ("content.allowed".equals(method) && extras != null) {
            if (carouselOnly && (!owner.carouselActive() || !owner.stageVisible
                    || !owner.carouselFrames().containsKey(item.id))) return null;
            Intent launch = owner.getPackageManager().getLaunchIntentForPackage(item.pkg);
            if (launch == null
                    || !owner.getSystemService(ActivityManager.class)
                            .isActivityStartAllowedOnDisplay(
                                    owner, extras.getInt("display", -1), launch)) return null;
        } else if ("content.ready".equals(method) && extras != null) {
            IBinder binder = extras.getBinder("control");
            if (binder == null) return null;
            control = binder;
            post(
                    () -> {
                        if (ended) return;
                        ready = true;
                        hostRefused = null;
                        if (ChromeZoom.usesWindowSize(item.pkg,Build.VERSION.SDK_INT)) owner.updatePaneFocus();
                        if (!carouselOnly) WindowLayout.whole(owner, item.pkg, true);
                        resize();
                        if (curve != 0) curve(curve);
                        owner.revealNativeNeighbors(item);
                    });
        } else return null;
        return result;
    }

    void place(Rect box) {
        int[] origin = owner.screenOrigin();
        setTranslationX(box.left - origin[0]);
        setTranslationY(box.top - origin[1]);
        android.view.ViewGroup.LayoutParams layout = getLayoutParams();
        if (layout == null || !ready) {
            applyWindowSize();
            return;
        }
        removeCallbacks(settleSize);
        setScaleX(box.width() / (float) layout.width);
        setScaleY(box.height() / (float) layout.height);
        if (box.width() != layout.width || box.height() != layout.height)
            postDelayed(settleSize, 90);
    }

    void carouselOnly() { carouselOnly = true; }
    boolean isCarouselOnly() { return carouselOnly; }

    boolean isReady() { return ready && !ended; }

    private boolean trackingRoom;

    void present(Rect slot, int side, boolean animate) {
        present(slot, CarouselLayout.turn(side), side == CarouselLayout.CENTER ? 1f : .82f, animate, false);
    }

    void presentPinned(Rect slot, int turn) {
        present(slot, turn, 1f, false, true);
    }

    private void present(Rect slot, int turn, float opacity, boolean animate, boolean tracking) {
        int[] origin = owner.screenOrigin();
        android.view.ViewGroup.LayoutParams layout = getLayoutParams();
        if (layout == null || layout.width < 1 || layout.height < 1) return;
        boolean trackingFrame = tracking && trackingRoom;
        if (presenting && tracking == trackingRoom && presentedTurn == turn && presentedAlpha == opacity
                && java.util.Objects.equals(presentedFrame, slot)) return;
        presenting = true;
        trackingRoom = tracking;
        presentedFrame = slot == null ? null : new Rect(slot);
        presentedTurn = turn;
        presentedAlpha = opacity;
        if (!trackingFrame) {
            animate().cancel();
            removeCallbacks(settleSize);
            if (Build.VERSION.SDK_INT >= 33) setRenderEffect(null);
        }
        if (slot == null) {
            if (animate) animate().alpha(0f).setDuration(160).start();
            else setAlpha(0f);
            return;
        }
        float scale = Math.min(slot.width() / (float)layout.width, slot.height() / (float)layout.height);
        setPivotX(layout.width / 2f);
        setPivotY(layout.height / 2f);
        setCameraDistance(layout.width * 3.6f * getResources().getDisplayMetrics().density);
        float x = slot.exactCenterX() - origin[0] - layout.width / 2f;
        float y = slot.exactCenterY() - origin[1] - layout.height / 2f;
        if (animate && getAlpha() > 0f) {
            animate().translationX(x).translationY(y).scaleX(scale).scaleY(scale)
                    .rotationY(turn).alpha(opacity).setDuration(390).start();
        } else {
            setTranslationX(x);
            setTranslationY(y);
            setScaleX(scale);
            setScaleY(scale);
            setRotationY(turn);
            setAlpha(opacity);
        }
    }

    void endPresentation() {
        presentedFrame = null;
        presenting = false;
        trackingRoom = false;
        animate().cancel();
        setPivotX(0f);
        setPivotY(0f);
        setRotationY(0f);
        setAlpha(1f);
        place(item.bounds);
        drawCurve();
    }

    private void applyWindowSize() {
        if (ended) return;
        Rect box = item.bounds;
        setScaleX(1f);
        setScaleY(1f);
        setLayoutParams(new FrameLayout.LayoutParams(box.width(), box.height(), Gravity.TOP | Gravity.LEFT));
        resize();
    }

    void zoom(int value) {
        percent = value;
        resize();
    }

    void curve(int direction) {
        curve = direction;
        if (direction != 0 && !ownCurve) {
            ownCurve = true;
            owner.updatePaneFocus();
        }
        if (!ready && direction != 0) return;
        CurveService.save(owner,item.pkg,direction);
        if (ready) drawCurve();
    }

    boolean hasOwnCurve() {
        return ownCurve;
    }

    private void drawCurve() {
        if (Build.VERSION.SDK_INT < 33 || getWidth() < 1 || getHeight() < 1) return;
        if (curve == 0 || owner.carouselActive()) {
            setRenderEffect(null);
            return;
        }
        android.graphics.RuntimeShader shader = new android.graphics.RuntimeShader(CURVE);
        shader.setFloatUniform("size",(float)getWidth(),(float)getHeight());
        shader.setFloatUniform("side",(float)curve);
        setRenderEffect(android.graphics.RenderEffect.createRuntimeShaderEffect(shader,"picture"));
    }

    @Override protected void onSizeChanged(int width,int height,int oldWidth,int oldHeight) {
        super.onSizeChanged(width,height,oldWidth,oldHeight);
        drawCurve();
    }

    private interface Packet {
        void write(Parcel parcel);
    }

    private void command(int code, Packet body) {
        IBinder binder = control;
        if (binder == null) return;
        Parcel parcel = Parcel.obtain();
        try {
            if (body != null) body.write(parcel);
            binder.transact(code, parcel, null, IBinder.FLAG_ONEWAY);
        } catch (RemoteException gone) {
            post(this::disconnected);
        } finally {
            parcel.recycle();
        }
    }

    private void resize() {
        Rect box = item.bounds;
        Rect reference = browserReference == null ? owner.defaultWindow() : browserReference;
        pixels = ContentSize.pixels(box.width(),box.height(),percent,reference.width(),reference.height());
        int phoneDensity = owner.getResources().getDisplayMetrics().densityDpi;
        if (browserReference != null) {
            density = phoneDensity;
        } else {
            density = WindowText.density(
                        phoneDensity,
                        100,
                        reference.width(),
                        reference.height(),
                        owner.canvasWidth(),
                        owner.canvasHeight());
        }
        SurfaceTexture texture = getSurfaceTexture();
        int[] size = pixels;
        if (texture == null) return;
        // TextureView resets the buffer to the frame size before its size-change callback.
        texture.setDefaultBufferSize(size[0], size[1]);
        if (control != null
                && size[0] == sentWidth
                && size[1] == sentHeight
                && density == sentDensity) return;
        if (control == null) return;
        sentWidth = size[0];
        sentHeight = size[1];
        sentDensity = density;
        command(
                WindowDisplay.RESIZE,
                p -> {
                    p.writeInt(size[0]);
                    p.writeInt(size[1]);
                    p.writeInt(density);
                });
    }

    private boolean draggingRoomWindow;

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN && owner.movingWorkspace()) {
            draggingRoomWindow = owner.dragRoomWindow(this, event);
            return draggingRoomWindow;
        }
        if (draggingRoomWindow) {
            owner.dragRoomWindow(this, event);
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL)
                draggingRoomWindow = false;
            return true;
        }
        boolean sent = forward(event, action != MotionEvent.ACTION_DOWN && forwardingTouch);
        if (action == MotionEvent.ACTION_DOWN) forwardingTouch = sent;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) forwardingTouch = false;
        return sent;
    }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        return !owner.movingWorkspace() && (!owner.workspacePinned() || getAlpha() != 0f)
                && event.isFromSource(InputDevice.SOURCE_CLASS_POINTER) && forward(event, false);
    }

    private boolean forward(MotionEvent event, boolean continuingTouch) {
        if (ended || !owner.sessionActive() || item.minimized || !ready) return false;
        if (owner.carouselActive() && !owner.workspacePinned() && !owner.carouselCenter(item)
                && !continuingTouch) return false;
        if (owner.workspacePinned() && getAlpha() == 0f && event.getActionMasked() == MotionEvent.ACTION_DOWN) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) owner.touchPane(this);
        int[] size = pixels;
        float sx = size[0] / (float) Math.max(1, getWidth());
        float sy = size[1] / (float) Math.max(1, getHeight());
        int count = event.getPointerCount();
        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] points = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            properties[i] = new MotionEvent.PointerProperties();
            points[i] = new MotionEvent.PointerCoords();
            event.getPointerProperties(i, properties[i]);
            event.getPointerCoords(i, points[i]);
            if (curve != 0 && !owner.carouselActive()) {
                int width = Math.max(1,getWidth()), height = Math.max(1,getHeight());
                float x = points[i].x / width, y = points[i].y / height;
                points[i].x = WindowCurve.sourceX(x,curve) * width;
                points[i].y = WindowCurve.sourceY(x,y,curve) * height;
            }
            points[i].x *= sx;
            points[i].y *= sy;
        }
        MotionEvent copy =
                MotionEvent.obtain(
                        event.getDownTime(),
                        event.getEventTime(),
                        event.getAction(),
                        count,
                        properties,
                        points,
                        event.getMetaState(),
                        event.getButtonState(),
                        event.getXPrecision() * sx,
                        event.getYPrecision() * sy,
                        event.getDeviceId(),
                        event.getEdgeFlags(),
                        event.getSource(),
                        event.getFlags());
        try {
            command(WindowDisplay.TOUCH, p -> copy.writeToParcel(p, 0));
        } finally {
            copy.recycle();
        }
        return true;
    }

    void back() {
        command(WindowDisplay.BACK, null);
    }

    void focusCarousel() {
        if (ready) command(WindowDisplay.FOCUS, null);
    }

    void end() {
        if (ended) return;
        ended = true;
        removeCallbacks(settleSize);
        if (!started || !owner.returningToPhone()) pending.remove(key, this);
        command(WindowDisplay.RETURN, p -> {
            item.bounds.writeToParcel(p, 0);
            p.writeBoolean(owner.returningToPhone());
        });
        owner.removePane(this);
    }

    void normalView(Runnable next) {
        if (curve != 0) curve(0);
        WindowLayout.whole(owner, item.pkg, false);
        returnThen(next);
    }

    void returnThen(Runnable next) {
        item.returningToPhone = true;
        afterReturn = next;
        end();
        if (!started) disconnected();
    }

    void onHostRefused(java.util.function.IntConsumer action) {
        hostRefused = action;
    }

    void displayFinished() {
        disconnected();
        owner.hostedDisplayFinished();
        owner.carouselHostFinished();
    }

    void disconnected() {
        if (ended) {
            pending.remove(key, this);
            item.returningToPhone = false;
            if (afterReturn != null && owner.sessionActive()) afterReturn.run();
            afterReturn = null;
            return;
        }
        end();
        if (guestGone) {
            owner.contentClosed(item);
        } else if (owner.sessionActive()) {
            Bridge.changeText(owner,item);
            if (!protectedContent && hostRefused != null) {
                if (curve != 0) hostRefused.accept(curve);
                return;
            }
            boolean chrome = ChromeZoom.usesWindowSize(item.pkg,Build.VERSION.SDK_INT);
            String message = "This app uses its normal window size controls.";
            if (protectedContent) message = "Protected content uses the flat view.";
            else if (curve != 0) message = "Android could not curve this window. The app stays flat.";
            else if (chrome) message = "Chrome stays at its normal size for now.";
            android.widget.Toast.makeText(
                            owner,message,android.widget.Toast.LENGTH_SHORT)
                    .show();
        }
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture texture, int w, int h) {
        resize();
        surface = new Surface(texture);
        if (!started) {
            started = true;
            owner.hostedDisplayStarted();
            Bridge.contentDisplay(this);
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture texture, int w, int h) {
        resize();
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture texture) {}

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        end();
        Surface old = surface;
        surface = null;
        if (old != null) old.release();
        return true;
    }
}
