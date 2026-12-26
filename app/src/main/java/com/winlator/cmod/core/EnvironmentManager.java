package com.winlator.cmod.core;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public final class EnvironmentManager {
    private static volatile Map<String, String> latest = Collections.emptyMap();

    // Return this launch's snapshot directly. Reading the global value back
    // could pick up an audio service launch between setEnvVars and exec.
    public static Map<String, String> setEnvVars(String[] envp) {
        Map<String, String> values = new HashMap<>();
        if (envp != null) {
            for (String entry : envp) {
                int separator = entry.indexOf('=');
                if (separator > 0)
                    values.put(entry.substring(0, separator), entry.substring(separator + 1));
            }
        }
        Map<String, String> snapshot = Collections.unmodifiableMap(values);
        latest = snapshot;
        return snapshot;
    }

    public static Map<String, String> getEnvVars() {
        return new HashMap<>(latest);
    }
}
