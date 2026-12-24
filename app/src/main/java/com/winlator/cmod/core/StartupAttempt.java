package com.winlator.cmod.core;

import java.util.UUID;

// Only fixed labels, version, time, process/attempt identifiers and validated
// launch targets are stored. Never save a Wine command or game folder here.
public final class StartupAttempt {
    private static final String PROCESS = UUID.randomUUID().toString();
    public enum Step {
        WINDOWS("Preparing Windows"),
        SELECT("Selecting Windows environment"),
        FILES("Preparing Wine files"),
        INPUT("Installing input libraries"),
        GRAPHICS("Preparing graphics drivers"),
        AUDIO("Preparing audio"),
        ENVIRONMENT("Starting the Windows environment"),
        CPU("Preparing CPU translation"),
        SERVICES("Starting Windows services"),
        WINDOW("Waiting for the first Windows application window");

        public final String label;
        Step(String label) { this.label = label; }
    }

    public final String token, target, version;
    public final long started;
    public final Step step;
    public final boolean diagnostics;

    public StartupAttempt(String target, String version, boolean diagnostics) {
        this(PROCESS + "/" + UUID.randomUUID(), SteamLibrary.retryLabel(target)==null ? "" : target,
                version, System.currentTimeMillis(), Step.WINDOWS, diagnostics);
    }

    private StartupAttempt(String token, String target, String version, long started, Step step, boolean diagnostics) {
        this.token=token;
        this.target=target;
        this.version=version;
        this.started=started;
        this.step=step;
        this.diagnostics=diagnostics;
    }

    public String encode(Step current) {
        return String.join("|", token, target, version, Long.toString(started), current.name(), diagnostics?"1":"0");
    }

    public boolean owns(String saved) {
        return saved != null && saved.startsWith(token+"|");
    }

    public static StartupAttempt interrupted(String saved) {
        if (saved==null || saved.length()>256 || saved.startsWith(PROCESS+"/")) return null;
        String[] fields=saved.split("\\|",-1);
        if (fields.length!=6 || !fields[0].matches("[a-f0-9-]{36}/[a-f0-9-]{36}")
                || (!fields[1].isEmpty() && SteamLibrary.retryLabel(fields[1])==null)
                || !fields[2].matches("[a-zA-Z0-9._+-]{1,48}") || !fields[5].matches("[01]")) return null;
        try {
            long time=Long.parseLong(fields[3]);
            if(time<=0)return null;
            return new StartupAttempt(fields[0],fields[1],fields[2],time,Step.valueOf(fields[4]),"1".equals(fields[5]));
        } catch(IllegalArgumentException invalid) { return null; }
    }

    public String report() {
        return SteamLibrary.startupReport(target,step.label,
            "PixelWin stopped before recording a Windows application window. This is the last saved step. "
            +"The cause is unknown. Run Check startup files before retrying.",diagnostics);
    }
}
