package io.github.marketlite;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** A pull protocol, never a remote setter. Only the module UI can create a volatile write request. */
public final class MarketOfficialBridge {
    private static final String MODULE = "io.github.w999w.marketlite";
    // ContentResolver.call routes by authority, not path. The path is a distinct, payload-free wake signal.
    private static final Uri URI = ConfigProvider.FLAGS_URI.buildUpon().path("/official").build();
    private static final String REPORT = "official.v1.report", BEGIN = "official.v1.begin", FINISH = "official.v1.finish";
    private static Host host;
    private MarketOfficialBridge() {}

    public static final class Snapshot {
        public final Boolean value;
        public final boolean pending;
        public final String status;
        private Snapshot(OfficialSyncState.View view) {
            value = view.value; pending = view.pending; status = view.status;
        }
    }
    public static List<String> keys() { return OfficialSyncState.KEYS; } // candidates, NOT evidence of support
    public static boolean isMethod(String method) {
        return REPORT.equals(method) || BEGIN.equals(method) || FINISH.equals(method);
    }
    private static long now() { return SystemClock.elapsedRealtime(); }
    private static boolean module(Context ctx) { return ctx != null && MODULE.equals(ctx.getPackageName()); }
    private static ThreadFactory thread(String name) {
        return r -> { Thread t = new Thread(r, name); t.setDaemon(true); return t; };
    }

    // The Activity and ConfigProvider share the module process. Do not persist commands or wake the
    // host through the UI listener (that would loop reports back to the host). No polling needed.
    private static final class Local {
        static final OfficialSyncState STATE = new OfficialSyncState();
        static final ExecutorService IO = Executors.newSingleThreadExecutor(thread("MarketLite-official-ui-io"));
        static final Handler MAIN = new Handler(Looper.getMainLooper());
        static final CopyOnWriteArraySet<Runnable> LISTENERS = new CopyOnWriteArraySet<>();
        static final AtomicBoolean POSTED = new AtomicBoolean();
        static final Runnable TIMER = MarketOfficialBridge::changed;
    }
    public static void addListener(Runnable listener) {
        if (listener != null && Local.LISTENERS.add(listener)) changed();
    }
    public static void removeListener(Runnable listener) {
        Local.LISTENERS.remove(listener);
        if (Local.LISTENERS.isEmpty()) Local.MAIN.removeCallbacks(Local.TIMER);
    }
    private static void changed() {
        if (Local.LISTENERS.isEmpty() || !Local.POSTED.compareAndSet(false, true)) return;
        Local.MAIN.post(() -> {
            Local.POSTED.set(false);
            long time = now(), next;
            synchronized (Local.STATE) { Local.STATE.expire(time); next = Local.STATE.nextDeadline(); }
            Local.MAIN.removeCallbacks(Local.TIMER);
            if (!Local.LISTENERS.isEmpty() && next != Long.MAX_VALUE)
                Local.MAIN.postDelayed(Local.TIMER, Math.max(1, next - time));
            for (Runnable listener : Local.LISTENERS) try { listener.run(); } catch (RuntimeException ignored) {}
        });
    }
    public static Snapshot snapshot(Context ctx, String key) {
        return new Snapshot(Local.STATE.snapshot(module(ctx) ? key : null, now()));
    }
    public static boolean busy(Context ctx) { return module(ctx) && Local.STATE.busy(now()); }
    static boolean nativeOrchard() { return Local.STATE.nativeOrchard(); }

    public static void request(Context ctx, String key, boolean visible) {
        if (!module(ctx) || !Local.STATE.request(key, visible, now())) return;
        changed();
        Context app = ctx.getApplicationContext();
        Local.IO.execute(() -> notify(app, URI));
    }
    public static void refresh(Context ctx) {
        if (!module(ctx) || !Local.STATE.refresh(now())) return;
        changed();
        Context app = ctx.getApplicationContext();
        Local.IO.execute(() -> {
            String installed = stamp(app);
            boolean had, has;
            synchronized (Local.STATE) {
                had = Local.STATE.nativeOrchard(); Local.STATE.installed(installed); has = Local.STATE.nativeOrchard();
            }
            if (had != has) notify(app, ConfigProvider.FLAGS_URI);
            if (installed != null) notify(app, URI);
            changed();
        });
    }
    private static void notify(Context ctx, Uri uri) {
        try { ctx.getContentResolver().notifyChange(uri, null, 0); } catch (RuntimeException | LinkageError ignored) {}
    }

