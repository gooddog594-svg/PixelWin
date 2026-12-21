import com.winlator.cmod.core.WineLog;
import java.nio.file.Files;
import java.io.File;

public class WineLogTest {
    public static void main(String[] args) throws Exception {
        File dir=Files.createTempDirectory("wine-log").toFile();
        File one=WineLog.file(dir,1), two=WineLog.file(dir,2);
        try {
            try(WineLog log=new WineLog(two)){log.append("other environment");}
            try(WineLog log=new WineLog(one)){
                for(int i=0;i<500;i++)log.append("€".repeat(400));
                log.append("missing steamui.dll");
                String text=WineLog.tail(one);
                if(!text.endsWith("missing steamui.dll\n") || text.contains("�") || text.length()<21000)
                    throw new AssertionError("lost log tail");
            }
            if(dir.listFiles().length!=3 || !WineLog.tail(two).equals("other environment\n"))
                throw new AssertionError("rotation or isolation");
            try(WineLog log=new WineLog(one)){log.append("new launch");}
            if(!WineLog.tail(one).equals("new launch\n"))throw new AssertionError("stale data");
            System.out.println("Rotation, UTF-8, environment isolation and new launch passed");
        } finally {
            for(File file:dir.listFiles())Files.delete(file.toPath());
            Files.delete(dir.toPath());
        }
    }
}
