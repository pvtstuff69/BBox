package com.ztcore.fake.hook;

import android.util.Log;

import java.util.HashMap;
import java.util.Map;
import com.ztcore.fake.service.WebViewFactoryProxy;
import com.ztcore.fake.service.WebViewProxy;
import com.ztcore.fake.service.IWebViewUpdateServiceProxy;

import com.ztcore.BlackBoxCore;
import com.ztcore.fake.delegate.AppInstrumentation;
import com.ztcore.fake.service.HCallbackProxy;
import com.ztcore.fake.service.IAccessibilityManagerProxy;
import com.ztcore.fake.service.IAccountManagerProxy;
import com.ztcore.fake.service.IActivityClientProxy;
import com.ztcore.fake.service.IActivityManagerProxy;
import com.ztcore.fake.service.IActivityTaskManagerProxy;
import com.ztcore.fake.service.IAlarmManagerProxy;
import com.ztcore.fake.service.IAppOpsManagerProxy;
import com.ztcore.fake.service.IAppWidgetManagerProxy;
import com.ztcore.fake.service.IAutofillManagerProxy;
import com.ztcore.fake.service.IConnectivityManagerProxy;
import com.ztcore.fake.service.IContextHubServiceProxy;
import com.ztcore.fake.service.IDeviceIdentifiersPolicyProxy;
import com.ztcore.fake.service.IDevicePolicyManagerProxy;
import com.ztcore.fake.service.IDisplayManagerProxy;
import com.ztcore.fake.service.IFingerprintManagerProxy;
import com.ztcore.fake.service.IGraphicsStatsProxy;
import com.ztcore.fake.service.IJobServiceProxy;
import com.ztcore.fake.service.ILauncherAppsProxy;
import com.ztcore.fake.service.ILocaleManagerProxy;
import com.ztcore.fake.service.ILocationManagerProxy;
import com.ztcore.fake.service.IMediaRouterServiceProxy;
import com.ztcore.fake.service.IMediaSessionManagerProxy;
import com.ztcore.fake.service.INetworkManagementServiceProxy;
import com.ztcore.fake.service.INotificationManagerProxy;
import com.ztcore.fake.service.IPackageManagerProxy;
import com.ztcore.fake.service.IPermissionManagerProxy;
import com.ztcore.fake.service.IPersistentDataBlockServiceProxy;
import com.ztcore.fake.service.IPhoneSubInfoProxy;
import com.ztcore.fake.service.IPowerManagerProxy;
import com.ztcore.fake.service.IShortcutManagerProxy;
import com.ztcore.fake.service.IStorageManagerProxy;
import com.ztcore.fake.service.IStorageStatsManagerProxy;
import com.ztcore.fake.service.ISystemUpdateProxy;
import com.ztcore.fake.service.ITelephonyManagerProxy;
import com.ztcore.fake.service.ITelephonyRegistryProxy;
import com.ztcore.fake.service.IUserManagerProxy;
import com.ztcore.fake.service.IVibratorServiceProxy;
import com.ztcore.fake.service.IVpnManagerProxy;
import com.ztcore.fake.service.IWifiManagerProxy;
import com.ztcore.fake.service.IWifiScannerProxy;
import com.ztcore.fake.service.IWindowManagerProxy;
import com.ztcore.fake.service.context.ContentServiceStub;
import com.ztcore.fake.service.context.RestrictionsManagerStub;
import com.ztcore.fake.service.libcore.OsStub;
import com.ztcore.fake.service.vivo.IVivoPermissionServiceProxy;
import com.ztcore.utils.Slog;
import com.ztcore.utils.compat.BuildCompat;

/**
 * Created by Milk on 3/30/21.
 * * ∧＿∧
 * (`･ω･∥
 * 丶　つ０
 * しーＪ
 * 此处无Bug
 */
public class HookManager {
    public static final String TAG = "HookManager";

    private static final HookManager sHookManager = new HookManager();

    private final Map<Class<?>, IInjectHook> mInjectors = new HashMap<>();

    public static HookManager get() {
        return sHookManager;
    }

