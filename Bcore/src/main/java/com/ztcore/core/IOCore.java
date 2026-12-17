package com.ztcore.core;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Process;
import android.text.TextUtils;
import android.util.Log;

import com.ztcore.BlackBoxCore;
import com.ztcore.app.BActivityThread;
import com.ztcore.core.env.BEnvironment;
import com.ztcore.utils.FileUtils;
import com.ztcore.utils.TrieTree;

import java.io.File;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

import org.lsposed.lsparanoid.Obfuscate;

@Obfuscate
@SuppressLint("SdCardPath")
public class IOCore {

    public static final String TAG = "IOCore";
    private static final boolean LOG_REDIRECT = false;
    private static final IOCore sIOCore =
            new IOCore();

    private static final TrieTree mTrieTree =
            new TrieTree();

    private static final TrieTree sBlackTree =
            new TrieTree();

    private final Map<String, String> mRedirectMap =
            new LinkedHashMap<>();

    private static final Map<
            String,
            Map<String, String>
            > sCachePackageRedirect =
            new HashMap<>();


    private volatile String mCurrentPackageName;

    private volatile String mCurrentPackageDataDir;

    private volatile String mHostDataDir;


    public static IOCore get() {
        return sIOCore;
    }


    /*
     * ============================================================
     * ADD REDIRECT
     * ============================================================
     */
    public void addRedirect(
            String origPath,
            String redirectPath
    ) {

        if (TextUtils.isEmpty(origPath)
                || TextUtils.isEmpty(redirectPath)
                || mRedirectMap.get(origPath) != null) {
            return;
        }


        /*
         * Add source path to trie.
         */
        mTrieTree.add(origPath);


        /*
         * Save redirect mapping.
         */
        mRedirectMap.put(
                origPath,
                redirectPath
        );


        /*
         * Ensure destination exists.
         */
        File redirectFile =
                new File(redirectPath);

        if (!redirectFile.exists()) {

            FileUtils.mkdirs(
                    redirectPath
            );
        }


        /*
         * Add native IO rule.
         */
        NativeCore.addIORule(
                origPath,
                redirectPath
        );
    }


    /*
     * ============================================================
     * MAIN PATH REDIRECT
     * ============================================================
     */
    public String redirectPath(
            String path
    ) {

        if (TextUtils.isEmpty(path)) {
            return path;
        }


        /*
         * ========================================================
         * 1. NEVER REDIRECT ALREADY-VIRTUALIZED PATHS
         * ========================================================
         */

        File virtualRootFile =
                BEnvironment.getVirtualRoot();

        File virtualDataRootFile =
                BEnvironment.getVirtualDataRoot();


        /*
         * Existing localhost root.
         *
         * Example:
         *
         * /data/user/0/com.google.ztrace/localhost/...
         */
        if (virtualRootFile != null) {

            String virtualRoot =
                    virtualRootFile.getAbsolutePath();

            if (path.equals(virtualRoot)
                    || path.startsWith(
                            virtualRoot
                                    + File.separator
                    )) {

                return path;
            }
        }


        /*
         * Cloned application private-data root.
         *
         * Example:
         *
         * /data/user/0/com.google.ztrace/virtual-data/...
         */
        if (virtualDataRootFile != null) {

            String virtualDataRoot =
                    virtualDataRootFile
                            .getAbsolutePath();

            if (path.equals(virtualDataRoot)
                    || path.startsWith(
                            virtualDataRoot
                                    + File.separator
                    )) {

                return path;
            }
        }


        /*
         * ========================================================
         * 2. HOST DATA DIRECTORY TRANSLATION
         * ========================================================
         *
         * This is the important fix for:
         *
         * /data/user/0/com.google.ztrace/files/ano_tmp
         *
         * being created directly inside the host's real files dir.
         *
         * In a cloned process:
         *
         * /data/user/0/com.google.ztrace/...
         *
         * becomes:
         *
         * /data/user/0/com.google.ztrace/virtual-data/
         *     data/user/0/com.pubg.imobile/...
         *
         * This translation is NOT put into mRedirectMap.
         *
         * That is intentional because the real host process must
         * continue to use its actual host data directory.
         */

        if (!TextUtils.isEmpty(mCurrentPackageName)
                && !TextUtils.isEmpty(mCurrentPackageDataDir)
                && !TextUtils.isEmpty(mHostDataDir)) {


            String hostPackage =
                    BlackBoxCore.getContext()
                            .getPackageName();


            /*
             * Only perform the host-root translation when the current
             * process belongs to a cloned package.
             */
            if (!mCurrentPackageName.equals(hostPackage)) {

                String hostRoot =
                        mHostDataDir;


                /*
                 * Exact host root.
                 */
                if (path.equals(hostRoot)) {

                    Log.d(
                            TAG,
                            "HOST-DATA REWRITE: "
                                    + path
                                    + " -> "
                                    + mCurrentPackageDataDir
                    );

                    return mCurrentPackageDataDir;
                }


                /*
                 * Any path underneath the host root.
                 *
                 * Example:
                 *
                 * /data/user/0/com.google.ztrace/files/ano_tmp
                 *
                 * becomes:
                 *
                 * /data/user/0/com.google.ztrace/virtual-data/
                 *     data/user/0/com.pubg.imobile/files/ano_tmp
                 */
                String hostPrefix =
                        hostRoot
                                + File.separator;


                if (path.startsWith(hostPrefix)) {

                    String relativePath =
                            path.substring(
                                    hostPrefix.length()
                            );


                    String redirected =
                            new File(
                                    mCurrentPackageDataDir,
                                    relativePath
                            ).getAbsolutePath();


                    Log.d(
                            TAG,
                            "HOST-DATA REWRITE: "
                                    + path
                                    + " -> "
                                    + redirected
                    );


                    return redirected;
                }
            }
        }


        /*
         * ========================================================
         * 3. NORMAL REDIRECT TABLE
         * ========================================================
         */

        String key =
                mTrieTree.search(path);


        if (!TextUtils.isEmpty(key)) {

            String redirect =
                    mRedirectMap.get(key);


            if (!TextUtils.isEmpty(redirect)
                    && !key.equals(redirect)) {

                path =
                        path.replace(
                                key,
                                redirect
                        );


                if (LOG_REDIRECT) {
                    Log.d(
                            TAG,
                            "Redirecting path: "
                                    + key
                                    + " -> "
                                    + redirect
                    );
                }
            }
        }


        return path;
    }


