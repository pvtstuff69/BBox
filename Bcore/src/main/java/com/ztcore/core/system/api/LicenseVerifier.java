package com.ztcore.core.system.api;

import android.os.AsyncTask;

import com.ztcore.core.NativeCore;
import org.json.JSONObject;
import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import com.ztcore.BlackBoxCore;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import java.util.TimeZone;
import java.text.SimpleDateFormat;
import java.util.Locale;
import java.util.TimeZone;

public class LicenseVerifier {

    public interface Callback {
        void onResult(boolean isValid, String message);
    }

    public static void verify(final String licenseKey, final Callback callback) {
        new AsyncTask<Void, Void, String>() {
            @Override
            protected String doInBackground(Void... voids) {
                try {
					String packageName = BlackBoxCore.getHostPkg();
                    URL url = new URL(NativeCore.MundoSdk());
                    if (!"https".equalsIgnoreCase(url.getProtocol())) {
                        return "{\"status\":\"fail\",\"reason\":\"invalid protocol\"}";
                    }
                    if (!"carbonpanel.xyz".equalsIgnoreCase(url.getHost())) {
                        return "{\"status\":\"fail\",\"reason\":\"invalid host\"}";
                    }
                    HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                    conn.setRequestMethod("POST");
                    conn.setDoOutput(true);
                    conn.setConnectTimeout(10000);
                    conn.setReadTimeout(10000);
                    conn.setUseCaches(false);
                    conn.setInstanceFollowRedirects(false);
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                    conn.setRequestProperty("Accept", "application/json");
                    byte[] nonceBytes = new byte[16];
                    new SecureRandom().nextBytes(nonceBytes);
                    StringBuilder nonceSb = new StringBuilder(32);
                    for (byte b : nonceBytes) {
                        nonceSb.append(String.format(Locale.US, "%02x", b));
                    }
                    String nonce = nonceSb.toString();
                    String buildSig = getBuildSignatureSha256(BlackBoxCore.getContext(), packageName);
                    String alg = "sha256";
                    String apkSha = getApkSha256(BlackBoxCore.getContext(), packageName);
                    String versionCode = String.valueOf(getVersionCode(BlackBoxCore.getContext(), packageName));
                    String combinedPkg = packageName + "|" + (buildSig == null ? "" : buildSig) + "|" + alg + "|" + (apkSha == null ? "" : apkSha);
                    String params =
                        "game=blackbox&user_key=" + URLEncoder.encode(licenseKey, "UTF-8") +
                        "&package_name=" + URLEncoder.encode(combinedPkg, "UTF-8") +
                        "&version_code=" + URLEncoder.encode(versionCode, "UTF-8") +
                        "&nonce=" + URLEncoder.encode(nonce, "UTF-8");
                    
					
                    OutputStream os = conn.getOutputStream();
                    byte[] bodyBytes = params.getBytes();
                    os.write(bodyBytes);
                    os.flush();
                    os.close();
                    int code = conn.getResponseCode();
                    InputStream is = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
                    if (is == null) {
                        return "{\"status\":\"fail\",\"reason\":\"no response body\"}";
                    }
                    BufferedReader br = new BufferedReader(new InputStreamReader(is));
                    StringBuilder respSb = new StringBuilder(256);
                    String line;
                    while ((line = br.readLine()) != null) respSb.append(line);
                    br.close();
                    return respSb.toString();
                } catch (Exception e) {
                    return "{\"status\":\"fail\",\"reason\":\"" + e.getMessage() + "\"}";
                }
            }

            @Override
            protected void onPostExecute(String result) {
                try {
                    JSONObject json = new JSONObject(result);
                    Object st = json.opt("status");
                    boolean ok = false;
                    if (st instanceof String) {
                        ok = "success".equalsIgnoreCase((String) st);
                    } else if (st instanceof Boolean) {
                        ok = (Boolean) st;
                    } else if (st instanceof Number) {
                        ok = ((Number) st).intValue() == 1;
                    }
                    String expiry = json.optString("expiry", "");
                    if (ok && !expiry.isEmpty()) {
                        ok = isExpiryValid(expiry);
                    }
                    if (ok) {
                        callback.onResult(true, expiry.isEmpty() ? "License valid" : ("License valid till: " + expiry));
                    } else {
                        callback.onResult(false, json.optString("reason", "invalid response"));
                    }
                } catch (Exception e) {
                    callback.onResult(false, "JSON parsing error: " + e.getMessage());
                }
            }
        }.execute();
    }

