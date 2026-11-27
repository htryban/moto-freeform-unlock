package com.trydent.freeformunlock;

import android.content.res.Resources;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedInterface;

/**
 * Hooks inside Moto's freeform app (com.motorola.freeform), which decides which apps the launcher
 * offers Freeform for.
 *
 * <ul>
 *   <li>Moto's built-in blocklists (framework-res strings) read as a placeholder package, so no app
 *       is blocked. An empty value would make Moto fall back to the original list.</li>
 *   <li>The hidden {@code is_support_game_apps} preference reads as true, which skips the game and
 *       landscape-only checks, for every user (including clone and private profiles).</li>
 * </ul>
 *
 * This replaces the framework-res overlay of v1.1: processes started without the module's mounts
 * (such as WebView renderers) abort when a framework overlay file is missing.
 */
final class FreeformHooks {
    static final String PKG = "com.motorola.freeform";
    private static final String PLACEHOLDER = "com.trydent.freeformunlock.none";
    private static final String GAME_APPS_KEY = "is_support_game_apps";
    private static final String[] BLOCKLISTS = {
            "zz_moto_un_support_freeform_apps_list_string",
            "zz_moto_row_ext_un_support_freeform_apps_list_string",
    };

    private final XposedInterface xp;

    FreeformHooks(XposedInterface xp) {
        this.xp = xp;
    }

    static boolean isTarget(String process) {
        return process != null && (process.equals(PKG) || process.startsWith(PKG + ":"));
    }

    void install() throws Throwable {
        final int[] ids = blocklistIds();
        Method getString = Resources.class.getDeclaredMethod("getString", int.class);
        xp.hook(getString).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    int id = (Integer) chain.getArg(0);
                    for (int b : ids) {
                        if (id == b) return PLACEHOLDER;
                    }
                    return chain.proceed();
                });

        Method getBoolean = Class.forName("android.app.SharedPreferencesImpl")
                .getDeclaredMethod("getBoolean", String.class, boolean.class);
        xp.hook(getBoolean).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> GAME_APPS_KEY.equals(chain.getArg(0)) ? Boolean.TRUE : chain.proceed());

        Hook.log("freeform hooks installed (" + ids.length + " blocklists)");
    }

    private static int[] blocklistIds() {
        List<Integer> found = new ArrayList<>();
        for (String name : BLOCKLISTS) {
            int id = Resources.getSystem().getIdentifier(name, "string", "android");
            if (id != 0) found.add(id);
            else Hook.log("android:string/" + name + " not found");
        }
        int[] out = new int[found.size()];
        for (int i = 0; i < out.length; i++) out[i] = found.get(i);
        return out;
    }
}
