package io.github.marketlite;

import java.lang.ref.Reference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** No Android or hook framework needed. Traps detect accidental overload, static or lookalike calls. */
public final class ViewAccessTest {
    private static int checks, traps;
    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
        checks++;
    }

    public static class Widget {}
    public static class Pager {
        int position = 2, calls;
        boolean animated = true;
        public int getCurrentItem() { return position; }
        public void setCurrentItem(int pos, boolean smooth) { calls++; position = pos; animated = smooth; }
        public void setCurrentItem(Integer pos, Boolean smooth) { traps++; }
    }
    public static final class NativePager extends Pager {}
    public static class Tabs {
        private final NativePager pager = new NativePager();
        private int currentPosition = 1, tabCount = 5;
        private float currentPositionOffset = .25f;
        Widget tab = new Widget();
        public Widget getTabViewAt(int index) { return index == currentPosition ? tab : null; }
        public Widget getTabViewAt(Integer index) { traps++; return null; }
    }
    public static final class ChildTabs extends Tabs { private int tabCount = 99; }
    public static class IncompatibleTabs {
        private Object pager;
        private long currentPosition = 1;
        private static int tabCount = 8;
        private double currentPositionOffset = .5;
        public Widget getTabViewAt(Integer index) { traps++; return null; }
    }
    public static class IncompatiblePager {
        public Integer getCurrentItem() { traps++; return 1; }
        public void setCurrentItem(Integer pos, Boolean smooth) { traps++; }
    }
    private static void pager() {
        ViewAccess.Pager p = new ViewAccess.Pager(Tabs.class, Widget.class, NativePager.class, Pager.class);
        ChildTabs tabs = new ChildTabs();
        NativePager page = ((Tabs) tabs).pager;
        check(p.nativePager(tabs) == page, "read inherited host container's declared pager");
        check(p.count(tabs) == 5 && p.position(tabs) == 1 && p.offset(tabs) == .25f, "exact primitive fields, ignore shadows");
        check(p.tab(tabs, 1) == tabs.tab && p.tab(tabs, 2) == null, "getTabViewAt(int) only");
        check(p.currentItem(page) == 2, "read inherited current item");
        check(p.selectWithoutAnimation(page, 4) && page.calls == 1 && page.position == 4 && !page.animated, "setCurrentItem(int,boolean) once");
        check(p.currentItem(tabs) < 0 && !p.selectWithoutAnimation(tabs, 4), "wrong receiver has no effect");
        ViewAccess.Pager bad = new ViewAccess.Pager(IncompatibleTabs.class, Widget.class, NativePager.class, IncompatiblePager.class);
        IncompatibleTabs wrong = new IncompatibleTabs(); IncompatiblePager other = new IncompatiblePager();
        check(bad.nativePager(wrong) == null && bad.count(wrong) < 0, "wrong reference type and static field rejected");
        check(bad.position(wrong) < 0 && Float.isNaN(bad.offset(wrong)), "width-convertible numeric fields rejected");
        check(bad.tab(wrong, 1) == null && bad.currentItem(other) < 0 && !bad.selectWithoutAnimation(other, 1), "boxing is not a signature");
    }

    public static class ListSource {
        List<?> rows = Collections.singletonList("native");
        public List<?> getData() { return rows; }
    }
    public static class Adapter extends ListSource {
        public void setDataList(List<?> items) { rows = items; }
        public void setDataList(ArrayList<?> items) { traps++; }
    }
    public static class BrokenAdapter extends Adapter {
        public void setDataList(List<?> items) { throw new IllegalStateException("host fixture"); }
    }
    public static class MutatorWithoutSignature extends ListSource {
        public static void setDataList(List<?> items) { traps++; }
    }
    public static class Grid { private final Adapter adapter = new Adapter(); }
    public static class BrokenGrid { private final MutatorWithoutSignature adapter = new MutatorWithoutSignature(); }
    public static class Bean { public String getName() { return "known"; } }
    public static class Lookalike { public String getName() { traps++; return "not a menu"; } }
    public static class StaticBean { public static String getName() { traps++; return null; } }
    public static class ChangedBean { public CharSequence getName() { traps++; return null; } }
    private static void mine() {
        ViewAccess.Mine m = new ViewAccess.Mine(Grid.class, Adapter.class, Bean.class, StaticBean.class, ChangedBean.class);
        Grid grid = new Grid(); List<?> nativeRows = grid.adapter.rows;
        check(m.adapter(grid) == grid.adapter && m.data(grid.adapter) == nativeRows, "exact adapter field and inherited List getter");
        ArrayList<String> filtered = new ArrayList<>(); filtered.add("visible");
        check(m.replace(grid.adapter, filtered) && m.data(grid.adapter) == filtered, "setDataList(List), not runtime ArrayList overload");
        check(m.replace(grid.adapter, nativeRows) && m.data(grid.adapter) == nativeRows, "original list can be restored");
        check("known".equals(m.name(new Bean())), "allowlisted menu model");
        check(m.name(new Lookalike()) == null && m.name(new Bean(){}) == null && m.name(null) == null, "lookalike or unverified subclass isn't read");
        check(m.name(new StaticBean()) == null && m.name(new ChangedBean()) == null, "static and wrong-result getters aren't invoked");
        check(m.data(new ListSource()) == null && m.adapter(new Object()) == null, "wrong adapter or grid rejected");
        BrokenAdapter throwing = new BrokenAdapter(); List<?> before = throwing.rows;
        check(!m.replace(throwing, filtered) && before == throwing.rows, "throwing setter not reported as applied");
        ViewAccess.Mine bad = new ViewAccess.Mine(BrokenGrid.class, MutatorWithoutSignature.class);
        BrokenGrid broken = new BrokenGrid();
        check(bad.adapter(broken) == null && !bad.replace(broken.adapter, filtered), "without exact instance setter, leave grid alone");
        ViewAccess absent = new ViewAccess(new ClassLoader(null) {}, Widget.class);
        check(absent.pager.nativePager(grid) == null && absent.mine.adapter(grid) == null, "missing host types are nonfatal");
    }

    public static class UntrustedIdentity {
        @Override public int hashCode() { throw new AssertionError("host hashCode called"); }
        @Override public boolean equals(Object obj) { throw new AssertionError("host equals called"); }
    }
    private static void marks() throws ReflectiveOperationException {
        Object a = new UntrustedIdentity(), b = new UntrustedIdentity();
        ViewAccess.Mark one = ViewAccess.Mark.ACTIVITY_DECOR, two = ViewAccess.Mark.SEARCH_GUIDE;
        check(!ViewAccess.marked(a, one), "default unmarked");
        ViewAccess.mark(a, one, true); ViewAccess.mark(a, two, true); ViewAccess.mark(b, two, true);
        check(ViewAccess.marked(a, one) && ViewAccess.marked(a, two) && !ViewAccess.marked(b, one), "identity and flags isolated");
        ViewAccess.mark(a, two, false); ViewAccess.mark(a, two, false);
        check(ViewAccess.marked(a, one) && !ViewAccess.marked(a, two) && ViewAccess.marked(b, two), "clearing is local and idempotent");
        ViewAccess.mark(null, one, true); check(!ViewAccess.marked(null, one), "null receiver ignored");
        // Drive the real queue deterministically. Don't make the test depend on System.gc or sleeps.
        Field table = ViewAccess.class.getDeclaredField("marks"); table.setAccessible(true);
        Map<?, ?> marks = (Map<?, ?>) table.get(null); Reference<?> ref = null;
        for (Map.Entry<?, ?> entry : marks.entrySet()) {
            check(entry.getKey() instanceof java.lang.ref.WeakReference && entry.getValue() instanceof Integer, "weak key; value cannot hold host");
            if (((Reference<?>) entry.getKey()).get() == a) ref = (Reference<?>) entry.getKey();
        }
        check(ref != null, "identity key registered"); ref.clear(); ref.enqueue();
        check(!ViewAccess.marked(a, one) && !marks.containsKey(ref) && ViewAccess.marked(b, two), "collected owner drained on next access");
        ViewAccess.mark(b, two, false); check(marks.isEmpty(), "no retained empty entry");
    }
    public static void main(String[] args) throws ReflectiveOperationException {
        pager(); mine(); marks();
        check(traps == 0, "no unrelated, static, best-match, or boxed method was invoked");
        System.out.println("ViewAccess: " + checks + " checks passed");
    }
}
