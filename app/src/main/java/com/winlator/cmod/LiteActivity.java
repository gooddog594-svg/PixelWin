package com.winlator.cmod;

import android.app.AlertDialog;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.appcompat.app.AppCompatActivity;
import androidx.preference.PreferenceManager;
import com.winlator.cmod.container.*;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.core.StartupCheck;
import com.winlator.cmod.core.StartupAttempt;
import com.winlator.cmod.core.RuntimeRepair;
import com.winlator.cmod.core.ComponentRepair;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.DefaultVersion;
import com.winlator.cmod.core.RuntimeStore;
import com.winlator.cmod.core.RuntimePack;
import com.winlator.cmod.core.LiteRecovery;
import com.winlator.cmod.core.Transfer;
import com.winlator.cmod.core.SteamLibrary;
import com.winlator.cmod.core.WineLog;
import com.winlator.cmod.core.OutputScale;

import com.winlator.cmod.xenvironment.*;
import org.json.JSONObject;
import java.io.*;

public final class LiteActivity extends AppCompatActivity {
    static final String[] modes={"Battery Saver","Balanced","Performance","Maximum Performance","Efficient Performance",
        "Low power","Smooth","High frame rate","High frame rate","High frame rate"};
    static final String GAME_SIZE="1280x720";

    static final int MINT=0xff63bbff, GRAY=0xffbac6d1, BG=0xff101722;
    LinearLayout panel;
    TextView status;
    Container lite;
    private static final String GAME_ACTION="com.winlator.cmod.OPEN_PINNED_GAME";
    private String pendingGame;
    private String pendingDestination;
    private String launcherNotice;
    private final SaveTools saves=new SaveTools(this);
    boolean launcherVisible(){return foreground && !isFinishing() && !isDestroyed();}
    void notice(String message){
        if(!foreground)launcherNotice=message;
        if(status!=null)status.setText(message);
    }
    private boolean shortcutRequested;
    private boolean foreground;
    boolean busy;
    private boolean firstLaunch;
    private AlertDialog bootDialog;
    private final Handler bootTimer = new Handler(Looper.getMainLooper());
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    TextView row(String s,int size,int color){
        TextView t=new TextView(this);
        t.setText(s);t.setTextColor(color);t.setTextSize(size);
        t.setPadding(0,dp(10),0,dp(10));
        panel.addView(t);return t;
    }
    void action(String label,boolean primary,Runnable r){
        TextView t=row(label,16,Color.WHITE);
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(primary?0xff185cab:0xff233144);
        shape.setCornerRadius(dp(14));
        if(primary)t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x55ffffff),shape,null));
        t.setPadding(dp(16),dp(13),dp(16),dp(13));
        ((LinearLayout.LayoutParams)t.getLayoutParams()).topMargin=dp(7);
        t.setFocusable(true);t.setMinHeight(dp(48));
        t.setOnClickListener(v->{if(!busy)r.run();});
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        saves.loadState(b);
        if(b!=null)pendingDestination=b.getString("importDestination");
        firstLaunch = b == null && Intent.ACTION_MAIN.equals(getIntent().getAction())
                && !getIntent().getBooleanExtra("pixelwin_return_to_launcher",false);
        if(b==null)readGameShortcut(getIntent());
        PreferenceManager.getDefaultSharedPreferences(this).edit().putBoolean("dark_mode",true).apply();
    }
    private void readGameShortcut(Intent intent){
        pendingGame=null;
        shortcutRequested=GAME_ACTION.equals(intent.getAction());
        if(!shortcutRequested)return;
        firstLaunch=false;
        cancelBoot();
        if(busy){
            shortcutRequested=false;
            Toast.makeText(this,"PixelWin is busy. Tap the game shortcut again when ready.",Toast.LENGTH_LONG).show();
            return;
        }
        String key=intent.getStringExtra("shortcut");
        if(key!=null && key.length()==36)
            pendingGame=getSharedPreferences("pinned_games",0).getString("token:"+key,null);
    }

    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        setIntent(intent);
        readGameShortcut(intent);
    }

    @Override protected void onResume(){
        super.onResume();
        foreground=true;
        try {
            showLauncher();
        } catch(RuntimeException | LinkageError failure) {
            firstLaunch=false;
            pendingGame=null;
            cancelBoot();
            android.util.Log.e("PixelWin","Launcher startup failed",failure);
            TextView details=new TextView(this);
            details.setPadding(dp(20),dp(40),dp(20),dp(20));
            details.setTextColor(Color.WHITE);
            details.setBackgroundColor(BG);
            details.setTextIsSelectable(true);
            details.setText("PixelWin startup failed. Share this error to diagnose it.\n\n"
                +android.util.Log.getStackTraceString(failure));
            ScrollView scroll=new ScrollView(this);
            scroll.addView(details);
            setContentView(scroll);
        }
    }
    private void recoverInterruptedLaunch(int id){
        if(id<=0)return;
        SharedPreferences prefs=getSharedPreferences("startup",0);
        synchronized(StartupAttempt.class){
            String key="attempt:"+id;
            StartupAttempt previous=StartupAttempt.interrupted(prefs.getString(key,null));
            if(previous==null)return;
            SharedPreferences.Editor edit=prefs.edit().remove(key).putBoolean("pauseOnce:"+id,true);
            if(prefs.getLong("warningTime:"+id,0)<previous.started){
                edit.putString("warning:"+id,previous.report()).putString("retry:"+id,previous.target)
                    .putLong("warningTime:"+id,previous.started).putString("warningVersion:"+id,previous.version);
            }
            edit.apply();
        }
    }

    private void showLauncher(){
        if(!busy) home();
        if(launcherNotice!=null){
            status.setText(launcherNotice);
            launcherNotice=null;
            firstLaunch=false;
            pendingGame=null;
            shortcutRequested=false;
            return;
        }
        if(shortcutRequested){
            shortcutRequested=false;
            String id=pendingGame;
            pendingGame=null;
            if(!SteamLibrary.valid(id)){
                status.setText("Game shortcut unavailable. Pin it again from Installed Steam games.");
                return;
            }
            if(lite==null){
                status.setText("No Windows environment available for Steam game "+id+". Complete Lite setup or repair, then tap the shortcut again.");
                return;
            }
            int environmentId=lite.id;
            File driveC=drive("");
            File client=SteamLibrary.client(driveC);
            Iterable<String[]> mappedDrives=lite.drivesIterator();
            task(()->{
                String issue=SteamLibrary.gameIssue(driveC,id,mappedDrives);
                if(!issue.isEmpty())throw new IOException(issue);
            },()->{
                if(isFinishing())return;
                if(foreground && lite!=null && lite.id==environmentId && client!=null)
                    launch("game:"+id,false,false,client);
                else status.setText("Open Installed Steam games to check the current environment before launching.");
            });
        }else if(firstLaunch && lite!=null) startPreferredSession();
        firstLaunch=false;
    }
    @Override protected void onPause(){
        foreground=false;
        cancelBoot();
        super.onPause();
    }
    private void cancelBoot(){
        bootTimer.removeCallbacksAndMessages(null);
        if(bootDialog!=null) bootDialog.dismiss();
        bootDialog=null;
    }
    private boolean steamInstalled(){
        return com.winlator.cmod.core.SteamLibrary.client(drive(""))!=null;
    }
    private void showLastWarning(){
        SharedPreferences prefs=getSharedPreferences("startup",0);
        int id=lite.id;
        String report=prefs.getString("warning:"+id,"");
        String date=java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(
            prefs.getLong("warningTime:"+id,0)));
        TextView details=new TextView(this);
        details.setTextIsSelectable(true);
        details.setPadding(dp(20),dp(12),dp(20),dp(12));
        details.setText(date+" · PixelWin "+prefs.getString("warningVersion:"+id,"")
            +"\nEnvironment #"+id+"\n\n"+report
            +"\n\nThis warning may be from an earlier session. Review file paths before sharing.");
        ScrollView scroll=new ScrollView(this);
        scroll.addView(details);
        String retry=prefs.getString("retry:"+id,"");
        AlertDialog.Builder warning=new AlertDialog.Builder(this).setTitle("Last startup warning").setView(scroll)
            .setNegativeButton("Close",null)
            .setNeutralButton("Clear warning",(d,w)->{
                prefs.edit().remove("pauseOnce:"+id).remove("retry:"+id).remove("warning:"+id).remove("warningTime:"+id)
                    .remove("warningVersion:"+id).apply();
                home();
            });
        String label=SteamLibrary.retryLabel(retry);
        if(label!=null)
            warning.setPositiveButton("Retry with logs",(d,w)->new AlertDialog.Builder(this)
                .setTitle("Retry "+label+"?")
                .setMessage(("setup".equals(retry)?"The Valve installer will be verified again and downloaded if needed. Back up saves before reinstalling.\n\n":"")
                    +"This run uses the virtual desktop and replaces this environment’s Wine log. Your usual launch settings stay the same.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Retry",(dialog,which)->{
                    if(lite==null || lite.id!=id || busy)return;
                    if("setup".equals(retry)){
                        installSteam(true);
                    }else if(retry.startsWith("game:")){
                        File root=drive("");
                        Iterable<String[]> drives=lite.drivesIterator();
                        task(()->{
                            String issue=SteamLibrary.gameIssue(root,retry.substring(5),drives);
                            if(!issue.isEmpty())throw new IOException(issue);
                        },()->{
                            if(lite!=null && lite.id==id && foreground)launch(retry,true);
                            else status.setText("Retry from Last startup warning when ready.");
                        });
                    }else launch(retry,true);
                }).show());
        warning.show();
    }

    private void startPreferredSession(){
        SharedPreferences startup=getSharedPreferences("startup",0);
        if(startup.getBoolean("pauseOnce",false) || startup.getBoolean("pauseOnce:"+lite.id,false)){
            startup.edit().remove("pauseOnce").remove("pauseOnce:"+lite.id).apply();
            status.setText("Automatic startup paused. Open Last startup warning for details.");
            return;
        }
        int choice=getPreferences(0).getInt("boot",0);
        if(choice!=1 && choice!=2) return;
        int environment=lite.id;
        File expected=choice==2?SteamLibrary.client(drive("")):null;
        if(choice==2){
            String hold=SteamLibrary.startupHold(drive(""),
                getPreferences(0).getBoolean("pendingSetup:"+environment,false),expected);
            if(hold!=null || expected==null){
                status.setText(hold!=null?hold:"Steam location changed. Check Choose Steam location.");
                return;
            }
        }
        String details="Environment #"+environment
            +(expected==null?"":"\n"+SteamLibrary.location(drive(""),expected))+"\n\n";
        Runnable boot=()->{
            if(bootDialog==null)return;
            cancelBoot();
            if(!foreground || isFinishing() || lite==null || lite.id!=environment)return;
            if(choice==2){
                String hold=SteamLibrary.startupHold(drive(""),
                    getPreferences(0).getBoolean("pendingSetup:"+environment,false),expected);
                if(hold!=null){home();status.setText(hold);return;}
            }
            launch(choice==1?"desktop":"steam",false,false,expected);
        };
        bootDialog=new AlertDialog.Builder(this)
            .setTitle(choice==1?"Start Windows 10-style desktop":"Start Steam")
            .setMessage(details+"Starting in 3 seconds…")
            .setPositiveButton("Start now",(dialog,which)->boot.run())
            .setNegativeButton("Stay in launcher",(dialog,which)->cancelBoot())
            .setOnCancelListener(dialog->cancelBoot()).show();
        bootTimer.postDelayed(()->{if(bootDialog!=null)bootDialog.setMessage(details+"Starting in 2 seconds…");},1000);
        bootTimer.postDelayed(()->{if(bootDialog!=null)bootDialog.setMessage(details+"Starting in 1 second…");},2000);
        bootTimer.postDelayed(boot,3000);
    }
    private void launcherOptions(){
        String[] options=steamInstalled()
            ?new String[]{"PixelWin launcher","Windows 10-style desktop","Steam"}
            :new String[]{"PixelWin launcher","Windows 10-style desktop"};
        int current=getPreferences(0).getInt("boot",0);
        new AlertDialog.Builder(this).setTitle("When PixelWin opens")
            .setSingleChoiceItems(options,current>=0 && current<options.length?current:0,(dialog,index)->{
                getPreferences(0).edit().putInt("boot",index).apply();
                dialog.dismiss();
                home();
            }).setNegativeButton("Cancel",null).show();
    }

    private void phoneOptions(){
        PowerManager power=getSystemService(PowerManager.class);
        SharedPreferences prefs=getSharedPreferences("output",0);
        boolean supported=power.isSustainedPerformanceModeSupported();
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20),dp(8),dp(20),dp(8));
        CheckBox thermal=phoneToggle(form,"Adaptive thermal scaling",prefs.getBoolean("adaptive",false));
        CheckBox hz=phoneToggle(form,"Prefer 60 Hz display during play",prefs.getBoolean("hz60",false));
        CheckBox sustained=phoneToggle(form,"Sustained performance mode",prefs.getBoolean("sustained",false) && supported);
        sustained.setEnabled(supported);
        CheckBox saver=phoneToggle(form,"When Battery Saver is on: cap DXVK to 30 FPS at launch",
            prefs.getBoolean("batteryCap",false));
        CheckBox awake=phoneToggle(form,"Keep screen awake during play",prefs.getBoolean("awake",true));
        Spinner brightness=choice(form,"Session screen brightness",new String[]{
            "Android default","25% · dim","40%","60%","80%"},prefs.getInt("brightness",0));
        ScrollView scroll=new ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this).setTitle(Build.MODEL+" · Phone optimisation")
            .setView(scroll).setPositiveButton("Save",(dialog,which)->{
                prefs.edit().putBoolean("adaptive",thermal.isChecked()).putBoolean("hz60",hz.isChecked())
                    .putBoolean("sustained",supported && sustained.isChecked())
                    .putBoolean("batteryCap",saver.isChecked()).putBoolean("awake",awake.isChecked())
                    .putInt("brightness",brightness.getSelectedItemPosition()).apply();
                home();
            }).setNegativeButton("Cancel",null).show();
    }

    private CheckBox phoneToggle(LinearLayout parent,String label,boolean enabled){
        CheckBox box=new CheckBox(this);
        box.setText(label);box.setChecked(enabled);
        parent.addView(box);
        return box;
    }

    private void batterySettings(){
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS));
        } catch(ActivityNotFoundException | SecurityException unavailable){
            status.setText("Open Android Settings → Battery → Battery Saver.");
        }
    }
    @Override public void onBackPressed(){if(!busy)finish();}
    String runtimeProblem(){
        if(!RuntimePack.installed(RuntimeStore.file(this)))
            return "Missing or incomplete runtime archive: "+RuntimeStore.file(this).getName();
        ImageFs img=ImageFs.find(this);
        String files=missingRuntimeFiles(img);
        if(!files.isEmpty())return files;
        if(!img.isValid())return "The Linux filesystem is incomplete.";
        return img.getVersion()<ImageFsInstaller.LATEST_VERSION?"The Linux filesystem needs updating.":"";
    }
    boolean ready(){return runtimeProblem().isEmpty();}
    boolean intact(ImageFs img){return missingRuntimeFiles(img).isEmpty();}
    String missingRuntimeFiles(ImageFs img){
        return StartupCheck.runtimeIssues(img.getRootDir());
    }
    void home(){
        busy=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ScrollView root=new ScrollView(this);root.setBackgroundColor(BG);
        panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24),dp(26),dp(24),dp(36));root.addView(panel);
        LinearLayout desktop=new LinearLayout(this);
        desktop.setOrientation(LinearLayout.VERTICAL);
        desktop.addView(root,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(desktop);
        row("PIXELWIN    /    "+getString(R.string.pixelwin_version),12,MINT).setLetterSpacing(.14f);
        row("PixelWin Lite",35,Color.WHITE).setTypeface(Typeface.DEFAULT_BOLD);
        status=row(Build.MODEL+"   ·   "+Build.SOC_MODEL+"   ·   Android "+Build.VERSION.RELEASE,15,GRAY);
        lite=null;
        int savedId=getPreferences(0).getInt("lite",-1);
        recoverInterruptedLaunch(savedId);
        String problem=runtimeProblem();
        if(problem.isEmpty())for(Container c:new ContainerManager(this).getContainers())
            if(c.id==savedId && LiteRecovery.usable(c.getRootDir())){lite=c;break;}
        if(lite==null){
            row("Run Windows apps locally with Proton 9 ARM64EC, FEX and system Vulkan. No ISO required.",18,Color.WHITE);
            row("Setup reads runtime files from the Winlator Cmod 13.1.1 release on GitHub. Allow 700 MB of data and 5 GB of free space. Keep this screen open.",15,GRAY);
            if(savedId>0 && !problem.isEmpty())row(problem,14,GRAY);
            if(savedId>0)action("Back up saves before repair",false,saves::show);
            if(savedId>0)row("Repair checks the runtime and reconnects your saved environment when available.",15,MINT);
            action(savedId>0?"Repair PixelWin Lite":"Set up PixelWin Lite",true,this::setupOptions);
            action("Check startup files",false,this::checkStartupFiles);
            row("Experimental build. Steam and games are untested. Only run software you trust. Windows programs share this app’s files.",14,GRAY);
        }else{
            if(!getPreferences(0).getBoolean("win10-"+lite.id,false)){
                lite.setDesktopTheme("DARK,IMAGE,#0078D7");
                lite.putExtra("desktopTheme",null);
                lite.saveData();
                getPreferences(0).edit().putBoolean("win10-"+lite.id,true).apply();
            }
            if(!getPreferences(0).getBoolean("display013",false)){
                lite.setScreenSize("1280x720");
                lite.saveData();
                getSharedPreferences("output",0).edit().putBoolean("sharp",true).putBoolean("adaptive",false).apply();
                getPreferences(0).edit().putBoolean("display013",true).apply();
            }
            int ceiling=getSharedPreferences("output",0).getInt("ceiling",1080);
            row(lite.getScreenSize()+"  →  up to "+ceiling+"p  ·  FEX",14,MINT);
            File homeClient=SteamLibrary.client(drive(""));
            boolean installed=homeClient!=null;
            if(getSharedPreferences("startup",0).contains("warning:"+lite.id))
                action("Last startup warning",false,this::showLastWarning);
            int boot=getPreferences(0).getInt("boot",0);
            action("Boot Windows 10-style desktop",true,()->launch("desktop"));
            action("Check startup files",false,this::checkStartupFiles);
            action("Local game saves",false,saves::show);
            boolean pending=setupPending(lite.id);
            String progress=Transfer.steamProgress(getCacheDir());
            row("STEAM    /    "+lite.getName()+" · #"+lite.id,13,MINT).setLetterSpacing(.08f);
            String fallback=installed?SteamLibrary.savedIssue(drive("")):"";
            String location=SteamLibrary.location(drive(""),homeClient);
            if(!fallback.isEmpty())location=fallback+"\nAlternative installation · "+location;
            row(location,14,GRAY).setTextIsSelectable(true);
            if(installed){
                action("Open Steam",true,()->launch("steam",false,false,homeClient));
                action("Installed Steam games",false,this::games);
            }
            action("Search C: for Steam",!installed,this::searchSteamDrive);
            action("Steam troubleshooting",false,()->steamDiagnostics(homeClient));
            if(installed)action("Steam DLL recovery",false,()->steamRecovery(homeClient));
            action("Find Steam in other environments",false,this::findSteamEnvironments);
            action("Choose Steam location",false,this::chooseSteamLocation);
            if(!installed && !pending){
                if(!progress.isEmpty())row(progress,14,GRAY);
                action(progress.isEmpty()?"Install Steam from Valve":"Resume Steam download",false,this::installSteam);
            }
            if(pending){
                row(installed?"A Steam installation was found. Try Open Steam to finish updating. Resume setup only if needed."
                    :"Setup was started, but PixelWin has not confirmed a working Steam client. Check the install folder or resume setup.",14,GRAY);
                action("Resume Steam setup",!installed,this::installSteam);
                action("Dismiss setup reminder",false,()->{
                    clearSetupReminder(lite.id);
                    home();
                    status.setText("Reminder dismissed. Your installer and games are unchanged.");
                });
            }
            action("Use a saved SteamSetup.exe",false,()->new AlertDialog.Builder(this)
                .setTitle("Choose Valve’s installer")
                .setMessage("Only the supported Valve installer will pass verification. Steam still needs internet to update. For repairs, back up saves and choose the existing Steam folder.")
                .setNegativeButton("Cancel",null)
                .setPositiveButton("Choose file",(d,w)->pickProgram(STEAM_PICK)).show());
            {
                if(getSharedPreferences("startup",0).contains("steamWindows:"+lite.id)){
                    int sessionId=lite.id;
                    action("Clear last Steam session details",false,()->new AlertDialog.Builder(this)
                        .setTitle("Clear session details for #"+sessionId+"?")
                        .setMessage("Remove the window summary and file hints. This keeps startup warnings, logs, games and Steam files.")
                        .setNegativeButton("Cancel",null)
                        .setPositiveButton("Clear",(d,w)->{
                            getSharedPreferences("startup",0).edit().remove("steamOwner:"+sessionId)
                                .remove("steamWindows:"+sessionId).remove("steamHints:"+sessionId).apply();
                            home();
                            status.setText("Steam session details cleared.");
                        }).show());
                }
                if(installed){
                    action("Steam safe-mode launch",false,()->launch("steam",true,true));
                    row("Safe mode disables Steam's browser sandbox and GPU process, common Wine failure points, and keeps diagnostics on. Use it to test startup, not as the everyday way to browse the store.",14,GRAY);
                }
                File localLog=WineLog.file(getFilesDir(),lite.id);
                boolean legacyLog=!localLog.isFile();
                File wineLog=legacyLog?WineLog.file(getFilesDir(),0):localLog;
                if(wineLog.isFile())
                    action(legacyLog?"View older shared Wine log":"View last Wine debug log",false,()->{
                        String[] tail=new String[2];
                        task(()->{
                            tail[0]=WineLog.tail(wineLog);
                            tail[1]=SteamLibrary.diagnosticHint(tail[0]);
                        },()->{
                            status.setText("Wine log loaded");
                            if(foreground)new AlertDialog.Builder(this).setTitle(legacyLog?"Shared log · environment unknown":"Wine log #"+lite.id+" · last 64 KiB")
                                .setMessage(tail[1]+"\n\nReview the log for private information before sharing.")
                                .setNegativeButton("Copy summary",(d,w)->{
                                    android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);
                                    if(clipboard!=null){
                                        clipboard.setPrimaryClip(ClipData.newPlainText("PixelWin diagnostics",tail[1]));
                                        status.setText("Copied summary only. Review filenames before sharing.");
                                    }
                                })
                                .setNeutralButton("Show log",(d,w)->{
                                    TextView log=new TextView(this);
                                    log.setTextIsSelectable(true);
                                    log.setPadding(dp(16),dp(8),dp(16),dp(8));
                                    log.setText(tail[0].isEmpty()?"No output captured.":tail[0]);
                                    ScrollView scroll=new ScrollView(this);
                                    scroll.addView(log);
                                    new AlertDialog.Builder(this).setTitle("Wine output").setView(scroll)
                                        .setPositiveButton("Close",null).show();
                                })
                                .setPositiveButton("Close",null).show();
                        });
                    });
                if(installed) action("Run Steam setup again",false,()->new AlertDialog.Builder(this)
                    .setTitle("Run Valve’s installer again?")
                    .setMessage("Use this if Steam setup was interrupted. Choose your existing Steam folder in the installer. Back up local saves first.")
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Run setup",(dialog,which)->installSteam()).show());
            }
            action("Test x64 and Direct3D 11",false,()->task(()->{
                try(InputStream in=getAssets().open("PixelProbe.exe")){
                    Transfer.copy(in,drive("PixelProbe.exe"),1048576,null,this::progress);
                }
            },()->launch("probe")));

            action("Import and run an EXE",false,()->pickProgram(EXE_PICK));
            if(drive("PixelWin.exe").isFile())action("Run last imported EXE",false,()->launch("import"));
            action("Game shortcuts",false,()->manager(R.id.main_menu_shortcuts));
            row("CONFIGURE",13,MINT).setLetterSpacing(.12f);
            action("On startup   ·   "+(boot==1?"Desktop":boot==2 && installed?"Steam":"Launcher"),false,this::launcherOptions);
            PowerManager power=getSystemService(PowerManager.class);
            action("Quick graphics presets",false,()->new AlertDialog.Builder(this)
                .setTitle("Global graphics · choose a preset")
                .setItems(new String[]{"Low load · 960×540 → 720p · 30 FPS","Balanced · 1280×720 → 900p · 40 FPS",
                    "Detail · 1280×720 → 1080p · 60 FPS"},(dialog,i)->{
                    lite.setScreenSize(i==0?"960x540":GAME_SIZE);
                    lite.setDXWrapperConfig(applyProfile(lite.getDXWrapperConfig(),i));
                    lite.saveData();
                    getSharedPreferences("output",0).edit().putInt("ceiling",new int[]{720,900,1080}[i])
                        .putBoolean("adaptive",true).putBoolean("sharp",i!=0).apply();
                    home();
                    status.setText("Thermal scaling on · FSR "+(i==0?"off":"on")+" · Game overrides still apply");
                }).setNegativeButton("Cancel",null).show());
            action("Phone optimisation",false,this::phoneOptions);
            action("Android Battery Saver   ·   "+(power.isPowerSaveMode()?"On":"Off")+"   ›",false,this::batterySettings);
            row("Thermal scaling lowers output down to 720p when hot. Brightness and screen-awake settings apply only inside PixelWin. The optional Battery Saver cap is applied when launching a DXVK session. 50 FPS is a game cap, not a display refresh rate. "+
                (power.isSustainedPerformanceModeSupported()?"Sustained mode may trade peak speed for steadier play. ":"")+
                "Battery Saver is controlled in Android settings.",14,GRAY);
            SharedPreferences graphics=getSharedPreferences("output",0);
            boolean direct=graphics.getBoolean("direct",false);
            action("Lightweight launch · "+(direct?"On":"Off"),false,()->{
                graphics.edit().putBoolean("direct",!direct).apply();
                home();
            });
            row("Experimental. Skips the virtual desktop launcher and menu setup for Steam, games, imported apps and the graphics test. Turn off if a window closes early or input fails.",14,GRAY);
            boolean steamSafe=graphics.getBoolean("steamSafeMode",false);
            action("Steam safe mode · "+(steamSafe?"On":"Off"),false,()->{
                graphics.edit().putBoolean("steamSafeMode",!steamSafe).apply();
                home();
            });
            row("Applies the CEF sandbox/GPU workaround to every Steam and Steam game launch, without diagnostic logging. Leave off unless safe-mode launch is what makes Steam start; it weakens browser isolation.",14,GRAY);
            action("Output limit · "+ceiling+"p",false,()->{
                int[] limits={720,900,1080};
                String[] labels={"720p · Lowest GPU load","900p · Balanced","1080p · Full detail"};
                new AlertDialog.Builder(this).setTitle("Maximum output resolution")
                    .setSingleChoiceItems(labels,ceiling==720?0:ceiling==900?1:2,(dialog,index)->{
                        graphics.edit().putInt("ceiling",limits[index]).apply();
                        dialog.dismiss();
                        home();
                    }).setNegativeButton("Cancel",null).show();
            });
            boolean sharp=graphics.getBoolean("sharp",true);
            action("FSR 1 · Experimental   ·   "+(sharp?"On":"Off"),false,()->{
                graphics.edit().putBoolean("sharp",!sharp).apply();home();
            });
            String config=lite.getDXWrapperConfig();
            String preset="Performance preset";
            if(config!=null)for(int i=0;i<modes.length;i++){
                if((","+config+",").contains(",framerate="+OutputScale.cap(i)+",")){
                    preset+=" · "+(OutputScale.cap(i)==0?"Uncapped":OutputScale.cap(i)+" FPS");
                    break;
                }
            }
            action(preset,false,this::presets);
            action("Render resolution · "+lite.getScreenSize(),false,()->{
                String[] sizes=OutputScale.resolutions();
                int current=java.util.Arrays.asList(sizes).indexOf(lite.getScreenSize());
                new AlertDialog.Builder(this).setTitle("Render resolution")
                    .setSingleChoiceItems(sizes,current,(dialog,index)->{
                        lite.setScreenSize(sizes[index]);
                        lite.saveData();
                        dialog.dismiss();
                        home();
                    }).setNegativeButton("Cancel",null).show();
            });
            row("Lower resolutions reduce the pixels drawn by games. Use 1280×720 if menus look cramped. Higher FPS caps can increase heat and battery use.",14,GRAY);
            action("Environments & graphics",false,()->manager(R.id.main_menu_containers));
            action("Touch controls",false,()->manager(R.id.main_menu_input_controls));
            if(RuntimeStore.file(this).length()==RuntimePack.FULL)
                action("Free 79 MB of runtime storage",false,this::compactRuntime);
            action("Check runtime archive",false,this::verifyArchive);
            action("Components",false,()->manager(R.id.main_menu_contents));
            SharedPreferences prefs=getSharedPreferences("metrics",0);
            boolean enabled=prefs.getBoolean("enabled",false);
            action(enabled?"Stop recording sessions":"Record session metrics",false,()->{
                prefs.edit().putBoolean("enabled",!enabled).apply();home();
            });
            if(SessionStats.file(this).length()>0)action("Export measurements",false,()->
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/csv")
                    .putExtra(Intent.EXTRA_TITLE,"PixelWin.csv"),8));
            PowerManager pm=getSystemService(PowerManager.class);
            BatteryManager bm=getSystemService(BatteryManager.class);
            row("Launcher PSS   "+Debug.getPss()/1024+" MiB\nBattery   "+bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)+"%\nThermal status   "+new String[]{"Normal","Light","Moderate","Severe","Critical","Emergency","Shutdown"}[pm.getCurrentThermalStatus()],15,GRAY);
        }
        if(lite!=null)desktop.addView(taskbar(),new LinearLayout.LayoutParams(-1,dp(50)));
        row("Based on Winlator Cmod 13.1.1   ·   MIT",12,GRAY);
    }
    LinearLayout taskbar(){
        LinearLayout bar=new LinearLayout(this);
        bar.setBackgroundColor(0xff050505);
        String[] labels={"Start","Desktop","Games"};
        for(int i=0;i<labels.length;i++){
            Button button=new Button(this, null,android.R.attr.borderlessButtonStyle);
            button.setText(labels[i]);button.setAllCaps(false);
            button.setTextSize(14);button.setTextColor(Color.WHITE);
            button.setMinWidth(0);button.setMinimumWidth(0);button.setPadding(0,0,0,0);
            final int slot=i;
            button.setOnClickListener(v->{
                if(busy)return;
                if(slot==0)startMenu(v);
                else if(slot==1)launch("desktop");
                else if(steamInstalled())games();
                else manager(R.id.main_menu_shortcuts);
            });
            bar.addView(button,new LinearLayout.LayoutParams(0,-1,1));
        }
        TextClock clock=new TextClock(this);
        clock.setTextSize(13);clock.setTextColor(Color.WHITE);clock.setGravity(Gravity.CENTER);
        bar.addView(clock,new LinearLayout.LayoutParams(0,-1,1));
        return bar;
    }
    void startMenu(View anchor){
        PopupMenu menu=new PopupMenu(this,anchor,Gravity.START);
        String[] titles={"File manager","Notepad","Task Manager","Wine configuration","Game shortcuts","Settings","Close PixelWin"};
        Runnable[] tasks={()->launch("desktop"),()->launch("notepad"),()->launch("taskmgr"),
            ()->launch("winecfg"),()->manager(R.id.main_menu_shortcuts),
            ()->manager(R.id.main_menu_settings),this::finish};
        for(int i=0;i<titles.length;i++)menu.getMenu().add(0,i+1,i,titles[i]);
        menu.setOnMenuItemClickListener(item->{if(!busy)tasks[item.getItemId()-1].run();return true;});
        menu.show();
    }
    private static final int STEAM_PICK=110, EXE_PICK=7;

    private String importDestination(int request) {
        if(lite==null || getPreferences(0).getInt("lite",-1)!=lite.id)return null;
        return LiteRecovery.importDestination(lite.getRootDir(),lite.id,request);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        saves.saveState(state);
        state.putString("importDestination",pendingDestination);
        super.onSaveInstanceState(state);
    }

    private void pickProgram(int request){
        pendingDestination=importDestination(request);
        if(pendingDestination==null){
            error("Windows environment unavailable. Check startup files and try again.");
            return;
        }
        try {
            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),request);
        } catch(ActivityNotFoundException | SecurityException unavailable){
            pendingDestination=null;
            status.setText("File picker unavailable. Check Android’s Files app.");
        }
    }

    private boolean sameDestination(int request,String expected){
        if(expected!=null && expected.equals(importDestination(request)))return true;
        String note="The Windows environment changed or is unavailable. Check the selected environment and choose the file again.";
        if(!foreground)launcherNotice=note;
        home();
        status.setText(note);
        return false;
    }
    private void clearSetupReminder(int id){
        getPreferences(0).edit().remove("pendingSetup:"+id).remove("setupGeneration:"+id).apply();
        getSharedPreferences("startup",0).edit().remove("setupSession:"+id).apply();
    }

    private boolean setupPending(int id){
        SharedPreferences settings=getPreferences(0);
        if(!settings.getBoolean("pendingSetup:"+id,false))return false;
        SharedPreferences history=getSharedPreferences("startup",0);
        if(!StartupAttempt.setupReachedClient(drive(""),settings.getString("setupGeneration:"+id,null),
                history.getString("setupSession:"+id,null),history.getInt("steamWindows:"+id,0)))return true;
        clearSetupReminder(id);
        return false;
    }

    private void steamSetupReady(boolean diagnostics){
        getPreferences(0).edit().putBoolean("pendingSetup:"+lite.id,true)
            .putString("setupGeneration:"+lite.id,java.util.UUID.randomUUID().toString()).apply();
        if(foreground && !isFinishing())launch("setup",diagnostics);
    }
    private void installSteam(){installSteam(false);}
    private void installSteam(boolean diagnostics){
        final long size=Transfer.STEAM_BYTES;
        String expected=importDestination(STEAM_PICK);
        if(!sameDestination(STEAM_PICK,expected))return;
        File target=drive("SteamSetup.exe");
        File cache=Transfer.steamCache(getCacheDir());
        task(()->Transfer.installer(
            new java.net.URL("https://cdn.akamai.steamstatic.com/client/installer/SteamSetup.exe"),
            cache,target,size,Transfer.STEAM_HASH,
            bytes->runOnUiThread(()->status.setText(bytes==size?"Preparing Steam setup…":
                "Steam installer · "+(bytes*100/size)+"%")),
            ()->expected.equals(importDestination(STEAM_PICK))),()->{
            if(sameDestination(STEAM_PICK,expected))steamSetupReady(diagnostics);
        },"Could not prepare C:\\SteamSetup.exe. Retry or use a saved SteamSetup.exe");
    }
    private void libraryIssues(SteamLibrary.LibraryReport report){
        TextView details=new TextView(this);
        details.setTextIsSelectable(true);
        details.setPadding(dp(20),dp(12),dp(20),dp(12));
        details.setText(report.details());
        ScrollView scroll=new ScrollView(this);
        scroll.addView(details);
        new AlertDialog.Builder(this).setTitle("Steam library issues").setView(scroll)
            .setPositiveButton("Rescan",(d,w)->games())
            .setNegativeButton("Close",null).show();
    }

    void games(){
        File folder=drive("");
        Iterable<String[]> mappedDrives=lite.drivesIterator();
        java.util.Map<String,String> entries=new java.util.LinkedHashMap<>();
        SteamLibrary.LibraryReport report=new SteamLibrary.LibraryReport();
        task(()->SteamLibrary.catalog(folder,mappedDrives,report).entrySet().stream()
            .sorted(java.util.Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
            .forEachOrdered(e->entries.put(e.getKey(),e.getValue())),()->{
            home();
            if(!foreground || isFinishing() || lite==null)return;
            if(entries.isEmpty()){
                status.setText("No installed games found. Check Steam Storage settings.");
                if(!report.warning().isEmpty())libraryIssues(report);
                return;
            }
            SharedPreferences profiles=getSharedPreferences("profiles",0);
            java.util.Set<String> favourites=new java.util.HashSet<>();
            for(String id:entries.keySet())
                if(profiles.getBoolean("favourite:"+id,false))favourites.add(id);

            LinearLayout body=new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(16),0,dp(16),0);
            EditText search=new EditText(this);
            search.setHint("Search by title or Steam app ID");
            search.setSingleLine(true);
            body.addView(search);
            CheckBox only=phoneToggle(body,"Favourites only",false);
            TextView count=new TextView(this);
            count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            body.addView(count);
            if(!report.warning().isEmpty()){
                TextView warning=new TextView(this);
                warning.setText(report.warning());
                body.addView(warning);
            }
            ListView list=new ListView(this);
            body.addView(list,new LinearLayout.LayoutParams(-1,dp(300),1));
            ArrayAdapter<String> rows=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1);
            list.setAdapter(rows);
            java.util.List<String> visible=new java.util.ArrayList<>();
            Runnable refresh=()->{
                visible.clear();
                visible.addAll(com.winlator.cmod.core.SteamLibrary.filterGames(
                    entries,favourites,search.getText().toString(),only.isChecked()));
                rows.setNotifyOnChange(false);
                rows.clear();
                for(String id:visible)
                    rows.add((favourites.contains(id)?"★  ":"")+entries.get(id)+"  ·  "+id+"  ·  "+report.driveOf(id));
                rows.notifyDataSetChanged();
                count.setText(visible.isEmpty()?"No matches. Try another search or filter.":
                    visible.size()+" of "+entries.size()+" games");
                list.setSelection(0);
            };
            search.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){}
                public void afterTextChanged(android.text.Editable s){refresh.run();}
            });
            only.setOnCheckedChangeListener((button,checked)->refresh.run());
            refresh.run();
            AlertDialog.Builder picker=new AlertDialog.Builder(this).setTitle("Installed Steam games")
                .setView(body).setNegativeButton("Close",null);
            if(!report.warning().isEmpty()) picker.setNeutralButton("Details",(d,w)->libraryIssues(report));
            AlertDialog library=picker.create();
            list.setOnItemClickListener((parent,view,index,rowId)->{
                if(index<0 || index>=visible.size())return;
                String id=visible.get(index);
                library.dismiss();
                gameProfile(id,entries.get(id));
            });
            library.show();
        });
    }
    void gameProfile(String id,String name){
        SharedPreferences prefs=getSharedPreferences("profiles",0);
        String[] options=new String[modes.length+1];
        options[0]="Use global settings";
        for(int i=0;i<modes.length;i++)options[i+1]=profileLabel(i);
        LinearLayout form=new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20),dp(8),dp(20),dp(8));
        Spinner fps=choice(form,"DXVK frame limit",options,prefs.getInt(id,0));
        String[] sizes=OutputScale.resolutions();
        String[] resolutionOptions=new String[sizes.length+1];
        resolutionOptions[0]="Global · "+lite.getScreenSize();
        System.arraycopy(sizes,0,resolutionOptions,1,sizes.length);
        Spinner resolution=choice(form,"Render resolution",resolutionOptions,prefs.getInt("size:"+id,0));
        SharedPreferences output=getSharedPreferences("output",0);
        Spinner direct=choice(form,"Lightweight launch",toggleOptions(output.getBoolean("direct",false)),
            prefs.getInt("direct:"+id,0));
        Spinner limit=choice(form,"Output limit",new String[]{
            "Global · "+output.getInt("ceiling",1080)+"p","720p","900p","1080p"},
            prefs.getInt("limit:"+id,0));
        Spinner sharp=choice(form,"FSR 1",toggleOptions(output.getBoolean("sharp",true)),
            prefs.getInt("sharp:"+id,0));
        Spinner thermal=choice(form,"Thermal scaling",toggleOptions(output.getBoolean("adaptive",false)),
            prefs.getInt("adaptive:"+id,0));
        Button reset=new Button(this);
        reset.setText("Use global settings for all options");
        reset.setOnClickListener(v->{
            for(Spinner picker:new Spinner[]{fps,resolution,direct,limit,sharp,thermal})
                picker.setSelection(0);
        });
        form.addView(reset);
        CheckBox favourite=phoneToggle(form,"Show in favourites",prefs.getBoolean("favourite:"+id,false));
        Runnable save=()->prefs.edit().putBoolean("favourite:"+id,favourite.isChecked())
            .putInt(id,fps.getSelectedItemPosition())
            .putInt("size:"+id,resolution.getSelectedItemPosition())
            .putInt("direct:"+id,direct.getSelectedItemPosition())
            .putInt("limit:"+id,limit.getSelectedItemPosition())
            .putInt("sharp:"+id,sharp.getSelectedItemPosition())
            .putInt("adaptive:"+id,thermal.getSelectedItemPosition()).apply();
        android.content.pm.ShortcutManager manager=getSystemService(android.content.pm.ShortcutManager.class);
        if(manager!=null && manager.isRequestPinShortcutSupported()){
            Button pin=new Button(this);
            pin.setText("Save and add to Home screen");
            form.addView(pin);
            pin.setOnClickListener(v->{
                save.run();
                pinGame(manager,id,name);
            });
        }
        ScrollView scroll=new ScrollView(this);
        scroll.addView(form);
        new AlertDialog.Builder(this).setTitle(name).setView(scroll)
            .setNeutralButton("Save",(dialog,w)->{
                save.run();
                status.setText("Saved settings for "+name);
            })
            .setPositiveButton("Save and launch",(dialog,w)->{
                save.run();
                launch("game:"+id);
            }).setNegativeButton("Cancel",null).show();
    }
    private void pinGame(android.content.pm.ShortcutManager manager,String id,String name){
        if(!com.winlator.cmod.core.SteamLibrary.valid(id))return;
        SharedPreferences pins=getSharedPreferences("pinned_games",0);
        String token=pins.getString("game:"+id,null);
        if(token==null){
            token=java.util.UUID.randomUUID().toString();
            pins.edit().putString("game:"+id,token).putString("token:"+token,id).apply();
        }
        Intent open=new Intent(this,LiteActivity.class).setAction(GAME_ACTION)
            .putExtra("shortcut",token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        String label=name.trim().isEmpty()?"Steam "+id:name.trim();
        try{
            android.content.pm.ShortcutInfo shortcut=new android.content.pm.ShortcutInfo.Builder(this,"steam-"+id)
                .setShortLabel(label).setLongLabel(label)
                .setIcon(android.graphics.drawable.Icon.createWithResource(this,R.mipmap.ic_launcher))
                .setIntent(open).build();
            if(manager.requestPinShortcut(shortcut,null))return;
        }catch(IllegalStateException | IllegalArgumentException | SecurityException ignored){}
        Toast.makeText(this,"Could not request a Home screen shortcut.",Toast.LENGTH_LONG).show();
    }

    private String[] toggleOptions(boolean enabled){
        return new String[]{"Global · "+(enabled?"On":"Off"),"On","Off"};
    }
    private Spinner choice(LinearLayout form,String label,String[] values,int current){
        TextView title=new TextView(this);
        title.setText(label);
        title.setTextColor(MINT);
        form.addView(title);
        Spinner picker=new Spinner(this);
        picker.setPrompt(label);
        picker.setMinimumHeight(dp(48));
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,values);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        picker.setAdapter(adapter);
        picker.setSelection(current>=0 && current<values.length?current:0);
        form.addView(picker);
        return picker;
    }
    void manager(int id){startActivity(new Intent(this,MainActivity.class).putExtra("selected_menu_item_id",id));}
    File drive(String path){return new File(lite.getRootDir(),".wine/drive_c/"+path);}
    void launch(String target){ launch(target,false,false); }
    void launch(String target,boolean diagnostics){ launch(target,diagnostics,false); }
    void launch(String target,boolean diagnostics,boolean requestedSafeMode){
        launch(target,diagnostics,requestedSafeMode,null);
    }
    private void launch(String target,boolean diagnostics,boolean requestedSafeMode,File expectedClient){
        final boolean safeMode=SteamLibrary.safeMode(target,requestedSafeMode,
            getSharedPreferences("output",0).getBoolean("steamSafeMode",false));
        if("setup".equals(target) && (!drive("SteamSetup.exe").canRead() || drive("SteamSetup.exe").length()!=Transfer.STEAM_BYTES)){
            error("Missing or incomplete C:\\SteamSetup.exe. Run Steam setup again.");
            return;
        }
        boolean needsClient="steam".equals(target)||target.startsWith("game:");
        File selectedClient=needsClient?SteamLibrary.client(drive("")):null;
        if(expectedClient!=null && !expectedClient.equals(selectedClient)){
            error("Steam location changed. Check Choose Steam location and try again.");
            return;
        }
        if(needsClient && selectedClient==null){
            error(com.winlator.cmod.core.SteamLibrary.missingClient(drive("")));
            return;
        }
        if(!foreground || isFinishing() || isDestroyed())return;
        if("steam".equals(target)||target.startsWith("game:")){
            String issue=SteamLibrary.savedIssue(drive(""));
            if(!issue.isEmpty()){
                new AlertDialog.Builder(this).setTitle("Use another Steam installation?")
                    .setMessage(issue+"\n\nAvailable installation\n"+SteamLibrary.location(drive(""),selectedClient)+"\n\nYour saved location will stay unchanged.")
                    .setPositiveButton("Use once",(d,w)->launchChecked(target,diagnostics,safeMode,selectedClient))
                    .setNeutralButton("Search C:",(d,w)->searchSteamDrive())
                    .setNegativeButton("Cancel",null).show();
                return;
            }
        }
        launchChecked(target,diagnostics,safeMode,selectedClient);
    }
    private void launchChecked(String target,boolean diagnostics,boolean safeMode,File selectedClient){
        if(selectedClient!=null && !selectedClient.equals(SteamLibrary.client(drive("")))){
            error("Steam location changed. Check Choose Steam location and try again.");
            return;
        }
        if(!diagnostics && ("steam".equals(target)||target.startsWith("game:"))
                && !com.winlator.cmod.core.SteamLibrary.hasUI(drive(""))){
            new AlertDialog.Builder(this).setTitle("Steam setup may be incomplete")
                .setMessage(com.winlator.cmod.core.SteamLibrary.fileReport(drive(""))+"\n\nsteamui.dll failed the file check. Try starting Steam to finish updating, or rerun setup in the existing folder. Back up local saves first.")
                .setPositiveButton("Try anyway",(d,w)->startSession(target,false,safeMode,selectedClient))
                .setNeutralButton("Run setup",(d,w)->installSteam())
                .setNegativeButton("Cancel",null).show();
            return;
        }
        startSession(target,diagnostics,safeMode,selectedClient);
    }
    private void startSession(String target,boolean diagnostics,boolean safeMode,File selectedClient){
        startSession(target,diagnostics,safeMode,selectedClient,false);
    }
    private void startSession(String target,boolean diagnostics,boolean safeMode,File selectedClient,boolean recovery){
        String generation=null;
        if(SteamLibrary.steamSession(target)){
            SharedPreferences settings=getPreferences(0);
            if(settings.getBoolean("pendingSetup:"+lite.id,false)){
                generation=settings.getString("setupGeneration:"+lite.id,null);
                if(generation==null){
                    generation=java.util.UUID.randomUUID().toString();
                    settings.edit().putString("setupGeneration:"+lite.id,generation).apply();
                }
            }
            getSharedPreferences("startup",0).edit().putLong("steamAttempt:"+lite.id,System.currentTimeMillis())
                .remove("steamOwner:"+lite.id).remove("steamWindows:"+lite.id).remove("steamHints:"+lite.id).apply();
        }
        startActivity(new Intent(this,XServerDisplayActivity.class).putExtra("container_id",lite.id).putExtra("pixelwin",target).putExtra("steam_diagnostics",diagnostics).putExtra("steam_safe_mode",safeMode)
            .putExtra("steam_dll_recovery",recovery).putExtra("setup_generation",generation)
            .putExtra("expected_steam_client",selectedClient==null?null:selectedClient.getAbsolutePath()));
    }
    private static String profileLabel(int i){
        int fps=OutputScale.cap(i);
        return modes[i]+" · "+(fps==0?"Uncapped":fps+" FPS cap");
    }
    static String applyProfile(String config,int profile){
        return OutputScale.withCap(config==null || config.isEmpty()
            ?Container.DEFAULT_DXWRAPPERCONFIG:config,profile);
    }
    void presets(){
        String[] labels=new String[modes.length];
        for(int i=0;i<labels.length;i++)labels[i]=profileLabel(i);
        new AlertDialog.Builder(this).setTitle("DXVK preset").setItems(labels,(d,i)->{
            lite.setDXWrapperConfig(applyProfile(lite.getDXWrapperConfig(),i));
            lite.saveData();home();status.setText(labels[i]);
        }).show();
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        // Android may restore a picker result before the first onResume.
        if(result==RESULT_OK && panel==null) home();
        if(saves.result(code,result,data))return;
        String expected=pendingDestination;
        if(code==STEAM_PICK || code==EXE_PICK){
            pendingDestination=null;
            if(result!=RESULT_OK || data==null || data.getData()==null)return;
            if(!sameDestination(code,expected))return;
        }
        if(code==STEAM_PICK){
            File target=drive("SteamSetup.exe");
            task(()->{
                try(InputStream in=getContentResolver().openInputStream(data.getData())){
                    if(in==null)throw new IOException("Cannot read the selected installer.");
                    Transfer.copy(in,target,Transfer.STEAM_BYTES,Transfer.STEAM_HASH,this::progress,
                        ()->expected.equals(importDestination(code)));
                }
            },()->{
                if(sameDestination(code,expected))steamSetupReady(false);
            },"Could not import C:\\SteamSetup.exe");
            return;
        }
        if(code==9 && result==RESULT_OK && data!=null && data.getData()!=null){
            setup(data.getData());
            return;
        }
        if(code==8 && result==RESULT_OK && data!=null && data.getData()!=null){
            task(()->{
                try(InputStream in=new FileInputStream(SessionStats.file(this));
                    OutputStream out=getContentResolver().openOutputStream(data.getData(),"wt")){
                    if(out==null)throw new IOException("Cannot open export");
                    byte[] buffer=new byte[32768];
                    for(int n;(n=in.read(buffer))!=-1;)out.write(buffer,0,n);
                }
            },()->status.setText("Exported measurements"));
            return;
        }
        if(code!=EXE_PICK)return;
        new AlertDialog.Builder(this).setTitle("Run this program in environment #"+lite.id+"?")
            .setMessage("This replaces the last imported EXE. It can access your Lite files, including Steam data. Only continue if you trust it.")
            .setNegativeButton("Cancel",null).setPositiveButton("Run",(d,w)->{
                if(!sameDestination(code,expected))return;
                File target=drive("PixelWin.exe");
                task(()->{
                    try(InputStream stream=getContentResolver().openInputStream(data.getData())){
                        if(stream==null)throw new IOException("Cannot read the selected Windows program.");
                        Transfer.copy(stream,target,4L<<30,null,this::progress,
                            ()->expected.equals(importDestination(code)));
                    }
                },()->{
                    if(sameDestination(code,expected))launch("import");
                },"Could not import C:\\PixelWin.exe");
            }).show();
    }
    interface Work {void run() throws Exception;}
    void runtimeProgress(long bytes){
        runOnUiThread(()->status.setText(bytes==RuntimePack.FULL?"Verifying runtime…":
            "Runtime   "+(bytes*100/RuntimePack.FULL)+"%   ·   "+bytes/1000000+" / 700 MB"));
    }
    void progress(long bytes){runOnUiThread(()->status.setText("Transferring   "+bytes/1000000+" MB"));}
    void error(String message){home();status.setText("Setup or launch failed. "+message);}
    void task(Work work,Runnable done){task(work,done,null);}
    void task(Work work,Runnable done,String failure){
        busy=true;((ScrollView)panel.getParent()).scrollTo(0,0);status.setText("Preparing files…");getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(()->{
            try{work.run();runOnUiThread(()->{if(!isDestroyed()){busy=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);done.run();}});}
            catch(Exception e){runOnUiThread(()->{
                if(isDestroyed())return;
                if(failure==null)error(e.toString());
                else {
                    home();
                    notice(failure+". "+(e.getMessage()==null?"Check the files and free space.":e.getMessage()));
                }
            });}
        },"PixelWin IO").start();
    }
    void compactRuntime(){
        long[] saved={0};
        task(()->{
            RuntimeStore.closeArchive();
            saved[0]=RuntimePack.compact(RuntimeStore.file(this),RuntimeStore.SHA);
        },()->{
            home();
            status.setText("Freed "+Math.round(saved[0]/1000000.0)+" MB · All 57 runtime packages verified");
        });
        status.setText("Optimising storage… Keep PixelWin open.");
    }
    private int repairStartupFiles(ImageFs image, boolean verify) throws IOException {
        RuntimeStore.closeArchive();
        RuntimeRepair.Extractor extract=(asset,stage,targets)->{
            runOnUiThread(()->{if(!isDestroyed())status.setText("Repairing startup files from "+asset+"…");});
            try(InputStream source=RuntimeStore.open(this,asset)){
                return TarCompressorUtils.extractStartupFiles(source,stage,targets);
            }
        };
        return verify ? RuntimeRepair.restoreVerified(image.getRootDir(),extract)
                      : RuntimeRepair.restore(image.getRootDir(),extract);
    }

    private void confirmStartupRepair(String issues){
        new AlertDialog.Builder(this).setTitle("Restore original startup files?")
            .setMessage(issues+"\n\nThis replaces changed files from the saved runtime, including custom edits. Back up any changes you want to keep. No download is started.")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Restore",(dialog,which)->{
                int[] count={0};
                task(()->{
                    ImageFs image=ImageFs.find(this);
                    if(!image.isValid() || image.getVersion()!=ImageFsInstaller.LATEST_VERSION)
                        throw new IOException("Runtime changed. Check startup files again.");
                    if(!RuntimePack.verify(RuntimeStore.file(this),RuntimeStore.SHA))
                        throw new IOException("Use Check runtime archive to replace the saved file first.");
                    if(!issues.equals(StartupCheck.integrityIssues(image.getRootDir())))
                        throw new IOException("Startup files changed since the last check. Check again before restoring.");
                    count[0]=repairStartupFiles(image,true);
                },()->{
                    home();
                    status.setText("Restored "+count[0]+" startup files. All six checksums verified. Run Check startup files again to review Windows components.");
                });
            }).show();
    }

    private boolean stockLiteComponents(Container current){
        return current!=null && LiteRecovery.candidate(current.getRootDir(),current.getWineVersion()) && "fexcore".equalsIgnoreCase(current.getEmulator())
                && DefaultVersion.FEXCORE.equals(current.getFEXCoreVersion())
                && "wrapper".equalsIgnoreCase(current.getGraphicsDriver())
                && "dxvk".equalsIgnoreCase(current.getDXWrapper())
                && current.getDXWrapperConfig()!=null
                && java.util.Arrays.asList(current.getDXWrapperConfig().split(",")).contains("version="+DefaultVersion.DXVK);
    }

    private void confirmComponents(int selected,ComponentRepair plan){
        new AlertDialog.Builder(this).setTitle("Restore Windows files in #"+selected+"?")
            .setMessage(plan.report()+"\n\nRestore only these files from the saved runtime? This replaces custom edits to the listed files. Back up changes you need first."
                +(plan.includesSharedGraphics()?"\n\nThe listed graphics files are shared by other environments.":""))
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Restore",(dialog,which)->{
                int[] count={0};
                task(()->{
                    ImageFs image=ImageFs.find(this);
                    if(!RuntimePack.verify(RuntimeStore.file(this),RuntimeStore.SHA))
                        throw new IOException("Use Check runtime archive to replace the saved file first.");
                    Container current=new ContainerManager(this).getContainerById(selected);
                    if(selected!=getPreferences(0).getInt("lite",-1) || !stockLiteComponents(current)
                        || current.getExtra("appVersion").isEmpty()
                        || !plan.matches(image.getRootDir(),current.getRootDir())
                        || !image.isValid() || image.getVersion()!=ImageFsInstaller.LATEST_VERSION)
                        throw new IOException("Windows environment changed. Check startup files again.");
                    RuntimeStore.closeArchive();
                    count[0]=plan.restore((asset,stage,targets)->{
                        try(InputStream source=RuntimeStore.open(this,asset)){
                            return TarCompressorUtils.extractComponentFiles(source,stage,targets);
                        }catch(LinkageError unavailable){
                            throw new IOException("Cannot open the compressed component archive.",unavailable);
                        }
                    });
                },()->{
                    home();
                    notice("Restored "+count[0]+(count[0]==1?" file":" files")+". All eight Windows component checksums verified.");
                },"Windows component repair failed");
                status.setText("Checking the saved runtime and reviewed Windows files…");
            }).show();
    }

    private void checkStartupFiles(){
        int selected=getPreferences(0).getInt("lite",-1);
        File pack=RuntimeStore.file(this);
        ImageFs image=ImageFs.find(this);
        String[] report=new String[1];
        String[] changed={""};
        ComponentRepair[] components=new ComponentRepair[1];
        task(()->{
            Container current=selected>0?new ContainerManager(this).getContainerById(selected):null;
            boolean bundled=stockLiteComponents(current);
            boolean firstBoot=current!=null && current.getExtra("appVersion").isEmpty();
            if(bundled && !firstBoot)
                components[0]=ComponentRepair.inspect(image.getRootDir(),current.getRootDir());
            String check=StartupCheck.inspect(image.getRootDir(),current==null?null:current.getRootDir(),
                bundled,firstBoot,current!=null && getPreferences(0).getBoolean("pendingSetup:"+selected,false),components[0]);
            if(image.isValid() && image.getVersion()==ImageFsInstaller.LATEST_VERSION && intact(image)){
                changed[0]=StartupCheck.integrityIssues(image.getRootDir());
                check+="\n\n"+(changed[0].isEmpty()?"Six startup files verified by SHA-256":
                    "Changed startup files\n"+changed[0]);
            }
            if(selected>0 && current==null)check+="\nEnvironment #"+selected+" could not be opened. Try Repair PixelWin Lite.";
            if(current!=null){
                check+="\n\nShared installer cache\n"+Transfer.steamCacheReport(getCacheDir());
                SharedPreferences history=getSharedPreferences("startup",0);
                if(LiteRecovery.usable(current.getRootDir()) && history.contains("steamWindows:"+selected)){
                    File driveC=new File(current.getRootDir(),".wine/drive_c");
                    check+="\n\nLast Steam session\n"+StartupAttempt.windowReport(history.getInt("steamWindows:"+selected,0))
                        +"\n"+SteamLibrary.updateReport(driveC,history.getLong("steamAttempt:"+selected,0));
                }
            }
            report[0]="PixelWin "+getString(R.string.pixelwin_version)+" · Android "+Build.VERSION.RELEASE
                +"\nFree storage · "+pack.getParentFile().getUsableSpace()/1000000+" MB\n\n"
                +StartupCheck.archiveStatus(pack,RuntimeStore.SHA)+"\n\n"+check;
        },()->{
            status.setText("Startup check complete");
            if(!foreground || isFinishing())return;
            TextView body=new TextView(this);
            body.setTextIsSelectable(true);
            body.setPadding(dp(20),dp(12),dp(20),dp(12));
            body.setText(report[0]);
            ScrollView scroll=new ScrollView(this);
            scroll.addView(body);
            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("Startup files").setView(scroll)
                .setNegativeButton("Close",null)
                .setNeutralButton("Copy report",(d,w)->{
                    android.content.ClipboardManager clipboard=getSystemService(android.content.ClipboardManager.class);
                    if(clipboard!=null){
                        clipboard.setPrimaryClip(ClipData.newPlainText("PixelWin startup",report[0]));
                        status.setText("Copied startup report. No game names or raw logs included.");
                    }
                });
            if(lite==null)dialog.setPositiveButton("Lite setup",(d,w)->setupOptions());
            else if(!changed[0].isEmpty())dialog.setPositiveButton("Repair files",(d,w)->confirmStartupRepair(changed[0]));
            else if(lite.id==selected && components[0]!=null && components[0].available())
                dialog.setPositiveButton("Repair components",(d,w)->confirmComponents(selected,components[0]));
            else if(lite.id==selected && !steamInstalled())dialog.setPositiveButton("Search C:",(d,w)->searchSteamDrive());
            dialog.show();
        });
        status.setText("Checking Windows files and verifying the saved runtime…");
    }

    void verifyArchive(){
        boolean[] valid={false};
        task(()->valid[0]=RuntimePack.verify(RuntimeStore.file(this),RuntimeStore.SHA),()->{
            if(valid[0])status.setText("Runtime archive verified • SHA-256 matches");
            else if(foreground && !isFinishing())setupOptions(true);
            else status.setText("Damaged runtime archive. Open Check runtime archive to replace it.");
        });
        status.setText("Checking runtime archive…");
    }
    void setupOptions(){setupOptions(false);}
    void setupOptions(boolean damaged){
        File pack=RuntimeStore.file(this);
        long partial=StartupCheck.savedBytes(pack);
        boolean resumable=partial>0;
        String info=damaged?"Verification failed. Replace the archive to restore startup files. Installed games and settings stay in place.\n\n":
            RuntimePack.installed(pack)?"Saved runtime found. PixelWin will verify it first.\n\n":"";
        info+=resumable?"Saved download: "+partial/1000000+" MB of 700 MB. A restart may need the full download.":"Download size: 700 MB.";
        new AlertDialog.Builder(this).setTitle(damaged?"Damaged runtime archive":"Lite setup")
            .setMessage(info+"\nFree space: "+pack.getParentFile().getUsableSpace()/1000000+" MB.\n\nOr choose Winlator-Cmod-v13.1.1.apk from your phone. PixelWin checks the file before using it.")
            .setPositiveButton(resumable?"Resume":damaged?"Download":"Continue",(dialog,which)->setup(null))
            .setNeutralButton("Choose file",(dialog,which)->{
                try {
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),9);
                } catch(ActivityNotFoundException | SecurityException e){error("File picker unavailable. Try the runtime download.");}
            }).setNegativeButton("Cancel",null).show();
    }
    void setup(android.net.Uri local){
        task(()->{
            File pack=RuntimeStore.file(this);
            ImageFs image=ImageFs.find(this);
            boolean current=image.isValid() && image.getVersion()==ImageFsInstaller.LATEST_VERSION;
            boolean repair=current && !intact(image) && RuntimeRepair.canRepair(image.getRootDir());
            if(local!=null || !RuntimePack.verify(pack,RuntimeStore.SHA)){
                RuntimeStore.closeArchive();
                boolean archiveOnly=false;
                int savedId=getPreferences(0).getInt("lite",-1);
                if(repair || (image.isValid() && image.getVersion()>=ImageFsInstaller.LATEST_VERSION && intact(image))){
                    for(Container c:new ContainerManager(this).getContainers()){
                        if(c.id==savedId && LiteRecovery.usable(c.getRootDir())){archiveOnly=true;break;}
                    }
                }
                long needed=LiteRecovery.requiredSpace(archiveOnly,RuntimePack.FULL,local!=null?0:StartupCheck.savedBytes(pack));
                long missing=needed-pack.getParentFile().getUsableSpace();
                if(missing>0)throw new IOException("Free another "+((missing+999999)/1000000)+" MB and retry.");
                if(local==null){
                    Transfer.resume(new java.net.URL(RuntimeStore.URL),pack,RuntimePack.FULL,RuntimeStore.SHA,this::runtimeProgress);
                }else{
                    try(InputStream stream=getContentResolver().openInputStream(local)){
                        if(stream==null)throw new IOException("Cannot read the selected runtime.");
                        Transfer.copy(stream,pack,RuntimePack.FULL,RuntimeStore.SHA,this::runtimeProgress);
                    }
                    new File(pack.getPath()+".partial").delete();
                }
            }
            if(repair){
                repairStartupFiles(image,false);
            }
        },()->{
            busy=true;status.setText("Installing Proton and Linux…");
            ImageFs img=ImageFs.find(this);
            if(img.isValid() && (!intact(img)||img.getVersion()==0))
                ImageFsInstaller.installFromAssets(this,this::create,this::error);
            else ImageFsInstaller.installIfNeeded(this,this::create,this::error);
        });
    }
    private String environmentLabel(Container c){
        File root=new File(c.getRootDir(),".wine/drive_c");
        return c.getName()+" · #"+c.id+(lite!=null && c.id==lite.id?" · Current":"")
            +"\n"+com.winlator.cmod.core.SteamLibrary.location(root);
    }

    private void searchSteamDrive(){
        File root=drive("");
        SteamLibrary.SearchResult[] found=new SteamLibrary.SearchResult[1];
        task(()->found[0]=SteamLibrary.searchClients(root),()->{
            SteamLibrary.SearchResult result=found[0];
            showSteamResults(root,result);
        });
        status.setText("Searching this environment’s C: drive for steam.exe…");
    }

    private void showSteamResults(File root,SteamLibrary.SearchResult result){
            String summary=(result.partial?"Partial search":"Search complete")+" · "+result.paths.size()+" Steam candidates";
            status.setText(summary);
            if(!foreground || isFinishing() || lite==null || !drive("").equals(root))return;
            AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle(summary)
                .setNegativeButton("Close",null)
                .setNeutralButton("Enter path",(d,w)->chooseSteamLocation());
            if(result.paths.isEmpty()){
                dialog.setMessage(result.details())
                    .setPositiveButton("Other environments",(d,w)->findSteamEnvironments());
            }else{
                java.util.ArrayList<String> paths=new java.util.ArrayList<>(result.paths.keySet());
                paths.sort((a,b)->{
                    int healthy=Boolean.compare(result.paths.get(b),result.paths.get(a));
                    return healthy!=0?healthy:Boolean.compare(result.registered.contains(b),result.registered.contains(a));
                });
                String[] labels=new String[paths.size()];
                for(int i=0;i<paths.size();i++){
                    String path=paths.get(i);
                    labels[i]=path+"\n"+(result.registered.contains(path)?"Wine registry · ":"")+(result.paths.get(path)?"steamui.dll passed file checks":"steamui.dll · "+result.uiIssues.get(path));
                }
                dialog.setItems(labels,(d,index)->chooseSteamLocation(paths.get(index)))
                    .setPositiveButton("Search details",(d,w)->new AlertDialog.Builder(this)
                        .setTitle("Steam search").setMessage(result.details())
                        .setPositiveButton("Back to results",(details,button)->showSteamResults(root,result)).show());
            }
            dialog.show();
    }

    private void chooseSteamLocation(){
        chooseSteamLocation(SteamLibrary.savedPath(drive("")));
    }

    private void chooseSteamLocation(String initialPath){
        File root=drive("");
        EditText field=new EditText(this);
        field.setSingleLine(true);
        field.setHint("C:\\My Games\\Steam");
        field.setText(initialPath);
        AlertDialog dialog=new AlertDialog.Builder(this)
            .setTitle("Steam location · #"+lite.id)
            .setMessage("Enter the folder or full steam.exe path on this environment’s C: drive. Pasted paths can include surrounding quotes. Omit launch options. Only select a trusted installation. File checks cannot verify its publisher. If it moves, PixelWin checks the usual folders.")
            .setView(field).setNegativeButton("Cancel",null)
            .setNeutralButton("Use automatic",null).setPositiveButton("Save",null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            String input=field.getText().toString().trim();
            if(input.isEmpty()){field.setError("Enter a path or choose Use automatic.");return;}
            saveSteamLocation(root,input,field,dialog);
        });
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v->saveSteamLocation(root,"",field,dialog));
    }

    private void saveSteamLocation(File root,String input,EditText field,AlertDialog dialog){
        try{
            SteamLibrary.chooseClient(root,input);
        }catch(IOException | SecurityException e){
            field.setError(e.getMessage());
            return;
        }
        dialog.dismiss();
        home();
        status.setText(SteamLibrary.location(root));
    }

    private void steamRecovery(File expected){
        File root=drive("");
        if(!expected.equals(SteamLibrary.client(root)) || !SteamLibrary.savedIssue(root).isEmpty()){
            error("Choose a valid Steam location first.");
            return;
        }
        new AlertDialog.Builder(this).setTitle("Steam DLL recovery")
            .setMessage(SteamLibrary.fileReport(root)+"\n\nIf the files pass, try a direct launch with Steam and its bin folder on Wine’s DLL search path. This applies once and records a diagnostic log. Only use a trusted installation.\n\nFor missing or damaged files, back up saves, then run Valve setup in the same Steam folder.")
            .setNegativeButton("Cancel",null)
            .setNeutralButton("Run setup",(d,w)->installSteam())
            .setPositiveButton("Retry direct",(d,w)->{
                if(!foreground || !expected.equals(SteamLibrary.client(root)) || !root.equals(drive(""))
                        || !SteamLibrary.savedIssue(root).isEmpty()){
                    error("Steam location changed. Check Choose Steam location.");
                    return;
                }
                startSession("steam",true,false,expected,true);
            }).show();
    }

    private void steamDiagnostics(File expectedClient){
        File rootC=drive("");
        int environment=lite.id;
        SharedPreferences history=getSharedPreferences("startup",0);
        long attempt=history.getLong("steamAttempt:"+environment,0);
        String windows=history.contains("steamWindows:"+environment)
            ? "Last Steam session · "+java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(attempt))
                +"\n"+StartupAttempt.sessionReport(history.getInt("steamWindows:"+environment,0),
                    history.getString("steamHints:"+environment,""))+"\n\n":"";
        java.util.List<String> paths=new java.util.ArrayList<>();
        StringBuilder report=new StringBuilder();
        task(()->{
            paths.addAll(SteamLibrary.registryAlternatives(rootC));
            if(!paths.isEmpty()){
                report.append("Review before choosing · Wine registry\n");
                for(String path:paths)report.append(path).append("\n");
                report.append("\n");
            }
            report.append(windows);
            if(expectedClient!=null){
                report.append(SteamLibrary.updateReport(rootC,attempt)).append("\n")
                    .append(SteamLibrary.packageSummary(rootC)).append("\n\n");
            }
            report.append(SteamLibrary.fileReport(rootC)).append("\nFree storage · ")
                .append(rootC.getUsableSpace()/1000000).append(" MB\n\n");
            if(expectedClient!=null)report.append(SteamLibrary.clientStatus(rootC));
            if(expectedClient==null || getPreferences(0).getBoolean("pendingSetup:"+environment,false)){
                if(expectedClient!=null)report.append("\n\n");
                report.append(Transfer.setupReport(rootC,getCacheDir()));
            }
            report.append("\n\nFile checks cannot confirm Steam works. Review file paths before sharing.");
        },()->{
            if(!foreground || isFinishing() || lite==null || lite.id!=environment)return;
            if(!java.util.Objects.equals(expectedClient,SteamLibrary.client(rootC))){
                home();
                status.setText("Steam location changed. Reopen Steam troubleshooting to check the current files.");
                return;
            }
            status.setText("Steam file check complete");
            TextView text=new TextView(this);
            text.setTextIsSelectable(true);
            text.setPadding(dp(20),dp(12),dp(20),dp(12));
            text.setText(report.toString());
            ScrollView scroll=new ScrollView(this);
            scroll.addView(text);
            AlertDialog.Builder dialog=new AlertDialog.Builder(this)
                .setTitle("Steam startup diagnostics · #"+environment).setView(scroll)
                .setNegativeButton("Close",null)
                .setNeutralButton("Search C:",(d,w)->searchSteamDrive());
            if(expectedClient!=null)
                dialog.setPositiveButton("Diagnostic launch",(d,w)->launch("steam",true,false,expectedClient));
            else if(!paths.isEmpty())
                dialog.setPositiveButton("Review",(d,w)->reviewSteamLocations(paths));
            else dialog.setPositiveButton("Check desktop",(d,w)->launch("desktop",true));
            dialog.show();
        });
    }

    private void reviewSteamLocations(java.util.List<String> paths){
        if(!foreground || isFinishing() || paths.isEmpty())return;
        if(paths.size()==1)chooseSteamLocation(paths.get(0));
        else searchSteamDrive();
    }

    private void findSteamEnvironments(){
        java.util.ArrayList<Container> choices=new java.util.ArrayList<>();
        java.util.ArrayList<String> labels=new java.util.ArrayList<>();
        java.util.ArrayList<java.util.List<String>> alternatives=new java.util.ArrayList<>();
        task(()->{
            for(Container c:new ContainerManager(this).getContainers()){
                if(!LiteRecovery.candidate(c.getRootDir(),c.getWineVersion()))continue;
                choices.add(c);
                java.util.List<String> paths=SteamLibrary.registryAlternatives(new File(c.getRootDir(),".wine/drive_c"));
                alternatives.add(paths);
                String hint=paths.isEmpty()?"":"\nWine registry · "+paths.get(0)
                    +(paths.size()==1?"":" (+"+(paths.size()-1)+" more)");
                labels.add(environmentLabel(c)+hint);
            }
        },()->{
            status.setText("Checked "+choices.size()+" compatible Windows environments.");
            if(!foreground || isFinishing() || choices.isEmpty())return;
            new AlertDialog.Builder(this).setTitle("Windows environments")
                .setItems(labels.toArray(new String[0]),(d,index)->{
                    Container selected=choices.get(index);
                    java.util.List<String> paths=alternatives.get(index);
                    if(selected.id==lite.id){
                        reviewSteamLocations(paths);
                        return;
                    }
                    new AlertDialog.Builder(this).setTitle("Switch Windows environment?")
                        .setMessage(labels.get(index)+"\n\nThis changes the C: drive used by PixelWin and game shortcuts. Your files stay in place. Automatic startup will be set to Launcher.")
                        .setNegativeButton("Cancel",null)
                        .setPositiveButton("Switch",(dialog,which)->{
                            if(!LiteRecovery.candidate(selected.getRootDir(),selected.getWineVersion())){
                                status.setText("Environment unavailable. Scan again.");
                                return;
                            }
                            getPreferences(0).edit().putInt("lite",selected.id).putInt("boot",0)
                                .putBoolean("win10-"+selected.id,true).putBoolean("display013",true).apply();
                            home();
                            status.setText(lite!=null && lite.id==selected.id?"Using "+selected.getName():"Environment unavailable.");
                            if(lite!=null && lite.id==selected.id)reviewSteamLocations(paths);
                        }).show();
                }).setNegativeButton("Close",null).show();
        });
        status.setText("Checking Steam locations…");
    }

    void create(){
        if(isDestroyed())return;
        String problem=runtimeProblem();
        if(!problem.isEmpty()){error(problem);return;}
        int savedId=getPreferences(0).getInt("lite",-1);
        java.util.ArrayList<Container> choices=new java.util.ArrayList<>();
        for(Container c:new ContainerManager(this).getContainers()){
            if(c.id==savedId && LiteRecovery.usable(c.getRootDir())){
                home();
                status.setText("Reconnected to "+c.getName());
                return;
            }
            if(LiteRecovery.candidate(c.getRootDir(),c.getWineVersion()))choices.add(c);
        }
        if(savedId<1 && choices.isEmpty()){createFresh();return;}
        home();
        String[] labels=new String[choices.size()];
        for(int i=0;i<labels.length;i++){
            Container c=choices.get(i);
            labels[i]=environmentLabel(c);
        }
        AlertDialog.Builder dialog=new AlertDialog.Builder(this)
            .setTitle("Recover PixelWin Lite")
            .setNegativeButton("Cancel",null)
            .setPositiveButton("Create new",(unused,which)->createFresh());
        if(choices.isEmpty())dialog.setMessage("Your saved environment could not be opened. Creating a new one leaves the old files in place.");
        else dialog.setItems(labels,(unused,index)->{
            Container c=choices.get(index);
            getPreferences(0).edit().putInt("lite",c.id).putBoolean("win10-"+c.id,true)
                .putBoolean("display013",true).apply();
            home();
            status.setText("Reconnected to "+c.getName());
        });
        dialog.show();
    }
    void createFresh(){
        busy=true;
        status.setText("Creating your Windows environment…");
        try{
            ContentsManager cm=new ContentsManager(this);cm.syncContents();
            File shared=new File(getFilesDir(),"Shared");shared.mkdirs();
            JSONObject config=new JSONObject().put("name","PixelWin Lite").put("wineVersion","proton-9.0-arm64ec")
                .put("emulator","fexcore").put("wincomponents",Container.DEFAULT_WINCOMPONENTS)
                .put("drives","D:"+shared).put("screenSize",GAME_SIZE).put("graphicsDriver","wrapper")
                .put("graphicsDriverConfig",Container.DEFAULT_GRAPHICSDRIVERCONFIG.replace("adrenotoolsTurnip=1","adrenotoolsTurnip=0"))
                .put("envVars","MESA_SHADER_CACHE_DISABLE=false MESA_SHADER_CACHE_MAX_SIZE=256MB WINEESYNC=1 MANGOHUD=0")
                .put("dxwrapper","dxvk").put("dxwrapperConfig",applyProfile(Container.DEFAULT_DXWRAPPERCONFIG,1));
            new ContainerManager(this).createContainerAsync(config,cm,c->{
                if(c!=null)getPreferences(0).edit().putInt("lite",c.id).apply();
                if(!isDestroyed()){if(c==null)error("Windows files could not be installed. Check free space and retry setup.");else home();}
            });
        }catch(Exception e){error(e.toString());}
    }
}
