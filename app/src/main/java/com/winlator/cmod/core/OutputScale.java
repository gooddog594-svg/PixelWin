package com.winlator.cmod.core;
public final class OutputScale {
    public static int fitUnit(int width,int height){
        return Math.min(width/16,height/9);
    }
    public static int outputUnit(int status){
        return status>=3?80:status>=2?100:120;
    }
    public static int percent(int status){
        return status>=3?65:status>=2?80:100;
    }
    public static int pixels(int length,int status){
        return Math.max(2,(length*percent(status)/100)&~1);
    }
}
