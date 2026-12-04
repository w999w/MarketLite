package io.github.marketlite;

import android.app.Application;
import android.content.res.Resources;
import android.os.Bundle;
import android.os.Looper;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Additional presentation capabilities for the unverified route only. Event-driven: no decor walk, global
 * layout/scroll observer, input interception, click simulation or replay of a request/bind. A class name or
 * a translated string alone never identifies a widget. Each optional hook can fail independently. */
final class ExtraPresentation {
    private static final String M = ExtraShape.MARKET, C = M + "common.component.", FEED = M + "business_ui.base.NativeFeedFragment";
    private static final String DETAIL_BAR = M + "business_ui.detail.DetailPagerTabContainer", PAGER = C + "pager.PagerTabContainer";
    private static final String GRID = C + "mine_middle.MineMiddleGridView", ITEM = C + "mine_middle.MineMiddleAppManagerItemView", CTX = C + "base.INativeFragmentContext";
    private static final String SEC = M + "business_ui.main.mine.app_security.", LOAD = M + "common.view.NativeLoadMoreView";
    private static final String ID_PREFIX = "com.xiaomi.market:id/";
    private enum Page { DETAIL, MINE, GUIDE }
    private final MarketLite.LiveSettings settings;
    private static final class Owner {
        final Page kind; final WeakReference<Object> fragment;
        Owner(Page kind,Object fragment){this.kind=kind;this.fragment=new WeakReference<>(fragment);}
    }
    private final Map<View,Owner> pages = new WeakHashMap<>();
    private final Map<View,WeakReference<Binding>> bindings = new WeakHashMap<>();
    private final Map<Object,WeakReference<ModelBinding>> adapters = new WeakHashMap<>();
    private final Map<Object,WeakReference<Detail>> detailPagers = new WeakHashMap<>();
    private final Set<Binding> live = Collections.newSetFromMap(new WeakHashMap<Binding,Boolean>());
    private ClassLoader loader; private ViewAccess access; private ExtraShape.MenuModels menuModels;
    private Class<?> fragment, adapterType, recyclerType, guideType, componentType;
    private Method getView, getAdapter, getList, listAdapter, computingLayout, titleRes;
    private boolean adapterEvents, guideModels, detailSelection, installed;
    private int hooks, noted, options;

