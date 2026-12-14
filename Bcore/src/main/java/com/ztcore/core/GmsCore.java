package com.ztcore.core;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.net.Uri;
import com.ztcore.BlackBoxCore;
import com.ztcore.app.BActivityThread;
import com.ztcore.entity.pm.InstallResult;

import java.util.HashSet;
import java.util.Set;

public class GmsCore {

    public static final String GMS_PKG = "com.google.android.gms";
    public static final String GSF_PKG = "com.google.android.gsf";
    public static final String VENDING_PKG = "com.android.vending";

    private static final String TAG = "GmsCore";

    private static final HashSet<String> GOOGLE_APP = new HashSet<>();
    private static final HashSet<String> GOOGLE_SERVICE = new HashSet<>();

    // ✅ WebView suffix guard
    private static volatile boolean sWebViewInit;

    static {
        // Google Apps
        GOOGLE_APP.add(VENDING_PKG);
        GOOGLE_APP.add("com.google.android.play.games");
        GOOGLE_APP.add("com.google.android.wearable.app");
        GOOGLE_APP.add("com.google.android.wearable.app.cn");

        // Google Services
        GOOGLE_SERVICE.add(GMS_PKG);
        GOOGLE_SERVICE.add(GSF_PKG);
        GOOGLE_SERVICE.add("com.google.android.gsf.login");
        GOOGLE_SERVICE.add("com.google.android.backuptransport");
        GOOGLE_SERVICE.add("com.google.android.backup");
        GOOGLE_SERVICE.add("com.google.android.configupdater");
        GOOGLE_SERVICE.add("com.google.android.syncadapters.contacts");
        GOOGLE_SERVICE.add("com.google.android.feedback");
        GOOGLE_SERVICE.add("com.google.android.onetimeinitializer");
        GOOGLE_SERVICE.add("com.google.android.partnersetup");
        GOOGLE_SERVICE.add("com.google.android.setupwizard");
        GOOGLE_SERVICE.add("com.google.android.syncadapters.calendar");
    }

    // ----------------------------------------------------
    // Google check
    // ----------------------------------------------------

    public static boolean isGoogleAppOrService(String pkg) {
        return GOOGLE_APP.contains(pkg) || GOOGLE_SERVICE.contains(pkg);
    }

    // ----------------------------------------------------
    // Facebook redirect safety
    // ----------------------------------------------------

    public static Intent FacebookRedirect(Intent intent) {
        if (intent == null) return null;
        try {
            intent.setPackage(BActivityThread.getAppPackageName());
        } catch (Throwable ignored) {
        }
        return intent;
    }
    
    public static Intent TwitterRedirect(Intent intent) {
    if (intent == null) return null;

    try {
        intent.setPackage(null); // 🔥 allow browser / twitter app
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    } catch (Throwable ignored) {
    }
    return intent;
}
    
    public static void initLoginWebView(Context context) {
    try {
        WebView webView = new WebView(context);
        WebSettings s = webView.getSettings();

        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        // IMPORTANT: Twitter requires modern Chrome UA
        s.setUserAgentString(
            "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
        );

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webView, true);

        webView.destroy();
    } catch (Throwable ignored) {}
}

    // ----------------------------------------------------
    // 🔥 OAuth WebView FIX (Google / FB / Twitter)
    // ----------------------------------------------------
/*
    public static void initLoginWebView(Context context) {
        if (context == null) return;

        try {
            // ✅ set suffix ONLY ONCE
            if (!sWebViewInit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                synchronized (GmsCore.class) {
                    if (!sWebViewInit) {
                        try {
                            // process-safe suffix
                            String suffix =
                                    "bb_u" + BActivityThread.getUserId() +
                                    "_p" + android.os.Process.myPid();

                            WebView.setDataDirectorySuffix(suffix);
                        } catch (Throwable ignored) {
                        }
                        sWebViewInit = true;
                    }
                }
            }

            WebView webView = new WebView(context);
            WebSettings settings = webView.getSettings();

            // OAuth required
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            settings.setDatabaseEnabled(true);
            settings.setLoadsImagesAutomatically(true);

            // Facebook / Twitter redirect
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

            // Chrome-like UA
            String ua = settings.getUserAgentString();
            if (ua != null && !ua.contains("Chrome")) {
                settings.setUserAgentString(
                        ua + " Chrome/120.0.0.0 Mobile Safari/537.36"
                );
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                settings.setSafeBrowsingEnabled(false);
            }

            CookieManager cm = CookieManager.getInstance();
            cm.setAcceptCookie(true);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                cm.setAcceptThirdPartyCookies(webView, true);
                cm.flush();
            }

            webView.destroy();

        } catch (Throwable ignored) {
        }
    }
*/

    public static final String DEFAULT_BROWSER_PKG = "mark.via.gp";

