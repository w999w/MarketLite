package io.github.marketlite;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/** Deterministic module/host protocol tests; no Android classes, real store or wall-clock sleeps. */
public final class OfficialSyncStateTest {
    private static final String ORCHARD = "orchard", WELFARE = "welfare", A = "install-A", B = "install-B";
    private static final int ORCHARD_BIT = 1, WELFARE_BIT = 2;
    private static int checks;
    private static void check(boolean yes, String why) { checks++; if (!yes) throw new AssertionError(why); }
    private static OfficialSyncState installed() {
        OfficialSyncState s = new OfficialSyncState(); check(s.peer(A, A), "installed peer"); return s;
    }
    private static OfficialSyncState off() {
        OfficialSyncState s = installed(); check(s.report(10, 10, 3, 0, 10), "baseline sweep"); return s;
    }
    private static OfficialSyncState.Command offer(OfficialSyncState s, long epoch, int at, int on) {
        check(s.report(epoch, at, 3, on, at), "post-click sweep accepted");
        OfficialSyncState.Command c = s.hint(); check(c != null, "only a post-click sweep offers a hint"); return c;
    }
    private static void unknownAndReadOnly() {
        OfficialSyncState s = new OfficialSyncState();
        check(s.snapshot(ORCHARD, 1).value == null && !s.request(ORCHARD, false, 1), "never-been-read is not off");
        check(s.refresh(1) && !s.refresh(2), "read wakes coalesce");
        check(s.hint() == null && !s.busy(2), "refresh cannot create a command");
        check(s.nextDeadline() == 1 + OfficialSyncState.REFRESH_MS, "refresh duplicates cannot extend TTL");
        check(s.snapshot(ORCHARD, s.nextDeadline()).status.contains("作用域"), "unresponsive/framework-off guidance");
        check(s.peer(A, A) && !s.report(10, 30, 1, 0, 1 + OfficialSyncState.REFRESH_MS), "late pre-timeout read cannot mask the timeout");
        s = installed();
        check(!s.report(10, 20, 0x200, 0, 20) && !s.report(10, 20, 0, 1, 20), "out-of-ABI masks rejected");
        check(!s.report(10, 21, 1, 0, 20), "future sample rejected");
        check(s.report(10, 30, 0, 0, 30) && s.snapshot(ORCHARD, 30).value == null, "valid no-capabilities report");
        check(!s.request(ORCHARD, true, 31), "null cannot be written");
        check(s.report(10, 40, WELFARE_BIT, 0, 40), "single supported unchecked native item");
        check(Boolean.FALSE.equals(s.snapshot(WELFARE, 40).value) && s.snapshot(ORCHARD, 40).value == null, "false distinct from unsupported");
        check(!s.request(WELFARE, false, 40) && !s.request("market.account", true, 40) && !s.request(null, true, 40), "no-op/unlisted/null are never requests");
        check(s.hint() == null && !s.nativeOrchard(), "read-only path never grants, unknown orchard keeps fallback");
        check(s.report(10, 50, ORCHARD_BIT, ORCHARD_BIT, 50) && s.nativeOrchard(), "confirmed true owns only known native row");
        check(s.snapshot(WELFARE, 50).value == null && Boolean.FALSE.equals(s.orchardRemoval(50)), "read-true orchard mirrors local remove=false; absent bits invalidate old values");
        check(!s.report(10, 45, ORCHARD_BIT, 0, 50) && Boolean.TRUE.equals(s.snapshot(ORCHARD, 50).value), "late report cannot roll back actual");
        check(s.report(10, 60, 0, 0, 60) && !s.nativeOrchard() && s.orchardRemoval(60) == null, "real null returns ownership to local fallback without overwriting it");
    }
    private static void commitAndReadback() {
        OfficialSyncState s = off(); OfficialSyncState.View prior = s.snapshot(ORCHARD, 10);
        check(s.request(ORCHARD, true, 12), "explicit click");
        check(s.hint() == null && s.report(10, 11, 3, 0, 12) && s.hint() == null, "pre-click in-flight sweep cannot offer a write");
        OfficialSyncState.Command c = offer(s, 10, 12, 0);
        check(c != null && c.key.equals(ORCHARD) && !c.expected && c.desired, "direction is positive official visibility");
        check(!s.request(ORCHARD, true, 13) && !s.request(WELFARE, true, 13), "one pending globally; double-click dedup");
        check(Boolean.FALSE.equals(s.snapshot(ORCHARD, 13).value) && s.snapshot(ORCHARD, 13).pending, "pending keeps actual baseline, not optimistic");
        check(s.report(10, 14, 3, 0, 14) && s.hint() == c, "read sweep doesn't manufacture a different click");
        check(!s.begin("other", 10, 15, false, 15) && !s.begin(c.id, 9, 15, false, 15)
                && !s.begin(c.id, 10, 13, false, 15) && !s.begin(c.id, 10, 16, false, 15), "bind token, epoch, fresh ordered read");
        check(!s.finish(c.id, 10, 15, OfficialSyncState.WRITTEN, true, 15), "unsolicited completion rejected");
        check(s.begin(c.id, 10, 15, false, 15) && s.hint() == null, "consume permission before response");
        check(!s.begin(c.id, 10, 16, false, 16), "same grant cannot be spent twice");
        check(!s.finish("other", 10, 16, OfficialSyncState.WRITTEN, true, 16), "foreign acknowledgement ignored");
        check(!s.finish(c.id, 10, 16, 99, true, 16), "malformed outcome ignored");
        check(s.finish(c.id, 10, 17, OfficialSyncState.WRITTEN, true, 17), "ack from actual re-read");
        check(!s.busy(17) && Boolean.TRUE.equals(s.snapshot(ORCHARD, 17).value) && s.snapshot(ORCHARD, 17).status.contains("读回确认"), "only verified confirmation succeeds");
        check(!prior.pending && Boolean.FALSE.equals(prior.value), "old view remains immutable");
        check(!s.finish(c.id, 10, 18, OfficialSyncState.WRITTEN, false, 18), "late duplicate cannot overwrite result");
        check(s.request(ORCHARD, false, 18), "explicit inverse click is possible");
        OfficialSyncState.Command undo = offer(s, 10, 18, 1); check(!undo.id.equals(c.id) && !undo.desired, "inverse is not a replay");
        check(s.begin(undo.id, 10, 19, true, 19) && s.finish(undo.id, 10, 20, OfficialSyncState.WRITTEN, false, 20), "round trip reversible");
        check(Boolean.FALSE.equals(s.snapshot(ORCHARD, 20).value) && Boolean.TRUE.equals(s.orchardRemoval(20)), "round trip restores actual and inverse local hide");
    }
    private static void failuresAndRaces() {
        OfficialSyncState s = off(); s.request(ORCHARD, true, 11); OfficialSyncState.Command c = offer(s, 10, 11, 0);
        check(s.report(10, 12, 3, 1, 12) && !s.busy(12) && s.hint() == null, "another UI already set desired: no setter");
        check(!s.begin(c.id, 10, 13, false, 13), "canceled hint cannot later write");
        s.request(ORCHARD, false, 14); c = offer(s, 10, 14, 1);
        check(!s.begin(c.id, 10, 15, null, 15) && s.snapshot(ORCHARD, 15).value == null && !s.nativeOrchard(), "lost capability before write");
        s.report(10, 16, 3, 0, 16); s.request(ORCHARD, true, 17); c = offer(s, 10, 17, 0);
        check(!s.begin(c.id, 10, 18, true, 18) && !s.busy(18), "changed preflight baseline cancels without writing");
        s.request(ORCHARD, false, 19); c = offer(s, 10, 19, 1); s.begin(c.id, 10, 20, true, 20);
        check(s.finish(c.id, 10, 21, OfficialSyncState.WRITTEN, true, 21), "setter claimed success but native disagreed");
        check(Boolean.TRUE.equals(s.snapshot(ORCHARD, 21).value) && s.snapshot(ORCHARD, 21).status.contains("未获确认"), "failure displays actual, not desired");
        s.request(ORCHARD, false, 22); c = offer(s, 10, 22, 1); s.begin(c.id, 10, 23, true, 23);
        check(s.finish(c.id, 10, 24, OfficialSyncState.REJECTED, null, 24) && s.snapshot(ORCHARD, 24).value == null, "unreadable readback isn't off");
        check(!s.request(ORCHARD, false, 25) && s.hint() == null, "failure never retries");
    }
    private static void expirationAndInstall() {
        OfficialSyncState s = off(); s.request(ORCHARD, true, 11); OfficialSyncState.Command c = offer(s, 10, 11, 0);
        check(!s.begin(c.id, 10, c.deadline, false, c.deadline) && !s.busy(c.deadline), "exact deadline rejects delivery");
        check(s.snapshot(ORCHARD, c.deadline).value == null && s.snapshot(ORCHARD, c.deadline).status.contains("未授权"), "unsent timeout clears writable values");
        s = off(); s.request(ORCHARD, true, 11); c = offer(s, 10, 11, 0); s.begin(c.id, 10, 12, false, 12);
        check(!s.finish(c.id, 10, c.deadline, OfficialSyncState.WRITTEN, true, c.deadline), "late confirmation ignored");
        check(s.snapshot(ORCHARD, c.deadline).status.contains("结果未确认") && !s.request(WELFARE, true, c.deadline), "in-doubt timeout requires a fresh sweep even for another key");
        check(!s.report(10, 13, 3, 1, c.deadline + 1) && s.snapshot(ORCHARD, c.deadline + 1).value == null, "pre-timeout read cannot resurrect an in-doubt value");
        s = off(); check(s.snapshot(ORCHARD, 10 + OfficialSyncState.FRESH_MS).value == null, "value expires on monotonic boundary");
        check(!s.request(ORCHARD, true, 10 + OfficialSyncState.FRESH_MS), "stale click is never queued for a future host");
        s = off(); s.request(ORCHARD, true, 11); c = offer(s, 10, 11, 0);
        check(s.report(12, 12, 3, 0, 12) && s.hint() == null && !s.busy(12), "fresh process does not inherit command");
        check(!s.report(10, 13, 3, 1, 13) && !s.begin(c.id, 10, 13, false, 13), "old process cannot restore its session");
        s.request(ORCHARD, true, 14); c = offer(s, 12, 14, 0);
        check(!s.peer(B, A) && !s.nativeOrchard() && s.snapshot(ORCHARD, 15).value == null, "local package update invalidates capability and request");
        check(s.snapshot(ORCHARD, 15).status.contains("版本") && !s.busy(15) && !s.begin(c.id, 12, 15, false, 15), "updated build requires new verified read");
        check(!s.peer(null, B) && s.snapshot(ORCHARD, 16).status.contains("安装"), "missing package handled without stale state");
        s = installed(); check(s.hint() == null && !s.begin(c.id, 12, 17, false, 17), "new module process cannot replay any old request");
    }
    private static void finalWriteGate() {
        check(OfficialSyncState.mayApply(ORCHARD, 0, 1, false, 100, 101), "fresh confirmed native baseline may be changed");
        check(!OfficialSyncState.mayApply(ORCHARD, 0, 1, false, 101, 101), "permission expired during main-looper handoff");
        check(!OfficialSyncState.mayApply(ORCHARD, 0, 1, null, 100, 101), "unknown final read cannot write false");
        check(!OfficialSyncState.mayApply(ORCHARD, 0, 1, true, 100, 101), "native UI changed after grant");
        check(!OfficialSyncState.mayApply("unknown", 0, 1, false, 100, 101), "no unlisted key can reach setter");
        check(!OfficialSyncState.mayApply(ORCHARD, 0, 0, false, 100, 101), "never execute a same-value setter");
        check(!OfficialSyncState.mayApply(ORCHARD, 0, 1, false, 100, 101 + OfficialSyncState.REQUEST_MS), "no unbounded grant");
    }
    private static void contention() throws InterruptedException {
        final OfficialSyncState s = off();
        final AtomicInteger queued = new AtomicInteger(), grants = new AtomicInteger();
        race(() -> { if (s.request(ORCHARD, true, 11)) queued.incrementAndGet(); });
        check(queued.get() == 1, "exactly one identical click accepted across threads");
        final OfficialSyncState.Command c = offer(s, 10, 11, 0); race(() -> { if (s.begin(c.id, 10, 12, false, 12)) grants.incrementAndGet(); });
        check(grants.get() == 1 && s.hint() == null, "exactly one begin even under binder races");
    }
    private static void race(Runnable work) throws InterruptedException {
        CountDownLatch gate = new CountDownLatch(1); Thread[] workers = new Thread[12];
        for (int i = 0; i < workers.length; i++) { workers[i] = new Thread(() -> {
            try { gate.await(); work.run(); } catch (InterruptedException e) { throw new AssertionError(e); }
        }); workers[i].start(); }
        gate.countDown(); for (Thread worker : workers) worker.join();
    }
    public static void main(String[] args) throws InterruptedException {
        unknownAndReadOnly(); commitAndReadback(); failuresAndRaces(); expirationAndInstall(); finalWriteGate(); contention();
        System.out.println("OfficialSyncState: " + checks + " checks passed (read-only default, single grant, native readback, TTL, restart and concurrent calls)");
    }
}
