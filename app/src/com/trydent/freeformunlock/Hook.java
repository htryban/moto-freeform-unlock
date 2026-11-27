package com.trydent.freeformunlock;

import android.util.Log;

import io.github.libxposed.api.XposedModule;

/**
 * LSPosed entry point (modern libxposed API 102).
 *
 * <ul>
 *   <li>com.motorola.launcher3: app pairs launch on the folded (cover) screen, and a split pair can
 *       be floated from Overview (app menu, Freeform) or with the swipe-up-and-hold freeform target.</li>
 *   <li>com.android.systemui (WM Shell): takes the pair out of split screen and opens both apps as
 *       independent freeform windows, placed side by side; new freeform windows open as minis.</li>
 *   <li>com.motorola.freeform: Freeform for every app (blocklists emptied, game check skipped).</li>
 * </ul>
 */
public class Hook extends XposedModule {
    static final String TAG = "FreeformUnlock";
    static final String LAUNCHER = "com.motorola.launcher3";
    static final String SYSTEMUI = "com.android.systemui";
    static final String ACTION_FLOAT_PAIR = "com.trydent.freeformunlock.FLOAT_PAIR";

    static volatile Hook instance;
    private String processName;

    @Override
    public void onModuleLoaded(ModuleLoadedParam param) {
        instance = this;
        processName = param.getProcessName();
        if (FreeformHooks.isTarget(processName)) {
            try {
                new FreeformHooks(this).install();
            } catch (Throwable t) {
                log("install failed in " + processName, t);
            }
        }
    }

    @Override
    public void onPackageReady(PackageReadyParam param) {
        String pkg = param.getPackageName();
        try {
            if (LAUNCHER.equals(pkg) && LAUNCHER.equals(processName)) {
                new LauncherHooks(this, param.getClassLoader()).install();
            } else if (SYSTEMUI.equals(pkg) && SYSTEMUI.equals(processName)) {
                new ShellHooks(this, param.getClassLoader()).install();
            }
        } catch (Throwable t) {
            log("install failed in " + processName, t);
        }
    }

    static void log(String s) {
        Hook h = instance;
        if (h != null) h.log(Log.INFO, TAG, s);
        else Log.i(TAG, s);
    }

    static void log(String s, Throwable t) {
        Hook h = instance;
        if (h != null) h.log(Log.WARN, TAG, s, t);
        else Log.w(TAG, s, t);
    }
}
