package net.kdt.pojavlaunch;

import static net.kdt.pojavlaunch.Architecture.archAsString;
import static net.kdt.pojavlaunch.Architecture.getDeviceArchitecture;
import static net.kdt.pojavlaunch.Tools.NATIVE_LIB_DIR;
import static net.kdt.pojavlaunch.Tools.isOnline;

import android.app.Activity;
import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import com.kdt.mcgui.ProgressLayout;

import net.kdt.pojavlaunch.multirt.MultiRTUtils;
import net.kdt.pojavlaunch.multirt.Runtime;
import net.kdt.pojavlaunch.progresskeeper.DownloaderProgressWrapper;
import net.kdt.pojavlaunch.utils.DownloadUtils;
import net.kdt.pojavlaunch.utils.MathUtils;
import net.kdt.pojavlaunch.value.launcherprofiles.LauncherProfiles;
import net.kdt.pojavlaunch.value.launcherprofiles.MinecraftProfile;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

public class NewJREUtil {

    private static boolean checkInternalRuntime(
            AssetManager assetManager,
            InternalRuntime internalRuntime) {

        String launcherVersion;
        String installedVersion =
                MultiRTUtils.readInternalRuntimeVersion(internalRuntime.name);

        try {
            launcherVersion = Tools.read(
                    assetManager.open(internalRuntime.path + "/version")
            );
        } catch (IOException e) {
            return installedVersion != null;
        }

        if (!launcherVersion.equals(installedVersion)) {
            return unpackInternalRuntime(
                    assetManager,
                    internalRuntime,
                    launcherVersion
            );
        }

        return true;
    }

    private static boolean unpackInternalRuntime(
            AssetManager assetManager,
            InternalRuntime internalRuntime,
            String version) {

        try {
            MultiRTUtils.installRuntimeNamedBinpack(
                    assetManager.open(internalRuntime.path + "/universal.tar.xz"),
                    assetManager.open(
                            internalRuntime.path + "/bin-"
                                    + archAsString(Tools.DEVICE_ARCHITECTURE)
                                    + ".tar.xz"
                    ),
                    internalRuntime.name,
                    version
            );

            MultiRTUtils.postPrepare(internalRuntime.name);
            return true;

        } catch (IOException e) {
            Log.e("NewJREAuto", "Internal JRE unpack failed", e);
            return false;
        }
    }

    private static InternalRuntime getInternalRuntime(Runtime runtime) {
        if (runtime == null) return null;

        for (InternalRuntime item : InternalRuntime.values()) {
            if (item.name.equals(runtime.name)) {
                return item;
            }
        }

        return null;
    }

    private static MathUtils.RankedValue<Runtime> getNearestInstalledRuntime(
            int targetVersion) {

        List<Runtime> runtimes = MultiRTUtils.getInstalledRuntimes();

        return MathUtils.findNearestPositive(
                targetVersion,
                runtimes,
                runtime -> runtime.javaVersion
        );
    }

    private static MathUtils.RankedValue<InternalRuntime> getNearestInternalRuntime(
            int targetVersion) {

        return MathUtils.findNearestPositive(
                targetVersion,
                Arrays.asList(InternalRuntime.values()),
                runtime -> runtime.majorVersion
        );
    }

    private static Runtime getInstalledExactRuntime(int version) {
        for (Runtime runtime : MultiRTUtils.getInstalledRuntimes()) {
            if (runtime.javaVersion == version) {
                return runtime;
            }
        }

        return null;
    }

