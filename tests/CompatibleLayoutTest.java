package io.github.marketlite;

/** Hand-built fixtures from the verified APK's layout XML. Android UI behavior still needs a device. */
public final class CompatibleLayoutTest {
    private static final String PKG = "com.xiaomi.market:id/", AD = "com.xiaomi.market.common.component.search_app_top_ad.";
    private static final String SEARCH = "com.xiaomi.market.business_ui.search.view.", COMMON = "com.xiaomi.market.common.view.";
    private static final String TEXT = "android.widget.TextView", VIEW = "android.view.View";
    private static int checks, visited;

    private static class View {
        String type, id;
        View parent;
        View[] children;
        View(String type, String id, View[] children) {
            this.type = type; this.id = id == null ? null : PKG + id; this.children = children;
            if (children != null) for (View child : children) child.parent = this;
        }
    }
    private static View group(String type, String id, View... children) { return new View(type, id, children); }
    // Opaque means a list, ad content, etc.: inspecting its children is a test failure.
    private static View part(String type, String id) { return new View(type, id, null); }
    private static final CompatibleLayout.Tree<View> TREE = new CompatibleLayout.Tree<View>() {
        @Override public boolean is(View v, String type, String id) {
            visited++;
            return type.equals(v.type) && (id == null ? v.id == null : (PKG + id).equals(v.id));
        }
        @Override public int count(View v) {
            if (v.children == null) throw new AssertionError("Inspected opaque content: " + v.type);
            return v.children.length;
        }
        @Override public View child(View v, int i) { return v.children[i]; }
        @Override public View parent(View v) { return v.parent; }
    };

    private static View rich() {
        return group(AD + "NativeSearchTopAdRichMediaAppView", "native_search_top_ad_view",
                part(VIEW, "divider_top"), part(AD + "NativeSearchTopAdAppView", "app_view"),
                part(COMMON + "ListAppRecyclerView", "recycler_view"), part(VIEW, "divider_bottom"));
    }
    private static View hatch() {
        return group(AD + "NativeSearchTopAdHatchMediaAppView", "native_search_top_ad_view",
                part(AD + "NativeSearchTopAdAppView", "app_view"), part(COMMON + "ListAppRecyclerView", "recycler_view"),
                part(TEXT, "data_tips"), part(VIEW, "divider_bottom"));
    }
    private static View hot() {
        return group(SEARCH + "HorizontalHotWordsView", "hotwords_root",
                part("com.xiaomi.market.common.component.label.CommonLabelView", "label"),
                part(SEARCH + "HotWordsScrollView", "hotwords_scroll"));
    }
    private static View related() {
        return group(SEARCH + "RelatedSearchView", "search_related_recommend_root",
                group("android.widget.LinearLayout", null, part(TEXT, "search_related_recommend_title"),
                        part("miuix.recyclerview.widget.RecyclerView", "search_related_recommend_recycle")));
    }
    private static View prompt() {
        View labels = group("com.xiaomi.market.widget.SearchTextViewSwitcher", "search_text_switcher",
                part(TEXT, "search_text_switcher_one"), part(TEXT, "search_text_switcher_two"));
        group(COMMON + "ShadowLayout", "search_shadow_content", labels, part("android.widget.ImageView", "input_icon"));
        return labels;
    }

    private static void expect(View v, CompatibleLayout.Effect expected) {
        CompatibleLayout.Effect actual = null;
        for (CompatibleLayout rule : CompatibleLayout.RULES) {
            visited = 0;
            if (rule.matches(TREE, v)) {
                if (actual != null) throw new AssertionError("Overlapping fingerprints");
                actual = rule.effect;
            }
            if (visited > 5) throw new AssertionError("Looked beyond the bounded structural signature");
        }
        if (actual != expected) throw new AssertionError("Expected " + expected + ", got " + actual);
        checks++;
    }

    private static void visibility(CompatibleLayout.HideLease lease, int host, boolean hide, int expected, boolean owned) {
        if (lease.next(host, hide) != expected || lease.ownsVisibility() != owned) throw new AssertionError("Visibility ownership");
        checks++;
    }

    public static void main(String[] args) {
        expect(rich(), CompatibleLayout.Effect.SEARCH_AD);
        expect(hatch(), CompatibleLayout.Effect.SEARCH_AD);
        expect(hot(), CompatibleLayout.Effect.SUGGESTION);
        expect(related(), CompatibleLayout.Effect.SUGGESTION);
        expect(prompt(), CompatibleLayout.Effect.SEARCH_LABEL);
        expect(null, null);
        View v = rich(); v.id = null; expect(v, null);
        v = rich(); v.id = "android:id/native_search_top_ad_view"; expect(v, null);
        v = rich(); v.type = "other.NativeSearchTopAdRichMediaAppView"; expect(v, null);
        v = rich(); v.children[1].type = "store.OrdinaryAppView"; expect(v, null);
        v = rich(); v.children[3] = part(VIEW, "divider_top"); expect(v, null);
        v = hatch(); v.children = rich().children; expect(v, null);
        v = hot(); v.children = new View[]{v.children[0], v.children[1], part(TEXT, "search_history")}; expect(v, null);
        v = related(); v.children[0].id = PKG + "history_section"; expect(v, null);
        v = related(); v.children[0].children[1].id = PKG + "history_list"; expect(v, null);
        v = prompt(); v.children[0].type = "android.widget.EditText"; expect(v, null);
        v = prompt(); v.children[1] = v.children[0]; expect(v, null);
        v = prompt(); v.parent = null; expect(v, null);
        v = prompt(); v.parent.id = PKG + "account_panel"; expect(v, null);
        int visible = 0, invisible = 4, gone = 8;
        CompatibleLayout.HideLease lease = new CompatibleLayout.HideLease(visible, gone);
        visibility(lease, visible, false, visible, false); // Disabled / no readable config from startup.
        visibility(lease, gone, true, gone, false);        // Host already hid it: do not own it.
        visibility(lease, gone, false, gone, false);
        visibility(lease, visible, true, gone, true);      // Verified + enabled.
        visibility(lease, gone, true, gone, true);         // No repeated writes on subsequent layout.
        visibility(lease, gone, false, visible, false);    // Disabled / unreadable / fingerprint lost / detach.
        visibility(lease, visible, true, gone, true);
        visibility(lease, invisible, false, invisible, false); // Do not overwrite a new host value.
        visibility(lease, visible, true, gone, true);
        visibility(lease, invisible, true, invisible, false);   // Reused while enabled: drop ownership.
        visibility(lease, gone, false, gone, false);
        System.out.println("CompatibleLayout: " + checks + " checks passed");
    }
}
