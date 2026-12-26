import com.winlator.cmod.core.SteamLibrary;
import com.winlator.cmod.core.SaveBackup;
import com.winlator.cmod.core.StartupAttempt;
import com.winlator.cmod.core.WineDrive;
import java.nio.file.*;
import java.util.*;

// Optional long-running regression. The fixtures are synthetic, local and never executed.
public class SteamRecoverySoak {
    static void check(boolean ok, int cycle, String message) {
        if (!ok) throw new AssertionError("Cycle "+cycle+" "+message);
    }
    public static void main(String[] args) throws Exception {
        if(args.length==5 && args[0].equals("child")){
            StartupAttempt attempt=new StartupAttempt("game:"+args[1],"0.1.64-dev",true);
            StartupAttempt.Step stage=StartupAttempt.Step.valueOf(args[2]);
            Path destination=Path.of(args[3]);
            Path temp=destination.resolveSibling("next");
            Files.writeString(temp,attempt.encode(stage));
            System.err.println("err:module:import_dll Library startup"+args[1]+".dll (which is needed by C:/private/Steam.exe) not found");
            System.err.print("err:module:import_dll Library ");
            System.err.flush();
            Files.move(temp,destination,StandardCopyOption.ATOMIC_MOVE);
            Thread.sleep(Integer.parseInt(args[4]));
            System.err.println("library"+args[1]+".dll (which is needed by C:/private/Steam.exe) not found");
            System.exit(7);
        }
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
            long maxStartMs=0,maxExitMs=0;
            for(int cycle=1;cycle<=cycles;cycle++){
                Path home=root.resolve("xuser-"+(cycle%3+1));
                Path c=home.resolve(".wine/drive_c");
                Files.createDirectories(c.resolve("windows"));
                if(cycle>3){
                    Path previous=root.resolve("xuser").toRealPath();
                    Path obstruction=home.resolve(".wine/dosdevices/c:");
                    check(Files.isSymbolicLink(obstruction),cycle,"expected C: link before obstruction");
                    Files.delete(obstruction);
                    Files.writeString(obstruction,"preserve");
                    try{
                        WineDrive.activate(home.toFile(),"xuser");
                        throw new AssertionError("switched to blocked drive");
                    } catch(IllegalStateException expected){
                        check(expected.getMessage().contains("dosdevices/c:"),cycle,"blocked C: not named");
                    }
                    check(Files.isSameFile(previous,root.resolve("xuser"))
                        && Files.readString(obstruction).equals("preserve"),cycle,"failed switch lost data");
                    Files.delete(obstruction);
                    Files.createSymbolicLink(obstruction,Path.of("../missing"));
                }
                WineDrive.activate(home.toFile(),"xuser");
                WineDrive.ensureC(home.toFile());
                check(Files.isSameFile(root.resolve("xuser/.wine/dosdevices/c:"),c),cycle,"active drive");
                Path client=Files.createDirectories(c.resolve("My Games/Steam"));
                Path exe=Files.write(client.resolve("Steam.exe"),SteamTest.fixture(false));
                Files.write(client.resolve("steamui.dll"),SteamTest.library(false));
                Path index=Files.createDirectories(client.resolve("steamapps")).resolve("libraryfolders.vdf");
                Files.writeString(index,"\"path\" \"D:/Library\"\n");
                Path registry=c.resolveSibling("user.reg");
                String values="[Software\\\\Valve\\\\Steam] 12345\n\"SteamPath\"=\"C:/My Games/Steam\"\n"
                    +"\"SteamExe\"=\"D:/unavailable/steam.exe\"\n";
                Files.writeString(registry,values);
                var found=SteamLibrary.searchClients(c.toFile());
                check(found.registered.equals(Set.of("C:\\My Games\\Steam\\Steam.exe"))
                    && Files.readString(registry).equals(values),cycle,"registry selection or modification");
                String selection=switch(cycle%4){
                    case 0 -> "\"C:\\My Games\\Steam\\Steam.exe\"";
                    case 1 -> "c:/MY GAMES/steam";
                    case 2 -> "\"C:/My Games/Steam\"";
                    default -> "C:/My Games/Steam/Steam.exe";
                };
                SteamLibrary.chooseClient(c.toFile(),selection);
                check(SteamLibrary.registryAlternatives(c.toFile()).isEmpty(),cycle,"duplicate registry suggestion");
                check(exe.toFile().equals(SteamLibrary.client(c.toFile()))
                    && SteamLibrary.savedIssue(c.toFile()).isEmpty(),cycle,"reload saved path");
                try {
                    SteamLibrary.chooseClient(c.toFile(),selection+" -extra");
                    throw new AssertionError("accepted launch arguments");
                } catch(java.io.IOException expected) {}
                check(exe.toFile().equals(SteamLibrary.client(c.toFile())),cycle,"rejected edit changed location");
                String generation="setup-"+cycle;
                int windows=StartupAttempt.DRAWN|StartupAttempt.SETUP|StartupAttempt.HELPER;
                check(!StartupAttempt.setupReachedClient(c.toFile(),generation,generation,windows),
                        cycle,"helper completed setup");
                windows|=StartupAttempt.CLIENT;
                check(!StartupAttempt.setupReachedClient(c.toFile(),generation,"older",windows),
                        cycle,"previous setup cleared new reminder");
                check(StartupAttempt.setupReachedClient(c.toFile(),generation,generation,windows),
                        cycle,"healthy setup not recognised");
                String id=Integer.toString(random.nextInt(999999)+1);
                Path manifest=apps.resolve((random.nextBoolean()?"AppManifest_":"appmanifest_")+id+".AcF");
                String body="\"appid\" \""+id+"\"\n\"name\" \"My Game\"\n\"StateFlags\" \"4\"\n\"installdir\" \"My Game\"\n";
                Files.writeString(manifest,body);
                check(SteamLibrary.catalog(c.toFile(),mappings,report).containsKey(id)
                    && report.warning().isEmpty() && SteamLibrary.hasGame(c.toFile(),id,mappings),cycle,"catalog vs shortcut");
                check(SteamLibrary.launch(c.toFile(),"game:"+id).directory.equals(client.toFile()),cycle,"working directory");
                // Alternate the three supported save roots. Move only synthetic fixtures.
                int fixture=(cycle/3)%3;
                String folder=switch(fixture){
                    case 0 -> "Saved Games/Play 東京";
                    case 1 -> "Documents/My Games/Example";
                    default -> "Steam/1234/10/remote";
                };
                Path local=fixture==2?client.resolve("userdata/1234/10/remote")
                    :c.resolve("users/xuser/"+folder);
                Path slot=Files.createDirectories(local.resolve("chapter")).resolve("save.dat");
                byte[] payload=new byte[32768+cycle%1024];
                random.nextBytes(payload);
                Files.write(slot,payload);
                Path document=share.resolve("save.zip");
                SaveBackup.Summary reviewed=SaveBackup.create(c.toFile(),folder,document.toFile());
                check(reviewed.files==1 && reviewed.bytes==payload.length,cycle,"archive totals");
                Path kept=home.resolve("kept");
                Files.move(local,kept);
                Files.move(share,offline);
                try{
                    SaveBackup.restore(c.toFile(),document.toFile(),reviewed);
                    throw new AssertionError("restored without a document");
                }catch(java.io.IOException expected){}
                check(!Files.exists(local),cycle,"offline restore published a folder");
                check(SteamLibrary.catalog(c.toFile(),mappings,report).isEmpty()
                    && report.warning().contains("D:") && !SteamLibrary.hasGame(c.toFile(),id,mappings),cycle,"disconnected");
                if(pause>0) {
                    // Deliver a late error on a real pipe while the drive is offline.
                    var warnings=new java.util.concurrent.LinkedBlockingQueue<String>();
                    String module="library"+id+".dll";
                    Path checkpoint=home.resolve("checkpoint");
                    StartupAttempt.Step step=StartupAttempt.Step.values()[cycle%StartupAttempt.Step.values().length];
                    long before=System.nanoTime();
                    Process child=com.winlator.cmod.core.LaunchMonitor.start(new ProcessBuilder(
                        Path.of(System.getProperty("java.home"),"bin","java").toString(),"-Xmx32m","-cp",
                        System.getProperty("java.class.path"),"SteamRecoverySoak","child",id,
                        step.name(),checkpoint.toString(),Integer.toString(pause)).redirectOutput(ProcessBuilder.Redirect.DISCARD),warnings::add);
                    try {
                        while (!Files.exists(checkpoint) && child.isAlive() && System.nanoTime()-before<30000000000L)
                            Thread.sleep(10);
                        check(Files.exists(checkpoint),cycle,"child did not publish its checkpoint");
                        long ready=System.nanoTime();
                        maxStartMs=Math.max(maxStartMs,(ready-before)/1000000);
                        check(child.waitFor(pause+5000L,java.util.concurrent.TimeUnit.MILLISECONDS),cycle,
                                "child exit timed out after publishing the checkpoint");
                        maxExitMs=Math.max(maxExitMs,(System.nanoTime()-ready)/1000000);
                        check(child.exitValue()==7,cycle,"unexpected child exit "+child.exitValue());
                    } finally {
                        if(child.isAlive())child.destroyForcibly().waitFor();
                    }
                    StartupAttempt recovered=StartupAttempt.interrupted(Files.readString(checkpoint));
                    check(recovered!=null && recovered.step==step && recovered.target.equals("game:"+id)
                            && recovered.diagnostics,cycle,"cross-process checkpoint");
                    Files.delete(checkpoint);
                    String notice=warnings.poll(5,java.util.concurrent.TimeUnit.SECONDS);
                    check(notice!=null && notice.contains(module) && notice.contains("startup"+id+".dll") && !notice.contains("private")
                            && notice.contains("code 7"),cycle,"wrong launch warning");
                    check(!SteamLibrary.hasGame(c.toFile(),id,mappings),cycle,"stale shortcut while offline");
                }
                Files.move(offline,share);
                if(cycle%4==0){
                    Path original=share.resolve("original.zip");
                    Files.move(document,original);
                    Files.writeString(document,"interrupted replacement");
                    try{
                        SaveBackup.restore(c.toFile(),document.toFile(),reviewed);
                        throw new AssertionError("accepted changed backup");
                    }catch(java.io.IOException expected){}
                    check(!Files.exists(local),cycle,"replacement published a folder");
                    Files.move(original,document,StandardCopyOption.REPLACE_EXISTING);
                }
                SaveBackup.restore(c.toFile(),document.toFile(),reviewed);
                check(Arrays.equals(Files.readAllBytes(slot),payload),cycle,"restored content");
                Files.writeString(slot,"new save");
                try{
                    SaveBackup.restore(c.toFile(),document.toFile(),reviewed);
                    throw new AssertionError("overwrote newer progress");
                }catch(java.io.IOException expected){}
                check(Files.readString(slot).equals("new save")
                    && Arrays.equals(Files.readAllBytes(kept.resolve("chapter/save.dat")),payload),cycle,"save isolation");
                Files.delete(kept.resolve("chapter/save.dat"));
                Files.delete(kept.resolve("chapter"));
                Files.delete(kept);
                Files.delete(document);
                Files.writeString(manifest,body.substring(0,random.nextInt(12)));
                check(!SteamLibrary.hasGame(c.toFile(),id,mappings),cycle,"truncated manifest");
                SteamLibrary.catalog(c.toFile(),mappings,report);
                check(report.details().contains(manifest.getFileName().toString()),cycle,"truncated record not named");
                Files.writeString(manifest,body);
                Files.write(exe,new byte[0]);
                check(SteamLibrary.registryAlternatives(c.toFile()).isEmpty(),cycle,"empty client suggested");
                check(SteamLibrary.startupHold(c.toFile(),false)!=null,cycle,"empty client");
                check(!StartupAttempt.setupReachedClient(c.toFile(),generation,generation,windows),
                        cycle,"empty client cleared setup reminder");
                Files.write(exe,SteamTest.fixture(true));
                check(SteamLibrary.startupHold(c.toFile(),false)!=null
                    && SteamLibrary.clientStatus(c.toFile()).contains("32-bit DLL beside 64-bit steam.exe"),
                        cycle,"mismatched update");
                Files.write(client.resolve("steamui.dll"),SteamTest.library(true));
                SteamLibrary.launch(c.toFile(),"game:"+id,false,exe.toAbsolutePath().toString());
                check(SteamLibrary.startupHold(c.toFile(),false)==null,cycle,"client recovery");
                check(SteamLibrary.catalog(c.toFile(),mappings,report).containsKey(id)
                    && report.details().isEmpty(),cycle,"reconnected");
                check(Files.readString(title.resolve("save.dat")).equals("kept"),cycle,"save data");
                Files.delete(manifest);
                if(cycle%100==0 || cycle==cycles)
                    System.out.println("Passed "+cycle+" cycles in "+(System.nanoTime()-start)/1000000000+" s; max ready "+maxStartMs+" ms, max exit "+maxExitMs+" ms");
            }
        } finally {
            try(var paths=Files.walk(root)){
                for(Path path:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}
