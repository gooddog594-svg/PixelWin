package com.winlator.cmod.core;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.regex.*;

public final class SteamLibrary {
    private static final String[] CLIENTS = {"Program Files (x86)/Steam", "Program Files/Steam", "Steam", "Games/Steam", "SteamLibrary/Steam"};

    private static File child(File parent, String name) {
        File exact = new File(parent, name);
        if (exact.exists()) return exact;
        File[] matches = parent.listFiles(f -> name.equalsIgnoreCase(f.getName()));
        return matches != null && matches.length == 1 ? matches[0] : exact;
    }

    private static File standardClient(File drive, String path) {
        File folder = drive;
        for (String part : path.split("/")) {
            folder = child(folder, part);
            if (Files.isSymbolicLink(folder.toPath())) return null;
        }
        File file = child(folder, "steam.exe");
        return Files.isSymbolicLink(file.toPath()) ? null : file;
    }

    private static String executableStatus(File file) {
        return file == null ? "symbolic link skipped" : !file.exists() ? "missing" : !file.isFile() ? "not a file" :
            file.length() == 0 ? "empty" : !file.canRead() ? "unreadable" : Objects.toString(imageProblem(file), "present");
    }

    // Share only fixed filenames and status labels. Local troubleshooting shows paths.
    public static String clientSummary(File drive) {
        StringBuilder text=new StringBuilder();
        boolean fallback=!savedIssue(drive).isEmpty();
        if(fallback)text.append("Saved location unavailable. Check Choose Steam location.\n");
        if(client(drive)!=null) {
            if(fallback)text.append("Alternative installation · ");
            return text.append("steam.exe passed file checks. ").append(clientStatus(drive)).toString();
        }
        Set<String> problems=new LinkedHashSet<>();
        for(String path:CLIENTS) {
            String status=executableStatus(standardClient(drive,path));
            if(!status.equals("missing") && !status.equals("present"))problems.add(status);
        }
        text.append("No usable client found. steam.exe in standard folders · ")
            .append(problems.isEmpty()?"missing":String.join(", ",problems))
            .append(". Try Search C: for Steam.");
        return text.toString();
    }

    public static String missingClient(File drive) {
        StringBuilder report = new StringBuilder("Steam could not start. Checked these locations:");
        String issue = savedIssue(drive);
        if (!issue.isEmpty()) report.append("\n").append(issue);
        for (String path : CLIENTS) {
            File file = standardClient(drive, path);
            report.append("\nC:\\").append(path.replace('/', '\\')).append("\\steam.exe — ")
                .append(executableStatus(file));
        }
        return report.append("\n\nSteamSetup.exe is the installer. Search C: for Steam before rerunning setup.").toString();
    }

    // Check the Windows image layout only. This cannot establish publisher or authenticity.
    private static final class ImageCheck {
        final int bits;
        final String problem;
        ImageCheck(String problem) { this.problem=problem; bits=0; }
        ImageCheck(int bits) { this.bits=bits; problem=null; }
    }

    private static String imageProblem(File file) {
        return checkImage(file,false).problem;
    }

    private static String uiIssue(File exe) {
        ImageCheck image=checkImage(exe,false);
        if (image.problem!=null) return "recheck steam.exe · "+image.problem;
        return dllIssue(child(exe.getParentFile(),"steamui.dll"),image.bits);
    }

    // Compare only the adjacent UI library. Steam also ships other DLLs in both widths.
    private static String dllIssue(File file,int clientBits) {
        if (Files.isSymbolicLink(file.toPath())) return "symbolic link skipped";
        if (!file.exists()) return "missing";
        if (!file.isFile()) return "not a file";
        if (file.length() == 0) return "empty";
        if (!file.canRead()) return "unreadable";
        ImageCheck ui=checkImage(file,true);
        if (ui.problem!=null) return ui.problem;
        if (clientBits!=0 && ui.bits!=clientBits)
            return ui.bits+"-bit DLL beside "+clientBits+"-bit steam.exe";
        return null;
    }

