package io.github.marketlite;

import android.app.Activity;
import android.app.Application;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Looper;
import android.util.AttributeSet;
import android.widget.Toast;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.EnumSet;

/** A navigation-only preference in the store's main settings Fragment. No host menu is removed or replaced. */
final class MarketSettingsEntry {
    private static final String UI = "com.xiaomi.market.ui.", PREF = "androidx.preference.";
    private static final String TAG = "MarketPreferenceFragment", KEY = "io.github.w999w.marketlite.open_module_settings";
    private static final ComponentName OWNER = new ComponentName(MarketVersion.PACKAGE, UI + "MarketPreferenceActivity");
    private static final String FRAME = "settings-create", SAMPLE = "settings-child";
    private static boolean attempted;
    private enum Stage {
        ACTIVITY("main settings Activity type"), FRAGMENT("main settings Fragment type"), PREF_TYPE("Preference type"),
        GROUP("PreferenceGroup type"), SCREEN_TYPE("PreferenceScreen type"), HIERARCHY("settings page/type inheritance"),
        CREATE("settings Fragment creation method"), ACTIVITY_GET("Fragment Activity accessor"), TAG_GET("Fragment tag accessor"),
        SCREEN_GET("settings root screen accessor"), PARENT("preference parent accessor or unique parent field"),
        CHILDREN("group child accessors or unique child list"), KEY_READ("preference key accessor"), ORDER_READ("preference order accessor"),
        ROW_CTOR("plain Preference context constructor"), ROW_PERSIST("row persistence setter"), ROW_KEY("row key setter"),
        ROW_TITLE("row title setter"), ROW_ORDER("row order setter"), ROW_ROUTE("row Intent setter or native click listener"),
        PAGE_HOOK("settings creation hook registration"), PAGE_TAG("main settings Fragment tag"),
        PROBES("bounded public group boolean(Preference) observation candidates"), PROBE_HOOK("group observation hook registration"),
        OBS_WINDOW("add observation window expired, exceeded limits or reentered"), OBS_READ("add observation parent/key inspection"),
        OBS_NONE("observed add lacks root, intact siblings or two keyed children"), OBS_AMBIGUOUS("multiple methods attached screen children"),
        OBS_REPLACE("observed group operation did not preserve existing siblings"),
        OBS_DISPATCH("observed add implementation differs on root"), ROOT("parentless main PreferenceScreen"),
        TREE("child type, parent or membership mismatch"), TREE_LIMIT("settings tree depth, size or child access bound"),
        ANCHOR("sibling about and update roles missing"), AMBIGUOUS("ambiguous sibling about/update roles"),
        FIRST("cannot establish first row order"), READ("settings schema inspection"), ROW_BUILD("standalone row setup"),
        ADD("single root row add rejected or failed"), VERIFY("added row parent, key or first position mismatch");
        final String label;
        Stage(String label) { this.label = label; }
    }
    private static final EnumSet<Stage> reported = EnumSet.noneOf(Stage.class);
    private static synchronized void skipped(Stage role) {
        // Constant role only, including for observation failures. No keys, values, labels, paths or exception messages.
        if (reported.add(role)) HookRuntime.log("MarketLite: native settings entry skipped (" + role.label + ")");
    }
    private static final class Missing extends Exception {
        final Stage role;
        Missing(Stage role) { this.role = role; }
    }
    private MarketSettingsEntry() {}

    static synchronized void install(Application app, ClassLoader loader) {
        if (attempted || app == null || loader == null || !MarketVersion.PACKAGE.equals(app.getPackageName())) return;
        attempted = true;
        try {
            Page page = new Page(loader, MarketVersion.matchesKnownBuild(MarketVersion.installed(app)));
            HookRuntime.hook(page.create, page);
        } catch (Missing e) { skipped(e.role); }
        catch (RuntimeException | LinkageError e) { skipped(Stage.PAGE_HOOK); }
    }

