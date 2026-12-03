package io.github.marketlite;

import java.util.ArrayList;
import java.util.List;

/** Fingerprints for presentation only. The caller supplies the one candidate widget, never a window. */
final class AdaptiveLayout {
    private AdaptiveLayout() {}
    static final String MARKET = "com.xiaomi.market", NAV = "miuix.bottomnavigation.BottomNavigator";
    static final String INPUT = MARKET + ".widget.ClearableAutoCompleteTextView";
    static final String PAGER = MARKET + ".common.component.pager.PagerTabContainer";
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
        int count(V v);
        V child(V v,int i);
        V parent(V v);
        CharSequence title(V v);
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
            case "0.01影音VIP":case "影音VIP":return 3;case "金米奖":return 4;case "看好片":return 5;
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
    private static <V> List<Tab<V>> tabs(Tree<V> t,V row,boolean bottom,List<V> nodes) {
        int n=t.count(row),seen=0;if(n<2||n>(bottom?MAX_TABS:20))return null;
        List<Tab<V>> tabs=new ArrayList<>();java.util.Set<String> labels=new java.util.HashSet<>();
        String commonTitle=null,commonIcon=null;boolean repeated=true,semantic=true;
        for(int i=0;i<n;i++){
            V slot=t.child(row,i),button=null,title=null,icon=null;
            for(V c:nodes){
                if(!below(t,c,slot))continue;
                if(t.clickable(c)){if(button!=null)return null;button=c;}
                if(t.is(c,Role.EDIT))return null;
                if(t.is(c,Role.TEXT)){
                    if(bottom){String name=t.id(c);if(!name.startsWith(STORE_ID))return null;
                        if(!t.clickable(c)&&entry(name).contains("badge"))continue;}
                    if(title!=null)return null;title=c;
                }else if(bottom&&t.is(c,Role.IMAGE)){
                    String name=t.id(c);if(name.isEmpty()||(!t.clickable(c)&&entry(name).contains("badge")))continue;
                    if(!name.startsWith(STORE_ID)||icon!=null)return null;icon=c;
                }
            }
            if(!bottom&&title==null&&button==null&&t.count(slot)==0&&("android.view.View".equals(t.type(slot))||"android.widget.Space".equals(t.type(slot))))continue;
            if(button==null||title==null||!below(t,title,button)|| (bottom&&(icon==null||!t.is(button,Role.GROUP)||!below(t,icon,button))))return null;
            CharSequence raw=t.title(title);String label=shortLabel(raw);int index=bottom?bottomIndex(label):homeIndex(label);
            if(label.isEmpty()||!labels.add(label)||(!bottom&&index<0)||(index>=0&&(seen&(1<<index))!=0))return null;
            if(index>=0)seen|=1<<index;String titleId=t.id(title),iconId=bottom?t.id(icon):"";
            if(bottom){
                if(commonTitle==null){commonTitle=titleId;commonIcon=iconId;}
                else repeated&=commonTitle.equals(titleId)&&commonIcon.equals(iconId);
                semantic&=partId(titleId,true)&&partId(iconId,false);
            }
            // Never persist the text outside this local, attached witness or send it to a log.
            tabs.add(new Tab<>(slot,button,title,icon,index,raw.toString(),titleId,iconId));
        }
        // Bottom requires both non-filterable destinations; the home header needs three independently named tabs.
        return bottom?((seen&17)==17&&(semantic||repeated)?tabs:null):((seen&3)==3&&tabs.size()>=3?tabs:null);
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
                List<Tab<V>> found=tabs(t,c,true,nodes);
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
    static <V> List<Tab<V>> home(Tree<V> t,V pager) {
        if(pager==null||!PAGER.equals(t.type(pager))||!id(t,pager,"pager_tab_container","home_pager_tab_container"))return null;
        V v=t.parent(pager);boolean sticky=false;
        for(int i=0;v!=null&&i<MAX_DEPTH;i++,v=t.parent(v))if(id(t,v,"sticky_header_wrapper","home_sticky_header_wrapper")){sticky=true;break;}
        if(!sticky)return null;
        // Only the pager's own header strip, never a similarly named row inside page content.
        V row=pager;int depth=0;
        while(t.count(row)==1&&depth++<MAX_DEPTH){V child=t.child(row,0);if(!t.is(child,Role.GROUP))return null;
            if(!t.is(child,Role.ROW)&&!plainWrap(t,child))return null;row=child;}
        if(!t.is(row,Role.ROW))return null;
        List<V> nodes=new ArrayList<>();if(!collect(t,row,0,nodes))return null;
        return tabs(t,row,false,nodes);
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