    private static boolean isExpiryValid(String s) {
        if (s == null || s.isEmpty()) return true;
        long now = System.currentTimeMillis();
        try {
            long v = Long.parseLong(s.trim());
            if (v < 10000000000L) v *= 1000L;
            return v > now;
        } catch (Throwable ignored) {}
        try {
            SimpleDateFormat f1 = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US);
            f1.setLenient(true);
            f1.setTimeZone(TimeZone.getTimeZone("UTC"));
            java.util.Date d1 = f1.parse(s);
            if (d1 != null) return d1.getTime() > now;
        } catch (Throwable ignored) {}
        try {
            SimpleDateFormat f2 = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
            f2.setLenient(true);
            f2.setTimeZone(TimeZone.getTimeZone("UTC"));
            java.util.Date d2 = f2.parse(s);
            if (d2 != null) return d2.getTime() > now;
        } catch (Throwable ignored) {}
        try {
            SimpleDateFormat f3 = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
            f3.setLenient(true);
            f3.setTimeZone(TimeZone.getTimeZone("UTC"));
            java.util.Date d3 = f3.parse(s);
            if (d3 != null) return d3.getTime() > now;
        } catch (Throwable ignored) {}
        return true;
    }

    private static String getBuildSignatureSha256(android.content.Context ctx, String pkg) {
        try {
            PackageManager pm = ctx.getPackageManager();
            int flags = (Build.VERSION.SDK_INT >= 28) ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
            PackageInfo pi = pm.getPackageInfo(pkg, flags);
            Signature[] signatures = null;
            if (Build.VERSION.SDK_INT >= 28 && pi.signingInfo != null) {
                signatures = pi.signingInfo.hasMultipleSigners() ? pi.signingInfo.getApkContentsSigners() : pi.signingInfo.getSigningCertificateHistory();
            } else {
                signatures = pi.signatures;
            }
            if (signatures != null && signatures.length > 0) {
                byte[] certBytes = signatures[0].toByteArray();
                MessageDigest md = MessageDigest.getInstance("SHA-256");
                byte[] digest = md.digest(certBytes);
                StringBuilder sb = new StringBuilder(digest.length * 2);
                for (byte b : digest) {
                    sb.append(String.format(Locale.US, "%02x", b));
                }
                return sb.toString();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static String getApkSha256(android.content.Context ctx, String pkg) {
        java.io.FileInputStream fis = null;
        try {
            PackageManager pm = ctx.getPackageManager();
            PackageInfo pi = pm.getPackageInfo(pkg, 0);
            String path = null;
            if (pi.applicationInfo != null) {
                path = pi.applicationInfo.sourceDir;
                if (path == null || path.isEmpty()) {
                    path = pi.applicationInfo.publicSourceDir;
                }
            }
            if (path == null) return "";
            java.io.File f = new java.io.File(path);
            if (!f.exists()) return "";
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            fis = new java.io.FileInputStream(f);
            byte[] buf = new byte[8192];
            int n;
            while ((n = fis.read(buf)) > 0) {
                md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder sb = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                sb.append(String.format(java.util.Locale.US, "%02x", b));
            }
            return sb.toString();
        } catch (Throwable ignored) {
        } finally {
            try { if (fis != null) fis.close(); } catch (Throwable ignored) {}
        }
        return "";
    }

    private static int getVersionCode(android.content.Context ctx, String pkg) {
        try {
            PackageManager pm = ctx.getPackageManager();
            PackageInfo pi = pm.getPackageInfo(pkg, 0);
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                return (int) pi.getLongVersionCode();
            }
            return pi.versionCode;
        } catch (Throwable ignored) {
            return 0;
        }
    }
}
