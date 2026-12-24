import com.winlator.cmod.core.StartupAttempt;
import com.winlator.cmod.core.StartupAttempt.Step;

public class StartupAttemptTest {
    public static void main(String[] args) {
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
                if(StartupAttempt.interrupted(previous.replace("|"+step.name()+"|","|bogus|"))!=null)
                    throw new AssertionError("invalid step");
            }
        }
        System.out.println("Interrupted launch, all saved stages, stale writers and privacy passed");
    }
}
