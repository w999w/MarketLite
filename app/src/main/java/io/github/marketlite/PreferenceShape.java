package io.github.marketlite;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;

/** Bounded checks on the AndroidX preference *schema*. No values, summaries, titles or user storage. */
final class PreferenceShape {
    private PreferenceShape() {}
    static final int MAX_CHILDREN = 48, MAX_NODES = 128, MAX_DEPTH = 4, MAX_CALLS = 256, MAX_METHODS = 8;
    static final long WINDOW_NS = 2_000_000_000L;

    static Method named(Class<?> type, String name, Class<?> returns, Class<?>... args) {
        try {
            Method m = type.getMethod(name, args);
            return m.getReturnType() == returns && !Modifier.isStatic(m.getModifiers()) ? m : null;
        } catch (NoSuchMethodException absent) { return null; }
    }

    // Look ONLY in the one canonical group class, for exactly public boolean method(Preference).
    // A signature is eligibility to observe, NEVER permission to call. Include wrappers/removers.
    static Method[] candidates(Class<?> group, Class<?> pref) {
        List<Method> found = new ArrayList<>();
        for (Method m : group.getDeclaredMethods()) {
            int mods = m.getModifiers();
            if (!Modifier.isPublic(mods) || Modifier.isStatic(mods) || Modifier.isAbstract(mods)
                    || m.isBridge() || m.isSynthetic() || m.getReturnType() != boolean.class) continue;
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 1 && p[0] == pref) found.add(m);
        }
        return found.size() <= MAX_METHODS ? found.toArray(new Method[0]) : new Method[0];
    }

    static Method directAdd(Class<?> group, Class<?> pref, boolean verifiedOldBuild) {
        Method official = named(group, "addPreference", boolean.class, pref);
        return official != null || !verifiedOldBuild ? official : named(group, "c", boolean.class, pref);
    }

    /** Never invoke a guessed int getter (it could be an order/resource) or a guessed indexed method. */
    static final class Children {
        final Method count, at;
        final Field storage;
        private Children(Method count, Method at, Field storage) { this.count = count; this.at = at; this.storage = storage; }
        static Children resolve(Class<?> group, Class<?> pref) {
            Method count = named(group, "getPreferenceCount", int.class);
            Method at = named(group, "getPreference", pref, int.class);
            if (count != null && at != null) return new Children(count, at, null);
            // R8 may strip both names. Accept only a single final child-list field on PreferenceGroup
            // itself. If a generic signature survives it must explicitly say List<Preference>.
            Field only = null;
            for (Field f : group.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || !Modifier.isFinal(f.getModifiers())
                        || (f.getType() != List.class && f.getType() != ArrayList.class)) continue;
                Type t = f.getGenericType();
                if (t instanceof ParameterizedType) {
                    Type[] arg = ((ParameterizedType)t).getActualTypeArguments();
                    if (arg.length != 1 || arg[0] != pref) continue;
                } else if (t != f.getType()) continue;
                if (only != null) return null;
                only = f;
            }
            if (only == null) return null;
            only.setAccessible(true);
            return new Children(null, null, only);
        }
        Object[] read(Object group) throws ReflectiveOperationException {
            int n;
            if (storage == null) {
                n = (Integer)count.invoke(group);
                if (n < 0 || n > MAX_CHILDREN) return null;
                Object[] children = new Object[n];
                for (int i = 0; i < n; i++) children[i] = at.invoke(group, i);
                return children;
            }
            Object v = storage.get(group);
            // Don't call an unknown collection implementation. Tree.read also checks type, identity,
            // parent and uniqueness for EVERY element before accepting this as child storage.
            if (v == null || v.getClass() != ArrayList.class) return null;
            ArrayList<?> list = (ArrayList<?>)v;
            return list.size() <= MAX_CHILDREN ? list.toArray() : null;
        }
    }

    interface Access {
        boolean preference(Object row);
        boolean group(Object row);
        boolean screen(Object row);
        boolean updateType(Object row);
        Object parent(Object row) throws ReflectiveOperationException;
        String key(Object row) throws ReflectiveOperationException;
        int order(Object row) throws ReflectiveOperationException;
        Object[] children(Object group) throws ReflectiveOperationException;
    }

    enum Problem { TREE, LIMIT, DUPLICATE_KEY, ANCHOR_MISSING, ANCHOR_AMBIGUOUS, FIRST_ORDER }
    static final class Skip extends Exception {
        final Problem problem;
        Skip(Problem problem) { this.problem = problem; }
    }
    static final class Tree {
        final IdentityHashMap<Object, Boolean> members = new IdentityHashMap<>();
        final IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
        Object root, about;
        int firstOrder;
        static Tree read(Access a, Object root, String entryKey) throws ReflectiveOperationException, Skip {
            if (root == null || !a.screen(root) || a.parent(root) != null) throw new Skip(Problem.TREE);
            if (entryKey.equals(a.key(root))) throw new Skip(Problem.DUPLICATE_KEY);
            Tree tree = new Tree();
            tree.root = root;
            tree.members.put(root, true); tree.seen.put(root, true);
            tree.visit(a, root, entryKey, 0, true);
            if (tree.about == null) throw new Skip(Problem.ANCHOR_MISSING);
            return tree;
        }
        private void visit(Access a, Object group, String entryKey, int depth, boolean mainPage) throws ReflectiveOperationException, Skip {
            if (depth >= MAX_DEPTH) throw new Skip(Problem.LIMIT);
            Object[] rows = a.children(group);
            if (rows == null || rows.length > MAX_CHILDREN || seen.size() + rows.length > MAX_NODES) throw new Skip(Problem.LIMIT);
            if (depth == 0 && rows.length >= MAX_CHILDREN) throw new Skip(Problem.LIMIT); // Leave room to verify our addition.
            Object aboutRow = null; int aboutCount = 0, updateCount = 0;
            int min = Integer.MAX_VALUE, max = Integer.MIN_VALUE;
            for (Object child : rows) {
                if (!a.preference(child) || seen.put(child, true) != null || a.parent(child) != group) throw new Skip(Problem.TREE);
                if (mainPage) members.put(child, true);
                String key = a.key(child);
                if (entryKey.equals(key)) throw new Skip(Problem.DUPLICATE_KEY);
                if (depth == 0) { int order = a.order(child); min = Math.min(min, order); max = Math.max(max, order); }
                if (!mainPage || a.group(child)) continue;
                int role = role(key);
                boolean update = role == 2 || a.updateType(child);
                if (role == 1 && update) throw new Skip(Problem.ANCHOR_AMBIGUOUS);
                if (role == 1) { aboutRow = child; aboutCount++; }
                if (update) updateCount++;
            }
            if (depth == 0) {
                // Some AndroidX releases compare orders by subtraction. Avoid either endpoint overflowing.
                if (rows.length == 0 || min == Integer.MIN_VALUE || (long)max - ((long)min - 1) > Integer.MAX_VALUE)
                    throw new Skip(Problem.FIRST_ORDER);
                firstOrder = min - 1;
            }
            if (aboutCount != 0 && updateCount != 0) {
                if (about != null || aboutCount != 1 || updateCount != 1) throw new Skip(Problem.ANCHOR_AMBIGUOUS);
                about = aboutRow;
            }
            // A nested screen is a different page. Check only for a potential key collision there, within
            // the same total schema budget; it supplies neither anchors nor action witnesses.
            for (Object child : rows) if (a.group(child)) visit(a, child, entryKey, depth + 1, mainPage && !a.screen(child));
        }
    }

    // Match whole structural key/class tokens, never localized text or raw substrings such as "auto_update".
    // Remove only conventional schema prefixes/suffixes, then require one of these small phrase families.
    static int role(String key) {
        if (key == null || key.length() == 0 || key.length() > 96) return 0;
        StringBuilder words = new StringBuilder(), token = new StringBuilder();
        for (int i = 0; i <= key.length(); i++) {
            char c = i == key.length() ? '_' : key.charAt(i);
            boolean upper = c >= 'A' && c <= 'Z', lower = c >= 'a' && c <= 'z';
            if (!upper && !lower && c != '_' && c != '.' && c != '-') return 0;
            if ((!upper && !lower) || (upper && i > 0 && key.charAt(i - 1) >= 'a' && key.charAt(i - 1) <= 'z')) {
                if (token.length() > 0) {
                    String w = token.toString().toLowerCase(Locale.ROOT); token.setLength(0);
                    switch (w) {
                        case "pref": case "preference": case "key": case "settings": case "setting": case "row": case "item":
                        case "mi": case "xiaomi": case "market": case "store": case "app": case "application": break;
                        default: if (words.length() != 0) words.append(' '); words.append(w);
                    }
                }
            }
            if (upper || lower) token.append(c);
        }
        switch (words.toString()) {
            case "about": return 1;
            case "check update": case "check updates": case "check for update": case "check for updates":
            case "update check": case "check upgrade": case "check version": case "version check": return 2;
            default: return 0;
        }
    }

    /** Per onCreatePreferences invocation only. All inputs come from passive hooks on host-originating calls. */
    static final class Evidence {
        final long start;
        int calls, inspectedChildren;
        boolean invalid, ambiguous, destructive;
        final List<Witness> attached = new ArrayList<>();
        Evidence(long start) { this.start = start; }
        boolean open(long now) {
            if (now - start < 0 || now - start > WINDOW_NS) invalid = true;
            return !invalid;
        }
        boolean begin(long now) {
            if (++calls > MAX_CALLS) invalid = true;
            return open(now);
        }
        boolean budget(Object[] rows) {
            if (rows == null || rows.length > MAX_CHILDREN || (inspectedChildren += rows.length) > 2048) invalid = true;
            return !invalid;
        }
        void finish(Method method, Object group, Object child, String beforeKey, String afterKey,
                    Object beforeParent, Object afterParent, boolean success, Object[] before, Object[] after) {
            if (!invalid && success && beforeParent == null && afterParent == group && group != null && child != null
                    && java.util.Objects.equals(beforeKey, afterKey)) {
                attached.add(new Witness(method, group, child, beforeKey, insertionOnly(before, after, child), before.length != 0));
            }
        }
        private static boolean insertionOnly(Object[] before, Object[] after, Object child) {
            if (after.length != before.length + 1) return false;
            int j = 0, inserted = 0;
            for (Object node : after) {
                if (node == child) inserted++;
                else if (j == before.length || node != before[j++]) return false;
            }
            return inserted == 1 && j == before.length;
        }
        Method unique(Access a, Tree tree) throws ReflectiveOperationException {
            if (invalid) return null;
            Method only = null;
            String firstKey = null; boolean distinctKeys = false;
            boolean rootCall = false, nonemptyGroup = false;
            for (Witness w : attached) {
                if (!tree.members.containsKey(w.group) || (w.group != tree.root && a.screen(w.group))) continue;
                if (!w.preserves) { destructive = true; return null; } // Could be a replace/reorder, not an insertion.
                if (only != null && !only.equals(w.method)) { ambiguous = true; return null; } // Includes nested adding wrappers.
                only = w.method;
                if (!tree.members.containsKey(w.child) || a.parent(w.child) != w.group || !java.util.Objects.equals(w.key, a.key(w.child))) continue;
                rootCall |= w.group == tree.root; // Do not infer a root operation solely from a category.
                nonemptyGroup |= w.nonempty;
                if (w.key != null && !w.key.isEmpty()) {
                    if (firstKey == null) firstKey = w.key; else distinctKeys |= !firstKey.equals(w.key);
                }
            }
            return rootCall && nonemptyGroup && distinctKeys ? only : null;
        }
    }
    private static final class Witness {
        final Method method;
        final Object group, child;
        final String key;
        final boolean preserves, nonempty;
        Witness(Method method, Object group, Object child, String key, boolean preserves, boolean nonempty) {
            this.method = method; this.group = group; this.child = child; this.key = key;
            this.preserves = preserves; this.nonempty = nonempty;
        }
    }
}