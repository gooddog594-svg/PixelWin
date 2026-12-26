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

    // A mapped window class is a clue, never proof of login or a working game.
    public static final int DRAWN=1, CLIENT=2, HELPER=4, SETUP=8;
    public static int windowFlag(String wmClass) {
        if(wmClass==null || wmClass.length()>256)return 0;
        int flags=0;
        for(String value:wmClass.split("\0")){
            if("steam.exe".equalsIgnoreCase(value) || "steam".equalsIgnoreCase(value))flags|=CLIENT;
            else if("steamwebhelper.exe".equalsIgnoreCase(value))flags|=HELPER;
            else if("steamsetup.exe".equalsIgnoreCase(value))flags|=SETUP;
        }
        return flags;
    }

    public static String windowReport(int flags) {
        String frame=(flags&DRAWN)==0 ? "No application frame recorded." : "A Windows application drew a window.";
        StringBuilder result=new StringBuilder(frame);
        if((flags&SETUP)!=0)result.append("\nSteamSetup.exe window detected.");
        if((flags&HELPER)!=0)result.append("\nSteam WebHelper window detected.");
        if((flags&CLIENT)!=0)result.append("\nSteam client window detected. Sign-in status is unknown.");
        else result.append("\nNo Steam client window identified. Window names can vary. Check Steam’s update log if available.");
        return result.toString();
    }

    // A Wine desktop or installer frame may precede an interrupted setup.
    public static boolean setupReachedClient(java.io.File drive,String pending,String session,int flags) {
        return pending!=null && !pending.isEmpty() && pending.equals(session)
            && (flags & (DRAWN|CLIENT))==(DRAWN|CLIENT)
            && SteamLibrary.savedIssue(drive).isEmpty() && SteamLibrary.hasUI(drive);
    }

    public static String sessionReport(int flags,String summary) {
        String report=windowReport(flags);
        if(summary==null || summary.isEmpty())return report;
        return report+"\n\nObserved during startup\n"+summary
            +"\nThese messages can also come from other programs in this session.";
    }

    public final String token, target, version;
    public final long started, elapsedSeconds;
    private final long origin=System.nanoTime();
    public final Step step;
    public final boolean diagnostics;

    public StartupAttempt(String target, String version, boolean diagnostics) {
        this(PROCESS + "/" + UUID.randomUUID(), SteamLibrary.retryLabel(target)==null ? "" : target,
                version, System.currentTimeMillis(), Step.WINDOWS, diagnostics, -1);
    }

    private StartupAttempt(String token, String target, String version, long started, Step step, boolean diagnostics, long elapsedSeconds) {
        this.elapsedSeconds=elapsedSeconds;
        this.token=token;
        this.target=target;
        this.version=version;
        this.started=started;
        this.step=step;
        this.diagnostics=diagnostics;
    }

    public String encode(Step current) {
        return String.join("|", token, target, version, Long.toString(started), current.name(), diagnostics?"1":"0",
                Long.toString(Math.max(0,(System.nanoTime()-origin)/1_000_000_000L)));
    }

    public boolean owns(String saved) {
        return saved != null && saved.startsWith(token+"|");
    }

    public static StartupAttempt interrupted(String saved) {
        if (saved==null || saved.length()>256 || saved.startsWith(PROCESS+"/")) return null;
        String[] fields=saved.split("\\|",-1);
        if ((fields.length!=6 && fields.length!=7) || !fields[0].matches("[a-f0-9-]{36}/[a-f0-9-]{36}")
                || (!fields[1].isEmpty() && SteamLibrary.retryLabel(fields[1])==null)
                || !fields[2].matches("[a-zA-Z0-9._+-]{1,48}") || !fields[5].matches("[01]")) return null;
        try {
            long time=Long.parseLong(fields[3]);
            long seconds=fields.length==7 ? Long.parseLong(fields[6]) : -1;
            if(time<=0 || seconds < -1 || seconds > 604800)return null;
            return new StartupAttempt(fields[0],fields[1],fields[2],time,Step.valueOf(fields[4]),"1".equals(fields[5]),seconds);
        } catch(IllegalArgumentException invalid) { return null; }
    }

    public String report() {
        String timing=elapsedSeconds<0?"":" · "+elapsedSeconds+" s after launch";
        return SteamLibrary.startupReport(target,step.label+timing,
            "PixelWin stopped before recording a Windows application window. This is the last saved step. "
            +"The cause is unknown. Run Check startup files before retrying.",diagnostics);
    }
}
