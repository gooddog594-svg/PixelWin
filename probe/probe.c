/* Standalone x64 Windows D3D11 smoke test. No CRT or game files. */
typedef unsigned int U;
typedef int HR;
typedef void ***Obj;
#define DLL __declspec(dllimport)
DLL HR D3D11CreateDevice(void*,U,void*,U,const U*,U,U,Obj*,U*,Obj*);
DLL int MessageBoxA(void*,const char*,const char*,U);
DLL void ExitProcess(U);
typedef struct {
    U width,height,mips,layers,format,samples,quality,usage,bind,cpu,misc;
} Desc;
typedef struct { unsigned char *data; U pitch,depth; } Map;
typedef HR (*Texture)(Obj,Desc*,void*,Obj*);
typedef HR (*View)(Obj,Obj,void*,Obj*);
typedef void (*Clear)(Obj,Obj,const float*);
typedef void (*Copy)(Obj,Obj,Obj);
typedef HR (*Read)(Obj,Obj,U,U,U,Map*);
typedef void (*Unmap)(Obj,Obj,U);
typedef U (*Release)(Obj);
static void done(U code,const char* msg) {
    MessageBoxA(0,msg,"PixelWin | x64 Direct3D 11",code?16:64);
    ExitProcess(code);
}
void entry(void) {
    Obj device,ctx,gpu,staging,view;
    U level;
    U required=0xb000; /* D3D_FEATURE_LEVEL_11_0 */
    if(D3D11CreateDevice(0,1,0,0,&required,1,7,&device,&level,&ctx)<0)
        done(1,"Device creation failed. Check the DXVK and system Vulkan settings.");
    Desc desc={16,16,1,1,28,1,0,0,32,0,0}; /* RGBA8_UNORM, RENDER_TARGET */
    if(((Texture)(*device)[5])(device,&desc,0,&gpu)<0)
        done(2,"Render target allocation failed.");
    if(((View)(*device)[9])(device,gpu,0,&view)<0)
        done(3,"Render target view creation failed.");
    desc.usage=3;desc.bind=0;desc.cpu=0x20000;
    if(((Texture)(*device)[5])(device,&desc,0,&staging)<0)
        done(4,"Staging texture creation failed.");
    const float color[]={0,1,1,1};
    ((Clear)(*ctx)[50])(ctx,view,color);
    ((Copy)(*ctx)[47])(ctx,staging,gpu);
    Map map;
    if(((Read)(*ctx)[14])(ctx,staging,0,1,0,&map)<0)
        done(5,"Readback failed.");
    int valid=1;
    for(U y=0;y<16;y++)for(U x=0;x<16;x++){
        unsigned char *p=map.data+y*map.pitch+x*4;
        if(p[0]||p[1]!=255||p[2]!=255||p[3]!=255)valid=0;
    }
    ((Unmap)(*ctx)[15])(ctx,staging,0);
    ((Release)(*view)[2])(view);
    ((Release)(*staging)[2])(staging);
    ((Release)(*gpu)[2])(gpu);
    ((Release)(*ctx)[2])(ctx);
    ((Release)(*device)[2])(device);
    if(!valid)done(6,"Rendered pixels differed from expected RGBA values.");
    done(0,"Passed. This x64 program cleared and read back a 16 x 16 Direct3D 11 texture. Game performance and Steam are separate tests.");
}
