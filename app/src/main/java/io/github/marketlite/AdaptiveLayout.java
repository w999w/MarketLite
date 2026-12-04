package io.github.marketlite;

import java.util.ArrayList;
import java.util.List;

/** Fingerprints for presentation only. The caller supplies the one candidate widget, never a window. */
final class AdaptiveLayout {
    private AdaptiveLayout() {}
    static final String MARKET = "com.xiaomi.market", NAV = "miuix.bottomnavigation.BottomNavigator";
    static final String INPUT = MARKET + ".widget.ClearableAutoCompleteTextView";
    static final String PAGER = MARKET + ".common.component.pager.PagerTabContainer";
    static final String ENTRANCE = MARKET + ".ui.entrance.EntranceView", SEARCH_HOST = MARKET + ".widget.MainSearchContainer";
    static final String FEED = MARKET + ".business_ui.main.mine.ad.MineAdRecommendFragment";
    private static final String STORE_ID = MARKET + ":id/";
    static final int MAX_NODES = 96, MAX_DEPTH = 9, MAX_TABS = 7;
    enum Role { GROUP, FRAME, ROW, TEXT, IMAGE, EDIT }
    interface Tree<V> {
        String type(V v);
        /** Fully qualified resource name, empty for NO_ID, never an unqualified entry name. */
        String id(V v);
        boolean is(V v, Role role);
        boolean clickable(V v);
        boolean actionable(V v); // Includes long-click/focus actions; a media caption alone is not a second button.
        int count(V v);
        V child(V v,int i);
        V parent(V v);
        CharSequence title(V v);
        CharSequence description(V v);
        boolean passive(V v); // No input, focus, accessibility or click action of its own.
        boolean spacing(V v); // Horizontal layout space, not visible content.
        boolean graphicText(V v); // Text payload painted entirely by a replacement/image span.
    }