    private static int getRequiredJavaVersion(JMinecraftVersionList.Version info) {

        if (info.javaVersion != null) {
            if (info.javaVersion.component != null
                    && info.javaVersion.component.equalsIgnoreCase("jre-legacy")) {
                return 8;
            }

            if (info.javaVersion.majorVersion > 0) {
                return info.javaVersion.majorVersion;
            }
        }

        // Fallback for old version metadata without javaVersion.
        String id = info.id;

        if (id == null) return 8;

        try {
            String[] parts = id.split("\\.");
            int major = Integer.parseInt(parts[0]);

            if (major == 1 && parts.length >= 2) {
                int minor = Integer.parseInt(parts[1]);

                if (minor < 17) return 8;

                if (minor == 20 && parts.length >= 3) {
                    int patch = Integer.parseInt(parts[2]);
                    return patch >= 5 ? 21 : 17;
                }

                if (minor >= 21) return 21;

                return 17;
            }
        } catch (Exception ignored) {
        }

        return 8;
    }

    public static boolean installNewJreIfNeeded(
            Activity activity,
            JMinecraftVersionList.Version versionInfo) {

        int requiredJava = getRequiredJavaVersion(versionInfo);

        boolean legacyJava = requiredJava == 8;

        LauncherProfiles.load();

        AssetManager assets = activity.getAssets();

        MinecraftProfile profile = LauncherProfiles.getCurrentProfile();

        String selectedRuntimeName = Tools.getSelectedRuntime(profile);

        Runtime selectedRuntime = null;

        if (selectedRuntimeName != null) {
            selectedRuntime = MultiRTUtils.read(selectedRuntimeName);
        }

        // Keep the selected runtime if it is compatible.
        if (selectedRuntime != null) {
            boolean compatible;

            if (legacyJava) {
                compatible = selectedRuntime.javaVersion == 8;
            } else {
                compatible = selectedRuntime.javaVersion >= requiredJava;
            }

            if (compatible) {
                InternalRuntime internal = getInternalRuntime(selectedRuntime);

                if (internal != null) {
                    return checkInternalRuntime(assets, internal);
                }

                return true;
            }
        }

        // Legacy Minecraft versions require Java 8.
        if (legacyJava) {
            Runtime java8 = getInstalledExactRuntime(8);

            if (java8 == null) {
                try {
                    tryDownloadRuntime(activity, 8);
                } catch (Exception e) {
                    Log.e("NewJREAuto", "Java 8 download failed", e);
                    showRuntimeFail(activity, 8);
                    return false;
                }

                java8 = getInstalledExactRuntime(8);
            }

            if (java8 == null) {
                showRuntimeFail(activity, 8);
                return false;
            }

            profile.javaDir = Tools.LAUNCHERPROFILES_RTPREFIX + java8.name;
            LauncherProfiles.write();

            return true;
        }

        // Find the nearest compatible installed or bundled Java runtime.
        MathUtils.RankedValue<Runtime> installed =
                getNearestInstalledRuntime(requiredJava);

        MathUtils.RankedValue<InternalRuntime> internal =
                getNearestInternalRuntime(requiredJava);

        MathUtils.RankedValue<?> selected =
                MathUtils.objectMin(
                        internal,
                        installed,
                        value -> value.rank
                );

        // If no runtime is available, try downloading the required version.
        if (selected == null) {
            if (isJavaVersionAvailableForDownload(requiredJava)) {
                try {
                    tryDownloadRuntime(activity, requiredJava);
                    installed = getNearestInstalledRuntime(requiredJava);

                    if (installed != null) {
                        selected = installed;
                    }
                } catch (Exception e) {
                    Log.e("NewJREAuto", "Java runtime download failed", e);
                }
            }
        }

        if (selected == null) {
            showRuntimeFail(activity, requiredJava);
            return false;
        }

        String runtimeName;
        InternalRuntime selectedInternal = null;

        if (selected.value instanceof Runtime) {
            Runtime runtime = (Runtime) selected.value;

            runtimeName = runtime.name;
            selectedInternal = getInternalRuntime(runtime);

        } else if (selected.value instanceof InternalRuntime) {
            selectedInternal = (InternalRuntime) selected.value;
            runtimeName = selectedInternal.name;

        } else {
            showRuntimeFail(activity, requiredJava);
            return false;
        }

        if (selectedInternal != null) {
            if (!checkInternalRuntime(assets, selectedInternal)) {
                showRuntimeFail(activity, requiredJava);
                return false;
            }
        }

        profile.javaDir = Tools.LAUNCHERPROFILES_RTPREFIX + runtimeName;
        LauncherProfiles.write();

        return true;
    }

