package io.github.marketlite;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Unknown-build presentation selectors. Names are evidence, never the decision by themselves. */
final class CompatibleLayout {
    enum Effect { SEARCH_AD, SUGGESTION, SEARCH_LABEL }
    private enum Kind { AD, HOT, RELATED, LABEL }
    static final String STORE = "com.xiaomi.market.";
    private static final String AD = STORE + "common.component.search_app_top_ad.";
    private static final String SEARCH = STORE + "business_ui.search.view.";
    static final List<String> XML_ROOTS = Collections.unmodifiableList(Arrays.asList(
            AD + "NativeSearchTopAdRichMediaAppView", AD + "NativeSearchTopAdHatchMediaAppView",
            SEARCH + "HorizontalHotWordsView", SEARCH + "RelatedSearchView", STORE + "widget.SearchTextViewSwitcher"));
    static final int MAX_CHILDREN = 8, MAX_EDGES = 12;

    // Split Android entries and Java names into whole words: Ad / AD are evidence, Adapter,
    // shadow, download, aladdin and header are not. The Android adapter caches these immutable keys.
    private static final Pattern WORD = Pattern.compile("[A-Z]+(?=[A-Z][a-z]|[^A-Za-z]|$)|[A-Z]?[a-z]+|[A-Z]+|[0-9]+");
    static final class Name {
        final String raw;
        final Set<String> words;
        final boolean store, searchPackage, protectedPackage;
        Name(String raw) {
            this.raw = raw;
            int dot = raw.lastIndexOf('.');
            store = raw.startsWith(STORE);
            words = tokens(raw.substring(dot + 1));
            Set<String> pkg = store ? tokens(raw.substring(STORE.length(), Math.max(STORE.length(), dot))) : Collections.emptySet();
            searchPackage = pkg.contains("search");
            protectedPackage = protectedWords(pkg);
        }
        private static Set<String> tokens(String text) {
            if (text.isEmpty() || text.length() > 192) return Collections.emptySet();
            Set<String> result = new HashSet<>();
            Matcher it = WORD.matcher(text);
            while (it.find()) result.add(it.group().toLowerCase(Locale.ROOT));
            return result;
        }
        boolean has(String word) { return words.contains(word); }
        boolean any(String... values) { for (String v : values) if (has(v)) return true; return false; }
    }

    interface Tree<V> {
        Name type(V view);
        // Only store-owned :id entries are returned. Empty == NO_ID; null == foreign or unresolved.
        Name id(V view);
        boolean group(V view);         // A real container, even when its contents must remain opaque.
        boolean recyclerContainer(V view); // Real framework/library base class; never inspect a recycler's children.
        boolean passive(V view);       // No click/focus/accessibility semantics; decoration/wrapper only.
        boolean displayText(V view);   // Actual non-editable, non-selectable, non-interactive display label.
        int count(V view);
        V child(V view, int index);
        V parent(V view);
    }

    static final class Match<V> {
        final Effect effect;
        final V first, second, row;    // Semantic slots; optional verified single-child Recycler row for AD only.
        Match(Effect effect, V first, V second, V row) {
            this.effect = effect; this.first = first; this.second = second; this.row = row;
        }
    }

    static final class Probe<V> {
        final Match<V> match;
        final boolean incomplete;
        private Probe(Match<V> match, boolean incomplete) { this.match = match; this.incomplete = incomplete; }
        private static final Probe<?> NO = new Probe<>(null, false), WAIT = new Probe<>(null, true);
        // Immutable empty outcomes contain no V. An ambiguous/unsafe candidate is NOT retryable.
        @SuppressWarnings("unchecked") static <V> Probe<V> empty(boolean partial) { return (Probe<V>) (partial ? WAIT : NO); }
    }

    private static final Set<String> PROTECTED = new HashSet<>(Arrays.asList(
            "history", "recent", "recents", "download", "downloads", "downloading", "install", "installer", "uninstall", "update", "updates", "task", "tasks", "queue",
            "security", "secure", "safe", "safety", "risk", "warning", "danger", "virus", "antivirus", "malware", "permission", "permissions", "privacy",
            "account", "login", "auth", "verify", "verification", "password", "credential", "payment", "otp", "edit", "editable", "input"));
    private static boolean protectedWords(Set<String> words) { return !Collections.disjoint(PROTECTED, words); }
    private static boolean unsafe(Name n) {
        return n == null || n.protectedPackage || protectedWords(n.words) || n.any("result", "results", "action", "button");
    }
    private static boolean ad(Name n) { return n.any("ad", "ads", "advert", "advertisement", "sponsored"); }
    private static boolean hot(Name n) {
        return n.any("hotword", "hotwords") || n.has("hot") && n.any("word", "words", "keyword", "keywords");
    }
    private static boolean switcher(Name n) { return n.any("switcher", "flipper", "carousel", "rotator"); }
    private static boolean container(Name n) { return n.any("root", "card", "container", "panel", "block", "section", "layout"); }

