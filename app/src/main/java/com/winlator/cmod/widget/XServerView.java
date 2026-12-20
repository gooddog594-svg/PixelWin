package com.winlator.cmod.widget;

import android.annotation.SuppressLint;
import android.content.Context;
import android.opengl.GLSurfaceView;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import com.winlator.cmod.renderer.GLRenderer;
import com.winlator.cmod.xserver.XServer;

@SuppressLint("ViewConstructor")
public class XServerView extends GLSurfaceView {
    private final GLRenderer renderer;

    public XServerView(Context context, XServer xServer) {
        super(context);
        setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,android.view.Gravity.CENTER));
        android.content.SharedPreferences settings=context.getSharedPreferences("output",0);
        ceiling=settings.getInt("ceiling",1080);
        adaptive=settings.getBoolean("adaptive",false) && ceiling>720;
        power=context.getSystemService(android.os.PowerManager.class);
        applySize(targetSize());
        setEGLContextClientVersion(3);
        setEGLConfigChooser(8, 8, 8, 8, 0, 0);
        setPreserveEGLContextOnPause(true);
        renderer = new GLRenderer(this, xServer);
        setRenderer(renderer);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
    }

    private final int ceiling;
    private final boolean adaptive;
    private final android.os.PowerManager power;
    private int currentUnit;
    private boolean recovering;
    private int targetSize(){
        int status=adaptive ? power.getCurrentThermalStatus() : 0;
        return com.winlator.cmod.core.OutputScale.limitedUnit(status,ceiling);
    }
    private void applySize(int unit){
        if(unit==currentUnit)return;
        getHolder().setFixedSize(unit*16,unit*9);
        currentUnit=unit;
    }
    private final Runnable recover=()->{
        recovering=false;
        if(isAttachedToWindow())applySize(targetSize());
    };
    // Downscale immediately. Wait for stable cooling before allocating a larger surface.
    private void updateSize(int status){
        if(!isAttachedToWindow())return;
        int unit=com.winlator.cmod.core.OutputScale.limitedUnit(status,ceiling);
        if(unit<=currentUnit){
            removeCallbacks(recover);
            recovering=false;
            applySize(unit);
        }else if(!recovering){
            recovering=postDelayed(recover,30000);
        }
    }
    private final android.os.PowerManager.OnThermalStatusChangedListener listener=this::updateSize;
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int u=com.winlator.cmod.core.OutputScale.fitUnit(MeasureSpec.getSize(widthSpec),MeasureSpec.getSize(heightSpec));
        if(u>0)setMeasuredDimension(16*u,9*u);
        else super.onMeasure(widthSpec,heightSpec);
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(adaptive){
            power.addThermalStatusListener(listener);
            updateSize(power.getCurrentThermalStatus());
        }
    }
    @Override protected void onDetachedFromWindow(){
        removeCallbacks(recover);
        recovering=false;
        if(adaptive)power.removeThermalStatusListener(listener);
        super.onDetachedFromWindow();
    }
    public GLRenderer getRenderer() {
        return renderer;
    }
}
