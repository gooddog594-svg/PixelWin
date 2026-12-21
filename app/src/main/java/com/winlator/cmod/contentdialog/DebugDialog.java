package com.winlator.cmod.contentdialog;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;

import com.winlator.cmod.R;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.Callback;
import com.winlator.cmod.core.UnitUtils;
import com.winlator.cmod.widget.LogView;

import com.winlator.cmod.core.WineLog;
import java.io.IOException;

public class DebugDialog extends ContentDialog implements Callback<String> {
    private final LogView logView;
    private static boolean paused = false;
    private WineLog writer;

    public DebugDialog(@NonNull Context context) { this(context, 0); }

    public DebugDialog(@NonNull Context context, int environmentId) {
        super(context, R.layout.debug_dialog);
        setIcon(R.drawable.icon_debug);
        setTitle(context.getString(R.string.logs));
        logView = findViewById(R.id.LogView);
        
        logView.getLayoutParams().width = (int)UnitUtils.dpToPx(UnitUtils.pxToDp(AppUtils.getScreenWidth()) * 0.7f);

        findViewById(R.id.BTCancel).setVisibility(View.GONE);

        LinearLayout llBottomBarPanel = findViewById(R.id.LLBottomBarPanel);
        llBottomBarPanel.setVisibility(View.VISIBLE);

        View toolbarView = LayoutInflater.from(context).inflate(R.layout.debug_toolbar, llBottomBarPanel, false);
        toolbarView.findViewById(R.id.BTClear).setOnClickListener((v) -> logView.clear());
        toolbarView.findViewById(R.id.BTPause).setOnClickListener((v) -> {
            setPaused(!paused);
            ((ImageButton)v).setImageResource(getPaused() ? R.drawable.icon_play : R.drawable.icon_pause);
        });
        llBottomBarPanel.addView(toolbarView);
        try {
            writer = new WineLog(WineLog.file(context.getFilesDir(), environmentId));
        }
        catch (IOException e) {
            android.util.Log.w("PixelWin", "Cannot save debug log", e);
        }
    }

    @Override
    public synchronized void call(final String line) {
        String bounded = line.length() > 4096 ? line.substring(0,4096) : line;
        if (!getPaused()) logView.append(bounded+"\n");
        if (writer == null) return;
        try {
            writer.append(bounded);
        }
        catch (IOException e) {
            closeLog();
            android.util.Log.w("PixelWin", "Cannot write debug log", e);
        }
    }
    
    public synchronized void closeLog() {
        if (writer == null) return;
        try { writer.close(); } catch (IOException ignored) {}
        writer = null;
    }

    public static void setPaused(boolean cond) {
        paused = cond;
    }
    
    public static boolean getPaused() {
        return paused;
    }
}
