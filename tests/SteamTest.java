import com.winlator.cmod.core.SteamLibrary;
import java.nio.file.*;
import java.util.Map;
public class SteamTest {
 public static void main(String[] args)throws Exception {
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