    private static Class<?> type(ClassLoader loader, String name, Stage role) throws Missing {
        try { return Class.forName(name, false, loader); }
        catch (ClassNotFoundException | LinkageError e) { throw new Missing(role); }
    }
    private static Class<?> optionalType(ClassLoader loader, String name) {
        try { return Class.forName(name, false, loader); }
        catch (ClassNotFoundException | LinkageError e) { return null; }
    }
    private static Method need(Stage role, Class<?> cls, String name, Class<?> returns, Class<?>... args) throws Missing {
        Method m = PreferenceShape.named(cls, name, returns, args);
        if (m == null) throw new Missing(role);
        return m;
    }
    private static boolean mainThread() { return Looper.myLooper() == Looper.getMainLooper(); }

    private static final class Page extends HookRuntime.Callback implements PreferenceShape.Access {
        final boolean known;
        final Class<?> owner, fragment, preference, group, screen, category, updateRow;
        final Method create, activity, tag, getScreen, find, groupFind, getParent, getKey, getOrder, context;
        final Method direct, persistent, keySetter, title, orderSetter, intent, listenerSetter, click;
        final Field parentField;
        final Constructor<?> newRow;
        final PreferenceShape.Children childAccess;
        boolean registered, probesReady, reportedAdd;
        // This is not a permanent screen tracker. Non-null only during one synchronous, confirmed creation call.
        volatile Frame active;