    /*
     * ============================================================
     * FILE REDIRECT
     * ============================================================
     */
    public File redirectPath(
            File path
    ) {

        if (path == null) {
            return null;
        }


        String pathStr =
                path.getAbsolutePath();


        String redirectedPath =
                redirectPath(pathStr);


        if (pathStr.equals(redirectedPath)) {
            return path;
        }


        return new File(
                redirectedPath
        );
    }


    /*
     * ============================================================
     * REDIRECT USING EXTERNAL RULE MAP
     * ============================================================
     */
    public String redirectPath(
            String path,
            Map<String, String> rule
    ) {

        if (TextUtils.isEmpty(path)) {
            return path;
        }


        String key =
                mTrieTree.search(path);


        if (!TextUtils.isEmpty(key)) {

            String redirect =
                    rule.get(key);


            if (!TextUtils.isEmpty(redirect)) {

                path =
                        path.replace(
                                key,
                                redirect
                        );
            }
        }


        return path;
    }


    public File redirectPath(
            File path,
            Map<String, String> rule
    ) {

        if (path == null) {
            return null;
        }


        String pathStr =
                path.getAbsolutePath();


        return new File(
                redirectPath(
                        pathStr,
                        rule
                )
        );
    }


    /*
     * ============================================================
     * ENABLE REDIRECT
     * ============================================================
     */
    public void enableRedirect(
            Context context
    ) {

        Map<String, String> rule =
                new LinkedHashMap<>();


        String packageName =
                context.getPackageName();


        /*
         * ========================================================
         * CURRENT PROCESS INFORMATION
         * ========================================================
         */

        mCurrentPackageName =
                packageName;


        /*
         * IMPORTANT:
         *
         * Do not use Context.getDataDir() here.
         *
         * ApplicationInfo.dataDir is used because your IO hooks can
         * intercept Context.getDataDir()/getCacheDir() themselves.
         */
        mHostDataDir =
                BlackBoxCore
                        .getContext()
                        .getApplicationInfo()
                        .dataDir;


        try {

            /*
             * ====================================================
             * GET VIRTUAL APPLICATION INFO
             * ====================================================
             */

            ApplicationInfo packageInfo =
                    BlackBoxCore
                            .getBPackageManager()
                            .getApplicationInfo(
                                    packageName,
                                    PackageManager.GET_META_DATA,
                                    BActivityThread.getUserId()
                            );


            if (packageInfo == null) {

                Log.e(
                        TAG,
                        "ApplicationInfo is null for "
                                + packageName
                );

                return;
            }


            /*
             * Save current virtual package data directory.
             */
            mCurrentPackageDataDir =
                    packageInfo.dataDir;
            String hostPackage =
        BlackBoxCore.getContext()
                .getPackageName();

if (!hostPackage.equals(packageName)
        && !TextUtils.isEmpty(mHostDataDir)
        && !TextUtils.isEmpty(packageInfo.dataDir)) {

    NativeCore.addIORule(
            mHostDataDir,
            packageInfo.dataDir
    );

    Log.d(
            TAG,
            "Native host-data rule: "
                    + mHostDataDir
                    + " -> "
                    + packageInfo.dataDir
    );
}

            int systemUserId =
                    BlackBoxCore.getHostUserId();


            /*
             * ====================================================
             * DIAGNOSTIC LOGS
             * ====================================================
             */

            Log.d(
                    TAG,
                    "Package = "
                            + packageName
            );


            Log.d(
                    TAG,
                    "Host dataDir = "
                            + mHostDataDir
            );


            Log.d(
                    TAG,
                    "ApplicationInfo.dataDir = "
                            + packageInfo.dataDir
            );


            File expectedDataDir =
                    BEnvironment.getDataDir(
                            packageName,
                            BActivityThread.getUserId()
                    );


            Log.d(
                    TAG,
                    "Expected virtual dataDir = "
                            + expectedDataDir
                                    .getAbsolutePath()
            );


            /*
             * ====================================================
             * NATIVE LIBRARY DIRECTORY
             * ====================================================
             */

            if (!TextUtils.isEmpty(
                    packageInfo.nativeLibraryDir
            )) {

                rule.put(
                        String.format(
                                "/data/data/%s/lib",
                                packageName
                        ),
                        packageInfo.nativeLibraryDir
                );


                rule.put(
                        String.format(
                                "/data/user/%d/%s/lib",
                                systemUserId,
                                packageName
                        ),
                        packageInfo.nativeLibraryDir
                );
            }


            /*
             * ====================================================
             * INTERNAL DATA DIRECTORY
             * ====================================================
             *
             * Normal virtual application paths:
             *
             * /data/data/com.pubg.imobile
             *
             * /data/user/0/com.pubg.imobile
             *
             *       ↓
             *
             * /data/user/0/com.google.ztrace/virtual-data/
             * data/user/0/com.pubg.imobile
             */

            if (!TextUtils.isEmpty(
                    packageInfo.dataDir
            )) {


                rule.put(
                        String.format(
                                "/data/data/%s",
                                packageName
                        ),
                        packageInfo.dataDir
                );


                rule.put(
                        String.format(
                                "/data/user/%d/%s",
                                systemUserId,
                                packageName
                        ),
                        packageInfo.dataDir
                );

            } else {

                Log.e(
                        TAG,
                        "packageInfo.dataDir is empty for "
                                + packageName
                );
            }


            /*
             * ====================================================
             * EXTERNAL STORAGE
             * ====================================================
             */

            if (BlackBoxCore
                            .getContext()
                            .getExternalCacheDir()
                    != null
                    && context.getExternalCacheDir()
                    != null) {


                File external =
                        BEnvironment
                                .getExternalUserDir(
                                        BActivityThread
                                                .getUserId()
                                );


                File sdcardAndroidFile =
                        new File(
                                android.os.Environment
                                        .getExternalStorageDirectory(),
                                "Android"
                        );


                String sdcardPath =
                        android.os.Environment
                                .getExternalStorageDirectory()
                                .getAbsolutePath();


                String androidDir =
                        String.format(
                                "/storage/emulated/%d/Android",
                                systemUserId
                        );


                if (!sdcardAndroidFile.exists()) {

                    sdcardAndroidFile =
                            new File(
                                    androidDir
                            );
                }


                if (sdcardAndroidFile.exists()) {

                    File[] childDirs =
                            sdcardAndroidFile.listFiles(
                                    pathname ->
                                            pathname.isDirectory()
                            );


                    if (childDirs != null) {

                        for (File childDir :
                                childDirs) {


                            Log.d(
                                    TAG,
                                    "External child = "
                                            + childDir
                                                    .getAbsolutePath()
                            );


                            rule.put(
                                    sdcardPath
                                            + "/Android/"
                                            + childDir
                                                    .getName(),

                                    external
                                            .getAbsolutePath()
                                            + "/Android/"
                                            + childDir
                                                    .getName()
                            );


                            rule.put(
                                    androidDir
                                            + "/"
                                            + childDir
                                                    .getName(),

                                    external
                                            .getAbsolutePath()
                                            + "/Android/"
                                            + childDir
                                                    .getName()
                            );
                        }

                    } else {


                        rule.put(
                                sdcardPath
                                        + "/Android",

                                external
                                        .getAbsolutePath()
                                        + "/Android"
                        );


                        rule.put(
                                androidDir,

                                external
                                        .getAbsolutePath()
                                        + "/Android"
                        );
                    }

                } else {


                    rule.put(
                            sdcardPath
                                    + "/Android",

                            external
                                    .getAbsolutePath()
                    );


                    rule.put(
                            androidDir,

                            external
                                    .getAbsolutePath()
                    );
                }


                /*
                 * OBB.
                 */
                rule.put(
                        sdcardPath
                                + "/Android/obb",

                        external
                                .getAbsolutePath()
                                + "/Android/obb"
                );


                rule.put(
                        androidDir
                                + "/obb",

                        external
                                .getAbsolutePath()
                                + "/Android/obb"
                );


                /*
                 * Android/data.
                 */
                rule.put(
                        sdcardPath
                                + "/Android/data",

                        external
                                .getAbsolutePath()
                                + "/Android/data"
                );


                rule.put(
                        androidDir
                                + "/data",

                        external
                                .getAbsolutePath()
                                + "/Android/data"
                );
            }


            /*
             * ====================================================
             * ROOT HIDING
             * ====================================================
             */

            if (BlackBoxCore
                    .get()
                    .isHideRoot()) {

                hideRoot(rule);
            }


            /*
             * ====================================================
             * PROC VIRTUALIZATION
             * ====================================================
             */

            proc(rule);


        } catch (Exception e) {

            Log.e(
                    TAG,
                    "enableRedirect failed for "
                            + packageName,
                    e
            );
        }


        /*
         * ========================================================
         * INSTALL NORMAL REDIRECT RULES
         * ========================================================
         */

        for (Map.Entry<String, String> entry :
                rule.entrySet()) {


            get().addRedirect(
                    entry.getKey(),
                    entry.getValue()
            );
        }


        /*
         * ========================================================
         * ENABLE NATIVE IO
         * ========================================================
         */

        NativeCore.enableIO();
    }