    // Private, non-identifying build stamp. Both sides obtain it independently. A host keeps the
    // stamp it attached with. No cached settings or requests survive a system reboot/process kill.
    private static String stamp(Context ctx) {
        try {
            PackageManager pm = ctx.getPackageManager();
            PackageInfo store = pm.getPackageInfo(MarketVersion.PACKAGE, 0);
            PackageInfo module = pm.getPackageInfo(MODULE, 0);
            if (store.lastUpdateTime <= 0 || module.lastUpdateTime <= 0) return null;
            return MarketVersion.code(store) + ":" + store.lastUpdateTime + ":" + MarketVersion.code(module) + ":" + module.lastUpdateTime;
        } catch (PackageManager.NameNotFoundException | RuntimeException | LinkageError e) { return null; }
    }
    private static boolean ourProvider(Context ctx) {
        try {
            ProviderInfo p = ctx.getPackageManager().resolveContentProvider(URI.getAuthority(), 0);
            return p != null && p.enabled && MODULE.equals(p.packageName) && ConfigProvider.class.getName().equals(p.name);
        } catch (RuntimeException | LinkageError e) { return false; }
    }
    private static int encode(Boolean v) { return v == null ? -1 : (v ? 1 : 0); }
    private static Boolean decode(int v) { return v < 0 ? null : Boolean.valueOf(v == 1); }

    /** ConfigProvider checks the exact calling package AND its UID before entering. No IPC method enqueues a write. */
    static Bundle call(Context ctx, String method, Bundle data) {
        Bundle out = new Bundle();
        if (!module(ctx) || !isMethod(method) || data == null) return out;
        try {
            // Primitive fields only. No key/value received here is interpreted as an instruction to write.
            long epoch = data.getLong("epoch", -1), at = data.getLong("at", -1);
            String remote = data.getString("build");
            if (epoch <= 0 || epoch > SystemClock.elapsedRealtimeNanos() || at < epoch / 1_000_000L || remote == null || remote.length() > 96) return out;
            String installed = stamp(ctx); // PM/Binder work outside the state lock
            long time = now();
            boolean ownershipChanged, mirror;
            synchronized (Local.STATE) {
                boolean ownedBefore = Local.STATE.nativeOrchard();
                Boolean before = Local.STATE.snapshot("orchard", time).value;
                boolean received = false;
                if (Local.STATE.peer(installed, remote)) {
                    if (REPORT.equals(method)) {
                        received = Local.STATE.report(epoch, at, data.getInt("known", -1), data.getInt("on", -1), time);
                        if (received) {
                            OfficialSyncState.Command c = Local.STATE.hint();
                            if (c != null) {
                                out.putString("id", c.id); out.putString("key", c.key); out.putInt("expected", encode(c.expected));
                                out.putInt("desired", encode(c.desired)); out.putLong("deadline", c.deadline);
                            }
                        }
                    } else {
                        String id = data.getString("id"); int bit = data.getInt("read", -2);
                        if (id != null && id.length() == 36 && bit >= -1 && bit <= 1) {
                            if (BEGIN.equals(method)) {
                                if (Local.STATE.begin(id, epoch, at, decode(bit), time)) out.putString("grant", id);
                            } else Local.STATE.finish(id, epoch, at, data.getInt("result", -1), decode(bit), time);
                        }
                    }
                }
                Boolean actual = Local.STATE.snapshot("orchard", time).value;
                ownershipChanged = ownedBefore != Local.STATE.nativeOrchard();
                mirror = actual != null && (received || !Objects.equals(before, actual));
            }
            if (mirror || ownershipChanged) publishOrchard(ctx.getApplicationContext(), mirror, ownershipChanged);
            changed();
        } catch (RuntimeException | LinkageError ignored) { return new Bundle(); }
        return out;
    }
    private static void publishOrchard(Context app, boolean mirror, boolean ownershipChanged) {
        Local.IO.execute(() -> {
            try {
                if (mirror) {
                    SharedPreferences prefs = app.getSharedPreferences(ConfigProvider.PREFS, Context.MODE_PRIVATE);
                    prefs.contains("orchard"); // finish first-use disk loading on IO, outside the state lock
                    synchronized (Local.STATE) {
                        // Publish the current confirmed value, never a queued value from a now-unsupported build.
                        Boolean remove = Local.STATE.orchardRemoval(now());
                        if (remove != null && (!prefs.contains("orchard") || prefs.getBoolean("orchard", !remove) != remove.booleanValue()))
                            prefs.edit().putBoolean("orchard", remove).apply(); // memory update + async disk
                    }
                }
            } catch (RuntimeException | LinkageError ignored) {}
            if (ownershipChanged) notify(app, ConfigProvider.FLAGS_URI);
        });
    }