        Page(ClassLoader loader, boolean known) throws Missing {
            this.known = known;
            owner = type(loader, OWNER.getClassName(), Stage.ACTIVITY);
            fragment = type(loader, UI + TAG, Stage.FRAGMENT);
            Class<?> fragmentActivity = type(loader, "androidx.fragment.app.FragmentActivity", Stage.ACTIVITY);
            preference = type(loader, PREF + "Preference", Stage.PREF_TYPE);
            group = type(loader, PREF + "PreferenceGroup", Stage.GROUP);
            screen = type(loader, PREF + "PreferenceScreen", Stage.SCREEN_TYPE);
            category = optionalType(loader, PREF + "PreferenceCategory");
            updateRow = optionalType(loader, "com.xiaomi.market.business_ui.settings.CheckUpdatePreference");
            if (!fragmentActivity.isAssignableFrom(owner) || !Activity.class.isAssignableFrom(owner)
                    || !preference.isAssignableFrom(group) || !group.isAssignableFrom(screen)) throw new Missing(Stage.HIERARCHY);
            create = need(Stage.CREATE, fragment, "onCreatePreferences", void.class, Bundle.class, String.class);
            if (!create.getDeclaringClass().getName().startsWith(UI) || Modifier.isAbstract(create.getModifiers())) throw new Missing(Stage.CREATE);
            activity = need(Stage.ACTIVITY_GET, fragment, "getActivity", fragmentActivity);
            tag = need(Stage.TAG_GET, fragment, "getTag", String.class);
            getScreen = need(Stage.SCREEN_GET, fragment, "getPreferenceScreen", screen);
            find = PreferenceShape.named(fragment, "findPreference", preference, CharSequence.class);
            groupFind = PreferenceShape.named(group, "findPreference", preference, CharSequence.class);
            getParent = PreferenceShape.named(preference, "getParent", group);
            parentField = getParent == null ? uniqueParentField(preference, group) : null;
            if (getParent == null && parentField == null) throw new Missing(Stage.PARENT);
            getKey = PreferenceShape.named(preference, "getKey", String.class);
            getOrder = PreferenceShape.named(preference, "getOrder", int.class);
            context = PreferenceShape.named(preference, "getContext", Context.class);
            newRow = rowConstructor(preference);
            persistent = need(Stage.ROW_PERSIST, preference, "setPersistent", void.class, boolean.class);
            keySetter = need(Stage.ROW_KEY, preference, "setKey", void.class, String.class);
            title = need(Stage.ROW_TITLE, preference, "setTitle", void.class, CharSequence.class);
            orderSetter = need(Stage.ROW_ORDER, preference, "setOrder", void.class, int.class);
            intent = PreferenceShape.named(preference, "setIntent", void.class, Intent.class);
            Method[] route;
            try { route = clickRoute(preference); }
            catch (RuntimeException | LinkageError unavailable) { route = null; }
            listenerSetter = route == null ? null : route[0]; click = route == null ? null : route[1];
            if (intent == null && listenerSetter == null) throw new Missing(Stage.ROW_ROUTE);
            // Only the precise previously verified build may reuse its alias without observing it.
            direct = PreferenceShape.directAdd(group, preference, known);
            PreferenceShape.Children access;
            try { access = PreferenceShape.Children.resolve(group, preference); }
            catch (RuntimeException | LinkageError unavailable) { access = null; }
            childAccess = access;
            // The verified XML/findPreference path below did not need indexed access or these getters.
            if (!known || direct == null || !hasFind()) requireTreeRoles();
        }
        private void requireTreeRoles() throws Missing {
            if (getKey == null) throw new Missing(Stage.KEY_READ);
            if (getOrder == null) throw new Missing(Stage.ORDER_READ);
            if (childAccess == null) throw new Missing(Stage.CHILDREN);
        }
        private boolean hasFind() { return find != null || groupFind != null; }
        private Object find(Object f, Object root, String k) throws ReflectiveOperationException {
            return find != null ? find.invoke(f, k) : groupFind.invoke(root, k);
        }
        private static Field uniqueParentField(Class<?> pref, Class<?> group) {
            Field field = null;
            for (Field f : pref.getDeclaredFields()) if (!Modifier.isStatic(f.getModifiers()) && f.getType() == group) {
                if (field != null) return null;
                field = f;
            }
            if (field != null) field.setAccessible(true);
            return field;
        }
        private static Constructor<?> rowConstructor(Class<?> pref) throws Missing {
            try { return pref.getConstructor(Context.class); }
            catch (NoSuchMethodException ignored) {
                try { return pref.getConstructor(Context.class, AttributeSet.class); }
                catch (NoSuchMethodException absent) { throw new Missing(Stage.ROW_CTOR); }
            }
        }
        private static Method[] clickRoute(Class<?> pref) {
            // A named click setter establishes the interface's role. R8 may remove its getter or rename the SAM.
            Method[] found = null;
            for (Method setter : pref.getDeclaredMethods()) {
                if (!"setOnPreferenceClickListener".equals(setter.getName()) || !Modifier.isPublic(setter.getModifiers())
                        || Modifier.isStatic(setter.getModifiers()) || setter.getReturnType() != void.class) continue;
                Class<?>[] p = setter.getParameterTypes();
                if (p.length != 1 || !p[0].isInterface()) continue;
                Method sam = null;
                for (Method m : p[0].getMethods()) if (Modifier.isAbstract(m.getModifiers())) {
                    if (sam != null) return null;
                    sam = m;
                }
                if (sam == null || sam.getReturnType() != boolean.class || sam.getParameterTypes().length != 1
                        || sam.getParameterTypes()[0] != pref) continue;
                if (found != null) return null;
                found = new Method[]{setter, sam};
            }
            return found; // A named setIntent alone is AndroidX's standard navigation path.
        }
        public boolean preference(Object row) { return preference.isInstance(row); }
        public boolean group(Object row) { return group.isInstance(row); }
        public boolean screen(Object row) { return screen.isInstance(row); }
        public boolean updateType(Object row) {
            return (updateRow != null && updateRow.isInstance(row)) || (row.getClass().getName().startsWith("com.xiaomi.market.")
                    && PreferenceShape.role(row.getClass().getSimpleName()) == 2);
        }
        public Object parent(Object row) throws ReflectiveOperationException {
            return getParent != null ? getParent.invoke(row) : parentField.get(row);
        }
        public String key(Object row) throws ReflectiveOperationException { return (String)getKey.invoke(row); }
        public int order(Object row) throws ReflectiveOperationException { return (Integer)getOrder.invoke(row); }
        public Object[] children(Object g) throws ReflectiveOperationException { return childAccess.read(g); }

