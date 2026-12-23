package com.winlator.cmod.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.Map;

/** Selective repair for the stock Lite image. The caller must verify the pack first. */
public final class RuntimeRepair {
    private RuntimeRepair() {}

    public interface Extractor {
        boolean extract(String asset, File stage, Map<String, File> selected) throws IOException;
    }

    /** A missing runtime directory needs full setup, not just the six entry points. */
    public static boolean canRepair(File image) throws IOException {
        boolean complete = true;
        for (String relative : StartupCheck.requiredFiles()) {
            File target = new File(image, relative);
            for (File file = target; file != null; file = file.getParentFile()) {
                if (Files.isSymbolicLink(file.toPath()))
                    throw new IOException("Cannot repair /" + relative + " through a symbolic link.");
                if (file.equals(image)) break;
            }
            if (!target.getParentFile().isDirectory()) complete = false;
            if (target.exists() && !target.isFile())
                throw new IOException("A folder or special file blocks /" + relative + ".");
        }
        return complete;
    }

    public static int restore(File image, Extractor extractor) throws IOException {
        return restore(image, extractor, false);
    }

    public static int restoreVerified(File image, Extractor extractor) throws IOException {
        return restore(image, extractor, true);
    }

    private static int restore(File image, Extractor extractor, boolean verify) throws IOException {
        if (!canRepair(image)) throw new IOException("Runtime directories are missing. Run full setup.");
        Map<String, File> repair = new LinkedHashMap<>();
        Map<String, Map<String, File>> archives = new LinkedHashMap<>();
        Path stage = Files.createTempDirectory(image.getParentFile().toPath(), "pw-repair-");
        try {
            for (String relative : StartupCheck.requiredFiles()) {
                File original = new File(image, relative);
                if ((verify ? StartupCheck.integrityProblem(original, relative)
                        : StartupCheck.problem(original, relative)) == null) continue;
                boolean wine = relative.startsWith(StartupCheck.PROTON);
                String asset = wine ? "proton-9.0-arm64ec.txz" : "imagefs.txz";
                String entry = wine ? relative.substring(StartupCheck.PROTON.length()) : relative;
                // Flat unique names keep both ntdll.dll files separate.
                File temp = stage.resolve(Integer.toString(repair.size())).toFile();
                repair.put(relative, temp);
                archives.computeIfAbsent(asset, key -> new LinkedHashMap<>()).put(entry, temp);
            }
            for (Map.Entry<String, Map<String, File>> group : archives.entrySet()) {
                if (!extractor.extract(group.getKey(), stage.toFile(), group.getValue()))
                    throw new IOException("Could not read " + group.getKey() + ". Check free space and retry.");
            }
            // Do not touch the live image until every replacement has arrived intact.
            for (Map.Entry<String, File> item : repair.entrySet()) {
                String issue = verify ? StartupCheck.integrityProblem(item.getValue(), item.getKey())
                        : StartupCheck.problem(item.getValue(), item.getKey());
                if (issue != null || Files.isSymbolicLink(item.getValue().toPath()))
                    throw new IOException("Cannot restore /" + item.getKey() + " — "
                            + (issue != null ? issue : "unexpected link"));
            }
            if (!canRepair(image)) throw new IOException("Runtime changed during repair. Retry setup.");
            for (Map.Entry<String, File> item : repair.entrySet()) {
                Path target = image.toPath().resolve(item.getKey());
                Files.move(item.getValue().toPath(), target, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            }
            String remaining = verify ? StartupCheck.integrityIssues(image) : StartupCheck.runtimeIssues(image);
            if (!remaining.isEmpty()) throw new IOException("Still needs repair\n" + remaining);
            return repair.size();
        } finally {
            for (File temp : repair.values()) Files.deleteIfExists(temp.toPath());
            Files.deleteIfExists(stage);
        }
    }
}
