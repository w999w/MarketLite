package io.github.marketlite;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.widget.Toast;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/** Adds one native navigation preference after the store finishes building its main settings screen. */
final class MarketSettingsEntry {
    private static final String UI = "com.xiaomi.market.ui.";
    private static final String TAG = "MarketPreferenceFragment";
    private static final String PREF = "androidx.preference.";
    private static final String KEY = "io.github.w999w.marketlite.open_module_settings";
    private static final ComponentName OWNER = new ComponentName(MarketVersion.PACKAGE, UI + "MarketPreferenceActivity");
    private static boolean attempted;

    private MarketSettingsEntry() {}

    // Called only in the store's main process, for both profiles. No Activity or View is cached.
    static synchronized void install(Application app, ClassLoader loader) {
        if (attempted || app == null || loader == null || !MarketVersion.PACKAGE.equals(app.getPackageName())) return;
        attempted = true;
        try {
            PageHook hook = new PageHook(app, loader);
            XposedBridge.hookMethod(hook.createPreferences, hook);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            XposedBridge.log("MarketLite: native settings entry skipped (unsupported preference API)");
        }
    }

    private static final class PageHook extends XC_MethodHook {
        final Class<?> ownerType, fragment, screen, category, preference, updateRow, listener;
        final Method createPreferences, getActivity, getTag, getScreen, find, parent, context;
        final Method add, setPersistent, setKey, setTitle, setOrder, setIntent, setListener, onClick;
        final Constructor<?> newRow;
        boolean reportedAdd, reportedSkip;

        PageHook(Application app, ClassLoader loader) throws ReflectiveOperationException {
            ownerType = Class.forName(OWNER.getClassName(), false, loader);
            fragment = Class.forName(UI + TAG, false, loader);
            Class<?> base = Class.forName(UI + "BaseMarketPreference", false, loader);
            Class<?> fragmentActivity = Class.forName("androidx.fragment.app.FragmentActivity", false, loader);
            preference = Class.forName(PREF + "Preference", false, loader);
            Class<?> group = Class.forName(PREF + "PreferenceGroup", false, loader);
            screen = Class.forName(PREF + "PreferenceScreen", false, loader);
            category = Class.forName(PREF + "PreferenceCategory", false, loader);
            updateRow = Class.forName("com.xiaomi.market.business_ui.settings.CheckUpdatePreference", false, loader);
            createPreferences = method(fragment, "onCreatePreferences", void.class, Bundle.class, String.class);
            if (!fragmentActivity.isAssignableFrom(ownerType) || fragment.getSuperclass() != base
                    || (createPreferences.getDeclaringClass() != base && createPreferences.getDeclaringClass() != fragment)
                    || !preference.isAssignableFrom(updateRow) || !group.isAssignableFrom(category)
                    || !group.isAssignableFrom(screen)) throw new NoSuchMethodException("settings hierarchy");
            getActivity = method(fragment, "getActivity", fragmentActivity);
            getTag = method(fragment, "getTag", String.class);
            getScreen = method(fragment, "getPreferenceScreen", screen);
            find = method(fragment, "findPreference", preference, CharSequence.class);
            parent = method(preference, "getParent", group);
            context = method(preference, "getContext", Context.class);
            newRow = preference.getConstructor(Context.class);
            setPersistent = method(preference, "setPersistent", void.class, boolean.class);
            setKey = method(preference, "setKey", void.class, String.class);
            setTitle = method(preference, "setTitle", void.class, CharSequence.class);
            setOrder = method(preference, "setOrder", void.class, int.class);
            setIntent = method(preference, "setIntent", void.class, Intent.class);
            listener = preference.getMethod("getOnPreferenceClickListener").getReturnType();
            onClick = method(listener, "onPreferenceClick", boolean.class, preference);
            if (!listener.isInterface() || listener.getMethods().length != 1) throw new NoSuchMethodException("row click");
            setListener = method(preference, "setOnPreferenceClickListener", void.class, listener);
            add = addMethod(app, group, preference);
        }

