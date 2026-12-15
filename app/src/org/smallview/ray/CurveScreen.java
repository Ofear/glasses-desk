package org.smallview.ray;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.RuntimeShader;
import android.graphics.SurfaceTexture;
import android.os.Bundle;
import android.view.Display;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import java.util.Collections;
import java.util.List;

final class CurveScreen extends Presentation implements TextureView.SurfaceTextureListener {
    interface Output { void attach(Surface surface); }
    private static final String BEND =
            "uniform shader picture; uniform float4 box; uniform float side;" +
            "uniform float4 window; uniform float4 controls; uniform float4 battery;" +
            WindowCurve.PICTURE_COORDINATES +
            "bool inside(float2 pt,float4 bounds) {" +
            "  return all(greaterThanEqual(pt,bounds.xy)) && all(lessThan(pt,bounds.zw)); }" +
            "bool keepFlat(float2 pt) { return inside(pt,controls) || inside(pt,battery); }" +
            "half4 main(float2 pos) {" +
            "  if (keepFlat(pos)) return picture.eval(pos);" +
            "  float2 p = (pos - box.xy) / box.zw;" +
            "  if (any(lessThan(p,float2(0))) || any(greaterThanEqual(p,float2(1))))" +
            "    return inside(pos,window) ? half4(0,0,0,1) : picture.eval(pos);" +
            "  float2 uv = bend(p,side);" +
            "  if(uv.y<0. || uv.y>=1.) return half4(0,0,0,1);" +
            "  float2 sampleAt=box.xy+clamp(uv*box.zw,float2(.5),box.zw-.5);" +
            "  return picture.eval(keepFlat(sampleAt) ? pos : sampleAt); }";

    private final int width, height, bufferWidth, bufferHeight;
    private final Output output;
    private TextureView picture;
    private GamingCrosshair crosshair;
    private Surface surface;
    private List<CurveScene.Pane> panes = Collections.emptyList();
    private CurveScene.Pane controls, battery;

    CurveScreen(Context context, Display display, int width, int height, int bufferWidth, int bufferHeight, Output output) {
        super(context, display);
        this.width = width;
        this.height = height;
        this.bufferWidth = bufferWidth;
        this.bufferHeight = bufferHeight;
        this.output = output;
    }
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE);
        getWindow().setDecorFitsSystemWindows(false);
        FrameLayout root = new FrameLayout(getContext());
        root.setBackgroundColor(Color.BLACK);
        picture = new TextureView(getContext());
        picture.setSurfaceTextureListener(this);
        root.addView(picture, new FrameLayout.LayoutParams(1,1,Gravity.CENTER));
        crosshair = new GamingCrosshair(getContext());
        root.addView(crosshair, new FrameLayout.LayoutParams(1, 1, Gravity.CENTER));
        updateCrosshair(false);
        root.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            float scale = Math.min((r-l)/(float)width, (b-t)/(float)height);
            FrameLayout.LayoutParams p = (FrameLayout.LayoutParams)picture.getLayoutParams();
            int w = Math.max(1,Math.round(width*scale)), h = Math.max(1,Math.round(height*scale));
            if (p.width != w || p.height != h) {
                p.width = w;
                p.height = h;
                picture.setLayoutParams(p);
                crosshair.setLayoutParams(new FrameLayout.LayoutParams(w, h, Gravity.CENTER));
            }
        });
        setContentView(root);
        getWindow().getInsetsController().hide(WindowInsets.Type.systemBars());
    }
    void updateCrosshair(boolean show) {
        if (crosshair == null) return;
        if (show) crosshair.applySaved();
        crosshair.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    void setScene(List<CurveScene.Pane> value, CurveScene.Pane bar, CurveScene.Pane badge) {
        if (panes.equals(value) && java.util.Objects.equals(controls, bar)
                && java.util.Objects.equals(battery,badge)) return;
        panes = value;
        controls = bar;
        battery = badge;
        drawCurves();
    }
    void setOverlays(CurveScene.Pane bar,CurveScene.Pane badge) {
        setScene(panes,bar,badge);
    }
    private void setBounds(RuntimeShader shader,String name,CurveScene.Pane box,float sx,float sy) {
        if (box == null) shader.setFloatUniform(name,0f,0f,0f,0f);
        else shader.setFloatUniform(name,box.left*sx,box.top*sy,box.right*sx,box.bottom*sy);
    }
    private void drawCurves() {
        if (picture == null || picture.getWidth() <= 1) return;
        float sx = picture.getWidth()/(float)width, sy = picture.getHeight()/(float)height;
        RenderEffect effect = null;
        for (CurveScene.Pane p : panes) {
            RuntimeShader shader = new RuntimeShader(BEND);
            shader.setFloatUniform("box",p.left*sx,p.top*sy,(p.right-p.left)*sx,(p.bottom-p.top)*sy);
            shader.setFloatUniform("side",(float)p.side);
            setBounds(shader,"window",p.windowBounds(),sx,sy);
            setBounds(shader,"controls",controls,sx,sy);
            setBounds(shader,"battery",battery,sx,sy);
            RenderEffect next = RenderEffect.createRuntimeShaderEffect(shader,"picture");
            effect = effect == null ? next : RenderEffect.createChainEffect(next,effect);
        }
        picture.setRenderEffect(effect);
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture texture,int w,int h) {
        texture.setDefaultBufferSize(bufferWidth,bufferHeight);
        surface = new Surface(texture);
        output.attach(surface);
        drawCurves();
    }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture texture,int w,int h) {
        texture.setDefaultBufferSize(bufferWidth,bufferHeight);
        drawCurves();
    }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture texture) {
        output.attach(null);
        if (surface != null) surface.release();
        surface = null;
        return true;
    }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture texture) {}
}
