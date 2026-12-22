package com.winlator.cmod.core;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

public final class SteamLibrary {
    private static final String[] CLIENTS = {"Program Files (x86)/Steam", "Program Files/Steam", "Steam"};

    private static File child(File parent, String name) {
        File exact = new File(parent, name);
        if (exact.exists()) return exact;
        File[] matches = parent.listFiles(f -> name.equalsIgnoreCase(f.getName()));
        return matches != null && matches.length == 1 ? matches[0] : exact;
    }

    public static File client(File drive) {
        for (String path : CLIENTS) {
            File dir = drive;
            for (String part : path.split("/")) dir = child(dir, part);
            File exe = child(dir, "steam.exe");
            if (exe.isFile() && exe.length() > 0) return exe;
        }
        return null;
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
        if (!ui.isFile() || ui.length() == 0)
            report.append("steamui.dll is missing or empty. Run Steam setup again in the same folder.");
        else
            report.append("steamui.dll is present (").append(ui.length())
                  .append(" bytes). If it fails to load, check Wine DLL diagnostics.");
        report.append("\nsteamclient.dll: ").append(fileState(child(dir, "steamclient.dll")));
        report.append("\nsteamwebhelper.exe: ").append(webHelperState(dir));
        report.append("\nFile presence alone cannot confirm Steam works; some versions omit optional files.");
        return report.toString();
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
