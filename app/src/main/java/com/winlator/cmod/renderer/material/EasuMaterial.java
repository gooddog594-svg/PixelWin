package com.winlator.cmod.renderer.material;

// GLES adaptation of AMD FSR 1 EASU. See assets/licenses/AMD-FSR.txt.
public final class EasuMaterial extends WindowMaterial {
    public EasuMaterial(){setUniformNames("texture","xform","viewSize","sourceSize");}
    @Override protected String getFragmentShader(){return """
        precision highp float;
        uniform sampler2D texture;
        uniform vec2 sourceSize;
        varying vec2 vUV;
        vec2 base,frac,axis,shape;
        float strength,lobe;
        vec4 accum;
        vec3 readAt(vec2 p){
            return texture2D(texture,clamp(base+p+0.5,vec2(.5),sourceSize-.5)/sourceSize).rgb;
        }
        float lum(vec3 c){return dot(c,vec3(.5,1.,.5));}
        void gradient(float weight,float a,float b,float c,float d,float e){
            vec2 left=vec2(b,a),right=vec2(d,e),diff=right-left;
            vec2 denom=max(abs(right-c),abs(left-c));
            vec2 score=min(abs(diff)/max(denom,vec2(.00001)),vec2(1.));
            axis+=weight*diff;
            strength+=weight*dot(score,score);
        }
        void tap(vec2 offset,vec3 color){
            vec2 p=offset-frac;
            vec2 v=vec2(dot(p,axis),dot(p,vec2(-axis.y,axis.x)))*shape;
            float r=min(dot(v,v),1./lobe);
            float x=.4*r-1., y=lobe*r-1.;
            accum+=vec4(color,1.)*((1.5625*x*x-.5625)*y*y);
        }
        void main() {
            vec2 pos=vUV*sourceSize-.5;
            frac=fract(pos);base=floor(pos);
            strength=0.;axis=vec2(0.);accum=vec4(0.);
            vec3 b=readAt(vec2(0.,-1.));
            vec3 c=readAt(vec2(1.,-1.));
            vec3 e=readAt(vec2(-1.,0.));
            vec3 f=readAt(vec2(0.,0.));
            vec3 g=readAt(vec2(1.,0.));
            vec3 h=readAt(vec2(2.,0.));
            vec3 i=readAt(vec2(-1.,1.));
            vec3 j=readAt(vec2(0.,1.));
            vec3 k=readAt(vec2(1.,1.));
            vec3 l=readAt(vec2(2.,1.));
            vec3 n=readAt(vec2(0.,2.));
            vec3 o=readAt(vec2(1.,2.));
            vec2 q=1.-frac;
            gradient(q.x*q.y,lum(b),lum(e),lum(f),lum(g),lum(j));
            gradient(frac.x*q.y,lum(c),lum(f),lum(g),lum(h),lum(k));
            gradient(q.x*frac.y,lum(f),lum(i),lum(j),lum(k),lum(n));
            gradient(frac.x*frac.y,lum(g),lum(j),lum(k),lum(l),lum(o));
            axis=dot(axis,axis)<.00003051758?vec2(1.,0.):normalize(axis);
            strength*=strength*.25;
            shape=vec2(1.+(1./max(abs(axis.x),abs(axis.y))-1.)*strength,1.-.5*strength);
            lobe=.5-.29*strength;
            tap(vec2(0.,-1.),b);
            tap(vec2(1.,-1.),c);
            tap(vec2(-1.,0.),e);
            tap(vec2(0.,0.),f);
            tap(vec2(1.,0.),g);
            tap(vec2(2.,0.),h);
            tap(vec2(-1.,1.),i);
            tap(vec2(0.,1.),j);
            tap(vec2(1.,1.),k);
            tap(vec2(2.,1.),l);
            tap(vec2(0.,2.),n);
            tap(vec2(1.,2.),o);
            vec3 lo=min(min(f,g),min(j,k)),hi=max(max(f,g),max(j,k));
            gl_FragColor=vec4(clamp(accum.rgb/max(accum.a,.00001),lo,hi),1.);
        }
        """;}
}
