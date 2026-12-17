package com.ztcore.core.env;

import android.os.Environment;

import java.io.File;
import java.util.Locale;

import com.ztcore.BlackBoxCore;
import com.ztcore.app.BActivityThread;
import com.ztcore.utils.FileUtils;

import org.lsposed.lsparanoid.Obfuscate;

@Obfuscate
public class BEnvironment {

    /*
     * IMPORTANT:
     *
     * Do NOT initialize these roots using:
     *
     *     Context.getCacheDir()
     *     Context.getFilesDir()
     *     Context.getDataDir()
     *
     * during static class initialization.
     *
     * Your IOCore hooks file access, and Android's getCacheDir()
     * can therefore enter IOCore -> BEnvironment again and cause:
     *
     *     ExceptionInInitializerError
     *     / NullPointerException
     *
     * ApplicationInfo.dataDir is already available as a String and
     * does not require Context.getCacheDir().
     */

    private static final File sHostDataRoot =
            new File(
                    BlackBoxCore.getContext()
                            .getApplicationInfo()
                            .dataDir
            );


    /*
     * Existing virtual installation root.
     *
     * KEEP this for:
     *
     *     data/app/<package>
     *     base.apk
     *     libs
     *     other virtual APK/install data
     */
    private static final File sVirtualRoot =
            new File(
                    sHostDataRoot,
                    "localhost"
            );


    /*
     * Separate private storage for cloned applications.
     *
     * Example:
     *
     * /data/user/0/com.google.ztrace/virtual-data/
     *     data/user/0/com.pubg.imobile/
     */
    private static final File sVirtualDataRoot =
            new File(
                    sHostDataRoot,
                    "virtual-data"
            );


    /*
     * Virtual external-storage root for user 0.
     *
     * Result:
     *
     * /storage/emulated/0/SdCard/
     *
     * Do NOT use this for internal/private app data.
     */
    private static final File sExternalVirtualRoot =
            new File(
                    Environment.getExternalStorageDirectory(),
                    "SdCard"
            );


    public static File JUNIT_JAR =
            new File(
                    getCacheDir(),
                    "junit.apk"
            );

    public static File EMPTY_JAR =
            new File(
                    getCacheDir(),
                    "empty.apk"
            );


    public static void load() {

        /*
         * Virtual APK / library root.
         */
        FileUtils.mkdirs(
                sVirtualRoot
        );

        /*
         * Virtual cloned-app private data root.
         */
        FileUtils.mkdirs(
                sVirtualDataRoot
        );

        /*
         * Virtual external storage root for user 0.
         */
        FileUtils.mkdirs(
                sExternalVirtualRoot
        );

        FileUtils.mkdirs(
                getSystemDir()
        );

        FileUtils.mkdirs(
                getCacheDir()
        );

        FileUtils.mkdirs(
                getProcDir()
        );
    }


    /*
     * Existing localhost root.
     *
     * Used for APK/install/lib content.
     */
    public static File getVirtualRoot() {
        return sVirtualRoot;
    }


    /*
     * New private root for cloned application data.
     */
    public static File getVirtualDataRoot() {
        return sVirtualDataRoot;
    }


    /*
     * Virtual external storage root for user 0.
     */
    public static File getExternalVirtualRoot() {
        return sExternalVirtualRoot;
    }


    public static File getSystemDir() {
        return new File(
                sVirtualRoot,
                "system"
        );
    }


    public static File getProcDir() {
        return new File(
                sVirtualRoot,
                "proc"
        );
    }


    /*
     * Process-specific virtual proc directory.
     *
     * Kept because other framework classes call:
     *
     *     getProcDir(pid)
     */
    public static File getProcDir(int pid) {

        File file =
                new File(
                        getProcDir(),
                        String.format(
                                Locale.CHINA,
                                "%d",
                                pid
                        )
                );

        FileUtils.mkdirs(file);

        return file;
    }


    public static File getCacheDir() {
        return new File(
                sVirtualRoot,
                "cache"
        );
    }


    public static File getUserInfoConf() {
        return new File(
                getSystemDir(),
                "user.conf"
        );
    }


    public static File getAccountsConf() {
        return new File(
                getSystemDir(),
                "accounts.conf"
        );
    }


    public static File getUidConf() {
        return new File(
                getSystemDir(),
                "uid.conf"
        );
    }


    public static File getSharedUserConf() {
        return new File(
                getSystemDir(),
                "shared-user.conf"
        );
    }


    public static File getXPModuleConf() {
        return new File(
                getSystemDir(),
                "xposed-module.conf"
        );
    }


    public static File getFakeLocationConf() {
        return new File(
                getSystemDir(),
                "fake-location.conf"
        );
    }


    public static File getFakeDeviceConf() {
        return new File(
                getSystemDir(),
                "fake-device.conf"
        );
    }


    public static File getPackageConf(
            String packageName
    ) {
        return new File(
                getAppDir(packageName),
                "package.conf"
        );
    }


    /*
     * Virtual external user directory.
     *
     * User 0 uses sExternalVirtualRoot directly.
     *
     * For other users the path remains user-specific.
     */
    public static File getExternalUserDir(
            int userId
    ) {

        if (userId == 0) {
            return sExternalVirtualRoot;
        }

        return new File(
                String.format(
                        Locale.CHINA,
                        "/storage/emulated/%d/SdCard/",
                        userId
                )
        );
    }


