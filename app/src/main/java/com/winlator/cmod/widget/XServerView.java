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
        scale(0);
        setEGLContextClientVersion(3);
        setEGLConfigChooser(8, 8, 8, 8, 0, 0);
        setPreserveEGLContextOnPause(true);
        renderer = new GLRenderer(this, xServer);
        setRenderer(renderer);
        setRenderMode(RENDERMODE_WHEN_DIRTY);
    }

    private android.os.PowerManager power;
    private final android.os.PowerManager.OnThermalStatusChangedListener listener=this::scale;
    private void scale(int status){
        int unit=com.winlator.cmod.core.OutputScale.outputUnit(status);
        getHolder().setFixedSize(unit*16,unit*9);
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int u=com.winlator.cmod.core.OutputScale.fitUnit(MeasureSpec.getSize(widthSpec),MeasureSpec.getSize(heightSpec));
        if(u>0)setMeasuredDimension(16*u,9*u);
        else super.onMeasure(widthSpec,heightSpec);
    }
    @Override protected void onAttachedToWindow(){
        super.onAttachedToWindow();
        if(getContext().getSharedPreferences("output",0).getBoolean("adaptive",false)){
            power=getContext().getSystemService(android.os.PowerManager.class);
            power.addThermalStatusListener(listener);
        }
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){
        super.onSizeChanged(w,h,ow,oh);
        if(power!=null)scale(power.getCurrentThermalStatus());
    }
    @Override protected void onDetachedFromWindow(){
        if(power!=null){power.removeThermalStatusListener(listener);power=null;}
        super.onDetachedFromWindow();
    }
    public GLRenderer getRenderer() {
        return renderer;
    }
}
