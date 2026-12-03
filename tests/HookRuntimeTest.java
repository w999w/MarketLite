package io.github.marketlite;

import java.lang.reflect.Constructor;
import java.lang.reflect.Member;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;

public final class HookRuntimeTest {
    private static int checks;
    // A thrown AssertionError inside a callback would (correctly) be contained by the runtime.
    private static final List<String> failures = new ArrayList<>();
    private static final HookRuntime.Callback EMPTY = new HookRuntime.Callback();

    public static void main(String[] args) throws Throwable {
        RecordingBackend backend = registration();
        successfulCall();
        shortCircuit();
        callbackFailures(backend);
        hostFailure(false);
        hostFailure(true);
        constructor(backend);
        nestedCalls();
        if (!failures.isEmpty()) throw new AssertionError(failures);
        System.out.println("HookRuntime: " + checks + " checks passed");
    }

    private static RecordingBackend registration() throws Throwable {
        RecordingBackend one = new RecordingBackend(), two = new RecordingBackend();
        check("unknown".equals(one.protocol()), "unlabelled backend does not claim a protocol");
        Member noArgs = Fixture.class.getDeclaredMethod("noArgs");
        check(thrown(() -> HookRuntime.hook(noArgs, EMPTY)) instanceof IllegalStateException, "unbound hook");
        check(thrown(() -> HookRuntime.bind(null)) instanceof NullPointerException, "null does not consume bind");

        CountDownLatch start = new CountDownLatch(1);
        boolean[] winners = new boolean[2];
        Thread t1 = new Thread(() -> { await(start); winners[0] = HookRuntime.bind(one); });
        Thread t2 = new Thread(() -> { await(start); winners[1] = HookRuntime.bind(two); });
        t1.start(); t2.start(); start.countDown(); t1.join(); t2.join();
        check(winners[0] != winners[1], "only one simultaneous bind succeeds");
        RecordingBackend active = winners[0] ? one : two, other = winners[0] ? two : one;
        check(!HookRuntime.bind(active) && !HookRuntime.bind(other), "same or different backend cannot rebind");
        HookRuntime.log("bound");
        check(active.logs.equals(Arrays.asList("bound")) && other.logs.isEmpty(), "first backend keeps logging");

        HookRuntime.findAndHookMethod(Fixture.class, "noArgs", EMPTY);
        check(noArgs.equals(active.member) && active.callback == EMPTY, "exact zero-arg private method");
        HookRuntime.findAndHookMethod(Fixture.class, "value", int.class, EMPTY);
        check(Fixture.class.getDeclaredMethod("value", int.class).equals(active.member), "exact primitive overload");
        HookRuntime.findAndHookMethod(Fixture.class, "value", Integer.class, EMPTY);
        check(Fixture.class.getDeclaredMethod("value", Integer.class).equals(active.member), "exact boxed overload");
        check(thrown(() -> HookRuntime.findAndHookMethod(Fixture.class, "value", Number.class, EMPTY))
                instanceof NoSuchMethodError, "no assignability fallback");
        check(thrown(() -> HookRuntime.findAndHookMethod(Fixture.class, "inherited", EMPTY))
                instanceof NoSuchMethodError, "no inherited lookup");
        check(thrown(() -> HookRuntime.findAndHookMethod(Fixture.class, "value", int.class))
                instanceof IllegalArgumentException, "callback must be last");
        check(thrown(() -> HookRuntime.findAndHookMethod(Fixture.class, "value", "int", EMPTY))
                instanceof IllegalArgumentException, "parameter classes only");
        check(thrown(() -> HookRuntime.hook(Fixture.class.getDeclaredField("label"), EMPTY))
                instanceof IllegalArgumentException, "no field registration");
        check(active.hooks == 3 && other.hooks == 0, "only successful exact lookups reach bound backend");
        return active;
    }

    private static void successfulCall() throws Throwable {
        Object receiver = new Object(), token = new Object();
        Object[] args = {1};
        StringBuilder order = new StringBuilder();
        HookRuntime.Call[] before = new HookRuntime.Call[1];
        Object output = HookRuntime.dispatch(new HookRuntime.Callback() {
            @Override protected void before(HookRuntime.Call c) {
                order.append('B'); before[0] = c;
                check(c.thisObject == receiver && c.getResult() == null && !c.hasThrowable(), "initial call");
                check(c.getObjectExtra("item") == null, "extras initially empty");
                c.args[0] = 4; c.setObjectExtra("item", token);
            }
            @Override protected void after(HookRuntime.Call c) {
                order.append('A');
                check(c == before[0] && c.getObjectExtra("item") == token, "same invocation and extras");
                check(!c.skipped() && !c.hasThrowable() && Integer.valueOf(8).equals(c.getResult()), "host result");
                c.setResult(9);
            }
        }, receiver, args, passed -> {
            order.append('O'); check(Integer.valueOf(4).equals(passed[0]), "host sees edited arguments");
            return (Integer) passed[0] * 2;
        });
        check("BOA".contentEquals(order) && Integer.valueOf(9).equals(output), "order and after result replacement");

        Object raw = new Object();
        check(HookRuntime.dispatch(EMPTY, null, null, passed -> passed.length == 0 ? raw : null) == raw,
                "empty callbacks, static receiver and zero args");
    }

    private static void shortCircuit() throws Throwable {
        int[] calls = new int[2];
        Object result = HookRuntime.dispatch(new HookRuntime.Callback() {
            @Override protected void before(HookRuntime.Call c) { c.setResult(null); }
            @Override protected void after(HookRuntime.Call c) {
                calls[1]++; check(c.skipped() && !c.hasThrowable() && c.getResult() == null, "null is a real skip");
                c.setResult("after skip");
            }
        }, null, null, a -> { calls[0]++; return "unexpected"; });
        check(calls[0] == 0 && calls[1] == 1 && "after skip".equals(result), "skip bypasses original, not after");
    }