public static Intent BrowserRedirect(Intent intent) {
    if (intent == null) return null;

    try {
        String action = intent.getAction();
        if (action == null) return intent;

        // Handle chooser wrappers
        if (Intent.ACTION_CHOOSER.equals(action)) {
            try {
                Intent inner = intent.getParcelableExtra(Intent.EXTRA_INTENT);
                if (inner != null) {
                    BrowserRedirect(inner);
                }
            } catch (Throwable ignored) {}
            return intent;
        }

        if (!Intent.ACTION_VIEW.equals(action)) return intent;

        try {
            intent.addCategory(Intent.CATEGORY_BROWSABLE);
        } catch (Throwable ignored) {}

        Uri data = intent.getData();
        String scheme = data != null ? data.getScheme() : null;
        if (scheme == null) return intent;

        if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
            forceBrowser(intent);
        } else if ("intent".equalsIgnoreCase(scheme)) {
            String fb = extractBrowserFallbackUrl(intent.getDataString());
            if (fb != null) {
                intent.setData(Uri.parse(fb));
                forceBrowser(intent);
            }
        }
    } catch (Throwable ignored) {}

    return intent;
}

private static void forceBrowser(Intent intent) {
    try {
        intent.setComponent(null);
    } catch (Throwable ignored) {}

    try {
        intent.setSelector(null);
    } catch (Throwable ignored) {}

    try {
        intent.setPackage(DEFAULT_BROWSER_PKG);
    } catch (Throwable ignored) {}

    try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
    } catch (Throwable ignored) {}
}

private static String extractBrowserFallbackUrl(String raw) {
    if (raw == null) return null;

    try {
        Uri u = Uri.parse(raw);
        String fb = u.getQueryParameter("browser_fallback_url");
        if (fb != null && fb.length() > 0) return fb;
    } catch (Throwable ignored) {}

    // Fallback string search if Uri parsing is not enough
    try {
        String key = "browser_fallback_url=";
        int i = raw.indexOf(key);
        if (i >= 0) {
            String tail = raw.substring(i + key.length());
            int end = tail.indexOf('&');
            if (end >= 0) tail = tail.substring(0, end);
            return Uri.decode(tail);
        }
    } catch (Throwable ignored) {}

    return null;
}
    // ----------------------------------------------------
    // GApps install / uninstall
    // ----------------------------------------------------

    private static InstallResult installPackages(Set<String> list, int userId) {
        BlackBoxCore core = BlackBoxCore.get();
        for (String pkg : list) {
            if (core.isInstalled(pkg, userId)) continue;

            try {
                BlackBoxCore.getContext()
                        .getPackageManager()
                        .getApplicationInfo(pkg, 0);

                InstallResult r = core.installPackageAsUser(pkg, userId);
                if (!r.success) return r;

            } catch (PackageManager.NameNotFoundException ignored) {
            }
        }
        return new InstallResult();
    }

    private static void uninstallPackages(Set<String> list, int userId) {
        BlackBoxCore core = BlackBoxCore.get();
        for (String pkg : list) {
            core.uninstallPackageAsUser(pkg, userId);
        }
    }

    public static InstallResult installGApps(int userId) {
        Set<String> all = new HashSet<>();
        all.addAll(GOOGLE_SERVICE);
        all.addAll(GOOGLE_APP);

        InstallResult r = installPackages(all, userId);
        if (!r.success) {
            uninstallGApps(userId);
        }
        return r;
    }

    public static void uninstallGApps(int userId) {
        uninstallPackages(GOOGLE_SERVICE, userId);
        uninstallPackages(GOOGLE_APP, userId);
    }

    public static void remove(String pkg) {
        GOOGLE_SERVICE.remove(pkg);
        GOOGLE_APP.remove(pkg);
    }

    // ----------------------------------------------------
    // Status helpers
    // ----------------------------------------------------

    public static boolean isSupportGms() {
        try {
            BlackBoxCore.getPackageManager()
                    .getPackageInfo(GMS_PKG, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static boolean isInstalledGoogleService(int userId) {
        return BlackBoxCore.get().isInstalled(GMS_PKG, userId);
    }
}