    public void init() {
        if (BlackBoxCore.get().isBlackProcess() || BlackBoxCore.get().isServerProcess()) {
            addInjector(new IDisplayManagerProxy());
            addInjector(new OsStub());
            addInjector(new IActivityManagerProxy());
            addInjector(new IPackageManagerProxy());
            addInjector(new ITelephonyManagerProxy());
            addInjector(new HCallbackProxy());
            addInjector(new IAppOpsManagerProxy());
            addInjector(new INotificationManagerProxy());
            addInjector(new IAlarmManagerProxy());
            addInjector(new IAppWidgetManagerProxy());
            addInjector(new ContentServiceStub());
            addInjector(new IWindowManagerProxy());
            addInjector(new IUserManagerProxy());
            addInjector(new RestrictionsManagerStub());
            addInjector(new IMediaSessionManagerProxy());
            addInjector(new ILocationManagerProxy());
            addInjector(new IStorageManagerProxy());
            addInjector(new ILauncherAppsProxy());
            addInjector(new IJobServiceProxy());
            addInjector(new IAccessibilityManagerProxy());
            addInjector(new ITelephonyRegistryProxy());
            addInjector(new IDevicePolicyManagerProxy());
            addInjector(new IAccountManagerProxy());
            addInjector(new IConnectivityManagerProxy());
            addInjector(new IPhoneSubInfoProxy());
            addInjector(new IMediaRouterServiceProxy());
            addInjector(new IPowerManagerProxy());
            addInjector(new IContextHubServiceProxy());
            addInjector(new IVibratorServiceProxy());
            addInjector(new IPersistentDataBlockServiceProxy());
            
            addInjector(AppInstrumentation.get());
            addInjector(new IWifiManagerProxy());
            addInjector(new IWifiScannerProxy());
            
            // 15.0
            if (BuildCompat.isVivo()){
                addInjector(new IVivoPermissionServiceProxy());
            }
            
            // 13.0
            if (BuildCompat.isT()){
                addInjector(new ILocaleManagerProxy());
            }
            
            // 12.0
            if (BuildCompat.isS()) {
                addInjector(new IActivityClientProxy(null));
                addInjector(new IVpnManagerProxy());
            }
            // 11.0
            if (BuildCompat.isR()) {
                addInjector(new IPermissionManagerProxy());
            }
            // 10.0
            if (BuildCompat.isQ()) {
                addInjector(new IActivityTaskManagerProxy());
            }
            // 9.0
            if (BuildCompat.isPie()) {
                addInjector(new ISystemUpdateProxy());
            }
            // 8.0
            if (BuildCompat.isOreo()) {
                addInjector(new IAutofillManagerProxy());
                addInjector(new IDeviceIdentifiersPolicyProxy());
                addInjector(new IStorageStatsManagerProxy());
            }
            // 7.1
            if (BuildCompat.isN_MR1()) {
                addInjector(new IShortcutManagerProxy());
            }
            // 7.0
            if (BuildCompat.isN()) {
                addInjector(new INetworkManagementServiceProxy());
            }
            // 6.0
            if (BuildCompat.isM()) {
                addInjector(new IFingerprintManagerProxy());
                addInjector(new IGraphicsStatsProxy());
            }
            // 5.0
            if (BuildCompat.isL()) {
                addInjector(new IJobServiceProxy());
            }
        }
        injectAll();
    }

    public void checkEnv(Class<?> clazz) {
        IInjectHook iInjectHook = mInjectors.get(clazz);
        if (iInjectHook != null && iInjectHook.isBadEnv()) {
            Log.d(TAG, "checkEnv: " + clazz.getSimpleName() + " is bad env");
            iInjectHook.injectHook();
        }
    }

    public void checkAll() {
        for (Class<?> aClass : mInjectors.keySet()) {
            IInjectHook iInjectHook = mInjectors.get(aClass);
            if (iInjectHook != null && iInjectHook.isBadEnv()) {
                Log.d(TAG, "checkEnv: " + aClass.getSimpleName() + " is bad env");
                iInjectHook.injectHook();
            }
        }
    }

    void addInjector(IInjectHook injectHook) {
        mInjectors.put(injectHook.getClass(), injectHook);
    }

    void injectAll() {
        for (IInjectHook value : mInjectors.values()) {
            try {
                Slog.d(TAG, "hook: " + value);
                value.injectHook();
            } catch (Exception e) {
                Slog.d(TAG, "hook error: " + value);
            }
        }
    }
}
