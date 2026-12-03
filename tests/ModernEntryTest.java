package io.github.marketlite;

import android.app.AppComponentFactory;
import android.app.Application;
import android.app.Instrumentation;
import android.content.pm.ApplicationInfo;
import android.util.Log;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.github.libxposed.api.XposedInterface.Chain;
import io.github.libxposed.api.XposedInterface.ExceptionMode;
import io.github.libxposed.api.XposedInterface.HookBuilder;
import io.github.libxposed.api.XposedInterface.HookHandle;
import io.github.libxposed.api.XposedInterface.Hooker;
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam;
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam;

/** Host JVM contract test, NOT native ART hooking. Uses the real AAR, entry, runtime and core. */
public final class ModernEntryTest {
    private static final String MARKET = "com.xiaomi.market";
    private static final ClassLoader LOADER = ModernEntryTest.class.getClassLoader();
    private static final List<String> failures = new ArrayList<>();
    private static int checks;

    // An AssertionError inside a callback would (correctly) be isolated by production code.
    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) failures.add(message);
    }

    public static void main(String[] args) throws Throwable {
        Framework framework = new Framework();
        ModernModule module = ModernModule.class.getConstructor().newInstance();
        module.attachFramework(framework.api(), () -> { throw new AssertionError("unexpected detach"); });
        check(module.getApiVersion() == 102 && "api102".equals(module.protocol()), "bound official API 102 and modern protocol");
        scopeAndStartup(module, framework);
        methodHooks(module, framework);
        constructorHooks(module, framework);
        if (!failures.isEmpty()) throw new AssertionError(failures);
        System.out.println("ModernEntryTest: " + checks + " checks passed (official API 102; simulated framework, not ART)");
    }

    private static void scopeAndStartup(ModernModule module, Framework framework) throws Exception {
        Ready target = new Ready(MARKET, true);
        module.onPackageReady(target); // No process identity yet.
        module.onModuleLoaded(loaded(MARKET, true)); module.onPackageReady(target);
        module.onModuleLoaded(loaded(MARKET + ":push", false)); module.onPackageReady(target);
        module.onModuleLoaded(loaded(MARKET, false));
        Ready other = new Ready("example.other", true), secondary = new Ready(MARKET, false);
        module.onPackageReady(other); module.onPackageReady(secondary);
        check(framework.hooks.isEmpty() && target.loaderReads + other.loaderReads + secondary.loaderReads == 0,
                "not loaded, system, secondary process, other package and non-first package never reach core");

        module.onPackageReady(target);
        check(target.loaderReads == 1 && framework.hooks.size() == 1, "target gets the ready class loader and registers core");
        Registration startup = framework.hooks.get(0);
        check(startup.target.equals(Instrumentation.class.getDeclaredMethod("callApplicationOnCreate", Application.class)),
                "real core registers the app lifecycle boundary (no application is instantiated on the host JVM)");
        check(startup.hooker != null && startup.mode == ExceptionMode.PROTECTIVE, "real lifecycle hook is protective");
        module.onPackageReady(target);
        ModernModule second = new ModernModule();
        second.attachFramework(framework.api(), () -> {});
        second.onModuleLoaded(loaded(MARKET, false)); second.onPackageReady(target);
        check(framework.hooks.size() == 1, "repeated readiness / another entry in the same class loader do not double-register");
        module.log("entry probe");
        check(framework.logs.contains("entry probe"), "backend logs via bound framework");
    }

    private static void methodHooks(ModernModule module, Framework framework) throws Throwable {
        Fixture host = new Fixture();
        Method method = Fixture.class.getDeclaredMethod("echo", String.class);
        StringBuilder order = new StringBuilder();
        Hooker edited = framework.install(module, method, new HookRuntime.Callback() {
            @Override protected void before(HookRuntime.Call c) {
                order.append('B'); check(c.thisObject == host && c.args.length == 1, "method receiver and argument count");
                c.args = new Object[]{"edited"};
            }
            @Override protected void after(HookRuntime.Call c) {
                order.append('A'); check("echo:edited".equals(c.getResult()), "after sees downstream result");
                c.setResult("final");
            }
        });
        Invocation call = new Invocation(method, host, new Object[]{"initial"}, a -> {
            order.append('O'); return host.echo((String) a[0]);
        });
        check("final".equals(edited.intercept(call)) && "BOA".contentEquals(order), "before/original/after and result replacement");
        check(call.proceeds == 1 && host.calls == 1 && "initial".equals(call.getArg(0)),
                "forwarded changed array once; framework's original arguments were not modified");

        boolean[] sawSkip = {false};
        Hooker skip = framework.install(module, method, new HookRuntime.Callback() {
            @Override protected void before(HookRuntime.Call c) { c.setResult(null); }
            @Override protected void after(HookRuntime.Call c) { sawSkip[0] = c.skipped() && c.getResult() == null; }
        });
        Invocation skipped = new Invocation(method, host, new Object[]{"unused"}, a -> host.echo((String) a[0]));
        check(skip.intercept(skipped) == null && sawSkip[0] && skipped.proceeds == 0 && host.calls == 1,
                "null result short-circuits the original, not after");

        int logsBefore = framework.logs.size();
        Hooker bad = framework.install(module, method, new HookRuntime.Callback() {
            @Override protected void before(HookRuntime.Call c) { c.args[0] = "partial"; c.setResult("skip"); throw new LinkageError("rule before"); }
            @Override protected void after(HookRuntime.Call c) { c.setResult("partial"); throw new IllegalStateException("rule after"); }
        });
        Invocation recover = new Invocation(method, host, new Object[]{"clean"}, a -> host.echo((String) a[0]));
        check("echo:clean".equals(bad.intercept(recover)) && recover.proceeds == 1 && host.calls == 2,
                "bad rules cannot leak partial edits or replay the original");
        check(framework.logs.size() == logsBefore + 2, "before and after faults are reported by the bound backend");

        Exception original = new Exception("downstream identity");
        Throwable[] seen = {null};
        Hooker observe = framework.install(module, method, new HookRuntime.Callback() {
            @Override protected void after(HookRuntime.Call c) { seen[0] = c.getThrowable(); c.setResult("must not mask"); throw new Error("rule after"); }
        });
        Invocation failed = new Invocation(method, host, new Object[]{"input"}, a -> { throw original; });
        check(thrown(observe, failed) == original && seen[0] == original && failed.proceeds == 1,
                "after sees the identical host throwable; no swallowing, wrapping or second proceed");

        Method staticMethod = Fixture.class.getDeclaredMethod("empty");
        boolean[] sawStatic = {false};
        Hooker stat = framework.install(module, staticMethod, new HookRuntime.Callback() {
            @Override protected void before(HookRuntime.Call c) { sawStatic[0] = c.thisObject == null && c.args.length == 0; }
        });
        Invocation noArgs = new Invocation(staticMethod, null, new Object[0], a -> Fixture.empty());
        check("static".equals(stat.intercept(noArgs)) && sawStatic[0] && noArgs.proceeds == 1, "static zero-arg method");
    }

    private static void constructorHooks(ModernModule module, Framework framework) throws Throwable {
        Executable ctor = Fixture.class.getDeclaredConstructor(String.class);
        Fixture allocated = new Fixture(); // Simulate ART's preallocated receiver; do not use newInstance as a chain result.
        List<Object> after = new ArrayList<>();
        List<Throwable> failuresSeen = new ArrayList<>();
        Hooker hooker = framework.install(module, ctor, new HookRuntime.Callback() {
            @Override protected void before(HookRuntime.Call c) {
                check(c.thisObject == allocated, "constructor receives allocated this, not an extra argument");
                check(c.args.length == 1 && "input".equals(c.args[0]), "constructor receives only declared arguments");
                c.args[0] = "changed";
            }
            @Override protected void after(HookRuntime.Call c) {
                after.add(c.thisObject); failuresSeen.add(c.getThrowable());
                check(c.getResult() == null, "constructor result is null even though receiver exists");
            }
        });
        Invocation success = new Invocation(ctor, allocated, new Object[]{"input"}, a -> { allocated.value = (String) a[0]; return null; });
        check(hooker.intercept(success) == null && success.proceeds == 1 && success.postReceiverReads > 0,
                "constructor proceeds once and re-reads the receiver after proceed");
        check(after.equals(Arrays.asList(allocated)) && failuresSeen.get(0) == null && "changed".equals(allocated.value),
                "after sees initialized receiver independently of the null return value");

        Exception primary = new Exception("constructor failed");
        Invocation broken = new Invocation(ctor, allocated, new Object[]{"input"}, a -> { throw primary; });
        broken.failPostReceiver = true;
        check(thrown(hooker, broken) == primary && broken.proceeds == 1 && broken.postReceiverReads > 0,
                "receiver-read failure while unwinding cannot replace constructor exception or trigger another proceed");
        check(after.size() == 2 && after.get(1) == allocated && failuresSeen.get(1) == primary,
                "after receives initial receiver and primary error when receiver lookup fails");
    }

    private static Throwable thrown(Hooker hooker, Invocation invocation) {
        try { hooker.intercept(invocation); return null; } catch (Throwable t) { return t; }
    }

    private static ModuleLoadedParam loaded(String process, boolean system) {
        return new ModuleLoadedParam() {
            @Override public boolean isSystemServer() { return system; }
            @Override public String getProcessName() { return process; }
        };
    }

    private static final class Ready implements PackageReadyParam {
        final String pkg; final boolean first; int loaderReads;
        Ready(String pkg, boolean first) { this.pkg = pkg; this.first = first; }
        @Override public String getPackageName() { return pkg; }
        @Override public boolean isFirstPackage() { return first; }
        @Override public ClassLoader getClassLoader() { loaderReads++; return LOADER; }
        @Override public ApplicationInfo getApplicationInfo() { throw new AssertionError("unneeded app info"); }
        @Override public ClassLoader getDefaultClassLoader() { throw new AssertionError("not the final package loader"); }
        @Override public AppComponentFactory getAppComponentFactory() { throw new AssertionError("unneeded factory"); }
    }

    // Only the framework implementation is simulated; API types and XposedModule's binding code come from classes.jar.
    private static final class Framework {
        final List<Registration> hooks = new ArrayList<>();
        final List<String> logs = new ArrayList<>();
        XposedInterface api() {
            return (XposedInterface) Proxy.newProxyInstance(LOADER, new Class<?>[]{XposedInterface.class}, (p, m, a) -> {
                if ("hook".equals(m.getName())) {
                    Registration registration = new Registration((Executable) a[0]); hooks.add(registration); return registration;
                }
                if ("log".equals(m.getName()) && a.length == 3) {
                    check(Integer.valueOf(Log.INFO).equals(a[0]) && "MarketLite".equals(a[1]), "framework log priority and tag");
                    logs.add((String) a[2]); return null;
                }
                throw new AssertionError("Unexpected framework call: " + m);
            });
        }
        Hooker install(ModernModule module, Executable member, HookRuntime.Callback callback) {
            int previous = hooks.size(); module.hook(member, callback);
            Registration reg = hooks.get(previous);
            check(hooks.size() == previous + 1 && reg.target.equals(member) && reg.mode == ExceptionMode.PROTECTIVE && reg.hooker != null,
                    "actual hook(Executable) -> protective HookBuilder -> intercept(Hooker)");
            return reg.hooker;
        }
    }

    private static final class Registration implements HookBuilder, HookHandle {
        final Executable target; ExceptionMode mode; Hooker hooker;
        Registration(Executable target) { this.target = target; }
        @Override public HookBuilder setExceptionMode(ExceptionMode value) { mode = value; return this; }
        @Override public HookHandle intercept(Hooker value) { hooker = value; return this; }
        @Override public Executable getExecutable() { return target; }
        @Override public String getId() { return null; }
        @Override public HookBuilder setPriority(int priority) { throw new UnsupportedOperationException(); }
        @Override public HookBuilder setId(String id) { throw new UnsupportedOperationException(); }
        @Override public void unhook() { throw new UnsupportedOperationException(); }
        @Override public HookHandle replaceHook(Hooker other) { throw new UnsupportedOperationException(); }
    }

    private interface Downstream { Object run(Object[] args) throws Throwable; }
    private static final class Invocation implements Chain {
        final Executable member; final Object receiver; final List<Object> original; final Downstream downstream;
        int proceeds, postReceiverReads; boolean failPostReceiver;
        Invocation(Executable member, Object receiver, Object[] args, Downstream downstream) {
            this.member = member; this.receiver = receiver; this.downstream = downstream;
            this.original = Collections.unmodifiableList(Arrays.asList(args.clone()));
        }
        @Override public Executable getExecutable() { return member; }
        @Override public Object getThisObject() {
            if (proceeds > 0) { postReceiverReads++; if (failPostReceiver) throw new LinkageError("receiver accessor"); }
            return receiver;
        }
        @Override public List<Object> getArgs() { return original; }
        @Override public Object getArg(int i) { return original.get(i); }
        @Override public Object proceed() throws Throwable { return proceed(original.toArray()); }
        @Override public Object proceed(Object[] args) throws Throwable { proceeds++; return downstream.run(args); }
        @Override public Object proceedWith(Object other) { throw new AssertionError("must not replace receiver"); }
        @Override public Object proceedWith(Object other, Object[] args) { throw new AssertionError("must not replace receiver"); }
    }

    static final class Fixture {
        int calls; String value;
        Fixture() {}
        Fixture(String value) { this.value = value; }
        String echo(String argument) { calls++; return "echo:" + argument; }
        static String empty() { return "static"; }
    }
}
