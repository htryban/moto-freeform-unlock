package com.trydent.freeformunlock;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Handler;
import android.os.SystemClock;
import android.window.WindowContainerToken;
import android.window.WindowContainerTransaction;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import io.github.libxposed.api.XposedInterface;

/**
 * SystemUI (WM Shell) side of "float a split pair": takes both apps of the pair out of split
 * screen, launches each as an ordinary Moto freeform window, and places the two side by side once.
 * After that they are independent windows.
 *
 * A task inside split's stage roots ignores a freeform launch (it is only brought to front in
 * split, and Shell fills the other half with some recent task), so the split has to be dismissed
 * first, and only Shell can do that.
 */
final class ShellHooks {
    private static final int WINDOWING_MODE_FREEFORM = 5;
    private static final int WINDOWING_MODE_MULTI_WINDOW = 6;
    private static final int EXIT_REASON_FREEFORM_REQUEST = 14;
    private static final int TRANSIT_CHANGE = 6;
    // Moto global freeform operation bits the task positioner sends when it flings a window to mini.
    private static final int OP_TO_MINI = 16777216, OP_SCALED = 8388608;
    private static final long SETTLE_MS = 350;
    private static final long SPLIT_EXIT_TIMEOUT_MS = 4_000;
    private static final long PLACE_TIMEOUT_MS = 10_000;

    private final XposedInterface xp;
    private final ClassLoader cl;

    private Object vm;                  // CaptionWindowDecorViewModel (Moto global freeform decor)
    private Object organizer;           // ShellTaskOrganizer
    private Object splitController;     // SplitScreenController
    private Handler handler;            // WM Shell main thread
    private boolean receiverRegistered;
    private Method wctSetWindowScale;

    /** Pairs just floated, waiting for both windows to appear so they can be placed side by side. */
    private final Map<Integer, Pending> pending = new HashMap<>();
    /** Open transitions of a pending task -> where that window goes (bounds, scale). */
    private final Map<Object, Object[]> launchPlacement = new HashMap<>();
    /** Pair windows launched as minis: {token, bounds, scale} for their first expand, by task id. */
    private final Map<Integer, Object[]> restoreTargets = new HashMap<>();

    private static final class Pending {
        final int first, second;        // first = left/top app of the split
        final boolean leftRight;
        final long createdAt = SystemClock.uptimeMillis();
        float height = -1;              // shared visual height, decided at the first launch
        final java.util.Set<Integer> requested = new java.util.HashSet<>();  // open transition requested
        int rightLeft = Integer.MIN_VALUE;  // left edge of the right window once placed
        int top;
        boolean placedFirst, placedSecond;
        float normalScale = -1;             // shared scale of the normal (expanded) windows
        int normalRightLeft = Integer.MIN_VALUE;  // left edge of the right window when expanded
        int normalTop = Integer.MIN_VALUE;        // shared top edge when expanded

        Pending(int first, int second, boolean leftRight) {
            this.first = first;
            this.second = second;
            this.leftRight = leftRight;
        }
    }

    ShellHooks(XposedInterface xp, ClassLoader cl) {
        this.xp = xp;
        this.cl = cl;
    }

