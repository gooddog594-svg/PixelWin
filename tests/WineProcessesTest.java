package com.winlator.cmod.core;

import java.nio.file.*;
import java.util.*;

public class WineProcessesTest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("proc-test");
        try {
            String[] names = {"wine.exe", "wine", "wineserver", "GAME.EXE", "executor", "", "wine-self", "launcher"};
            for (int i=0; i<names.length; i++) {
                Path dir = Files.createDirectory(root.resolve(Integer.toString(i)));
                Files.writeString(dir.resolve("comm"), names[i]);
            }
            for (int pid : new int[]{11,12,13}) {
                Path dir=Files.createDirectory(root.resolve(Integer.toString(pid)));
                Files.writeString(dir.resolve("comm"),"LongRunningGame");
            }
            Files.writeString(root.resolve("11/cmdline"),"LongRunningGame.EXE\0-windowed\0");
            Files.writeString(root.resolve("12/cmdline"),"LongRunningGame\0argument.exe\0");
            Files.createDirectory(root.resolve("10"));
            Files.createDirectory(root.resolve("self"));
            if (!WineProcesses.scan(root.resolve("missing").toFile(),6).isEmpty()) throw new AssertionError();
            for (int i=0; i<200; i++) {
                List<String> ids = WineProcesses.scan(root.toFile(),6);
                Collections.sort(ids);
                if (!ids.equals(List.of("1","11","2","3"))) throw new AssertionError(ids);
            }
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path p:paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
        System.out.println("200 process scans passed");
    }
}
