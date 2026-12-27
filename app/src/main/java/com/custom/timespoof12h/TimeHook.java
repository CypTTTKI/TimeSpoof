package com.custom.timespoof12h;

import android.app.Application;
import android.content.ContentResolver;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.widget.Toast;

import java.lang.reflect.Method;
import java.time.Instant;

import io.github.libxposed.api.XposedModule;

public class TimeHook extends XposedModule {

    private static volatile long offsetMs = 0L;
    private static volatile boolean enabled = false;
    private static volatile boolean debugToast = false;
    private static volatile boolean hooked = false;
    private static volatile boolean nativeHooked = false;

    private native boolean nativeInit(long offsetMs);
    private native void nativeSetOffset(long offsetMs);

    private boolean isAutoTimeKey(String key) {
        return Settings.Global.AUTO_TIME.equals(key)
                || Settings.Global.AUTO_TIME_ZONE.equals(key);
    }

    private void loadPrefs() {
        try {
            SharedPreferences prefs = getRemotePreferences("prefs");
            enabled = prefs.getBoolean("enabled", false);
            debugToast = prefs.getBoolean("debug_toast", false);
            offsetMs = enabled ? prefs.getLong("offset_ms", 0L) : 0L;
        } catch (Throwable ignored) {
            enabled = false;
            offsetMs = 0L;
        }
        if (nativeHooked) {
            try {
                nativeSetOffset(offsetMs);
            } catch (Throwable ignored) {
            }
        }
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        if ("com.custom.timespoof12h".equals(param.getPackageName())) return;
        if (hooked) return;
        hooked = true;

        loadPrefs();

        try {
            System.loadLibrary("timespoof_native");
            nativeHooked = nativeInit(offsetMs);
        } catch (Throwable t) {
            nativeHooked = false;
            log(android.util.Log.WARN, "TimeSpoof12H", "Native hook init failed", t);
        }

        try {
            Hooker intHook = chain -> {
                if (isAutoTimeKey((String) chain.getArg(1))) {
                    return 1;
                }
                return chain.proceed();
            };

            Hooker stringHook = chain -> {
                if (isAutoTimeKey((String) chain.getArg(1))) {
                    return "1";
                }
                return chain.proceed();
            };

            hookMethod(Settings.Global.class, "getInt", intHook, ContentResolver.class, String.class);
            hookMethod(Settings.Global.class, "getInt", intHook, ContentResolver.class, String.class, int.class);
            hookMethod(Settings.Global.class, "getString", stringHook, ContentResolver.class, String.class);
            hookMethod(Settings.System.class, "getInt", intHook, ContentResolver.class, String.class);
            hookMethod(Settings.System.class, "getInt", intHook, ContentResolver.class, String.class, int.class);
            hookMethod(Settings.System.class, "getString", stringHook, ContentResolver.class, String.class);

            hookMethod(Application.class, "onCreate", chain -> {
                Object res = chain.proceed();
                loadPrefs();
                if (debugToast) {
                    final Context ctx = (Context) chain.getThisObject();
                    String msg = enabled
                            ? "TimeSpoof12H: ON (" + (offsetMs / 60000L) + "m, native=" + nativeHooked + ")"
                            : "TimeSpoof12H: OFF";
                    new Handler(Looper.getMainLooper()).post(() ->
                            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                    );
                }
                return res;
            });

            // Fallback Java hooks only apply if native libc hook did not activate
            hookMethod(System.class, "currentTimeMillis", chain -> {
                long real = (long) chain.proceed();
                return (!nativeHooked && offsetMs != 0L) ? real + offsetMs : real;
            });

            hookMethod(SystemClock.class, "elapsedRealtime", chain -> {
                long real = (long) chain.proceed();
                return (!nativeHooked && offsetMs != 0L) ? real + offsetMs : real;
            });

            hookMethod(SystemClock.class, "elapsedRealtimeNanos", chain -> {
                long real = (long) chain.proceed();
                return (!nativeHooked && offsetMs != 0L) ? real + (offsetMs * 1_000_000L) : real;
            });

            try {
                Class<?> sysClock = Class.forName("java.time.Clock$SystemClock");
                hookMethod(sysClock, "millis", chain -> {
                    long real = (long) chain.proceed();
                    return (!nativeHooked && offsetMs != 0L) ? real + offsetMs : real;
                });
                hookMethod(sysClock, "instant", chain -> {
                    Instant real = (Instant) chain.proceed();
                    return (!nativeHooked && offsetMs != 0L) ? real.plusMillis(offsetMs) : real;
                });
            } catch (Throwable ignored) {
            }
        } catch (Throwable t) {
            log(android.util.Log.ERROR, "TimeSpoof12H", "Hook init failed", t);
        }
    }

    private void hookMethod(Class<?> clazz, String name, Hooker hooker, Class<?>... paramTypes) {
        try {
            Method m = clazz.getDeclaredMethod(name, paramTypes);
            hook(m).intercept(hooker);
        } catch (Throwable t) {
            log(android.util.Log.WARN, "TimeSpoof12H", "Failed to hook " + clazz.getSimpleName() + "." + name, t);
        }
    }
}