    private static <V> boolean id(Tree<V> t,V v,String... names) {
        String actual=t.id(v);
        if(!actual.startsWith(STORE_ID))return false;
        for(String name:names)if(actual.regionMatches(STORE_ID.length(),name,0,name.length())
                &&actual.length()==STORE_ID.length()+name.length())return true;
        return false;
    }
    private static <V> boolean below(Tree<V> t,V v,V root) {
        for(int i=0;v!=null&&i<=MAX_DEPTH;i++,v=t.parent(v))if(v==root)return true;
        return false;
    }
    private static <V> boolean collect(Tree<V> t,V v,int depth,List<V> out) {
        if(v==null||depth>MAX_DEPTH||out.size()>=MAX_NODES)return false;
        String type=t.type(v);
        if(type.endsWith("RecyclerView")||type.endsWith("ListView")||type.endsWith("GridView")||type.endsWith("WebView"))return false;
        out.add(v);int n=t.count(v);
        if(n>24)return false;
        for(int i=0;i<n;i++)if(!collect(t,t.child(v,i),depth+1,out))return false;
        return true;
    }
    // The widget namespace, ancestor role and qualified resource must all agree. No fuzzy substrings.
    static <V> boolean searchInput(Tree<V> t,V input) {
        if(input==null||!t.is(input,Role.EDIT)||!INPUT.equals(t.type(input))
                ||!("android:id/input".equals(t.id(input))||id(t,input,"search_input")))return false;
        boolean searchBox=false;
        V v=t.parent(input);
        for(int i=0;v!=null&&i<MAX_DEPTH;i++,v=t.parent(v)){
            if(!t.is(v,Role.GROUP))return false;
            if(id(t,v,"search_container","search_bar_content_view","search_shadow_content"))searchBox=true;
            String type=t.type(v);
            if(searchBox&&(type.equals(MARKET+".ui.ActionBarSearchViewH5")||type.equals(MARKET+".ui.ActionBarSearchViewNative"))
                    &&id(t,v,"search_panel","search_bar_panel"))return true;
        }
        return false;
    }
    // Called only from the exact recommendation Fragment's public onViewCreated(View, Bundle).
    // The adapter's list is opaque; inspecting or filtering individual applications is not a capability here.
    static <V> boolean mineFeed(Tree<V> t,V root,String owner) {
        if(!FEED.equals(owner)||root==null||!t.is(root,Role.FRAME)||(!t.id(root).isEmpty()&&!id(t,root,"mine_ad_container","mine_ad_feed_container")))return false;
        V group=root;
        for(int depth=0;depth<4&&t.count(group)==1;depth++){
            V c=t.child(group,0);if(!plainWrap(t,c))return false;group=c;
        }
        if(t.count(group)!=2)return false;
        boolean list=false,empty=false;
        for(int i=0;i<2;i++){
            V c=t.child(group,i);
            for(int depth=0;depth<4&&plainWrap(t,c)&&t.count(c)==1;depth++)c=t.child(c,0);
            if(("miuix.recyclerview.widget.RecyclerView".equals(t.type(c))||"androidx.recyclerview.widget.RecyclerView".equals(t.type(c)))&&id(t,c,"recycler_view","mine_ad_recycler_view"))list=true;
            else if(t.is(c,Role.GROUP)&&id(t,c,"empty_loading_view","mine_empty_loading_view"))empty=true;
            else return false;
        }
        return list&&empty;
    }
    private static <V> boolean plainWrap(Tree<V> t,V v) {
        return t.is(v,Role.GROUP)&&!t.clickable(v)&&t.id(v).isEmpty()&&
                ("android.widget.FrameLayout".equals(t.type(v))||"android.widget.LinearLayout".equals(t.type(v)));
    }
    static int bottomIndex(CharSequence text) {
        if(text==null||text.length()>12)return -1;
        switch(text.toString().trim()){
            case "首页":case "主页":case "首頁":return 0;
            case "短剧":case "短剧场":case "短劇":return 1;
            case "游戏":case "游戏中心":case "遊戲":return 2;
            case "小游戏":case "小游戏中心":case "小遊戲":return 3;
            case "我的":case "个人中心":return 4;
            default:return -1;
        }
    }
    private static int homeIndex(CharSequence text) {
        if(text==null||text.length()>16)return -1;
        switch(text.toString().trim()){
            case "推荐":case "推薦":return 0;case "榜单":case "排行榜":return 1;case "必备":case "必備":return 2;
            case "0.01影音VIP":case "0.01元影音VIP":case "影音VIP":return 3;case "金米奖":case "金米獎":return 4;case "看好片":return 5;
            case "分类":case "分類":return 6;case "软件":case "軟體":return 7;default:return -1;
        }
    }
    static final class Tab<V> {
        final V slot,button,title,icon;final int index;final String label,titleId,iconId;
        Tab(V slot,V button,V title,V icon,int index,String label,String titleId,String iconId){
            this.slot=slot;this.button=button;this.title=title;this.icon=icon;this.index=index;this.label=label;this.titleId=titleId;this.iconId=iconId;}
    }
    static final class Bar<V> {
        final V row,frame,overlay;final List<V> sleeves;final List<Tab<V>> tabs;
        Bar(V row,V frame,V overlay,List<V> sleeves,List<Tab<V>> tabs){this.row=row;this.frame=frame;this.overlay=overlay;this.sleeves=sleeves;this.tabs=tabs;}
    }
    private static String word(String s){return s.toLowerCase(java.util.Locale.ROOT).replace("_","");}
    private static String entry(String id){return id.startsWith(STORE_ID)?word(id.substring(STORE_ID.length())):"";}
    private static boolean navigationWord(String s){return s.contains("nav")||s.contains("tab")||s.contains("destination");}
    private static boolean navigator(String type){
        if(!type.startsWith("miuix.")&&!type.startsWith(MARKET+"."))return false;
        String name=word(type.substring(type.lastIndexOf('.')+1));String path=word(type);
        return NAV.equals(type)||((name.contains("navigator")||name.contains("navigation")||name.contains("navbar"))
                &&(name.contains("bottom")||path.contains("bottomnavigation")));
    }
    private static boolean storeOwner(String type){String n=word(type.substring(type.lastIndexOf('.')+1));
        return type.startsWith(MARKET+".")&&n.contains("bottom")&&navigationWord(n);}
    private static boolean scopeId(String id){String n=entry(id);return n.equals("tabcontainer")||n.equals("tabcontainerlayout")||
            (n.contains("bottom")&&navigationWord(n))||(n.contains("navigation")&&(n.endsWith("bar")||n.endsWith("host")||n.endsWith("container")));}
    private static boolean barId(String id){String n=entry(id);return scopeId(id)&&n.contains("bottom");}
    private static boolean partId(String id,boolean title){String n=entry(id);return navigationWord(n)&&(title?
            n.contains("title")||n.contains("label")||n.contains("text")||n.contains("caption"):
            n.contains("icon")||n.contains("image")||n.contains("glyph"));}
    private static String shortLabel(CharSequence s){if(s==null||s.length()>24)return "";String text=s.toString().trim();
        for(int i=0;i<text.length();i++)if(Character.isISOControl(text.charAt(i)))return "";return text;}
    static <V> boolean liveBottomTab(Tree<V> t,Tab<V> tab){
        return t.clickable(tab.button)&&below(t,tab.button,tab.slot)&&below(t,tab.title,tab.button)&&below(t,tab.icon,tab.button)
                &&tab.titleId.equals(t.id(tab.title))&&tab.iconId.equals(t.id(tab.icon))&&tab.label.contentEquals(t.title(tab.title));
    }
    private static <V> List<Tab<V>> bottomTabs(Tree<V> t,V row,List<V> nodes) {
        int n=t.count(row),seen=0;if(n<2||n>MAX_TABS)return null;
        List<Tab<V>> tabs=new ArrayList<>();java.util.Set<String> labels=new java.util.HashSet<>();
        String commonTitle=null,commonIcon=null;boolean repeated=true,semantic=true;
        for(int i=0;i<n;i++){
            V slot=t.child(row,i),button=null,title=null,icon=null;
            for(V c:nodes){
                if(!below(t,c,slot))continue;
                if(t.clickable(c)){if(button!=null)return null;button=c;}
                if(t.is(c,Role.EDIT))return null;
                if(t.is(c,Role.TEXT)){
                    String name=t.id(c);if(!name.startsWith(STORE_ID))return null;
                    if(!t.clickable(c)&&entry(name).contains("badge"))continue;
                    if(title!=null)return null;title=c;
                }else if(t.is(c,Role.IMAGE)){
                    String name=t.id(c);if(name.isEmpty()||(!t.clickable(c)&&entry(name).contains("badge")))continue;
                    if(!name.startsWith(STORE_ID)||icon!=null)return null;icon=c;
                }
            }
            if(button==null||title==null||!below(t,title,button)||icon==null||!t.is(button,Role.GROUP)||!below(t,icon,button))return null;
            CharSequence raw=t.title(title);String label=shortLabel(raw);int index=bottomIndex(label);
            if(label.isEmpty()||!labels.add(label)||(index>=0&&(seen&(1<<index))!=0))return null;
            if(index>=0)seen|=1<<index;String titleId=t.id(title),iconId=t.id(icon);
            if(commonTitle==null){commonTitle=titleId;commonIcon=iconId;}
            else repeated&=commonTitle.equals(titleId)&&commonIcon.equals(iconId);
            semantic&=partId(titleId,true)&&partId(iconId,false);
            // Never persist the text outside this local, attached witness or send it to a log.
            tabs.add(new Tab<>(slot,button,title,icon,index,raw.toString(),titleId,iconId));
        }
        // Both non-filterable bottom destinations must be present.
        return (seen&17)==17&&(semantic||repeated)?tabs:null;
    }
    // From a qualified bottom-container ID found at resume. The navigator's contents are opaque here;
    // registration must work even when its buttons have not been inflated or labelled yet.
    static <V> V navigatorIn(Tree<V> t,V scope){
        if(scope==null||!t.is(scope,Role.GROUP)||!scopeId(t.id(scope))&&!(storeOwner(t.type(scope))&&t.id(scope).startsWith(STORE_ID)))return null;
        Finder<V> f=new Finder<>();return f.visit(t,scope,0)?f.nav:null;
    }
    interface Band<V>{boolean lower(V v,boolean compactBar);}
    static boolean inLowerBand(int windowHeight,int top,int height,boolean bar){
        if(windowHeight<=0||height<=0||top>=windowHeight||(long)top+height<=0)return false;
        long bottom=(long)top+height;
        return bottom*4>=3L*windowHeight&&(!bar||(4L*height<=windowHeight&&2L*top>=windowHeight&&bottom<=windowHeight+windowHeight/8L));
    }
    /** Last resort on resume: only low, measured branches. Do not traverse scrolling/page content, label nodes or an entire window. */
    static <V> V lowerScope(Tree<V> t,V decor,Band<V> area){
        class Search{int visits;V found;
            boolean visit(V v,int depth){
                if(v==null||++visits>96||depth>10)return false;
                if(!t.is(v,Role.GROUP)||!area.lower(v,false))return true;
                String type=t.type(v),name=t.id(v);
                if(type.endsWith("RecyclerView")||type.endsWith("ListView")||type.endsWith("GridView")||type.endsWith("WebView")||type.contains("ViewPager")||type.contains("ScrollView"))return true;
                if((scopeId(name)||(storeOwner(type)&&name.startsWith(STORE_ID)))&&area.lower(v,true)){
                    if(found!=null)return false;found=v;return true;
                }
                int n=t.count(v);if(n>24)return false;for(int i=0;i<n;i++)if(!visit(t.child(v,i),depth+1))return false;return true;
            }
        }
        Search search=new Search();return search.visit(decor,0)?search.found:null;
    }
    private static final class Finder<V>{
        int visited;V nav;
        boolean visit(Tree<V> t,V v,int depth){
            if(v==null||++visited>32||depth>6)return false;
            String type=t.type(v);
            if(navigator(type)&&t.is(v,Role.GROUP)){if(nav!=null)return false;nav=v;return true;}
            if(type.endsWith("RecyclerView")||type.endsWith("ListView")||type.endsWith("GridView")||type.endsWith("WebView"))return false;
            int n=t.count(v);if(n>12)return false;
            for(int i=0;i<n;i++)if(!visit(t,t.child(v,i),depth+1))return false;
            return true;
        }
    }
    private static <V> boolean selectionOverlay(Tree<V> t,V v){
        String type=t.type(v),cls=word(type.substring(type.lastIndexOf('.')+1)),res=entry(t.id(v));
        if(t.clickable(v)||t.is(v,Role.TEXT)||t.is(v,Role.IMAGE)||cls.contains("hover")||res.contains("hover"))return false;
        boolean trusted=type.startsWith("miuix.")||type.startsWith(MARKET+".");
        return (trusted&&(cls.equals("overlayview")||cls.endsWith("$overlayview")||
                ((cls.contains("select")||cls.contains("active"))&&(cls.contains("overlay")||cls.contains("indicator")))))
                ||((trusted||type.equals("android.view.View"))&&navigationWord(res)&&(res.contains("select")||res.contains("active"))&&(res.contains("indicator")||res.contains("overlay")));
    }
    static final class Trace { String stage="owner"; }
    static <V> Bar<V> bottom(Tree<V> t,V nav){return bottom(t,nav,new Trace());}
    static <V> Bar<V> bottom(Tree<V> t,V nav,Trace trace) {
        trace.stage="owner";
        if(nav==null||!navigator(t.type(nav))||!t.is(nav,Role.GROUP))return null;
        boolean host=false,anchor=false;V v=t.parent(nav);
        for(int i=0;v!=null&&i<MAX_DEPTH;i++,v=t.parent(v)){
            String type=t.type(v),name=t.id(v);if(!type.startsWith(MARKET+".")&&!type.startsWith("android.")&&!type.startsWith("androidx.")&&!type.startsWith("miuix."))break;
            // An app-owned bottom role + a store resource (its own or an enclosing bar) is sufficient.
            // A platform wrapper needs the stronger store-qualified bottom-navigation resource role.
            if(storeOwner(type)){host=true;if(name.startsWith(STORE_ID))anchor=true;}
            if((type.startsWith(MARKET+".")||t.is(v,Role.FRAME))&&barId(name)){host=true;anchor=true;}
            if(host&&scopeId(name))anchor=true;if(host&&anchor)break;
        }
        if(!host||!anchor)return null;trace.stage="subtree bounds";
        List<V> nodes=new ArrayList<>();if(!collect(t,nav,0,nodes))return null;
        trace.stage="ambiguous roles";V row=null,overlay=null;List<Tab<V>> items=null;
        for(V c:nodes){
            if(t.is(c,Role.ROW)){
                List<Tab<V>> found=bottomTabs(t,c,nodes);
                if(found!=null){if(row!=null)return null;row=c;items=found;}
            }
            if(selectionOverlay(t,c)){
                if(overlay!=null)return null;overlay=c;
            }
        }
        trace.stage="title, icon or action row";if(row==null)return null;
        trace.stage="selection overlay";if(overlay==null||below(t,overlay,row))return null;
        trace.stage="shared native plate";
        V frame=t.parent(row);
        while(frame!=null&&frame!=nav&&!below(t,overlay,frame))frame=t.parent(frame);
        if(frame==null||frame==nav||!t.is(frame,Role.FRAME))return null;
        List<V> sleeves=new ArrayList<>();
        if(!sleeves(t,row,frame,sleeves)||!sleeves(t,overlay,frame,sleeves))return null;
        trace.stage="extra action branch"; // A native clickable plate itself is not an unrelated branch.
        for(V c:nodes)if(t.clickable(c)&&c!=frame&&below(t,c,frame)&&c!=row&&!below(t,c,row))return null;
        return new Bar<>(row,frame,overlay,sleeves,items);
    }
    private static <V> boolean sleeves(Tree<V> t,V child,V frame,List<V> out) {
        for(V v=t.parent(child);v!=frame;v=t.parent(v)){
            if(v==null||!plainWrap(t,v)||t.count(v)!=1)return false;out.add(v);
        }
        return true;
    }
    // Only cross non-interactive layout sleeves. In particular, never inspect search results,
    // download buttons, a detail pager, or an unrelated item's children to obtain a header role.
    private static <V> boolean sleeve(Tree<V> t,V v){
        String type=t.type(v);
        return ("android.widget.FrameLayout".equals(type)||"android.widget.LinearLayout".equals(type)||"android.widget.RelativeLayout".equals(type))
                &&t.passive(v)&&(t.id(v).isEmpty()||id(t,v,"wrapper","content_wrapper","layout_wrapper","inner_container","tab_wrapper","entrance_wrapper"));
    }
    static <V> boolean headerScope(Tree<V> t,V v,boolean orchard){
        return v!=null&&(orchard?SEARCH_HOST.equals(t.type(v))&&t.is(v,Role.GROUP)&&id(t,v,"search_view_container"):
                t.is(v,Role.FRAME)&&id(t,v,"sticky_header_wrapper","home_sticky_header_wrapper"));
    }
    static <V> V headerOwner(Tree<V> t,V candidate,boolean orchard){
        for(int d=0;candidate!=null&&d<MAX_DEPTH;d++,candidate=t.parent(candidate))if(headerScope(t,candidate,orchard))return candidate;
        return null;
    }
    private static <V> boolean branches(Tree<V> t,V root,int depth,List<V> out){
        int n=t.count(root);if(n>24||depth>MAX_DEPTH||out.size()+n>MAX_NODES)return false;
        for(int i=0;i<n;i++){if(out.size()>=MAX_NODES)return false;V v=t.child(root,i);out.add(v);if(sleeve(t,v)&&!branches(t,v,depth+1,out))return false;}
        return true;
    }
    private static <V> boolean observeBranches(Tree<V> t,V root,List<V> out,List<V> watched){
        boolean complete=branches(t,root,0,out);watched.addAll(out);return complete; // A partial subtree may be replaced after this layout.
    }
    private static <V> V unique(Tree<V> t,List<V> nodes,String type,String... names){
        V found=null;for(V v:nodes)if(id(t,v,names)){if(found!=null||!type.equals(t.type(v)))return null;found=v;}return found;
    }
    private static <V> boolean orchardMark(Tree<V> t,V v){
        return id(t,v,"orchard_water_button_layout")&&t.is(v,Role.GROUP)||id(t,v,"orchard_tag_img")&&t.is(v,Role.IMAGE);
    }
    // Skip only exclusive neutral sleeves when comparing siblings. A matching ID in another page,
    // another branch of the search box, or inside a download/settings control is not a peer.
    private static <V> V peerParent(Tree<V> t,V v,V stop){V p=t.parent(v);
        while(p!=null&&p!=stop&&sleeve(t,p)&&t.count(p)==1)p=t.parent(p);return p;}
    private static <V> boolean standardMedia(Tree<V> t,V entrance,V icon,V gif,V lottie,List<V> layers){
        if(!"android.widget.ImageView".equals(t.type(icon))||!"android.widget.ImageView".equals(t.type(gif))||
                !(MARKET+".ui.SafeLottieAnimationView").equals(t.type(lottie)))return false;
        V frame=peerParent(t,gif,entrance);
        if(frame==null||frame==entrance||!"android.widget.FrameLayout".equals(t.type(frame))||!sleeve(t,frame)||
                frame!=peerParent(t,lottie,entrance)||t.count(frame)!=2||peerParent(t,frame,entrance)!=peerParent(t,icon,entrance))return false;
        for(V v:layers)if(!below(t,icon,v)&&!below(t,gif,v)&&!below(t,lottie,v))return false;
        return true;
    }
    /** Prove either an explicitly marked orchard or the standard home activity media slot. The
     * latter is not proof that the campaign is an orchard and never implies an official setting. */
    static <V> V orchard(Tree<V> t,V scope,List<V> watched){return orchard(t,scope,watched,new Trace());}
    static <V> V orchard(Tree<V> t,V scope,List<V> watched,Trace trace){
        trace.stage="pending: search owner";if(!headerScope(t,scope,true))return null;
        List<V> top=new ArrayList<>(),barParts=new ArrayList<>(),layers=new ArrayList<>();
        trace.stage="pending: search bar";if(!observeBranches(t,scope,top,watched))return null;
        V bar=unique(t,top,"android.widget.RelativeLayout","main_search_with_download");
        if(bar==null||!observeBranches(t,bar,barParts,watched))return null;
        trace.stage="pending: entrance/search/download peers";
        V entrance=unique(t,barParts,ENTRANCE,"entrance"),search=unique(t,barParts,MARKET+".widget.MainSearchView","search_view"),
                download=unique(t,barParts,MARKET+".widget.DownloadWithCheckin","download_with_checkin");
        if(entrance==null||!t.is(entrance,Role.GROUP)||search==null||download==null)return null;
        V group=peerParent(t,entrance,bar);
        if(group==null||group!=peerParent(t,search,bar)||group!=peerParent(t,download,bar))return null;
        trace.stage="pending: media layers";if(!observeBranches(t,entrance,layers,watched))return null;
        V icon=null,gif=null,lottie=null;boolean marked=false;
        for(V v:barParts)if(orchardMark(t,v)&&peerParent(t,v,bar)==group)marked=true;
        V outer=peerParent(t,bar,scope);for(V v:top)if(orchardMark(t,v)&&peerParent(t,v,scope)==outer)marked=true;
        for(V v:layers){
            if(sleeve(t,v))continue;
            if(id(t,v,"entrance_icon")&&t.is(v,Role.IMAGE)&&icon==null)icon=v;
            else if(id(t,v,"entrance_gif")&&t.is(v,Role.IMAGE)&&gif==null)gif=v;
            else if(id(t,v,"entrance_lottie")&&lottie==null&&(t.is(v,Role.IMAGE)||(MARKET+".ui.SafeLottieAnimationView").equals(t.type(v))))lottie=v;
            else if(id(t,v,"orchard_tag_img")&&t.is(v,Role.IMAGE))marked=true;
            else return null;
            if(t.actionable(v)||t.is(v,Role.EDIT)){trace.stage="pending: interactive media child";return null;}
        }
        if(icon==null||gif==null||lottie==null)return null;
        boolean frame=false;for(V p=t.parent(gif);p!=null&&p!=entrance;p=t.parent(p))frame|=t.is(p,Role.FRAME);
        if(!frame)return null;
        if(!marked){
            trace.stage="pending: standard home peers";
            V setting=unique(t,barParts,"android.widget.ImageView","setting_icon"),
                    elder=unique(t,barParts,MARKET+".widget.ElderDownloadView","elder_download_view_with_text");
            if(setting==null||elder==null||group!=peerParent(t,setting,bar)||group!=peerParent(t,elder,bar))return null;
            trace.stage="pending: standard home media";if(!standardMedia(t,entrance,icon,gif,lottie,layers))return null;
        }
        trace.stage=marked?"matched: explicit orchard":"matched: standard home activity slot";
        // Collapse only the dedicated branch (including any exclusive fixed-width sleeve), never its bar or peers.
        V target=entrance;for(V p=t.parent(target);p!=null&&p!=bar&&sleeve(t,p)&&t.count(p)==1;p=t.parent(target))target=p;
        return target;
    }