    /** Register at the main store Application boundary. Lifecycle/observer callbacks only enqueue work. */
    public static synchronized void attach(Application app, ClassLoader loader) {
        if (host != null || app == null || loader == null || !MarketVersion.PACKAGE.equals(app.getPackageName())) return;
        try {
            if (android.os.Build.VERSION.SDK_INT >= 28 && !MarketVersion.PACKAGE.equals(Application.getProcessName())) return;
            Host next = new Host(app, loader);
            app.registerActivityLifecycleCallbacks(next); host = next;
            next.io.execute(next::prepare);
        } catch (RuntimeException | LinkageError ignored) {} // optional feature; do not interrupt store startup
    }
    private static final class Host implements Application.ActivityLifecycleCallbacks {
        final Application app;
        final ClassLoader loader;
        final long epoch = SystemClock.elapsedRealtimeNanos();
        // Serial in this process: even if the UI double-clicks, or a timer expires during a slow
        // setter, two native setters cannot run together. Wake storms coalesce to at most one queued sweep.
        final ScheduledExecutorService io = Executors.newSingleThreadScheduledExecutor(thread("MarketLite-official-store"));
        final AtomicBoolean queued = new AtomicBoolean();
        final ContentObserver observer = new ContentObserver(null) {
            @Override public void onChange(boolean selfChange) { wake(); }
        };
        boolean observing;
        String origin;
        NativeFeatureAccess access;
        Host(Application app, ClassLoader loader) { this.app = app; this.loader = loader; }
        boolean prepare() {
            if (!ourProvider(app)) return false; // never exchange state with a different package claiming the authority
            if (origin == null) origin = stamp(app);
            if (!observing) try {
                app.getContentResolver().registerContentObserver(URI, false, observer); observing = true;
            } catch (RuntimeException | LinkageError ignored) {} // resume still sweeps if observer registration failed
            return origin != null;
        }
        void wake() {
            if (queued.compareAndSet(false, true)) io.schedule(() -> {
                queued.set(false);
                try { sweep(); } catch (Exception | LinkageError ignored) {}
            }, 75, TimeUnit.MILLISECONDS);
        }
        private Boolean read(String key) {
            try { return access.read(key); } catch (Exception | LinkageError ignored) { return null; }
        }
        private Bundle packet(long at) {
            Bundle b = new Bundle(); b.putLong("epoch", epoch); b.putString("build", origin); b.putLong("at", at); return b;
        }
        private Bundle exchange(String method, Bundle payload) {
            return app.getContentResolver().call(URI, method, null, payload);
        }
        private void sweep() throws Exception {
            if (!prepare()) return;
            int known = 0, on = 0; long at = now();
            if (origin.equals(stamp(app))) {
                if (access == null) access = new NativeFeatureAccess(app, loader);
                for (int i = 0; i < keys().size(); i++) {
                    Boolean v = read(keys().get(i));
                    if (v != null) { known |= 1 << i; if (v) on |= 1 << i; }
                }
            }
            Bundle data = packet(at); data.putInt("known", known); data.putInt("on", on);
            // If the install changed, the module rejects our old stamp and can explain the required restart.
            Bundle hint = exchange(REPORT, data);
            if (hint == null) return;
            String id = hint.getString("id"), key = hint.getString("key");
            long until = hint.getLong("deadline", -1);
            int expected = hint.getInt("expected", -1), desired = hint.getInt("desired", -1);
            long t = now();
            int index = keys().indexOf(key);
            if (id == null || id.length() != 36 || index < 0 || (known & (1 << index)) == 0
                    || expected != ((on >>> index) & 1) || desired != 1 - expected
                    || !OfficialSyncState.live(t, until) || until - t > OfficialSyncState.REQUEST_MS) return;
            // First, compare against an independent read. The provider consumes the matching request
            // atomically and refuses expired, already granted, wrong install/session or changed baselines.
            Bundle check = packet(now()); check.putString("id", id); check.putInt("read", encode(read(key)));
            Bundle permit = exchange(BEGIN, check);
            if (permit == null || !id.equals(permit.getString("grant"))) return;
            int result = OfficialSyncState.SKIPPED;
            // A blocked Binder transaction is NOT permission to write later. Check the installed peer,
            // native baseline and monotonic deadline again immediately before the sole possible setter.
            if (ourProvider(app) && origin.equals(stamp(app)) && OfficialSyncState.live(now(), until)) {
                Integer applied = NativeFeatureAccess.onMain(() -> {
                    // No Binder or module preferences on the host looper. Re-check after main-thread
                    // queueing; native UI edits cannot interleave this baseline read and setter.
                    if (!OfficialSyncState.mayApply(key, expected, desired, read(key), now(), until))
                        return OfficialSyncState.SKIPPED;
                    return access.write(key, desired == 1) ? OfficialSyncState.WRITTEN : OfficialSyncState.REJECTED;
                });
                result = applied == null ? OfficialSyncState.REJECTED : applied;
            }
            Bundle ack = packet(now()); ack.putString("id", id); ack.putInt("result", result);
            ack.putInt("read", encode(read(key))); // even if setter declined, never echo the requested state
            if (ourProvider(app)) exchange(FINISH, ack);
        }
        @Override public void onActivityResumed(Activity a) { wake(); }
        @Override public void onActivityCreated(Activity a, Bundle s) {}
        @Override public void onActivityStarted(Activity a) {}
        @Override public void onActivityPaused(Activity a) {}
        @Override public void onActivityStopped(Activity a) {}
        @Override public void onActivitySaveInstanceState(Activity a, Bundle s) {}
        @Override public void onActivityDestroyed(Activity a) {}
    }
}
