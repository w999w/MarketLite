package io.github.marketlite;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Small, bounded witnesses for the unverified profile. No best-match reflection or arbitrary model reads. */
final class ExtraShape {
    private ExtraShape() {}
    static final String MARKET = "com.xiaomi.market.", BEAN = MARKET + "common.component.componentbeans.";
    static final String DETAIL = MARKET + "business_ui.detail.AppDetailFragmentV3";
    static final String DETAIL_V2 = MARKET + "ui.detail.AppDetailFragmentV2";
    static final String MINE = MARKET + "business_ui.main.mine.NativeMinePagerFragment";
    static final String MINE_V2 = MARKET + "business_ui.main.mine.v2.NativeMinePagerV2Fragment";
    static final String GUIDE = MARKET + "business_ui.search.NativeSearchGuideFragment";
    static final int MAX_ROWS = 48, MAX_SHORTCUTS = 24;

    // Exact declaration: boxed/static/bridge/native/abstract lookalikes aren't capabilities.
    static Method declared(Class<?> owner, String name, Class<?> result, Class<?>... args) {
        if (owner == null || result == null) return null;
        for (Class<?> arg : args) if (arg == null) return null;
        try {
            Method m = owner.getDeclaredMethod(name, args);
            if (m.getReturnType() != result || Modifier.isStatic(m.getModifiers()) || !DisplayRoles.callable(m)) return null;
            return m;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) { return null; }
    }

    private static final Pattern COMMENTS = Pattern.compile("(?:评论|評論)(?:[ \u00a0]*[0-9]+(?:\\.[0-9]+)?(?:万|萬|亿|億)?[+]?)?");
    static int featured(CharSequence[] labels, boolean[] selected, int current) {
        if (labels == null || selected == null || labels.length != 3 || selected.length != 3 || current < 0 || current >= 3) return -1;
        int mask = 0, target = -1;
        for (int i = 0; i < labels.length; i++) {
            CharSequence raw = labels[i];
            if (raw == null || raw.length() > 18) return -1;
            String s = raw.toString().trim(); int bit;
            if ("详情".equals(s) || "詳情".equals(s)) bit = 1;
            else if (COMMENTS.matcher(s).matches()) bit = 2;
            else if ("精选".equals(s) || "精選".equals(s)) { bit = 4; target = i; }
            else return -1;
            if ((mask & bit) != 0 || (selected[i] && i != current)) return -1;
            mask |= bit;
        }
        return mask == 7 && current != target ? target : -1; // Never hide the user's current destination.
    }

