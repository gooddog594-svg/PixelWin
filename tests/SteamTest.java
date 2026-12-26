import com.winlator.cmod.core.SteamLibrary;
import java.nio.file.*;
import java.util.Map;
public class SteamTest {
    // Synthetic PE headers and one section, with no executable code.
    static byte[] fixture(boolean x64) {
        var data=java.nio.ByteBuffer.allocate(1024).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int optional=x64?240:224;
        data.putShort(0,(short)0x5a4d).putInt(60,128).putInt(128,0x4550);
        data.putShort(132,(short)(x64?0x8664:0x14c)).putShort(134,(short)1);
        data.putShort(148,(short)optional).putShort(150,(short)2).putShort(152,(short)(x64?0x20b:0x10b));
        data.putInt(152+optional+16,512).putInt(152+optional+20,512);
        return data.array();
    }
 static byte[] library(boolean x64){
    byte[] bytes=fixture(x64);
    bytes[151]=32;
    return bytes;
 }
 public static void main(String[] args)throws Exception {
    for(String target:new String[]{null,"import","probe","game:0","game:10 -bad","game:4294967296","winecfg"})
        if(SteamLibrary.retryLabel(target)!=null)throw new AssertionError("unexpected retry "+target);
    for(String target:new String[]{"desktop","setup","steam","game:10","game:4294967295"})
        if(SteamLibrary.retryLabel(target)==null || !SteamLibrary.startupReport(target,"stage","failure",true)
            .startsWith(SteamLibrary.retryLabel(target)+" · Diagnostic launch"))throw new AssertionError(target);
    System.out.println("Desktop, verified setup, Steam and valid game retry labels passed");
    for(String target:new String[]{"game:10","steam","import","probe"}){
        if(!SteamLibrary.directLaunch(target,true,0) || SteamLibrary.directLaunch(target,false,0))
            throw new AssertionError(target);
    }
    for(String target:new String[]{null,"desktop","setup","winecfg","taskmgr","game:0","game:10 -bad"})
        if(SteamLibrary.directLaunch(target,true,1))throw new AssertionError(target);
    if(!SteamLibrary.directLaunch("game:10",false,1) || SteamLibrary.directLaunch("game:10",true,2))
        throw new AssertionError("game override");
    Map<String,String> catalog=new java.util.LinkedHashMap<>();
    catalog.put("10","Alpha");
    catalog.put("20","Portal");
    catalog.put("30","Portal");
    var stars=java.util.Set.of("30","999");
    if(!SteamLibrary.filterGames(catalog,stars,"",false).equals(java.util.List.of("30","10","20"))
        || !SteamLibrary.filterGames(catalog,stars,"  ORTa ",false).equals(java.util.List.of("30","20"))
        || !SteamLibrary.filterGames(catalog,stars,"20",false).equals(java.util.List.of("20"))
        || !SteamLibrary.filterGames(catalog,stars,"",true).equals(java.util.List.of("30"))
        || !SteamLibrary.filterGames(catalog,stars,"Alpha",true).isEmpty())
        throw new AssertionError("Steam search and favourite ordering");
    String savedWarning=SteamLibrary.startupReport("game:10","Preparing audio","Exit code 17",true);
    if(!savedWarning.equals("Steam game 10 · Diagnostic launch\nPreparing audio\n\nExit code 17"))
        throw new AssertionError(savedWarning);
    String bounded=SteamLibrary.startupReport("game:bad-input","Starting","x".repeat(5000),false);
    if(bounded.contains("bad-input") || bounded.length()>2100 || !bounded.endsWith("…"))
        throw new AssertionError("startup warning bounds");
    System.out.println("Startup warning labels, stage, exit code and length checks passed");
    String wineError="0024:err:module:import_dll Library Example.dll (which is needed by L\"C:\\\\Users\\\\private\\\\Steam.exe\") not found";
    String wineSummary=SteamLibrary.diagnosticHint("Failed to load steamui.dll\n"+wineError+"\n"+wineError+
        "\nwine: failed to open \"C:\\private\\Game.exe\": c0000135");
    if(!wineSummary.contains("needed by Steam.exe") || !wineSummary.contains("Game.exe · a required DLL")
        || wineSummary.contains("private") || wineSummary.indexOf("Example.dll")!=wineSummary.lastIndexOf("Example.dll"))
        throw new AssertionError(wineSummary);
    String boot=SteamLibrary.diagnosticHint(
        "wine: could not load kernel32.dll, status c0000135\n"+
        "00ac:err:module:loader_init Importing dlls for L\"C:\\\\private\\\\Steam.exe\" failed, status c0000142\n"+
        "wine: failed to open 'C:\\private\\SteamSetup.exe': 0xC0000022\n"+
        "wine: could not load \"C:\\private\\steamui.dll\", status c0000139");
    if(!boot.contains("kernel32.dll") || !boot.contains("Steam.exe · DLL initialization failed")
        || !boot.contains("SteamSetup.exe · access denied") || !boot.contains("steamui.dll · required entry point missing")
        || boot.contains("private"))throw new AssertionError(boot);
    System.out.println("Wine loader, setup permission and DLL entry point summaries passed");
    String quotedModules=SteamLibrary.diagnosticHint("err:module:import_dll Library L\"C:\\private\\Game Helper.dll\" "
        +"(which is needed by L\"Steam.exe\") not found\n"
        +"err:module:import_dll Library '/private/another.dll' not found\n"
        +"wine: failed to open L\"C:\\private\\App.exe\": c000003a");
    if(!quotedModules.contains("Missing Game Helper.dll · needed by Steam.exe")
        || !quotedModules.contains("Missing another.dll") || !quotedModules.contains("App.exe · path not found")
        || quotedModules.contains("private"))throw new AssertionError(quotedModules);
    String unnamed="ShellExecuteEx failed: File not found.";
    if(!SteamLibrary.diagnosticHint(unnamed).contains("shell did not name it")
        || !SteamLibrary.diagnosticHint("ShellExecute failed: The system cannot find the path specified.").contains("find a path")
        || !SteamLibrary.launchFileHint("Readme file not found").isEmpty()
        || !SteamLibrary.diagnosticHint(unnamed+"\n"+wineError).contains("Example.dll")
        || SteamLibrary.diagnosticHint(wineError+"\n"+unnamed).contains("shell did not name it"))
        throw new AssertionError("shell failure priority");
    System.out.println("Quoted DLL paths, unnamed shell failures and named error priority passed");
    StringBuilder repeated=new StringBuilder();
    for(int n=0;n<9;n++)repeated.append("err:module:import_dll Library file"+n+".dll not found\n");
    String recent=SteamLibrary.diagnosticHint(repeated.toString());
    if(recent.contains("file3.dll") || !recent.contains("file4.dll") || recent.indexOf("file8.dll")>recent.indexOf("file4.dll"))
        throw new AssertionError(recent);
    for(String code:new String[]{"c0000034","c000003a","c000007b"})
        if(!SteamLibrary.diagnosticHint("wine: failed to open \"C:\\game.exe\": 0x"+code).contains(code))
            throw new AssertionError(code);
    System.out.println("Wine error summaries, module names, duplicate suppression and path removal passed");
    String[] logs={"", "No space left on device", "Failed to load SteamUI.dll",
        "001:err:module:import_dll Library missing", "VK_ERROR_INITIALIZATION_FAILED", "Steam started"};
    String[] hints={"No output","Storage","Steam reported","Wine reported","A Vulkan","No recognised"};
    for(int i=0;i<logs.length;i++){
        String hint=SteamLibrary.diagnosticHint(logs[i]);
        if(!hint.startsWith(hints[i]))throw new AssertionError(hint);
    }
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
        Path deepRoot=Files.createDirectory(test.resolve("deep"));
        Path levels=Files.createDirectories(deepRoot.resolve("x/".repeat(31)+"My Games"));
        Path deepExe=Files.write(levels.resolve("Steam.exe"),fixture(false));
        String quoted="\"C:\\"+"x\\".repeat(31)+"My Games\"";
        SteamLibrary.chooseClient(deepRoot.toFile(),quoted);
        if(!deepExe.toFile().equals(SteamLibrary.client(deepRoot.toFile()))
                || !SteamLibrary.savedIssue(deepRoot.toFile()).isEmpty())
            throw new AssertionError("32nd folder could not reload");
        Files.write(Files.createDirectory(levels.resolve("beyond")).resolve("Steam.exe"),fixture(false));
        for(String bad:new String[]{"C:/"+"x/".repeat(31)+"My Games/beyond",quoted+" -extra", "\"\"",quoted.substring(1)}){
            try{SteamLibrary.chooseClient(deepRoot.toFile(),bad);throw new AssertionError("bad selection "+bad);}
            catch(java.io.IOException expected){}
            if(!deepExe.toFile().equals(SteamLibrary.client(deepRoot.toFile())))
                throw new AssertionError("invalid selection replaced saved location");
        }
        System.out.println("Quoted Steam folder, depth boundary and rejected arguments passed");
        Path drive=Files.createDirectories(test.resolve("drive_c"));
        Path steam=Files.createDirectories(drive.resolve("Program Files/Steam"));
        if(SteamLibrary.startupHold(drive.toFile(),false)==null)throw new AssertionError("absent client");
        Files.createFile(steam.resolve("Steam.exe"));
        String absent=SteamLibrary.fileReport(drive.toFile());
        if(!SteamLibrary.location(drive.toFile()).contains("C:\\Program Files\\Steam\\steam.exe · empty"))
            throw new AssertionError("launcher did not name empty client");
        if(!absent.contains("C:\\Program Files\\Steam\\steam.exe — empty") || !absent.contains("C:\\Steam\\steam.exe — missing"))
            throw new AssertionError(absent);
        String hint=SteamLibrary.diagnosticHint("err:module:import_dll Library ABC.dll (which is needed by /private/example) not found");
        if(!hint.contains("ABC.dll") || hint.contains("private"))throw new AssertionError(hint);
        Path damaged=steam.resolve("Steam.exe");
        byte[] badOffset=fixture(false);
        badOffset[63]=(byte)0xff;
        byte[] badMachine=fixture(false);
        badMachine[132]=0x64;
        badMachine[133]=(byte)0xaa;
        Files.write(damaged,badMachine);
        if(!SteamLibrary.location(drive.toFile()).contains("unsupported CPU type"))
            throw new AssertionError("unsupported client machine");
        byte[] mixedHeader=fixture(false);
        mixedHeader[132]=0x64;
        mixedHeader[133]=(byte)0x86;
        Files.write(damaged,mixedHeader);
        if(!SteamLibrary.location(drive.toFile()).contains("inconsistent 32-bit and 64-bit headers"))
            throw new AssertionError("mixed headers");
        byte[] dllImage=fixture(true);
        dllImage[151]=32;
        for(byte[] invalidImage:new byte[][]{"broken".getBytes(),new byte[128],badOffset,badMachine,mixedHeader,dllImage,java.util.Arrays.copyOf(fixture(true),900)}){
            Files.write(damaged,invalidImage);
            if(SteamLibrary.client(drive.toFile())!=null)throw new AssertionError("invalid client");
            try{SteamLibrary.chooseClient(drive.toFile(),"C:/Program Files/Steam");throw new AssertionError("invalid selection");}
            catch(java.io.IOException expected){}
        }
        if(!SteamLibrary.searchClients(drive.toFile()).details().contains("incomplete executable data")
            || !SteamLibrary.fileReport(drive.toFile()).contains("incomplete executable data"))throw new AssertionError("damage report");
        System.out.println("Invalid, truncated and DLL images rejected");
        Files.write(damaged,fixture(false));
        Path updater=Files.createDirectories(steam.resolve("Logs")).resolve("Bootstrap_Log.txt");
        Files.writeString(updater,"disk full\nStartup - Updater built today\nprivate-user failed to download\n");
        long modified=Files.getLastModifiedTime(updater).toMillis();
        String older=SteamLibrary.updateReport(drive.toFile(),modified+10000);
        if(!older.contains("predates") || !older.contains("Earlier result") || older.contains("private-user"))
            throw new AssertionError(older);
        if(SteamLibrary.updateReport(drive.toFile(),modified+500).contains("predates"))
            throw new AssertionError("timestamp precision");
        Path packages=Files.createDirectories(steam.resolve("Package"));
        Files.writeString(packages.resolve("personal-account"),"abc");
        Files.createSymbolicLink(packages.resolve("linked"),updater);
        String packageStats=SteamLibrary.packageSummary(drive.toFile());
        if(!packageStats.contains("1 file · under 1 MB") || packageStats.contains("personal"))throw new AssertionError(packageStats);
        Files.delete(packages.resolve("linked"));
        Files.delete(packages.resolve("personal-account"));
        Files.delete(packages);
        Files.createSymbolicLink(packages,updater.getParent());
        if(!SteamLibrary.packageSummary(drive.toFile()).contains("skipped"))throw new AssertionError("linked packages");
        Files.delete(packages);
        System.out.println("Updater timing, package counts, symlink and privacy checks passed");
        String update=SteamLibrary.updateReport(drive.toFile());
        if(!update.contains("download error") || update.contains("private-user"))throw new AssertionError(update);
        Files.writeString(updater,"Verification complete\n",StandardOpenOption.APPEND);
        if(!SteamLibrary.updateReport(drive.toFile()).contains("step completed"))throw new AssertionError("retry");
        Files.writeString(updater,"Startup - Updater built today\n",StandardOpenOption.APPEND);
        if(!SteamLibrary.updateReport(drive.toFile()).contains("No recognised"))throw new AssertionError("stale update");
        Files.writeString(updater,"disk full\n"+"x".repeat(70000)+"\nPermission denied");
        if(!SteamLibrary.updateReport(drive.toFile()).contains("File access"))throw new AssertionError("tail");
        Files.delete(updater);
        Files.createSymbolicLink(updater,damaged);
        if(!SteamLibrary.updateReport(drive.toFile()).contains("No local"))throw new AssertionError("linked log");
        System.out.println("Updater log recovery, privacy, session and link checks passed");
        if(SteamLibrary.startupHold(drive.toFile(),false)==null)throw new AssertionError("absent UI");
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
        Path shared=Files.createDirectories(test.resolve("Shared Games"));
        Path mappedApps=Files.createDirectories(shared.resolve("Library/SteamApps"));
        Files.writeString(mappedApps.resolve("appmanifest_40.acf"),String.format(sample,"40","4"));
        Files.createSymbolicLink(mappedApps.resolve("appmanifest_30.acf"),outside.resolve("appmanifest_30.acf"));
        Files.createSymbolicLink(shared.resolve("escape"),outside.getParent());
        Files.writeString(apps.resolve("libraryfolders.vdf"),
            "\"path\" \"d:\\\\library\"\n\"path\" \"D:/escape\"\n\"path\" \"D:/../outside\"\n\"path\" \"Z:/outside\"\n",StandardOpenOption.APPEND);
        var mappings=java.util.List.<String[]>of(new String[]{"D",shared.toString()},new String[]{"Z",test.toString()});
        if(!SteamLibrary.installed(drive.toFile(),mappings).keySet().equals(java.util.Set.of("10","20","40"))
            || !SteamLibrary.hasGame(drive.toFile(),"40",mappings) || SteamLibrary.hasGame(drive.toFile(),"30",mappings)
            || SteamLibrary.hasGame(drive.toFile(),"40"))throw new AssertionError("drive mapping");
        var drives=new SteamLibrary.LibraryReport();
        Files.writeString(mappedApps.resolve("appmanifest_10.acf"),String.format(sample,"10","4"));
        SteamLibrary.catalog(drive.toFile(),mappings,drives);
        if(!drives.driveOf("40").equals("D:") || !drives.driveOf("10").equals("C:") || !drives.warning().isEmpty())
            throw new AssertionError("drive labels "+drives.warning());
        Path manifest=mappedApps.resolve("appmanifest_40.acf");
        Files.writeString(manifest,String.format(sample,"40","4")+"\"installdir\" \"My Game\"\n");
        if(SteamLibrary.catalog(drive.toFile(),mappings,drives).containsKey("40") ||
           !drives.warning().contains("D: · Test game") || SteamLibrary.hasGame(drive.toFile(),"40",mappings))
            throw new AssertionError("missing folder");
        Path second=mappedApps.resolve("appmanifest_50.acf");
        Files.writeString(second,String.format(sample,"50","4")+"\"installdir\" \"Second Game\"\n");
        SteamLibrary.catalog(drive.toFile(),mappings,drives);
        String issues=drives.details();
        if(!issues.contains("App ID 40") || !issues.contains("App ID 50") ||
            !issues.contains("D:\\Library\\SteamApps\\common\\My Game") || !issues.contains("Second Game") ||
            issues.contains(test.toString()))throw new AssertionError(issues);
        String gameIssue=SteamLibrary.gameIssue(drive.toFile(),"40",mappings);
        if(!gameIssue.contains("D:\\Library\\SteamApps\\common\\My Game") || gameIssue.contains("Second Game")
            || gameIssue.contains(test.toString()))throw new AssertionError(gameIssue);
        Files.writeString(second,"");
        if(!SteamLibrary.gameIssue(drive.toFile(),"50",mappings).contains("appmanifest_50.acf — empty"))
            throw new AssertionError("empty manifest issue");
        Files.writeString(second,String.format(sample,"50","4")+"\"installdir\" \"bad\0dir\"\n");
        Files.writeString(apps.resolve("libraryfolders.vdf"),"\"path\" \"D:/bad\0path\"\n",StandardOpenOption.APPEND);
        if(!SteamLibrary.catalog(drive.toFile(),mappings,drives).containsKey("10")
            || !drives.details().contains("appmanifest_50.acf — invalid game folder name")
            || !SteamLibrary.gameIssue(drive.toFile(),"50",mappings).contains("invalid game folder name"))
            throw new AssertionError("corrupt folder hid unrelated games "+drives.details());
        Files.write(second,new byte[]{(byte)0xff,(byte)0xfe});
        if(!SteamLibrary.gameIssue(drive.toFile(),"50",mappings).contains("unreadable or invalid file"))
            throw new AssertionError("invalid UTF-8");
        Files.writeString(second,"\uFEFF"+String.format(sample,"50","4"));
        if(!SteamLibrary.hasGame(drive.toFile(),"50",mappings))throw new AssertionError("byte order mark");
        Files.writeString(second,String.format(sample,"50","1"));
        if(!SteamLibrary.gameIssue(drive.toFile(),"50",mappings).contains("not marked this game installed"))
            throw new AssertionError("uninstalled game");
        Files.writeString(second,String.format(sample,"50","-1"));
        if(SteamLibrary.hasGame(drive.toFile(),"50",mappings))throw new AssertionError("negative state");
        Files.delete(second);
        System.out.println("Damaged records isolated, invalid states rejected and UTF-8 BOM recognised");
        if(!SteamLibrary.gameIssue(drive.toFile(),"50",mappings).contains("No usable appmanifest_50.acf"))
            throw new AssertionError("absent manifest issue");
        Files.createDirectories(mappedApps.resolve("Common/my game"));
        if(!SteamLibrary.catalog(drive.toFile(),mappings,drives).containsKey("40") || !drives.warning().isEmpty())
            throw new AssertionError("restored folder");
        if(!drives.details().isEmpty())throw new AssertionError("stale details");
        Files.writeString(manifest,String.format(sample,"40","4")+"\"installdir\" \"..\"\n");
        if(SteamLibrary.hasGame(drive.toFile(),"40",mappings))throw new AssertionError("invalid directory");
        Files.writeString(manifest,String.format(sample,"40","4")+"\"installdir\" \"My Game\"\n");
        Path upper=Files.move(manifest,mappedApps.resolve("AppManifest_40.ACF"));
        if(!SteamLibrary.hasGame(drive.toFile(),"40",mappings) ||
            !SteamLibrary.catalog(drive.toFile(),mappings,drives).containsKey("40"))throw new AssertionError("mixed case manifest");
        Path duplicate=Files.copy(upper,mappedApps.resolve("APPMANIFEST_40.ACF"));
        if(SteamLibrary.hasGame(drive.toFile(),"40",mappings) ||
            SteamLibrary.catalog(drive.toFile(),mappings,drives).containsKey("40"))throw new AssertionError("ambiguous manifest");
        Files.delete(duplicate);
        Files.move(upper,manifest);
        Path gameLink=mappedApps.resolve("Common/my game");
        Files.delete(gameLink);
        Files.createSymbolicLink(gameLink,outside);
        if(SteamLibrary.hasGame(drive.toFile(),"40",mappings))throw new AssertionError("linked game folder");
        Files.delete(gameLink);
        Files.createDirectory(gameLink);
        System.out.println("Mixed-case manifests, ambiguous names, linked and restored folders passed");
        Files.writeString(manifest,String.format(sample,"40","4"));
        if(!SteamLibrary.gameIssue(drive.toFile(),"40",mappings).isEmpty())throw new AssertionError("restored game issue");
        Files.move(shared,test.resolve("disconnected"));
        if(!SteamLibrary.gameIssue(drive.toFile(),"40",mappings).contains("Unavailable libraries · D:"))
            throw new AssertionError("drive label missing");
        System.out.println("Shortcut diagnostics for missing manifests, empty files, missing folders and disconnected drives passed");
        SteamLibrary.catalog(drive.toFile(),mappings,drives);
        if(!drives.driveOf("40").isEmpty() || !drives.warning().contains("D:") || drives.warning().contains("Z:"))
            throw new AssertionError("stale drive report");
        System.out.println("Drive labels, duplicate games and disconnected library warnings passed");
        if(SteamLibrary.hasGame(drive.toFile(),"40",mappings) || !SteamLibrary.hasGame(drive.toFile(),"20",mappings))
            throw new AssertionError("disconnected drive");
        System.out.println("Mapped Steam library, shortcut, link confinement and drive disconnect passed");
        Files.delete(extra.resolve("appmanifest_20.acf"));
        if(SteamLibrary.hasGame(drive.toFile(),"20"))throw new AssertionError("removed game");
        if(!SteamLibrary.command(drive.toFile(),"game:20").equals("C:\\Program\\ Files\\Steam\\Steam.exe -applaunch 20"))
            throw new AssertionError("Steam command");
        if(!SteamLibrary.command(drive.toFile(),"steam").equals("C:\\Program\\ Files\\Steam\\Steam.exe"))
            throw new AssertionError("plain Steam command must not gain safe-mode flags");
        if(!SteamLibrary.command(drive.toFile(),"steam",true).equals(
                "C:\\Program\\ Files\\Steam\\Steam.exe -cef-disable-sandbox -cef-disable-gpu"))
            throw new AssertionError("safe-mode Steam command");
        if(!SteamLibrary.command(drive.toFile(),"game:20",true).equals(
                "C:\\Program\\ Files\\Steam\\Steam.exe -cef-disable-sandbox -cef-disable-gpu -applaunch 20"))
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
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("steamui.dll failed file checks: missing"))throw new AssertionError("missing UI");
        if(SteamLibrary.hasUI(drive.toFile()))throw new AssertionError("missing UI");
        Path linkedDll=steam.resolve("SteamUI.dll");
        Path validLibrary=Files.write(steam.resolve("other.dll"),library(false));
        Files.createSymbolicLink(linkedDll,validLibrary);
        if(SteamLibrary.hasUI(drive.toFile()) || SteamLibrary.startupHold(drive.toFile(),false)==null
                || !SteamLibrary.fileReport(drive.toFile()).contains("steamui.dll  ·  symbolic link skipped")
                || !SteamLibrary.searchClients(drive.toFile()).uiIssues.containsValue("symbolic link skipped")
                || !SteamLibrary.location(drive.toFile()).contains("Check steamui.dll · symbolic link skipped"))
            throw new AssertionError("linked DLL counted as healthy");
        Files.delete(linkedDll);
        Files.delete(validLibrary);
        Files.createDirectory(linkedDll);
        if(!SteamLibrary.location(drive.toFile()).contains("Check steamui.dll · not a file"))
            throw new AssertionError("DLL directory mislabeled");
        Files.delete(linkedDll);
        Files.createFile(steam.resolve("SteamUI.dll"));
        if(SteamLibrary.hasUI(drive.toFile()))throw new AssertionError("empty UI");
        if(!SteamLibrary.fileReport(drive.toFile()).contains("steamui.dll  ·  empty"))throw new AssertionError("empty UI report");
        Path uiFile=steam.resolve("SteamUI.dll");
        Files.write(uiFile,fixture(false));
        if(SteamLibrary.hasUI(drive.toFile()) || SteamLibrary.startupHold(drive.toFile(),false)==null
            || !SteamLibrary.clientStatus(drive.toFile()).contains("not a Windows DLL"))
            throw new AssertionError("EXE renamed as DLL");
        Files.write(uiFile,java.util.Arrays.copyOf(library(false),900));
        if(!SteamLibrary.fileReport(drive.toFile()).contains("steamui.dll  ·  incomplete executable data")
            || !SteamLibrary.searchClients(drive.toFile()).uiIssues.containsValue("incomplete executable data"))
            throw new AssertionError("truncated UI");
        for(boolean x64:new boolean[]{true,false}){
            Files.write(damaged,fixture(x64));
            Files.write(uiFile,library(!x64));
            String issue=x64?"32-bit DLL beside 64-bit steam.exe":"64-bit DLL beside 32-bit steam.exe";
            if(SteamLibrary.hasUI(drive.toFile()) || SteamLibrary.startupHold(drive.toFile(),false)==null
                || !SteamLibrary.fileReport(drive.toFile()).contains(issue)
                || !SteamLibrary.location(drive.toFile()).contains(issue)
                || !SteamLibrary.clientSummary(drive.toFile()).contains(issue)
                || !SteamLibrary.searchClients(drive.toFile()).uiIssues.containsValue(issue))
                throw new AssertionError("client and UI mismatch "+issue);
            SteamLibrary.launch(drive.toFile(),"steam",false,damaged.toFile().getAbsolutePath());
            Files.write(uiFile,library(x64));
            if(!SteamLibrary.hasUI(drive.toFile()))throw new AssertionError("mismatch persisted after repair");
        }
        Files.write(steam.resolve("steamclient64.dll"),library(true));
        if(!SteamLibrary.fileReport(drive.toFile()).contains("steamclient64.dll  ·  1024 bytes"))
            throw new AssertionError("other Steam DLL mislabelled");
        Files.delete(steam.resolve("steamclient64.dll"));
        System.out.println("Steam UI file type, architecture, truncation and recovery passed");
        if(SteamLibrary.startupHold(drive.toFile(),false)!=null || SteamLibrary.startupHold(drive.toFile(),true)==null)
            throw new AssertionError("setup reminder");
        String fatal=SteamLibrary.diagnosticHint("Fatal Error: Could not load module 'bin/FileSystem_stdio.dll'\nFailed to load steamui.dll");
        if(!fatal.contains("FileSystem_stdio.dll") || !fatal.contains("steamui.dll"))throw new AssertionError(fatal);
        Path bin=Files.createDirectory(steam.resolve("Bin"));
        Path fsDll=Files.write(bin.resolve("filesystem_stdio.DLL"),library(false));
        if(!SteamLibrary.fileReport(drive.toFile()).contains("FileSystem_stdio.dll  ·  passed file checks")
            || !SteamLibrary.recoveryPath(drive.toFile(),steam.toFile(),"D:\\old").equals("C:\\Program Files\\Steam;C:\\Program Files\\Steam\\Bin;D:\\old"))
            throw new AssertionError("Steam recovery path");
        Files.write(fsDll,library(true));
        if(!SteamLibrary.fileReport(drive.toFile()).contains("64-bit DLL beside 32-bit"))throw new AssertionError();
        Files.delete(fsDll);
        Files.delete(bin);
        System.out.println("Steam filesystem module and recovery path passed");
        String report=SteamLibrary.fileReport(drive.toFile());
        if(!report.contains("steamui.dll  ·  1024 bytes") || !report.contains("steamclient.dll  ·  missing")
            || report.contains(drive.toString()))throw new AssertionError(report);
        if(!SteamLibrary.hasUI(drive.toFile()))throw new AssertionError("mixed case UI");
        if(!SteamLibrary.clientStatus(drive.toFile()).contains("present"))throw new AssertionError("present UI");
        if(!SteamLibrary.steamSession("steam") || !SteamLibrary.steamSession("setup") || !SteamLibrary.steamSession("game:20")
            || SteamLibrary.steamSession("desktop") || SteamLibrary.steamSession("game:20 -bad"))throw new AssertionError("service selection");
        for(String folder:new String[]{"Steam","Program Files (x86)/Steam","Games/Steam","SteamLibrary/Steam"}){
            Files.delete(SteamLibrary.client(drive.toFile()).toPath());
            Path exe=Files.createDirectories(drive.resolve(folder)).resolve("steam.exe");
            Files.write(exe,fixture(false));
            if(!SteamLibrary.client(drive.toFile()).equals(exe.toFile()))throw new AssertionError(folder);
        }
        Path stub=Files.createDirectories(drive.resolve("Program Files (x86)/Steam")).resolve("steam.exe");
        Files.write(stub,fixture(false));
        Path complete=Files.createDirectories(drive.resolve("Games/Steam"));
        Files.write(complete.resolve("Steam.exe"),fixture(false));
        Files.write(stub.resolveSibling("steamui.dll"),fixture(false));
        Files.write(complete.resolve("SteamUI.dll"),library(false));
        if(!SteamLibrary.location(drive.toFile()).equals("C:\\Games\\Steam\\Steam.exe"))
            throw new AssertionError("Incomplete copy shadowed the client with a UI");
        Files.write(stub.resolveSibling("steamui.dll"),library(true));
        if(!SteamLibrary.client(drive.toFile()).equals(complete.resolve("Steam.exe").toFile()))
            throw new AssertionError("mismatched UI shadowed the working copy");
        java.io.File beforeCountdown=SteamLibrary.client(drive.toFile());
        if(SteamLibrary.startupHold(drive.toFile(),false,beforeCountdown)!=null)
            throw new AssertionError("stable countdown blocked");
        Files.write(stub.resolveSibling("steamui.dll"),library(false));
        String changedPath=SteamLibrary.startupHold(drive.toFile(),false,beforeCountdown);
        if(changedPath==null || !changedPath.contains("location changed") || SteamLibrary.startupHold(drive.toFile(),false)!=null)
            throw new AssertionError("countdown switched clients");
        Files.write(stub.resolveSibling("steamui.dll"),fixture(false));
        Files.delete(complete.resolve("SteamUI.dll"));
        if(!SteamLibrary.client(drive.toFile()).equals(stub.toFile()) || !SteamLibrary.location(drive.toFile()).contains("Check steamui.dll"))
            throw new AssertionError("Missing UI hint");
        Path custom=Files.createDirectories(drive.resolve("My Games/Valve")).resolve("Steam.exe");
        Files.write(custom,fixture(true));
        SteamLibrary.chooseClient(drive.toFile(),"c:\\my games\\Valve");
        if(!SteamLibrary.client(drive.toFile()).equals(custom.toFile()))throw new AssertionError("custom client");
        SteamLibrary.chooseClient(drive.toFile(),"C:/My Games/Valve/Steam.exe");
        Files.createSymbolicLink(drive.resolve("LinkedValve"),custom.getParent());
        for(String invalid:new String[]{"C:/LinkedValve","C:/../outside","D:/Valve","C:/wrong","C:/My Games/Valve/SteamSetup.exe"}){
            try{SteamLibrary.chooseClient(drive.toFile(),invalid);throw new AssertionError(invalid);}
            catch(java.io.IOException expected){}
        }
        if(!SteamLibrary.client(drive.toFile()).equals(custom.toFile()))throw new AssertionError("lost setting");
        for(String target:new String[]{"steam","game:20"}){
            var launch=SteamLibrary.launch(drive.toFile(),target);
            if(!launch.directory.equals(custom.getParent().toFile()) ||
                !launch.command.equals("C:\\My\\ Games\\Valve\\Steam.exe"+(target.equals("steam")?"":" -applaunch 20")))
                throw new AssertionError("custom working directory "+launch.command);
        }
        Files.write(custom.resolveSibling("steamUI.dll"),library(true));
        Files.writeString(custom.resolveSibling("SteamSetup.exe"),"installer");
        Files.createFile(Files.createDirectories(drive.resolve("empty")).resolve("steam.exe"));
        Files.createSymbolicLink(Files.createDirectories(drive.resolve("shortcut")).resolve("steam.exe"),custom);
        var found=SteamLibrary.searchClients(drive.toFile());
        if(!Boolean.TRUE.equals(found.paths.get("C:\\My Games\\Valve\\Steam.exe"))
            || !Boolean.FALSE.equals(found.paths.get("C:\\Program Files (x86)\\Steam\\steam.exe"))
            || found.paths.keySet().stream().anyMatch(p->p.contains("LinkedValve")||p.contains("shortcut")||p.contains("empty")||p.contains("SteamSetup")))
            throw new AssertionError(found.paths);
        if(!SteamLibrary.client(drive.toFile()).equals(custom.toFile()))throw new AssertionError("search changed client");
        String details=found.details();
        for(String expected:new String[]{"C:\\empty\\steam.exe — empty","C:\\shortcut\\steam.exe — symbolic link","SteamSetup.exe"})
            if(!details.contains(expected))throw new AssertionError(details);
        Path registry=drive.getParent().resolve("user.reg");
        String section="[Software\\\\Valve\\\\Steam] 1771111111\r\n";
        String registeredPath="C:\\My Games\\Valve\\Steam.exe";
        String entry="\"SteamExe\"=\"c:\\\\My Games\\\\Valve\\\\Steam.exe\"";
        String config="[Unrelated]\n\"SteamPath\"=\"C:/Program Files (x86)/Steam\"\n"
            +"x".repeat(200000)+"\n"+section+"\"SteamPath\"=\"C:/my games/valve\"\n"+entry
            +"\n[Other]\n\"SteamExe\"=\"C:/Program Files (x86)/Steam/steam.exe\"";
        Files.writeString(registry,config);
        var matched=SteamLibrary.searchClients(drive.toFile());
        if(!matched.registered.equals(java.util.Set.of(registeredPath))
                || !matched.paths.equals(found.paths) || !config.equals(Files.readString(registry)))
            throw new AssertionError("registry duplicates or unrelated values "+matched.registered);
        if(!SteamLibrary.registryAlternatives(drive.toFile()).isEmpty())
            throw new AssertionError("already selected client suggested again");
        Files.writeString(registry,section+"\"SteamPath\"=\"C:/Program Files (x86)/Steam\"\n"+entry);
        if(!SteamLibrary.registryAlternatives(drive.toFile()).equals(java.util.List.of("C:\\Program Files (x86)\\Steam\\steam.exe"))
            || !SteamLibrary.registryAdvice(drive.toFile()).contains("1 other Steam location")
            || SteamLibrary.registryAdvice(drive.toFile()).contains("Program Files")
            || !custom.toFile().equals(SteamLibrary.client(drive.toFile())))
            throw new AssertionError("registry alternatives changed saved client or exposed a path");
        Files.writeString(registry,section+entry);
        if(!SteamLibrary.searchClients(drive.toFile()).registered.contains(registeredPath))
            throw new AssertionError("last registry line");
        Files.writeString(registry,section+"\"SteamPath\"=\"C:/LinkedValve\"\n\"SteamExe\"=\"D:/private/steam.exe\"");
        var stale=SteamLibrary.searchClients(drive.toFile());
        if(!stale.registered.isEmpty() || !stale.details().contains("registry location")
                || stale.details().contains("private") || !stale.paths.equals(found.paths))
            throw new AssertionError("bad registry entry changed scan");
        Path otherRegistry=Files.move(registry,registry.resolveSibling("original.reg"));
        Files.writeString(otherRegistry,section+entry);
        Files.createSymbolicLink(registry,otherRegistry);
        if(!SteamLibrary.searchClients(drive.toFile()).registered.isEmpty())
            throw new AssertionError("followed linked registry");
        Files.delete(registry);
        Files.delete(otherRegistry);
        System.out.println("Registry scope, duplicate values, links and stale location checks passed");
        var inaccessible=SteamLibrary.searchClients(test.resolve("absent").toFile());
        if(!inaccessible.partial || !inaccessible.details().contains("could not be read"))throw new AssertionError("inaccessible drive");
        Path broken=Files.createDirectories(test.resolve("broken"));
        for(int j=0;j<12;j++) Files.createFile(Files.createDirectories(broken.resolve("dir"+j)).resolve("steam.exe"));
        String summary=SteamLibrary.searchClients(broken.toFile()).details();
        if(!summary.contains("Skipped Steam files: 12") || !summary.contains("Showing the first eight") || summary.contains(test.toString()))
            throw new AssertionError(summary);
        System.out.println("C drive search, UI status, link exclusion and incomplete scan passed");
        if(!SteamLibrary.savedIssue(drive.toFile()).isEmpty())throw new AssertionError("healthy override");
        Files.write(custom,new byte[0]);
        if(!SteamLibrary.savedIssue(drive.toFile()).contains("empty steam.exe"))throw new AssertionError("empty override");
        Files.writeString(custom,"cut");
        if(!SteamLibrary.savedIssue(drive.toFile()).contains("incomplete executable header"))throw new AssertionError("broken override");
        Files.delete(custom);
        for(String target:new String[]{"steam","game:10"}){
            try {
                SteamLibrary.launch(drive.toFile(),target,false,custom.toAbsolutePath().toString());
                throw new AssertionError("switched clients after selection");
            } catch(IllegalStateException changed) {
                if(!changed.getMessage().contains("location changed") || changed.getMessage().contains(test.toString()))
                    throw new AssertionError(changed);
            }
            SteamLibrary.launch(drive.toFile(),target,false,stub.toAbsolutePath().toString());
        }
        System.out.println("Steam and game launches reject changed client selections");
        String fallback=SteamLibrary.fileReport(drive.toFile());
        if(!fallback.contains("Fallback client") || !fallback.contains("path missing") || !fallback.contains("My Games"))
            throw new AssertionError(fallback);
        String pause=SteamLibrary.startupHold(drive.toFile(),false);
        if(pause==null || !pause.contains("Saved Steam location unavailable"))throw new AssertionError(pause);
        Files.write(custom,fixture(true));
        if(!SteamLibrary.savedIssue(drive.toFile()).isEmpty() || !SteamLibrary.client(drive.toFile()).equals(custom.toFile()))
            throw new AssertionError("saved selection lost");
        Files.delete(custom);
        System.out.println("Missing, empty, damaged and restored saved Steam locations passed");
        if(!SteamLibrary.client(drive.toFile()).equals(stub.toFile()))throw new AssertionError("stale path");
        if(!SteamLibrary.launch(drive.toFile(),"steam").directory.equals(stub.getParent().toFile()))
            throw new AssertionError("stale working directory");
        Path linkedDrive=Files.createDirectories(test.resolve("linked-drive"));
        Files.createSymbolicLink(linkedDrive.resolve("Steam"),stub.getParent());
        if(SteamLibrary.client(linkedDrive.toFile())!=null)throw new AssertionError("linked working directory");
        System.out.println("Steam, game, fallback and linked working directory checks passed");
        SteamLibrary.chooseClient(drive.toFile(),"");
        if(!SteamLibrary.savedPath(drive.toFile()).isEmpty())throw new AssertionError("reset");
        Path setting=drive.resolve(".pixelwin-steam-path");
        for(byte[] data:new byte[][]{new byte[0],new byte[2049],new byte[]{67,58,47,(byte)255},"C:/Valve\n".getBytes()}){
            Files.write(setting,data);
            String hold=SteamLibrary.startupHold(drive.toFile(),false);
            if(hold==null || !hold.contains("Choose Steam location") || !SteamLibrary.savedPath(drive.toFile()).isEmpty())
                throw new AssertionError("invalid selection accepted");
        }
        Files.delete(setting);
        Files.createSymbolicLink(setting,drive.resolve("absent"));
        if(SteamLibrary.savedIssue(drive.toFile()).isEmpty()) throw new AssertionError("broken link treated as automatic");
        SteamLibrary.chooseClient(drive.toFile(),"");
        if(!SteamLibrary.savedIssue(drive.toFile()).isEmpty()) throw new AssertionError("automatic selection blocked");
        System.out.println("Damaged settings, invalid UTF-8, broken link and explicit reset passed");
        System.out.println("Custom locations, invalid paths, stale fallback and reset passed");
        System.out.println("Five client layouts, extra library, traversal, symlink and launch checks passed");
    } finally {
        try(var paths=Files.walk(test)){
            for(Path p:paths.sorted(java.util.Comparator.reverseOrder()).toList())Files.delete(p);
        }
    }

    System.out.println("6 Steam manifest cases passed");
 }
}
