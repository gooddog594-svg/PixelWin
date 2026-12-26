import com.winlator.cmod.core.SteamLibrary;
import com.winlator.cmod.core.StartupAttempt;
import com.winlator.cmod.core.Transfer;
import com.winlator.cmod.core.WineDrive;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.File;

// Runs on Android against the classes in the built APK. No guest code is executed.
public class AndroidSmoke {
    static byte[] fixture(boolean x64) {
        var data=java.nio.ByteBuffer.allocate(1024).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int optional=x64?240:224;
        data.putShort(0,(short)0x5a4d).putInt(60,128).putInt(128,0x4550);
        data.putShort(132,(short)(x64?0x8664:0x14c)).putShort(134,(short)1);
        data.putShort(148,(short)optional).putShort(150,(short)2).putShort(152,(short)(x64?0x20b:0x10b));
        data.putInt(152+optional+16,512).putInt(152+optional+20,512);
        return data.array();
    }

    private static void check(boolean ok, String issue) {
        if (!ok) throw new AssertionError(issue);
    }

    private static void checkArchive(File pack, File image) throws Exception {
        for (String name : com.winlator.cmod.core.StartupCheck.requiredFiles()) {
            File target = new File(image, name);
            Files.createDirectories(target.getParentFile().toPath());
            try (java.io.RandomAccessFile file = new java.io.RandomAccessFile(target, "rw")) {
                file.setLength(com.winlator.cmod.core.StartupCheck.expectedSize(name));
            }
            if (name.contains("/bin/")) check(target.setExecutable(true, true), "chmod");
        }
        check(com.winlator.cmod.core.StartupCheck.runtimeIssues(image).isEmpty(),"fixture file sizes");
        check(!com.winlator.cmod.core.StartupCheck.integrityIssues(image).isEmpty(),"undetected corruption");
        Path save=Files.createDirectories(image.toPath().resolve("home/xuser-2")).resolve("save.dat");
        Files.write(save,new byte[]{10,20,30});
        // Resolve the Android-only extraction helper from the installed APK.
        java.lang.reflect.Method extract=Class.forName("com.winlator.cmod.core.TarCompressorUtils")
            .getMethod("extractStartupFiles",java.io.InputStream.class,File.class,java.util.Map.class);
        try(java.util.zip.ZipFile zip=new java.util.zip.ZipFile(pack)){
            int count=com.winlator.cmod.core.RuntimeRepair.restoreVerified(image,(asset,stage,targets)->{
                try(java.io.InputStream stream=zip.getInputStream(zip.getEntry("assets/"+asset))){
                    return (Boolean)extract.invoke(null,stream,stage,targets);
                } catch(ReflectiveOperationException failure){
                    throw new java.io.IOException(asset,failure);
                }
            });
            check(count==6,"incorrect replacement count");
        }
        check(com.winlator.cmod.core.StartupCheck.integrityIssues(image).isEmpty(),"restored content");
        check(java.util.Arrays.equals(Files.readAllBytes(save),new byte[]{10,20,30}),"save changed");
        System.out.println("Android restored all six files from original runtime archives and preserved the save");
    }

