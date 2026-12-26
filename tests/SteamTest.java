import com.winlator.cmod.core.SteamLibrary;
import java.nio.file.*;
import java.util.Map;
public class SteamTest {
 private static byte[] windowsHeader(boolean dll, boolean x64) {
    java.nio.ByteBuffer data=java.nio.ByteBuffer.allocate(512).order(java.nio.ByteOrder.LITTLE_ENDIAN);
    data.putShort(0,(short)0x5a4d);
    data.putInt(60,128);
    data.putInt(128,0x4550);
    data.putShort(132,(short)(x64 ? 0x8664 : 0x14c));
    data.putShort(134,(short)1);
    data.putShort(148,(short)(x64 ? 240 : 224));
    data.putShort(150,(short)(dll ? 0x2002 : 2));
    data.putShort(152,(short)(x64 ? 0x20b : 0x10b));
    return data.array();
 }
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
    Path test=Files.createTempDirectory("steam-layouts");
    try {
        Path drive=Files.createDirectories(test.resolve("drive_c"));
        Path steam=Files.createDirectories(drive.resolve("Program Files/Steam"));
        Files.writeString(steam.resolve("Steam.exe"),"test");
        Path apps=Files.createDirectories(steam.resolve("SteamApps"));
        Files.writeString(apps.resolve("appmanifest_10.acf"),String.format(sample,"10","4"));
        Path extra=Files.createDirectories(drive.resolve("Games/steamapps"));
        Files.writeString(extra.resolve("appmanifest_20.acf"),String.format(sample,"20","4"));
        Path outside=Files.createDirectories(test.resolve("outside/steamapps"));
        Files.writeString(outside.resolve("appmanifest_30.acf"),String.format(sample,"30","4"));
        Files.createSymbolicLink(drive.resolve("Link"),outside.getParent());
        Files.writeString(apps.resolve("libraryfolders.vdf"),
            "\"path\" \"C:\\\\Games\"\n\"path\" \"C:/../outside\"\n\"path\" \"C:/Link\"\n\"path\" \"C:/Games\"\n");
        if(!SteamLibrary.installed(drive.toFile()).equals(Map.of("10","Test game","20","Test game")))
            throw new AssertionError("secondary library or path confinement");
        if(!SteamLibrary.hasGame(drive.toFile(),"10") || !SteamLibrary.hasGame(drive.toFile(),"20")
           || SteamLibrary.hasGame(drive.toFile(),"30") || SteamLibrary.hasGame(drive.toFile(),"20 -bad"))
            throw new AssertionError("shortcut lookup");
        Files.writeString(apps.resolve("libraryfolders.vdf"),"\"path\" \"c:/gAmEs\"\n");
        Path upper=extra.resolve("AppManifest_20.ACF");
        Files.move(extra.resolve("appmanifest_20.acf"),upper);
        Files.createSymbolicLink(apps.resolve("appmanifest_30.acf"),outside.resolve("appmanifest_30.acf"));
        Files.writeString(apps.resolve("appmanifest_40.acf"),String.format(sample,"40","-1"));
        if(!SteamLibrary.installed(drive.toFile()).equals(Map.of("10","Test game","20","Test game"))
            || !SteamLibrary.hasGame(drive.toFile(),"20") || SteamLibrary.hasGame(drive.toFile(),"30"))
            throw new AssertionError("mixed case, invalid flags or linked manifest");
        Files.delete(upper);
        if(SteamLibrary.hasGame(drive.toFile(),"20"))throw new AssertionError("removed game");
        if(!SteamLibrary.command(drive.toFile(),"game:20").equals("/dir \"C:\\Program Files\\Steam\" \"Steam.exe\" -applaunch 20"))
            throw new AssertionError("Steam command");
        if(!SteamLibrary.command(drive.toFile(),"steam").equals("/dir \"C:\\Program Files\\Steam\" \"Steam.exe\""))
            throw new AssertionError("plain Steam command must not gain safe-mode flags");
        if(!SteamLibrary.command(drive.toFile(),"steam",true).equals(
                "/dir \"C:\\Program Files\\Steam\" \"Steam.exe\" -cef-disable-sandbox -cef-disable-gpu"))
            throw new AssertionError("safe-mode Steam command");
        if(!SteamLibrary.command(drive.toFile(),"game:20",true).equals(
                "/dir \"C:\\Program Files\\Steam\" \"Steam.exe\" -cef-disable-sandbox -cef-disable-gpu -applaunch 20"))
            throw new AssertionError("safe-mode game command");
        try {SteamLibrary.command(drive.toFile(),"game:20 -bad");throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        try {SteamLibrary.command(drive.toFile(),"game:20 -bad",true);throw new AssertionError();}
        catch(IllegalArgumentException expected){}
        if(!SteamLibrary.safeMode("steam",false,true) || !SteamLibrary.safeMode("game:20",false,true)
           || SteamLibrary.safeMode("steam",false,false) || SteamLibrary.safeMode("desktop",false,true)
           || SteamLibrary.safeMode("setup",false,true) || SteamLibrary.safeMode("import",false,true)
           || SteamLibrary.safeMode("game:20 -bad",false,true) || SteamLibrary.safeMode(null,false,true)
           || !SteamLibrary.safeMode("steam",true,false))
            throw new AssertionError("safe-mode preference scope");
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("missing or empty"))throw new AssertionError("missing UI");
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("Steam folder: C:\\Program Files\\Steam"))
            throw new AssertionError("steam folder report: "+SteamLibrary.clientStatus(drive.toFile()));
        Files.writeString(steam.resolve("SteamUI.dll"),"test");
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("present"))throw new AssertionError("present UI");
        String incomplete=SteamLibrary.clientStatus(drive.toFile());
        if(!incomplete.contains("steamclient.dll: missing") || !incomplete.contains("steamwebhelper.exe: missing"))
            throw new AssertionError("incomplete client report: "+incomplete);
        Files.writeString(steam.resolve("steamclient.dll"),"test");
        Path helper=Files.createDirectories(steam.resolve("bin/cef/cef.win64")).resolve("steamwebhelper.exe");
        Files.writeString(helper,"test");
        Path fs=steam.resolve("bin/filesystem_STDIO.dll");
        Files.writeString(fs,"");
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("FileSystem_stdio.dll: empty"))
            throw new AssertionError("empty filesystem module");
        Files.writeString(fs,"test");
        Path stale=Files.createDirectories(drive.resolve("Program Files (x86)/Steam")).resolve("steam.exe");
        Files.writeString(stale,"test");
        String root="C:\\Program Files\\Steam";
        if(!SteamLibrary.client(drive.toFile()).equals(steam.resolve("Steam.exe").toFile())
           || !SteamLibrary.launch(drive.toFile(),"game:20",false).winePath("extra").equals(root+";"+root+"\\bin;extra")
           || !SteamLibrary.launch(drive.toFile(),"steam",false).winePath("").equals(root+";"+root+"\\bin")
           || SteamLibrary.launch(drive.toFile(),"setup",false)!=null
           || SteamLibrary.launch(drive.toFile(),"desktop",false)!=null)
            throw new AssertionError("Steam module search path or client selection");
        var pending=SteamLibrary.launch(drive.toFile(),"steam",false);
        Files.writeString(fs,"");
        if(!pending.command.contains(root) || !pending.winePath("").startsWith(root+";"))
            throw new AssertionError("Steam updater changed an in-flight launch");
        Files.writeString(fs,"test");
        Files.delete(stale);
        if(!SteamLibrary.diagnosticHint("Fatal Error: Could not load module 'bin/FileSystem_stdio.dll'").contains("FileSystem_stdio.dll")
           || !SteamLibrary.diagnosticHint("import_dll Library tier0_s.dll (which is needed by steamui.dll) not found").contains("tier0_s.dll")
           || !SteamLibrary.diagnosticHint("Loaded steamui.dll").startsWith("No known"))
            throw new AssertionError("Steam dependency diagnosis");
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("invalid header"))
            throw new AssertionError("truncated DLL reported as healthy");
        Files.write(steam.resolve("Steam.exe"),windowsHeader(false,false));
        Files.write(steam.resolve("SteamUI.dll"),windowsHeader(true,false));
        Files.write(fs,windowsHeader(true,true));
        String mixed=SteamLibrary.clientStatus(drive.toFile());
        if(!mixed.contains("32/64-bit mismatch") || !mixed.contains("x64 (64-bit)") || !mixed.contains("x86 (32-bit)"))
            throw new AssertionError("architecture mismatch: "+mixed);
        Files.write(fs,windowsHeader(false,false));
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("invalid header"))
            throw new AssertionError("executable accepted as DLL");
        Files.write(fs,windowsHeader(true,false));
        String complete=SteamLibrary.clientStatus(drive.toFile());
        if(complete.contains("invalid header") || complete.contains("mismatch") || !complete.contains("steamclient.dll: present") || !complete.contains("steamwebhelper.exe: present"))
            throw new AssertionError("complete client report: "+complete);
        Files.writeString(steam.resolve("steamclient.dll"),"");
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("steamclient.dll: empty"))
            throw new AssertionError("empty client dll report");
        Files.writeString(steam.resolve("steamclient.dll"),"test");
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("Steam package folder: empty or missing"))
            throw new AssertionError("package folder report");
        Path pkg=Files.createDirectories(steam.resolve("package"));
        Files.writeString(pkg.resolve("steam_client_win64.manifest"),"test");
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("Steam package folder: 1 file"))
            throw new AssertionError("package folder count");
        if(!SteamLibrary.steamSession("steam") || !SteamLibrary.steamSession("setup") || !SteamLibrary.steamSession("game:20")
            || SteamLibrary.steamSession("desktop") || SteamLibrary.steamSession("game:20 -bad"))throw new AssertionError("service selection");
        for(String folder:new String[]{"SteamLibrary/Steam","Games/Steam","Steam","Program Files (x86)/Steam"}){
            Files.delete(SteamLibrary.client(drive.toFile()).toPath());
            Path exe=Files.createDirectories(drive.resolve(folder)).resolve("steam.exe");
            Files.writeString(exe,"test");
            if(!SteamLibrary.client(drive.toFile()).equals(exe.toFile()))throw new AssertionError(folder);
        }
        System.out.println("Five client layouts, extra library, traversal, symlink and launch checks passed");
        if(!SteamLibrary.diagnosticHint("").startsWith("No Wine output")
           || !SteamLibrary.diagnosticHint("Failed to load steamui.dll").startsWith("SteamUI failed")
           || !SteamLibrary.diagnosticHint("err:module:import_dll Library tier0_s.dll (which is needed by L\"C:/Users/secret/steam.exe\") not found").contains("tier0_s.dll")
           || SteamLibrary.diagnosticHint("err:module:import_dll Library tier0_s.dll (which is needed by L\"C:/Users/secret/steam.exe\") not found").contains("secret")
           || !SteamLibrary.diagnosticHint("wine: failed to open steam.exe: c0000135").contains("c0000135")
           || !SteamLibrary.diagnosticHint("steamwebhelper.exe crashed").contains("browser helper")
           || !SteamLibrary.diagnosticHint("fixme:thing unrelated").startsWith("No known"))
            throw new AssertionError("diagnostic hint");
        String dependencyLog="import_dll Library optional.dll not found\n"+
            "err:module:import_dll Library tier0_s.dll (which is needed by L\"C:/private/bin/FileSystem_stdio.dll\") not found\n"+
            "import_dll Library noise.dll not found\nFailed to load steamui.dll";
        String hint=SteamLibrary.diagnosticHint(dependencyLog);
        if(!hint.contains("tier0_s.dll required by FileSystem_stdio.dll") || hint.contains("private")
            || !SteamLibrary.diagnosticHint("Loaded steamwebhelper.exe").startsWith("No known")
            || !SteamLibrary.diagnosticHint("Loaded FileSystem_stdio.dll\nCould not load module 'other.dll'").startsWith("No known")
            || !SteamLibrary.diagnosticHint("status C000007B").contains("32/64")
            || !SteamLibrary.diagnosticHint("status C0000139").contains("entry point"))
            throw new AssertionError("Wine failure classification: "+hint);
        System.out.println("Wine log diagnostic hints passed");
    } finally {
        try(var paths=Files.walk(test)){
            for(Path p:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.delete(p);
        }
    }

    System.out.println("6 Steam manifest cases passed");
 }
}
