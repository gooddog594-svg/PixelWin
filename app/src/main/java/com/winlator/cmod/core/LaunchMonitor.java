package com.winlator.cmod.core;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

public final class LaunchMonitor {
    private LaunchMonitor() {}

    public static Process start(ProcessBuilder builder, Callback<String> warning) throws IOException {
        final Process process;
        try {
            process = builder.start();
        } catch (IOException | SecurityException failure) {
            if (warning != null) warning.call("Android could not start " + builder.command().get(0)
                + "\nWorking folder: " + builder.directory() + "\n" + failure.getMessage());
            throw failure;
        }
        if (warning != null) {
            new Thread(() -> {
                try {
                    if (!process.waitFor(60, TimeUnit.SECONDS)) return;
                    int code = process.exitValue();
                    if (code != 0) warning.call("The Wine launch process exited within one minute with code " + code + ".");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }, "PixelWin-launch-monitor").start();
        }
        return process;
    }
}
