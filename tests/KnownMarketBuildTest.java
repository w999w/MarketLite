package io.github.marketlite;

public final class KnownMarketBuildTest {
    public static void main(String[] args) {
        check("4.131.s.00", 40008780L, true);   // Known name and code.
        check("4.131.s.00", 40008781L, false);  // Same name, different code.
        check("4.131.s.01", 40008780L, false);  // Same code, different name.
        check("5.0.0", 50000000L, false);       // Neither matches.
        check(null, 40008780L, false);
        check("", 40008780L, false);
        System.out.println("KnownMarketBuild: 6 checks passed");
    }

    private static void check(String name, long code, boolean expected) {
        if (KnownMarketBuild.matches(name, code) != expected) {
            throw new AssertionError("Unexpected match result for " + name + " (" + code + ")");
        }
    }
}
