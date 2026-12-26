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
import com.winlator.cmod.core.RuntimeStore;
import com.winlator.cmod.core.RuntimePack;
import com.winlator.cmod.core.LiteRecovery;
import com.winlator.cmod.core.Transfer;
import com.winlator.cmod.core.OutputScale;

import com.winlator.cmod.xenvironment.*;
import org.json.JSONObject;
import java.io.*;

public final class LiteActivity extends AppCompatActivity {
    static final String[] modes={"Battery Saver","Balanced","Performance","Maximum Performance","Efficient Performance",
        "Low power","Smooth","High frame rate","High frame rate","High frame rate"};
    static final String GAME_SIZE="1280x720";

    static final int MINT=0xff63bbff, GRAY=0xffbac6d1, BG=0xff171717;
    LinearLayout panel;
    TextView status;
    Container lite;
    private static final String GAME_ACTION="com.winlator.cmod.OPEN_PINNED_GAME";
    private String pendingGame;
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
        shape.setColor(primary?0xff0067b8:0xff303030);
        t.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x55ffffff),shape,null));
        t.setPadding(dp(16),dp(13),dp(16),dp(13));
        ((LinearLayout.LayoutParams)t.getLayoutParams()).topMargin=dp(3);
        t.setFocusable(true);t.setMinHeight(dp(48));
        t.setOnClickListener(v->{if(!busy)r.run();});
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        firstLaunch = b == null && Intent.ACTION_MAIN.equals(getIntent().getAction())
                && !getIntent().getBooleanExtra("pixelwin_return_to_launcher",false);
        if(b==null && GAME_ACTION.equals(getIntent().getAction())){
            String key=getIntent().getStringExtra("shortcut");
            if(key!=null && key.length()==36)
                pendingGame=getSharedPreferences("pinned_games",0).getString("token:"+key,null);
        }
        PreferenceManager.getDefaultSharedPreferences(this).edit().putBoolean("dark_mode",true).apply();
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
    private void showLauncher(){
        if(!busy) home();
        if(pendingGame!=null && lite!=null && !busy){
            String id=pendingGame;
            pendingGame=null;
            File driveC=drive("");
            task(()->{
                if(!com.winlator.cmod.core.SteamLibrary.hasGame(driveC,id))
                    throw new IOException("Game unavailable. Check Installed Steam games.");
            },()->{
                if(!isFinishing() && foreground) launch("game:"+id);
                else if(!isFinishing()) status.setText("Open Installed Steam games to launch.");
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
    private void startPreferredSession(){
        int choice=getPreferences(0).getInt("boot",0);
        if(choice!=1 && choice!=2) return;
        if(choice==2 && !steamInstalled()){
            status.setText("Install Steam to use automatic Steam startup.");
            return;
        }
        Runnable boot=()->{
            cancelBoot();
            launch(choice==1?"desktop":"steam");
        };
        bootDialog=new AlertDialog.Builder(this)
            .setTitle(choice==1?"Start Windows 10-style desktop":"Start Steam")
            .setMessage("Starting in 3 seconds…")
            .setPositiveButton("Start now",(dialog,which)->boot.run())
            .setNegativeButton("Stay in launcher",(dialog,which)->cancelBoot())
            .setOnCancelListener(dialog->cancelBoot()).show();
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
    boolean ready(){
        if(!RuntimePack.installed(RuntimeStore.file(this)))return false;
        ImageFs img=ImageFs.find(this);
        return img.isValid() &&
            img.getVersion()>=ImageFsInstaller.LATEST_VERSION &&
            intact(img);
    }
    boolean intact(ImageFs img){
        for(String part:new String[]{"bin/wine","bin/wineserver","lib/wine/i386-windows/ntdll.dll","lib/wine/aarch64-windows/ntdll.dll"})
            if(new File(img.getRootDir(),"opt/proton-9.0-arm64ec/"+part).length()==0)return false;
        return true;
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
        row("PIXELWIN    /    0.1.29    DEV",12,MINT).setLetterSpacing(.14f);
        row("PixelWin Lite",35,Color.WHITE).setTypeface(Typeface.DEFAULT_BOLD);
        status=row(Build.MODEL+"   ·   "+Build.SOC_MODEL+"   ·   Android "+Build.VERSION.RELEASE,15,GRAY);
        lite=null;
        int savedId=getPreferences(0).getInt("lite",-1);
        if(ready())for(Container c:new ContainerManager(this).getContainers())
            if(c.id==savedId && LiteRecovery.usable(c.getRootDir())){lite=c;break;}
        if(lite==null){
            row("Run Windows apps locally with Proton 9 ARM64EC, FEX and system Vulkan. No ISO required.",18,Color.WHITE);
            row("Setup reads runtime files from the Winlator Cmod 13.1.1 release on GitHub. Allow 700 MB of data and 5 GB of free space. Keep this screen open.",15,GRAY);
            if(savedId>0)row("Repair checks the runtime and reconnects your saved environment when available.",15,MINT);
            action(savedId>0?"Repair PixelWin Lite":"Set up PixelWin Lite",true,this::setupOptions);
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
            boolean installed=steamInstalled();
            int boot=getPreferences(0).getInt("boot",0);
            action("Boot Windows 10-style desktop",true,()->launch("desktop"));
            action("On startup   ·   "+(boot==1?"Desktop":boot==2 && installed?"Steam":"Launcher"),false,this::launcherOptions);
            PowerManager power=getSystemService(PowerManager.class);
            action("Phone optimisation",false,this::phoneOptions);
            action("Android Battery Saver   ·   "+(power.isPowerSaveMode()?"On":"Off")+"   ›",false,this::batterySettings);
            row("Thermal scaling lowers output down to 720p when hot. Brightness and screen-awake settings apply only inside PixelWin. The optional Battery Saver cap is applied when launching a DXVK session. 50 FPS is a game cap, not a display refresh rate. "+
                (power.isSustainedPerformanceModeSupported()?"Sustained mode may trade peak speed for steadier play. ":"")+
                "Battery Saver is controlled in Android settings.",14,GRAY);
            action(installed?"Open Steam":"Install Steam from Valve",true,()->{
                if(installed)launch("steam");
                else installSteam();
            });
            if(installed){
                action("Installed Steam games",false,this::games);
                action("Steam troubleshooting",false,this::showSteamReport);
                action("Run Steam setup again",false,()->new AlertDialog.Builder(this)
                    .setTitle("Run Valve’s installer again?")
                    .setMessage("Use this if Steam setup was interrupted. Choose your existing Steam folder in the installer. Back up local saves first.")
                    .setNegativeButton("Cancel",null)
                    .setPositiveButton("Run setup",(dialog,which)->installSteam()).show());
            }
            if(new File(getFilesDir(),"last-wine-debug.txt").isFile())
                action("View last Wine debug log",false,this::showWineLog);
            action("Test x64 and Direct3D 11",false,()->task(()->{
                try(InputStream in=getAssets().open("PixelProbe.exe")){
                    Transfer.copy(in,drive("PixelProbe.exe"),1048576,null,this::progress);
                }
            },()->launch("probe")));

            action("Import and run an EXE",false,()->startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),7));
            if(drive("PixelWin.exe").isFile())action("Run last imported EXE",false,()->launch("import"));
            action("Game shortcuts",false,()->manager(R.id.main_menu_shortcuts));
            row("CONFIGURE",13,MINT).setLetterSpacing(.12f);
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
    private void showSteamReport(){
        File driveC = drive("");
        String[] report = new String[1];
        task(()->report[0] = com.winlator.cmod.core.SteamLibrary.clientStatus(driveC)+
                "\nFree storage: "+driveC.getUsableSpace()/1000000+" MB",()->{
            status.setText("Steam file checks complete");
            if (isFinishing() || !foreground) return;
            new AlertDialog.Builder(this)
                    .setTitle("Steam startup diagnostics")
                    .setMessage(report[0]+
                        "\n\nDiagnostic launch uses normal Steam settings even if safe mode is saved. If Steam shows an error, open the in-session Logs menu and inspect Wine errors. Logs may contain private paths or account details; review before sharing."+
                        "\n\nSafe-mode launch also disables Steam's browser sandbox and GPU process, which are common Wine failure points. Use it to test startup, not as the everyday way to browse the store."+
                        "\n\nSteam safe mode preference: "+(getSharedPreferences("output",0).getBoolean("steamSafeMode",false)?"On":"Off")+" (Configure).")
                    .setNegativeButton("Close",null)
                    .setNeutralButton("Safe-mode launch",(d,w)->launch("steam",true,true))
                    .setPositiveButton("Diagnostic launch",(d,w)->launch("steam",true,false)).show();
        });
        status.setText("Checking Steam files…");
    }

    private void showWineLog(){
        String[] report = new String[1];
        task(()->{
            File file = new File(getFilesDir(),"last-wine-debug.txt");
            String log = com.winlator.cmod.core.LogTail.readRecent(file,262144);
            report[0] = com.winlator.cmod.core.SteamLibrary.diagnosticHint(log)+"\n\n"+
                (log.isEmpty() ? "No Wine debug output captured." : log);
        },()->{
            status.setText("Wine log loaded");
            if (isFinishing() || !foreground) return;
            TextView details = new TextView(this);
            details.setTextIsSelectable(true);
            details.setText(report[0]);
            ScrollView scroll = new ScrollView(this);
            scroll.addView(details);
            new AlertDialog.Builder(this).setTitle("Wine debug log · review before sharing")
                .setView(scroll).setPositiveButton("Close",null).show();
        });
    }

    private void installSteam(){
        final long size=2380800L;
        File target=drive("SteamSetup.exe");
        File cache=new File(getCacheDir(),"steam-7d365453.exe");
        task(()->Transfer.installer(
            new java.net.URL("https://cdn.akamai.steamstatic.com/client/installer/SteamSetup.exe"),
            cache,target,size,"7d3654531c32d941b8cae81c4137fc542172bfa9635f169cb392f245a0a12bcb",
            bytes->runOnUiThread(()->status.setText(bytes==size?"Preparing Steam setup…":
                "Steam installer · "+(bytes*100/size)+"%"))),()->{
            if(foreground && !isFinishing()) launch("setup");
            else home();
        });
    }
    void games(){
        File folder=drive("");
        java.util.Map<String,String> entries=new java.util.LinkedHashMap<>();
        task(()->com.winlator.cmod.core.SteamLibrary.installed(folder).entrySet().stream()
            .sorted(java.util.Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
            .forEachOrdered(e->entries.put(e.getKey(),e.getValue())),()->{
            home();
            if(entries.isEmpty()){status.setText("No installed games found in Steam libraries on C drive.");return;}
            String[] ids=entries.keySet().toArray(new String[0]);
            new AlertDialog.Builder(this).setTitle("Launch through Steam")
                .setItems(entries.values().toArray(new String[0]),(d,i)->gameProfile(ids[i],entries.get(ids[i]))).show();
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
        Runnable save=()->prefs.edit().putInt(id,fps.getSelectedItemPosition())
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
            .putExtra("shortcut",token).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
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
    void launch(String target,boolean diagnostics,boolean requestedSafeMode){
        final boolean safeMode=com.winlator.cmod.core.SteamLibrary.safeMode(target,requestedSafeMode,
            !diagnostics && getSharedPreferences("output",0).getBoolean("steamSafeMode",false));
        if(("steam".equals(target)||target.startsWith("game:")) && !steamInstalled()){
            error("Steam was moved or removed. Check its installation.");
            return;
        }
        startActivity(new Intent(this,XServerDisplayActivity.class).putExtra("container_id",lite.id).putExtra("pixelwin",target).putExtra("steam_diagnostics",diagnostics).putExtra("steam_safe_mode",safeMode));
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
        if(code!=7||result!=RESULT_OK||data==null||data.getData()==null||lite==null)return;
        new AlertDialog.Builder(this).setTitle("Run this program?").setMessage("This replaces the last imported EXE. It can access your Lite files, including Steam data. Only continue if you trust it.")
            .setNegativeButton("Cancel",null).setPositiveButton("Run",(d,w)->task(()->{
                try(InputStream stream=getContentResolver().openInputStream(data.getData())){
                    Transfer.copy(stream,drive("PixelWin.exe"),4L<<30,null,this::progress);
                }
            },()->launch("import"))).show();
    }
    interface Work {void run() throws Exception;}
    void runtimeProgress(long bytes){
        runOnUiThread(()->status.setText(bytes==RuntimePack.FULL?"Verifying runtime…":
            "Runtime   "+(bytes*100/RuntimePack.FULL)+"%   ·   "+bytes/1000000+" / 700 MB"));
    }
    void progress(long bytes){runOnUiThread(()->status.setText("Transferring   "+bytes/1000000+" MB"));}
    void error(String message){home();status.setText("Setup or launch failed. "+message);}
    void task(Work work,Runnable done){
        busy=true;((ScrollView)panel.getParent()).scrollTo(0,0);status.setText("Preparing files…");getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        new Thread(()->{
            try{work.run();runOnUiThread(()->{if(!isDestroyed()){busy=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);done.run();}});}
            catch(Exception e){runOnUiThread(()->{if(!isDestroyed())error(LiteRecovery.failureMessage(e));});}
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
    void verifyArchive(){
        boolean[] valid={false};
        task(()->valid[0]=RuntimePack.verify(RuntimeStore.file(this),RuntimeStore.SHA),()->{
            if(valid[0])status.setText("Runtime archive verified • SHA-256 matches");
            else new AlertDialog.Builder(this).setTitle("Damaged runtime archive")
                .setMessage("Download a verified replacement (700 MB)? Installed games and settings stay in place.")
                .setNegativeButton("Cancel",null).setPositiveButton("Download",(d,w)->task(()->{
                    RuntimeStore.closeArchive();
                    Transfer.resume(new java.net.URL(RuntimeStore.URL),RuntimeStore.file(this),RuntimePack.FULL,RuntimeStore.SHA,this::runtimeProgress);
                },()->status.setText("Runtime archive replaced and verified."))).show();
        });
        status.setText("Checking runtime archive…");
    }
    void setupOptions(){
        File pack=RuntimeStore.file(this);
        long partial=new File(pack.getPath()+".partial").length();
        boolean resumable=partial>0 && partial<=RuntimePack.FULL;
        String info=RuntimePack.installed(pack)?"Saved runtime found. PixelWin will verify it first.":
            resumable?"Saved download: "+partial/1000000+" MB of 700 MB.":"Download size: 700 MB.";
        new AlertDialog.Builder(this).setTitle("Lite setup")
            .setMessage(info+"\nFree space: "+pack.getParentFile().getUsableSpace()/1000000+" MB.\n\nOr choose Winlator-Cmod-v13.1.1.apk from your phone. PixelWin checks the file before using it.")
            .setPositiveButton(resumable?"Resume":"Continue",(dialog,which)->setup(null))
            .setNeutralButton("Choose file",(dialog,which)->{
                try {
                    startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),9);
                } catch(ActivityNotFoundException e){error("No file picker available.");}
            }).setNegativeButton("Cancel",null).show();
    }
    void setup(android.net.Uri local){
        task(()->{
            File pack=RuntimeStore.file(this);
            ImageFs image=ImageFs.find(this);
            if(local==null && RuntimePack.verify(pack,RuntimeStore.SHA)){
                // The archive is already on disk, but extraction may still need space.
                // Reconnecting an intact image requires no new extraction.
                if (!image.isValid() || image.getVersion()<ImageFsInstaller.LATEST_VERSION || !intact(image))
                    LiteRecovery.checkSpace(pack.getParentFile().getUsableSpace(),
                            LiteRecovery.requiredSpace(false,RuntimePack.FULL,RuntimePack.FULL));
            }else{
                RuntimeStore.closeArchive();
                boolean archiveOnly=false;
                int savedId=getPreferences(0).getInt("lite",-1);
                if(image.isValid() && image.getVersion()>=ImageFsInstaller.LATEST_VERSION && intact(image)){
                    for(Container c:new ContainerManager(this).getContainers()){
                        if(c.id==savedId && LiteRecovery.usable(c.getRootDir())){archiveOnly=true;break;}
                    }
                }
                long needed=LiteRecovery.requiredSpace(archiveOnly,RuntimePack.FULL,local!=null?0:new File(pack.getPath()+".partial").length());
                LiteRecovery.checkSpace(pack.getParentFile().getUsableSpace(),needed);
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
        },()->{
            busy=true;status.setText("Installing Proton and Linux…");
            ImageFs img=ImageFs.find(this);
            if(img.isValid() && (!intact(img)||img.getVersion()==0))
                ImageFsInstaller.installFromAssets(this,this::create);
            else ImageFsInstaller.installIfNeeded(this,this::create);
        });
    }
    void create(){
        if(isDestroyed())return;
        if(!ready()){error("Incomplete runtime. Check storage and retry.");return;}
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
            labels[i]=c.getName()+" · #"+c.id;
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
        }catch(Exception e){error(LiteRecovery.failureMessage(e));}
    }
}
