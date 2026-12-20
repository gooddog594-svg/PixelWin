package com.winlator.cmod.core;
import android.content.Context;
import java.io.*;
import java.util.zip.*;
public final class RuntimeStore {
    public static final String URL="https://github.com/coffincolors/winlator/releases/download/cmod_v13.1/Winlator-Cmod-v13.1.1.apk";
    public static final String SHA="a106e46f3da92263df269fcd1e2b4712b3a35f89e0aaa202e2b6821ab64a1fda";
    public static File file(Context c){return new File(c.getNoBackupFilesDir(),"lite-"+SHA+".zip");}
    private static ZipFile zip;
    public static synchronized void closeArchive()throws IOException{
        if(zip!=null){
            try{zip.close();}finally{zip=null;}
        }
    }
    public static synchronized InputStream open(Context c,String path)throws IOException{
        if(!path.endsWith(".txz") && !path.endsWith(".tzst")) return c.getAssets().open(path);
        if(zip==null)zip=new ZipFile(file(c));
        ZipEntry entry=zip.getEntry("assets/"+path);
        if(entry==null)throw new FileNotFoundException(path);
        return zip.getInputStream(entry);
    }
}
