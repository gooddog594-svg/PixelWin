package com.pixelwin.launchertest;

import android.app.Instrumentation;
import android.content.Context;
import android.os.Bundle;
import com.winlator.cmod.core.RuntimePack;
import com.winlator.cmod.core.StartupCheck;
import com.winlator.cmod.core.StartupAttempt;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

// Separate CI-only instrumentation, signed with the disposable emulator key.
// No guest binaries are installed or launched. Never overwrite an existing environment.
public final class LauncherFixture extends Instrumentation {
    @Override public void onCreate(Bundle args) {
        super.onCreate(args);
        start();
    }

    private static void sparse(Path path,long length) throws IOException {
        Files.createDirectories(path.getParent());
        Files.createFile(path);
        try(RandomAccessFile out=new RandomAccessFile(path.toFile(),"rw")){
            out.setLength(length);
        }
    }

    private static void write(Path path,byte[] data) throws IOException {
        Files.createDirectories(path.getParent());
        Files.write(path,data,StandardOpenOption.CREATE_NEW);
    }

    private static byte[] header(boolean dll) {
        ByteBuffer b=ByteBuffer.allocate(1024).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort(0,(short)0x5a4d).putInt(60,128).putInt(128,0x4550);
        b.putShort(132,(short)0x14c).putShort(134,(short)1).putShort(148,(short)224);
        b.putShort(150,(short)(dll?0x2002:2)).putShort(152,(short)0x10b);
        b.putInt(392,512).putInt(396,512);
        return b.array();
    }

    @Override public void onStart(){
        Bundle result=new Bundle();
        try {
            Context app=getTargetContext();
            File root=app.getFilesDir();
            Path image=root.toPath().resolve("imagefs");
            if(Files.exists(image.resolve("home")) || app.getSharedPreferences("LiteActivity",0).contains("lite"))
                throw new IOException("Expected a fresh emulator");
            Path archive=app.getNoBackupFilesDir().toPath().resolve(
                "lite-a106e46f3da92263df269fcd1e2b4712b3a35f89e0aaa202e2b6821ab64a1fda.zip");
            sparse(archive,RuntimePack.FULL);
            write(image.resolve(".winlator/.img_version"),"24".getBytes());
            for(String name:StartupCheck.requiredFiles()){
                Path file=image.resolve(name);
                sparse(file,StartupCheck.expectedSize(name));
                if(name.contains("/bin/") && !file.toFile().setExecutable(true,true))
                    throw new IOException("Fixture permissions");
            }
            Path other=image.resolve("home/xuser-8");
            write(other.resolve(".container"),"{\"name\":\"Restore test\",\"wineVersion\":\"proton-9.0-arm64ec\",\"screenSize\":\"1280x720\"}".getBytes());
            Files.createDirectories(other.resolve(".wine/drive_c/windows"));
            Path home=image.resolve("home/xuser-7");
            write(home.resolve(".container"),"{\"name\":\"Recovery test\",\"wineVersion\":\"proton-9.0-arm64ec\",\"screenSize\":\"1280x720\"}".getBytes());
            Path drive=home.resolve(".wine/drive_c");
            Files.createDirectories(drive.resolve("windows"));
            write(drive.resolve("users/xuser/Saved Games/Test Game/slot.sav"),new byte[]{1,2,3});
            Path steam=drive.resolve("My Games/Valve");
            write(steam.resolve("Steam.exe"),header(false));
            write(steam.resolve("SteamUI.dll"),header(true));
            write(home.resolve(".wine/user.reg"),"[Software\\\\Valve\\\\Steam] 1234\n\"SteamPath\"=\"C:/My Games/Valve\"\n".getBytes());
            Path apps=steam.resolve("SteamApps");
            write(apps.resolve("AppManifest_10.ACF"),("\"appid\" \"10\"\n\"name\" \"Fixture Game\"\n"
                +"\"StateFlags\" \"4\"\n\"installdir\" \"Demo\"").getBytes());
            Files.createDirectories(apps.resolve("Common/Demo"));
            write(apps.resolve("appmanifest_27.acf"),new byte[0]);
            if(!app.getSharedPreferences("LiteActivity",0).edit().putInt("lite",7)
                .putBoolean("win10-7",true).putBoolean("display013",true)
                .putBoolean("pendingSetup:7",true).putString("setupGeneration:7","new").commit())
                throw new IOException("Lite preferences");
            if(!app.getSharedPreferences("startup",0).edit().putString("setupSession:7","new")
                .putInt("steamWindows:7",StartupAttempt.DRAWN|StartupAttempt.HELPER)
                .putLong("steamAttempt:7",System.currentTimeMillis()).commit())
                throw new IOException("Session preferences");
            result.putString("fixture","ready");
            finish(-1,result);
        }catch(Throwable failure){
            result.putString("fixture",failure.toString());
            finish(0,result);
        }
    }
}
