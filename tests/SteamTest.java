import com.winlator.cmod.core.SteamLibrary;
import java.nio.file.*;
import java.util.Map;
public class SteamTest {
 public static void main(String[] args)throws Exception {
    for(String target:new String[]{"game:10","steam","import","probe"}){
        if(!SteamLibrary.directLaunch(target,true,0) || SteamLibrary.directLaunch(target,false,0))
            throw new AssertionError(target);
    }
    for(String target:new String[]{null,"desktop","setup","winecfg","taskmgr","game:0","game:10 -bad"})
        if(SteamLibrary.directLaunch(target,true,1))throw new AssertionError(target);
    if(!SteamLibrary.directLaunch("game:10",false,1) || SteamLibrary.directLaunch("game:10",true,2))
        throw new AssertionError("game override");
    String app="winhandler.exe steam.exe -applaunch 10";
    if(!SteamLibrary.wineCommand(true,"1280x720",app).equals("wine "+app)
       || !SteamLibrary.wineCommand(false,"1280x720",app).equals("wine explorer /desktop=shell,1280x720 "+app))
        throw new AssertionError("launch command");
    String dll="dxgi=n,b;d3d11=n";
    String result=SteamLibrary.skipMenuBuilder(dll);
    if(!result.equals(dll+";winemenubuilder.exe=") || !SteamLibrary.skipMenuBuilder(result).equals(result)
       || !SteamLibrary.skipMenuBuilder("").equals("winemenubuilder.exe="))
        throw new AssertionError("DLL overrides");
    System.out.println("Direct launch, desktop fallback and DLL checks passed");
    Path dir=Files.createTempDirectory("pw-games");
    String sample="\"appid\" \"%s\"\n\"name\" \"Test game\"\n\"StateFlags\" \"%s\"\n";
    String[] ids={"10","20","30","50","60 -bad","4294967296"};
    String[] flags={"4","6","1","4","4","4"};
    for(int i=0;i<ids.length;i++) Files.writeString(dir.resolve("appmanifest_"+(i==3?"40":i==4?"60":ids[i])+".acf"),String.format(sample,ids[i],flags[i]));
    if(!SteamLibrary.scan(dir.toFile()).equals(Map.of("10","Test game","20","Test game")))throw new AssertionError();
    for(Path f:Files.list(dir).toList())Files.delete(f);
    Files.delete(dir);
    System.out.println("6 Steam manifest cases passed");
 }
}
