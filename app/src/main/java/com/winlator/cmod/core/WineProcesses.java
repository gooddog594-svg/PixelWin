package com.winlator.cmod.core;

import java.io.*;
import java.util.ArrayList;
import java.util.Locale;

final class WineProcesses {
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
                if (name.startsWith("wine") || name.endsWith(".exe")) result.add(pid);
            } catch (IOException | SecurityException unavailable) {
                // Gone or inaccessible on this Android build.
            }
        }
        return result;
    }
}
