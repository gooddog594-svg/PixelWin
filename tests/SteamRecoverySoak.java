import com.winlator.cmod.core.SteamLibrary;
import com.winlator.cmod.core.WineDrive;
import java.nio.file.*;
import java.util.*;

// Optional long-running regression. The fixtures are synthetic, local and never executed.
public class SteamRecoverySoak {
    static void check(boolean ok, int cycle, String message) {
        if (!ok) throw new AssertionError("Cycle "+cycle+" "+message);
    }
    public static void main(String[] args) throws Exception {
        int cycles=args.length>0?Integer.parseInt(args[0]):30;
        int pause=args.length>1?Integer.parseInt(args[1]):0;
        Path root=Files.createTempDirectory("PixelWin café 東京 ");
        long start=System.nanoTime();
        try {
            Path share=Files.createDirectory(root.resolve("Shared"));
            Path offline=root.resolve("Disconnected");
            Path apps=Files.createDirectories(share.resolve("Library/SteamApps"));
            Path title=Files.createDirectories(apps.resolve("Common/My Game"));
            Files.writeString(title.resolve("save.dat"),"kept");
            var mappings=List.<String[]>of(new String[]{"D",share.toString()});
            var report=new SteamLibrary.LibraryReport();
            Random random=new Random(4381);
            for(int cycle=1;cycle<=cycles;cycle++){
                Path home=root.resolve("xuser-"+(cycle%3+1));
                Path c=home.resolve(".wine/drive_c");
                Files.createDirectories(c.resolve("windows"));
                WineDrive.activate(home.toFile(),"xuser");
                WineDrive.ensureC(home.toFile());
                check(Files.isSameFile(root.resolve("xuser/.wine/dosdevices/c:"),c),cycle,"active drive");
                Path client=Files.createDirectories(c.resolve("My Games/Steam"));
                Path exe=Files.write(client.resolve("Steam.exe"),SteamTest.fixture(false));
                Files.write(client.resolve("steamui.dll"),SteamTest.library(false));
                Path index=Files.createDirectories(client.resolve("steamapps")).resolve("libraryfolders.vdf");
                Files.writeString(index,"\"path\" \"D:/Library\"\n");
                SteamLibrary.chooseClient(c.toFile(),"C:/My Games/Steam");
                String id=Integer.toString(random.nextInt(999999)+1);
                Path manifest=apps.resolve((random.nextBoolean()?"AppManifest_":"appmanifest_")+id+".AcF");
                String body="\"appid\" \""+id+"\"\n\"name\" \"My Game\"\n\"StateFlags\" \"4\"\n\"installdir\" \"My Game\"\n";
                Files.writeString(manifest,body);
                check(SteamLibrary.catalog(c.toFile(),mappings,report).containsKey(id)
                    && report.warning().isEmpty() && SteamLibrary.hasGame(c.toFile(),id,mappings),cycle,"catalog vs shortcut");
                check(SteamLibrary.launch(c.toFile(),"game:"+id).directory.equals(client.toFile()),cycle,"working directory");
                Files.move(share,offline);
                check(SteamLibrary.catalog(c.toFile(),mappings,report).isEmpty()
                    && report.warning().contains("D:") && !SteamLibrary.hasGame(c.toFile(),id,mappings),cycle,"disconnected");
                if(pause>0) {
                    Thread.sleep(pause);
                    check(!SteamLibrary.hasGame(c.toFile(),id,mappings),cycle,"stale shortcut while offline");
                }
                Files.move(offline,share);
                Files.writeString(manifest,body.substring(0,random.nextInt(12)));
                check(!SteamLibrary.hasGame(c.toFile(),id,mappings),cycle,"truncated manifest");
                Files.writeString(manifest,body);
                Files.write(exe,new byte[0]);
                check(SteamLibrary.startupHold(c.toFile(),false)!=null,cycle,"empty client");
                Files.write(exe,SteamTest.fixture(true));
                SteamLibrary.launch(c.toFile(),"game:"+id,false,exe.toAbsolutePath().toString());
                check(SteamLibrary.startupHold(c.toFile(),false)==null,cycle,"client recovery");
                check(SteamLibrary.catalog(c.toFile(),mappings,report).containsKey(id)
                    && report.details().isEmpty(),cycle,"reconnected");
                check(Files.readString(title.resolve("save.dat")).equals("kept"),cycle,"save data");
                Files.delete(manifest);
                if(cycle%100==0 || cycle==cycles)
                    System.out.println("Passed "+cycle+" cycles in "+(System.nanoTime()-start)/1000000000+" s");
            }
        } finally {
            try(var paths=Files.walk(root)){
                for(Path path:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}
