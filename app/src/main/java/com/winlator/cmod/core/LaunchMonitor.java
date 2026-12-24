package com.winlator.cmod.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

public final class LaunchMonitor {
    private LaunchMonitor() {}

    public static Process start(ProcessBuilder builder, Callback<String> warning) throws IOException {
        return start(builder, warning, null);
    }

    public static Process start(ProcessBuilder builder, Callback<String> warning,
                                Callback<String> debug) throws IOException {
        final Process process;
        try {
            process = builder.start();
        } catch (IOException | SecurityException failure) {
            if (warning != null) warning.call("Android could not start " + builder.command().get(0)
                + "\nWorking folder: " + builder.directory() + "\n" + failure.getMessage());
            throw failure;
        }
        FailureHint hint = new FailureHint();
        hint.enabled = warning != null;
        Thread stderr = new Thread(() -> drain(process.getErrorStream(), hint, debug), "PixelWin-stderr");
        if (warning != null || debug != null) stderr.start();
        if (warning != null) {
            new Thread(() -> {
                try {
                    if (!process.waitFor(60, TimeUnit.SECONDS)) return;
                    int code = process.exitValue();
                    if (code != 0) {
                        // A child may inherit the pipe. Never wait indefinitely for EOF.
                        stderr.join(350);
                        String detail = hint.message;
                        warning.call("The Wine launch process exited within one minute with code " + code + "."
                                + (detail.isEmpty() ? "" : "\n\n" + detail));
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                } finally {
                    hint.enabled = false;
                    hint.message = "";
                }
            }, "PixelWin-launch-monitor").start();
        }
        return process;
    }

    private static final class FailureHint {
        volatile String message = "";
        volatile boolean enabled = true;

        void accept(String line) {
            if (!enabled) return;
            String summary = SteamLibrary.launchFileHint(line);
            if (!summary.isEmpty() && (message.isEmpty() || summary.startsWith("Missing native")
                    || summary.contains("• Missing "))) message = summary;
        }
    }

    // Bound individual lines even when a broken guest writes without a newline.
    private static void drain(InputStream input, FailureHint hint, Callback<String> debug) {
        try (InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            char[] buffer = new char[4096];
            StringBuilder line = new StringBuilder();
            for (int count; (count=reader.read(buffer))!=-1;) {
                if (!hint.enabled && debug==null) { line.setLength(0); continue; }
                for (int i=0;i<count;i++) {
                    char c=buffer[i];
                    if (c!='\n' && c!='\r') {
                        if (line.length()<4096) line.append(c);
                    } else if (line.length()>0) {
                        deliver(line.toString(), hint, debug);
                        line.setLength(0);
                    }
                }
            }
            if (line.length()>0) deliver(line.toString(), hint, debug);
        } catch (IOException closed) {
            // The process can close the stream during shutdown.
        }
    }

    private static void deliver(String line, FailureHint hint, Callback<String> debug) {
        hint.accept(line);
        if (debug!=null) {
            try { debug.call(line); }
            catch (RuntimeException ignored) { /* A detached log viewer must not stall Wine. */ }
        }
    }
}
