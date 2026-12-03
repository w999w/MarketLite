package io.github.marketlite;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The verified layout's finite reflection surface. No best-match dispatch or host View tags. */
final class ViewAccess {
    private static final String COMPONENT = "com.xiaomi.market.common.component.";
    private static final Object UNAVAILABLE = new Object();
    final Pager pager;
    final Mine mine;

    // Resolve once per installed profile, not on every draw or scan. Missing members remain absent.
    ViewAccess(ClassLoader loader, Class<?> viewType) {
        pager = new Pager(type(loader, COMPONENT + "pager.BasePagerTabContainer"), viewType,
                type(loader, "miuix.viewpager.widget.ViewPager"), type(loader, "androidx.viewpager.widget.OriginalViewPager"));
        String beans = COMPONENT + "componentbeans.";
        mine = new Mine(type(loader, COMPONENT + "mine_middle.MineMiddleGridView"),
                type(loader, COMPONENT + "base.BaseComponentBinderAdapter"), type(loader, beans + "StandardProductMenuBean"),
                type(loader, beans + "MineAppToolsBean"), type(loader, beans + "MineGridMenuBean"));
    }

    static final class Pager {
        private final Field nativePager, count, position, offset;
        private final Method currentItem, select, tab;

        Pager(Class<?> container, Class<?> viewType, Class<?> pagerType, Class<?> originalPager) {
            nativePager = field(container, "pager", pagerType);
            count = field(container, "tabCount", int.class);
            position = field(container, "currentPosition", int.class);
            offset = field(container, "currentPositionOffset", float.class);
            tab = method(container, "getTabViewAt", viewType, int.class);
            currentItem = method(originalPager, "getCurrentItem", int.class);
            select = method(originalPager, "setCurrentItem", void.class, int.class, boolean.class);
        }

        Object nativePager(Object container) { return read(nativePager, container); }
        int count(Object container) { return readInt(count, container); }
        int position(Object container) { return readInt(position, container); }
        float offset(Object container) {
            if (offset != null && offset.getDeclaringClass().isInstance(container)) {
                try { return offset.getFloat(container); } catch (IllegalAccessException | RuntimeException | LinkageError ignored) {}
            }
            return Float.NaN; // Distinct from the host's valid zero offset.
        }
        Object tab(Object container, int index) {
            Object value = invoke(tab, container, index);
            return value != UNAVAILABLE ? value : null;
        }
        int currentItem(Object page) {
            Object value = invoke(currentItem, page);
            return value instanceof Integer ? (Integer) value : -1;
        }
        boolean selectWithoutAnimation(Object page, int target) { return invoke(select, page, target, false) == null; }
    }

    static final class Mine {
        private final Field adapter;
        private final Method data, setData;
        private final Class<?> adapterType;
        private final Map<Class<?>, Method> names = new HashMap<>();

        Mine(Class<?> grid, Class<?> adapterType, Class<?>... beans) {
            this.adapterType = adapterType;
            adapter = field(grid, "adapter", adapterType);
            data = method(adapterType, "getData", List.class); // Inherited public BaseQuickAdapter.getData().
            setData = method(adapterType, "setDataList", void.class, List.class);
            for (Class<?> bean : beans) {
                Method name = method(bean, "getName", String.class);
                if (name != null) names.put(bean, name);
            }
        }
        Object adapter(Object grid) { return data != null && setData != null ? read(adapter, grid) : null; }
        List<?> data(Object value) {
            if (adapterType == null || !adapterType.isInstance(value)) return null;
            Object list = invoke(data, value);
            return list instanceof List ? (List<?>) list : null;
        }
        boolean replace(Object value, List<?> items) {
            return adapterType != null && adapterType.isInstance(value) && invoke(setData, value, items) == null;
        }
        String name(Object item) {
            if (item == null) return null;
            Object name = invoke(names.get(item.getClass()), item);
            return name instanceof String ? (String) name : null;
        }
    }

    private static Class<?> type(ClassLoader loader, String name) {
        try { return Class.forName(name, false, loader); }
        catch (ClassNotFoundException | RuntimeException | LinkageError ignored) { return null; }
    }
    private static Field field(Class<?> owner, String name, Class<?> expected) {
        if (owner == null || expected == null) return null;
        try {
            Field f = owner.getDeclaredField(name);
            if (Modifier.isStatic(f.getModifiers()) || f.getType() != expected) return null;
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { return null; }
    }
    private static Method method(Class<?> owner, String name, Class<?> result, Class<?>... params) {
        if (owner == null || result == null) return null;
        try {
            Method m = owner.getMethod(name, params); // Exact parameter classes; inherited public instance methods are valid.
            if (Modifier.isStatic(m.getModifiers()) || m.getReturnType() != result) return null;
            return m;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { return null; }
    }
    private static Object read(Field field, Object owner) {
        if (field == null || !field.getDeclaringClass().isInstance(owner)) return null;
        try { return field.get(owner); }
        catch (IllegalAccessException | RuntimeException | LinkageError ignored) { return null; }
    }
    private static int readInt(Field field, Object owner) {
        if (field == null || !field.getDeclaringClass().isInstance(owner)) return -1;
        try { return field.getInt(owner); }
        catch (IllegalAccessException | RuntimeException | LinkageError ignored) { return -1; }
    }
    private static Object invoke(Method method, Object owner, Object... args) {
        if (method == null || !method.getDeclaringClass().isInstance(owner)) return UNAVAILABLE;
        try { return method.invoke(owner, args); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { return UNAVAILABLE; }
    }

    enum Mark { ACTIVITY_DECOR, SEARCH_GUIDE, HOME_PAGER, HOME_TABS_FIT }
    private static final ReferenceQueue<Object> expired = new ReferenceQueue<>();
    private static final Map<IdentityRef, Integer> marks = new HashMap<>();

    // Only four flags can be associated: values cannot point back to the view. Don't call host equals/hashCode.
    static synchronized boolean marked(Object owner, Mark flag) {
        reap();
        Integer bits = owner == null ? null : marks.get(new IdentityRef(owner, null));
        return bits != null && (bits & (1 << flag.ordinal())) != 0;
    }
    static synchronized void mark(Object owner, Mark flag, boolean on) {
        reap();
        if (owner == null) return;
        IdentityRef key = new IdentityRef(owner, expired);
        Integer bits = marks.get(key);
        int previous = bits == null ? 0 : bits;
        int mask = 1 << flag.ordinal(), next = on ? previous | mask : previous & ~mask;
        if (next == previous) return;
        if (next == 0) marks.remove(key); else marks.put(key, next);
    }
    private static void reap() {
        for (Object ref; (ref = expired.poll()) != null;) marks.remove(ref);
    }
    private static final class IdentityRef extends WeakReference<Object> {
        final int hash;
        IdentityRef(Object owner, ReferenceQueue<Object> queue) { super(owner, queue); hash = System.identityHashCode(owner); }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object other) {
            if (this == other) return true;
            Object owner = get();
            return owner != null && other instanceof IdentityRef && ((IdentityRef) other).get() == owner;
        }
    }
}
