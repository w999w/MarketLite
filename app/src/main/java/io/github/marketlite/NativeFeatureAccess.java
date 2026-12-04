package io.github.marketlite;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.xmlpull.v1.XmlPullParser;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/** Market-process access to the actual FunctionSettingsFragment models. Values always mean SHOW.
 * Not a preferences API: callers cannot supply host keys, filenames, classes or methods. */
final class NativeFeatureAccess {
    private static final String PKG = "com.xiaomi.market";
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final String BASE = PKG + ".", SETTINGS = BASE + "util.SettingsUtils",
            PREFS = BASE + "util.PrefUtils", FRAGMENT = BASE + "business_ui.settings.function.FunctionSettingsFragment";

    enum Feature {
        ORCHARD("orchard", "orchard", "orchard", "isOrchardEnabled", "setOrchardEnabled", false, FRAGMENT + "$OrchardSwitchChangedData"),
        WELFARE("welfare", "need_welfare", "welfare", "needBlockWelfare", "setNeedBlockWelfare", false, FRAGMENT + "$WelfareSettingsData"),
        CAMPAIGN("campaign", "h5_topic", "event_page", "isH5TopicEnabled", "setH5TopicEnabled", true, null),
        VIDEO("video", "short_play", "short_play", null, null, true, null),
        SOFTWARE_QUICK("software_quick", "quick_app", "software_quick_app", "isQuickAppEnabled", "setQuickAppEnabled", true, BASE + "common.component.componentbeans.SettingChangedEvent"),
        SOFTWARE_GLOBAL("software_global", "global_net", "software_global_internet_access", "isGlobalNetEnabled", "setGlobalNetEnabled", true, BASE + "common.component.componentbeans.SettingChangedEvent");

        final String id, pref, title, getter, setter, event;
        final boolean refresh;
        Feature(String id, String pref, String title, String getter, String setter, boolean refresh, String event) {
            this.id = id; this.pref = "pref_key_" + pref; this.title = "pref_title_" + title;
            this.getter = getter; this.setter = setter; this.refresh = refresh; this.event = event;
        }
        static Feature forId(String id) {
            for (Feature f : values()) if (f.id.equals(id)) return f;
            return null;
        }
        boolean keyedEvent() { return this == SOFTWARE_QUICK || this == SOFTWARE_GLOBAL; }
    }

    // Fragment XML, getter/setter + change/click/pause/stop branches audited together; never
    // assume the contracts of one release from a version prefix or from a class name alone.
    static EnumSet<Feature> verifiedFeatures(String versionName, long code) {
        if ("4.131.s.00".equals(versionName) && code == 40008780L)
            return EnumSet.of(Feature.ORCHARD, Feature.WELFARE, Feature.CAMPAIGN, Feature.VIDEO,
                    Feature.SOFTWARE_QUICK, Feature.SOFTWARE_GLOBAL);
        if ("4.131.10".equals(versionName) && code == 40008800L)
            return EnumSet.of(Feature.ORCHARD, Feature.WELFARE, Feature.CAMPAIGN, Feature.VIDEO,
                    Feature.SOFTWARE_QUICK, Feature.SOFTWARE_GLOBAL);
        return EnumSet.noneOf(Feature.class);
    }

    private final EnumSet<Feature> schema = EnumSet.noneOf(Feature.class);
    private final EnumMap<Feature, Binding> bindings = new EnumMap<>(Feature.class);
    private final Types types;

    NativeFeatureAccess(Application app, ClassLoader loader) {
        types = name -> Class.forName(name, false, loader);
        if (app == null || loader == null) return;
        try {
            if (!PKG.equals(app.getPackageName()) || (Build.VERSION.SDK_INT >= 28 && !PKG.equals(Application.getProcessName()))) return;
            PackageInfo info = MarketVersion.installed(app);
            if (info == null) return;
            EnumSet<Feature> verified = verifiedFeatures(info.versionName, MarketVersion.code(info));
            if (verified.isEmpty()) return;
            verified.retainAll(schema(app.getResources()));
            schema.addAll(verified);
        } catch (Exception | LinkageError ignored) { /* No schema, no access. */ }
    }

