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

    private static boolean inside(File root, File file) {
        try {
            return file.getCanonicalFile().toPath().startsWith(root.getCanonicalFile().toPath());
        } catch (IOException e) {
            return false;
        }
    }

    public static File client(File drive) {
        File bootstrap = null;
        for (String path : CLIENTS) {
            File dir = drive;
            for (String part : path.split("/")) dir = child(dir, part);
            File exe = child(dir, "steam.exe");
            if (!usable(exe) || !inside(drive, dir) || !inside(drive, exe)
                    || !inside(drive, child(dir, "bin"))) continue;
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

    // Keep the working directory and DLL search path together even when
    // the updater changes the files between command and environment setup.
    public static final class Launch {
        public final String command;
        private final String paths;

        private Launch(File drive, File exe, String target, boolean safeMode) {
            File dir = exe.getParentFile();
            String root = "C:\\" + drive.toPath().relativize(dir.toPath()).toString().replace('/', '\\');
            paths = root + ";" + root + "\\" + child(dir, "bin").getName();
            String args = "/dir \"" + root + "\" \"" + exe.getName() + "\"";
            if (safeMode) args += " -cef-disable-sandbox -cef-disable-gpu";
            if (target.startsWith("game:")) args += " -applaunch " + target.substring(5);
            command = args;
        }

        public String winePath(String existing) {
            return existing == null || existing.isEmpty() ? paths : paths + ";" + existing;
        }
    }

    public static Launch launch(File drive, String target, boolean safeMode) {
        if (!steamSession(target) || "setup".equals(target)) return null;
        File exe = client(drive);
        if (exe == null) throw new IllegalStateException("Steam is no longer installed");
        return new Launch(drive, exe, target, safeMode);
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
        int clientMachine = machine(exe, false);
        int uiMachine = machine(ui, true);
        int fsMachine = machine(fs, true);
        report.append("steam.exe: ").append(binaryState(exe, clientMachine));
        report.append("\nsteamui.dll: ").append(binaryState(ui, uiMachine));
        report.append("\nbin\\FileSystem_stdio.dll: ").append(binaryState(fs, fsMachine));
        if (!usable(ui) || !usable(fs))
            report.append("\nIf a DLL is missing or empty, let Steam finish updating or rerun Steam setup in this folder.");
        else if (uiMachine == -1 || fsMachine == -1 || clientMachine == -1)
            report.append("\nA file has an invalid or incomplete Windows header. Let Steam finish updating or rerun setup in this folder.");
        else if (clientMachine > 0 && ((uiMachine > 0 && uiMachine != clientMachine)
                || (fsMachine > 0 && fsMachine != clientMachine)))
            report.append("\nDifferent CPU architectures detected. Check Wine errors for a 32/64-bit mismatch.");
        else
            report.append("\nIf loading fails, check Wine diagnostics for missing dependencies.");
        report.append("\nsteamclient.dll: ").append(fileState(child(dir, "steamclient.dll")));
        report.append("\nsteamwebhelper.exe: ").append(webHelperState(dir));
        report.append("\nSteam package folder: ").append(packageState(dir));
        report.append("\nFile presence alone cannot confirm Steam works; some versions omit optional files.");
        return report.toString();
    }

    // Diagnostic only. A valid header does not prove a module can load.
    // Read a few fields without mapping an entire client binary into memory.
    private static int machine(File file, boolean dll) {
        if (!usable(file)) return 0;
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            if (in.readUnsignedShort() != 0x4d5a) return -1;
            in.seek(60);
            long offset = Integer.toUnsignedLong(Integer.reverseBytes(in.readInt()));
            if (offset < 64 || offset + 26 > in.length()) return -1;
            in.seek(offset);
            if (in.readInt() != 0x50450000) return -1;
            int cpu = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            int sections = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            in.seek(offset + 20);
            int optionalSize = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            int flags = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            int magic = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            if (sections == 0 || optionalSize < 2 || offset + 24 + optionalSize + sections * 40L > in.length()
                    || ((flags & 0x2000) != 0) != dll || (magic != 0x10b && magic != 0x20b)) return -1;
            return cpu;
        } catch (EOFException truncated) {
            return -1;
        } catch (IOException unavailable) {
            return 0;
        }
    }

    private static String binaryState(File file, int cpu) {
        String state = fileState(file);
        switch (cpu) {
            case -1: return state + ", invalid header";
            case 0x14c: return state + ", x86 (32-bit)";
            case 0x8664: return state + ", x64 (64-bit)";
            case 0xaa64: return state + ", ARM64";
            default: return state;
        }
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
        Launch result = launch(drive, target, safeMode);
        if (result == null) throw new IllegalArgumentException("Invalid Steam target");
        return result.command;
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
        // Prefer a named dependency of a failing Steam module. Wine often
        // logs unrelated optional imports earlier in the same session.
        String dependency = null;
        String parent = null;
        boolean filesystemError = false;
        boolean browserError = false;
        for (String line : lower.split("\n")) {
            Matcher missing = MISSING_DLL.matcher(line);
            if (missing.find()) {
                String owner = line.contains("steamui.dll") ? "steamui.dll" :
                        line.contains("filesystem_stdio.dll") ? "FileSystem_stdio.dll" : null;
                if (parent == null || owner != null) {
                    dependency = missing.group(1);
                    parent = owner;
                }
            }
            if (line.contains("filesystem_stdio.dll") && line.contains("could not load module"))
                filesystemError = true;
            if ((line.contains("steamwebhelper") || line.contains("libcef.dll"))
                    && (line.contains("err:") || line.contains("crash") || line.contains("failed")))
                browserError = true;
        }
        if (dependency != null)
            return "Wine could not find " + dependency +
                    (parent != null && !parent.equalsIgnoreCase(dependency) ? " required by " + parent : "") +
                    ". Check the Steam folder report and let Steam finish updating.";
        if (lower.contains("c000007b"))
            return "Wine rejected a program or DLL as an invalid image (c000007b). Check the log for a damaged file or a 32/64-bit mismatch.";
        if (lower.contains("c0000139"))
            return "A DLL entry point is missing (c0000139). Check for a partial Steam update or incompatible DLL versions.";
        if (filesystemError)
            return "Steam could not load bin\\FileSystem_stdio.dll. Check the Steam folder report and Wine dependency errors.";
        if (lower.contains("failed to load steamui"))
            return "SteamUI failed to load. Check steamui.dll and bin\\FileSystem_stdio.dll in the Steam folder report.";
        if (lower.contains("c0000135"))
            return "A required DLL was not found (c0000135). Rerun Steam setup in the same folder and check the log tail.";
        if (browserError)
            return "Steam's browser helper reported an error. Check the lines mentioning steamwebhelper or libcef.dll.";
        return "No known Steam startup pattern in the log. Review the Wine errors for more details.";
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
        if (!inside(drive, primary)) return Collections.emptyMap();
        Map<String,String> games = scan(primary,wanted);
        if (wanted!=null && !games.isEmpty()) return games;
        File index = child(primary, "libraryfolders.vdf");
        if (!index.isFile() || index.length() > 1048576 || !inside(drive, index)) return games;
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
                    File library = resolveLibrary(root, path.substring(3));
                    if (library == null) continue;
                    File apps = child(library,"steamapps").getCanonicalFile();
                    if (apps.toPath().startsWith(root.toPath()) && seen.add(apps))
                        scan(apps,wanted).forEach(games::putIfAbsent);
                    if (wanted!=null && !games.isEmpty()) return games;
                } catch (IOException ignored) { /* Keep other libraries available. */ }
            }
        } catch (IOException ignored) { /* The primary library is still usable. */ }
        return games;
    }

    // Wine paths are case-insensitive. Resolve each component on Android,
    // checking confinement before enumerating the next directory.
    private static File resolveLibrary(File root, String path) throws IOException {
        File dir = root;
        for (String part : path.split("/")) {
            if (part.isEmpty() || ".".equals(part)) continue;
            if ("..".equals(part) || part.indexOf(0) >= 0) return null;
            dir = child(dir, part).getCanonicalFile();
            if (!dir.toPath().startsWith(root.toPath()) || !dir.isDirectory()) return null;
        }
        return dir;
    }

    private static final Pattern MANIFEST = Pattern.compile("appmanifest_[0-9]{1,10}[.]acf", Pattern.CASE_INSENSITIVE);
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
        File[] files=wanted!=null ? new File[]{child(folder,"appmanifest_"+wanted+".acf")} : folder.listFiles((d,n)->MANIFEST.matcher(n).matches());
        if(files==null)return games;
        for(File f:files){
            if(!f.isFile()||f.length()>1048576||!inside(folder,f))continue;
            try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(f),StandardCharsets.UTF_8))){
                Map<String,String> fields=new HashMap<>();
                for(String line;(line=in.readLine())!=null;){
                    Matcher m=FIELD.matcher(line);
                    if(m.matches())fields.putIfAbsent(m.group(1).toLowerCase(Locale.ROOT),m.group(2));
                }
                String id=fields.get("appid"),name=fields.get("name");
                if(valid(id)&&name!=null&&name.length()<=160&&f.getName().equalsIgnoreCase("appmanifest_"+id+".acf")
                    &&(Integer.parseUnsignedInt(fields.getOrDefault("stateflags","0"))&4)!=0)games.put(id,name);
            }catch(IOException|NumberFormatException ignored){}
        }
        return games;
    }
}