    /*
     * ============================================================
     * ROOT HIDING
     * ============================================================
     */
    private void hideRoot(
            Map<String, String> rule
    ) {

        rule.put(
                "/system/app/Superuser.apk",
                "/system/app/Superuser.apk-fake"
        );


        rule.put(
                "/sbin/su",
                "/sbin/su-fake"
        );


        rule.put(
                "/system/bin/su",
                "/system/bin/su-fake"
        );


        rule.put(
                "/system/xbin/su",
                "/system/xbin/su-fake"
        );


        rule.put(
                "/data/local/xbin/su",
                "/data/local/xbin/su-fake"
        );


        rule.put(
                "/data/local/bin/su",
                "/data/local/bin/su-fake"
        );


        rule.put(
                "/system/sd/xbin/su",
                "/system/sd/xbin/su-fake"
        );


        rule.put(
                "/system/bin/failsafe/su",
                "/system/bin/failsafe/su-fake"
        );


        rule.put(
                "/data/local/su",
                "/data/local/su-fake"
        );


        rule.put(
                "/su/bin/su",
                "/su/bin/su-fake"
        );
    }


    /*
     * ============================================================
     * PROC REDIRECTION
     * ============================================================
     */
    private void proc(
            Map<String, String> rule
    ) {

        int pid =
                Process.myPid();

        /*
         * bpid is not always populated yet. Fall back to the real pid
         * so the directory is never "proc/0".
         */
        int appPid =
                BActivityThread.getAppPid();

        if (appPid <= 0) {
            appPid = pid;
        }

        File procDir =
                BEnvironment.getProcDir(
                        appPid
                );

        File cmdlineFile =
                new File(
                        procDir,
                        "cmdline"
                );

        /*
         * The external temp ELF writes this file, but only after the
         * redirect is already live. Create it now so the first openat
         * does not return ENOENT.
         *
         * /proc/<pid>/cmdline format: argv joined by NUL, trailing NUL.
         */
        String name =
                BActivityThread.getAppProcessName();

        if (TextUtils.isEmpty(name)) {
            name = BActivityThread.getAppPackageName();
        }

        if (TextUtils.isEmpty(name)) {
            name = "com.pubg.imobile";
        }

        try {
            FileOutputStream fos =
                    new FileOutputStream(cmdlineFile, false);

            try {
                fos.write(
                        (name + "\0")
                                .getBytes(StandardCharsets.UTF_8)
                );
                fos.flush();
            } finally {
                fos.close();
            }

            Log.e(
                    TAG,
                    "cmdline -> "
                            + cmdlineFile.getAbsolutePath()
                            + " exists="
                            + cmdlineFile.exists()
                            + " len="
                            + cmdlineFile.length()
            );
        } catch (Throwable t) {
            Log.e(TAG, "cmdline write failed", t);
        }

        String selfProc =
                "/proc/self/";

        String proc =
                "/proc/"
                        + pid
                        + "/";

        String cmdline =
                cmdlineFile.getAbsolutePath();

        rule.put(
                proc + "cmdline",
                cmdline
        );

        rule.put(
                selfProc + "cmdline",
                cmdline
        );
    }
}