    // Read metadata only: no Fragment, Activity or Preference is constructed or clicked.
    private static EnumSet<Feature> schema(Resources resources) throws Exception {
        int id = resources.getIdentifier("function_settings", "xml", PKG);
        EnumSet<Feature> found = EnumSet.noneOf(Feature.class), seen = EnumSet.noneOf(Feature.class);
        if (id == 0) return found;
        try (XmlResourceParser xml = resources.getXml(id)) {
            for (int i = 0, t; (t = xml.next()) != XmlPullParser.END_DOCUMENT; ) {
                if (++i > 2048) throw new IllegalStateException("schema size");
                if (t != XmlPullParser.START_TAG) continue;
                String key = xml.getAttributeValue(ANDROID, "key");
                for (Feature f : Feature.values()) if (f.pref.equals(key)) {
                    boolean first = seen.add(f);
                    int title = xml.getAttributeResourceValue(ANDROID, "title", 0);
                    if (first && "CheckBoxPreference".equals(xml.getName()) && title != 0
                            && f.title.equals(resources.getResourceEntryName(title))
                            && xml.getAttributeBooleanValue(ANDROID, "defaultValue", false)
                            && xml.getAttributeBooleanValue(ANDROID, "persistent", true)) found.add(f);
                    else found.remove(f); // absent, duplicate, or changed meaning -> unsupported
                }
            }
        }
        return found;
    }

    private synchronized Binding binding(String key) {
        Feature f = Feature.forId(key);
        if (f == null || !schema.contains(f)) return null;
        if (!bindings.containsKey(f)) {
            Binding bound = null;
            try { bound = new Binding(f, types); } catch (Exception | LinkageError ignored) { }
            bindings.put(f, bound);
        }
        return bindings.get(f);
    }

    Boolean read(String key) {
        Binding b = binding(key);
        return b == null ? null : onMain(b::current);
    }
    boolean write(String key, boolean value) {
        Binding b = binding(key);
        return b != null && Boolean.TRUE.equals(onMain(() -> b.change(value)));
    }

    interface Types { Class<?> get(String name) throws ClassNotFoundException; }
    private static Method exact(Class<?> c, String name, boolean isStatic, Class<?> result, Class<?>... args) throws NoSuchMethodException {
        Method m = c.getDeclaredMethod(name, args);
        if (m.getReturnType() != result || Modifier.isStatic(m.getModifiers()) != isStatic || Modifier.isAbstract(m.getModifiers())) throw new NoSuchMethodException(name);
        // refreshTabs() is the audited private static Kotlin file helper; no method enumeration.
        if (!Modifier.isPublic(m.getModifiers())) m.setAccessible(true);
        return m;
    }

    /** Resolves *all* required methods, gates and event constructors before exposing a control. */
    static final class Binding {
        final Feature f;
        final Object files;
        final Method storedGet, storedSet, get, set, refresh, post, orchardSupported, orchardVisible, pageGet, videoVisible;
        final Constructor<?> event;
        final Field[] UIredirects;
        Binding(Feature f, Types types) throws ReflectiveOperationException {
            this.f = f;
            // Even with the same APK version a Robust hotfix can replace the page or its listener
            // (including its confirmation rules). Do not imitate an uninspected hotfix.
            Class<?> marker = types.get("com.xiaomi.gamecenter.sdk.robust.ChangeQuickRedirect");
            Class<?> fragment = types.get(FRAGMENT), helper = types.get(BASE + "business_ui.settings.PreferenceHelperKt");
            UIredirects = new Field[]{redirect(fragment, marker), redirect(helper, marker)};
            Class<?> prefs = types.get(PREFS);
            files = Array.newInstance(types.get(PREFS + "$PrefFile"), 0);
            storedGet = exact(prefs, "getBoolean", true, boolean.class, String.class, boolean.class, files.getClass());
            storedSet = f == Feature.WELFARE || f == Feature.VIDEO ? exact(prefs, "setBoolean", true, void.class, String.class, boolean.class, files.getClass()) : null;
            Class<?> settings = f.getter == null ? null : types.get(SETTINGS);
            get = settings == null ? null : exact(settings, f.getter, true, boolean.class);
            set = settings == null ? null : exact(settings, f.setter, true, void.class, boolean.class);
            refresh = f.refresh ? exact(helper, "refreshTabs", true, void.class) : null;
            event = f.event == null ? null : types.get(f.event).getConstructor(f.keyedEvent() ? new Class<?>[]{String.class} : new Class<?>[0]);
            post = event == null ? null : exact(types.get(BASE + "util.eventbus.EventBusWrapper"), "post", true, void.class, Object.class);
            Class<?> orchard = f == Feature.ORCHARD ? types.get(BASE + "util.OrchardEntranceManager") : null;
            orchardSupported = orchard == null ? null : exact(orchard, "isOrchardSupported", true, boolean.class);
            orchardVisible = orchard == null ? null : exact(orchard, "isSwitchVisible", true, boolean.class);
            Class<?> page = f == Feature.VIDEO ? types.get(BASE + "model.PageConfig") : null;
            pageGet = page == null ? null : exact(page, "get", true, page);
            videoVisible = page == null ? null : exact(page, "useShortplayTab", false, boolean.class);
        }