    private static void checkComponents(File fixtures)throws Exception{
        File image=new File(fixtures,"component-image");
        File env=new File(image,"home/xuser-5");
        Path windows=env.toPath().resolve(".wine/drive_c/windows");
        Files.createDirectories(windows.resolve("system32"));
        Files.createDirectories(windows.resolve("syswow64"));
        Files.createDirectories(image.toPath().resolve("usr/lib"));
        Files.createDirectories(image.toPath().resolve("usr/share/vulkan/icd.d"));
        Path save=Files.write(env.toPath().resolve("keep.sav"),new byte[]{1,2,3});
        // Exercise Android tar selection, validation and moves. XZ is used only in this test.
        java.lang.reflect.Method extract=Class.forName("com.winlator.cmod.core.TarCompressorUtils")
                .getMethod("extractStartupFiles",java.io.InputStream.class,File.class,java.util.Map.class);
        try(java.util.zip.ZipFile data=new java.util.zip.ZipFile(new File(fixtures,"components.zip"))){
            com.winlator.cmod.core.RuntimeRepair.Extractor verified=(asset,stage,targets)->{
                try(java.io.InputStream stream=data.getInputStream(data.getEntry(asset+".xz"))){
                    return (Boolean)extract.invoke(null,stream,stage,targets);
                }catch(ReflectiveOperationException failure){throw new java.io.IOException(asset,failure);}
            };
            com.winlator.cmod.core.ComponentRepair plan=com.winlator.cmod.core.ComponentRepair.inspect(image,env);
            check(plan.available() && plan.includesSharedGraphics() && plan.restore(verified)==8,"stock repair");
            Path client=windows.resolve("winhandler.exe");
            try(java.io.RandomAccessFile edited=new java.io.RandomAccessFile(client.toFile(),"rw")){
                int old=edited.read();
                edited.seek(0);
                edited.write(old^1);
            }
            plan=com.winlator.cmod.core.ComponentRepair.inspect(image,env);
            check(plan.report().contains("winhandler.exe — SHA-256 mismatch")
                && !plan.includesSharedGraphics() && plan.restore(verified)==1,"same-size desktop repair");
        }
        check(com.winlator.cmod.core.ComponentRepair.inspect(image,env).report().isEmpty()
            && java.util.Arrays.equals(Files.readAllBytes(save),new byte[]{1,2,3}),"component restore damage");
        System.out.println("Android restored all eight stock components and repaired one changed desktop file with XZ fixtures");
    }

