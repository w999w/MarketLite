package io.github.marketlite;

import static io.github.marketlite.CompatibleLayout.Effect.*;
import java.util.Arrays;

/** Structural fixtures from the verified store's XML + synthetic drift/negative cases. No user-visible strings. */
public final class CompatibleLayoutTest {
    private static final String ID = "com.xiaomi.market:id/", AD = "com.xiaomi.market.common.component.search_app_top_ad.";
    private static final String SEARCH = "com.xiaomi.market.business_ui.search.view.", COMMON = "com.xiaomi.market.common.view.";
    private static final String TEXT = "android.widget.TextView", VIEW = "android.view.View", FRAME = "android.widget.FrameLayout";
    private static int checks, childrenRead, keysRead;

    private static class View {
        String type, id;
        boolean interactive, group;
        Object transform;
        View parent;
        View[] children;
        View(String type, String id, View[] children) {
            this.type = type; this.id = id == null ? null : ID + id; group = children != null; setChildren(children);
        }
        void setChildren(View... kids) { children = kids; if (kids != null) for (View child : kids) child.parent = this; }
    }
    private static View group(String type, String id, View... children) { return new View(type, id, children); }
    // Lists/ad bodies are opaque: consulting their child count or visiting their contents is a failure.
    private static View part(String type, String id) { return new View(type, id, null); }
    private static View component(String type, String id) { View v = part(type, id); v.group = true; return v; }
    private static View decor(String id) { return part(VIEW, id); }
    private static final CompatibleLayout.Tree<View> TREE = new CompatibleLayout.Tree<View>() {
        @Override public CompatibleLayout.Name type(View v) { keysRead++; return new CompatibleLayout.Name(v.type); }
        @Override public CompatibleLayout.Name id(View v) {
            keysRead++;
            return v.id == null ? new CompatibleLayout.Name("") : v.id.startsWith(ID) ? new CompatibleLayout.Name(v.id.substring(ID.length())) : null;
        }
        @Override public boolean group(View v) { return v.group; }
        @Override public boolean passive(View v) { return !v.interactive; }
        @Override public boolean displayText(View v) { return v.type.endsWith("TextView") && !v.interactive; }
        @Override public int count(View v) {
            if (v.children == null) throw new AssertionError("Inspected opaque content: " + v.type);
            return v.children.length;
        }
        @Override public View child(View v, int i) { childrenRead++; return v.children[i]; }
        @Override public View parent(View v) { return v.parent; }
    };

