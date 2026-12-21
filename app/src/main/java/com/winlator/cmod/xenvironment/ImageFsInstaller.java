package com.winlator.cmod.xenvironment;

import android.app.AlertDialog;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.text.Html;
import android.util.Log;

import androidx.appcompat.app.AppCompatActivity;

import com.winlator.cmod.MainActivity;
import com.winlator.cmod.R;
import com.winlator.cmod.SettingsFragment;
import com.winlator.cmod.container.Container;
import com.winlator.cmod.container.ContainerManager;
import com.winlator.cmod.contents.ContentProfile;
import com.winlator.cmod.contents.ContentsManager;
import com.winlator.cmod.core.AppUtils;
import com.winlator.cmod.core.DownloadProgressDialog;
import com.winlator.cmod.core.FileUtils;
import com.winlator.cmod.core.PreloaderDialog;
import com.winlator.cmod.core.TarCompressorUtils;
import com.winlator.cmod.core.WineInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;

public abstract class ImageFsInstaller {
    public static final byte LATEST_VERSION = 24;

    private static void resetContainerImgVersions(Context context) {
        ContainerManager manager = new ContainerManager(context);
        for (Container container : manager.getContainers()) {
            String imgVersion = container.getExtra("imgVersion");
            String wineVersion = container.getWineVersion();
            if (!imgVersion.isEmpty() && WineInfo.isMainWineVersion(wineVersion) && Short.parseShort(imgVersion) <= 5) {
                container.putExtra("wineprefixNeedsUpdate", "t");
            }

            container.putExtra("imgVersion", null);
            container.saveData();
        }
    }