    /*
     * Virtual internal user root.
     */
    public static File getUserDir(
            int userId
    ) {
        return new File(
                sVirtualDataRoot,
                String.format(
                        Locale.CHINA,
                        "data/user/%d",
                        userId
                )
        );
    }


    /*
     * Device-protected virtual data directory.
     */
    public static File getDeDataDir(
            String packageName,
            int userId
    ) {
        return new File(
                sVirtualDataRoot,
                String.format(
                        Locale.CHINA,
                        "data/user_de/%d/%s",
                        userId,
                        packageName
                )
        );
    }


    /*
     * External private data directory.
     *
     * Example:
     *
     * /storage/emulated/0/SdCard/Android/data/com.pubg.imobile
     */
    public static File getExternalDataDir(
            String packageName,
            int userId
    ) {
        return new File(
                getExternalUserDir(userId),
                String.format(
                        Locale.CHINA,
                        "Android/data/%s",
                        packageName
                )
        );
    }


    /*
     * External OBB directory.
     *
     * Example:
     *
     * /storage/emulated/0/SdCard/Android/obb/com.pubg.imobile
     */
    public static File getExternalObbDir(
            String packageName
    ) {
        return new File(
                getExternalUserDir(0),
                String.format(
                        Locale.CHINA,
                        "Android/obb/%s",
                        packageName
                )
        );
    }


    /*
     * INTERNAL DATA DIRECTORY
     *
     * IMPORTANT:
     *
     * The old code had:
     *
     *     if (packageName.contains(packageName))
     *
     * which is ALWAYS true.
     *
     * That was the reason every cloned package was being mapped
     * to the host package directory.
     *
     * Correct behavior:
     *
     * Host:
     *     /data/user/0/com.google.ztrace/
     *
     * Clone:
     *     /data/user/0/com.google.ztrace/virtual-data/
     *         data/user/0/com.pubg.imobile/
     *
     * Clone:
     *     /data/user/0/com.google.ztrace/virtual-data/
     *         data/user/0/com.example.app/
     */
    public static File getDataDir(
            String packageName,
            int userId
    ) {

        /*
         * The real host package keeps its actual host data directory.
         *
         * IMPORTANT:
         *
         * Return sHostDataRoot.
         *
         * Do NOT call:
         *
         *     BlackBoxCore.getContext().getDataDir()
         *
         * here, because that can re-enter IOCore.
         */
        String hostPackage =
                BlackBoxCore.getContext()
                        .getPackageName();

        if (hostPackage.equals(packageName)) {
            return sHostDataRoot;
        }


        /*
         * Every cloned package gets its own isolated directory.
         */
        return new File(
                sVirtualDataRoot,
                String.format(
                        Locale.CHINA,
                        "data/user/%d/%s",
                        userId,
                        packageName
                )
        );
    }


    public static File getExternalDataFilesDir(
            String packageName,
            int userId
    ) {
        return new File(
                getExternalDataDir(
                        packageName,
                        userId
                ),
                "files"
        );
    }


    public static File getDataFilesDir(
            String packageName,
            int userId
    ) {
        return new File(
                getDataDir(
                        packageName,
                        userId
                ),
                "files"
        );
    }


    public static File getExternalDataCacheDir(
            String packageName,
            int userId
    ) {
        return new File(
                getExternalDataDir(
                        packageName,
                        userId
                ),
                "cache"
        );
    }


    public static File getDataCacheDir(
            String packageName,
            int userId
    ) {
        return new File(
                getDataDir(
                        packageName,
                        userId
                ),
                "cache"
        );
    }


    public static File getDataLibDir(
            String packageName,
            int userId
    ) {
        return new File(
                getDataDir(
                        packageName,
                        userId
                ),
                "lib"
        );
    }


    public static File getDataDatabasesDir(
            String packageName,
            int userId
    ) {
        return new File(
                getDataDir(
                        packageName,
                        userId
                ),
                "databases"
        );
    }


    public static File getAppRootDir() {
        return getAppDir("");
    }


    /*
     * APK / library installation root.
     *
     * Keep this under localhost.
     */
    public static File getAppDir(
            String packageName
    ) {
        return new File(
                sVirtualRoot,
                "data/app/" + packageName
        );
    }


    public static File getBaseApkDir(
            String packageName
    ) {
        return new File(
                sVirtualRoot,
                "data/app/"
                        + packageName
                        + "/base.apk"
        );
    }


    public static File getAppLibDir(
            String packageName
    ) {
        return new File(
                getAppDir(packageName),
                "lib"
        );
    }


    public static File getReqLibDir(
            String packageName
    ) {
        return new File(
                getAppDir(packageName),
                "lib/libloader.so"
        );
    }


    public static File getXSharedPreferences(
            String packageName,
            String prefFileName
    ) {
        return new File(
                getDataDir(
                        packageName,
                        BActivityThread.getUserId()
                ),
                "shared_prefs/"
                        + prefFileName
                        + ".xml"
        );
    }


    public static File getReqLibDiry(
            String packageName
    ) {
        return new File(
                getAppDir(packageName),
                "lib/libbgmi.so"
        );
    }
}