    public static void main(String[] args) throws Exception {
        Path handoff=new File(args[0],"boot-record").toPath();
        if(args.length==2 && "--write-stage".equals(args[1])){
            com.winlator.cmod.core.StartupAttempt launched=new com.winlator.cmod.core.StartupAttempt("game:10","0.1.64-dev",true);
            Files.write(handoff,launched.encode(com.winlator.cmod.core.StartupAttempt.Step.SERVICES)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return;
        }
        com.winlator.cmod.core.StartupAttempt recovered=com.winlator.cmod.core.StartupAttempt.interrupted(
                new String(Files.readAllBytes(handoff),java.nio.charset.StandardCharsets.UTF_8));
        check(recovered!=null && recovered.target.equals("game:10") && recovered.diagnostics
                && recovered.report().contains("Starting Windows services"),"different process");
        System.out.println("Android recovered a previous process startup step");
        if(args.length>1) {
            checkComponents(new File(args[0]));
            File stock = new File(args[1]);
            checkArchive(stock,new File(args[0],"image"));
            String hash="a106e46f3da92263df269fcd1e2b4712b3a35f89e0aaa202e2b6821ab64a1fda";
            long saved=com.winlator.cmod.core.RuntimePack.compact(stock,hash);
            check(saved>78000000L && com.winlator.cmod.core.RuntimePack.verify(stock,hash),"compact verification");
            checkArchive(stock,new File(args[0],"compact-image"));
            System.out.println("Android compact runtime verified and restored all six files, saved "+saved+" bytes");
        }
        // Exercise the APK's real archive checker in the disposable shell fixture.
        File archive = new File(args[0], "runtime.zip");
        File partial = new File(archive.getPath() + ".partial");
        java.lang.reflect.Method report = Class.forName("com.winlator.cmod.core.StartupCheck")
                .getMethod("archiveStatus", File.class, String.class);
        try (java.io.RandomAccessFile file = new java.io.RandomAccessFile(partial,"rw")) {
            file.setLength(350000000L);
            String progress = (String)report.invoke(null, archive, "unused");
            check(progress.contains("50% saved") && progress.contains("Resume"), progress);
            file.setLength(699660032L);
            check(!report.invoke(null, archive, "unused").toString().contains("Resume"), "oversized partial");
        }
        Files.write(archive.toPath(), new byte[]{1,2,3});
        check(report.invoke(null, archive, "unused").toString().contains("failed verification"), "corrupt pack");
        try (java.io.RandomAccessFile file = new java.io.RandomAccessFile(partial,"rw")) {
            file.setLength(350000000L);
            String replacement = report.invoke(null,archive,"unused").toString();
            check(replacement.contains("failed verification") && replacement.contains("50% saved"),replacement);
        }
        System.out.println("Android partial, oversized and damaged runtime checks passed");
        java.util.concurrent.BlockingQueue<String> warnings=new java.util.concurrent.LinkedBlockingQueue<>();
        Process failure=com.winlator.cmod.core.LaunchMonitor.start(new ProcessBuilder(
            "/system/bin/sh","-c","printf 'CANNOT LINK EXECUTABLE \"/private/wine\": library \"libguest.so\" not found' >&2; exit 17"),
            warnings::add);
        check(failure.waitFor(10,java.util.concurrent.TimeUnit.SECONDS),"blocked stderr");
        String warning=warnings.poll(5,java.util.concurrent.TimeUnit.SECONDS);
        check(warning!=null && warning.contains("libguest.so") && warning.contains("code 17")
                && !warning.contains("private"),"Android native loader warning");
        System.out.println("Android early exit warning with native library and no private path passed");
        com.winlator.cmod.core.StartupAttempt attempt=new com.winlator.cmod.core.StartupAttempt("steam","0.1.63-dev",true);
        String stage=attempt.encode(com.winlator.cmod.core.StartupAttempt.Step.GRAPHICS);
        check(com.winlator.cmod.core.StartupAttempt.interrupted(stage)==null,"live launch");
        String previous="00000000-0000-0000-0000-000000000000"+stage.substring(36);
        check(com.winlator.cmod.core.StartupAttempt.interrupted(previous).report().contains("Preparing graphics drivers"),
                "interrupted launch stage");
        com.winlator.cmod.core.LaunchMonitor.Evidence evidence=new com.winlator.cmod.core.LaunchMonitor.Evidence();
        Process quietExit=com.winlator.cmod.core.LaunchMonitor.start(new ProcessBuilder(
                "/system/bin/sh","-c","echo 'err:module:import_dll Library dependency.dll (which is needed by C:/private/Steam.exe) not found' >&2; "
                    +"echo 'wine: could not load kernel32.dll, status c0000135'; exit 0"),
                warnings::add,null,evidence);
        check(quietExit.waitFor(10,java.util.concurrent.TimeUnit.SECONDS) && quietExit.exitValue()==0,"clean process exit");
        long limit=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while((!evidence.summary().contains("kernel32.dll") || !evidence.summary().contains("dependency.dll"))
                && System.nanoTime()<limit)Thread.sleep(20);
        check(evidence.summary().contains("dependency.dll") && evidence.summary().contains("kernel32.dll")
                && !evidence.summary().contains("private") && warnings.isEmpty(),"deferred Wine warning");
        System.out.println("Android clean exit retained DLL hints from both streams without immediate warning");
        String lastSession=com.winlator.cmod.core.StartupAttempt.sessionReport(
            com.winlator.cmod.core.StartupAttempt.DRAWN,evidence.summary());
        check(lastSession.contains("dependency.dll") && lastSession.contains("kernel32.dll")
            && !lastSession.contains("private"),"file hints lost after first frame");
        int helperFlag=com.winlator.cmod.core.StartupAttempt.windowFlag("private\0STEAMWEBHELPER.EXE");
        String observed=com.winlator.cmod.core.StartupAttempt.windowReport(helperFlag|com.winlator.cmod.core.StartupAttempt.DRAWN);
        check(observed.contains("WebHelper") && observed.contains("No Steam client")
                && !observed.contains("private"),"Steam helper incorrectly counted as client");
        System.out.println("Android Steam helper and client window classification passed");
        File cacheDir=new File(args[0]);
        File savedDownload=new File(Transfer.steamCache(cacheDir)+".partial");
        try(java.io.RandomAccessFile download=new java.io.RandomAccessFile(savedDownload,"rw")){
            download.setLength(Transfer.STEAM_BYTES/4);
        }
        check(Transfer.steamProgress(cacheDir).contains("25% saved"),"interrupted installer not detected");
        Files.delete(savedDownload.toPath());
        check(Transfer.steamProgress(cacheDir).isEmpty(),"stale installer progress");
        String hint = SteamLibrary.diagnosticHint(
                "0044:err:module:loader_init Importing dlls for L\"C:\\private\\Steam.exe\" failed, status c0000142");
        check(hint.contains("Steam.exe · DLL initialization failed") && !hint.contains("private"), "Wine summary");
        Path home = new File(args[0], "xuser-7").toPath();
        Path drive = home.resolve(".wine/drive_c");
        Files.createDirectories(drive.resolve("windows"));
        WineDrive.activate(home.toFile(), "xuser");
        WineDrive.ensureC(home.toFile());
        check(Files.isSameFile(home.resolveSibling("xuser/.wine/dosdevices/c:"), drive), "C: mismatch");
        Path blockedHome=home.resolveSibling("xuser-8");
        Files.createDirectories(blockedHome.resolve(".wine/drive_c/windows"));
        Path obstruction=Files.createDirectories(blockedHome.resolve(".wine/dosdevices")).resolve("c:");
        Files.write(obstruction,new byte[]{7});
        try {
            WineDrive.activate(blockedHome.toFile(),"xuser");
            throw new AssertionError("activated a blocked C:");
        } catch(IllegalStateException expected) {
            check(expected.getMessage().contains("dosdevices/c:"),"blocked location not named");
        }
        check(Files.isSameFile(home.resolveSibling("xuser"),home)
                && Files.readAllBytes(obstruction)[0]==7,"failed switch lost previous files");
        Files.delete(obstruction);
        WineDrive.activate(blockedHome.toFile(),"xuser");
        check(Files.isSameFile(obstruction,blockedHome.resolve(".wine/drive_c")),"retry failed to create C:");
        WineDrive.activate(home.toFile(),"xuser");
        System.out.println("Android preserved previous home on blocked C: and switched after retry");
        Files.write(home.resolve(".container"),new byte[]{123,125});
        String dest=com.winlator.cmod.core.LiteRecovery.importDestination(home.toFile(),7,110);
        check(dest!=null && dest.equals(com.winlator.cmod.core.LiteRecovery.importDestination(home.toFile(),7,110))
            && !dest.equals(com.winlator.cmod.core.LiteRecovery.importDestination(home.toFile(),8,110)),
            "document picker environment mismatch");
        File prior=drive.resolve("SteamSetup.exe").toFile();
        Files.write(prior.toPath(),new byte[]{9});
        int[] selectedId={7};
        try {
            Transfer.copy(new java.io.ByteArrayInputStream(new byte[]{97,98,99}),prior,3,
                "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                n->selectedId[0]=8,()->dest.equals(com.winlator.cmod.core.LiteRecovery.importDestination(
                    home.toFile(),selectedId[0],110)));
            throw new AssertionError("stale Android import completed");
        }catch(java.io.IOException stopped){
            check(stopped.getMessage().contains("drive changed"),"stale import reason");
        }
        check(Files.readAllBytes(prior.toPath())[0]==9,"lost original installer");
        Files.delete(prior.toPath());
        System.out.println("Android rejected a mid-copy environment switch and preserved the previous installer");
        File root = drive.toFile();
        Path saves=Files.createDirectories(drive.resolve("users/xuser/Saved Games/Example"));
        Files.write(saves.resolve("slot.sav"),new byte[]{7,4,9});
        File saveZip=new File(args[0],"example-save.zip");
        com.winlator.cmod.core.SaveBackup.Summary review=
            com.winlator.cmod.core.SaveBackup.create(root,"Saved Games/Example",saveZip);
        File destination=blockedHome.resolve(".wine/drive_c").toFile();
        com.winlator.cmod.core.SaveBackup.restore(destination,saveZip,review);
        Path restored=new File(destination,"users/xuser/Saved Games/Example/slot.sav").toPath();
        check(java.util.Arrays.equals(Files.readAllBytes(restored),new byte[]{7,4,9}),"save restore bytes");
        try{
            com.winlator.cmod.core.SaveBackup.restore(destination,saveZip,review);
            throw new AssertionError("existing save overwritten");
        }catch(java.io.IOException expected){}
        check(Files.readAllBytes(restored)[1]==4,"existing save changed");
        System.out.println("Android save ZIP restored to another environment and refused overwrite");
        Path custom = Files.createDirectories(drive.resolve("My Games/Valve"));
        Path exe = Files.write(custom.resolve("Steam.exe"), fixture(false));
        byte[] dll = fixture(false);
        dll[151] = 32;
        Files.write(custom.resolve("SteamUI.dll"), dll);
        Path regFile=drive.resolveSibling("user.reg");
        Files.write(regFile,("[Software\\\\Valve\\\\Steam] 1234\n\"SteamPath\"=\"C:/My Games/Valve\"")
            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        check(SteamLibrary.searchClients(root).registered.contains("C:\\My Games\\Valve\\Steam.exe")
            && SteamLibrary.savedPath(root).isEmpty(),"registry discovery changed selection");
        check(SteamLibrary.registryAlternatives(root).contains("C:\\My Games\\Valve\\Steam.exe")
                && !SteamLibrary.registryAdvice(root).contains("My Games"),"environment registry advice");
        java.util.List<String> suggested=SteamLibrary.registryAlternatives(root);
        System.out.println("Android read the Steam registry location without changing the saved path");
        SteamLibrary.chooseClient(root, "\"C:\\My Games\\Valve\\Steam.exe\"");
        check(SteamLibrary.savedIssue(root).isEmpty(), "saved setting unreadable");
        check(SteamLibrary.registryAlternatives(root).isEmpty(),"duplicate suggestion after selection");
        Path moved=Files.move(exe,custom.resolve("Steam.exe.moved"));
        try {
            SteamLibrary.chooseClient(root,suggested.get(0));
            throw new AssertionError("saved missing client");
        } catch(java.io.IOException expected) {
            check(!SteamLibrary.savedPath(root).isEmpty(),"lost previous path");
        }
        Files.move(moved,exe);
        Files.delete(regFile);
        System.out.println("Android rejected moved Steam suggestion and preserved saved location");
        check(SteamLibrary.startupHold(root, false) == null, "healthy client blocked");
        int frames=StartupAttempt.DRAWN|StartupAttempt.HELPER|StartupAttempt.SETUP;
        check(!StartupAttempt.setupReachedClient(root,"new","new",frames),"desktop dismissed setup");
        frames|=StartupAttempt.CLIENT;
        check(!StartupAttempt.setupReachedClient(root,"new","old",frames)
            && StartupAttempt.setupReachedClient(root,"new","new",frames),"setup session isolation");
        byte[] x64UI=fixture(true);
        x64UI[151]=32;
        Files.write(custom.resolve("SteamUI.dll"),x64UI);
        check(!StartupAttempt.setupReachedClient(root,"new","new",frames)
            && SteamLibrary.startupHold(root,false)!=null
            && SteamLibrary.fileReport(root).contains("64-bit DLL beside 32-bit steam.exe")
            && SteamLibrary.searchClients(root).uiIssues.containsValue("64-bit DLL beside 32-bit steam.exe"),
            "mixed Steam UI architecture");
        System.out.println("Android named mismatched 32-bit Steam and 64-bit UI files");
        Files.write(custom.resolve("SteamUI.dll"),new byte[0]);
        check(!StartupAttempt.setupReachedClient(root,"new","new",frames),"empty DLL dismissed setup");
        System.out.println("Android setup reminder survived generic frames, stale sessions and damaged UI");
        check(SteamLibrary.location(root).contains("Check steamui.dll · empty")
                && SteamLibrary.startupHold(root,false)!=null,"empty UI file was not identified");
        Files.write(custom.resolve("SteamUI.dll"),dll);
        SteamLibrary.SteamLaunch launch = SteamLibrary.launch(root, "game:10");
        check(launch.directory.equals(custom.toFile()), "working directory");
        check(launch.command.endsWith("Steam.exe -applaunch 10"), "game command");
        // Check the actual final argv split used by ProcessBuilder in the installed APK.
        java.lang.reflect.Method split=Class.forName("com.winlator.cmod.core.ProcessHelper")
                .getMethod("splitCommand",String.class);
        for(boolean direct:new boolean[]{true,false}){
            String line=SteamLibrary.wineCommand(direct,"1280x720",launch.command);
            String[] argv=(String[])split.invoke(null,line);
            int index=direct?1:3;
            check(argv.length==index+3 && argv[index].equals("C:\\My Games\\Valve\\Steam.exe")
                && argv[index+1].equals("-applaunch") && argv[index+2].equals("10"),"path split in Steam game");
            line=SteamLibrary.wineCommand(direct,"1280x720",SteamLibrary.command(root,"steam"));
            argv=(String[])split.invoke(null,line);
            check(argv.length==index+1 && argv[index].equals("C:\\My Games\\Valve\\Steam.exe"),
                "path split in Steam client");
        }
        System.out.println("Android preserved Steam paths with spaces in desktop and direct launch arguments");
        Files.createDirectories(drive.resolve("Steam"));
        Files.write(drive.resolve("Steam/steam.exe"), fixture(true));
        Files.write(drive.resolve("Steam/steamui.dll"), x64UI);
        Path packages=Files.createDirectories(custom.resolve("Package"));
        Files.write(packages.resolve("private"),new byte[]{1,2,3});
        String stats=SteamLibrary.packageSummary(root);
        check(stats.contains("1 file · under 1 MB") && !stats.contains("private"),"updater count");
        Path apps=Files.createDirectories(custom.resolve("SteamApps"));
        Files.createDirectories(apps.resolve("Common/Testing"));
        Files.write(apps.resolve("AppManifest_10.ACF"),
                "\"appid\" \"10\"\n\"name\" \"Testing\"\n\"StateFlags\" \"4\"\n\"installdir\" \"Testing\"\n"
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        check(SteamLibrary.hasGame(root,"10") && SteamLibrary.installed(root).containsKey("10"),
                "Android catalog and shortcut disagreement");
        Path damaged=apps.resolve("appmanifest_27.acf");
        Files.write(damaged,"\"appid\" \"27\"\n\"name\" \"Damaged\"\n\"StateFlags\" \"4\"\n\"installdir\" \"bad\0dir\"\n"
            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        SteamLibrary.LibraryReport issues=new SteamLibrary.LibraryReport();
        check(SteamLibrary.catalog(root,java.util.Collections.emptyList(),issues).containsKey("10")
            && issues.details().contains("appmanifest_27.acf") && !issues.details().contains("bad"),
            "damaged game interrupted Android scan");
        Files.delete(damaged);
        SteamLibrary.catalog(root,java.util.Collections.emptyList(),issues);
        check(issues.details().isEmpty(),"stale game file warning");
        System.out.println("Android isolated a damaged manifest and cleared it on rescan");
        SteamLibrary.launch(root,"steam",false,exe.toFile().getAbsolutePath());
        Files.delete(apps.resolve("Common/Testing"));
        check(SteamLibrary.gameIssue(root,"10",java.util.Collections.emptyList()).contains("Common\\Testing"),
                "expected shortcut path missing");
        Files.delete(exe);
        try {
            SteamLibrary.launch(root,"steam",false,exe.toFile().getAbsolutePath());
            throw new AssertionError("changed client launched");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().contains("location changed"),"client change warning");
        }
        check(SteamLibrary.startupHold(root,false) != null, "silent fallback");
        check(SteamLibrary.fileReport(root).contains("Fallback client"), "missing recovery option");
        String shared=SteamLibrary.clientSummary(root);
        check(shared.contains("Alternative installation") && !shared.contains("My Games")
                && !shared.contains(args[0]),"private path in Steam summary");
        Files.write(exe, fixture(false));
        check(exe.toFile().equals(SteamLibrary.client(root)), "original client not restored");
        Files.write(drive.resolve(".pixelwin-steam-path"), new byte[0]);
        check(SteamLibrary.startupHold(root,false) != null, "empty setting treated as automatic");
        SteamLibrary.chooseClient(root, "");
        check(SteamLibrary.startupHold(root,false) == null, "explicit reset failed");
        check(SteamLibrary.startupHold(root,false,exe.toFile())!=null,"automatic launch switched clients");
        check(SteamLibrary.startupHold(root,false,SteamLibrary.client(root))==null,"same client blocked");
        System.out.println("Android automatic launch refused a changed Steam installation");
        System.out.println("Android APK Steam selection, game command, Wine home and C: checks passed");
    }
}
