package io.github.marketlite;

public final class KnownMarketBuildTest {
    private static int checks;
    public static void main(String[] args) {
        route("4.131.s.00", 40008780L, true);    // Exactly the verified store.
        route("4.131.s.00", 40008781L, false);   // Same name, different code.
        route("4.131.s.01", 40008780L, false);   // Same code, different name.
        route("5.0.0", 50000000L, false);
        route(null, 0L, false);                  // No readable PackageInfo, still inside authorised process.
        route(null, 40008780L, false);
        route("", 40008780L, false);
        route("4.131.s.00", (1L << 32) + 40008780L, false); // No truncation to the old 32-bit code.
        route(" 4.131.s.00", 40008780L, false);
        String pkg = "com.xiaomi.market";
        scope(pkg, pkg, true);
        scope(pkg, pkg + ":download", false);
        scope(pkg + ".other", pkg, false);
        scope("android", "android", false);
        scope(null, pkg, false);
        scope(pkg, null, false);
        System.out.println("KnownMarketBuild: " + checks + " checks passed");
    }

    private static void route(String name, long code, boolean verified) {
        if (KnownMarketBuild.matches(name, code) != verified) throw new AssertionError("Status for " + name);
        // Exercise the very dispatcher used by Application.attach, not just the status/UI predicate.
        int[] calls = {0, 0};
        KnownMarketBuild.dispatch(name, code, () -> calls[0]++, () -> calls[1]++);
        if (calls[0] != (verified ? 1 : 0) || calls[1] != (verified ? 0 : 1)) {
            throw new AssertionError("Incorrect installers called for " + name + " / " + code);
        }
        checks += 2;
    }

    private static void scope(String pkg, String process, boolean expected) {
        if (KnownMarketBuild.isMainProcess(pkg, process) != expected) throw new AssertionError("Scope: " + pkg + " / " + process);
        checks++;
    }
}