    /** Cheap seed for XML discovery. No child walk, View text, list data, class enumeration or nearest-name score. */
    static boolean candidate(Name type, Name id) {
        // <include> can assign the actual root ID after createView returns. A strong type can
        // nominate such a view, but cannot match or change it until its attached ID is proved.
        if (id != null && id.raw.isEmpty() && rootType(type))
            return hot(type) || type.has("related") || switcher(type) || ad(type) && (type.has("search") || type.searchPackage);
        return kind(type, id) != null;
    }
    private static boolean rootType(Name type) {
        return type != null && type.store && !unsafe(type) && !type.any("recycler", "recycle", "adapter", "scroll", "item", "list");
    }
    private static Kind kind(Name type, Name id) {
        if (!rootType(type) || unsafe(id) || id.raw.isEmpty() || id.any("recycler", "recycle", "scroll", "item", "list")) return null;
        if (!(ad(id) || hot(id) || id.has("related") || switcher(id) || container(id))) return null;
        boolean a = ad(id) || ad(type), h = hot(id) || hot(type);
        boolean r = id.has("related") || type.has("related"), l = switcher(id) || switcher(type);
        // A named search-guide container can nominate a hot-word strip, not a whole guide page:
        // the strip's independent label + specifically hot-word scrolling component must still be present.
        if (!h && !r && (type.has("guide") || id.has("guide")) && container(id)) h = true;
        if ((a ? 1 : 0) + (h ? 1 : 0) + (r ? 1 : 0) + (l ? 1 : 0) != 1) return null;
        return a ? Kind.AD : h ? Kind.HOT : r ? Kind.RELATED : Kind.LABEL;
    }

    static <V> Match<V> select(Tree<V> tree, V root, boolean ads, boolean suggestions) {
        return probe(tree, root, ads, suggestions).match;
    }
    static <V> Probe<V> probe(Tree<V> tree, V root, boolean ads, boolean suggestions) {
        if (root == null || (!ads && !suggestions)) return Probe.empty(false);
        Name type = tree.type(root), id = tree.id(root);
        Kind kind = kind(type, id);
        if (kind == null || !(kind == Kind.AD ? ads : suggestions)) return Probe.empty(false);
        V parent = tree.parent(root);
        if (!searchScene(tree, type, id, parent)) return Probe.empty(false);
        if (kind == Kind.LABEL && !searchBar(tree, parent, root)) return Probe.empty(false);
        Evidence<V> evidence = new Evidence<>(kind);
        if (!evidence.read(tree, root, false)) return Probe.empty(false);
        if (evidence.emptyWrapper || evidence.first == null || evidence.second == null) return Probe.empty(true);
        Effect effect = kind == Kind.AD ? Effect.SEARCH_AD : kind == Kind.LABEL ? Effect.SEARCH_LABEL : Effect.SUGGESTION;
        V row = kind == Kind.AD ? singleAdRow(tree, root, parent) : null;
        return new Probe<>(new Match<>(effect, evidence.first, evidence.second, row), false);
    }

    private static <V> V singleAdRow(Tree<V> tree, V card, V wrapper) {
        if (wrapper == null || !neutralWrapper(tree, wrapper, tree.type(wrapper), tree.id(wrapper), true)) return null;
        V list = tree.parent(wrapper);
        // Only the actual item directly below a RecyclerView, never a result list, header or sibling.
        return list != null && tree.recyclerContainer(list) && tree.count(wrapper) == 1 && tree.child(wrapper, 0) == card ? wrapper : null;
    }

