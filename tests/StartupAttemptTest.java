import com.winlator.cmod.core.StartupAttempt;
import com.winlator.cmod.core.StartupAttempt.Step;

public class StartupAttemptTest {
    public static void main(String[] args) {
        int flags=StartupAttempt.windowFlag("SteamWebHelper.exe\0Other");
        String helper=StartupAttempt.windowReport(flags|StartupAttempt.DRAWN);
        if(!helper.contains("WebHelper") || !helper.contains("No Steam client") || !helper.contains("drew"))
            throw new AssertionError(helper);
        for(String unknown:new String[]{"Steam.exe.bak","My Steam","C:/private/steam.exe",null,"x".repeat(257)})
            if(StartupAttempt.windowFlag(unknown)!=0)throw new AssertionError("false match");
        flags|=StartupAttempt.windowFlag("private\0STEAM.EXE\0")|StartupAttempt.windowFlag("steamsetup.exe");
        String report=StartupAttempt.windowReport(flags);
        if(!report.contains("Steam client window detected") || !report.contains("SteamSetup.exe")
                || report.contains("private") || report.contains("No Steam client"))throw new AssertionError(report);
        String issue=com.winlator.cmod.core.SteamLibrary.launchFileHint(
            "err:module:import_dll Library sample.dll (which is needed by C:/private/Steam.exe) not found");
        String session=StartupAttempt.sessionReport(StartupAttempt.DRAWN,issue);
        if(!session.contains("sample.dll") || session.contains("private")
            || StartupAttempt.sessionReport(0,"").contains("sample.dll"))throw new AssertionError(session);
        System.out.println("Steam window flags distinguish helper, setup, client and generic frames");
        for(String target:new String[]{"desktop","steam","game:42","setup","C:/private/Game.exe","game:42 -bad"}){
            StartupAttempt attempt=new StartupAttempt(target,"0.1.63-dev",true);
            for(Step step:Step.values()){
                String saved=attempt.encode(step);
                if(!attempt.owns(saved) || StartupAttempt.interrupted(saved)!=null || saved.contains("private"))
                    throw new AssertionError("live attempt");
                if(new StartupAttempt(target,"0.1.63-dev",false).owns(saved)) throw new AssertionError("stale writer");
                String previous="00000000-0000-0000-0000-000000000000"+saved.substring(36);
                StartupAttempt restored=StartupAttempt.interrupted(previous);
                if(restored==null || restored.step!=step || !restored.diagnostics || restored.started!=attempt.started
                    || !restored.report().contains(step.label) || restored.report().contains("private"))
                    throw new AssertionError(previous);
                if(restored.elapsedSeconds<0 || !restored.report().contains("s after launch"))throw new AssertionError("timing");
                String old=previous.substring(0,previous.lastIndexOf('|'));
                if(StartupAttempt.interrupted(old).elapsedSeconds!=-1 || StartupAttempt.interrupted(old+"|-2")!=null)
                    throw new AssertionError("old record or invalid duration");
                if(StartupAttempt.interrupted(previous.replace("|"+step.name()+"|","|bogus|"))!=null)
                    throw new AssertionError("invalid step");
            }
        }
        System.out.println("Interrupted launch, all saved stages, stale writers and privacy passed");
    }
}