    ExtraPresentation(MarketLite.LiveSettings settings) { this.settings = settings; options = options(); }
    private int options() {
        int bits=0;boolean[] flags=settings.flags;
        for(int i=0;i<ConfigProvider.MINE_FLAGS.length;i++)if(flags[ConfigProvider.MINE_FLAGS[i]])bits|=1<<i;
        if(flags[ConfigProvider.FEATURED])bits|=1<<8; if(flags[ConfigProvider.SECURITY_COMPACT])bits|=1<<9;
        if(flags[ConfigProvider.SEARCH_HISTORY_ONLY])bits|=1<<10;if(flags[ConfigProvider.SEARCH_END])bits|=1<<11;return bits;
    }
    private void note(int bit,String role){if((noted&bit)==0){noted|=bit;HookRuntime.log("MarketLite: extra display matched: "+role);}}
    void install(Application app, ClassLoader loader) {
        if (installed || app == null || loader == null || !MarketVersion.PACKAGE.equals(app.getPackageName())) return;
        this.loader = loader; installed = true;
        access = new ViewAccess(loader, View.class);
        fragment = type("androidx.fragment.app.Fragment"); getView = method(fragment,"getView",View.class);
        if (getView == null) return;
        adapterType = type(C + "base.BaseComponentBinderAdapter"); recyclerType = type("androidx.recyclerview.widget.RecyclerView");
        guideType = type(ExtraShape.GUIDE); componentType = type(ExtraShape.BEAN + "BaseNativeComponent");
        menuModels=new ExtraShape.MenuModels(access.mine::name,componentType,type(ExtraShape.BEAN+"BaseNativeBean"));
        String[][] menus={{"MineMiddleGridMenuComponent","MineGridMenuBean"},{"MineMiddleAppToolsComponent","MineAppToolsBean"},{"StandardProductMenuComponent","StandardProductMenuBean"}};
        for(String[] form:menus)menuModels.add(type(ExtraShape.BEAN+form[0]),type(ExtraShape.BEAN+form[1]));
        getAdapter = method(type(FEED),"getAdapter",adapterType); getList = method(type(FEED),"getRecyclerView",recyclerType);
        computingLayout = method(recyclerType,"isComputingLayout",boolean.class);
        try { // AndroidX's nested Adapter can have an obfuscated name. Prove the declaring owner and return relation instead.
            Method m = recyclerType.getDeclaredMethod("getAdapter");
            Class<?> declared=m.getReturnType().getDeclaringClass();
            boolean nested=declared==recyclerType || (declared==null && m.getReturnType().getName().startsWith(recyclerType.getName()+"$"));
            if (adapterType != null && nested && m.getReturnType().isAssignableFrom(adapterType))
                listAdapter = method(recyclerType,"getAdapter",m.getReturnType());
        } catch (Exception | LinkageError ignored) { }
        adapterEvents = hook(method(adapterType,"setDataList",void.class,List.class), new HookRuntime.Callback() {
            @Override protected void after(HookRuntime.Call c) {
                if (!main() || c.hasThrowable() || adapters.isEmpty()) return;
                ModelBinding b = ref(adapters.get(c.thisObject));
                if (b != null && !b.writing && b.adapter == c.thisObject) { b.rows.published(); b.queue(); }
            }
        });
        guideModels = adapterEvents && listAdapter != null && getList != null && getAdapter != null && componentType != null
                && method(guideType,"parseResponseData",List.class,org.json.JSONObject.class,boolean.class) != null;
        for (String page : new String[]{ExtraShape.DETAIL, ExtraShape.DETAIL_V2}) page(type(page), Page.DETAIL);
        for (String page : new String[]{ExtraShape.MINE, ExtraShape.MINE_V2}) page(type(page), Page.MINE);
        page(guideType, Page.GUIDE);
        detailHooks(); mineHooks(); guideHooks();
        HookRuntime.log("MarketLite: extra display hooks available=" + hooks + ", guide adapter=" + guideModels);
    }
    void refresh() { if (!main()) return; int next=options(); if(next==options)return; options=next;
        for (Binding b : new ArrayList<>(live)) if (b != null) b.queue(); }
    private static boolean main() { return Looper.myLooper() == Looper.getMainLooper(); }
    private Class<?> type(String name) {
        try { return Class.forName(name,false,loader); } catch (ClassNotFoundException | RuntimeException | LinkageError e) { return null; }
    }
    private static Method method(Class<?> type,String name,Class<?> result,Class<?>... args) { return ExtraShape.declared(type,name,result,args); }
    private boolean hook(Member member, HookRuntime.Callback cb) {
        if (member == null) return false;
        try { HookRuntime.hook(member,cb); hooks++; return true; } catch (RuntimeException | LinkageError missing) { return false; }
    }
    private static Object call(Method m, Object owner) {
        try { return m != null && m.getDeclaringClass().isInstance(owner) ? m.invoke(owner) : null; }
        catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) { return null; }
    }
    private static Field field(Class<?> owner,String name,Class<?> result) {
        try { Field f = owner.getDeclaredField(name);
            if (Modifier.isStatic(f.getModifiers()) || f.getType() != result) return null;
            f.setAccessible(true); return f;
        } catch (Exception | LinkageError e) { return null; }
    }
    private static <T> T ref(WeakReference<T> ref) { return ref == null ? null : ref.get(); }
    private static boolean exact(Object o,Class<?> type) { return type != null && o != null && o.getClass() == type; }
    private static boolean named(Object o,String type) { return o != null && type.equals(o.getClass().getName()); }
    private static boolean store(View v) { return v != null && MarketVersion.PACKAGE.equals(v.getContext().getPackageName()); }
    private void page(Class<?> owner,Page kind) {
        if (owner == null || !fragment.isAssignableFrom(owner)) return;
        Method ready=method(owner,"onViewCreated",void.class,View.class,Bundle.class);
        if (hook(ready,new HookRuntime.Callback(){@Override protected void after(HookRuntime.Call c){
            if(!c.hasThrowable() && main() && exact(c.thisObject,owner) && c.args[0] instanceof ViewGroup)pageReady((View)c.args[0],c.thisObject,kind);
        }}))return;
        // Some older detail fragments inherit onViewCreated. Don't hook the entire AndroidX hierarchy:
        // use that fragment's own creation result and wait until getView() confirms its identity.
        hook(method(owner,"onCreateView",View.class,android.view.LayoutInflater.class,ViewGroup.class,Bundle.class),new HookRuntime.Callback(){
            @Override protected void after(HookRuntime.Call c){
                if(c.hasThrowable() || !main() || !exact(c.thisObject,owner) || !(c.getResult() instanceof ViewGroup))return;
                View v=(View)c.getResult(); Object fragment=c.thisObject;v.post(()->pageReady(v,fragment,kind));
            }
        });
    }
    private void pageReady(View root,Object owner,Page kind){
        if(!store(root) || call(getView,owner)!=root)return;
        pages.put(root,new Owner(kind,owner));
        if(kind==Page.GUIDE && guideModels)model(root,owner,true);
        if(kind==Page.DETAIL && detailSelection){
            // Once on that particular fragment, not once per window/layout. V2's verified wrapper is a plain LinearLayout.
            int key=root.getResources().getIdentifier("detail_pager_tab_bg_layout","id",MarketVersion.PACKAGE);
            View bar=key==0?null:root.findViewById(key);
            if(bar!=null && (named(bar,DETAIL_BAR) || (named(owner,ExtraShape.DETAIL_V2) && bar.getClass()==LinearLayout.class)) && binding(bar)==null)register(new Detail(bar));
        }
        for(Binding b:new ArrayList<>(live))if(b!=null && b.kind==kind && below(b.root,root))b.queue();
    }
    private static View parent(View v) { return v != null && v.getParent() instanceof View ? (View)v.getParent() : null; }
    private static boolean below(View v,View root) {
        for (int i=0; v!=null && i<64; i++,v=parent(v)) if (v == root) return true;
        return false;
    }
    private View scope(View v, Page kind) {
        for (int i=0; v!=null && i<64; i++,v=parent(v)) { Owner here = pages.get(v);
            if (here != null) return here.kind == kind && call(getView,here.fragment.get()) == v ? v : null; }
        return null;
    }
    private static String id(View v) {
        if (v == null || v.getId() == View.NO_ID) return "";
        try { return v.getResources().getResourceName(v.getId()); } catch (Resources.NotFoundException e) { return "?"; }
    }
    private static boolean id(View v,String entry) { return (ID_PREFIX + entry).equals(id(v)); }
    private static View direct(View root,String entry) {
        if (!(root instanceof ViewGroup)) return null;
        ViewGroup g = (ViewGroup)root; int count = g.getChildCount(); if (count > 16) return null;
        View found = null; for (int i=0;i<count;i++) { View v = g.getChildAt(i); if (id(v,entry)) { if (found != null) return null; found=v; } }
        return found;
    }
    private static boolean display(View v) {
        if (!(v instanceof TextView) || v instanceof Button || v instanceof EditText) return false;
        TextView t=(TextView)v;
        return !t.onCheckIsTextEditor() && t.getKeyListener()==null && !t.isTextSelectable() && t.getMovementMethod()==null;
    }
    private static boolean passive(View v) {
        return v != null && !v.isClickable() && !v.hasOnClickListeners() && !v.isLongClickable() && !v.isFocusable()
                && TextUtils.isEmpty(v.getContentDescription()) && v.getImportantForAccessibility()!=View.IMPORTANT_FOR_ACCESSIBILITY_YES;
    }
    private static boolean resourceText(View v,int resource) {
        if (!(v instanceof TextView) || resource==0) return false;
        try { Resources r=v.getResources(); return MarketVersion.PACKAGE.equals(r.getResourcePackageName(resource)) && "string".equals(r.getResourceTypeName(resource))
                && TextUtils.equals(((TextView)v).getText(),r.getText(resource)); } catch (Resources.NotFoundException e) { return false; }
    }
    private static boolean resourceText(View v,String name) {
        return v!=null && resourceText(v,v.getResources().getIdentifier(name,"string",MarketVersion.PACKAGE));
    }
    private Binding binding(View v) { return ref(bindings.get(v)); }
    private void register(Binding b) {
        if (!store(b.root) || binding(b.root)!=null) return;
        bindings.put(b.root,new WeakReference<>(b)); b.root.addOnAttachStateChangeListener(b);
        if (b.root.isAttachedToWindow()) b.onViewAttachedToWindow(b.root);
    }
    private abstract class Binding implements View.OnAttachStateChangeListener,Runnable {
        final View root; final Page kind; final CompatibleLayout.HideLease lease=new CompatibleLayout.HideLease(View.VISIBLE,View.GONE);
        View target; boolean queued;
        Binding(View root,Page kind){this.root=root;this.kind=kind;}
        @Override public void onViewAttachedToWindow(View v){live.add(this);queue();}
        @Override public void onViewDetachedFromWindow(View v){live.remove(this);root.removeCallbacks(this);queued=false;release();}
        final void queue(){if (!queued && root.isAttachedToWindow()) {queued=true;if (!root.post(this)) queued=false;}}
        @Override public final void run(){queued=false;try { if(root.isAttachedToWindow()) apply(); else release(); } catch(Exception | LinkageError e){release();}}
        final void mask(View next){
            if (target!=next && target!=null) { View old=target;target=null;int v=old.getVisibility(),n=lease.next(v,false);if(n!=v)old.setVisibility(n); }
            if (next!=null) { target=next;int v=next.getVisibility(),n=lease.next(v,true);if(n!=v)next.setVisibility(n); }
        }
        void release(){mask(null);}
        abstract void apply();
    }

    private void detailHooks(){
        Class<?> bar=type(DETAIL_BAR), base=type(C+"pager.BasePagerTabContainer"), original=type("androidx.viewpager.widget.OriginalViewPager");
        Method init=method(bar,"initPagerTabContainer",void.class,type(M+"common.network.retrofit.response.bean.ThemeConfig"),boolean.class,boolean.class);

        // When the user swipes onto a formerly hidden tab, restore the selected tab. Nothing is redirected.
        if (!hook(method(original,"dispatchOnPageSelected",void.class,int.class),new HookRuntime.Callback(){
            @Override protected void after(HookRuntime.Call c){if (!c.hasThrowable() && main() && !detailPagers.isEmpty()) { Detail d=ref(detailPagers.get(c.thisObject));if(d!=null)d.queue(); }}
        })) return;
        detailSelection=true;
        HookRuntime.Callback bind=new HookRuntime.Callback(){@Override protected void after(HookRuntime.Call c){
            if (!main() || c.hasThrowable() || !exact(c.thisObject,bar)) return;
            View v=(View)c.thisObject;Binding b=binding(v);if(b==null)register(new Detail(v));else b.queue();
        }};
        if (init!=null && LinearLayout.class.isAssignableFrom(bar)) {
            hook(init,bind);
            try { hook(bar.getConstructor(android.content.Context.class,AttributeSet.class),bind); } catch (ReflectiveOperationException ignored) { }
        }
        hook(method(base,"notifyDataSetChanged",void.class),new HookRuntime.Callback(){@Override protected void after(HookRuntime.Call c){
            if (c.hasThrowable() || !main() || !named(c.thisObject,PAGER) || !(c.thisObject instanceof View)) return;
            View v=(View)c.thisObject; if (!id(v,"pager_tab_container")) return;
            for(int i=0;v!=null&&i<5;i++,v=parent(v)) if (id(v,"detail_pager_tab_bg_layout")){Binding b=binding(v);if (b instanceof Detail)b.queue();return;}
        }});
    }
    private final class Detail extends Binding implements View.OnLayoutChangeListener {
        Object nativePage;
        Detail(View v){super(v,Page.DETAIL);}
        @Override public void onViewAttachedToWindow(View v){v.addOnLayoutChangeListener(this);super.onViewAttachedToWindow(v);}
        @Override public void onViewDetachedFromWindow(View v){v.removeOnLayoutChangeListener(this);super.onViewDetachedFromWindow(v);}
        @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob){if(settings.flags[ConfigProvider.FEATURED])queue();}
        @Override void release(){super.release();if(nativePage!=null && ref(detailPagers.get(nativePage))==this)detailPagers.remove(nativePage);nativePage=null;}
        @Override void apply(){
            if (!settings.flags[ConfigProvider.FEATURED] || scope(root,kind)==null){release();return;}
            boolean detailId=false; View v=root;for(int i=0;v!=null&&i<5;i++,v=parent(v))detailId|=id(v,"detail_pager_tab_bg_layout");
            if(!detailId){release();return;}
            ViewGroup inner=(ViewGroup)root;
            for(int d=0;d<3 && inner.getChildCount()==1 && inner.getChildAt(0) instanceof LinearLayout;d++)inner=(ViewGroup)inner.getChildAt(0);
            View pager=direct(inner,"pager_tab_container"), line=direct(inner,"app_detail_tab_line");
            if(!named(pager,PAGER)||line==null||inner.getChildCount()!=2||access.pager.count(pager)!=3){release();return;}
            Object page=access.pager.nativePager(pager);int current=access.pager.currentItem(page);
            CharSequence[] labels=new CharSequence[3];boolean[] selected=new boolean[3];View[] tabs=new View[3];View row=null;
            for(int i=0;i<3;i++){
                Object tab=access.pager.tab(pager,i);if(!(tab instanceof TextView)){release();return;}
                View t=(View)tab;if(!display(t)||!t.isClickable()||!below(t,pager)||(i>0 && parent(t)!=row)){release();return;}
                row=parent(t);tabs[i]=t;labels[i]=((TextView)t).getText();selected[i]=t.isSelected()||t.isActivated();
            }
            if(!(row instanceof LinearLayout)||((LinearLayout)row).getOrientation()!=LinearLayout.HORIZONTAL||((ViewGroup)row).getChildCount()>7){release();return;}
            for(int i=0;i<((ViewGroup)row).getChildCount();i++){
                View slot=((ViewGroup)row).getChildAt(i);if(slot==tabs[0]||slot==tabs[1]||slot==tabs[2])continue;
                if (slot.getClass()!=View.class || !passive(slot)){release();return;}
            }
            if(nativePage!=page){release();nativePage=page;if(page!=null)detailPagers.put(page,new WeakReference<>(this));}
            int hit=ExtraShape.featured(labels,selected,current);
            if (hit>=0) for(int i=0;i<3;i++)if(i!=hit&&tabs[i].getVisibility()!=View.VISIBLE)hit=-1;
            mask(hit>=0?tabs[hit]:null);if(lease.ownsVisibility())note(1,"detail featured tab");
        }
    }

    private void mineHooks(){
        Class<?> grid=type(GRID),context=type(CTX);
        if (adapterEvents && listAdapter!=null && grid!=null && LinearLayout.class.isAssignableFrom(grid))
            hook(method(grid,"bindData",void.class,context,String.class,List.class,boolean.class,boolean.class),new HookRuntime.Callback(){
                @Override protected void after(HookRuntime.Call c){if(!c.hasThrowable()&&main()&&exact(c.thisObject,grid)) model((View)c.thisObject,c.args[0],false);}
            });
        Class<?> item=type(ITEM),bean=type(ExtraShape.BEAN+"MineGridMenuBean"),baseBean=type(ExtraShape.BEAN+"BaseNativeBean");
        if (item!=null && android.widget.RelativeLayout.class.isAssignableFrom(item) && bean!=null && baseBean!=null && baseBean.isAssignableFrom(bean))
            hook(method(item,"onBindData",void.class,context,baseBean,int.class),new HookRuntime.Callback(){
                @Override protected void after(HookRuntime.Call c){
                    if(c.hasThrowable()||!main()||!exact(c.thisObject,item))return;
                    View v=(View)c.thisObject; Binding old=binding(v);
                    boolean mine=named(c.args[0],ExtraShape.MINE)||named(c.args[0],ExtraShape.MINE_V2);
                    String name=mine&&exact(c.args[1],bean)?access.mine.name(c.args[1]):null;
                    boolean wanted=false;for(String label:ConfigProvider.MINE_LABELS)if(label.equals(name)){wanted=true;break;}
                    if(old==null && !wanted)return;
                    if(old==null){old=new Shortcut(v);register(old);}
                    if(old instanceof Shortcut){Shortcut shortCut=(Shortcut)old;shortCut.release();shortCut.name=wanted?name:null;
                        shortCut.owner=new WeakReference<>(c.args[0]);shortCut.queue();}
                }
            });
        Class<?> icon=type(SEC+"AppSecurityStatusIcon"), result=type(ExtraShape.BEAN+"TotalResult");
        if(icon==null || !ViewGroup.class.isAssignableFrom(icon) || result==null || !result.isEnum())return;
        titleRes=method(result,"getTitleRes",int.class);if(titleRes==null)return;
        hook(method(icon,"updateSecurityStatus",void.class,result),new HookRuntime.Callback(){
            @Override protected void before(HookRuntime.Call c){if(main()&&exact(c.thisObject,icon)){Binding b=binding((View)c.thisObject);if(b instanceof Security){((Security)b).score=null;((Security)b).expected=0;b.release();}}}
            @Override protected void after(HookRuntime.Call c){
                if(c.hasThrowable()||!main()||!exact(c.thisObject,icon)||!exact(c.args[0],result)||!"TOTAL_EXCELLENT".equals(((Enum<?>)c.args[0]).name())) return;
                Object resource=call(titleRes,c.args[0]);if(!(resource instanceof Integer))return;
                View v=(View)c.thisObject;Binding b=binding(v);if(b==null){b=new Security(v);register(b);}
                if(b instanceof Security){((Security)b).score=((Enum<?>)c.args[0]).name();((Security)b).expected=(Integer)resource;b.queue();}
            }
        });
    }
    private final class Shortcut extends Binding {
        String name; WeakReference<Object> owner;
        Shortcut(View v){super(v,Page.MINE);}
        @Override void apply(){
            View page=scope(root,kind), row=parent(root);
            if(name==null || page==null || page!=call(getView,ref(owner)) || !(row instanceof LinearLayout) || ((LinearLayout)row).getOrientation()!=LinearLayout.HORIZONTAL){release();return;}
            // A typed grid is exclusively owned by its reversible adapter binding. The fallback may only take a separate plain row.
            if(!id(row,"mine_middle_menu_container") && !(row.getId()==View.NO_ID && id(parent(row),"mine_middle_menu_container"))){release();return;}
            for(View v=row;v!=null && v!=page;v=parent(v))if(named(v,GRID)){release();return;}
            LinearLayout g=(LinearLayout)row;int count=g.getChildCount(),position=-1;
            if(count<2 || count>ConfigProvider.MINE_LABELS.length){release();return;}
            String[] names=new String[count];
            for(int i=0;i<count;i++){
                View slot=g.getChildAt(i),text=direct(slot,"tv_name"),icon=direct(slot,"iv_icon");
                if(!named(slot,ITEM)||((ViewGroup)slot).getChildCount()!=2||!slot.isClickable()||!display(text)||!passive(text)||!(icon instanceof ImageView)||!passive(icon)){release();return;}
                CharSequence label=((TextView)text).getText();if(label==null||label.length()>16||(!TextUtils.isEmpty(slot.getContentDescription())&&!TextUtils.equals(slot.getContentDescription(),label))){release();return;}
                names[i]=label.toString();if(slot==root)position=i;
            }
            int hit=ExtraShape.standaloneShortcut(name,names,position,ConfigProvider.MINE_LABELS);
            mask(hit>=0 && settings.flags[ConfigProvider.MINE_FLAGS[hit]]?root:null);if(lease.ownsVisibility())note(2,"mine separate shortcut row");
        }
    }
    private final class Security extends Binding {
        String score;int expected;
        Security(View v){super(v,Page.MINE);}
        @Override void apply(){
            if(expected==0||!settings.flags[ConfigProvider.SECURITY_COMPACT]||scope(root,kind)==null||!id(root,"securityStatusIcon")){release();return;}
            View top=parent(root), content=parent(top),card=parent(content);
            if (!id(top,"securityContentTopLayout")||!id(content,"securityContentLayout")||!id(card,"mineSecurityView")||!named(card,SEC+"MineAppSecurityView")){release();return;}
            View status=direct(root,"statusLayout"),progress=direct(root,"progressLayout");
            View image=direct(status,"statusImage"),text=direct(status,"statusText"),title=null;
            if (!(top instanceof LinearLayout)||((ViewGroup)top).getChildCount()!=3){release();return;}
            for(int i=0;i<3;i++){View child=((ViewGroup)top).getChildAt(i);View t=direct(child,"securityLeverMessageText");if(t!=null){if(title!=null){release();return;}title=t;}}
            boolean ready=ExtraShape.safeDecoration(score,status instanceof FrameLayout && progress instanceof FrameLayout && status.isShown() && progress.getVisibility()!=View.VISIBLE,
                    display(title)&&title.isShown()&&resourceText(title,expected)&&resourceText(title,"app_security_check_excellent_title_txt"), display(text)&&text.isShown()&&resourceText(text,"mine_app_security_status_excellent_txt"),image instanceof ImageView&&passive(image));
            // Never hide the compound status icon: it also contains the native progress, grade and accessibility text.
            mask(ready?image:null);if(lease.ownsVisibility())note(4,"mine positive-status decoration");
        }
    }

    private void guideHooks(){
        Class<?> load=type(LOAD);Field context=field(load,"iNativeContext",type(CTX));
        if(context!=null && guideType!=null && method(guideType,"getLoadMoreType",type(LOAD+"$LoadMoreType"))!=null)
            hook(method(load,"getLoadEndView",View.class,type("com.chad.library.adapter.base.viewholder.BaseViewHolder")),new HookRuntime.Callback(){
                @Override protected void after(HookRuntime.Call c) throws IllegalAccessException {
                    if(c.hasThrowable()||!main()||!exact(c.thisObject,load)||!(c.getResult() instanceof LinearLayout))return;
                    Object guide=context.get(c.thisObject);View end=(View)c.getResult();if(!exact(guide,guideType)||!id(end,"load_more_load_end_view"))return;
                    Binding old=binding(end);if(old==null){old=new Footer(end);register(old);}
                    if(old instanceof Footer){((Footer)old).owner=new WeakReference<>(guide);old.queue();}
                }
            });
        if(guideModels) hook(method(type(FEED),"setDataList",void.class,List.class),new HookRuntime.Callback(){
            @Override protected void after(HookRuntime.Call c){if(!c.hasThrowable()&&main()&&exact(c.thisObject,guideType)){
                Object root=call(getView,c.thisObject);if(root instanceof View && scope((View)root,Page.GUIDE)==root)model((View)root,c.thisObject,true);
            }}
        });
    }
    private final class Footer extends Binding {
        WeakReference<Object> owner;
        Footer(View v){super(v,Page.GUIDE);}
        @Override void apply(){
            View page=scope(root,kind);View label=direct(root,"tv_load_end");
            Object who=ref(owner);View image=direct(root,"load_end_comment_img");
            boolean match=settings.flags[ConfigProvider.SEARCH_END] && page!=null && page==call(getView,who) && root instanceof LinearLayout && image instanceof ImageView
                    && ExtraShape.guideEnd(who.getClass().getName(),id(root),id(label),id(image),((ViewGroup)root).getChildCount(),display(label)&&passive(label)&&resourceText(label,"native_load_end"));
            mask(match?label:null);if(lease.ownsVisibility())note(8,"guide end label"); // No loading/error/retry controls.
        }
    }

    private void model(View root,Object owner,boolean guide){
        Binding b=binding(root);if(b==null){b=new ModelBinding(root,guide);register(b);}
        if(b instanceof ModelBinding){ModelBinding m=(ModelBinding)b;m.owner=new WeakReference<>(owner);m.queue();}
    }
    private final class ModelBinding extends Binding implements ExtraShape.Data {
        final boolean guide; final ExtraShape.Rows rows=new ExtraShape.Rows();
        WeakReference<Object> owner;Object adapter;boolean writing;
        ModelBinding(View root,boolean guide){super(root,guide?Page.GUIDE:Page.MINE);this.guide=guide;}
        @Override public List<?> get(){return access.mine.data(adapter);}
        @Override public boolean set(List<?> values){writing=true;try{return access.mine.replace(adapter,values);}finally{writing=false;}}
        @Override void release(){
            super.release();if(adapter!=null){try{if(rows.owned())rows.reconcile(this,null);}finally{
                if(ref(adapters.get(adapter))==this)adapters.remove(adapter);adapter=null;rows.published();
            }}
        }
        @Override void apply(){
            Object who=ref(owner);View page=scope(root,kind);
            if (page==null || page!=call(getView,who) || (guide?!exact(who,guideType):!(named(who,ExtraShape.MINE)||named(who,ExtraShape.MINE_V2)))){release();return;}
            int mask=0;for(int i=0;i<ConfigProvider.MINE_FLAGS.length;i++)if(settings.flags[ConfigProvider.MINE_FLAGS[i]])mask|=1<<i;
            if (guide?!settings.flags[ConfigProvider.SEARCH_HISTORY_ONLY]:mask==0){release();return;}
            Object next, list;
            if(guide){next=call(getAdapter,who);list=call(getList,who);}
            else{
                View menu=parent(root),title=direct(root,"title");list=direct(root,"recycler_view");
                if(!(id(menu,"mine_middle_menu_container")||id(menu,"mine_standard_product_menu_container"))||!(root instanceof LinearLayout)||((ViewGroup)root).getChildCount()!=2||!display(title)
                        ||!named(list,M+"common.view.ListAppRecyclerView")){release();return;}
                next=access.mine.adapter(root);
            }
            if(!exact(next,adapterType) || !(list instanceof View) || !below((View)list,root) || call(listAdapter,list)!=next){release();return;}
            if(adapter!=next){release();ModelBinding other=ref(adapters.get(next));if(other!=null&&other!=this)return;adapter=next;adapters.put(next,new WeakReference<>(this));}
            if (Boolean.TRUE.equals(call(computingLayout,list))) return; // Never force an adapter notification during a host layout pass.
            final int hidden=mask;
            rows.reconcile(this,source->guide?ExtraShape.historyRows(source,item->componentType.isInstance(item)?ExtraShape.guidePart(item.getClass().getName()):ExtraShape.GuidePart.UNKNOWN)
                    :ExtraShape.mineRows(source,menuModels,ConfigProvider.MINE_LABELS,hidden));
            mask(!guide && rows.confirmedEmpty()?root:null);if(rows.owned())note(guide?16:32,guide?"guide history display model":"mine shortcut display model");
        }
    }
}
