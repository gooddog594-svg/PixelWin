import com.winlator.cmod.core.OutputScale;
public class ScaleTest {
 public static void main(String[] args){
  if(!OutputScale.nativeSize(1280,720,1280,720,1f)
     || OutputScale.nativeSize(1280,720,1280,720,1.5f)
     || OutputScale.nativeSize(1600,900,1280,720,1f)
     || OutputScale.nativeSize(1920,1080,1280,720,1f)
     || OutputScale.nativeSize(1280,800,1280,720,1f)
     || OutputScale.nativeSize(0,0,0,0,1f)) throw new AssertionError("Native bypass");
  int[] heights={1080,1080,900,720,720,720,720};
  for(int i=0;i<7;i++){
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
