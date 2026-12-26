package com.winlator.cmod;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.core.LiteRecovery;
import com.winlator.cmod.core.SaveBackup;
import com.winlator.cmod.core.SteamLibrary;
import java.io.*;
import java.util.ArrayList;
import java.util.List;

/** Android document picker operations for one explicitly selected local save folder. */
final class SaveTools {
    private static final int EXPORT=111, RESTORE=112;
    private final LiteActivity host;
    private String ticket, selection;

    SaveTools(LiteActivity host){this.host=host;}

    void saveState(Bundle state){
        state.putString("saveTicket",ticket);
        state.putString("saveFolder",selection);
    }

    void loadState(Bundle state){
        if(state==null)return;
        ticket=state.getString("saveTicket");
        selection=state.getString("saveFolder");
    }

    private Container active(int request){
        int id=host.getPreferences(0).getInt("lite",-1);
        if(id<=0)return null;
        if(host.lite!=null)return host.lite.id==id?host.lite:null;
        // If the runtime archive broke, still allow exporting an intact Wine home.
        if(request!=EXPORT)return null;
        return new ContainerManager(host).getContainerById(id);
    }

    private static File drive(Container c){
        return new File(c.getRootDir(),".wine/drive_c");
    }

    private String identity(Container c,int request){
        if(c==null)return null;
        String key=LiteRecovery.importDestination(c.getRootDir(),c.id,request);
        if(key==null)return null;
        File exe=SteamLibrary.client(drive(c));
        return key+"|"+(exe==null?"":exe.getAbsolutePath());
    }

    private Container checked(int request,String expected){
        Container c=active(request);
        if(expected!=null && expected.equals(identity(c,request)))return c;
        host.notice("Windows environment or Steam location unavailable or changed. Reopen the save tools.");
        return null;
    }

    void show(){
        boolean exportOnly=host.lite==null;
        AlertDialog.Builder menu=new AlertDialog.Builder(host)
            .setTitle("Local game saves")
            .setMessage("Close the game first. Choose one folder in Saved Games, Documents\\My Games or Steam’s per-game remote folders. Linked folders and other save locations are excluded.\n\nZIP files are not encrypted. They may contain personal details and Steam account numbers. Choose private storage.")
            .setPositiveButton("Back up",(d,w)->chooseFolder())
            .setNegativeButton("Cancel",null);
        if(!exportOnly)menu.setNeutralButton("Check or restore",(d,w)->pick(RESTORE,null));
        menu.show();
    }

    private void chooseFolder(){
        Container c=active(EXPORT);
        String current=identity(c,EXPORT);
        if(checked(EXPORT,current)==null)return;
        List<String> names=new ArrayList<>();
        host.task(()->names.addAll(SaveBackup.folders(drive(c))),()->{
            if(!host.launcherVisible() || checked(EXPORT,current)==null)return;
            host.status.setText(names.isEmpty()?"No supported save folders found. Check the selected environment and Steam location."
                :"Choose one save folder.");
            if(names.isEmpty())return;
            new AlertDialog.Builder(host).setTitle("Back up from #"+c.id)
                .setItems(names.toArray(new String[0]),(d,index)->{
                    if(checked(EXPORT,current)!=null)pick(EXPORT,names.get(index));
                }).setNegativeButton("Cancel",null).show();
        },"Could not list saves");
    }

    private void pick(int request,String folder){
        ticket=identity(active(request),request);
        if(ticket==null){host.notice("Save location unavailable. Check the selected Windows environment.");return;}
        selection=folder;
        Intent intent=new Intent(request==EXPORT?Intent.ACTION_CREATE_DOCUMENT:Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE).setType(request==EXPORT?"application/zip":"*/*");
        if(request==EXPORT)intent.putExtra(Intent.EXTRA_TITLE,"PixelWin-save-"+System.currentTimeMillis()+".zip");
        try{host.startActivityForResult(intent,request);}
        catch(ActivityNotFoundException | SecurityException unavailable){
            ticket=selection=null;
            host.status.setText("Could not open the Android file picker.");
        }
    }

    boolean result(int request,int result,Intent data){
        if(request!=EXPORT && request!=RESTORE)return false;
        String expected=ticket, folder=selection;
        ticket=selection=null;
        if(result!=Activity.RESULT_OK || data==null || data.getData()==null)return true;
        Container c=checked(request,expected);
        if(c==null)return true;
        Uri uri=data.getData();
        if(request==EXPORT && folder!=null)export(c,folder,uri);
        else if(request==RESTORE)preview(c,uri,expected);
        return true;
    }

    private void export(Container c,String folder,Uri uri){
        String[] result=new String[1];
        host.task(()->{
            File temp=File.createTempFile("save-",".zip",host.getCacheDir());
            try{
                SaveBackup.Summary summary=SaveBackup.create(drive(c),folder,temp);
                try(InputStream in=new FileInputStream(temp);
                    OutputStream out=host.getContentResolver().openOutputStream(uri,"wt")){
                    SaveBackup.copy(in,out);
                }
                try(InputStream in=host.getContentResolver().openInputStream(uri)){
                    if(!summary.matches(in))throw new IOException("Document mismatch");
                    result[0]="Backup written and verified\n"+summary.details();
                }catch(IOException | SecurityException unreadable){
                    result[0]="Could not verify the exported ZIP. Keep the originals and use Check or restore to check the document.";
                }
            } finally {temp.delete();}
        },()->host.notice(result[0]),"Backup failed. Keep the originals and discard any incomplete ZIP");
        host.status.setText("Creating and verifying backup…");
    }

    private void read(Uri uri,File temp)throws IOException{
        try(InputStream in=host.getContentResolver().openInputStream(uri);
            OutputStream out=new FileOutputStream(temp)){
            SaveBackup.copy(in,out);
        }
    }

    private void preview(Container c,Uri uri,String expected){
        SaveBackup.Summary[] report=new SaveBackup.Summary[1];
        String[] blocked=new String[1];
        host.task(()->{
            File temp=File.createTempFile("preview-",".zip",host.getCacheDir());
            try{
                read(uri,temp);
                report[0]=SaveBackup.inspect(temp);
                try{SaveBackup.checkDestination(drive(c),report[0]);}
                catch(IOException conflict){blocked[0]=conflict.getMessage();}
            } finally {temp.delete();}
        },()->{
            if(!host.launcherVisible() || checked(RESTORE,expected)==null)return;
            host.status.setText("Backup checked. No game files changed.");
            AlertDialog.Builder dialog=new AlertDialog.Builder(host).setTitle("Save backup · #"+c.id)
                .setMessage(report[0].details()+"\n\n"+(blocked[0]!=null?blocked[0]:
                    "Restore this folder in the selected environment? Only use your own backups. Existing folders will not be replaced."))
                .setNegativeButton("Close",null);
            if(blocked[0]==null)dialog.setPositiveButton("Restore",(d,w)->{
                if(checked(RESTORE,expected)!=null)restore(c,uri,report[0]);
            });
            dialog.show();
        },"Cannot check this backup");
        host.status.setText("Checking the save archive…");
    }

    private void restore(Container c,Uri uri,SaveBackup.Summary reviewed){
        host.task(()->{
            File temp=File.createTempFile("restore-",".zip",host.getCacheDir());
            try{
                read(uri,temp);
                SaveBackup.restore(drive(c),temp,reviewed);
            } finally {temp.delete();}
        },()->host.notice("Restored in environment #"+c.id+"\n"+reviewed.details()),"Restore failed");
        host.status.setText("Restoring the reviewed save folder…");
    }
}