    interface HeaderState<V>{boolean active(V v);boolean visible(V v);boolean occupies(V v);}
    static final class HomeCell<V>{
        final V slot,before;final List<V> parts=new ArrayList<>();V button;int index=-1;boolean needsTitle;
        HomeCell(V slot,V before){this.slot=slot;this.before=before;}
    }
    static final class Home<V>{
        final V pager,row;final List<HomeCell<V>> cells=new ArrayList<>();Home(V pager,V row){this.pager=pager;this.row=row;}
        boolean needsModelTitles(){for(HomeCell<V> c:cells)if(c.needsTitle)return true;return false;}
        // Never map titles by ordinal alone. Every adapter tab must resolve to the identical
        // live native slot/button and at least two distinct independent view roles must agree.
        void modelTitles(List<V> nativeTabs,List<CharSequence> titles){
            for(HomeCell<V> c:cells)if(c.needsTitle)c.index=-1; // Rebind: never keep a previously inferred channel.
            if(nativeTabs.size()!=cells.size()||titles.size()!=cells.size())return;int agrees=0;
            for(int i=0;i<cells.size();i++){HomeCell<V> c=cells.get(i);V tab=nativeTabs.get(i);
                if(tab==null||tab!=c.slot&&tab!=c.button)return;int model=homeIndex(titles.get(i));
                if(c.index>=0){if(model==c.index)agrees|=1<<model;else if(!graphicOnly(titles.get(i)))return;}
                else if(!c.needsTitle&&model>=0)return; // A stale known model title conflicts with this live unknown/ambiguous cell.
            }
            if(Integer.bitCount(agrees)<2)return;
            for(int i=0;i<cells.size();i++){HomeCell<V> c=cells.get(i);if(c.needsTitle)c.index=homeIndex(titles.get(i));}
        }
        // Startup is a navigation action, stricter than hiding. A fresh, singly selected 推荐 and
        // independent 榜单 anchor distinguish launch from returning to an existing/restored page.
        V launchButton(Tree<V> t,HeaderState<V> state,int oneBased,int mask){
            if(oneBased<1||oneBased>8||(mask&(1<<(oneBased-1)))!=0)return null;
            int currents=0,rank=0,recommend=0,targets=0;V button=null;
            for(HomeCell<V> c:cells){boolean active=false;for(V v:c.parts)active|=state.active(v);
                if(c.index==0)recommend++;if(c.index==1)rank++;
                if(active){if(c.index!=0||!state.visible(c.slot)||c.button==null||!state.visible(c.button))return null;currents++;}
                if(c.index==oneBased-1){targets++;if(!active&&c.button!=null&&"android.widget.TextView".equals(t.type(c.button))&&
                        t.clickable(c.button)&&state.visible(c.slot)&&state.visible(c.button))button=c.button;}
            }
            return currents==1&&rank==1&&recommend==1&&targets==1?button:null;
        }
        List<V> hidden(HeaderState<V> state,int mask){
            List<V> hide=new ArrayList<>();boolean[] remove=new boolean[cells.size()];int seen=0,duplicates=0;boolean hasCurrent=false,any=false;
            for(HomeCell<V> c:cells)if(c.index>=0){int bit=1<<c.index;duplicates|=bit&seen;seen|=bit;}
            for(int i=0;i<cells.size();i++){
                HomeCell<V> c=cells.get(i);boolean active=false;for(V v:c.parts)active|=state.active(v);
                boolean visible=state.visible(c.slot)&&(c.button==null||state.visible(c.button));hasCurrent|=active&&visible;
                if(!active&&visible&&c.index>=0&&(mask&~duplicates&(1<<c.index))!=0){remove[i]=true;any=true;}
            }
            if(!hasCurrent||!any)return hide; // Without a native current destination, don't guess it.
            List<V> gaps=new ArrayList<>();boolean kept=false,filtered=false;
            for(int i=0;i<cells.size();i++){
                HomeCell<V> c=cells.get(i);if(c.before!=null)gaps.add(c.before);
                if(remove[i]||!state.occupies(c.slot)){if(remove[i])hide.add(c.slot);filtered=true;continue;}
                if(filtered){int end=gaps.size()-(kept?1:0);for(int j=0;j<end;j++)hide.add(gaps.get(j));}
                gaps.clear();filtered=false;kept=true;
            }
            if(filtered)hide.addAll(gaps); // No orphaned leading, trailing or doubled separator.
            return hide;
        }
    }
    static final class HomeLaunch {
        final int initial;final long until;boolean done;
        HomeLaunch(int setting,long now){initial=setting;until=now+6000;done=setting<1||setting>8;}
        boolean open(int setting,long now){if(setting!=initial||now>=until)done=true;return !done;}
        boolean claim(int setting,long now){boolean ready=open(setting,now);done=true;return ready;}
    }
    private static int namedHomeRole(String qualified){
        if(!qualified.startsWith(STORE_ID))return -1;String s=qualified.substring(STORE_ID.length());
        String prefix=s.startsWith("home_tab_")?"home_tab_":s.startsWith("pager_tab_")?"pager_tab_":null;if(prefix==null)return -1;
        s=s.substring(prefix.length());for(String tail:new String[]{"_icon","_title","_label"})if(s.endsWith(tail)){s=s.substring(0,s.length()-tail.length());break;}
        switch(s){case "recommend":return 0;case "rank":return 1;case "essential":case "must_have":return 2;
            case "video_vip":case "audio_video_vip":case "vip":return 3;case "gold_mi_award":case "jinmi_award":return 4;
            case "good_movies":case "good_movie":return 5;case "category":return 6;case "apps":return 7;default:return -1;}
    }
    private static int vote(int votes,int index){return index<0?votes:votes|(1<<index);}
    // Cell-local positive witnesses only. Position, observed width, a neighboring name, a generic
    // image or the fact that seven other roles matched do not identify an eighth destination.
    private static <V> void readCell(Tree<V> t,HomeCell<V> c){
        int votes=0,actions=0;boolean safe=true,hasText=false,allTextKnown=true,unknownDescription=false;StringBuilder joined=new StringBuilder();
        for(V v:c.parts){String name=t.id(v),type=t.type(v),n=entry(name)+" "+word(type.substring(type.lastIndexOf('.')+1));
            boolean text=t.is(v,Role.TEXT),image=t.is(v,Role.IMAGE),group=t.is(v,Role.GROUP);
            if(t.clickable(v)){actions++;c.button=v;}
            if((!name.isEmpty()&&!name.equals("?")&&!name.startsWith(STORE_ID))||t.is(v,Role.EDIT)||
                    !(type.startsWith("android.")||type.startsWith(MARKET+".")||type.startsWith("androidx.appcompat.")||type.startsWith("miuix."))||
                    !(text||image||group||"android.view.View".equals(type))||n.contains("security")||n.contains("permission")||n.contains("download")||n.contains("search")||n.contains("login")||n.contains("install")||n.contains("account")||n.contains("payment")||n.contains("check")||n.contains("switch")||n.contains("edit"))safe=false;
            CharSequence desc=t.description(v);int spoken=homeIndex(desc);unknownDescription|=spoken<0&&!graphicOnly(desc);
            votes=vote(vote(votes,namedHomeRole(name)),spoken);
            if(text){CharSequence value=t.title(v);if(graphicOnly(value)||t.graphicText(v))continue; // Replacement-span backing text is not a rendered title.
                hasText=true;int role=homeIndex(value);allTextKnown&=role>=0;votes=vote(votes,role);
                if(value.length()>32||joined.length()+value.length()>32)safe=false;else joined.append(value.toString().trim());}
        }
        int combined=homeIndex(joined);votes=vote(votes,combined);
        // A recycled role ID or old content description must not overrule new human copy.
        // Split native labels (e.g. price + VIP) are evidence only when their WHOLE title agrees.
        if(hasText?!allTextKnown&&combined<0:unknownDescription)safe=false;
        if(actions!=1){c.button=null;return;}for(V v:c.parts)if(!below(t,v,c.button)&&!below(t,c.button,v))safe=false;
        if(safe&&Integer.bitCount(votes)==1)c.index=Integer.numberOfTrailingZeros(votes);
        c.needsTitle=safe&&!hasText&&!unknownDescription&&votes==0;
    }
    private static boolean graphicOnly(CharSequence s){if(s==null)return true;if(s.length()>32)return false;
        for(int i=0;i<s.length();i++){char c=s.charAt(i);if(!Character.isWhitespace(c)&&c!='\ufffc'&&c!='\u200b')return false;}return true;}
    private static <V> boolean divider(Tree<V> t,V v){
        return ("android.view.View".equals(t.type(v))||"android.widget.Space".equals(t.type(v)))&&t.passive(v)&&t.spacing(v)&&
                (t.id(v).isEmpty()||id(t,v,"tab_divider","tab_spacer","pager_tab_divider","pager_tab_spacer"));
    }
    static <V> Home<V> home(Tree<V> t,V scope,List<V> watched){
        if(!headerScope(t,scope,false))return null;List<V> top=new ArrayList<>();if(!observeBranches(t,scope,top,watched))return null;
        V pager=unique(t,top,PAGER,"pager_tab_container","home_pager_tab_container");if(pager==null)return null;
        V row=pager;int depth=0;
        while(t.count(row)==1&&depth++<MAX_DEPTH){V child=t.child(row,0);watched.add(child);
            if(!t.is(child,Role.ROW)&&!sleeve(t,child))return null;row=child;}
        if(!"android.widget.LinearLayout".equals(t.type(row))||!t.is(row,Role.ROW)||t.clickable(row))return null;
        int n=t.count(row);if(n<2||n>23)return null;Home<V> home=new Home<>(pager,row);V gap=null;int budget=0;
        for(int i=0;i<n;i++){
            V slot=t.child(row,i);if(divider(t,slot)){watched.add(slot);if(gap!=null||home.cells.isEmpty())return null;gap=slot;continue;}
            HomeCell<V> c=new HomeCell<>(slot,gap);gap=null;if(!collect(t,slot,0,c.parts)||(budget+=c.parts.size())>MAX_NODES)return null;
            watched.addAll(c.parts);readCell(t,c);boolean action=false;for(V part:c.parts)action|=t.clickable(part);if(!action)return null;
            home.cells.add(c);
        }
        return gap==null&&home.cells.size()>=2?home:null;
    }