    private static View rich() {
        return group(AD + "NativeSearchTopAdRichMediaAppView", "native_search_top_ad_view", decor("divider_top"),
                component(AD + "NativeSearchTopAdAppView", "app_view"), component(COMMON + "ListAppRecyclerView", "recycler_view"), decor("divider_bottom"));
    }
    private static View hatch() {
        return group(AD + "NativeSearchTopAdHatchMediaAppView", "native_search_top_ad_view",
                component(AD + "NativeSearchTopAdAppView", "app_view"), component(COMMON + "ListAppRecyclerView", "recycler_view"),
                part(TEXT, "data_tips"), decor("divider_bottom"));
    }
    private static View hot() {
        return group(SEARCH + "HorizontalHotWordsView", "hotwords_root", component("com.xiaomi.market.common.component.label.CommonLabelView", "label"),
                component(SEARCH + "HotWordsScrollView", "hotwords_scroll"));
    }
    private static View related() {
        return group(SEARCH + "RelatedSearchView", "search_related_recommend_root", group("android.widget.LinearLayout", null,
                part(TEXT, "search_related_recommend_title"), component("miuix.recyclerview.widget.RecyclerView", "search_related_recommend_recycle")));
    }
    private static View prompt() {
        View labels = group("com.xiaomi.market.widget.SearchTextViewSwitcher", "search_text_switcher",
                part(TEXT, "search_text_switcher_one"), part(TEXT, "search_text_switcher_two"));
        group(COMMON + "ShadowLayout", "search_shadow_content", labels, part("android.widget.ImageView", "input_icon"));
        return labels;
    }
    private static void check(boolean ok, String why) { if (!ok) throw new AssertionError(why); checks++; }
    private static boolean seed(View v) { return CompatibleLayout.candidate(TREE.type(v), TREE.id(v)); }
    private static CompatibleLayout.Match<View> expect(View v, CompatibleLayout.Effect expected, boolean ads, boolean suggestions) {
        keysRead = childrenRead = 0;
        CompatibleLayout.Match<View> m = CompatibleLayout.select(TREE, v, ads, suggestions);
        check((m == null ? null : m.effect) == expected, "Expected " + expected + ", got " + (m == null ? null : m.effect));
        if (childrenRead > CompatibleLayout.MAX_EDGES + 1) throw new AssertionError("Looked past the permitted wrapper/edge budget");
        return m;
    }
    private static CompatibleLayout.Match<View> expect(View v, CompatibleLayout.Effect expected) { return expect(v, expected, true, true); }
    private static void exactAndDrift() {
        View[] old = {rich(), hatch(), hot(), related(), prompt()};
        check(CompatibleLayout.XML_ROOTS.size() == 5, "keep all five constructor fast paths");
        for (View v : old) check(CompatibleLayout.XML_ROOTS.contains(v.type), "lost constructor: " + v.type);
        expect(old[0], SEARCH_AD); expect(old[1], SEARCH_AD); expect(old[2], SUGGESTION); expect(old[3], SUGGESTION); expect(old[4], SEARCH_LABEL);

        View v = rich(); v.type = "com.xiaomi.market.newui.widgets.PromoMediaPanelV2"; v.id = ID + "featured_search_top_AD_card_v2";
        v.children[1].type = "com.xiaomi.market.newui.widgets.NativeADAppTile";
        v.children[1].id = ID + "media_ad_app"; v.children[2].id = ID + "media_list";
        v.setChildren(v.children[2], part("android.widget.ImageView", "crest_decoration"), group(FRAME, "content_wrapper", v.children[1], decor("spacer_start")));
        check(!CompatibleLayout.XML_ROOTS.contains(v.type) && seed(v), "resource-token discovery even outside the old package path");
        expect(v, SEARCH_AD);
        v = hatch(); v.type = "com.xiaomi.market.ui.search.TopADCardV2"; v.id = null;
        check(seed(v), "include can assign its ID after the XML factory call"); expect(v, null);
        v.id = ID + "module_card"; expect(v, SEARCH_AD);

        v = hot(); v.type = "com.xiaomi.market.features.search.KeywordGuideBlock"; v.id = ID + "search_guide_section";
        v.setChildren(v.children[1], decor("divider"), v.children[0]); expect(v, SUGGESTION);
        v.type = "com.xiaomi.market.widgets.HotWordBand"; v.id = ID + "hot_word_root_v2"; expect(v, null); // No search scene.
        group(SEARCH + "SearchGuidePanel", "search_guide_panel", v); expect(v, SUGGESTION);
        v = related(); v.type = "com.xiaomi.market.features.search.RelatedQueriesPanelV2";
        View[] a = v.children[0].children; a[0].id = ID + "related_queries_label"; a[1].id = ID + "related_queries_list";
        v.setChildren(a[1], part("android.widget.Space", null), a[0]); expect(v, SUGGESTION);

        v = prompt(); View one = v.children[0], two = v.children[1];
        v.type = "com.xiaomi.market.widgets.SearchPromptCarouselV2"; v.id = ID + "search_prompt_carousel";
        one.id = ID + "home_search_prompt_first"; two.id = ID + "home_search_prompt_2";
        v.setChildren(two, decor("divider"), group(FRAME, null, one));
        CompatibleLayout.Match<View> m = expect(v, SEARCH_LABEL);
        check(m.first == one && m.second == two, "mask matched labels, never decoration or child indices");
        v = prompt(); View wrap = group(FRAME, "wrapper", v);
        group(COMMON + "SearchBarPanel", "search_bar_panel", wrap); expect(v, SEARCH_LABEL);
    }
    private static void negatives() {
        expect(null, null);
        View v = rich(); v.id = null; expect(v, null);
        v = rich(); v.id = "android:id/native_search_top_ad_view"; expect(v, null); check(!seed(v), "foreign ID");
        v = rich(); v.id = "com.xiaomi.market:layout/native_search_top_ad_view"; expect(v, null);
        v = rich(); v.type = "com.xiaomi.marketplace.search.SearchAdView"; expect(v, null); check(!seed(v), "lookalike package");
        v = rich(); v.children[1].type = COMMON + "OrdinaryAppView"; expect(v, null);
        v = rich(); v.children[2].id = "other:id/recycler_view"; expect(v, null);
        v = rich(); v.setChildren(v.children[1], v.children[1], v.children[2]); expect(v, null);
        v = rich(); v.setChildren(v.children[1], decor("divider_bottom")); expect(v, null);
        v = rich(); v.type = COMMON + "AdCard"; v.id = ID + "ad_card"; expect(v, null); // No independent search scene.
        for (String name : new String[]{"SearchAdapterPanel", "SearchHeaderPanel", "SearchShadowPanel", "SearchAladdinCard"}) {
            v = rich(); v.type = SEARCH + name; v.id = ID + "search_card"; expect(v, null); check(!seed(v), "substring is not an ad: " + name);
        }
        for (String name : new String[]{"OrdinarySearchResultCard", "SearchHistoryAdCard", "SearchDownloadTaskAdCard", "SearchSecurityAdCard", "SearchPermissionAdCard"}) {
            v = rich(); v.type = SEARCH + name; expect(v, null); check(!seed(v), "protected: " + name);
        }
        v = rich(); v.type = SEARCH + "HotWordsView"; expect(v, null); // Hot-word class and ad ID disagree.
        v = rich(); group(SEARCH + "DownloadTaskPanel", "download_task_section", v); expect(v, null);
        v = rich(); group(SEARCH + "SearchResultsList", "search_results", v); expect(v, SEARCH_AD); // Ad *in* results, not the results container.
        v = rich(); v.setChildren(v.children[1], v.children[2], part("android.widget.Button", "install_button")); expect(v, null);
        v = hot(); v.setChildren(v.children[0], v.children[1], part(TEXT, "search_history")); expect(v, null);
        v = hot(); v.setChildren(v.children[0], v.children[1], part(TEXT, "unknown_status")); expect(v, null);
        v = hot(); v.setChildren(v.children[0], v.children[1], decor("security_decoration")); expect(v, null);
        v = hot(); View interactive = decor("divider"); interactive.interactive = true; v.setChildren(v.children[0], v.children[1], interactive); expect(v, null);
        v = hot(); v.children[1].id = ID + "scroll"; expect(v, null); // Generic list/label isn't a hot-word component.
        v = related(); v.children[0].id = ID + "history_section"; expect(v, null);
        v = related(); v.children[0].id = ID + "unknown_wrapper"; expect(v, null);
        v = related(); v.children[0].id = "android:id/wrapper"; expect(v, null);
        v = related(); v.children[0].interactive = true; expect(v, null);
        v = related(); v.setChildren(group(FRAME, null, v.children[0])); expect(v, null);
        v = related(); v.children[0].children[1].id = ID + "history_list"; expect(v, null);
        v = rich(); v.children[1].group = false; expect(v, null); // A fake ad type that isn't a presentation container.
        v = hot(); v.children[1].group = false; expect(v, null); // A name alone does not make a scrolling group.
        v = prompt(); v.children[0].type = "unrelated.widgets.PlainTextView"; expect(v, null);
        v = prompt(); v.children[0].type = COMMON + "PromptTextView"; expect(v, SEARCH_LABEL);
        v = prompt(); v.children[0].type = "android.widget.EditText"; expect(v, null);
        v = prompt(); v.children[1].interactive = true; expect(v, null); // Selectable/editor/link/interactive in the Android adapter.
        v = prompt(); v.children[1].id = ID + "search_text_switcher_one"; expect(v, null);
        v = prompt(); v.children[1].id = ID + "search_prompt_first_second"; expect(v, null);
        v = prompt(); v.parent = null; expect(v, null);
        v = prompt(); v.parent.id = ID + "account_panel"; expect(v, null);
        v = prompt(); v.setChildren(v.children[0], v.children[1], part(TEXT, "search_prompt_third")); expect(v, null);
        v = prompt(); View w = group(FRAME, null, v, part(TEXT, "history_title")); group(COMMON + "ShadowLayout", "search_shadow_content", w); expect(v, null);
    }
    private static void boundsAndSwitches() {
        View v = rich(); View[] tooMany = new View[CompatibleLayout.MAX_CHILDREN + 1]; Arrays.fill(tooMany, decor("divider"));
        tooMany[0] = v.children[1]; tooMany[1] = v.children[2]; v.setChildren(tooMany); expect(v, null);
        check(childrenRead == 0, "overfull group rejected before reading a child");
        v = rich(); View[] inside = new View[8]; Arrays.fill(inside, decor("separator")); inside[0] = v.children[1]; inside[1] = v.children[2];
        v.setChildren(group(FRAME, null, inside), decor("divider"), decor("spacer"), decor("separator"), decor("divider")); expect(v, null);
        v = rich(); expect(v, null, false, false); check(keysRead == 0 && childrenRead == 0, "off/unreadable: no structural work");
        expect(v, null, false, true); check(childrenRead == 0, "disabled ad switch"); expect(hot(), null, true, false); expect(prompt(), null, true, false);
        expect(v, SEARCH_AD, true, false); expect(hot(), SUGGESTION, false, true);
    }
    private static void visibility(CompatibleLayout.HideLease lease, int host, boolean hide, int expected, boolean owned) {
        check(lease.next(host, hide) == expected && lease.ownsVisibility() == owned, "visibility ownership");
    }
    private static void restore() {
        int visible = 0, invisible = 4, gone = 8;
        CompatibleLayout.HideLease vis = new CompatibleLayout.HideLease(visible, gone);
        visibility(vis, visible, false, visible, false); visibility(vis, gone, true, gone, false); visibility(vis, gone, false, gone, false);
        visibility(vis, visible, true, gone, true); visibility(vis, gone, true, gone, true); visibility(vis, gone, false, visible, false);
        visibility(vis, visible, true, gone, true); visibility(vis, invisible, false, invisible, false);
        visibility(vis, visible, true, gone, true); visibility(vis, invisible, true, invisible, false); visibility(vis, gone, false, gone, false);
        Object original = new Object(), marker = new Object(), host = new Object();
        CompatibleLayout.Transforms<View, Object> access = new CompatibleLayout.Transforms<View, Object>() {
            public Object get(View v) { return v.transform; } public void set(View v, Object t) { v.transform = t; }
            public boolean plain(Object t) { return t == null || t == original; }
        };
        CompatibleLayout.LabelLease<View, Object> labels = new CompatibleLayout.LabelLease<>(access, marker);
        View v = prompt(), a = v.children[0], b = v.children[1]; a.transform = original;
        check(labels.apply(a, b) && a.transform == marker && b.transform == marker, "proven pair masked");
        labels.restore(); check(a.transform == original && b.transform == null, "settings off / evidence lost restores both original transforms");
        labels.apply(a, b); b.transform = host;
        check(!labels.apply(a, b) && a.transform == original && b.transform == host, "host transform is not overwritten");
        check(!labels.apply(a, b) && a.transform == original, "reject password/custom transforms atomically");
        b.transform = null; labels.apply(a, b); View c = part(TEXT, "search_text_switcher_one");
        check(labels.apply(c, b) && a.transform == original && c.transform == marker, "recycled pair releases old objects");
        CompatibleLayout.LabelLease<View, Object> other = new CompatibleLayout.LabelLease<>(access, new Object());
        check(!other.apply(c, b) && c.transform == marker, "do not steal another switcher's labels");
        labels.restore(); check(c.transform == null && b.transform == null, "detach restores replacement objects");
    }
    public static void main(String[] args) {
        exactAndDrift(); negatives(); boundsAndSwitches(); restore();
        System.out.println("CompatibleLayout: " + checks + " checks passed");
    }
}