    interface MenuName { String name(Object item); }
    /** The old grid can contain display components, not their menu beans. Its parser calls
     * Three2TwoComponent.initThree2TwoComponentBean -> BaseNativeComponent.setDataBean before publication.
     * Unwrap only the three audited (exact wrapper, exact menu bean) pairs; don't duck-type getData/getName. */
    static final class MenuModels implements MenuName {
        final MenuName direct; private final Method payload;
        private final java.util.Map<Class<?>,Class<?>> forms = new java.util.HashMap<>();
        MenuModels(MenuName direct, Class<?> component, Class<?> baseBean) {
            this.direct=direct; payload=declared(component,"getDataBean",baseBean);
        }
        void add(Class<?> form,Class<?> bean) {
            if (payload != null && form != null && bean != null && payload.getDeclaringClass().isAssignableFrom(form)
                    && payload.getReturnType().isAssignableFrom(bean)) forms.put(form,bean);
        }
        @Override public String name(Object item) {
            if (item == null) return null;
            Class<?> bean=forms.get(item.getClass());
            if(bean==null)return direct.name(item); // ViewAccess only reads the exact three known bean classes.
            try { Object data=payload.invoke(item); return data!=null && data.getClass()==bean ? direct.name(data) : null; }
            catch (ReflectiveOperationException | RuntimeException | LinkageError ignored){return null;}
        }
    }
    /** Non-target names on proven menu bean types stay in order. Unknown types/ambiguous names abort the grid. */
    static List<?> mineRows(List<?> source, MenuName access, String[] labels, int hiddenMask) {
        if (hiddenMask == 0 || source == null || source.size() > MAX_SHORTCUTS) return null;
        int seen = 0; List<Object> keep = new ArrayList<>();
        for (Object item : source) {
            String name = access.name(item);
            if (name == null || name.isEmpty() || name.length() > 32) return null;
            int bit = 0;
            for (int i = 0; i < labels.length; i++) if (labels[i].equals(name)) { bit = 1 << i; break; }
            if ((seen & bit) != 0) return null;
            seen |= bit;
            if ((hiddenMask & bit) == 0) keep.add(item);
        }
        return keep.size() == source.size() ? null : keep;
    }
    // Fallback for a standalone horizontal row, never a second filter inside a model-backed RecyclerView.
    static int standaloneShortcut(String bound, String[] row, int position, String[] known) {
        if (bound == null || row == null || row.length < 2 || row.length > known.length || position < 0 || position >= row.length
                || !bound.equals(row[position])) return -1;
        int seen = 0, target = -1;
        for (int i = 0; i < row.length; i++) {
            int j = 0; while (j < known.length && !known[j].equals(row[i])) j++;
            if (j == known.length || (seen & (1 << j)) != 0) return -1;
            seen |= 1 << j; if (i == position) target = j;
        }
        return target;
    }
    enum GuidePart { HISTORY, RECOMMENDATION, UNKNOWN }
    static GuidePart guidePart(String type) {
        if ((BEAN + "SearchHistoryComponent").equals(type)) return GuidePart.HISTORY;
        if ((BEAN + "HorizontalHotWordsComponent").equals(type) || (BEAN + "RelatedSearchComponent").equals(type)
                || (BEAN + "SearchHotNewsComponent").equals(type) || (BEAN + "SearchBannerComponent").equals(type))
            return GuidePart.RECOMMENDATION;
        return GuidePart.UNKNOWN;
    }
    interface Part { GuidePart role(Object item); }
    static List<?> historyRows(List<?> source, Part parts) {
        if (source == null || source.size() < 2 || source.size() > MAX_ROWS) return null;
        Object history = null;
        for (Object item : source) {
            GuidePart p = item == null ? GuidePart.UNKNOWN : parts.role(item);
            if (p == GuidePart.HISTORY) { if (history != null) return null; history = item; }
            else if (p != GuidePart.RECOMMENDATION) return null; // Errors, result lists, tasks, unknown cards stay native.
        }
        if (history == null) return null;
        List<Object> result = new ArrayList<>(1); result.add(history); return result;
    }

    interface Filter { List<?> select(List<?> source); }
    interface Data { List<?> get(); boolean set(List<?> values); }
    static boolean sameRows(List<?> a, List<?> b) {
        if (a == null || b == null || a.size() != b.size() || a.size() > MAX_ROWS) return false;
        for (int i = 0; i < a.size(); i++) if (a.get(i) != b.get(i)) return false;
        return true;
    }

    /** Per-displayed-adapter lease. A new host publication is authoritative, even if it reuses the same items.
     * Only the presentation adapter receives a copy. Never mutate a host list, saved history or bean. */
    static final class Rows {
        private List<?> original, afterList, applied;
        boolean owned() { return original != null; }
        void published() { original = afterList = applied = null; }
        void reconcile(Data data, Filter filter) {
            List<?> current = data.get();
            if (current == null || current.size() > MAX_ROWS || data.get() != current) { published(); return; }
            if (owned() && (current != afterList || !sameRows(current, applied))) published();
            List<?> source = owned() ? original : current;
            List<?> selected = filter == null ? null : filter.select(source);
            List<?> next = selected == null ? source : selected;
            if (sameRows(current, next)) { if (selected == null) published(); return; }
            // A host setter may retain or clear its argument; own independent identity snapshots on both sides.
            List<?> saved = new ArrayList<>(source), expected = new ArrayList<>(next);
            if (!data.set(new ArrayList<>(next))) return;
            List<?> actual = data.get(); published();
            if (selected != null && sameRows(actual, expected)) { original = saved; afterList = actual; applied = expected; }
        }
        boolean confirmedEmpty() { return owned() && applied.isEmpty(); }
    }

    static boolean guideEnd(String owner, String container, String label, String icon, int children, boolean passiveNativeText) {
        String id = "com.xiaomi.market:id/";
        return GUIDE.equals(owner) && (id + "load_more_load_end_view").equals(container) && (id + "tv_load_end").equals(label)
                && (id + "load_end_comment_img").equals(icon) && children == 2 && passiveNativeText;
    }

    static boolean safeDecoration(String status, boolean ordinaryMode, boolean separateTitle, boolean positiveText, boolean passiveImage) {
        return "TOTAL_EXCELLENT".equals(status) && ordinaryMode && separateTitle && positiveText && passiveImage;
    }
}
