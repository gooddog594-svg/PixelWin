package com.winlator.cmod.core;

import java.io.*;
import java.util.ArrayList;
import java.util.Locale;

final class WineProcesses {
    // Linux comm can truncate the .exe suffix at 15 bytes. Check argv[0] only.
    private static boolean truncatedExe(File proc, String pid) throws IOException {
        try (BufferedReader reader = new BufferedReader(new FileReader(new File(proc, pid + "/cmdline")), 256)) {
            StringBuilder first = new StringBuilder();
            for (int i=0; i<4096; i++) {
                int c=reader.read();
                if (c<=0) return first.toString().toLowerCase(Locale.ROOT).endsWith(".exe");
                first.append((char)c);
            }
            return false;
        }
    }

    static ArrayList<String> scan(File proc, int self) {
        ArrayList<String> result = new ArrayList<>();
        String[] entries = proc.list();
        if (entries == null) return result;
        String ownPid = Integer.toString(self);
        for (String pid : entries) {
            if (pid.isEmpty() || pid.equals(ownPid) || !Character.isDigit(pid.charAt(0))) continue;
            try {
                if (Integer.parseInt(pid) <= 0) continue;
            } catch (NumberFormatException invalid) {
                continue;
            }
            // Read only the kernel's short process name. Tasks can exit during the scan.
            try (BufferedReader reader = new BufferedReader(new FileReader(new File(proc, pid + "/comm")), 64)) {
                String line = reader.readLine();
                if (line == null) continue;
                String name = line.toLowerCase(Locale.ROOT);
                if (name.startsWith("wine") || name.endsWith(".exe")
                        || (line.length()==15 && truncatedExe(proc,pid))) result.add(pid);
            } catch (IOException | SecurityException unavailable) {
                // Gone or inaccessible on this Android build.
            }
        }
        return result;
    }
}