    void install() throws Throwable {
        for (Method m : WindowContainerTransaction.class.getDeclaredMethods()) {
            if (m.getName().equals("setWindowScale") && m.getParameterCount() == 2) wctSetWindowScale = m;
        }

        Class<?> captionVm = cl.loadClass("com.android.wm.shell.windowdecor.CaptionWindowDecorViewModel");
        for (Constructor<?> c : captionVm.getDeclaredConstructors()) {
            xp.hook(c).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object r = chain.proceed();
                try {
                    onViewModel(chain.getThisObject());
                } catch (Throwable t) {
                    Hook.log("caption vm", t);
                }
                return r;
            });
        }

        Class<?> split = cl.loadClass("com.android.wm.shell.splitscreen.SplitScreenController");
        for (Constructor<?> c : split.getDeclaredConstructors()) {
            xp.hook(c).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                Object r = chain.proceed();
                splitController = chain.getThisObject();
                return r;
            });
        }

        Class<?> sto = cl.loadClass("com.android.wm.shell.ShellTaskOrganizer");
        xp.hook(sto.getDeclaredMethod("onTaskInfoChanged", ActivityManager.RunningTaskInfo.class))
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    Object r = chain.proceed();
                    if (!pending.isEmpty()) {
                        try {
                            organizer = chain.getThisObject();
                            onTaskChanged((ActivityManager.RunningTaskInfo) chain.getArg(0));
                        } catch (Throwable t) {
                            Hook.log("onTaskInfoChanged", t);
                        }
                    }
                    return r;
                });

        hookLaunchPlacement(sto);
        Hook.log("systemui hooks installed");
    }

    // ---------------------------------------------------------------- float request

    private void onViewModel(Object model) {
        vm = model;
        organizer = Refl.get(model, "mTaskOrganizer");
        handler = Refl.get(model, "mMainHandler");
        if (receiverRegistered) return;
        Context ctx = Refl.get(model, "mContext");
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                try {
                    onFloatPair(intent, getSentFromPackage());
                } catch (Throwable t) {
                    Hook.log("float pair request", t);
                }
            }
        };
        ctx.registerReceiver(receiver, new IntentFilter(Hook.ACTION_FLOAT_PAIR), null, handler,
                Context.RECEIVER_EXPORTED);
        receiverRegistered = true;
    }

    private void onFloatPair(Intent intent, String sender) {
        if (!Hook.LAUNCHER.equals(sender)) {
            Hook.log("ignored float pair request from " + sender);
            return;
        }
        int a = intent.getIntExtra("task1", -1), b = intent.getIntExtra("task2", -1);
        Bundle opts = intent.getBundleExtra("options");
        if (a <= 0 || b <= 0 || a == b || opts == null) return;
        Pending p = new Pending(a, b, intent.getBooleanExtra("leftRight", true));
        pending.put(a, p);
        pending.put(b, p);
        Hook.log("float pair " + a + " + " + b);

        boolean inSplit = false;
        try {
            if (splitController != null) {
                inSplit = stageOf(a) != -1 || stageOf(b) != -1;
                if (inSplit) {
                    Refl.methodByArity(splitController.getClass(), "exitSplitScreen", 2)
                            .invoke(splitController, stageOf(a) != -1 ? a : b, EXIT_REASON_FREEFORM_REQUEST);
                }
            }
        } catch (Throwable t) {
            Hook.log("float pair: exit split failed", t);
        }
        final long deadline = SystemClock.uptimeMillis() + SPLIT_EXIT_TIMEOUT_MS;
        Runnable waitForSplitExit = new Runnable() {
            @Override
            public void run() {
                if (pending.get(a) != p) return;
                if (outOfSplit(a) && outOfSplit(b)) {
                    launchFreeform(p, opts);
                } else if (SystemClock.uptimeMillis() > deadline) {
                    Hook.log("float pair: tasks never left split");
                    forget(p);
                } else {
                    handler.postDelayed(this, 100);
                }
            }
        };
        handler.postDelayed(waitForSplitExit, inSplit ? 150 : 0);
    }

    private int stageOf(int taskId) throws Throwable {
        return (Integer) Refl.methodByArity(splitController.getClass(), "getStageOfTask", 1)
                .invoke(splitController, taskId);
    }

    private boolean outOfSplit(int taskId) {
        try {
            if (splitController != null && stageOf(taskId) != -1) return false;
        } catch (Throwable ignored) {
        }
        ActivityManager.RunningTaskInfo info = task(taskId);
        return info == null || mode(info) != WINDOWING_MODE_MULTI_WINDOW;
    }

    /**
     * Same launch Moto's Overview "Freeform" does for one app, for each app of the pair: right app
     * first, then the left one. Each launch waits until Shell has no transition still being set up,
     * so it gets a transition of its own (one started while another is collecting is folded into
     * it) and can be placed within it.
     */
    private void launchFreeform(Pending p, Bundle opts) {
        launchNext(p, opts, new int[] {p.second, p.first}, 0, SystemClock.uptimeMillis() + 1500);
    }

    private void launchNext(Pending p, Bundle opts, int[] order, int i, long deadline) {
        if (i == order.length || pending.get(p.first) != p) return;
        boolean prevDone = i == 0 || p.requested.contains(order[i - 1]);
        if ((!prevDone || !transitionsIdle()) && SystemClock.uptimeMillis() < deadline) {
            handler.postDelayed(() -> launchNext(p, opts, order, i, deadline), 30);
            return;
        }
        int id = order[i];
        new Thread(() -> {
            try {
                Object atm = Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null);
                Method fromRecents = atm.getClass().getMethod("startActivityFromRecents", int.class, Bundle.class);
                int res = (Integer) fromRecents.invoke(atm, id, new Bundle(opts));
                Hook.log("float pair: start task " + id + " in freeform -> " + res);
            } catch (Throwable t) {
                Hook.log("float pair: launch failed", t);
            }
            handler.post(() -> launchNext(p, opts, order, i + 1, SystemClock.uptimeMillis() + 1500));
        }, "FreeformPairLaunch").start();
    }

    private boolean transitionsIdle() {
        try {
            java.util.List<?> l = Refl.get(Refl.get(vm, "mTransitions"), "mPendingTransitions");
            return l.isEmpty();
        } catch (Throwable t) {
            return true;
        }
    }

    private void forget(Pending p) {
        pending.remove(p.first);
        pending.remove(p.second);
    }

    // ---------------------------------------------------------------- one-time placement

    /**
     * Place each window where it belongs as part of its own open transition, so it appears there
     * instead of opening at Moto's default spot and then moving. When the system asks Shell to
     * start the transition the task is already freeform with its default size and scale; the
     * bounds and scale added to the transition's WindowContainerTransaction apply with it.
     */
    private void hookLaunchPlacement(Class<?> sto) throws Throwable {
        Class<?> transitions = cl.loadClass("com.android.wm.shell.transition.Transitions");
        try {
            hookRestoreFromMini(transitions);
        } catch (Throwable t) {
            Hook.log("restore hook not installed", t);
        }
        xp.hook(Refl.methodByArity(transitions, "dispatchRequest", 3))
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
                    if (chain.getArg(2) == null) {
                        try {
                            ActivityManager.RunningTaskInfo trigger = Refl.call(chain.getArg(1), "getTriggerTask");
                            Pending p = trigger == null ? null : pending.get(trigger.taskId);
                            if (p != null) p.requested.add(trigger.taskId);
                            if (p != null && isFreeform(trigger)) {
                                Object[] place = placeOnLaunch(p, trigger);
                                if (place != null) launchPlacement.put(chain.getArg(0), place);
                            } else if (p == null && trigger != null && enteringGlobalFreeform(trigger)) {
                                // Any single app opened in freeform starts as a mini window too.
                                Object[] place = placeOnLaunch(new Pending(-1, trigger.taskId, true), trigger);
                                if (place != null) launchPlacement.put(chain.getArg(0), place);
                            }
                        } catch (Throwable t) {
                            Hook.log("launch placement", t);
                        }
                    }
                    return chain.proceed();
                });
        Method start = Refl.method(sto, "startTransition", android.os.IBinder.class, WindowContainerTransaction.class);
        xp.hook(start).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
            Object[] place = launchPlacement.isEmpty() ? null : launchPlacement.remove(chain.getArg(0));
            if (place == null) return chain.proceed();
            WindowContainerTransaction wct = (WindowContainerTransaction) chain.getArg(1);
            if (wct == null) wct = new WindowContainerTransaction();
            setBoundsAndScale(wct, (WindowContainerToken) place[0], (Rect) place[1], (Float) place[2]);
            markMini(wct, (WindowContainerToken) place[0]);
            return chain.proceed(new Object[] {chain.getArg(0), wct});
        });
    }

    /**
     * {token, bounds, scale} for one window of the pair: Moto's mini size, the right app in the
     * top-right free mini slot and the left app right next to it.
     */
    private Object[] placeOnLaunch(Pending p, ActivityManager.RunningTaskInfo info) {
        try {
            Object dc = Refl.get(vm, "mDisplayController");
            int display = Refl.<Integer>get(info, "displayId");
            Object layout = Refl.method(dc.getClass(), "getDisplayLayout", int.class).invoke(dc, display);
            int displayWidth = Refl.get(layout, "mWidth");
            Object recorder = ((android.util.SparseArray<?>) Refl.get(dc, "mMotoMiniTaskRecorders")).get(display);
            if (recorder == null) return null;
            float density = ((Context) Refl.get(vm, "mContext")).getResources().getDisplayMetrics().density;
            int gap = Math.round(8 * density);

            Rect b = bounds(info);
            android.graphics.Point size = new android.graphics.Point();
            float miniScale = (Float) Refl.method(recorder.getClass(), "getMiniSize", Rect.class,
                    android.graphics.Point.class).invoke(null, b, size);
            Rect slot = new Rect();
            if (info.taskId == p.second || p.rightLeft == Integer.MIN_VALUE) {
                Refl.methodByArity(recorder.getClass(), "getPosition", 7).invoke(recorder, info.taskId,
                        displayWidth, 0, size, false, true, slot);
            } else {
                slot.set(p.rightLeft - gap - size.x, p.top, p.rightLeft - gap, p.top + size.y);
            }
            if (info.taskId == p.second) {
                p.rightLeft = slot.left;
                p.top = slot.top;
                p.placedSecond = true;
            } else {
                p.placedFirst = true;
            }
            if (p.first > 0) rememberRestoreTarget(p, info, b, displayWidth, gap);
            b.offsetTo(slot.left, slot.top);
            Hook.log("place mini " + info.taskId + " -> " + b + "x" + miniScale);
            return new Object[] {token(info), b, miniScale};
        } catch (Throwable t) {
            Hook.log("mini placement", t);
            return null;
        }
    }

    /**
     * A window launched straight into mini has no normal size of its own, so Moto would expand it to
     * the app's remembered size at its default spot, overlapping its partner at a different size.
     * Expand the pair side by side at the top right instead, both at the same scale.
     */
    private void rememberRestoreTarget(Pending p, ActivityManager.RunningTaskInfo info, Rect launch,
            int displayWidth, int gap) {
        if (p.normalScale <= 0) p.normalScale = scale(info);
        float s = p.normalScale;
        int visualWidth = Math.round(launch.width() * s);
        int left = info.taskId == p.second || p.normalRightLeft == Integer.MIN_VALUE
                ? displayWidth - gap - visualWidth
                : Math.max(gap, p.normalRightLeft - gap - visualWidth);
        if (info.taskId == p.second) p.normalRightLeft = left;
        // Moto cascades a launch whose default spot is taken, so align both to the first one's top.
        if (p.normalTop == Integer.MIN_VALUE) p.normalTop = launch.top;
        Rect normal = new Rect(launch);
        normal.offsetTo(left, p.normalTop);
        restoreTargets.put(info.taskId, new Object[] {token(info), normal, s});
    }

    /** Moto's restore-from-mini (transition 1202): send a pair window to its side-by-side spot. */
    private void hookRestoreFromMini(Class<?> transitions) throws Throwable {
        Method start = Refl.methodByArity(transitions, "startTransition", 3);
        xp.hook(start).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(chain -> {
            if (restoreTargets.isEmpty() || !Integer.valueOf(1202).equals(chain.getArg(0))
                    || !(chain.getArg(1) instanceof WindowContainerTransaction)) {
                return chain.proceed();
            }
            try {
                WindowContainerTransaction wct = (WindowContainerTransaction) chain.getArg(1);
                java.util.List<?> hops = Refl.call(wct, "getHierarchyOps");
                for (Object hop : hops) {
                    Object container = Refl.call(hop, "getContainer");
                    java.util.Iterator<Map.Entry<Integer, Object[]>> it = restoreTargets.entrySet().iterator();
                    while (it.hasNext()) {
                        Map.Entry<Integer, Object[]> e = it.next();
                        WindowContainerToken tok = (WindowContainerToken) e.getValue()[0];
                        if (Refl.call(tok, "asBinder") != container) continue;
                        it.remove();
                        // Changes apply before hierarchy ops, so drop the "restore to the remembered
                        // size" part (op 16) and keep Moto's animation flags in the upper bits.
                        int op = Refl.call(hop, "getExtendedTaskOperations");
                        if ((op & 255) == 16) Refl.set(hop, "mExtendedTaskOperations", op & ~255);
                        setBoundsAndScale(wct, tok, (Rect) e.getValue()[1], (Float) e.getValue()[2]);
                        Hook.log("restore " + e.getKey() + " -> " + e.getValue()[1] + "x" + e.getValue()[2]);
                    }
                }
            } catch (Throwable t) {
                Hook.log("restore placement", t);
            }
            return chain.proceed();
        });
    }

    private void markMini(WindowContainerTransaction wct, WindowContainerToken tok) {
        try {
            Refl.method(WindowContainerTransaction.class, "operatedTask", WindowContainerToken.class, int.class)
                    .invoke(wct, tok, OP_TO_MINI | OP_SCALED);
        } catch (Throwable t) {
            Hook.log("operatedTask", t);
        }
    }

    /** A task that becomes a Moto global freeform window with this transition (not one already). */
    private boolean enteringGlobalFreeform(ActivityManager.RunningTaskInfo info) {
        if (!isFreeform(info) || !scaled(info) || isMini(info) || bounds(info).isEmpty()) return false;
        ActivityManager.RunningTaskInfo before = task(info.taskId);
        return before == null || !isFreeform(before);
    }

    private static boolean scaled(ActivityManager.RunningTaskInfo info) {
        try {
            return (Boolean) Refl.call(windowConfig(info), "isWindowingScale");
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isMini(ActivityManager.RunningTaskInfo info) {
        try {
            Rect b = bounds(info);
            return (Boolean) Class.forName("android.view.MotoWindowingHelper")
                    .getMethod("isMiniSize", int.class, int.class, float.class)
                    .invoke(null, b.width(), b.height(), scale(info));
        } catch (Throwable t) {
            return false;
        }
    }

    private Rect stableBounds(int displayId) {
        try {
            Object dc = Refl.get(vm, "mDisplayController");
            Object layout = Refl.method(dc.getClass(), "getDisplayLayout", int.class).invoke(dc, displayId);
            Rect r = new Rect();
            Refl.method(layout.getClass(), "getStableBounds", Rect.class).invoke(layout, r);
            return r;
        } catch (Throwable t) {
            return null;
        }
    }

    private void onTaskChanged(ActivityManager.RunningTaskInfo info) {
        Pending p = pending.get(info.taskId);
        if (p == null) return;
        if (SystemClock.uptimeMillis() - p.createdAt > PLACE_TIMEOUT_MS) {
            Hook.log("float pair: windows never appeared");
            forget(p);
            return;
        }
        ActivityManager.RunningTaskInfo a = task(p.first), b = task(p.second);
        if (a != null && b != null && isFreeform(a) && isFreeform(b) && isVisible(a) && isVisible(b)) {
            forget(p);
            if (!(p.placedFirst && p.placedSecond)) handler.postDelayed(() -> placeSideBySide(p), SETTLE_MS);
        }
    }

    /**
     * Fallback when a window could not be placed within its open transition: shrink both to mini,
     * side by side in the top right corner.
     */
    private void placeSideBySide(Pending p) {
        ActivityManager.RunningTaskInfo a = task(p.first), b = task(p.second);
        if (a == null || b == null || !isFreeform(a) || !isFreeform(b)) return;
        p.rightLeft = Integer.MIN_VALUE;
        Object[] pb = placeOnLaunch(p, b), pa = placeOnLaunch(p, a);
        if (pa == null || pb == null) return;
        WindowContainerTransaction wct = new WindowContainerTransaction();
        for (Object[] pl : new Object[][] {pb, pa}) {
            setBoundsAndScale(wct, (WindowContainerToken) pl[0], (Rect) pl[1], (Float) pl[2]);
            markMini(wct, (WindowContainerToken) pl[0]);
        }
        try {
            Object transitions = Refl.get(vm, "mTransitions");
            Refl.methodByArity(transitions.getClass(), "startTransition", 3).invoke(transitions, TRANSIT_CHANGE, wct, null);
        } catch (ReflectiveOperationException e) {
            Hook.log("place transition", e);
        }
    }

    // ---------------------------------------------------------------- helpers

    private ActivityManager.RunningTaskInfo task(int id) {
        if (organizer == null) return null;
        try {
            return (ActivityManager.RunningTaskInfo) Refl.method(organizer.getClass(), "getRunningTaskInfo", int.class)
                    .invoke(organizer, id);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static WindowContainerToken token(ActivityManager.RunningTaskInfo info) {
        return Refl.get(info, "token");
    }

    private static int mode(ActivityManager.RunningTaskInfo info) {
        return Refl.<Integer>call(info, "getWindowingMode");
    }

    private static boolean isFreeform(ActivityManager.RunningTaskInfo info) {
        return mode(info) == WINDOWING_MODE_FREEFORM;
    }

    private static boolean isVisible(ActivityManager.RunningTaskInfo info) {
        return Refl.<Boolean>get(info, "isVisible");
    }

    private static Object windowConfig(ActivityManager.RunningTaskInfo info) {
        return Refl.get(Refl.get(info, "configuration"), "windowConfiguration");
    }

    private static Rect bounds(ActivityManager.RunningTaskInfo info) {
        return new Rect((Rect) Refl.call(windowConfig(info), "getBounds"));
    }

    private static float scale(ActivityManager.RunningTaskInfo info) {
        try {
            Object wc = windowConfig(info);
            if ((Boolean) Refl.call(wc, "isWindowingScale")) return Refl.<Float>call(wc, "getWindowingScale");
        } catch (Throwable ignored) {
        }
        return 1f;
    }

    private void setBoundsAndScale(WindowContainerTransaction wct, WindowContainerToken tok, Rect b, float s) {
        wct.setBounds(tok, b);
        if (wctSetWindowScale != null) {
            try {
                wctSetWindowScale.invoke(wct, tok, s);
            } catch (ReflectiveOperationException e) {
                Hook.log("setWindowScale", e);
            }
        }
    }
}