    /** Pixel geometry comes from measured native slots, not device resolution. Never stretch a hit target. */
    static final class Pack {
        final int left,width,gap; final int[] x;
        Pack(int left,int width,int gap,int[] x){this.left=left;this.width=width;this.gap=gap;this.x=x;}
    }
    static Pack pack(int full,int[] x,int[] widths,int hidden,int space) {
        int n=x.length;if(n<2||n>MAX_TABS||n!=widths.length||hidden<=0||(hidden>>>n)!=0||full<=0||space<0)return null;
        int count=0,sum=0;int[] ordered=new int[n],sorted=new int[n];
        for(int i=0;i<n;i++){
            if(widths[i]<=0||x[i]<0||x[i]>full-widths[i])return null;
            int j=i;while(j>0&&x[ordered[j-1]]>x[i]){ordered[j]=ordered[j-1];j--;}ordered[j]=i;
        }
        long shortest=Long.MAX_VALUE,longest=0;boolean overlaps=false;
        for(int k=0;k<n;k++){
            int i=ordered[k];if(k>0){int prev=ordered[k-1];
                // MIUX slots use small negative margins. Both edges must advance, and only
                // consecutive slots can share an edge band (at most 1/5 of the narrower target).
                if(x[i]<=x[prev]||x[i]+widths[i]<=x[prev]+widths[prev])return null;
                int overlap=x[prev]+widths[prev]-x[i];
                if(overlap>0){if(5L*overlap>Math.min(widths[prev],widths[i]))return null;overlaps=true;}
                if(k>1){int earlier=ordered[k-2];if(x[earlier]+widths[earlier]>x[i])return null;}
                long stride=2L*(x[i]-x[prev])+widths[i]-widths[prev];if(stride<=0)return null;
                shortest=Math.min(shortest,stride);longest=Math.max(longest,stride);
            }
            if((hidden&(1<<i))==0){if(widths[i]>full-sum)return null;sum+=widths[i];sorted[count++]=i;}
        }
        // An overlapping row must still have regularly spaced real centers; tolerate rounding and modest variation.
        if(overlaps&&longest-shortest>Math.max(4L,shortest/8))return null;
        if(count<2||sum>full)return null;
        int pad=Math.min(space,(full-sum)/2),gap=Math.min(space,(full-sum-2*pad)/(count-1));
        int width=sum+(count-1)*gap+2*pad;int[] positions=x.clone();int cursor=pad;
        for(int j=0;j<count;j++){int i=sorted[j];positions[i]=cursor;cursor+=widths[i]+gap;}
        return new Pack((full-width)/2,width,gap,positions);
    }
}
