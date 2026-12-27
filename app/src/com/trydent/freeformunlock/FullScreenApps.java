package com.trydent.freeformunlock;

import android.os.IBinder;

import java.lang.reflect.InvocationTargetException;

/**
 * Command-line helper, run by fullscreen_apps.sh with app_process as the system uid (the only caller Android
 * accepts). Sets Settings > Apps > Aspect ratio to "Full screen" for the given packages, for user 0, unless an
 * aspect ratio is already chosen. Methods are looked up by name, so a changed binder transaction number can't
 * end up calling something else.
 */
public final class FullScreenApps {
    private static final int UNSET = 0;       // PackageManager.USER_MIN_ASPECT_RATIO_UNSET
    private static final int FULLSCREEN = 6;  // PackageManager.USER_MIN_ASPECT_RATIO_FULLSCREEN

    public static void main(String[] args) throws Exception {
        IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                .getMethod("getService", String.class).invoke(null, "package");
        Object pm = Class.forName("android.content.pm.IPackageManager$Stub")
                .getMethod("asInterface", IBinder.class).invoke(null, binder);
        Class<?> api = Class.forName("android.content.pm.IPackageManager");
        for (String pkg : args) {
            try {
                int now = (int) api.getMethod("getUserMinAspectRatio", String.class, int.class).invoke(pm, pkg, 0);
                if (now != UNSET) {
                    System.out.println("- " + pkg + ": aspect ratio already set (" + now + ").");
                    continue;
                }
                api.getMethod("setUserMinAspectRatio", String.class, int.class, int.class)
                        .invoke(pm, pkg, 0, FULLSCREEN);
                System.out.println("- " + pkg + ": aspect ratio set to Full screen.");
            } catch (InvocationTargetException e) {
                System.out.println("! " + pkg + ": " + e.getCause());
            }
        }
    }
}
