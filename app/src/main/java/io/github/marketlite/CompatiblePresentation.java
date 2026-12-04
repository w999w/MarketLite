package io.github.marketlite;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.Looper;
import android.text.method.SingleLineTransformationMethod;
import android.text.method.TransformationMethod;
import android.util.AttributeSet;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.CheckedTextView;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;
import android.widget.TextView;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Unknown store: nominate a component at XML construction, prove its local structure at attach. */
final class CompatiblePresentation {
    private final MarketLite.LiveSettings settings;
    private final Set<Binding> attached = Collections.newSetFromMap(new WeakHashMap<Binding, Boolean>());
    private final AndroidTree tree = new AndroidTree();

    private boolean[] previousFlags;
    CompatiblePresentation(MarketLite.LiveSettings settings) { this.settings = settings; previousFlags = settings.flags; }

    // Six verified layout entries contain the five roots. Read their current compiled tags once, so
    // a renamed class can also be hooked when a custom Factory2 bypasses LayoutInflater.createView.
    private static final String[] LAYOUT_HINTS = { "native_search_top_ad_rich_media_app_view", "native_search_top_ad_hatch_media_app_view",
            "component_horizontal_hot_words_layout", "component_search_related_recommend_layout", "native_main_search_box_layout", "native_main_search_box_layout_miuix4" };
    private static final int MAX_XML_EVENTS = 48, MAX_NEW_TYPES = 8;

    private boolean hookConstructor(String name, ClassLoader loader, Set<Class<?>> hooked) {
        try {
            Class<?> type = Class.forName(name, false, loader);
            if (!ViewGroup.class.isAssignableFrom(type) || hooked.contains(type)) return false;
            Constructor<?> xml = type.getConstructor(Context.class, AttributeSet.class);
            HookRuntime.hook(xml, new HookRuntime.Callback() {
                @Override protected void after(HookRuntime.Call p) {
                    if (!p.hasThrowable() && p.thisObject != null && p.thisObject.getClass() == type) listen((ViewGroup) p.thisObject);
                }
            });
            hooked.add(type);
            return true;
        } catch (Exception | LinkageError ignored) { return false; }
    }

    private int probeLayouts(Resources res, ClassLoader loader, Set<Class<?>> hooked) {
        Set<String> tried = new HashSet<>(CompatibleLayout.XML_ROOTS);
        int added = 0;
        for (String layout : LAYOUT_HINTS) {
            try {
                int file = res.getIdentifier(layout, "layout", MarketVersion.PACKAGE);
                if (file == 0) continue;
                try (android.content.res.XmlResourceParser xml = res.getLayout(file)) {
                    for (int i = 0; i < MAX_XML_EVENTS; i++) {
                        int event = xml.next();
                        if (event == android.content.res.XmlResourceParser.END_DOCUMENT) break;
                        if (event != android.content.res.XmlResourceParser.START_TAG) continue;
                        String type = xml.getName();
                        if ("view".equals(type)) type = xml.getAttributeValue(null, "class");
                        if (type == null || !type.startsWith(CompatibleLayout.STORE) || tried.contains(type)) continue;
                        int id = xml.getAttributeResourceValue("http://schemas.android.com/apk/res/android", "id", View.NO_ID);
                        if (!CompatibleLayout.candidate(new CompatibleLayout.Name(type), tree.id(res, id))) continue;
                        tried.add(type);
                        if (hookConstructor(type, loader, hooked)) added++;
                        if (tried.size() >= CompatibleLayout.XML_ROOTS.size() + MAX_NEW_TYPES) return added;
                    }
                }
            } catch (Exception | LinkageError ignored) { /* An absent/unrecognizable layout supplies no candidate. */ }
        }
        return added;
    }