    private static void callbackFailures(RecordingBackend backend) throws Throwable {
        Object receiver = new Object(), value = new Object(), token = new Object();
        Object[] args = {value};
        StringBuilder order = new StringBuilder();
        HookRuntime.Callback broken = new HookRuntime.Callback() {
            @Override protected void before(HookRuntime.Call c) {
                order.append('B'); c.args[0] = null; c.args = new Object[2]; c.thisObject = null;
                c.setObjectExtra("cleanup", token); c.setResult("partial before");
                throw new LinkageError("before");
            }
            @Override protected void after(HookRuntime.Call c) {
                order.append('A');
                check(!c.skipped() && !c.hasThrowable() && c.getResult() == value, "failed before did not skip");
                check(c.thisObject == receiver && c.getObjectExtra("cleanup") == token, "receiver restored; cleanup survives");
                c.args[0] = null; c.thisObject = null;
                c.setResult("partial after"); throw new IllegalStateException("after");
            }
        };
        int logs = backend.logs.size();
        backend.brokenLogger = true;
        for (int i = 0; i < 2; i++) {
            HookRuntime.Call invocation = new HookRuntime.Call(receiver, args);
            Object result = HookRuntime.dispatch(broken, invocation, passed -> {
                order.append('O'); check(passed == args && passed[0] == value, "original arguments restored"); return value;
            });
            check(result == value && invocation.thisObject == receiver && args[0] == value, "throwing after rolls back");
        }
        backend.brokenLogger = false;
        check("BOABOA".contentEquals(order), "throwing callbacks or logger do not retry original");
        check(backend.logs.size() == logs + 2, "persistent callback failures logged once per phase");
    }

    private static void hostFailure(boolean afterThrows) {
        Throwable host = new AssertionError("host");
        int[] calls = new int[2];
        Throwable escaped = thrown(() -> HookRuntime.dispatch(new HookRuntime.Callback() {
            @Override protected void after(HookRuntime.Call c) {
                calls[1]++;
                check(c.hasThrowable() && c.getThrowable() == host && c.getResult() == null, "after sees original failure");
                c.setResult("must not swallow");
                check(c.hasThrowable() && c.getThrowable() == host, "failed host outcome is read-only");
                if (afterThrows) throw new IllegalArgumentException("after failed as well");
            }
        }, null, null, passed -> { calls[0]++; throw host; }));
        check(escaped == host && calls[0] == 1 && calls[1] == 1, "exact downstream Throwable escapes once");
    }

    private static void constructor(RecordingBackend backend) throws Throwable {
        Constructor<Fixture> ctor = Fixture.class.getDeclaredConstructor(String.class);
        HookRuntime.Call invocation = new HookRuntime.Call(null, new Object[]{"raw"});
        int[] calls = new int[2];
        Fixture[] made = new Fixture[1];
        HookRuntime.Callback callback = new HookRuntime.Callback() {
            @Override protected void before(HookRuntime.Call c) { c.args[0] = "new"; }
            @Override protected void after(HookRuntime.Call c) {
                calls[1]++;
                check(c == invocation && c.thisObject == made[0] && c.getResult() == null, "constructor receiver is not its result");
            }
        };
        HookRuntime.hook(ctor, callback);
        check(backend.member == ctor && backend.callback == callback, "constructors registered as members");
        Object result = HookRuntime.dispatch(backend.callback, invocation, args -> {
            calls[0]++; made[0] = ctor.newInstance(args);
            invocation.thisObject = made[0]; // Mirrors an adapter refreshing the now-initialized receiver.
            return null;
        });
        check(result == null && calls[0] == 1 && calls[1] == 1 && "new".equals(made[0].label), "constructor once");
    }

    private static void nestedCalls() throws Throwable {
        List<Object> unwind = new ArrayList<>();
        HookRuntime.Callback cb = new HookRuntime.Callback() {
            @Override protected void before(HookRuntime.Call c) { c.setObjectExtra("same key", c.args[0]); }
            @Override protected void after(HookRuntime.Call c) { unwind.add(c.getObjectExtra("same key")); }
        };
        HookRuntime.dispatch(cb, null, new Object[]{"outer"}, a ->
                HookRuntime.dispatch(cb, null, new Object[]{"inner"}, b -> null));
        check(unwind.equals(Arrays.asList("inner", "outer")), "recursive calls have separate extras");
    }

    private interface Action { void run() throws Throwable; }
    private static Throwable thrown(Action action) {
        try { action.run(); return null; } catch (Throwable t) { return t; }
    }
    private static void check(boolean condition, String label) { checks++; if (!condition) failures.add(label); }
    private static void await(CountDownLatch latch) {
        try { latch.await(); } catch (InterruptedException e) { throw new AssertionError(e); }
    }

    private static class Parent { void inherited() {} }
    private static final class Fixture extends Parent {
        final String label;
        Fixture(String label) { this.label = label; }
        private void value(int n) {}
        private void value(Integer n) {}
        private static void noArgs() {}
    }
    private static final class RecordingBackend implements HookRuntime.Backend {
        Member member;
        HookRuntime.Callback callback;
        int hooks;
        boolean brokenLogger;
        final List<String> logs = new ArrayList<>();
        @Override public void hook(Member m, HookRuntime.Callback cb) { hooks++; member = m; callback = cb; }
        @Override public void log(String message) { logs.add(message); if (brokenLogger) throw new LinkageError("logger"); }
    }
}