    private static <V> boolean searchScene(Tree<V> tree, Name root, Name rootId, V parent) {
        boolean search = root.searchPackage || root.has("search") || rootId.has("search");
        // A store search package/root or a nearby store search container is required. A search
        // result *list* is a legitimate parent of an ad, but a history/task/security section isn't.
        for (int i = 0; parent != null && i < 2; i++, parent = tree.parent(parent)) {
            Name t = tree.type(parent), id = tree.id(parent);
            if (protectedScene(t) || protectedScene(id)) return false;
            search |= (t.store && (t.searchPackage || t.has("search"))) || (id != null && id.has("search"));
        }
        return search;
    }
    private static boolean protectedScene(Name n) {
        // The verified home search bar can live in main_search_with_download; that bar is not a download task.
        return n != null && !"main_search_with_download".equals(n.raw) && (n.protectedPackage || protectedWords(n.words));
    }
    private static <V> boolean searchBar(Tree<V> tree, V parent, V root) {
        if (parent == null) return false;
        if (neutralWrapper(tree, parent, tree.type(parent), tree.id(parent))) {
            if (tree.count(parent) != 1 || tree.child(parent, 0) != root) return false;
            parent = tree.parent(parent);
            if (parent == null) return false;
        }
        Name t = tree.type(parent), id = tree.id(parent);
        return t.store && !unsafe(t) && !unsafe(id) && id.has("search")
                && (t.has("shadow") && id.has("shadow") || t.has("search") && t.has("bar") && id.any("bar", "panel"));
    }

    private static <V> boolean neutralWrapper(Tree<V> tree, V view, Name type, Name id) {
        return neutralWrapper(tree, view, type, id, false);
    }
    private static <V> boolean neutralWrapper(Tree<V> tree, V view, Name type, Name id, boolean row) {
        boolean base = "android.widget.FrameLayout".equals(type.raw) || "android.widget.LinearLayout".equals(type.raw)
                || row && ("android.widget.RelativeLayout".equals(type.raw) || "androidx.constraintlayout.widget.ConstraintLayout".equals(type.raw));
        if (id == null || !base || !tree.passive(view)) return false;
        return id.raw.isEmpty() || "wrapper".equals(id.raw) || "content_wrapper".equals(id.raw) || "layout_wrapper".equals(id.raw)
                || "inner_container".equals(id.raw) || row && ("item_wrapper".equals(id.raw) || "row_wrapper".equals(id.raw) || "item_container".equals(id.raw));
    }
    private static <V> boolean decoration(Tree<V> tree, V view, Name type, Name id) {
        boolean basic = "android.view.View".equals(type.raw) || "android.widget.Space".equals(type.raw);
        return (basic || "android.widget.ImageView".equals(type.raw)) && tree.passive(view)
                && (basic && id.raw.isEmpty() || id.any("divider", "separator", "spacer", "decoration", "decor", "background"));
    }
    private static <V> boolean label(Tree<V> tree, V v, Name t) {
        return (t.store || "android.widget.TextView".equals(t.raw) || "androidx.appcompat.widget.AppCompatTextView".equals(t.raw)
                || "miuix.appcompat.widget.AppCompatTextView".equals(t.raw)) && tree.displayText(v);
    }
    private static boolean recycler(Name t) {
        return t.store && t.any("recycle", "recycler") || "miuix.recyclerview.widget.RecyclerView".equals(t.raw)
                || "androidx.recyclerview.widget.RecyclerView".equals(t.raw);
    }

    /** Every child must be accounted for. Never descend into list contents, ad models or an unknown container. */
    private static final class Evidence<V> {
        final Kind kind;
        V first, second;
        int edges;
        boolean usedWrapper, emptyWrapper;
        Evidence(Kind kind) { this.kind = kind; }

        boolean read(Tree<V> tree, V group, boolean wrapped) {
            int count = tree.count(group);
            if (count < 0 || count > MAX_CHILDREN || (edges += count) > MAX_EDGES) return false;
            if (wrapped && count == 0) emptyWrapper = true; // Don't hide an unbound slot even if two other children match.
            for (int i = 0; i < count; i++) {
                V v = tree.child(group, i);
                if (v == null) return false;
                Name t = tree.type(v), id = tree.id(v);
                if (unsafe(t) || unsafe(id)) return false;
                if (neutralWrapper(tree, v, t, id)) {
                    if (wrapped || usedWrapper) return false;
                    usedWrapper = true;
                    if (!read(tree, v, true)) return false;
                    continue;
                }
                if (decoration(tree, v, t, id)) continue;
                boolean a, b;
                switch (kind) {
                    case AD:
                        // A dedicated ad-app/media child + a distinct presentation list, not just a divider/banner ID.
                        a = tree.group(v) && t.store && (ad(t) || ad(id)) && t.any("app", "media", "creative") && id.any("app", "media", "creative");
                        b = tree.group(v) && recycler(t) && (id.any("recycler", "recycle") || id.has("list") && id.any("app", "media", "creative"));
                        if ("data_tips".equals(id.raw) && label(tree, v, t)) continue;
                        break;
                    case HOT:
                        a = (t.store && t.has("label") && tree.group(v) || label(tree, v, t)) && id.any("label", "title");
                        b = tree.group(v) && hot(id) && id.any("scroll", "recycler", "recycle", "list") &&
                                (t.store && hot(t) && t.any("scroll", "recycler", "recycle", "list") || recycler(t)
                                        || "android.widget.HorizontalScrollView".equals(t.raw));
                        break;
                    case RELATED:
                        a = id.has("related") && id.any("title", "label") && label(tree, v, t);
                        b = tree.group(v) && id.has("related") && id.any("recycle", "recycler", "list") && recycler(t);
                        break;
                    default:
                        if (!label(tree, v, t) || !id.has("search") || !(switcher(id) || id.any("label", "text", "prompt", "hint"))) return false;
                        a = id.any("one", "first", "1"); b = id.any("two", "second", "2");
                }
                if (a == b) return false; // Neither, or ambiguous: never hide unknown business content.
                if (a) { if (first != null || v == second) return false; first = v; }
                else { if (second != null || v == first) return false; second = v; }
            }
            return true;
        }
    }