    public static boolean installWineFromAssets(final AppCompatActivity activity) {
        String[] versions = activity.getResources().getStringArray(R.array.wine_entries);
        File rootDir = ImageFs.find(activity).getRootDir();
        for (String version : versions) {
            File outFile = new File(rootDir, "/opt/" + version);
            outFile.mkdirs();
            if (!TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, activity, version + ".txz", outFile)) return false;
        }
        return true;
    }

    public static void installFromAssets(AppCompatActivity activity) {
        installFromAssets(activity, null);
    }

    public static void installFromAssets(AppCompatActivity activity, Runnable done) {
        installFromAssets(activity, done, message -> {
            android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_LONG).show();
        });
    }

    public static void installFromAssets(AppCompatActivity activity, Runnable done,
                                         java.util.function.Consumer<String> failed) {
        AppUtils.keepScreenOn(activity);
        ImageFs image = ImageFs.find(activity);
        File root = image.getRootDir();
        DownloadProgressDialog dialog = new DownloadProgressDialog(activity);
        dialog.show(R.string.installing_system_files);
        new Thread(() -> {
            String step = "Opening runtime archive";
            String failure = null;
            try (java.util.zip.ZipFile pack = new java.util.zip.ZipFile(
                    com.winlator.cmod.core.RuntimeStore.file(activity))) {
                java.util.Map<String, File> outputs = new java.util.LinkedHashMap<>();
                outputs.put("imagefs.txz", root);
                for (String version : activity.getResources().getStringArray(R.array.wine_entries))
                    outputs.put(version + ".txz", new File(root, "opt/" + version));

                // Check all entries before clearing any installed files.
                long total = 0;
                for (String asset : outputs.keySet()) {
                    step = "Checking " + asset;
                    java.util.zip.ZipEntry entry = pack.getEntry("assets/" + asset);
                    if (entry == null || entry.getSize() <= 0) throw new IOException("Missing or empty archive");
                    total += entry.getSize();
                }
                step = "Preparing runtime folders";
                SettingsFragment.resetEmulatorsVersion(activity);
                java.nio.file.Files.deleteIfExists(image.getImgVersionFile().toPath());
                clearRootDir(root);
                final long bytes = total;
                long[] read = {0};
                int[] last = {0};
                for (String asset : outputs.keySet()) {
                    step = "Installing " + asset;
                    File destination = outputs.get(asset);
                    if (!destination.isDirectory() && !destination.mkdirs())
                        throw new IOException("Cannot create destination folder");
                    try (InputStream stream = new java.io.FilterInputStream(
                            pack.getInputStream(pack.getEntry("assets/" + asset))) {
                        private void count(int n) {
                            if (n <= 0) return;
                            read[0] += n;
                            int percent = (int)Math.min(99, read[0] * 100 / bytes);
                            if (percent <= last[0]) return;
                            last[0] = percent;
                            activity.runOnUiThread(() -> {
                                if (!activity.isDestroyed()) dialog.setProgress(percent);
                            });
                        }
                        @Override public int read() throws IOException {
                            int value = super.read();
                            if (value >= 0) count(1);
                            return value;
                        }
                        @Override public int read(byte[] buffer, int offset, int length) throws IOException {
                            int n = super.read(buffer, offset, length);
                            count(n);
                            return n;
                        }
                    }) {
                        if (!TarCompressorUtils.extract(TarCompressorUtils.Type.XZ, stream, destination))
                            throw new IOException("Extraction failed. Check free storage and retry setup.");
                    }
                }
                step = "Checking installed files";
                String issues = com.winlator.cmod.core.StartupCheck.runtimeIssues(root);
                if (!issues.isEmpty()) throw new IOException(issues);
                step = "Saving runtime version";
                resetContainerImgVersions(activity);
                image.createImgVersionFile(LATEST_VERSION);
                if (image.getVersion() != LATEST_VERSION) throw new IOException("Cannot save .img_version");
            } catch (Exception e) {
                Log.e("ImageFsInstaller", step, e);
                failure = step + " — " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            } finally {
                String error = failure;
                activity.runOnUiThread(() -> {
                    dialog.close();
                    if (activity.isFinishing() || activity.isDestroyed()) return;
                    if (error != null) failed.accept(error);
                    else if (done != null) done.run();
                });
            }
        }, "PixelWin-install").start();
    }

    public static void installIfNeeded(final AppCompatActivity activity) {
        ImageFs imageFs = ImageFs.find(activity);
        if (!imageFs.isValid() || imageFs.getVersion() < LATEST_VERSION) installFromAssets(activity);
    }

    public static void installIfNeeded(final AppCompatActivity activity, final Runnable onCompletion) {
        installIfNeeded(activity, onCompletion, message ->
            android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_LONG).show());
    }

    public static void installIfNeeded(AppCompatActivity activity, Runnable onCompletion,
                                       java.util.function.Consumer<String> failed) {
        ImageFs imageFs = ImageFs.find(activity);

        // Fresh Install. The imagefs is not valid/doesn't exist.
        if (!imageFs.isValid()) {
            // Silently install without showing a warning dialog.
            installFromAssets(activity, onCompletion, failed);
        }
        // Update. The imagefs exists but is an old version.
        else if (imageFs.getVersion() < LATEST_VERSION) {
            // Show the warning dialog because the user is updating.
            String htmlMessageString = activity.getString(R.string.system_update_warning);
            CharSequence formattedMessage;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                formattedMessage = Html.fromHtml(htmlMessageString, Html.FROM_HTML_MODE_LEGACY);
            } else {
                //noinspection deprecation
                formattedMessage = Html.fromHtml(htmlMessageString);
            }
            new AlertDialog.Builder(activity)
                    .setTitle("System Files Update Required")
                    .setMessage(formattedMessage)
                    .setCancelable(false)
                    .setPositiveButton("Continue", (dialog, which) -> {
                        installFromAssets(activity, onCompletion, failed);
                    })
                    .show();
        }
        // Already Up-to-Date.
        else if (onCompletion != null) {
            onCompletion.run();
        }
    }

    private static void clearOptDir(File optDir) {
        File[] files = optDir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.getName().equals("installed-wine")) continue;
                FileUtils.delete(file);
            }
        }
    }

    private static void clearRootDir(File rootDir) {
        if (rootDir.isDirectory()) {
            File[] files = rootDir.listFiles();
            if (files != null) {
                for (File file : files) {
                    if (file.isDirectory()) {
                        String name = file.getName();
                        if (name.equals("opt") && !java.nio.file.Files.isSymbolicLink(file.toPath())) {
                            clearOptDir(file);
                            continue;
                        }
                        if (name.equals("home")) {
                            continue;
                        }
                    }
                    FileUtils.delete(file);
                }
            }
        }
        else rootDir.mkdirs();
    }

    private static void installGuestLibs(Context ctx) {
        final String ASSET_TAR = "evshim.tzst";          // ➊  add this to assets/
        File imagefs = new File(ctx.getFilesDir(), "imagefs");
        // ➋  Unpack straight into imagefs, preserving relative paths.
        try (InputStream in  = ctx.getAssets().open(ASSET_TAR)) {
            TarCompressorUtils.extract(
                    TarCompressorUtils.Type.ZSTD,      // you said .tzst
                    in, imagefs);                      // helper already exists in the project
        } catch (IOException e) {
            Log.e("ImageFsInstaller", "evshim deploy failed", e);
            return;
        }

        // ➌  Make sure the new libs are world-readable / executable
        chmod(new File(imagefs, "lib/libevshim.so"));
        chmod(new File(imagefs, "lib/libSDL2.so"));
        chmod(new File(imagefs, "lib/libSDL2-2.0.so"));
        chmod(new File(imagefs, "lib/libSDL2-2.0.so.0"));
    }
    private static void chmod(File f) { if (f.exists()) FileUtils.chmod(f, 0755);}
}