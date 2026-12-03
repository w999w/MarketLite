package io.github.marketlite;

import android.util.Log;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Member;

import io.github.libxposed.api.XposedModule;

/** Entry for the libxposed API 102 loader. It needs no framework objects in its constructor. */
public final class ModernModule extends XposedModule implements HookRuntime.Backend {
    private volatile String processName;

    @Override public void onModuleLoaded(ModuleLoadedParam param) {
        processName = param.isSystemServer() ? null : param.getProcessName();
    }

    @Override public void onPackageReady(PackageReadyParam param) {
        String pkg = param.getPackageName();
        String process = processName;
        if (!param.isFirstPackage() || !KnownMarketBuild.isMainProcess(pkg, process)) return;

        // The final package class loader is ready, but Application has not yet been created.
        MarketLite.start(pkg, process, param.getClassLoader(), this);
    }

    @Override public void hook(Member member, HookRuntime.Callback callback) {
        if (!(member instanceof Executable)) throw new IllegalArgumentException("Expected a method or constructor");
        boolean constructor = member instanceof Constructor<?>;
        hook((Executable) member).setExceptionMode(ExceptionMode.PROTECTIVE).intercept(chain -> {
            // Chain supplies an immutable list. Pass the callback's private, possibly edited array downstream.
            HookRuntime.Call call = new HookRuntime.Call(chain.getThisObject(), chain.getArgs().toArray());
            if (!constructor) return HookRuntime.dispatch(callback, call, chain::proceed);

            return HookRuntime.dispatch(callback, call, args -> {
                try {
                    return chain.proceed(args); // Constructors return null, not the new instance.
                } finally {
                    try {
                        call.thisObject = chain.getThisObject();
                    } catch (Throwable receiverError) {
                        // Keep the initial receiver; diagnostics must not replace a downstream exception.
                        HookRuntime.log("MarketLite: constructor receiver unavailable after proceed");
                    }
                }
            });
        });
    }

    @Override public String framework() {
        try { return FrameworkLabel.join(getFrameworkName(),getFrameworkVersion()); }
        catch (RuntimeException | LinkageError unavailable) { return ""; }
    }

    @Override public String protocol() { return "api102"; }

    @Override public void log(String message) {
        log(Log.INFO, "MarketLite", message);
    }
}