    interface Transforms<V, T> { T get(V v); void set(V v, T value); boolean plain(T value); }

    /** Per-switcher identity lease: restore the two proven objects, not the current child indices. */
    static final class LabelLease<V, T> {
        final Transforms<V, T> access;
        final T marker;
        V first, second;
        T beforeFirst, beforeSecond;
        LabelLease(Transforms<V, T> access, T marker) { this.access = access; this.marker = marker; }
        boolean apply(V a, V b) {
            if (a == null || b == null || a == b) { restore(); return false; }
            if (first == a && second == b) {
                if (access.get(a) == marker && access.get(b) == marker) return true;
                restore(); return false; // Host replaced one of our transforms: leave its change alone.
            }
            restore();
            T x = access.get(a), y = access.get(b);
            if (!access.plain(x) || !access.plain(y)) return false;
            first = a; second = b; beforeFirst = x; beforeSecond = y;
            try { access.set(a, marker); access.set(b, marker); return true; }
            catch (RuntimeException | LinkageError failed) { restore(); return false; }
        }
        void restore() {
            restore(first, beforeFirst); restore(second, beforeSecond);
            first = second = null; beforeFirst = beforeSecond = null;
        }
        private void restore(V view, T original) {
            try { if (view != null && access.get(view) == marker) access.set(view, original); }
            catch (RuntimeException | LinkageError ignored) { /* Recycled view may no longer be usable. */ }
        }
    }

    /** At most three one-shot local callbacks per attach/settings epoch; no layout listener for partials. */
    static final class LateBind {
        private static final int[] DELAYS_MS = {32, 160, 800};
        private int used;
        private boolean queued;
        int arm(Probe<?> p) {
            if (!p.incomplete || queued || used == DELAYS_MS.length) return -1;
            queued = true; return DELAYS_MS[used++];
        }
        boolean take() { boolean wasQueued = queued; queued = false; return wasQueued; }
        void reset() { queued = false; used = 0; }
    }

    interface Geometry<V, P> {
        P params(V view);
        int read(P params, int field);
        void write(P params, int field, int value);
        void changed(V view);
    }

    /** Only height/top/bottom are borrowed. Never reinstall an old LayoutParams, reclaim a host
     * edit or re-collapse the replacement params of a recycled row during the same ownership. */
    static final class CollapseLease<V, P> {
        static final int HEIGHT = 0, TOP = 1, BOTTOM = 2;
        private final Geometry<V, P> access;
        private final int[] before = new int[3];
        private V owner;
        private P params;
        private int owned;
        CollapseLease(Geometry<V, P> access) { this.access = access; }
        void target(V next) {
            if (next == owner) { observe(); return; }
            restore();
            if (next == null) return;
            owner = next; params = access.params(next);
            if (params == null) return;
            for (int i = HEIGHT; i <= BOTTOM; i++) {
                before[i] = access.read(params, i);
                if (before[i] != 0) { owned |= 1 << i; access.write(params, i, 0); }
            }
            if (owned != 0) access.changed(next); else params = null;
        }
        private void observe() {
            if (owned == 0) return;
            if (access.params(owner) != params) { owned = 0; params = null; return; }
            for (int i = HEIGHT; i <= BOTTOM; i++)
                if ((owned & (1 << i)) != 0 && access.read(params, i) != 0) owned &= ~(1 << i);
        }
        void restore() {
            try {
                observe();
                if (owned != 0) {
                    for (int i = HEIGHT; i <= BOTTOM; i++) if ((owned & (1 << i)) != 0) access.write(params, i, before[i]);
                    access.changed(owner);
                }
            } finally { owner = null; params = null; owned = 0; }
        }
    }

    /** Own only an actual visible -> gone write; restore only if the written value still holds. */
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
}