        @Override protected void afterHookedMethod(MethodHookParam call) {
            Object f = call.thisObject;
            if (call.hasThrowable() || f == null || f.getClass() != fragment || Looper.myLooper() != Looper.getMainLooper()) return;
            try {
                Object a = getActivity.invoke(f);
                if (a == null || a.getClass() != ownerType || !OWNER.equals(((Activity) a).getComponentName())) return;
                if (!TAG.equals(getTag.invoke(f)) || call.args[1] != null) { skip(); return; }
                Object root = getScreen.invoke(f);
                if (root == null || root.getClass() != screen || parent.invoke(root) != null) { skip(); return; }
                if (find.invoke(f, KEY) != null) return; // Fragment recreation or an existing key: never replace a row.

                // In the host's preferencesx XML, these two rows share the About category directly under the root.
                Object about = find.invoke(f, "pref_key_about"), update = find.invoke(f, "pref_key_check_update");
                if (about == null || about.getClass() != preference || update == null || update.getClass() != updateRow) { skip(); return; }
                Object section = parent.invoke(about);
                if (!category.isInstance(section) || (section.getClass() != category
                        && !"miuix.preference.PreferenceCategory".equals(section.getClass().getName()))
                        || parent.invoke(update) != section || parent.invoke(section) != root) { skip(); return; }

                Activity owner = (Activity) a;
                Object row = newRow.newInstance(context.invoke(about)); // Same type, themed context and native row layout as About.
                setPersistent.invoke(row, false);
                setKey.invoke(row, KEY);
                setTitle.invoke(row, "商店轻享设置");
                // Top-level item before the host's categories; leave their order and contents intact.
                setOrder.invoke(row, -1);
                setIntent.invoke(row, ModuleEntryIntent.settings()); // Also advertises navigation to the host's row renderer.
                setListener.invoke(row, clickFor(row, owner));
                if (!Boolean.TRUE.equals(add.invoke(root, row))) { skip(); return; } // Only host-tree mutation.
                if (!reportedAdd) { reportedAdd = true; XposedBridge.log("MarketLite: native settings entry added"); }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                skip();
            }
        }

        private Object clickFor(Object row, Activity owner) {
            // Guard only our own row: the target can be disabled or removed while the store is still running.
            return Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[]{listener}, (proxy, m, args) -> {
                if (onClick.equals(m)) {
                    if (args != null && args.length == 1 && args[0] == row) {
                        try { owner.startActivity(ModuleEntryIntent.settings()); }
                        catch (RuntimeException unavailable) { Toast.makeText(owner, "无法打开商店轻享设置", Toast.LENGTH_SHORT).show(); }
                    }
                    return true;
                }
                if (m.getName().equals("equals")) return proxy == args[0];
                if (m.getName().equals("hashCode")) return System.identityHashCode(proxy);
                return "MarketLite settings row listener";
            });
        }

        private void skip() {
            if (!reportedSkip) { reportedSkip = true; XposedBridge.log("MarketLite: native settings entry skipped (screen mismatch)"); }
        }
    }

    private static Method addMethod(Application app, Class<?> group, Class<?> pref) throws NoSuchMethodException {
        try { return method(group, "addPreference", boolean.class, pref); }
        catch (NoSuchMethodException missing) {
            // In 4.131.s.00 / 40008780, c inserts, assigns the parent and notifies; l removes.
            // Signatures alone cannot distinguish them. Never try the minified alias on an unknown build.
            if (!MarketVersion.matchesKnownBuild(MarketVersion.installed(app))) throw missing;
            return method(group, "c", boolean.class, pref);
        }
    }

    private static Method method(Class<?> type, String name, Class<?> result, Class<?>... args) throws NoSuchMethodException {
        Method m = type.getMethod(name, args);
        if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != result) throw new NoSuchMethodException(name);
        return m;
    }
}
