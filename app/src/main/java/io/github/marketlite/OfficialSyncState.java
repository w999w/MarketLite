package io.github.marketlite;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/** Module-process-only state. No disk queue: a process death can discard a click, never replay one. */
final class OfficialSyncState {
    // Wire ABI: append only. A supported bit is set only for a non-null native Boolean.
    static final List<String> KEYS = Collections.unmodifiableList(Arrays.asList("orchard", "welfare",
            "campaign", "recent_mini", "lottery", "video", "mini_service", "software_quick", "software_global"));
    static final int MASK = (1 << KEYS.size()) - 1;
    static final long FRESH_MS = 90_000, REQUEST_MS = 12_000, REFRESH_MS = 10_000;
    static final int SKIPPED = 0, REJECTED = 1, WRITTEN = 2;
    private static final String NEVER = "尚未收到商店的官方设置。请确认模块已启用、商店已加入作用域；更新系统或应用后请重新打开商店。";
    private static final String UPDATED = "商店或模块版本已变化；请重新打开商店并刷新，旧请求不会重放。";
    private static final String MISSING = "无法核实已安装的应用商店和模块。请检查安装状态，更新系统后重新打开商店。";
    private static final String STALE = "上次官方读数已过期，请刷新或重新打开商店。";
    private static final String NO_REPLY = "商店未响应读取。请打开商店并检查模块是否已启用、作用域是否包含应用商店。";
    private static final String WAITING = "等待读取官方设置；若商店尚未运行，请先打开商店。";
    private static final String UNSUPPORTED = "此构建未能安全读取该官方开关，未提供开关。";

    static final class View {
        final Boolean value;
        final boolean pending;
        final String status;
        View(Boolean value, boolean pending, String status) {
            this.value = value; this.pending = pending; this.status = status;
        }
    }

    /** Hints are not permission to write. Only a successful, non-repeatable begin() grants that permission. */
    static final class Command {
        final String id = UUID.randomUUID().toString();
        final long epoch, created, deadline;
        final String key;
        final boolean expected, desired;
        Command(long epoch, long now, String key, boolean expected, boolean desired) {
            this.epoch = epoch; this.created = now; this.deadline = now + REQUEST_MS;
            this.key = key; this.expected = expected; this.desired = desired;
        }
    }

    private String install, reason = NEVER;
    private long epoch, lastSample = -1, fullAt = -1, refreshUntil = -1, readNotBefore;
    private int known, on;
    // A stale read is never writable. Keep only capability ownership until a real null/new install;
    // this prevents an old local hide flag from fighting the native UI while a refresh times out.
    private boolean nativeOrchard;
    private final String[] notes = new String[KEYS.size()];
    private Command command;
    private boolean offered, issued;

    static boolean allowed(String key) { return KEYS.contains(key); }
    static boolean validMask(int known, int on) {
        return (known & ~MASK) == 0 && (on & ~known) == 0;
    }
    static boolean live(long now, long deadline) { return now >= 0 && now < deadline; }
    // This check runs on the host looper, after handoff and immediately before the native setter.
    static boolean mayApply(String key, int expected, int desired, Boolean actual, long now, long deadline) {
        return allowed(key) && actual != null && expected == (actual.booleanValue() ? 1 : 0)
                && desired == 1 - expected && live(now, deadline) && deadline - now <= REQUEST_MS;
    }
    private static boolean recent(long at, long now) {
        return at >= 0 && at <= now && now - at < FRESH_MS;
    }
    private Boolean value(int index) {
        int bit = 1 << index;
        return (known & bit) == 0 ? null : Boolean.valueOf((on & bit) != 0);
    }
    private void put(int index, Boolean value) {
        int bit = 1 << index;
        if (value == null) known &= ~bit; else known |= bit;
        if (Boolean.TRUE.equals(value)) on |= bit; else on &= ~bit;
        if (index == 0) nativeOrchard = value != null;
    }
    private void clearReads(String why) {
        known = on = 0; fullAt = refreshUntil = -1;
        Arrays.fill(notes, null); reason = why;
    }
    private void clearCommand() { command = null; offered = issued = false; }

    synchronized void expire(long now) {
        if (command != null && !live(now, command.deadline)) {
            readNotBefore = Math.max(readNotBefore, command.deadline);
            clearReads(issued ? "写后回读超时，结果未确认。请重新读取；不会自动重试。"
                    : "修改请求已超时，未授权写入。请打开商店，刷新后再操作。");
            clearCommand();
        } else if (refreshUntil >= 0 && !live(now, refreshUntil)) {
            // Do not discard the sole write grant before its own deadline.
            if (command == null) {
                readNotBefore = Math.max(readNotBefore, refreshUntil);
                clearReads(NO_REPLY);
            } else refreshUntil = -1;
        } else if (fullAt >= 0 && !recent(fullAt, now)) {
            long waiting = refreshUntil;
            clearReads(STALE); refreshUntil = waiting;
        }
    }
    synchronized long nextDeadline() {
        long next = Long.MAX_VALUE;
        if (command != null) next = command.deadline;
        if (refreshUntil >= 0) next = Math.min(next, refreshUntil);
        if (fullAt >= 0) next = Math.min(next, fullAt + FRESH_MS);
        return next;
    }
    synchronized boolean nativeOrchard() { return nativeOrchard; }
    synchronized Boolean orchardRemoval(long now) {
        Boolean actual = snapshot("orchard", now).value;
        return actual == null ? null : Boolean.valueOf(!actual);
    }
    synchronized boolean busy(long now) { expire(now); return command != null; }
    synchronized boolean refresh(long now) {
        expire(now);
        if (refreshUntil >= 0) return false; // duplicate UI wakes do not extend a timeout
        refreshUntil = now + REFRESH_MS;
        return true;
    }

