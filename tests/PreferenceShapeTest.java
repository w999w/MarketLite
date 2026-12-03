package io.github.marketlite;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class PreferenceShapeTest {
    static final String OWN = "module-own-key";
    static int count;
    static void check(boolean ok) { count++; if (!ok) throw new AssertionError("condition " + count); }
    static class Pref {
        final String key; Group parent; int order;
        Pref(String key) { this.key = key; }
    }
    static final class CheckVersionRow extends Pref { CheckVersionRow(String key) { super(key); } }
    static class Group extends Pref {
        final List<Pref> children = new ArrayList<>(); int wrongCalls;
        Group(String key) { super(key); }
        public boolean z(Pref child) {
            if (child.parent != null) return false;
            int i = 0; while (i < children.size() && children.get(i).order <= child.order) i++;
            children.add(i, child); child.parent = this; return true;
        }
        public boolean c(Pref child) { wrongCalls++; return children.remove(child); } // Deliberately not the old build's c!
        public boolean w(Pref child) { wrongCalls++; return z(child); }
        public boolean predicate(Pref child) { wrongCalls++; return child != null; }
        public void ignore(Pref child) { throw new AssertionError(); }
        public static boolean ignoreStatic(Pref child) { throw new AssertionError(); }
        private boolean ignorePrivate(Pref child) { throw new AssertionError(); }
        public boolean ignoreParameter(Object child) { throw new AssertionError(); }
    }
    static final class Screen extends Group { Screen() { super(null); } }
    static class Named extends Group {
        Named() { super(null); }
        public boolean addPreference(Pref p) { return z(p); }
        public int getPreferenceCount() { return children.size(); }
        public Pref getPreference(int i) { return children.get(i); }
    }
    static class TwoLists { final List<Pref> a = new ArrayList<>(), b = new ArrayList<>(); }
    static class WrongList { final List<String> schema = new ArrayList<>(); }
    static class ForeignList { final List<Pref> schema = new java.util.LinkedList<>(); }
    static class Crowded {
        public boolean a(Pref p){return false;} public boolean b(Pref p){return false;} public boolean c(Pref p){return false;}
        public boolean d(Pref p){return false;} public boolean e(Pref p){return false;} public boolean f(Pref p){return false;}
        public boolean g(Pref p){return false;} public boolean h(Pref p){return false;} public boolean i(Pref p){return false;}
    }
    static final PreferenceShape.Access A = new PreferenceShape.Access() {
        public boolean preference(Object o) { return o instanceof Pref; }
        public boolean group(Object o) { return o instanceof Group; }
        public boolean screen(Object o) { return o instanceof Screen; }
        public boolean updateType(Object o) { return o instanceof CheckVersionRow; }
        public Object parent(Object o) { return ((Pref)o).parent; }
        public String key(Object o) { return ((Pref)o).key; }
        public int order(Object o) { return ((Pref)o).order; }
        public Object[] children(Object o) { return ((Group)o).children.toArray(); }
    };
    static final Method ADD, WRAPPER;
    static { try { ADD = Group.class.getMethod("z", Pref.class); WRAPPER = Group.class.getMethod("w", Pref.class); }
             catch (Exception e) { throw new AssertionError(e); } }
    // Simulate the host building its own settings XML. Discovery observes those calls, never calls a candidate.
    static void attach(PreferenceShape.Evidence e, Group group, Pref child, Method method) {
        Object[] before = AChildren(group); Object parent = child.parent;
        boolean result = group.z(child);
        e.finish(method, group, child, child.key, child.key, parent, child.parent, result, before, AChildren(group));
    }
    static Object[] AChildren(Group group) { return group.children.toArray(); }
    static final class Fixture {
        final Screen root = new Screen(); final Group outer = new Group(null), section = new Group("renamed_container");
        final Pref about = new Pref("settings.aboutAppStore"), update = new Pref("market_checkForUpdates_item");
        final PreferenceShape.Evidence ev = new PreferenceShape.Evidence(0);
        Fixture() {
            outer.order = -8;
            attach(ev, root, outer, ADD); attach(ev, outer, section, ADD);
            attach(ev, section, about, ADD); attach(ev, section, update, ADD);
        }
        PreferenceShape.Tree tree() throws Exception { return PreferenceShape.Tree.read(A, root, OWN); }
    }
    static void reject(Screen root, PreferenceShape.Problem expected) throws Exception {
        try { PreferenceShape.Tree.read(A, root, OWN); throw new AssertionError("accepted " + expected); }
        catch (PreferenceShape.Skip e) { check(e.problem == expected); }
    }
    static void eligibility() throws Exception {
        check(PreferenceShape.directAdd(Group.class, Pref.class, false) == null);
        check(PreferenceShape.directAdd(Group.class, Pref.class, true).getName().equals("c"));
        for (boolean known : new boolean[]{true, false}) check(PreferenceShape.directAdd(Named.class, Pref.class, known).getName().equals("addPreference"));
        Method[] m = PreferenceShape.candidates(Group.class, Pref.class);
        check(m.length == 4 && Arrays.asList(m).contains(ADD) && Arrays.asList(m).contains(WRAPPER));
        check(PreferenceShape.candidates(Crowded.class, Pref.class).length == 0);
        Group g = new Group(null); Pref row = new Pref("row"); g.z(row);
        PreferenceShape.Children fallback = PreferenceShape.Children.resolve(Group.class, Pref.class);
        check(fallback.storage != null && fallback.read(g)[0] == row);
        Named n = new Named(); n.z(new Pref(null));
        PreferenceShape.Children named = PreferenceShape.Children.resolve(Named.class, Pref.class);
        check(named.storage == null && named.read(n)[0] == n.children.get(0));
        check(PreferenceShape.Children.resolve(TwoLists.class, Pref.class) == null);
        check(PreferenceShape.Children.resolve(WrongList.class, Pref.class) == null);
        check(PreferenceShape.Children.resolve(ForeignList.class, Pref.class).read(new ForeignList()) == null);
    }
    static void schemas() throws Exception {
        check(PreferenceShape.role("pref_key_about") == 1 && PreferenceShape.role("pref_key_check_update") == 2);
        check(PreferenceShape.role("CheckUpdatePreference") == 2 && PreferenceShape.role("settings.checkForUpdates") == 2);
        for (String s : new String[]{"auto_update", "check_update_wifi", "aboutMe", "notabout", "user@example.com", "about_device", null}) check(PreferenceShape.role(s) == 0);
        Fixture f = new Fixture(); PreferenceShape.Tree t = f.tree();
        check(t.about == f.about && t.firstOrder == -9 && t.members.containsKey(f.section));
        Group second = new Group(null); second.z(new Pref("about")); second.z(new CheckVersionRow("renamed")); f.root.z(second);
        reject(f.root, PreferenceShape.Problem.ANCHOR_AMBIGUOUS);
        f = new Fixture(); f.section.z(new Pref("prefKeyAbout")); reject(f.root, PreferenceShape.Problem.ANCHOR_AMBIGUOUS);
        f = new Fixture(); f.root.z(new Pref(OWN)); reject(f.root, PreferenceShape.Problem.DUPLICATE_KEY);
        f = new Fixture(); f.about.parent = f.root; reject(f.root, PreferenceShape.Problem.TREE);
        f = new Fixture(); f.section.children.add(f.about); reject(f.root, PreferenceShape.Problem.TREE);
        f = new Fixture(); f.outer.order = Integer.MIN_VALUE; reject(f.root, PreferenceShape.Problem.FIRST_ORDER);
        f = new Fixture(); Pref last = new Pref("last"); last.order = Integer.MAX_VALUE; f.root.z(last); reject(f.root, PreferenceShape.Problem.FIRST_ORDER);
        f = new Fixture(); for (int i = 0; i < PreferenceShape.MAX_CHILDREN; i++) f.root.z(new Pref(null)); reject(f.root, PreferenceShape.Problem.LIMIT);
        Screen flat = new Screen(); flat.z(new Pref("market_about")); flat.z(new CheckVersionRow("opaque"));
        check(PreferenceShape.Tree.read(A, flat, OWN).about == flat.children.get(0));
        Screen root = new Screen(); root.z(flat); reject(root, PreferenceShape.Problem.ANCHOR_MISSING); // Other destination, not the main screen.
        f = new Fixture(); Screen childScreen = new Screen(); Pref hidden = new Pref("detail"); childScreen.z(hidden); f.root.z(childScreen);
        check(!f.tree().members.containsKey(hidden));
        childScreen.z(new Pref(OWN)); reject(f.root, PreferenceShape.Problem.DUPLICATE_KEY);
        f = new Fixture(); Group nested = new Group(null); f.section.z(nested); nested.z(new Group(null)); reject(f.root, PreferenceShape.Problem.LIMIT);
    }
    static void observation() throws Exception {
        Fixture f = new Fixture(); PreferenceShape.Tree t = f.tree();
        Method selected = f.ev.unique(A, t); check(ADD.equals(selected));
        // The resolver did not invoke the differently named removal/wrapper/predicate. Add exactly once at the root.
        check(f.root.wrongCalls == 0 && f.outer.wrongCalls == 0 && f.section.wrongCalls == 0);
        Object originalTop = f.root.children.get(0); Pref row = new Pref(OWN); row.order = t.firstOrder;
        check(Boolean.TRUE.equals(selected.invoke(f.root, row)) && f.root.children.get(0) == row && row.parent == f.root);
        check(f.root.children.get(1) == originalTop && f.section.children.get(0) == f.about && f.section.children.get(1) == f.update);
        reject(f.root, PreferenceShape.Problem.DUPLICATE_KEY);
        f = new Fixture();
        f.ev.finish(WRAPPER, f.section, f.update, f.update.key, f.update.key, null, f.section, true, new Object[]{f.about}, new Object[]{f.about,f.update});
        check(f.ev.unique(A, f.tree()) == null && f.ev.ambiguous);
        f = new Fixture();
        f.ev.finish(ADD, f.section, f.update, f.update.key, f.update.key, null, f.section, true, new Object[]{f.about}, new Object[]{f.update});
        check(f.ev.unique(A, f.tree()) == null && f.ev.destructive); // A replacement is not an add.
        f = new Fixture(); PreferenceShape.Evidence e = new PreferenceShape.Evidence(0);
        Group elsewhere = new Group(null); attach(e, elsewhere, new Pref("about"), WRAPPER);
        e.finish(ADD, f.root, f.outer, null, null, null, f.root, true, new Object[0], new Object[]{f.outer});
        e.finish(ADD, f.section, f.about, f.about.key, f.about.key, null, f.section, true, new Object[0], new Object[]{f.about});
        check(e.unique(A, f.tree()) == null); // One keyed witness does not prove the role.
        for (int i = 0; i < 3; i++) {
            boolean ok = i != 0; String key = i == 1 ? "changed" : f.update.key; Group prior = i == 2 ? f.section : null;
            e.finish(ADD, f.section, f.update, f.update.key, key, prior, f.section, ok, new Object[]{f.about}, new Object[]{f.about,f.update});
        }
        e.finish(ADD, f.section, f.update, f.update.key, f.update.key, null, null, true, new Object[]{f.about}, new Object[]{f.about,f.update});
        check(e.unique(A, f.tree()) == null); // Failure, changed key, already attached, or no parent transition.
        e.finish(ADD, f.section, f.update, f.update.key, f.update.key, null, f.section, true, new Object[]{f.about}, new Object[]{f.about,f.update});
        check(ADD.equals(e.unique(A, f.tree()))); // Unrelated tree ignored.
        t = f.tree(); Group detached = new Group(null); f.update.parent = detached;
        check(e.unique(A, t) == null); // A stale reference is not screen membership.
        f = new Fixture(); Pref transientRow = new Pref("transient"); attach(f.ev, f.section, transientRow, WRAPPER);
        f.section.children.remove(transientRow); transientRow.parent = null;
        check(f.ev.unique(A, f.tree()) == null && f.ev.ambiguous); // A second real inserter does not vanish when its row is removed.
        f = new Fixture(); e = new PreferenceShape.Evidence(0);
        e.finish(ADD, f.section, f.about, f.about.key, f.about.key, null, f.section, true, new Object[0], new Object[]{f.about});
        e.finish(ADD, f.section, f.update, f.update.key, f.update.key, null, f.section, true, new Object[]{f.about}, AChildren(f.section));
        check(e.unique(A, f.tree()) == null); // A category-only method is not proved at the root.
        check(f.ev.begin(1)); check(!f.ev.open(PreferenceShape.WINDOW_NS + 1) && f.ev.unique(A, f.tree()) == null);
        e = new PreferenceShape.Evidence(0); for (int i = 0; i < PreferenceShape.MAX_CALLS; i++) e.begin(1); check(!e.begin(1));
        e = new PreferenceShape.Evidence(0); for (int i = 0; i < 64; i++) e.budget(new Object[48]); check(!e.open(1));
    }
    public static void main(String[] args) throws Exception {
        eligibility(); schemas(); observation();
        System.out.println("PreferenceShape: " + count + " checks passed; official/legacy/observed paths, schema, ordering and abstention");
    }
}