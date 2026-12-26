package com.winlator.cmod.core;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

public final class SteamLibrary {
    private static final String[] CLIENTS = {"Program Files (x86)/Steam", "Program Files/Steam", "Steam", "Games/Steam", "SteamLibrary/Steam"};

    private static File child(File parent, String name) {
        File exact = new File(parent, name);
        if (exact.exists()) return exact;
        File[] matches = parent.listFiles(f -> name.equalsIgnoreCase(f.getName()));
        return matches != null && matches.length == 1 ? matches[0] : exact;
    }

    public static File client(File drive) {
        File bootstrap = null;
        for (String path : CLIENTS) {
            File dir = drive;
            for (String part : path.split("/")) dir = child(dir, part);
            File exe = child(dir, "steam.exe");
            if (!usable(exe)) continue;
            if (usable(child(dir, "steamui.dll")) && usable(filesystem(dir))) return exe;
            // A fresh installer still needs to run to download its modules.
            if (bootstrap == null) bootstrap = exe;
        }
        return bootstrap;
    }

    private static boolean usable(File file) {
        return file.isFile() && file.length() > 0 && file.canRead();
    }

    private static File filesystem(File dir) {
        return child(child(dir, "bin"), "FileSystem_stdio.dll");
    }

    public static String winePath(File drive, String target, String existing) {
        if (!steamSession(target) || "setup".equals(target)) return existing;
        File exe = client(drive);
        if (exe == null) return existing;
        File dir = exe.getParentFile();
        String root = "C:\\" + drive.toPath().relativize(dir.toPath()).toString().replace('/', '\\');
        String paths = root + ";" + root + "\\" + child(dir, "bin").getName();
        return existing.isEmpty() ? paths : paths + ";" + existing;
    }

    public static boolean steamSession(String target) {
        return "setup".equals(target) || "steam".equals(target)
            || (target != null && target.startsWith("game:") && valid(target.substring(5)));
    }

    // A saved safe-mode preference applies to the Steam client and to games
    // launched through it, never to setup, desktop or imported apps. An
    // explicit troubleshooting launch always counts.
    public static boolean safeMode(String target, boolean requested, boolean preference) {
        return requested || (preference && ("steam".equals(target)
            || (target != null && target.startsWith("game:") && valid(target.substring(5)))));
    }

    // Steam needs its own working directory, not Wine's system32 or the desktop.
    public static String clientStatus(File drive) {
        File exe = client(drive);
        if (exe == null) return "Steam executable missing.";
        File dir = exe.getParentFile();
        File ui = child(dir, "steamui.dll");
        StringBuilder report = new StringBuilder();
        String relative = drive.toPath().relativize(dir.toPath()).toString().replace('/', '\\');
        report.append("Steam folder: C:\\").append(relative).append("\n");
        File fs = filesystem(dir);
        report.append("steamui.dll: ").append(fileState(ui));
        report.append("\nbin\\FileSystem_stdio.dll: ").append(fileState(fs));
        if (!usable(ui) || !usable(fs))
            report.append("\nIf a DLL is missing or empty, let Steam finish updating or rerun Steam setup in this folder.");
        else
            report.append("\nIf loading fails, check Wine diagnostics for missing dependencies.");
        report.append("\nsteamclient.dll: ").append(fileState(child(dir, "steamclient.dll")));
        report.append("\nsteamwebhelper.exe: ").append(webHelperState(dir));
        report.append("\nSteam package folder: ").append(packageState(dir));
        report.append("\nFile presence alone cannot confirm Steam works; some versions omit optional files.");
        return report.toString();
    }

    // Updater downloads live here; a large or half-written package folder is
    // a common reason Steam restarts its update instead of opening.
    private static String packageState(File dir) {
        File pkg = child(dir, "package");
        File[] files = pkg.isDirectory() ? pkg.listFiles(File::isFile) : null;
        if (files == null || files.length == 0) return "empty or missing";
        long bytes = 0;
        for (File file : files) bytes += Math.max(0, file.length());
        return files.length + (files.length == 1 ? " file, " : " files, ")
            + bytes / 1000000 + " MB (updater downloads; let Steam finish updating)";
    }

