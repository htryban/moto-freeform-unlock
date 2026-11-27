package com.trydent.freeformunlock;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.BroadcastOptions;
import android.content.Context;
import android.content.Intent;
import android.view.View;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedInterface;

/** Hooks inside the Moto launcher (com.motorola.launcher3, Launcher3 QuickStep). */
final class LauncherHooks {
    private final XposedInterface xp;
    private final ClassLoader cl;

    private Class<?> groupedTaskView;
    private Object freeformFactory;   // TaskShortcutFactory.FREE_FORM

    LauncherHooks(XposedInterface xp, ClassLoader cl) {
        this.xp = xp;
        this.cl = cl;
    }

    void install() throws Throwable {
        hookAppPairLaunchable();
        try {
            hookOverviewFreeform();
        } catch (Throwable t) {
            Hook.log("Overview pair freeform not installed", t);
        }
        if (freeformFactory != null) {
            try {
                hookGestureFreeform();
            } catch (Throwable t) {
                Hook.log("gesture pair freeform not installed", t);
            }
        }
        Hook.log("launcher hooks installed");
    }

    /**
     * AppPairInfo.isLaunchable(Context) returns (first, second) launchability. On a non-tablet
     * screen (the folded cover display) it is false for any app marked non-resizeable, which greys
     * the pair out and makes a tap show "can't open at this screen size". Report both as launchable;
     * split screen itself still works because the system forces such apps resizeable.
     */
    private void hookAppPairLaunchable() throws Throwable {
        Class<?> info = cl.loadClass("com.android.launcher3.model.data.AppPairInfo");
        Method m = info.getDeclaredMethod("isLaunchable", Context.class);
        Constructor<?> pair = m.getReturnType().getConstructor(Object.class, Object.class);
        final Object both = pair.newInstance(Boolean.TRUE, Boolean.TRUE);
        xp.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    chain.proceed();
                    return both;
                });
    }

    /**
     * In Overview a split pair is a GroupedTaskView, and Moto's Freeform menu entry is not offered
     * for grouped tasks. Add it to each app's menu of a two-app pair, and when tapped float both
     * apps instead of one.
     */
    private void hookOverviewFreeform() throws Throwable {
        groupedTaskView = cl.loadClass("com.android.quickstep.views.GroupedTaskView");
        Class<?> factoryIface = cl.loadClass("com.android.quickstep.TaskShortcutFactory");
        freeformFactory = factoryIface.getField("FREE_FORM").get(null);
        Class<?> overlayFactory = cl.loadClass("com.android.quickstep.TaskOverlayFactory");
        Class<?> containerCls = cl.loadClass("com.android.quickstep.views.RecentsViewContainer");
        Method containerFromContext = containerCls.getDeclaredMethod("containerFromContext", Context.class);
        containerFromContext.setAccessible(true);
        Method getShortcuts = Refl.methodByArity(freeformFactory.getClass(), "getShortcuts", 2);

        Method enabled = Refl.methodByArity(overlayFactory, "getEnabledShortcuts", 3);
        xp.hook(enabled).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object result = chain.proceed();
                    try {
                        Object taskView = chain.getArg(0);
                        boolean scrolling = (Boolean) chain.getArg(2);
                        if (scrolling || !groupedTaskView.isInstance(taskView)) return result;
                        if ((Boolean) Refl.call(taskView, "isThreeAppSplitGtv")) return result;
                        if ((Boolean) Refl.call(taskView, "isGridTask")) {
                            Object rv = Refl.call(taskView, "getRecentsView");
                            if (rv != null && !(Boolean) Refl.call(rv, "isOverviewGridSelected")) {
                                return result;
                            }
                        }
                        @SuppressWarnings("unchecked")
                        List<Object> list = (List<Object>) result;
                        for (Object s : list) {
                            if (isFreeformShortcut(s)) return result;
                        }
                        Object container = containerFromContext.invoke(null, ((View) taskView).getContext());
                        @SuppressWarnings("unchecked")
                        List<Object> add = (List<Object>) getShortcuts.invoke(freeformFactory, container, chain.getArg(1));
                        if (add != null) list.addAll(add);
                    } catch (Throwable t) {
                        Hook.log("getEnabledShortcuts", t);
                    }
                    return result;
                });

        Class<?> mwShortcut = cl.loadClass("com.android.quickstep.TaskShortcutFactory$MultiWindowSystemShortcut");
        Method onClick = mwShortcut.getDeclaredMethod("onClick", View.class);
        xp.hook(onClick).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object sc = chain.getThisObject();
                    Object taskView = Refl.get(sc, "mTaskView");
                    if (Refl.get(sc, "mFactory") != freeformFactory || !groupedTaskView.isInstance(taskView)) {
                        return chain.proceed();
                    }
                    try {
                        floatPair(sc, taskView);
                    } catch (Throwable t) {
                        Hook.log("float pair failed", t);
                    }
                    return null;
                });
    }

    private boolean isFreeformShortcut(Object s) {
        try {
            return s.getClass().getName().endsWith("$MultiWindowSystemShortcut")
                    && Refl.get(s, "mFactory") == freeformFactory;
        } catch (Throwable t) {
            return false;
        }
    }

    private void floatPair(Object shortcut, Object taskView) throws Throwable {
        Activity activity = Refl.get(shortcut, "mTarget");
        Refl.call(shortcut, "dismissTaskMenuView");
        if (!requestFloatPair(activity, taskView)) return;
        Refl.method(freeformFactory.getClass(), "onActivityStarted",
                cl.loadClass("com.android.launcher3.BaseDraggingActivity")).invoke(freeformFactory, activity);
    }

    /** Whether a task view is an ordinary two-app split pair. */
    private boolean isTwoAppPair(Object taskView) {
        try {
            return groupedTaskView.isInstance(taskView) && !(Boolean) Refl.call(taskView, "isThreeAppSplitGtv");
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * Asks SystemUI to float both apps of a split pair: it takes them out of split screen (a task
     * still inside split ignores a freeform launch from here) and launches each in freeform with
     * Moto's freeform launch options.
     */
    private boolean requestFloatPair(Activity activity, Object taskView) throws Throwable {
        int[] ids = Refl.call(taskView, "getTaskIds");
        if (ids == null || ids.length < 2 || ids[0] <= 0 || ids[1] <= 0) {
            Hook.log("float pair: bad task ids");
            return false;
        }
        Method makeOptions = Refl.method(freeformFactory.getClass(), "makeLaunchOptions", Activity.class);
        ActivityOptions o = (ActivityOptions) makeOptions.invoke(freeformFactory, activity);
        o.setSplashScreenStyle(1);
        o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
        Intent req = new Intent(Hook.ACTION_FLOAT_PAIR)
                .setPackage(Hook.SYSTEMUI)
                .putExtra("task1", ids[0])
                .putExtra("task2", ids[1])
                .putExtra("leftRight", (Boolean) Refl.call(taskView, "isLeftRight"))
                .putExtra("options", o.toBundle());
        BroadcastOptions bo = BroadcastOptions.makeBasic();
        bo.setShareIdentityEnabled(true);
        activity.sendBroadcast(req, null, bo.toBundle());
        Hook.log("float pair: requested " + ids[0] + " + " + ids[1]);
        return true;
    }

    /**
     * Swipe up and hold from an app shows Moto's freeform drop target between the recents list and
     * the dock; releasing on it floats the app. The target is disabled when the app is a split pair.
     * Enable it for two-app pairs and float both apps when released on it.
     */
    private void hookGestureFreeform() throws Throwable {
        Class<?> consumer = cl.loadClass("com.android.quickstep.inputconsumers.OtherActivityInputConsumer");
        Method enableState = Refl.methodByArity(consumer, "lambda$initFloatingViewEnableState$2", 6);
        // (Context, boolean rotationOk, StatefulActivity, boolean isGrouped, TaskView, RecentsView)
        xp.hook(enableState).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object[] args = chain.getArgs().toArray();
                    if (Boolean.TRUE.equals(args[3]) && isTwoAppPair(args[4])) {
                        args[3] = Boolean.FALSE;
                        return chain.proceed(args);
                    }
                    return chain.proceed();
                });
        // Moto's other hold target (Smart Eye) shares that flag; keep it off for pairs.
        Method applyState = Refl.methodByArity(consumer, "lambda$initFloatingViewEnableState$1", 2);
        xp.hook(applyState).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    try {
                        Object running = Refl.call(chain.getArg(0), "getRunningTaskView");
                        if (isTwoAppPair(running)) Refl.set(chain.getThisObject(), "mSmartEyeEnabled", false);
                    } catch (Throwable t) {
                        Hook.log("gesture smart eye", t);
                    }
                    return chain.proceed();
                });

        Class<?> freeformView = cl.loadClass("com.android.quickstep.views.OverviewFreeFormView");
        Method trigger = Refl.methodByArity(freeformView, "triggerAction", 2);
        xp.hook(trigger).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(chain -> {
                    Object taskView = chain.getArg(0);
                    if (!isTwoAppPair(taskView)) return chain.proceed();
                    Activity activity = (Activity) chain.getArg(1);
                    try {
                        if (requestFloatPair(activity, taskView)) Refl.call(activity, "returnToHomescreen");
                    } catch (Throwable t) {
                        Hook.log("gesture float pair failed", t);
                    }
                    return null;
                });
    }
}
