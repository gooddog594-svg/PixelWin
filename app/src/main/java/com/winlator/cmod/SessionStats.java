package com.winlator.cmod;

import android.content.*;
import android.os.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/** Local, opt-in samples. X11 window updates are not presented frames. */
final class SessionStats {
    volatile AtomicLong updates;
    private ScheduledExecutorService worker;
    static File file(Context c){return new File(c.getNoBackupFilesDir(),"session.csv");}
    void start(Context c){
        if(worker!=null||!c.getSharedPreferences("metrics",0).getBoolean("enabled",false))return;
        Context app=c.getApplicationContext();
        long start=SystemClock.elapsedRealtime();
        AtomicLong counter = new AtomicLong();
        updates = counter;
        worker=Executors.newSingleThreadScheduledExecutor();
        worker.scheduleWithFixedDelay(()->{
            File log=file(app);
            try{
                BatteryManager bm=app.getSystemService(BatteryManager.class);
                Intent battery=app.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                int temp=battery==null?-1:battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,-1);
                int charge=bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
                boolean append=log.length()>0 && log.length()<2097152;
                try(PrintWriter out=new PrintWriter(new FileOutputStream(log,append))){
                    if(!append)out.println("resume_elapsed_ms,sample_elapsed_ms,host_pss_kib,host_cumulative_cpu_ms,thermal_status,battery_tenths_c,charge_uah,application_window_updates");
                    out.println(start+","+SystemClock.elapsedRealtime()+","+Debug.getPss()+","+android.os.Process.getElapsedCpuTime()+","+
                        app.getSystemService(PowerManager.class).getCurrentThermalStatus()+","+(temp==-1?"":temp)+","+
                        (charge==Integer.MIN_VALUE?"":charge)+","+counter.getAndSet(0));
                }
            }catch(IOException|RuntimeException e){android.util.Log.w("PixelWin","Sample skipped",e);}
        },0,5,TimeUnit.SECONDS);
    }
    void stop(){updates=null;if(worker!=null){worker.shutdownNow();worker=null;}}
}
