package com.winlator.cmod.renderer.effects;
import com.winlator.cmod.renderer.material.*;

// Adapted from AMD FidelityFX FSR 1 FsrRcasF. See assets/licenses/AMD-FSR.txt.
public final class RcasEffect extends Effect {
    @Override protected ShaderMaterial createMaterial(){
        return new ScreenMaterial(){
            @Override protected String getFragmentShader(){return """
                precision highp float;
                uniform sampler2D screenTexture;
                uniform vec2 resolution;
                vec3 sampleAt(float x,float y){
                    vec2 p=clamp(gl_FragCoord.xy+vec2(x,y),vec2(.5),resolution-.5);
                    return texture2D(screenTexture,p/resolution).rgb;
                }
                void main(){
                    vec3 e=sampleAt(0.,0.), b=sampleAt(0.,1.), h=sampleAt(0.,-1.);
                    vec3 d=sampleAt(-1.,0.), f=sampleAt(1.,0.);
                    vec3 lo=min(min(b,h),min(d,f)), hi=max(max(b,h),max(d,f));
                    vec3 w=max(-min(lo,e)/max(4.*hi,vec3(.0001)),
                               (max(hi,e)-1.)/max(4.-4.*lo,vec3(.0001)));
                    float l=clamp(max(w.x,max(w.y,w.z)),-.1875,0.)*.65;
                    gl_FragColor=vec4(clamp((e+l*(b+d+h+f))/(1.+4.*l),0.,1.),1.);
                }
                """;}
        };
    }
}