    private static String fileState(File file) {
        if (!file.isFile()) return "missing";
        if (file.length() == 0) return "empty";
        if (!file.canRead()) return "unreadable";
        return "present (" + file.length() + " bytes)";
    }

    // The Chromium helper Steam's UI runs in; its folder name varies by build.
    private static String webHelperState(File dir) {
        String[][] candidates = {
            {"bin", "cef", "cef.win64", "steamwebhelper.exe"},
            {"bin", "cef", "cef.win7x64", "steamwebhelper.exe"},
            {"bin", "steamwebhelper.exe"},
            {"steamwebhelper.exe"}
        };
        for (String[] candidate : candidates) {
            File file = dir;
            for (String part : candidate) file = child(file, part);
            if (file.isFile()) return fileState(file);
        }
        return "missing";
    }

    public static String command(File drive, String target) {
        return command(drive, target, false);
    }

    // Safe mode is a troubleshooting fallback, not the default: Steam's UI is
    // Chromium (CEF), whose sandbox and GPU process are common Wine failure
    // points, but disabling the sandbox weakens browser isolation.
    public static String command(File drive, String target, boolean safeMode) {
        File exe = client(drive);
        if (exe == null) throw new IllegalStateException("Steam is no longer installed");
        String relative = drive.toPath().relativize(exe.toPath()).toString().replace('/', '\\');
        String command = "/dir \"C:\\" + relative.substring(0, relative.lastIndexOf('\\')) + "\" \"" + exe.getName() + "\"";
        if (safeMode) command += " -cef-disable-sandbox -cef-disable-gpu";
        if ("steam".equals(target)) return command;
        if (target != null && target.startsWith("game:") && valid(target.substring(5)))
            return command + " -applaunch " + target.substring(5);
        throw new IllegalArgumentException("Invalid Steam target");
    }

    private static final Pattern PATH = Pattern.compile("^\\s*\"path\"\\s+\"([^\"]+)\"\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MISSING_DLL = Pattern.compile(
        "(?i)import_dll[ \\t]+library[ \\t]+([a-z0-9_.+-]{1,120}\\.dll)[ \\t]+(?:\\(which is needed by [^\\r\\n]+\\)[ \\t]+)?not found");

    // Plain-language first line for the Wine log viewer. Only module
    // basenames are echoed, never paths from the log.
    public static String diagnosticHint(String log) {
        if (log == null || log.isBlank())
            return "No Wine output captured yet. Run a diagnostic or safe-mode launch first.";
        String lower = log.toLowerCase(Locale.ROOT);
        Matcher missing = MISSING_DLL.matcher(log);
        if (missing.find())
            return "Wine could not load " + missing.group(1) + ". Rerun Steam setup in the same folder, or check the log for which component needs it.";
        if (lower.contains("filesystem_stdio.dll") && lower.contains("could not load module"))
            return "Steam could not load bin\\FileSystem_stdio.dll. Check the Steam folder report and Wine dependency errors.";
        if (lower.contains("failed to load steamui"))
            return "SteamUI failed to load. Check steamui.dll and bin\\FileSystem_stdio.dll in the Steam folder report.";
        if (lower.contains("c0000135"))
            return "A required DLL was not found (c0000135). Rerun Steam setup in the same folder and check the log tail.";
        if (lower.contains("steamwebhelper") || lower.contains("cef"))
            return "Steam's browser helper appears in the errors. Safe-mode launch disables its sandbox and GPU process.";
        return "No known Steam startup pattern in the log. Review the Wine errors, and try safe-mode launch if Steam did not open.";
    }
    public static Map<String,String> installed(File drive) {
        return installed(drive,null);
    }

    public static boolean hasGame(File drive,String id) {
        return valid(id) && installed(drive,id).containsKey(id);
    }