        private static Field redirect(Class<?> c, Class<?> marker) throws NoSuchFieldException {
            Field f = c.getDeclaredField("changeQuickRedirect");
            if (f.getType() != marker || !Modifier.isStatic(f.getModifiers()) || !Modifier.isPublic(f.getModifiers())) throw new NoSuchFieldException(c.getName());
            return f;
        }
        private boolean available() throws ReflectiveOperationException {
            for (Field redirect : UIredirects) if (redirect.get(null) != null) return false;
            if (orchardSupported != null && (!(Boolean)orchardSupported.invoke(null) || !(Boolean)orchardVisible.invoke(null))) return false;
            if (pageGet != null) {
                Object page = pageGet.invoke(null);
                return page != null && (Boolean)videoVisible.invoke(page);
            }
            return true;
        }
        private boolean stored() throws ReflectiveOperationException {
            // Exactly the host's default PrefFile[] and the XML/DEX default true. PrefUtils selects
            // system preferences OR MMKV like BaseActivity; writing a guessed XML file is wrong.
            return (Boolean)storedGet.invoke(null, f.pref, true, files);
        }
        private boolean displayModel() throws ReflectiveOperationException {
            boolean value = (Boolean)get.invoke(null);
            return f == Feature.WELFARE ? !value : value;
        }
        Boolean current() throws ReflectiveOperationException {
            if (!available()) return null;
            boolean persisted = stored();
            // Also guard a pending native edit, e.g. welfare's UI value precedes its onPause cache.
            return get == null || displayModel() == persisted ? Boolean.valueOf(persisted) : null;
        }
        private void store(boolean visible) throws ReflectiveOperationException {
            if (storedSet != null) storedSet.invoke(null, f.pref, visible, files);
            if (set != null) set.invoke(null, f == Feature.WELFARE ? !visible : visible);
        }
        private void notifyChange(Object eventObject) throws ReflectiveOperationException {
            if (refresh != null) refresh.invoke(null);
            if (post != null) post.invoke(null, eventObject);
        }
        boolean change(boolean visible) throws ReflectiveOperationException {
            Boolean before = current();
            if (before == null) return false;
            if (before == visible) return true; // no duplicate notifications
            Object notification = event == null ? null : event.newInstance(f.keyedEvent() ? new Object[]{f.pref} : new Object[0]);
            try {
                store(visible);
                if (stored() == visible && (get == null || displayModel() == visible)) {
                    notifyChange(notification);
                    if (Boolean.valueOf(visible).equals(current())) return true;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failed) { /* Restore only this single setting. */ }
            // Host APIs are not atomic. On failure never acknowledge success or write other rows.
            // Undo any partial cache/persistence mutation through the same official path.
            try {
                if (stored() != before || (get != null && displayModel() != before)) {
                    store(before); notifyChange(notification);
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { }
            return false;
        }
    }

    // Official setters can update cached fields, refresh tabs and synchronously deliver UI events.
    // Always use the host main looper. If it is busy *cancel before start*, never return false and
    // then perform a stale queued write. If a task has started, wait for its actual result.
    static <T> T onMain(Callable<T> call) {
        try {
            Looper main = Looper.getMainLooper();
            if (main == null) return null;
            if (main == Looper.myLooper()) return call.call();
            MainCall<T> task = new MainCall<>(call);
            Handler handler = new Handler(main);
            if (!handler.post(task)) return null;
            T result = task.await(250L);
            handler.removeCallbacks(task);
            return result;
        } catch (Exception | LinkageError ignored) { return null; }
    }
    static final class MainCall<T> implements Runnable {
        final AtomicInteger phase = new AtomicInteger(); // queued, running, cancelled
        final CountDownLatch done = new CountDownLatch(1);
        final Callable<T> call;
        private T result;
        MainCall(Callable<T> call) { this.call = call; }
        public void run() {
            if (!phase.compareAndSet(0, 1)) return;
            try { result = call.call(); } catch (Exception | LinkageError ignored) { }
            finally { done.countDown(); }
        }
        T await(long startLimitMs) {
            boolean interrupted = false;
            try {
                try { if (done.await(startLimitMs, TimeUnit.MILLISECONDS)) return result; }
                catch (InterruptedException e) { interrupted = true; }
                if (phase.compareAndSet(0, 2)) { done.countDown(); return null; }
                for (;;) {
                    try { done.await(); return result; }
                    catch (InterruptedException e) { interrupted = true; }
                }
            } finally { if (interrupted) Thread.currentThread().interrupt(); }
        }
    }
}
