package com.winlator.cmod.core;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

public final class SteamLibrary {
    static final Pattern FIELD=Pattern.compile("^\\s*\"(appid|name|StateFlags)\"\\s+\"([^\"]+)\"\\s*$",Pattern.CASE_INSENSITIVE);
    public static boolean valid(String id){return id!=null && id.matches("[1-9][0-9]{0,9}") && Long.parseLong(id)<=4294967295L;}
    public static boolean directLaunch(String target, boolean enabled, int override) {
        boolean game = target != null && target.startsWith("game:") && valid(target.substring(5));
        if (game && (override == 1 || override == 2)) enabled = override == 1;
        return enabled && (game || "steam".equals(target) || "import".equals(target) || "probe".equals(target));
    }

    public static String wineCommand(boolean direct, String size, String command) {
        return (direct ? "wine " : "wine explorer /desktop=shell," + size + " ") + command;
    }

    public static String skipMenuBuilder(String overrides) {
        if (overrides.toLowerCase(Locale.ROOT).contains("winemenubuilder")) return overrides;
        return overrides + (overrides.isEmpty() || overrides.endsWith(";") ? "" : ";") + "winemenubuilder.exe=";
    }

    public static Map<String,String> scan(File folder){
        Map<String,String> games=new TreeMap<>();
        File[] files=folder.listFiles((d,n)->n.matches("appmanifest_[0-9]{1,10}\\.acf"));
        if(files==null)return games;
        for(File f:files){
            if(!f.isFile()||f.length()>1048576)continue;
            try(BufferedReader in=new BufferedReader(new InputStreamReader(new FileInputStream(f),StandardCharsets.UTF_8))){
                Map<String,String> fields=new HashMap<>();
                for(String line;(line=in.readLine())!=null;){
                    Matcher m=FIELD.matcher(line);
                    if(m.matches())fields.putIfAbsent(m.group(1).toLowerCase(Locale.ROOT),m.group(2));
                }
                String id=fields.get("appid"),name=fields.get("name");
                if(valid(id)&&name!=null&&name.length()<=160&&f.getName().equals("appmanifest_"+id+".acf")
                    &&(Integer.parseInt(fields.getOrDefault("stateflags","0"))&4)!=0)games.put(id,name);
            }catch(IOException|NumberFormatException ignored){}
        }
        return games;
    }
}
