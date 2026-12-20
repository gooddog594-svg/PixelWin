package com.winlator.cmod.core;
public final class OutputScale {
    // Profile positions are saved in Steam preferences. Append new choices only.
    private static final int[] CAPS = {30, 40, 60, 0, 50, 20, 45, 80, 90, 120};
    private static final String[] RESOLUTIONS = {"960x540", "1024x576", "1152x648", "1280x720"};
    public static String[] resolutions() {
        return RESOLUTIONS.clone();
    }
    public static String gameSize(String global, int choice) {
        return choice > 0 && choice <= RESOLUTIONS.length ? RESOLUTIONS[choice - 1] : global;
    }
    public static int cap(int profile) {
        return CAPS[profile];
    }

    public static String withCap(String config, int profile) {
        String entry = "framerate=" + cap(profile);
        if (config == null || config.isEmpty()) return entry;
        if (config.startsWith("framerate=") || config.contains(",framerate="))
            return config.replaceAll("(^|,)framerate=[^,]*", "$1" + entry);
        return config + "," + entry;
    }

    /** Preserve a lower configured cap; never raise the cap to 30. */
    public static String batteryCap(String config) {
        if (config != null) {
            for (String entry : config.split(",")) if (entry.startsWith("framerate=")) {
                try {
                    int fps = Integer.parseInt(entry.substring("framerate=".length()));
                    if (fps > 0 && fps <= 30) return config;
                } catch (NumberFormatException ignored) {}
            }
        }
        return withCap(config, 0);
    }

    public static float sessionBrightness(int choice) {
        return switch (choice) {
            case 1 -> 0.25f;
            case 2 -> 0.40f;
            case 3 -> 0.60f;
            case 4 -> 0.80f;
            default -> -1f; // Android default; no persistent system setting change
        };
    }

    public static boolean nativeSize(int width, int height, int guestWidth, int guestHeight, float zoom) {
        return width > 0 && height > 0 && width == guestWidth && height == guestHeight && zoom == 1f;
    }

    public static int fitUnit(int width,int height){
        return Math.min(width/16,height/9);
    }
    public static int outputUnit(int status){
        return status>=3?80:status>=2?100:120;
    }
    public static int gameCeiling(int global, int choice) {
        return switch (choice) {
            case 1 -> 720;
            case 2 -> 900;
            case 3 -> 1080;
            default -> global;
        };
    }

    public static boolean gameToggle(boolean global, int choice) {
        return choice == 1 || (choice != 2 && global);
    }

    public static int limitedUnit(int status, int ceiling){
        int max = ceiling == 720 ? 80 : ceiling == 900 ? 100 : 120;
        return Math.min(max, outputUnit(status));
    }
    public static int percent(int status){
        return status>=3?65:status>=2?80:100;
    }
    public static int pixels(int length,int status){
        return Math.max(2,(length*percent(status)/100)&~1);
    }
}
