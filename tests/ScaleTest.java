import com.winlator.cmod.core.OutputScale;
public class ScaleTest {
 public static void main(String[] args){
  if(!OutputScale.nativeSize(1280,720,1280,720,1f)
     || OutputScale.nativeSize(1280,720,1280,720,1.5f)
     || OutputScale.nativeSize(1600,900,1280,720,1f)
     || OutputScale.nativeSize(1920,1080,1280,720,1f)
     || OutputScale.nativeSize(1280,800,1280,720,1f)
     || OutputScale.nativeSize(0,0,0,0,1f)) throw new AssertionError("Native bypass");
  int[] caps={30,40,60,0,50,20,45,80,90,120};
  for(int i=0;i<caps.length;i++){
   String expected="version=2,framerate="+caps[i]+",async=1";
   if(!expected.equals(OutputScale.withCap("version=2,framerate=40,async=1",i)))
    throw new AssertionError("profile "+i);
  }
  if(!"version=2,framerate=50".equals(OutputScale.withCap("version=2",4))
     || !"framerate=50,async=1".equals(OutputScale.withCap("framerate=0,async=1",4)))
    throw new AssertionError("50 FPS profile");
  String[] sizes={"960x540","1024x576","1152x648","1280x720"};
  for(int i=0;i<sizes.length;i++)
   if(!sizes[i].equals(OutputScale.gameSize("global",i+1)))throw new AssertionError("resolution");
  for(int fallback:new int[]{-1,0,5})
   if(!"global".equals(OutputScale.gameSize("global",fallback)))throw new AssertionError("inheritance");
  for(int fps:new int[]{0,20,30,40,50,60,120}){
    String config="version=2,framerate="+fps+",async=1";
    String expected="version=2,framerate="+(fps>0 && fps<=30?fps:30)+",async=1";
    if(!expected.equals(OutputScale.batteryCap(config))) throw new AssertionError("battery cap "+fps);
  }
  if(!"version=2,framerate=30".equals(OutputScale.batteryCap("version=2"))
    || OutputScale.sessionBrightness(0)!=-1f || OutputScale.sessionBrightness(1)!=0.25f
    || OutputScale.sessionBrightness(2)!=0.4f || OutputScale.sessionBrightness(3)!=0.6f
    || OutputScale.sessionBrightness(4)!=0.8f || OutputScale.sessionBrightness(99)!=-1f)
      throw new AssertionError("phone settings");
  System.out.println("Ten DXVK caps, four render sizes, battery cap and session brightness checks passed");
  for(boolean global:new boolean[]{true,false}){
   for(int choice=-1;choice<=3;choice++){
    boolean expected=choice==1?true:choice==2?false:global;
    if(OutputScale.gameToggle(global,choice)!=expected)throw new AssertionError("toggle override");
   }
  }
  for(int global:new int[]{720,900,1080}){
   int[] limits={global,720,900,1080,global};
   for(int i=0;i<limits.length;i++)
    if(OutputScale.gameCeiling(global,i)!=limits[i])throw new AssertionError("output override");
  }
  System.out.println("25 per-game override and inheritance checks passed");
  int[] heights={1080,1080,900,720,720,720,720};
  for(int i=0;i<7;i++){
   for(int ceiling:new int[]{720,900,1080,0,9999}){
    int limit=(ceiling==720 || ceiling==900)?ceiling:1080;
    if(9*OutputScale.limitedUnit(i,ceiling)!=Math.min(limit,heights[i]))
     throw new AssertionError("thermal ceiling");
   }
   int u=OutputScale.outputUnit(i);
   if(9*u!=heights[i]||16*u<1280)throw new AssertionError();
  }
  if(OutputScale.fitUnit(2400,1080)!=120)throw new AssertionError();
  for(int w=320;w<=4096;w+=8)for(int h=240;h<=2400;h+=8){
   int u=OutputScale.fitUnit(w,h);
   if(u<=0||16*u>w||9*u>h||(w-16*u>=16&&h-9*u>=9))throw new AssertionError();
  }
  System.out.println("128183 aspect fits and seven thermal outputs passed");
 }
}
