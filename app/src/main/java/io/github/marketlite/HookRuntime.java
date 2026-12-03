package io.github.marketlite;

import java.lang.reflect.Constructor;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Framework-neutral contract for MarketLite's presentation hooks. */
public final class HookRuntime {
    private HookRuntime() {}
    private static volatile Backend backend;
    private static final Object[] NO_ARGS = new Object[0];

    public interface Backend {
        void hook(Member member, Callback callback);
        void log(String message);
        /** Runtime evidence for the settings UI; an unlabelled backend must not claim a framework. */
        default String protocol() { return "unknown"; }
        default String framework() { return ""; }
    }

    public static class Callback {
        protected void before(Call call) throws Throwable {}
        protected void after(Call call) throws Throwable {}

        // A failing draw/scroll rule should not flood the framework log on every frame.
        private int reported;
        private synchronized boolean firstFailure(boolean before) {
            int bit = before ? 1 : 2;
            if ((reported & bit) != 0) return false;
            reported |= bit;
            return true;
        }
    }

    /** A single invocation. Extras belong to this callback and survive until its after phase. */
    public static final class Call {
        // The adapter refreshes the receiver after a constructor; its return value is still null.
        public Object thisObject;
        public Object[] args;
        private Map<String, Object> extras;
        private Object result;
        private Throwable throwable;
        private boolean skipOriginal, completed;

        public Call(Object receiver, Object[] args) {
            this.thisObject = receiver;
            this.args = args == null ? NO_ARGS : args;
        }

        public Object getResult() { return result; }
        public boolean hasThrowable() { return throwable != null; }
        public Throwable getThrowable() { return throwable; }
        public boolean skipped() { return skipOriginal; }

        /** Before: short-circuit, including with null. After: replace only a successful outcome. */
        public void setResult(Object value) {
            if (hasThrowable()) return; // Presentation must never hide a host failure.
            result = value;
            if (!completed) skipOriginal = true;
        }

        /** Adapter only: record the downstream outcome before running after, without requesting a skip. */
        public void finished(Object value, Throwable failure) {
            completed = true;
            result = failure == null ? value : null;
            throwable = failure;
        }

        public void setObjectExtra(String key, Object value) {
            if (extras == null) extras = new HashMap<>();
            extras.put(key, value);
        }

        public Object getObjectExtra(String key) { return extras == null ? null : extras.get(key); }
    }

    /** Exactly one entry initializes the rules in this module class loader. */
    public static synchronized boolean bind(Backend next) {
        Objects.requireNonNull(next, "backend");
        if (backend != null) return false;
        backend = next;
        return true;
    }

    public static void hook(Member member, Callback callback) {
        if (!(member instanceof Method) && !(member instanceof Constructor<?>))
            throw new IllegalArgumentException("Expected a method or constructor");
        Objects.requireNonNull(callback, "callback");
        Backend active = backend;
        if (active == null) throw new IllegalStateException("MarketLite: no hook backend bound");
        active.hook(member, callback);
    }

    public static void log(String message) {
        Backend active = backend;
        if (active == null) return;
        try { active.log(message); } catch (Throwable ignored) { /* Logging must not affect the host. */ }
    }

    /** No superclass search, boxing, assignability matching or implicit parameter class loading. */
    public static void findAndHookMethod(Class<?> owner, String name, Object... signature) {
        if (signature == null || signature.length == 0 || !(signature[signature.length - 1] instanceof Callback))
            throw new IllegalArgumentException("Expected parameter classes followed by a callback");
        Class<?>[] types = new Class<?>[signature.length - 1];
        for (int i = 0; i < types.length; i++) {
            if (!(signature[i] instanceof Class<?>)) throw new IllegalArgumentException("Expected class at index " + i);
            types[i] = (Class<?>) signature[i];
        }
        try {
            hook(owner.getDeclaredMethod(name, types), (Callback) signature[types.length]);
        } catch (NoSuchMethodException missing) {
            NoSuchMethodError error = new NoSuchMethodError(missing.getMessage());
            error.initCause(missing);
            throw error;
        }
    }

    public interface Original {
        Object proceed(Object[] args) throws Throwable;
    }

    /** Around-style backend. Never retry proceed, even when either callback or downstream throws. */
    public static Object dispatch(Callback callback, Call call, Original original) throws Throwable {
        runBefore(callback, call);
        Object result = call.getResult();
        Throwable failure = null;
        if (!call.skipped()) {
            try { result = original.proceed(call.args); }
            catch (Throwable thrown) { failure = thrown; }
        }
        call.finished(result, failure);
        runAfter(callback, call);
        if (failure != null) throw failure;
        return call.getResult();
    }

    public static Object dispatch(Callback callback, Object receiver, Object[] args, Original original) throws Throwable {
        return dispatch(callback, new Call(receiver, args), original);
    }

    // Split-phase adapters leave the original invocation entirely to their framework.
    static void runBefore(Callback callback, Call call) { runCallback(callback, call, true); }
    static void runAfter(Callback callback, Call call) { runCallback(callback, call, false); }

    private static void runCallback(Callback callback, Call call, boolean before) {
        Object receiver = call.thisObject, result = call.result;
        Throwable failure = call.throwable;
        boolean skipped = call.skipOriginal, completed = call.completed;
        Object[] args = call.args;
        Object[] saved = args.length == 0 ? args : args.clone();
        try {
            if (before) callback.before(call); else callback.after(call);
            if (call.args == null || call.args.length != args.length)
                throw new IllegalArgumentException("Callback changed argument count");
        } catch (Throwable badCallback) {
            System.arraycopy(saved, 0, args, 0, args.length);
            call.args = args;
            call.thisObject = receiver;
            call.result = result;
            call.throwable = failure;
            call.skipOriginal = skipped;
            call.completed = completed;
            // Keep extras: after may need to undo a UI effect begun by before (e.g. Canvas.save()).
            if (callback.firstFailure(before))
                log("MarketLite: " + (before ? "before" : "after") + " callback ignored (" + badCallback.getClass().getName() + ")");
        }
    }
}