    private static Map<String,String> installed(File drive,String wanted) {
        File exe = client(drive);
        if (exe == null) return Collections.emptyMap();
        File primary = child(exe.getParentFile(), "steamapps");
        Map<String,String> games = scan(primary,wanted);
        if (wanted!=null && !games.isEmpty()) return games;
        File index = child(primary, "libraryfolders.vdf");
        if (!index.isFile() || index.length() > 1048576) return games;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(index), StandardCharsets.UTF_8))) {
            File root = drive.getCanonicalFile();
            Set<File> seen = new HashSet<>();
            seen.add(primary.getCanonicalFile());
            for (String line; seen.size() < 32 && (line = in.readLine()) != null;) {
                Matcher match = PATH.matcher(line);
                if (!match.matches()) continue;
                String path = match.group(1).replace("\\\\","/").replace('\\','/');
                if (!path.regionMatches(true,0,"C:/",0,3) || path.length()>512) continue;
                try {
                    File library = new File(root,path.substring(3)).getCanonicalFile();
                    if (!library.toPath().startsWith(root.toPath())) continue;
                    File apps = child(library,"steamapps").getCanonicalFile();
                    if (apps.toPath().startsWith(root.toPath()) && seen.add(apps))
                        scan(apps,wanted).forEach(games::putIfAbsent);
                    if (wanted!=null && !games.isEmpty()) return games;
                } catch (IOException ignored) { /* Keep other libraries available. */ }
            }
        } catch (IOException ignored) { /* The primary library is still usable. */ }
        return games;
    }

    static final Pattern FIELD=Pattern.compile("^\\s*\"(appid|name|StateFlags)\"\\s+\"([^\"]+)\"\\s*$",Pattern.CASE_INSENSITIVE);
    public static boolean valid(String id){return id!=null && id.matches("[1-9][0-9]{0,9}") && Long.parseLong(id)<=4294967295L;}
    public static boolean directLaunch(String target, boolean enabled, int override) {
        boolean game = target != null && target.startsWith("game:") && valid(target.substring(5));
        if (game && (override == 1 || override == 2)) enabled = override == 1;
        return enabled && (game || "steam".equals(target) || "import".equals(target) || "probe".equals(target));
    }

    public static String wineCommand(boolean direct, String size, String command) {
        return (direct ? "wine " : "wine explorer /desktop=shell," + size + " ") + command;
    }

    public static String skipMenuBuilder(String overrides) {
        if (overrides.toLowerCase(Locale.ROOT).contains("winemenubuilder")) return overrides;
        return overrides + (overrides.isEmpty() || overrides.endsWith(";") ? "" : ";") + "winemenubuilder.exe=";
    }

    public static Map<String,String> scan(File folder){
        return scan(folder,null);
    }

    private static Map<String,String> scan(File folder,String wanted){
        Map<String,String> games=new TreeMap<>();
        File[] files=wanted!=null ? new File[]{new File(folder,"appmanifest_"+wanted+".acf")} : folder.listFiles((d,n)->n.matches("appmanifest_[0-9]{1,10}\\.acf"));
        if(files==null)return games;
        for(File f:files){
            if(!f.isFile()||f.length()>1048576)continue;
            try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(f),StandardCharsets.UTF_8))){
                Map<String,String> fields=new HashMap<>();
                for(String line;(line=in.readLine())!=null;){
                    Matcher m=FIELD.matcher(line);
                    if(m.matches())fields.putIfAbsent(m.group(1).toLowerCase(Locale.ROOT),m.group(2));
                }
                String id=fields.get("appid"),name=fields.get("name");
                if(valid(id)&&name!=null&&name.length()<=160&&f.getName().equals("appmanifest_"+id+".acf")
                    &&(Integer.parseInt(fields.getOrDefault("stateflags","0"))&4)!=0)games.put(id,name);
            }catch(IOException|NumberFormatException ignored){}
        }
        return games;
    }
}