        private Activity ownerOf(HookRuntime.Call call) throws ReflectiveOperationException {
            Object f = call.thisObject;
            if (f == null || f.getClass() != fragment || call.args.length != 2 || call.args[1] != null) return null;
            Object a = activity.invoke(f);
            if (a == null || a.getClass() != owner || !OWNER.equals(((Activity)a).getComponentName())) return null;
            Object t = tag.invoke(f);
            // Exact fragment + exact component + null root key are mandatory. Some hosts attach without a tag.
            boolean mainTag = TAG.equals(t) || (!known && (t == null || fragment.getName().equals(t)));
            if (!mainTag) { skipped(Stage.PAGE_TAG); return null; }
            return (Activity)a;
        }
        @Override protected void before(HookRuntime.Call call) {
            if (!mainThread()) return;
            if (active != null) { active.reentered = true; return; }
            try {
                Activity a = ownerOf(call);
                if (a == null) return;
                if (direct == null && !enableObservation()) return;
                Frame f = new Frame(a, direct == null ? new PreferenceShape.Evidence(System.nanoTime()) : null);
                call.setObjectExtra(FRAME, f);
                active = f;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { skipped(Stage.READ); }
        }
        private boolean enableObservation() {
            if (registered) return probesReady;
            registered = true;
            try {
                Method[] candidates = PreferenceShape.candidates(group, preference);
                if (candidates.length == 0) { skipped(Stage.PROBES); return false; }
                for (Method m : candidates) HookRuntime.hook(m, new Probe(m));
                probesReady = true;
            } catch (RuntimeException | LinkageError e) { skipped(Stage.PROBE_HOOK); }
            return probesReady; // Partial registration never opens a window or licenses a call.
        }
        private final class Probe extends HookRuntime.Callback {
            final Method method;
            Probe(Method method) { this.method = method; }
            @Override protected void before(HookRuntime.Call call) {
                Frame f = active;
                // API 102 hooks stay registered; outside this stack frame they do not inspect receiver/args or state.
                if (f == null || !mainThread() || f.reentered || f.evidence == null || !f.evidence.begin(System.nanoTime())) return;
                if (call.args.length != 1 || !group(call.thisObject) || !preference(call.args[0])) return;
                try {
                    Object child = call.args[0];
                    if (parent(child) != null) return;
                    String k = key(child);
                    if (k != null && k.length() > 96) { f.evidence.invalid = true; return; }
                    Object[] before = children(call.thisObject);
                    if (f.evidence.budget(before)) call.setObjectExtra(SAMPLE, new Sample(f, call.thisObject, child, k, before));
                } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { f.evidence.invalid = true; skipped(Stage.OBS_READ); }
            }
            @Override protected void after(HookRuntime.Call call) {
                if (active == null || !mainThread() || call.hasThrowable() || !Boolean.TRUE.equals(call.getResult())) return;
                Sample s = (Sample)call.getObjectExtra(SAMPLE);
                if (s == null || active != s.frame || active.reentered || !active.evidence.open(System.nanoTime())
                        || call.thisObject != s.group || call.args.length != 1 || call.args[0] != s.child) return;
                try {
                    Object afterParent = parent(s.child);
                    if (afterParent != s.group) return;
                    Object[] after = children(s.group);
                    if (active.evidence.budget(after)) active.evidence.finish(method, s.group, s.child, s.key, key(s.child), null, afterParent, true, s.before, after);
                }
                catch (ReflectiveOperationException | RuntimeException | LinkageError e) { active.evidence.invalid = true; skipped(Stage.OBS_READ); }
            }
        }
        @Override protected void after(HookRuntime.Call call) {
            Frame frame = (Frame)call.getObjectExtra(FRAME);
            if (frame == null || !mainThread() || active != frame) return;
            active = null; // Close BEFORE inspection/insertion, even on host exceptions. Never observe our own row.
            if (call.hasThrowable()) return;
            if (frame.reentered || (frame.evidence != null && !frame.evidence.open(System.nanoTime()))) { skipped(Stage.OBS_WINDOW); return; }
            Object fragmentInstance = call.thisObject, root, about = null;
            Method add = direct;
            int first = -1;
            boolean inspected = false;
            try {
                if (ownerOf(call) != frame.owner || frame.owner.isFinishing() || frame.owner.isDestroyed()) return;
                root = getScreen.invoke(fragmentInstance);
                if (!screen(root) || parent(root) != null) { skipped(Stage.ROOT); return; }
                if (known && add != null && hasFind() && root.getClass() == screen) {
                    if (find(fragmentInstance, root, KEY) != null) return;
                    about = legacyAbout(fragmentInstance, root);
                }
                if (about == null) {
                    requireTreeRoles();
                    PreferenceShape.Tree tree = PreferenceShape.Tree.read(this, root, KEY);
                    about = tree.about; first = tree.firstOrder; inspected = true;
                    if (add == null) {
                        add = frame.evidence.unique(this, tree);
                        if (add == null) {
                            skipped(frame.evidence.destructive ? Stage.OBS_REPLACE : frame.evidence.ambiguous ? Stage.OBS_AMBIGUOUS : Stage.OBS_NONE); return;
                        }
                        // Invoking a Method on a subclass still dispatches virtually. Never call an unobserved override.
                        if (!add.equals(root.getClass().getMethod(add.getName(), preference))) { skipped(Stage.OBS_DISPATCH); return; }
                    }
                }
            } catch (PreferenceShape.Skip s) {
                switch (s.problem) {
                    case DUPLICATE_KEY: return;
                    case ANCHOR_MISSING: skipped(Stage.ANCHOR); return;
                    case ANCHOR_AMBIGUOUS: skipped(Stage.AMBIGUOUS); return;
                    case LIMIT: skipped(Stage.TREE_LIMIT); return;
                    case FIRST_ORDER: skipped(Stage.FIRST); return;
                    default: skipped(Stage.TREE); return;
                }
            } catch (Missing e) { skipped(e.role); return; }
            catch (ReflectiveOperationException | RuntimeException | LinkageError e) { skipped(Stage.READ); return; }
            Object row;
            try {
                Object themed = context == null ? frame.owner : context.invoke(about);
                row = newRow.getParameterTypes().length == 1 ? newRow.newInstance(themed) : newRow.newInstance(themed, null);
                persistent.invoke(row, false);
                keySetter.invoke(row, KEY);
                title.invoke(row, "商店轻享设置");
                orderSetter.invoke(row, first);
                if (parent(row) != null || (getKey != null && !KEY.equals(key(row)))) { skipped(Stage.ROW_KEY); return; }
                if (getOrder != null && order(row) != first) { skipped(Stage.ROW_ORDER); return; }
                if (intent != null) intent.invoke(row, ModuleEntryIntent.settings());
                if (listenerSetter != null) listenerSetter.invoke(row, clickFor(row, frame.owner));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { skipped(Stage.ROW_BUILD); return; }
            try {
                if (!Boolean.TRUE.equals(add.invoke(root, row))) { skipped(Stage.ADD); return; } // Exactly one tree mutation. Never retry.
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { skipped(Stage.ADD); return; }
            try {
                if (parent(row) != root || (!inspected && find(fragmentInstance, root, KEY) != row)) { skipped(Stage.VERIFY); return; }
                if (inspected) {
                    Object[] top = children(root);
                    if (top == null || top.length == 0 || top[0] != row || !KEY.equals(key(row))) { skipped(Stage.VERIFY); return; }
                }
                if (!reportedAdd) { reportedAdd = true; HookRuntime.log("MarketLite: native settings entry added"); }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) { skipped(Stage.VERIFY); }
        }
        // Preserve the exact previously verified category/layout on 4.131.s.00/40008780 without new getter requirements.
        private Object legacyAbout(Object f, Object root) throws ReflectiveOperationException {
            if (category == null || updateRow == null) return null;
            Object about = find(f, root, "pref_key_about"), update = find(f, root, "pref_key_check_update");
            if (about == null || about.getClass() != preference || update == null || update.getClass() != updateRow) return null;
            Object section = parent(about);
            return category.isInstance(section) && (section.getClass() == category || "miuix.preference.PreferenceCategory".equals(section.getClass().getName()))
                    && parent(update) == section && parent(section) == root ? about : null;
        }
        private Object clickFor(Object row, Activity owner) {
            Class<?> listener = listenerSetter.getParameterTypes()[0];
            return Proxy.newProxyInstance(listener.getClassLoader(), new Class<?>[]{listener}, (proxy, m, args) -> {
                if (click.equals(m)) {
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
    }
    private static final class Frame {
        final Activity owner; final PreferenceShape.Evidence evidence; boolean reentered;
        Frame(Activity owner, PreferenceShape.Evidence evidence) { this.owner = owner; this.evidence = evidence; }
    }
    private static final class Sample {
        final Frame frame; final Object group, child; final String key; final Object[] before;
        Sample(Frame frame, Object group, Object child, String key, Object[] before) {
            this.frame = frame; this.group = group; this.child = child; this.key = key; this.before = before;
        }
    }
}