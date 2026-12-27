package com.custom.timespoof12h;

import android.app.Application;
import android.content.ContentResolver;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class TimeHook implements IXposedHookLoadPackage {

    private static volatile long offsetMs = 0L;
    private static volatile boolean enabled = false;
    private static volatile boolean debugToast = false;

    private boolean isAutoTimeKey(String key) {
        return Settings.Global.AUTO_TIME.equals(key)
                || Settings.Global.AUTO_TIME_ZONE.equals(key);
    }

    private void loadPrefs() {
        XSharedPreferences prefs = new XSharedPreferences("com.custom.timespoof12h", "prefs");
        prefs.reload();
        enabled = prefs.getBoolean("enabled", false);
        debugToast = prefs.getBoolean("debug_toast", false);
        offsetMs = enabled ? prefs.getLong("offset_ms", 0L) : 0L;
    }

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam lpparam) {
        if ("com.custom.timespoof12h".equals(lpparam.packageName)) return;

        loadPrefs();

        XC_MethodHook intHook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (isAutoTimeKey((String) param.args[1])) param.setResult(1);
            }
        };

        XC_MethodHook stringHook = new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (isAutoTimeKey((String) param.args[1])) param.setResult("1");
            }
        };

        XposedHelpers.findAndHookMethod(Settings.Global.class, "getInt",
                ContentResolver.class, String.class, intHook);
        XposedHelpers.findAndHookMethod(Settings.Global.class, "getInt",
                ContentResolver.class, String.class, int.class, intHook);
        XposedHelpers.findAndHookMethod(Settings.Global.class, "getString",
                ContentResolver.class, String.class, stringHook);
        XposedHelpers.findAndHookMethod(Settings.System.class, "getInt",
                ContentResolver.class, String.class, intHook);
        XposedHelpers.findAndHookMethod(Settings.System.class, "getInt",
                ContentResolver.class, String.class, int.class, intHook);
        XposedHelpers.findAndHookMethod(Settings.System.class, "getString",
                ContentResolver.class, String.class, stringHook);

        XposedHelpers.findAndHookMethod(Application.class, "onCreate",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        loadPrefs();
                        if (debugToast) {
                            final Context ctx = (Context) param.thisObject;
                            String msg = enabled
                                    ? "TimeSpoof12H: ON (" + (offsetMs / 60000L) + " min)"
                                    : "TimeSpoof12H: OFF";
                            new Handler(Looper.getMainLooper()).post(() ->
                                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                            );
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(System.class, "currentTimeMillis",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (offsetMs != 0L) {
                            param.setResult((long) param.getResult() + offsetMs);
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(SystemClock.class, "elapsedRealtime",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (offsetMs != 0L) {
                            param.setResult((long) param.getResult() + offsetMs);
                        }
                    }
                });

        XposedHelpers.findAndHookMethod(SystemClock.class, "elapsedRealtimeNanos",
                new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (offsetMs != 0L) {
                            param.setResult((long) param.getResult() + (offsetMs * 1_000_000L));
                        }
                    }
                });
    }
}
