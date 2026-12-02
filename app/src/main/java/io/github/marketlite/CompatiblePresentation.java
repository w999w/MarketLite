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
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;

/** Unknown store: listen only for five named XML views. Never search a window, adapter or model. */
final class CompatiblePresentation {
    private final MarketLite.LiveSettings settings;
    private final Set<Binding> attached = Collections.newSetFromMap(new WeakHashMap<Binding, Boolean>());
    private final AndroidTree tree = new AndroidTree();

    private boolean[] previousFlags;
    CompatiblePresentation(MarketLite.LiveSettings settings) { this.settings = settings; previousFlags = settings.flags; }

    void install(Application app, ClassLoader loader) {
        int supported = 0;
        for (CompatibleLayout rule : CompatibleLayout.RULES) {
            try {
                Class<?> type = Class.forName(rule.rootClass, false, loader);
                if (!ViewGroup.class.isAssignableFrom(type)) continue;
                // Only the public XML-inflation signature, not every constructor or bind method.
                Constructor<?> xml = type.getConstructor(Context.class, AttributeSet.class);
                XposedBridge.hookMethod(xml, new XC_MethodHook() {
                    @Override protected void afterHookedMethod(MethodHookParam p) {
                        if (p.hasThrowable() || p.thisObject.getClass() != type) return;
                        ViewGroup view = (ViewGroup) p.thisObject;
                        view.addOnAttachStateChangeListener(new Binding(view, rule));
                    }
                });
                supported++;
            } catch (Exception | LinkageError ignored) { /* Missing/changed XML class: skip this rule only. */ }
        }
        XposedBridge.log("MarketLite: limited presentation profile; XML constructors available: " + supported);
        // Reconnect/re-read on resume even if the first provider query or observer registration failed.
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

    void refresh() {
        boolean[] old = previousFlags, next = settings.flags;
        previousFlags = next;
        if (old[ConfigProvider.SEARCH_AD] == next[ConfigProvider.SEARCH_AD]
                && old[ConfigProvider.SEARCH_HISTORY_ONLY] == next[ConfigProvider.SEARCH_HISTORY_ONLY]) return;
        for (Binding binding : new ArrayList<>(attached)) {
            if (old[binding.flag] != next[binding.flag]) binding.reconcile();
        }
    }

    private static final class AndroidTree implements CompatibleLayout.Tree<View> {
        // Keys are allowlisted resource names, not arbitrary IDs from scrolling content.
        private final Map<Resources, Map<String, Integer>> ids = new WeakHashMap<>();
        @Override public boolean is(View v, String type, String id) {
            if (!type.equals(v.getClass().getName())) return false;
            if (id == null) return v.getId() == View.NO_ID;
            Resources res = v.getResources();
            Map<String, Integer> names = ids.get(res);
            if (names == null) { names = new HashMap<>(); ids.put(res, names); }
            Integer expected = names.get(id);
            if (expected == null) { expected = res.getIdentifier(id, "id", MarketVersion.PACKAGE); names.put(id, expected); }
            return expected != 0 && v.getId() == expected;
        }
        @Override public int count(View v) { return v instanceof ViewGroup ? ((ViewGroup) v).getChildCount() : -1; }
        @Override public View child(View v, int i) { return ((ViewGroup) v).getChildAt(i); }
        @Override public View parent(View v) { return v.getParent() instanceof View ? (View) v.getParent() : null; }
    }

    private final class Binding implements View.OnAttachStateChangeListener, View.OnLayoutChangeListener {
        private final ViewGroup root;
        private final CompatibleLayout rule;
        private final int flag;
        private View layoutParent;
        private boolean watching;
        private final CompatibleLayout.HideLease visibility = new CompatibleLayout.HideLease(View.VISIBLE, View.GONE);
        private TextView first, second;
        private TransformationMethod mask, originalFirst, originalSecond;

        Binding(ViewGroup root, CompatibleLayout rule) {
            this.root = root;
            this.rule = rule;
            flag = rule.effect == CompatibleLayout.Effect.SEARCH_AD ? ConfigProvider.SEARCH_AD : ConfigProvider.SEARCH_HISTORY_ONLY;
        }

        @Override public void onViewAttachedToWindow(View v) {
            if (Looper.myLooper() != Looper.getMainLooper() || !MarketVersion.PACKAGE.equals(v.getContext().getPackageName())) return;
            attached.add(this);
            reconcile();
        }
        @Override public void onViewDetachedFromWindow(View v) {
            if (Looper.myLooper() == Looper.getMainLooper() && attached.remove(this)) release();
        }
        @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
            if (watching) reconcile();
        }

        void reconcile() {
            try {
                if (!settings.flags[flag] || !rule.matches(tree, root)) { release(); return; }
                if (rule.effect == CompatibleLayout.Effect.SEARCH_LABEL) {
                    if (!maskLabels()) { release(); return; }
                } else updateVisibility(true);
                // No global layout, scroll or frame listener. Observe only this component and its
                // immediate parent (which still lays out when this card is GONE). A check costs <= 5 nodes.
                if (!watching) {
                    watching = true;
                    root.addOnLayoutChangeListener(this);
                    layoutParent = tree.parent(root);
                    if (layoutParent != null) layoutParent.addOnLayoutChangeListener(this);
                }
            } catch (Exception | LinkageError e) { release(); }
        }

        private void updateVisibility(boolean hide) {
            int current = root.getVisibility(), desired = visibility.next(current, hide);
            if (desired != current) root.setVisibility(desired);
        }
        private boolean maskLabels() {
            TextView a = (TextView) root.getChildAt(0), b = (TextView) root.getChildAt(1);
            if (a.getKeyListener() != null || b.getKeyListener() != null || a.isTextSelectable() || b.isTextSelectable()) return false;
            if (first == a && second == b) return a.getTransformationMethod() == mask && b.getTransformationMethod() == mask;
            restoreLabels(); // A recycled switcher can have new children with the very same IDs.
            TransformationMethod m = a.getTransformationMethod(), n = b.getTransformationMethod();
            if (!plainLabel(m) || !plainLabel(n)) return false;
            if (mask == null) mask = new SearchLabel(); // Per owner, so a reparented label cannot be stolen back.
            first = a; originalFirst = m; second = b; originalSecond = n;
            a.setTransformationMethod(mask);
            b.setTransformationMethod(mask);
            return true;
        }
        private boolean plainLabel(TransformationMethod method) {
            return method == null || method == SingleLineTransformationMethod.getInstance();
        }
        private void restoreLabels() {
            restoreLabel(first, originalFirst);
            restoreLabel(second, originalSecond);
            first = second = null;
            originalFirst = originalSecond = null;
        }
        private void restoreLabel(TextView label, TransformationMethod original) {
            try { if (label != null && label.getTransformationMethod() == mask) label.setTransformationMethod(original); }
            catch (Exception | LinkageError ignored) { /* Never propagate a recycled host view's failure. */ }
        }
        private void release() {
            if (watching) {
                watching = false;
                root.removeOnLayoutChangeListener(this);
                if (layoutParent != null) layoutParent.removeOnLayoutChangeListener(this);
                layoutParent = null;
            }
            if (visibility.ownsVisibility()) {
                try { updateVisibility(false); }
                catch (Exception | LinkageError ignored) { /* Host view no longer usable. */ }
            }
            restoreLabels();
        }
    }

    private static final class SearchLabel implements TransformationMethod {
        @Override public CharSequence getTransformation(CharSequence source, View view) { return "搜索应用"; }
        @Override public void onFocusChanged(View view, CharSequence source, boolean focused, int direction, Rect previous) {}
    }
}