    /** Local PackageManager stamp, NOT a version supplied by the peer. */
    synchronized void installed(String current) {
        if (current == null || (install != null && !install.equals(current))) {
            clearCommand(); clearReads(current == null ? MISSING : UPDATED); nativeOrchard = false;
        }
        install = current;
    }
    synchronized boolean peer(String current, String fromHost) {
        installed(current);
        if (current == null) return false;
        if (!current.equals(fromHost)) {
            if (fullAt < 0) { reason = UPDATED; refreshUntil = -1; }
            return false;
        }
        return true;
    }

    /** Only called locally from an explicit UI click. Never called by a report, timer or refresh. */
    synchronized boolean request(String key, boolean desired, long now) {
        expire(now);
        int index = KEYS.indexOf(key);
        if (index < 0 || command != null || install == null || fullAt < 0) return false;
        Boolean actual = value(index);
        if (actual == null || actual.booleanValue() == desired) return false;
        notes[index] = null;
        command = new Command(epoch, now, key, actual, desired);
        return true;
    }

    /** Accept a complete, in-order sweep from this install. An absent capability invalidates the old value. */
    synchronized boolean report(long hostEpoch, long sampled, int supported, int visible, long now) {
        expire(now);
        if (install == null || !validMask(supported, visible) || !recent(sampled, now) || sampled < readNotBefore
                || hostEpoch <= 0 || hostEpoch < epoch || (epoch == hostEpoch && sampled < lastSample)) return false;
        Command previous = command;
        if (epoch != hostEpoch) { clearCommand(); Arrays.fill(notes, null); }
        // An externally changed official value supersedes any older per-key completion message.
        int changed = (known ^ supported) | (on ^ visible);
        for (int i = 0; i < notes.length; i++) if ((changed & (1 << i)) != 0) notes[i] = null;
        epoch = hostEpoch; fullAt = lastSample = sampled; known = supported; on = visible;
        nativeOrchard = (known & 1) != 0; reason = null;
        if (refreshUntil >= 0 && sampled >= refreshUntil - REFRESH_MS) refreshUntil = -1;
        if (previous != null && previous.epoch != epoch) {
            notes[KEYS.indexOf(previous.key)] = "商店进程已重启，旧请求已丢弃；本次只读取实际状态。";
        } else if (command != null && !issued && sampled >= command.created) {
            int index = KEYS.indexOf(command.key);
            Boolean actual = value(index);
            if (actual == null || actual.booleanValue() == command.desired) {
                notes[index] = actual == null ? "商店不再报告该开关，没有写入。" : "商店已是目标状态，无需写入。";
                clearCommand();
            } else offered = true;
        }
        return true;
    }
    synchronized Command hint() { return offered && !issued ? command : null; }

    private boolean matches(String id, long hostEpoch, long sampled, long now) {
        return offered && command != null && command.epoch == hostEpoch && command.id.equals(id)
                && sampled >= command.created && sampled >= lastSample && sampled <= now && live(now, command.deadline);
    }
    /** Host re-read this one key after receiving the hint. Consume the grant BEFORE replying. */
    synchronized boolean begin(String id, long hostEpoch, long sampled, Boolean actual, long now) {
        expire(now);
        if (issued || !matches(id, hostEpoch, sampled, now)) return false;
        int index = KEYS.indexOf(command.key);
        put(index, actual); lastSample = sampled;
        if (actual == null || command.expected != actual.booleanValue()) {
            notes[index] = actual == null ? "写入前无法确认官方值，未写入。" : "官方值已改变，未重复写入。";
            clearCommand(); return false;
        }
        issued = true; return true;
    }
    /** Only a matching one-shot grant can be acknowledged. Never infer the actual value from desired. */
    synchronized boolean finish(String id, long hostEpoch, long sampled, int result, Boolean readback, long now) {
        expire(now);
        if (!issued || result < SKIPPED || result > WRITTEN || !matches(id, hostEpoch, sampled, now)) return false;
        int index = KEYS.indexOf(command.key);
        put(index, readback); lastSample = sampled;
        if (readback == null) notes[index] = "无法读回官方值，结果未确认。请刷新；不会自动重试。";
        else if (result == WRITTEN && readback.booleanValue() == command.desired) notes[index] = "已写入，并已从商店读回确认。";
        else if (result == SKIPPED) notes[index] = "未执行写入；显示商店重新读回的实际值。";
        else notes[index] = "修改未获确认；显示商店读回的实际值。";
        clearCommand(); return true;
    }
    synchronized View snapshot(String key, long now) {
        expire(now);
        int index = KEYS.indexOf(key);
        if (index < 0) return new View(null, false, UNSUPPORTED);
        Boolean actual = value(index);
        if (command != null && command.key.equals(key)) return new View(actual, true,
                issued ? "已授权单次修改，等待商店写后回读。" : "已请求修改，等待商店核对实际值。");
        if (notes[index] != null) return new View(actual, false, notes[index]);
        if (refreshUntil >= 0) return new View(actual, false, WAITING);
        if (fullAt < 0) return new View(null, false, reason == null ? STALE : reason);
        return new View(actual, false, actual == null ? UNSUPPORTED : "已从商店读取官方值。");
    }
}