    private static ImageCheck checkImage(File file, boolean dll) {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            long size = in.length();
            if (size < 64) return new ImageCheck("incomplete executable header");
            if (in.readUnsignedShort() != 0x4d5a) return new ImageCheck("invalid Windows executable");
            in.seek(60);
            long pe = Integer.toUnsignedLong(Integer.reverseBytes(in.readInt()));
            if (pe < 64 || pe + 26 > size) return new ImageCheck("invalid or truncated PE header");
            in.seek(pe);
            if (in.readInt() != 0x50450000) return new ImageCheck("invalid PE signature");
            int machine = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            int count = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            in.seek(pe + 20);
            int optional = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            int flags = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            int magic = Short.toUnsignedInt(Short.reverseBytes(in.readShort()));
            if ((flags & 0x2002) != (dll ? 0x2002 : 2) || (magic != 0x10b && magic != 0x20b))
                return new ImageCheck(dll ? "not a Windows DLL" : "not a Windows application");
            if (machine != 0x14c && machine != 0x8664)
                return new ImageCheck("unsupported CPU type for x86 or x64 Steam");
            if ((machine == 0x14c) != (magic == 0x10b))
                return new ImageCheck("inconsistent 32-bit and 64-bit headers");
            long table = pe + 24 + optional;
            if (optional < (magic == 0x10b ? 96 : 112) || count == 0 || count > 96 || table + count * 40L > size)
                return new ImageCheck("invalid or incomplete section table");
            byte[] headers = new byte[count * 40];
            in.seek(table);
            in.readFully(headers);
            java.nio.ByteBuffer sections = java.nio.ByteBuffer.wrap(headers).order(java.nio.ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < count; i++) {
                long length = Integer.toUnsignedLong(sections.getInt(i * 40 + 16));
                long offset = Integer.toUnsignedLong(sections.getInt(i * 40 + 20));
                if (length > 0 && offset + length > size) return new ImageCheck("incomplete executable data");
            }
            return new ImageCheck(machine == 0x14c ? 32 : 64);
        } catch (IOException | SecurityException unavailable) {
            return new ImageCheck("could not read executable");
        }
    }

    private static boolean readable(File file) {
        return file.isFile() && file.length() > 0 && file.canRead();
    }

    public static String location(File drive) {
        return location(drive, client(drive));
    }

    public static String location(File drive, File exe) {
        if (exe == null) {
            String saved = savedIssue(drive);
            if (!saved.isEmpty()) return saved;
            for (String folder : CLIENTS) {
                File candidate = standardClient(drive, folder);
                String status = executableStatus(candidate);
                if (!"missing".equals(status) && !"present".equals(status))
                    return "C:\\" + folder.replace('/', '\\') + "\\steam.exe · " + status;
            }
            return "steam.exe missing from standard folders. Try Search C: for Steam.";
        }
        String path = drive.toPath().relativize(exe.toPath()).toString().replace('/', '\\');
        String issue = uiIssue(exe);
        return "C:\\" + path + (issue == null ? "" : "\nCheck steamui.dll · " + issue);
    }

    private static File preference(File drive) {
        return new File(drive, ".pixelwin-steam-path");
    }

    // Only a missing setting means automatic selection. A damaged one needs a decision.
    private static String readSelection(File drive) throws IOException {
        java.nio.file.Path path = preference(drive).toPath();
        if (Files.notExists(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return "";
        if (!Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS))
            throw new IOException("The Steam location setting is linked or inaccessible.");
        byte[] buffer = new byte[2049];
        int size = 0;
        try (InputStream in = Files.newInputStream(path, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            while (size < buffer.length) {
                int n = in.read(buffer, size, buffer.length - size);
                if (n < 0) break;
                size += n;
            }
        }
        if (size == 0 || size == buffer.length) throw new IOException("Invalid setting length");
        String value = StandardCharsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(buffer,0,size)).toString();
        if (value.length() > 400 || !value.regionMatches(true,0,"C:",0,2)
                || !value.equals(value.trim()) || value.matches("(?s).*\\p{Cntrl}.*"))
            throw new IOException("Invalid setting");
        return value;
    }

    public static String savedPath(File drive) {
        try { return readSelection(drive); }
        catch (IOException | SecurityException | UnsupportedOperationException e) { return ""; }
    }

    private static File resolveCustom(File drive, String input) throws IOException {
        String path = input.trim().replace('\\', '/');
        if (!path.regionMatches(true, 0, "C:/", 0, 3) || path.length() > 400)
            throw new IOException("Enter a folder or steam.exe path on C:.");
        String[] parts = path.substring(3).split("/");
        if (parts.length == 0 || parts.length > 33)
            throw new IOException("Choose a Steam folder no more than 32 levels below C:.");
        File dir = drive;
        for (String part : parts) {
            if (part.isEmpty() || part.equals(".") || part.equals("..") || !part.equals(part.trim())
                    || part.matches(".*[\\p{Cntrl}:\"<>|?*].*") || part.contains("\n") || part.contains("\r"))
                throw new IOException("Invalid character or folder in Steam path.");
            dir = child(dir, part);
            if (Files.isSymbolicLink(dir.toPath())) throw new IOException("Choose a folder without links.");
        }
        if (parts.length == 33 && dir.isDirectory())
            throw new IOException("Choose a Steam folder no more than 32 levels below C:.");
        File exe = dir.isDirectory() ? child(dir, "steam.exe") : dir;
        if (!exe.getName().equalsIgnoreCase("steam.exe") || Files.isSymbolicLink(exe.toPath())
                || !exe.getCanonicalFile().toPath().startsWith(drive.getCanonicalFile().toPath()) || !readable(exe))
            throw new IOException(input + " — " + (Files.isSymbolicLink(exe.toPath()) ? "symbolic link skipped"
                : !exe.exists() ? "path missing" : !exe.isFile() ? "expected a steam.exe file"
                : exe.length() == 0 ? "empty steam.exe" : "cannot use this steam.exe"));
        String problem = imageProblem(exe);
        if (problem != null) throw new IOException(input + " — " + problem);
        return exe;
    }

    public static final class SearchResult {
        public final Map<String,String> uiIssues = new HashMap<>();
        public final Map<String,Boolean> paths = new TreeMap<>();
        public final Set<String> registered = new LinkedHashSet<>();
        private boolean staleRegistration;
        public boolean partial;
        private final Set<String> reasons = new LinkedHashSet<>();
        private final List<String> skipped = new ArrayList<>();
        private int skippedCount, foldersChecked, installers;
        private void incomplete(String reason) {
            partial = true;
            reasons.add(reason);
        }
        private void skip(File drive, File file, String reason) {
            skippedCount++;
            if (skipped.size() < 8) {
                String path = drive.toPath().relativize(file.toPath()).toString().replace('/', '\\');
                skipped.add("C:\\" + path + " — " + reason);
            }
        }
        public String details() {
            StringBuilder text = new StringBuilder("Folders checked: ").append(foldersChecked);
            for (String reason : reasons) text.append("\n").append(reason);
            if (!registered.isEmpty()) text.append("\nSteam registry matches: ").append(registered.size());
            if (staleRegistration) text.append("\nA Steam registry location was unavailable or outside this C: drive.");
            if (installers > 0) text.append("\n\nFound SteamSetup.exe. This is the installer, not the Steam client.");
            if (skippedCount > 0) {
                text.append("\n\nSkipped Steam files: ").append(skippedCount);
                for (String line : skipped) text.append("\n").append(line);
                if (skippedCount > skipped.size()) text.append("\nShowing the first eight.");
            }
            if (paths.isEmpty()) {
                text.append("\n\nNo selectable steam.exe found. ");
                if (partial) text.append("Try Enter path if you know the folder. ");
                text.append("Check other environments before running Steam setup. Back up saves before reinstalling.");
            } else if (!paths.containsValue(true)) {
                text.append("\n\nNo listed client passed the steamui.dll file checks. Open a trusted installation to finish updating.");
            }
            return text.toString();
        }
    }

    // Registry values are discovery hints only. Never launch, select or persist one here.
    private static final Pattern STEAM_REG_VALUE = Pattern.compile(
        "(?i)^\"(?:SteamExe|SteamPath)\"\\s*=\\s*\"([^\"\\p{Cntrl}]{1,800})\"$");

    private static void registeredClients(File drive, SearchResult result, long start) {
        if (drive.getParentFile()==null || !"drive_c".equals(drive.getName())) return;
        java.nio.file.Path registry = new File(drive.getParentFile(), "user.reg").toPath();
        if (!Files.isRegularFile(registry, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
        try (InputStream input = Files.newInputStream(registry, java.nio.file.LinkOption.NOFOLLOW_LINKS);
             Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            char[] buffer = new char[8192];
            StringBuilder line = new StringBuilder();
            boolean inside=false, overflow=false;
            int remaining=4*1024*1024, values=0;
            while (remaining>0 && !Thread.currentThread().isInterrupted() && System.nanoTime()-start<5000000000L) {
                int n=reader.read(buffer,0,Math.min(remaining,buffer.length));
                if (n<0) { buffer[0]='\n'; n=1; remaining=1; }
                remaining-=n;
                for (int i=0;i<n;i++) {
                    char ch=buffer[i];
                    if(ch!='\n' && ch!='\r') {
                        if(line.length()<1024)line.append(ch); else overflow=true;
                        continue;
                    }
                    boolean header=line.length()>0 && line.charAt(0)=='[';
                    if(header && inside)return;
                    if(!overflow && (header || inside)) {
                        String raw=line.toString().trim();
                        if(header) {
                            int end=raw.indexOf(']');
                            inside=end>0 && raw.substring(1,end).replace("\\\\","\\")
                                .equalsIgnoreCase("Software\\Valve\\Steam");
                        } else {
                            Matcher match=STEAM_REG_VALUE.matcher(raw);
                            if(match.matches()) {
                                try {
                                    File exe=resolveCustom(drive,match.group(1).replace("\\\\","\\"));
                                    String name="C:\\"+drive.toPath().relativize(exe.toPath()).toString().replace('/', '\\');
                                    if(name.length()>400 || !resolveCustom(drive,name).equals(exe))
                                        throw new IOException("Unsupported Steam location");
                                    String issue=uiIssue(exe);
                                    result.registered.add(name);
                                    result.paths.put(name,issue==null);
                                    if(issue!=null)result.uiIssues.put(name,issue);
                                } catch (IOException invalid) { result.staleRegistration=true; }
                                if(++values>=4)return;
                            }
                        }
                    }
                    line.setLength(0);
                    overflow=false;
                }
            }
        } catch (IOException | SecurityException | UnsupportedOperationException ignored) {
            // A locked or changing user.reg must not prevent the ordinary folder scan.
        }
    }

    // Read only this environment's registry on the worker thread. Never change the active client.
    public static List<String> registryAlternatives(File drive) {
        SearchResult result=new SearchResult();
        registeredClients(drive,result,System.nanoTime());
        if(result.registered.isEmpty())return Collections.emptyList();
        File current=client(drive);
        if(current!=null){
            String selected="C:\\"+drive.toPath().relativize(current.toPath()).toString().replace('/', '\\');
            result.registered.remove(selected);
        }
        List<String> options=new ArrayList<>(result.registered);
        options.sort((a,b)->Boolean.compare(result.paths.get(b),result.paths.get(a)));
        return options;
    }

    public static String registryAdvice(File drive) {
        int count=registryAlternatives(drive).size();
        if(count==0)return "";
        return "Wine registry · "+count+(count==1?" other Steam location":" other Steam locations")
            +" to review. Use Search C: for Steam.";
    }

    // Search shallow folders first. Bound work even on drives with large game libraries.
    public static SearchResult searchClients(File drive) {
        SearchResult result = new SearchResult();
        ArrayDeque<File> queue = new ArrayDeque<>();
        queue.add(drive);
        int folders = 1, entries = 0;
        long start = System.nanoTime();
        registeredClients(drive,result,start);
        while (!queue.isEmpty()) {
            File folder = queue.remove();
            try (java.nio.file.DirectoryStream<java.nio.file.Path> files = Files.newDirectoryStream(folder.toPath())) {
                result.foldersChecked++;
                for (java.nio.file.Path path : files) {
                    if (++entries > 50000 || System.nanoTime()-start > 5000000000L || Thread.currentThread().isInterrupted()) {
                        result.incomplete(entries > 50000 ? "Reached the 50,000 entry limit." :
                            Thread.currentThread().isInterrupted() ? "Search interrupted." : "Reached the five-second search limit.");
                        return result;
                    }
                    File file = path.toFile();
                    boolean clientName = "steam.exe".equalsIgnoreCase(file.getName());
                    if (Files.isSymbolicLink(path)) {
                        if (clientName) result.skip(drive, file, "symbolic link");
                        continue;
                    }
                    if (clientName && !readable(file)) {
                        result.skip(drive, file, !file.isFile() ? "not a file" :
                            file.length() == 0 ? "empty" : "unreadable");
                        continue;
                    }
                    if ("steamsetup.exe".equalsIgnoreCase(file.getName()) && readable(file)) result.installers++;
                    if (file.isDirectory()) {
                        if (folders >= 4096) result.incomplete("Reached the 4,096 folder limit.");
                        else { queue.add(file); folders++; }
                    } else if (clientName) {
                        ImageCheck image = checkImage(file,false);
                        if (image.problem != null) { result.skip(drive, file, image.problem); continue; }
                        String name = "C:\\" + drive.toPath().relativize(path).toString().replace('/', '\\');
                        try {
                            if (file.equals(resolveCustom(drive, name))) {
                                File ui = child(folder, "steamui.dll");
                                String issue = dllIssue(ui,image.bits);
                                result.paths.put(name, issue == null);
                                if (issue != null) result.uiIssues.put(name, issue);
                            }
                            else result.skip(drive, file, "ambiguous path");
                        } catch (IOException invalid) { result.skip(drive, file, "unsupported or unavailable path"); }
                        if (result.paths.size() >= 32) { result.incomplete("Showing the first 32 matches."); return result; }
                    }
                }
            } catch (IOException | java.nio.file.DirectoryIteratorException | SecurityException inaccessible) {
                result.incomplete("One or more folders could not be read.");
            }
        }
        return result;
    }

    public static void chooseClient(File drive, String input) throws IOException {
        File saved = preference(drive);
        if (input.trim().isEmpty()) {
            Files.deleteIfExists(saved.toPath());
            return;
        }
        // Copy as path on Windows includes surrounding quotes. Never retain launch arguments.
        String selected = input.trim();
        if (selected.length() >= 2 && selected.startsWith("\"") && selected.endsWith("\""))
            selected = selected.substring(1, selected.length()-1);
        File exe = resolveCustom(drive, selected);
        String path = "C:\\" + drive.toPath().relativize(exe.toPath()).toString().replace('/', '\\');
        if (path.length() > 400) throw new IOException("Steam path is too long.");
        if (!exe.equals(resolveCustom(drive, path)))
            throw new IOException("The Steam location changed. Please select it again.");
        File temp = File.createTempFile(".steam-path-", ".tmp", drive);
        try {
            Files.write(temp.toPath(), path.getBytes(StandardCharsets.UTF_8));
            Files.move(temp.toPath(), saved.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { temp.delete(); }
    }

    public static String savedIssue(File drive) {
        String saved;
        try { saved = readSelection(drive); }
        catch (IOException | SecurityException | UnsupportedOperationException e) {
            return "Cannot read the saved Steam location. Open Choose Steam location and select a folder or Use automatic.";
        }
        if (saved.isEmpty()) return "";
        try {
            resolveCustom(drive, saved);
            return "";
        } catch (IOException e) {
            return "Saved Steam location unavailable. " + e.getMessage()
                + "\nUse Search C: for Steam or Choose Steam location.";
        }
    }

    public static File client(File drive) {
        String saved = savedPath(drive);
        if (!saved.isEmpty()) {
            try { return resolveCustom(drive, saved); }
            catch (IOException ignored) { /* A moved installation can still be found below. */ }
        }
        File fallback = null;
        for (String path : CLIENTS) {
            File exe = standardClient(drive, path);
            if (exe == null || !readable(exe)) continue;
            ImageCheck image = checkImage(exe,false);
            if (image.problem != null) continue;
            if (dllIssue(child(exe.getParentFile(),"steamui.dll"),image.bits) == null) return exe;
            if (fallback == null) fallback = exe;
        }
        // Keep a bootstrap-only client available so Steam can finish its update.
        return fallback;
    }

    public static String startupReport(String target, String step, String warning, boolean diagnostics) {
        String label = Objects.toString(retryLabel(target), "Windows application");
        String detail = warning.length() <= 2000 ? warning : warning.substring(0, 2000) + "…";
        return label + (diagnostics ? " · Diagnostic launch" : "") + "\n" + step + "\n\n" + detail;
    }

    public static String retryLabel(String target) {
        if ("desktop".equals(target)) return "Windows desktop";
        if ("setup".equals(target)) return "Steam setup";
        if ("steam".equals(target)) return "Steam";
        if (target != null && target.startsWith("game:") && valid(target.substring(5)))
            return "Steam game " + target.substring(5);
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

    // Show only the module basename, never private paths from the Wine log.
    private static final Pattern MISSING_DLL = Pattern.compile(
        "(?i)import_dll[ \\t]+library[ \\t]+(?:L?[\"'])?([^\\r\\n\"']{1,512}?\\.dll)[\"']?[ \\t]+"
        + "(?:\\(which is needed by ([^\\r\\n]{1,1024})\\)[ \\t]+)?not found\\b");
    private static final Pattern SHELL_MISSING = Pattern.compile(
        "(?i)\\bShellExecute(?:Ex)? failed:\\s*(?:the system cannot find the (file|path) specified|(file|path) not found)\\.?\\s*$");
    private static final Pattern MODULE_NAME = Pattern.compile("(?i)[a-z0-9_.+ -]{1,100}\\.(?:dll|exe)");
    private static final String LOAD_STATUS =
        "(?:0x)?(c0000135|c000007b|c0000034|c000003a|c0000022|c0000142|c0000139)\\b";
    private static final Pattern OPEN_ERROR = Pattern.compile(
        "(?i)wine: failed to open L?[\"']([^\\r\\n\"']+)[\"']:\\s*" + LOAD_STATUS);
    private static final Pattern IMPORT_ERROR = Pattern.compile(
        "(?i)loader_init\\s+importing dlls for L?[\"']([^\\r\\n\"']+)[\"'] failed,\\s*status\\s+" + LOAD_STATUS);
    private static final Pattern LOAD_ERROR = Pattern.compile(
        "(?i)wine: could not load (?:L?[\"'])?([^\\r\\n\"']{1,512}?\\.(?:dll|exe))[\"']?,\\s*status\\s+" + LOAD_STATUS);

    private static String moduleName(String raw) {
        if (raw == null) return "";
        int cut = Math.max(raw.lastIndexOf('/'), raw.lastIndexOf('\\'));
        String name = raw.substring(cut + 1).replaceFirst("^L?[\"']", "").replaceFirst("[\"']+$", "");
        return MODULE_NAME.matcher(name).matches() ? name : "";
    }

    // One collector per launch. Keep only fixed descriptions and validated basenames.
    static final class FileHints {
        private final Map<String,String> errors = new LinkedHashMap<>();
        private String nativeError = "";
        private String shellProblem = "";
        private boolean steamUI, filesystem;
        private boolean diskFull;

        boolean accept(String line) {
            String lower=line.toLowerCase(Locale.ROOT);
            if(lower.contains("no space left on device") || lower.contains("disk full")) {
                diskFull=true;
                return true;
            }
            Matcher link = LINK_ERROR.matcher(line);
            if (link.find()) {
                nativeError="Missing native library · " + link.group(1)
                    + "\nRun Check startup files and verify the runtime archive.";
                return true;
            }
            boolean uiFailure=lower.contains("failed to load steamui.dll") || lower.contains("could not load steamui.dll");
            if(uiFailure)steamUI=true;
            if(lower.contains("could not load module") && lower.contains("filesystem_stdio.dll")){
                filesystem=true;
                return true;
            }
            Matcher shell = SHELL_MISSING.matcher(line);
            if (shell.find()) {
                String what = Objects.toString(shell.group(1),shell.group(2)).toLowerCase(Locale.ROOT);
                shellProblem = "Wine could not find a " + what + ". The shell did not name it. "
                    + "Check the selected program and its working folder. For Steam, open Steam troubleshooting.";
                return true;
            }
            Matcher missing = MISSING_DLL.matcher(line);
            String item;
            if (missing.find()) {
                String owner = moduleName(missing.group(2));
                String name = moduleName(missing.group(1));
                item = (name.isEmpty() ? "Missing DLL" : "Missing " + name)
                    + (owner.isEmpty() ? "" : " · needed by " + owner);
            } else {
                Matcher open = OPEN_ERROR.matcher(line);
                if (!open.find()) {
                    open = IMPORT_ERROR.matcher(line);
                    if (!open.find()) {
                        open = LOAD_ERROR.matcher(line);
                        if (!open.find()) return uiFailure;
                    }
                }
                String name = moduleName(open.group(1));
                if (name.isEmpty()) name = "Windows program";
                String code = open.group(2).toLowerCase(Locale.ROOT);
                String reason = code.equals("c000007b") ? "invalid image format" :
                    code.equals("c0000135") ? "a required DLL was unavailable" :
                    code.equals("c0000022") ? "access denied" :
                    code.equals("c0000142") ? "DLL initialization failed" :
                    code.equals("c0000139") ? "required entry point missing" :
                    code.equals("c000003a") ? "path not found" : "file not found";
                item = name + " · " + reason + " (" + code + ")";
            }
            String key = item.toLowerCase(Locale.ROOT);
            errors.remove(key);
            errors.put(key, item);
            if (errors.size() > 5) errors.remove(errors.keySet().iterator().next());
            return true;
        }

        String summary() {
            if(diskFull)return "Storage may be full. Free space on the phone and retry the update.";
            if(!nativeError.isEmpty())return nativeError;
            if(errors.isEmpty() && filesystem)
                return "Steam could not load bin\\FileSystem_stdio.dll"+(steamUI?" and steamui.dll":"")+". Open Steam DLL recovery to check both files and their dependencies.";
            if(errors.isEmpty())return steamUI
                ? "Steam reported that steamui.dll could not load. Check Steam troubleshooting for its location and file status. A dependency may be missing."
                : shellProblem;
            List<String> latest = new ArrayList<>(errors.values());
            Collections.reverse(latest);
            return "Recent Wine file errors\n• " + String.join("\n• ", latest)
                + "\n\nCheck the affected program’s folder. If files are missing, back up saves before running its original installer again.";
        }
    }
    // Keep raw updater output local. Only return fixed messages and the file timestamp.
    public static String packageSummary(File drive) {
        File exe=client(drive);
        if(exe==null)return "";
        File folder=child(exe.getParentFile(),"package");
        if(Files.isSymbolicLink(folder.toPath()))return "Update package folder linked · skipped";
        if(!folder.exists())return "No update package folder found.";
        int files=0, entries=0;
        long total=0;
        boolean limited=false;
        try(java.nio.file.DirectoryStream<java.nio.file.Path> items=Files.newDirectoryStream(folder.toPath())){
            for(java.nio.file.Path item:items){
                if(++entries>4096){limited=true;break;}
                java.nio.file.attribute.BasicFileAttributes info;
                try{
                    info=Files.readAttributes(item,java.nio.file.attribute.BasicFileAttributes.class,
                        java.nio.file.LinkOption.NOFOLLOW_LINKS);
                }catch(IOException moved){limited=true;continue;}
                if(!info.isRegularFile())continue;
                files++;
                total+=info.size();
            }
        }catch(IOException | java.nio.file.DirectoryIteratorException | SecurityException e){
            return "Could not read the Steam update package folder.";
        }
        String size=total>0 && total<1000000?"under 1 MB":(total/1000000)+" MB";
        return "Update packages · "+files+(files==1?" file":" files")+" · "+size
            +(limited?" (partial count)":"");
    }

    public static String updateReport(File drive) {
        return updateReport(drive,0);
    }

    public static String updateReport(File drive, long lastAttempt) {
        File exe = client(drive);
        if (exe == null) return "";
        File logs = child(exe.getParentFile(), "logs");
        if (Files.isSymbolicLink(logs.toPath())) return "Steam update log folder is linked. Skipped.";
        File log = child(logs, "bootstrap_log.txt");
        if (Files.isSymbolicLink(log.toPath()) || !log.isFile())
            return "No local logs\\bootstrap_log.txt found. Steam may not have reached the updater.";
        try (RandomAccessFile in = new RandomAccessFile(log, "r")) {
            long size = in.length();
            if (size == 0) return "Steam update log is empty.";
            byte[] bytes = new byte[(int)Math.min(size,65536)];
            in.seek(size-bytes.length);
            in.readFully(bytes);
            String[] lines = new String(bytes,StandardCharsets.UTF_8).toLowerCase(Locale.ROOT).split("\\r?\\n");
            String hint = "No recognised updater result. Try a diagnostic launch.";
            for (int i=lines.length-1; i>=0; i--) {
                String line=lines[i];
                if (line.contains("startup - updater built")) break;
                if (line.contains("not enough disk space") || line.contains("no space left on device") || line.contains("disk full"))
                    hint="Storage error. Free space on the phone and retry.";
                else if (line.contains("access denied") || line.contains("permission denied") || line.contains("failed to write"))
                    hint="File access error. Check the Steam folder and available storage.";
                else if (line.contains("needs to be online") || line.contains("failed to download") || line.contains("download failed") || line.contains("failed to connect"))
                    hint="Connection or download error. Check internet access and retry.";
                else if (line.contains("verification failed") || line.contains("checksum mismatch"))
                    hint="Update verification failed. Retry Steam’s update before reinstalling.";
                else if (line.contains("verification complete") || line.contains("update complete") || line.contains("already up to date"))
                    hint="An update or verification step completed. If Steam still closes, check the Wine log.";
                else continue;
                break;
            }
            long modified=log.lastModified();
            String stamp="Steam update log · "+java.text.DateFormat.getDateTimeInstance().format(new Date(modified));
            if(modified>0 && lastAttempt>0 && modified<lastAttempt-2000)
                return stamp+"\nThis log predates the latest Steam launch attempt in this environment."
                    +" Check Last startup warning for the current problem.\nEarlier result · "+hint;
            return stamp+"\nLast recognised result · "+hint;
        } catch (IOException | SecurityException unavailable) {
            return "Could not read Steam’s logs\\bootstrap_log.txt.";
        }
    }

    private static final Pattern LINK_ERROR = Pattern.compile(
        "(?i)(?:cannot link executable|dlopen failed:|error while loading shared )[^\\r\\n]{0,512}?" +
        "(?:library [\"'](?:[^\"'\\r\\n]*/)?|libraries:\\s+)([a-z0-9_.+-]{1,120}\\.so(?:\\.\\d+)*)" +
        "(?:[\"'] not found|: cannot open shared object file)");

    // Only fixed labels and validated basenames may enter the saved launch warning.
    public static String launchFileHint(String log) {
        FileHints hints=new FileHints();
        for(String line:log.split("[\\r\\n]+"))hints.accept(line);
        return hints.summary();
    }

    public static String diagnosticHint(String log) {
        if (log == null || log.trim().isEmpty()) return "No output captured. Run a diagnostic launch first.";
        String lower = log.toLowerCase(Locale.ROOT);
        String files = launchFileHint(log);
        if (!files.isEmpty()) return files;
        if (lower.contains("err:module:import_dll") || lower.contains("status c0000135"))
            return "Wine reported a library loading error. Check the module lines in the log for the affected program.";
        if (lower.contains("err:vulkan:") || lower.contains("vk_error_initialization_failed"))
            return "A Vulkan error was logged. Run Test x64 and Direct3D 11 to check graphics separately.";
        return "No recognised error in the last 64 KiB. Check whether the Steam window actually opened.";
    }

    public static String startupHold(File drive, boolean pendingSetup) {
        return startupHold(drive, pendingSetup, null);
    }

    public static String startupHold(File drive, boolean pendingSetup, File expectedClient) {
        if (pendingSetup) return "Steam setup is waiting. Resume or dismiss it before automatic startup.";
        String issue = savedIssue(drive);
        if (!issue.isEmpty()) return "Automatic startup paused. " + issue;
        File current = client(drive);
        if (current == null) return missingClient(drive);
        if (expectedClient != null && !current.equals(expectedClient))
            return "Automatic startup paused. Steam location changed. Check Choose Steam location.";
        if (uiIssue(current)!=null)
            return "Automatic startup paused. " + location(drive,current)
                + "\nOpen Steam manually to finish updating or check Steam troubleshooting.";
        return null;
    }

    private static String filesystemIssue(File exe) {
        File bin=child(exe.getParentFile(),"bin");
        if(Files.isSymbolicLink(bin.toPath()))return "linked bin folder skipped";
        if(!bin.isDirectory())return "bin folder missing or inaccessible";
        return dllIssue(child(bin,"FileSystem_stdio.dll"),checkImage(exe,false).bits);
    }

    // Only for the explicitly requested direct Steam recovery session.
    public static String recoveryPath(File drive,File directory,String previous) {
        File exe=client(drive);
        if(exe==null || !exe.getParentFile().equals(directory) || !savedIssue(drive).isEmpty())
            throw new IllegalStateException("Check the selected Steam location before recovery.");
        String relative=drive.toPath().relativize(directory.toPath()).toString();
        if(relative.isEmpty() || relative.contains(";"))
            throw new IllegalStateException("Choose a Steam subfolder without semicolons for DLL recovery.");
        String path="C:\\"+relative.replace('/','\\');
        File bin=child(directory,"bin");
        if(Files.isSymbolicLink(bin.toPath()))throw new IllegalStateException("Linked Steam bin folder skipped.");
        if(bin.isDirectory())path+=";"+path+"\\"+bin.getName();
        return previous==null || previous.isEmpty()?path:path+";"+previous;
    }

    public static String fileReport(File drive) {
        File exe = client(drive);
        if (exe == null) return missingClient(drive);
        File folder = exe.getParentFile();
        String savedProblem = savedIssue(drive);
        StringBuilder report = new StringBuilder();
        if (!savedProblem.isEmpty()) report.append(savedProblem).append("\n\nFallback client · ");
        report.append("C:\\")
            .append(drive.toPath().relativize(folder.toPath()).toString().replace('/', '\\'));
        for (String name : new String[]{"steam.exe", "steamui.dll", "steamclient.dll", "steamclient64.dll"}) {
            File f = child(folder, name);
            report.append("\n").append(name).append("  ·  ");
            String issue = name.equals("steamui.dll") ? uiIssue(exe) :
                name.endsWith(".dll") ? dllIssue(f,0) : executableStatus(f);
            if (issue == null || "present".equals(issue)) report.append(f.length()).append(" bytes");
            else report.append(issue);
        }
        String fs=filesystemIssue(exe);
        report.append("\nbin\\FileSystem_stdio.dll  ·  ").append(fs==null?"passed file checks":fs);
        return report.toString();
    }

    public static boolean hasUI(File drive) {
        File exe = client(drive);
        if (exe == null) return false;
        return uiIssue(exe)==null;
    }

    // Steam needs its own working directory, not Wine's system32 or the desktop.
    public static String clientStatus(File drive) {
        File exe = client(drive);
        if (exe == null) return "Steam executable missing.";
        File ui = child(exe.getParentFile(), "steamui.dll");
        String issue = uiIssue(exe);
        if (issue != null) return "steamui.dll failed file checks: " + issue + ". Let Steam finish updating or rerun setup in the same folder.";
        return "steamui.dll is present (" + ui.length() + " bytes). If it fails to load, check Wine DLL diagnostics.";
    }

    public static final class SteamLaunch {
        public final String command;
        public final File directory;

        private SteamLaunch(String command, File directory) {
            this.command = command;
            this.directory = directory;
        }
    }

    public static String command(File drive, String target) {
        return launch(drive, target, false).command;
    }

    public static String command(File drive, String target, boolean safeMode) {
        return launch(drive, target, safeMode).command;
    }

    public static SteamLaunch launch(File drive, String target) {
        return launch(drive, target, false);
    }

    // Resolve once so a changed preference cannot pair one client with another folder.
    // Safe mode is a troubleshooting fallback, not the default: Steam's UI is
    // Chromium (CEF), whose sandbox and GPU process are common Wine failure
    // points, but disabling the sandbox weakens browser isolation.
    public static SteamLaunch launch(File drive, String target, boolean safeMode) {
        return launch(drive, target, safeMode, null);
    }

    // The intent carries a comparison value only. Never execute a path from an intent.
    public static SteamLaunch launch(File drive, String target, boolean safeMode, String expectedClient) {
        File exe = client(drive);
        if (exe == null) throw new IllegalStateException(missingClient(drive));
        if (expectedClient != null && !exe.getAbsolutePath().equals(expectedClient))
            throw new IllegalStateException("Steam location changed during startup. Return to the launcher and check Choose Steam location.");
        String relative = drive.toPath().relativize(exe.toPath()).toString().replace('/', '\\');
        // ProcessHelper consumes backslash-space and preserves literal quotes.
        String command = ("C:\\" + relative).replace(" ", "\\ ");
        if (safeMode) command += " -cef-disable-sandbox -cef-disable-gpu";
        if ("steam".equals(target)) return new SteamLaunch(command, exe.getParentFile());
        if (target != null && target.startsWith("game:") && valid(target.substring(5)))
            return new SteamLaunch(command + " -applaunch " + target.substring(5), exe.getParentFile());
        throw new IllegalArgumentException("Invalid Steam target");
    }

    private static final Pattern PATH = Pattern.compile("^\\s*\"path\"\\s+\"([^\"]+)\"\\s*$", Pattern.CASE_INSENSITIVE);
    // Preserve the launcher’s title order within each group. IDs keep duplicate titles distinct.
    public static List<String> filterGames(Map<String,String> entries, Set<String> favourites,
                                            String query, boolean onlyFavourites) {
        String term=query.trim().toLowerCase(Locale.ROOT);
        List<String> first=new ArrayList<>(), rest=new ArrayList<>();
        for(Map.Entry<String,String> entry:entries.entrySet()){
            String id=entry.getKey();
            boolean favourite=favourites.contains(id);
            if(onlyFavourites && !favourite)continue;
            if(!term.isEmpty() && !id.contains(term)
                    && !entry.getValue().toLowerCase(Locale.ROOT).contains(term))continue;
            (favourite?first:rest).add(id);
        }
        first.addAll(rest);
        return first;
    }

    public static Map<String,String> installed(File drive) {
        return installed(drive,null,Collections.emptyList());
    }

    public static boolean hasGame(File drive,String id) {
        return hasGame(drive,id,Collections.emptyList());
    }

    public static boolean hasGame(File drive,String id,Iterable<String[]> mappings) {
        return valid(id) && installed(drive,id,mappings).containsKey(id);
    }

    // Empty means launchable. Only use Windows paths in game-specific diagnostics.
    public static String gameIssue(File drive, String id, Iterable<String[]> mappings) {
        if (!valid(id)) return "Invalid Steam app ID. Recreate the shortcut from Installed Steam games.";
        LibraryReport report = new LibraryReport();
        if (installed(drive,id,mappings,report).containsKey(id)) return "";
        if (!report.clientFound) return missingClient(drive);
        StringBuilder result = new StringBuilder("Steam game unavailable · App ID ").append(id);
        if (report.folders.containsKey(id))
            result.append("\nCheck the game folder ").append(report.folders.get(id));
        else if (report.manifestIssue != null)
            result.append("\n").append(report.manifestIssue);
        else result.append("\nNo usable appmanifest_").append(id).append(".acf found in the checked libraries.");
        if (!report.missing.isEmpty())
            result.append("\nUnavailable libraries · ").append(String.join(", ",report.missing))
                .append(". Check the drive mapping and reconnect storage.");
        return result.append("\nOpen Installed Steam games to rescan or verify the game in Steam.").toString();
    }

    public static Map<String,String> installed(File drive,Iterable<String[]> mappings) {
        return installed(drive,null,mappings);
    }

    public static final class LibraryReport {
        private boolean clientFound;
        private String manifestIssue;
        private final Map<String,String> drives = new HashMap<>();
        private final Set<String> missing = new TreeSet<>();

        private final Map<String,String> damaged = new LinkedHashMap<>();
        private void manifest(String id,String file,String reason,boolean shortcut) {
            String message=file+" — "+reason;
            if(shortcut)manifestIssue=message;
            else if(!drives.containsKey(id) && damaged.size()<8)damaged.putIfAbsent(id,message);
        }

        private final Map<String,String> absent = new TreeMap<>();
        private final Map<String,String> folders = new TreeMap<>();
        public String details() {
            StringBuilder text = new StringBuilder();
            if (!missing.isEmpty()) text.append("Unavailable libraries · ").append(String.join(", ",missing))
                .append("\nReconnect the drive or check Steam Storage settings.\n\n");
            if(!damaged.isEmpty()) {
                text.append("Steam installation records to check (up to eight)\n");
                for(String problem:damaged.values())text.append(problem).append("\n");
                text.append("Let Steam finish updating, then rescan. Keep the original files.\n\n");
            }
            for (String id : absent.keySet())
                text.append(absent.get(id)).append(" · App ID ").append(id).append("\n")
                    .append(folders.get(id)).append("\n\n");
            if (!absent.isEmpty()) text.append("Check the expected folders above. In Steam, open the game’s Properties → Installed Files → Verify integrity of game files.");
            return text.toString().trim();
        }
        public String driveOf(String id) { return drives.getOrDefault(id, ""); }
        public String warning() {
            String note = missing.isEmpty() ? "" : "Unavailable Steam libraries · " + String.join(", ",missing)
                + "\nCheck drive mappings and Steam Storage settings.";
            if(!damaged.isEmpty())note+=(note.isEmpty()?"":"\n")+"Check "+damaged.values().iterator().next();
            if (absent.isEmpty()) return note;
            return note + (note.isEmpty() ? "" : "\n") + "Game folder unavailable · " + absent.values().iterator().next()
                + (absent.size()>1 ? " (+" + (absent.size()-1) + " more)" : "") + "\nVerify game files in Steam.";
        }
    }

    public static Map<String,String> catalog(File drive,Iterable<String[]> mappings,LibraryReport report) {
        report.clientFound = false;
        report.manifestIssue = null;
        report.damaged.clear();
        report.drives.clear();
        report.missing.clear();
        report.absent.clear();
        report.folders.clear();
        return installed(drive,null,mappings,report);
    }

    private static Map<String,String> installed(File drive,String wanted,Iterable<String[]> mappings) {
        return installed(drive,wanted,mappings,new LibraryReport());
    }

    private static Map<String,String> installed(File drive,String wanted,Iterable<String[]> mappings,LibraryReport report) {
        File exe = client(drive);
        if (exe == null) return Collections.emptyMap();
        report.clientFound = true;
        File primary = child(exe.getParentFile(), "steamapps");
        if (Files.isSymbolicLink(primary.toPath())) {
            report.missing.add("C:");
            return Collections.emptyMap();
        }
        Map<String,String> games = scan(primary,wanted,report,"C:",drive);
        for (String id : games.keySet()) report.drives.put(id,"C:");
        if (wanted!=null && !games.isEmpty()) return games;
        File index = child(primary, "libraryfolders.vdf");
        if (Files.isSymbolicLink(index.toPath()) || !index.isFile() || index.length() > 1048576) return games;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(index), StandardCharsets.UTF_8))) {
            Map<String,File> roots = new HashMap<>();
            roots.put("C", drive);
            for (String[] mapping : mappings) {
                if (!mapping[0].matches("[D-Yd-y]")) continue;
                File target = new File(mapping[1]);
                if (target.isAbsolute()) roots.put(mapping[0].toUpperCase(Locale.ROOT), target);
            }
            Set<File> seen = new HashSet<>();
            seen.add(primary.getCanonicalFile());
            for (String line; seen.size() < 32 && (line = in.readLine()) != null;) {
                Matcher match = PATH.matcher(line);
                if (!match.matches()) continue;
                String path = match.group(1).replace("\\\\","/").replace('\\','/');
                if (path.length()<3 || path.length()>512 || hasControl(path) || !path.startsWith(":/",1) || path.contains("//")) continue;
                String letter = path.substring(0,1).toUpperCase(Locale.ROOT);
                if (!letter.matches("[C-Y]")) continue;
                File mapped = roots.get(letter);
                if (mapped == null || !mapped.isDirectory() || !mapped.canRead()) {
                    report.missing.add(letter+":");
                    continue;
                }
                try {
                    File root = mapped.getCanonicalFile();
                    File library = root;
                    for (String part : path.substring(3).split("/")) {
                        if (part.isEmpty()) continue;
                        if (part.equals(".") || part.equals("..") || part.indexOf(':')>=0) {
                            library = null;
                            break;
                        }
                        library = child(library,part);
                        if (!library.isDirectory() || Files.isSymbolicLink(library.toPath())) {
                            if (!Files.isSymbolicLink(library.toPath())) report.missing.add(letter+":");
                            library = null;
                            break;
                        }
                    }
                    if (library == null) continue;
                    if (!library.toPath().startsWith(root.toPath())) continue;
                    File apps = child(library,"steamapps");
                    if (Files.isSymbolicLink(apps.toPath())) continue;
                    apps = apps.getCanonicalFile();
                    if (apps.toPath().startsWith(root.toPath()) && seen.add(apps)) {
                        if (!apps.isDirectory() || !apps.canRead()) report.missing.add(letter+":");
                        else scan(apps,wanted,report,letter+":",root).forEach((id,title)->{
                            games.putIfAbsent(id,title);
                            report.drives.putIfAbsent(id,letter+":");
                        });
                    }
                    if (wanted!=null && !games.isEmpty()) return games;
                } catch (IOException ignored) { report.missing.add(letter+":"); }
            }
        } catch (IOException ignored) { report.missing.add("C:"); }
        return games;
    }

    static final Pattern FIELD=Pattern.compile("^\\s*\"(appid|name|StateFlags|installdir)\"\\s+\"([^\"]+)\"\\s*$",Pattern.CASE_INSENSITIVE);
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

    private static boolean hasControl(String value) {
        for(int i=0;i<value.length();i++)if(Character.isISOControl(value.charAt(i)))return true;
        return false;
    }

    private static final Pattern MANIFEST = Pattern.compile("appmanifest_[0-9]{1,10}\\.acf", Pattern.CASE_INSENSITIVE);

    public static Map<String,String> scan(File folder){
        return scan(folder,null,new LibraryReport(),"C:",folder);
    }

    private static Map<String,String> scan(File folder,String wanted,LibraryReport report,String drive,File root){
        Map<String,String> games=new TreeMap<>();
        if (Files.isSymbolicLink(folder.toPath())) return games;
        File common=child(folder,"common");
        // Wine filenames are case-insensitive. Resolve collisions exactly as child() does.
        Collection<File> files;
        if (wanted != null) {
            files = Collections.singletonList(child(folder,"appmanifest_"+wanted+".acf"));
        } else {
            File[] entries=folder.listFiles((d,n)->MANIFEST.matcher(n).matches());
            if (entries == null) return games;
            Map<String,File> unique = new HashMap<>();
            for (File entry : entries) {
                String key=entry.getName().toLowerCase(Locale.ROOT);
                if (!unique.containsKey(key) || key.equals(entry.getName())) unique.put(key,entry);
                else if (unique.get(key)!=null && !key.equals(unique.get(key).getName())) unique.put(key,null);
            }
            files=unique.values();
        }
        for(File f:files){
            if(f==null)continue;
            String fileId=wanted!=null?wanted:f.getName().substring("appmanifest_".length(),f.getName().length()-4);
            String label=drive+" · "+f.getName();
            if(Files.isSymbolicLink(f.toPath())){
                if(wanted!=null)report.manifest(fileId,label,"linked file skipped",true);
                continue;
            }
            if(!f.exists())continue;
            String issue=!f.isFile() || !f.canRead() ? "unreadable" : f.length()==0 ? "empty" :
                f.length()>1048576 ? "larger than 1 MiB" : null;
            if(issue!=null){
                report.manifest(fileId,label,issue,wanted!=null);
                continue;
            }
            try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(f),StandardCharsets.UTF_8.newDecoder()))){
                Map<String,String> fields=new HashMap<>();
                for(String line;(line=in.readLine())!=null;){
                    if(line.startsWith("\uFEFF"))line=line.substring(1);
                    Matcher m=FIELD.matcher(line);
                    if(m.matches())fields.putIfAbsent(m.group(1).toLowerCase(Locale.ROOT),m.group(2));
                }
                String id=fields.get("appid"),name=fields.get("name");
                if(!valid(id) || !id.equals(fileId) || name==null || name.length()>160 || hasControl(name)
                        || !fields.containsKey("stateflags")){
                    report.manifest(fileId,label,"incomplete or invalid installation record",wanted!=null);
                    continue;
                }
                int flags=Integer.parseUnsignedInt(fields.get("stateflags"));
                if((flags&4)==0) {
                    if(wanted!=null)report.manifest(fileId,label,"Steam has not marked this game installed",true);
                    continue;
                }
                String dir=fields.get("installdir");
                if(dir!=null){
                    if(dir.equals(".") || dir.equals("..") || dir.contains("/") || dir.contains("\\") || dir.contains(":")
                            || dir.length()>255 || hasControl(dir)){
                        report.manifest(fileId,label,"invalid game folder name",wanted!=null);
                        continue;
                    }
                    File game=Files.isSymbolicLink(common.toPath()) ? new File(common,dir) : child(common,dir);
                    if(Files.isSymbolicLink(common.toPath()) || Files.isSymbolicLink(game.toPath()) || !game.isDirectory() || !game.canRead()){
                        if(!report.drives.containsKey(id) && !report.absent.containsKey(id)){
                            report.absent.put(id,drive+" · "+name);
                            String relative=root.toPath().relativize(game.toPath()).toString().replace('/', '\\');
                            report.folders.put(id,drive+"\\"+relative);
                        }
                        continue;
                    }
                }
                report.absent.remove(id);
                report.folders.remove(id);
                report.damaged.remove(id);
                games.put(id,name);
            }catch(NumberFormatException invalid){
                report.manifest(fileId,label,"invalid installation state",wanted!=null);
            }catch(IOException|java.nio.file.InvalidPathException unavailable){
                report.manifest(fileId,label,"unreadable or invalid file",wanted!=null);
            }
        }
        return games;
    }
}
