package net.kdt.pojavlaunch.tasks;

import static net.kdt.pojavlaunch.PojavApplication.sExecutorService;
import static net.kdt.pojavlaunch.utils.DownloadUtils.downloadString;

import android.util.Log;

import androidx.annotation.Nullable;

import com.google.gson.JsonIOException;
import com.google.gson.JsonSyntaxException;
import com.google.gson.stream.JsonReader;

import net.kdt.pojavlaunch.JMinecraftVersionList;
import net.kdt.pojavlaunch.Tools;
import net.kdt.pojavlaunch.prefs.LauncherPreferences;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.IOException;

public class AsyncVersionList {

    private static final String TAG = "AsyncVersionList";
    private static final long CACHE_VALID_TIME = 86400000L;

    public void getVersionList(@Nullable VersionDoneListener listener,
                               boolean secondPass) {
        sExecutorService.execute(() -> {
            File versionFile = new File(
                    Tools.DIR_CACHE,
                    "version_list.json"
            );

            JMinecraftVersionList versionList = null;

            try {
                if (!versionFile.exists()
                        || System.currentTimeMillis()
                        > versionFile.lastModified() + CACHE_VALID_TIME) {

                    versionList = downloadVersionList(
                            LauncherPreferences.PREF_VERSION_REPOS,
                            versionFile
                    );
                }
            } catch (Exception e) {
                Log.e(TAG, "Version manifest refresh failed", e);
            }

            if (!isValidVersionList(versionList)) {
                versionList = readCachedVersionList(versionFile);
            }

            if (!isValidVersionList(versionList)
                    && !secondPass) {
                Log.w(TAG, "Retrying version manifest loading");

                getVersionList(listener, true);
                return;
            }

            if (!isValidVersionList(versionList)) {
                Log.e(TAG, "Unable to load a valid Minecraft version manifest");
                versionList = null;
            }

            if (listener != null) {
                listener.onVersionDone(versionList);
            }
        });
    }

    private JMinecraftVersionList downloadVersionList(
            String url,
            File cacheFile) {

        try {
            Log.i(TAG, "Downloading manifest: " + url);

            String json = downloadString(url);

            JMinecraftVersionList list =
                    Tools.GLOBAL_GSON.fromJson(
                            json,
                            JMinecraftVersionList.class
                    );

            if (!isValidVersionList(list)) {
                Log.e(TAG, "Downloaded manifest is invalid");
                return null;
            }

            File parent = cacheFile.getParentFile();

            if (parent != null && !parent.exists()
                    && !parent.mkdirs()) {
                Log.e(TAG, "Unable to create manifest cache directory");
                return list;
            }

            try (FileOutputStream output =
                         new FileOutputStream(cacheFile)) {
                output.write(json.getBytes(
                        java.nio.charset.StandardCharsets.UTF_8
                ));
                output.flush();
            }

            Log.i(TAG, "Manifest loaded: "
                    + list.versions.length + " versions");

            return list;

        } catch (Exception e) {
            Log.e(TAG, "Manifest download failed", e);
            return null;
        }
    }

    private JMinecraftVersionList readCachedVersionList(
            File versionFile) {

        if (!versionFile.isFile() || !versionFile.canRead()) {
            Log.w(TAG, "No readable cached manifest found");
            return null;
        }

        try (FileReader reader = new FileReader(versionFile)) {
            JMinecraftVersionList list =
                    Tools.GLOBAL_GSON.fromJson(
                            new JsonReader(reader),
                            JMinecraftVersionList.class
                    );

            if (isValidVersionList(list)) {
                Log.i(TAG, "Using cached manifest: "
                        + list.versions.length + " versions");
                return list;
            }

        } catch (IOException | JsonIOException | JsonSyntaxException e) {
            Log.e(TAG, "Cached manifest is invalid", e);
        }

        if (versionFile.exists()) {
            versionFile.delete();
        }

        return null;
    }

    private boolean isValidVersionList(
            @Nullable JMinecraftVersionList list) {

        return list != null
                && list.versions != null
                && list.versions.length > 0;
    }

    public interface VersionDoneListener {
        void onVersionDone(JMinecraftVersionList versions);
    }
}