    private static void showRuntimeFail(Activity activity, int version) {
        Tools.dialogOnUiThread(
                activity,
                activity.getString(R.string.global_error),
                activity.getString(
                        R.string.multirt_nocompatiblert,
                        version
                )
        );
    }

    public static boolean isJavaVersionAvailableForDownload(int version) {
        for (ExternalRuntime runtime : ExternalRuntime.values()) {
            if (runtime.majorVersion == version) {
                return true;
            }
        }

        return false;
    }

    private static String getJreSource(int javaVersion, String arch) {
        return String.format(
                "https://github.com/AngelAuraMC/angelauramc-openjdk-build/releases/download/download_jre%1$s/jre%1$s-android-%2$s.tar.xz",
                javaVersion,
                arch
        );
    }

    private static void tryDownloadRuntime(Context activity, int javaVersion) {

        if (!isOnline(activity)) {
            throw new RuntimeException(
                    activity.getString(R.string.multirt_no_internet)
            );
        }

        String arch = archAsString(getDeviceArchitecture());

        if (!isJavaVersionAvailableForDownload(javaVersion)) {
            throw new RuntimeException(
                    "Java " + javaVersion + " is not available for download"
            );
        }

        if (getDeviceArchitecture() == Architecture.ARCH_X86
                && javaVersion >= 21) {
            throw new RuntimeException(
                    "x86 is not supported on Java " + javaVersion
            );
        }

        File outputFile = new File(
                Tools.DIR_CACHE,
                String.format("jre%s-android-%s.tar.xz", javaVersion, arch)
        );

        try {
            DownloaderProgressWrapper monitor =
                    new DownloaderProgressWrapper(
                            R.string.newdl_downloading_jre_runtime,
                            ProgressLayout.UNPACK_RUNTIME
                    );

            monitor.extraString = Integer.toString(javaVersion);

            DownloadUtils.downloadFileMonitored(
                    getJreSource(javaVersion, arch),
                    outputFile,
                    null,
                    monitor
            );

            String runtimeName = "External-" + javaVersion;

            try (FileInputStream input = new FileInputStream(outputFile)) {
                MultiRTUtils.installRuntimeNamed(
                        NATIVE_LIB_DIR,
                        input,
                        runtimeName
                );
            }

            MultiRTUtils.postPrepare(runtimeName);

        } catch (IOException e) {
            throw new RuntimeException(
                    "Failed to download Java " + javaVersion + " for " + arch,
                    e
            );
        } finally {
            if (outputFile.exists()) {
                outputFile.delete();
            }
        }
    }

    private enum InternalRuntime {
        JRE_17(17, "Internal-17", "components/jre-new"),
        JRE_21(21, "Internal-21", "components/jre-21"),
        JRE_25(25, "Internal-25", "components/jre-25");

        public final int majorVersion;
        public final String name;
        public final String path;

        InternalRuntime(int majorVersion, String name, String path) {
            this.majorVersion = majorVersion;
            this.name = name;
            this.path = path;
        }
    }

    public enum ExternalRuntime {
        JRE_8(8, "External-8"),
        JRE_17(17, "External-17"),
        JRE_21(21, "External-21"),
        JRE_25(25, "External-25");

        public final int majorVersion;
        public final String name;
        public final String downloadLink;
        public boolean isDownloading = false;

        ExternalRuntime(int majorVersion, String name) {
            this.majorVersion = majorVersion;
            this.name = name;
            this.downloadLink = getJreSource(
                    majorVersion,
                    archAsString(getDeviceArchitecture())
            );
        }

        public void downloadRuntime(Context activity) {
            tryDownloadRuntime(activity, majorVersion);
        }
    }
}
