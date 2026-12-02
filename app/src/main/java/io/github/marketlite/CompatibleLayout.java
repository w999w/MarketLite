package io.github.marketlite;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Bounded XML fingerprints from the verified store. No text, positions in a list, or guessed IDs. */
final class CompatibleLayout {
    enum Effect { SEARCH_AD, SUGGESTION, SEARCH_LABEL }

    interface Tree<V> {
        // id is a resource entry in com.xiaomi.market:id, or null for View.NO_ID.
        boolean is(V view, String type, String id);
        int count(V view);
        V child(V view, int index);
        V parent(V view);
    }

    private static final String AD = "com.xiaomi.market.common.component.search_app_top_ad.";
    private static final String SEARCH = "com.xiaomi.market.business_ui.search.view.";
    private static final String COMMON = "com.xiaomi.market.common.view.";
    private static final String TEXT = "android.widget.TextView";
    private static final String VIEW = "android.view.View";

    // Opaque children: only match their type and ID; never inspect ad data or RecyclerView contents.
    private static final Node APP = part(AD + "NativeSearchTopAdAppView", "app_view");
    private static final Node RECYCLER = part(COMMON + "ListAppRecyclerView", "recycler_view");
    private static final Node BOTTOM = part(VIEW, "divider_bottom");
    static final List<CompatibleLayout> RULES = Collections.unmodifiableList(Arrays.asList(
            new CompatibleLayout(Effect.SEARCH_AD, group(AD + "NativeSearchTopAdRichMediaAppView",
                    "native_search_top_ad_view", part(VIEW, "divider_top"), APP, RECYCLER, BOTTOM), null),
            new CompatibleLayout(Effect.SEARCH_AD, group(AD + "NativeSearchTopAdHatchMediaAppView",
                    "native_search_top_ad_view", APP, RECYCLER, part(TEXT, "data_tips"), BOTTOM), null),
            new CompatibleLayout(Effect.SUGGESTION, group(SEARCH + "HorizontalHotWordsView", "hotwords_root",
                    part("com.xiaomi.market.common.component.label.CommonLabelView", "label"),
                    part(SEARCH + "HotWordsScrollView", "hotwords_scroll")), null),
            new CompatibleLayout(Effect.SUGGESTION, group(SEARCH + "RelatedSearchView", "search_related_recommend_root",
                    group("android.widget.LinearLayout", null, part(TEXT, "search_related_recommend_title"),
                            part("miuix.recyclerview.widget.RecyclerView", "search_related_recommend_recycle"))), null),
            new CompatibleLayout(Effect.SEARCH_LABEL, group("com.xiaomi.market.widget.SearchTextViewSwitcher",
                    "search_text_switcher", part(TEXT, "search_text_switcher_one"), part(TEXT, "search_text_switcher_two")),
                    part(COMMON + "ShadowLayout", "search_shadow_content"))));

    final Effect effect;
    final String rootClass;
    private final Node root, parent;

    private CompatibleLayout(Effect effect, Node root, Node parent) {
        this.effect = effect;
        this.root = root;
        this.rootClass = root.type;
        this.parent = parent;
    }

    <V> boolean matches(Tree<V> tree, V view) {
        return root.matches(tree, view) && (parent == null || parent.matches(tree, tree.parent(view)));
    }

    /** Own only an actual visible -> gone write. Never reveal a host-hidden or host-updated card. */
    static final class HideLease {
        private final int visible, gone;
        private boolean owned;
        HideLease(int visible, int gone) { this.visible = visible; this.gone = gone; }
        boolean ownsVisibility() { return owned; }
        int next(int current, boolean hide) {
            if (!hide) {
                boolean restore = owned && current == gone;
                owned = false;
                return restore ? visible : current;
            }
            if (current == visible) { owned = true; return gone; }
            if (current != gone) owned = false;
            return current;
        }
    }

    private static Node part(String type, String id) { return new Node(type, id, null); }
    private static Node group(String type, String id, Node... parts) { return new Node(type, id, parts); }

    private static final class Node {
        final String type, id;
        final Node[] parts;
        Node(String type, String id, Node[] parts) { this.type = type; this.id = id; this.parts = parts; }
        <V> boolean matches(Tree<V> tree, V view) {
            if (view == null || !tree.is(view, type, id)) return false;
            if (parts == null) return true;
            if (tree.count(view) != parts.length) return false;
            for (int i = 0; i < parts.length; i++) {
                if (!parts[i].matches(tree, tree.child(view, i))) return false;
            }
            return true;
        }
    }
}