    void install(Application app, ClassLoader loader) {
        Set<Class<?>> hooked = new HashSet<>();
        for (String name : CompatibleLayout.XML_ROOTS) hookConstructor(name, loader, hooked);
        int exact = hooked.size(), probed = probeLayouts(app.getResources(), loader, hooked);
        boolean discovery = installXmlDiscovery(hooked);
        HookRuntime.log("MarketLite: limited presentation profile; XML constructors available: " + exact
                + "; layout-discovered constructors: " + probed + "; XML candidate discovery: " + discovery);
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (MarketVersion.PACKAGE.equals(a.getPackageName())) { settings.observe(); settings.refresh(); }
            }
            @Override public void onActivityCreated(Activity a, Bundle state) {}
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivityPaused(Activity a) {}
            @Override public void onActivityStopped(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle state) {}
            @Override public void onActivityDestroyed(Activity a) {}
        });
    }

    private boolean installXmlDiscovery(Set<Class<?>> exact) {
        try {
            Method create;
            try { // API 29+: the legacy overload delegates to the context-aware implementation.
                create = LayoutInflater.class.getMethod("createView", Context.class, String.class, String.class, AttributeSet.class);
            } catch (NoSuchMethodException oldApi) {
                create = LayoutInflater.class.getMethod("createView", String.class, String.class, AttributeSet.class);
            }
            HookRuntime.hook(create, new HookRuntime.Callback() {
                @Override protected void after(HookRuntime.Call call) {
                    if (call.hasThrowable() || !(call.getResult() instanceof ViewGroup)) return;
                    ViewGroup v = (ViewGroup) call.getResult();
                    Class<?> cls = v.getClass();
                    // Even when all five old classes still exist, newly named XML views can coexist.
                    // Exactly one inflation overload: no duplicate for delegates or successful constructor hooks.
                    if (exact.contains(cls) || !cls.getName().startsWith(CompatibleLayout.STORE)) return;
                    if (CompatibleLayout.candidate(tree.type(v), tree.id(v))) listen(v);
                }
            });
            return true;
        } catch (Exception | LinkageError ignored) { return false; } // Exact constructor path stays intact.
    }

    private void listen(ViewGroup v) {
        if (MarketVersion.PACKAGE.equals(v.getContext().getPackageName())) v.addOnAttachStateChangeListener(new Binding(v));
    }

    void refresh() {
        boolean[] old = previousFlags, next = settings.flags;
        previousFlags = next;
        if (old[ConfigProvider.SEARCH_AD] == next[ConfigProvider.SEARCH_AD]
                && old[ConfigProvider.SEARCH_HISTORY_ONLY] == next[ConfigProvider.SEARCH_HISTORY_ONLY]) return;
        for (Binding binding : new ArrayList<>(attached)) binding.startEpoch();
    }

    private static final class AndroidTree implements CompatibleLayout.Tree<View> {
        private static final String ID_PREFIX = MarketVersion.PACKAGE + ":id/";
        private static final CompatibleLayout.Name NO_ID = new CompatibleLayout.Name(""), FOREIGN = new CompatibleLayout.Name("!");
        private final LruCache<Class<?>, CompatibleLayout.Name> types = new LruCache<>(96);
        private final Map<Resources, LruCache<Integer, CompatibleLayout.Name>> ids = new WeakHashMap<>();
        @Override public CompatibleLayout.Name type(View v) {
            Class<?> c = v.getClass();
            CompatibleLayout.Name n = types.get(c);
            if (n == null) { n = new CompatibleLayout.Name(c.getName()); types.put(c, n); }
            return n;
        }
        @Override public CompatibleLayout.Name id(View v) { return id(v.getResources(), v.getId()); }
        synchronized CompatibleLayout.Name id(Resources res, int id) {
            if (id == View.NO_ID) return NO_ID;
            LruCache<Integer, CompatibleLayout.Name> cache = ids.get(res);
            if (cache == null) { cache = new LruCache<>(192); ids.put(res, cache); }
            CompatibleLayout.Name n = cache.get(id);
            if (n == null) {
                n = FOREIGN;
                try {
                    String name = res.getResourceName(id);
                    if (name.startsWith(ID_PREFIX)) n = new CompatibleLayout.Name(name.substring(ID_PREFIX.length()));
                } catch (Resources.NotFoundException ignored) { /* Programmatic/foreign IDs supply no evidence. */ }
                cache.put(id, n);
            }
            return n == FOREIGN ? null : n;
        }
        @Override public boolean group(View v) { return v instanceof ViewGroup; }
        @Override public boolean passive(View v) {
            return !v.isClickable() && !v.hasOnClickListeners() && !v.isLongClickable() && !v.isFocusable()
                    && v.getContentDescription() == null && v.getImportantForAccessibility() != View.IMPORTANT_FOR_ACCESSIBILITY_YES;
        }
        @Override public boolean displayText(View v) {
            if (!(v instanceof TextView) || v instanceof EditText || v instanceof Button || v instanceof CheckedTextView) return false;
            TextView t = (TextView) v;
            TransformationMethod m = t.getTransformationMethod();
            return !t.onCheckIsTextEditor() && t.getInputType() == android.text.InputType.TYPE_NULL && t.getKeyListener() == null && !t.isTextSelectable() && t.getMovementMethod() == null
                    && !t.isClickable() && !t.hasOnClickListeners() && !t.isLongClickable()
                    && (plainLabel(m) || m instanceof SearchLabel);
        }
        private static boolean recyclerClass(Class<?> c) {
            return "androidx.recyclerview.widget.RecyclerView".equals(c.getName()) || "miuix.recyclerview.widget.RecyclerView".equals(c.getName())
                    || "android.support.v7.widget.RecyclerView".equals(c.getName());
        }
        @Override public boolean recyclerContainer(View v) {
            Class<?> c = v.getClass();
            for (int i = 0; c != null && c != ViewGroup.class && i < 16; i++, c = c.getSuperclass()) if (recyclerClass(c)) return true;
            return false;
        }
        @Override public int count(View v) {
            if (!(v instanceof ViewGroup) || v instanceof AdapterView<?> || v instanceof ScrollView || v instanceof HorizontalScrollView
                    || v instanceof android.webkit.WebView) return -1;
            // No AndroidX/MIUI compile dependency: even a renamed subclass of a recycler is opaque.
            Class<?> c = v.getClass();
            for (int depth = 0; c != ViewGroup.class; c = c.getSuperclass()) {
                if (c == null || ++depth > 16 || recyclerClass(c)) return -1;
            }
            return ((ViewGroup) v).getChildCount();
        }
        @Override public View child(View v, int i) { return ((ViewGroup) v).getChildAt(i); }
        @Override public View parent(View v) { return v.getParent() instanceof View ? (View) v.getParent() : null; }
    }

    private final class Binding implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener, Runnable {
        private final ViewGroup root;
        private View layoutParent;
        private boolean watching;
        private final CompatibleLayout.LateBind late = new CompatibleLayout.LateBind();
        private CompatibleLayout.CollapseLease<View, ViewGroup.LayoutParams> cardGeometry, rowGeometry;
        private final CompatibleLayout.HideLease visibility = new CompatibleLayout.HideLease(View.VISIBLE, View.GONE);
        private CompatibleLayout.LabelLease<TextView, TransformationMethod> labels;

        Binding(ViewGroup root) { this.root = root; }
        @Override public void onViewAttachedToWindow(View v) {
            if (Looper.myLooper() != Looper.getMainLooper()) return;
            attached.add(this);
            startEpoch();
        }
        @Override public void onViewDetachedFromWindow(View v) {
            if (Looper.myLooper() == Looper.getMainLooper() && attached.remove(this)) release();
        }
        @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            if (watching) reconcile();
        }
        void startEpoch() {
            cancelRetry(); late.reset(); reconcile();
        }
        private void cancelRetry() { if (late.take()) root.removeCallbacks(this); }
        @Override public void run() {
            if (late.take() && root.isAttachedToWindow() && attached.contains(this)) reconcile();
        }
        private void reconcile() {
            try {
                boolean[] flags = settings.flags;
                CompatibleLayout.Probe<View> probe = CompatibleLayout.probe(tree, root,
                        flags[ConfigProvider.SEARCH_AD], flags[ConfigProvider.SEARCH_HISTORY_ONLY]);
                CompatibleLayout.Match<View> m = probe.match;
                if (m == null) {
                    clearEffects();
                    if (!probe.incomplete) cancelRetry();
                    else {
                        int delay = late.arm(probe);
                        if (delay >= 0 && !root.postDelayed(this, delay)) late.take();
                    }
                    return;
                }
                cancelRetry();
                if (m.effect == CompatibleLayout.Effect.SEARCH_LABEL) {
                    clearGeometry();
                    if (visibility.ownsVisibility()) updateVisibility(false);
                    if (!maskLabels((TextView) m.first, (TextView) m.second)) { release(); return; }
                } else {
                    restoreLabels();
                    updateVisibility(true);
                    if (m.effect == CompatibleLayout.Effect.SEARCH_AD && visibility.ownsVisibility()) {
                        if (cardGeometry == null) cardGeometry = new CompatibleLayout.CollapseLease<>(GEOMETRY);
                        cardGeometry.target(root);
                        View row = m.row != null && m.row.getVisibility() == View.VISIBLE ? m.row : null;
                        if (row != null && rowGeometry == null) rowGeometry = new CompatibleLayout.CollapseLease<>(GEOMETRY);
                        if (rowGeometry != null) rowGeometry.target(row);
                    } else clearGeometry();
                }
                // A GONE component need not lay out. Listen only to this matched component and its
                // own immediate parent; never enumerate siblings, list contents or a window on scroll/draw.
                if (!watching) {
                    watching = true;
                    root.addOnLayoutChangeListener(this);
                }
                View currentParent = tree.parent(root);
                if (layoutParent != currentParent) { // Some Recycler reparent operations skip a window detach.
                    if (layoutParent != null) layoutParent.removeOnLayoutChangeListener(this);
                    layoutParent = currentParent;
                    if (currentParent != null) currentParent.addOnLayoutChangeListener(this);
                }
            } catch (Exception | LinkageError e) { release(); }
        }
        private void updateVisibility(boolean hide) {
            int current = root.getVisibility(), desired = visibility.next(current, hide);
            if (desired != current) root.setVisibility(desired);
        }
        private boolean maskLabels(TextView a, TextView b) {
            if (labels == null) labels = new CompatibleLayout.LabelLease<>(TRANSFORMS, new SearchLabel());
            return labels.apply(a, b);
        }
        private void restoreLabels() { if (labels != null) labels.restore(); }
        private void clearGeometry() {
            try { if (rowGeometry != null) rowGeometry.restore(); } catch (RuntimeException | LinkageError ignored) {}
            try { if (cardGeometry != null) cardGeometry.restore(); } catch (RuntimeException | LinkageError ignored) {}
        }
        private void release() { cancelRetry(); clearEffects(); }
        private void clearEffects() {
            if (watching) {
                watching = false;
                View parent = layoutParent; layoutParent = null;
                try { root.removeOnLayoutChangeListener(this); } catch (RuntimeException | LinkageError ignored) {}
                try { if (parent != null) parent.removeOnLayoutChangeListener(this); } catch (RuntimeException | LinkageError ignored) {}
            }
            clearGeometry();
            if (visibility.ownsVisibility()) {
                try { updateVisibility(false); }
                catch (Exception | LinkageError ignored) { /* Host view no longer usable. */ }
            }
            restoreLabels();
        }
    }

    private static final CompatibleLayout.Geometry<View, ViewGroup.LayoutParams> GEOMETRY =
            new CompatibleLayout.Geometry<View, ViewGroup.LayoutParams>() {
                @Override public ViewGroup.LayoutParams params(View v) { return v.getLayoutParams(); }
                @Override public int read(ViewGroup.LayoutParams p, int field) {
                    if (field == CompatibleLayout.CollapseLease.HEIGHT) return p.height;
                    if (!(p instanceof ViewGroup.MarginLayoutParams)) return 0;
                    ViewGroup.MarginLayoutParams margins = (ViewGroup.MarginLayoutParams) p;
                    return field == CompatibleLayout.CollapseLease.TOP ? margins.topMargin : margins.bottomMargin;
                }
                @Override public void write(ViewGroup.LayoutParams p, int field, int value) {
                    if (field == CompatibleLayout.CollapseLease.HEIGHT) p.height = value;
                    else if (p instanceof ViewGroup.MarginLayoutParams) {
                        ViewGroup.MarginLayoutParams m = (ViewGroup.MarginLayoutParams) p;
                        if (field == CompatibleLayout.CollapseLease.TOP) m.topMargin = value; else m.bottomMargin = value;
                    }
                }
                @Override public void changed(View v) { v.requestLayout(); } // Don't replace RecyclerView's LayoutParams/holder.
            };

    private static final CompatibleLayout.Transforms<TextView, TransformationMethod> TRANSFORMS =
            new CompatibleLayout.Transforms<TextView, TransformationMethod>() {
                @Override public TransformationMethod get(TextView v) { return v.getTransformationMethod(); }
                @Override public void set(TextView v, TransformationMethod m) { v.setTransformationMethod(m); }
                @Override public boolean plain(TransformationMethod m) { return plainLabel(m); }
            };
    private static boolean plainLabel(TransformationMethod m) { return m == null || m == SingleLineTransformationMethod.getInstance(); }
    private static final class SearchLabel implements TransformationMethod {
        @Override public CharSequence getTransformation(CharSequence source, View view) { return "搜索应用"; }
        @Override public void onFocusChanged(View view, CharSequence source, boolean focused, int direction, Rect previous) {}
    }
}
