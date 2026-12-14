package com.ztcore.core.system.api;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import com.ztcore.BlackBoxCore;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class MetaActivationManager {

    public interface ActivationListener {
        void onActivationResult(boolean isValid, String message);
    }

    private static final String TAG = "MetaActivationManager";
    private static final String PREFS = "meta_activation_prefs";
    private static final String KEY_ACTIVATED = "activated";
    private static final String KEY_TOAST_SHOWN = "toast_shown";
    private static final String KEY_LICENSE = "license_key";
    private static final String KEY_SESSION_VERIFIED = "session_verified";

    private static boolean licenseActivated = false;
    private static boolean activationInProgress = false;
    private static final List<ActivationListener> listeners = new CopyOnWriteArrayList<>();

    private static SharedPreferences prefs() {
        Context ctx = BlackBoxCore.getContext();
        // Use multi-process mode to keep state consistent across SDK processes
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE | Context.MODE_MULTI_PROCESS);
    }

    public static synchronized void activateSdk(String licenseKey) {
        
        licenseActivated = false;
        if (activationInProgress) {
            
            return;
        }
        activationInProgress = true;
        
        LicenseVerifier.verify(licenseKey, new LicenseVerifier.Callback() {
            @Override
            public void onResult(boolean isValid, String message) {
                licenseActivated = isValid;
                activationInProgress = false;
                try {
                    SharedPreferences p = prefs();
                    p.edit().putBoolean(KEY_ACTIVATED, isValid).apply();
                } catch (Throwable ignored) {}

                if (BlackBoxCore.get().isMainProcess()) {
                    final String toastMsg = isValid ? "Loader Activated" : "failed to activate";
                    Handler main = new Handler(Looper.getMainLooper());
                    main.post(() -> {
                        try { Toast.makeText(BlackBoxCore.getContext(), toastMsg, Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
                        try { SharedPreferences p = prefs(); p.edit().putBoolean(KEY_TOAST_SHOWN, true).apply(); } catch (Throwable ignored) {}
                    });
                }

                Handler main = new Handler(Looper.getMainLooper());
                main.post(() -> {
                    for (ActivationListener l : listeners) {
                        try { l.onActivationResult(isValid, message); } catch (Throwable ignored) {}
                    }
                });

                try {
                    Context ctx = BlackBoxCore.getContext();
                    Intent i = new Intent(ctx, com.ztcore.core.system.DaemonService.class);
                    if (isValid) {
                        ctx.startService(i);
                    } else {
                        ctx.stopService(i);
                    }
                } catch (Throwable ignored) {}
            }
        });
    }

    public static void resetForNewSession() {
        licenseActivated = false;
        activationInProgress = false;
        
    }

    public static boolean isLicenseActivated() {
        
        return licenseActivated;
    }

    public static synchronized boolean isActivationInProgress() {
        return activationInProgress;
    }

    public static void addActivationListener(ActivationListener l) {
        if (l != null) listeners.add(l);
    }

    public static void removeActivationListener(ActivationListener l) {
        if (l != null) listeners.remove(l);
    }
}
