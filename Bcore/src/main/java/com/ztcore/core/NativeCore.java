package com.ztcore.core;

import android.content.Context;
import android.os.Build;
import android.os.Process;
import android.util.Log;

import androidx.annotation.Keep;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import com.ztcore.BlackBoxCore;
import com.ztcore.app.BActivityThread;


public class NativeCore {
    public static final String TAG = "NativeCore";

   static {
        System.loadLibrary("blackbox");

        // File libFile = new File(
                // BlackBoxCore.getContext().getFilesDir(),
                // "loader/libbgmi.so"
        // );

        // if (libFile.exists()) {
            // // Load through a memfd so no host-data path lands in /proc/self/maps.
            // if (!loadFromMemfd(libFile.getAbsolutePath())) {
                // System.load(libFile.getAbsolutePath());
            // }
        // }
    }

    public static native boolean loadFromMemfd(String path);

    public static native void init(int apiLevel);

    public static native void enableIO();

    public static native void addIORule(String targetPath, String relocatePath);

    public static native void hideXposed();

    public static native boolean disableHiddenApi();

    public static native void init_seccomp();
    
    public static native String MundoSdk();

    @Keep
    public static int getCallingUid(int origCallingUid) {
        if (origCallingUid > 0 && origCallingUid < Process.FIRST_APPLICATION_UID)
            return origCallingUid;
        if (origCallingUid > Process.LAST_APPLICATION_UID)
            return origCallingUid;

        if (origCallingUid == BlackBoxCore.getHostUid()) {
            if (BActivityThread.getAppPackageName().equals("com.google.android.gms")) {
                return Process.ROOT_UID;
            }

            if (BActivityThread.getAppPackageName().equals("com.google.android.webview")) {
                return Process.myUid();
            }
            return BActivityThread.getCallingBUid();
        }
        return origCallingUid;
    }

    @Keep
    public static String redirectPath(String path) {
        return IOCore.get().redirectPath(path);
    }

    @Keep
    public static File redirectPath(File path) {
        return IOCore.get().redirectPath(path);
    }
}