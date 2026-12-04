package io.github.marketlite;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.text.method.TransformationMethod;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 商店界面层适配。仅通过明确的资源 ID、容器类型和文案识别目标控件。
 * 不修改页面权限、账号、下载任务或安装逻辑；未知结构保持原状。
 * 每个被改变的 View 都记录原始属性：配置改变、暂停或配置不可用时先还原再应用。
 */
final class PresentationFilter {
    private final MarketLite.LiveSettings settings;
    private ViewAccess access;
    private boolean[] flags;
    private int startTab;
    private String order;
    private final java.util.Set<View> roots=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private final java.util.Map<View,OriginalView> changedViews=new java.util.WeakHashMap<>();
    private final java.util.Map<View,MineBinding> mineBindings=new java.util.WeakHashMap<>();
    private final java.util.Set<String> observed=new java.util.HashSet<>();
    private final java.util.Set<ViewGroup> bottomVisited=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    // MIUX4 只对原本 VISIBLE 的导航项取得可见性控制；两次扫描间可能发生视图复用。
    private final java.util.Set<View> miuxHidden=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private final java.util.Map<View,Integer> miuxRowShields=new java.util.WeakHashMap<>();
    private final java.util.Map<View,MiuxCapsule> miuxCapsules=new java.util.IdentityHashMap<>();
    private final java.util.Set<View> miuxWanted=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    private static final android.util.SparseArray<String> RESOURCE_NAMES=new android.util.SparseArray<>();
    // 仅改变两个非编辑轮播标签的绘制文本。点击时商店仍可读取自己绑定的原词。
    private static final TransformationMethod HOME_SEARCH_LABEL = new TransformationMethod(){
        @Override public CharSequence getTransformation(CharSequence source,View view){return "搜索应用";}
        @Override public void onFocusChanged(View view,CharSequence source,boolean focused,int direction,Rect previous){}
    };
    private static final ColorStateList HIDDEN_HINT = new ColorStateList(new int[][]{new int[0]},new int[]{0});
    private int detailViewId=-1,pagerViewId=-1;
    private boolean adaptive;
    private AdaptiveLayout.HomeLaunch launch;
    private HeaderTitles headerTitles;
    private final java.util.Set<View> resumedDecors=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private int lastBottomOptions=-1,activitySlotSequence;
    private final java.util.Map<View,java.lang.ref.WeakReference<AdaptiveBinding>> adaptiveSeen=new java.util.WeakHashMap<>();
    private final java.util.Set<AdaptiveBinding> adaptiveAttached=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<AdaptiveBinding,Boolean>());
    private final AdaptiveTree adaptiveTree=new AdaptiveTree();
    private boolean layoutFault;
    private boolean initialTabAttempted;
    PresentationFilter(MarketLite.LiveSettings settings){this.settings=settings;this.flags=settings.flags;this.startTab=settings.startTab;this.order=settings.order;}
    void refresh(){
        if(startTab!=settings.startTab){initialTabAttempted=false;if(launch!=null)launch.done=true;}
        flags=settings.flags;startTab=settings.startTab;order=settings.order;
        if(adaptive){logBottomOptions();for(AdaptiveBinding b:new ArrayList<>(adaptiveAttached))b.refresh();return;}
        layoutFault=false;restoreChangedViews();
        for(View grid:new ArrayList<>(mineBindings.keySet()))if(grid!=null)reconcileMineGrid(grid);
        for(View root:new ArrayList<>(roots))if(root!=null&&root.isAttachedToWindow()&&root.getWindowVisibility()==View.VISIBLE)safeScan(root);
    }
    private void restoreChangedViews(){
        for(java.util.Map.Entry<View,OriginalView> entry:new ArrayList<>(changedViews.entrySet()))if(entry.getKey()!=null)try{entry.getValue().restore(entry.getKey());}catch(Exception | LinkageError ignored){}
        changedViews.clear();
        miuxWanted.clear();releaseMiuxTabs(null);
    }
    private boolean hasUiRules(){if(startTab!=0||!SettingsPolicy.DEFAULT_ORDER.equals(order))return true;for(int i=ConfigProvider.ORCHARD;i<flags.length;i++)if(flags[i])return true;return false;}
    private void layoutFailure(Throwable error){if(!layoutFault)HookRuntime.log("MarketLite: UI layout rule paused ("+error.getClass().getSimpleName()+")");layoutFault=true;restoreChangedViews();for(View grid:new ArrayList<>(mineBindings.keySet()))if(grid!=null)reconcileMineGrid(grid);}
    private void safeScan(View root){
        if(layoutFault||!hasUiRules())return;
        bottomVisited.clear();miuxWanted.clear();
        try{scan(root);releaseMiuxTabs(root);}catch(Exception | LinkageError e){layoutFailure(e);}finally{miuxWanted.clear();}
    }
    private static boolean within(View view,View root){
        for(View v=view;v!=null;v=v.getParent() instanceof View?(View)v.getParent():null)if(v==root)return true;
        return false;
    }
    private boolean retainMiuxChange(View v,View scannedRoot){
        return scannedRoot!=null&&v.isAttachedToWindow()&&(!within(v,scannedRoot)||miuxWanted.contains(v));
    }
    private void releaseMiuxTabs(View scannedRoot){
        if(!miuxCapsules.isEmpty())for(MiuxCapsule c:new ArrayList<>(miuxCapsules.values())){
            if(scannedRoot==null||!c.row.isAttachedToWindow()||(within(c.row,scannedRoot)&&!miuxWanted.contains(c.overlay)))c.close();
        }
        java.util.Iterator<View> it=miuxHidden.iterator();
        while(it.hasNext()){
            View v=it.next();
            if(retainMiuxChange(v,scannedRoot))continue;
            it.remove();if(v.getVisibility()==View.INVISIBLE)v.setVisibility(View.VISIBLE);
        }
        java.util.Iterator<java.util.Map.Entry<View,Integer>> rows=miuxRowShields.entrySet().iterator();
        while(rows.hasNext()){
            java.util.Map.Entry<View,Integer> entry=rows.next();View row=entry.getKey();
            if(retainMiuxChange(row,scannedRoot))continue;
            int original=entry.getValue();rows.remove();
            // 宿主在此期间安装点击监听时保留其点击能力。没有替换过任何监听。
            if(row.isClickable()&&!row.hasOnClickListeners())row.setClickable(false);
            if(original!=View.IMPORTANT_FOR_ACCESSIBILITY_NO&&original!=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    &&row.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO)row.setImportantForAccessibility(original);
        }
    }
    private void shieldMiuxRow(View row){
        if(row.hasOnClickListeners())return;
        if(!miuxRowShields.containsKey(row)){
            if(row.isClickable())return; // 宿主本身就会处理空白，不能接管它。
            int original=row.getImportantForAccessibility();miuxRowShields.put(row,original);
            if(original!=View.IMPORTANT_FOR_ACCESSIBILITY_NO&&original!=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
                row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); // 不隐藏后代节点。
        }
        miuxWanted.add(row);
        if(!row.isClickable())row.setClickable(true); // 未命中可见子项才由行自身消耗触摸。
    }
    private enum Widget { BOTTOM, INPUT, HOME, ORCHARD, MINE }
    /** Unknown builds: named UI constructors/lifecycles only. A limited exact-ID lookup on resume
     * also discovers already-created navigation widgets. No window-wide layout/scroll/draw scan. */
    void installAdaptive(ClassLoader loader){
        if(adaptive)return;
        adaptive=true;headerTitles=HeaderTitles.resolve(loader);launch=new AdaptiveLayout.HomeLaunch(startTab,android.os.SystemClock.uptimeMillis());logBottomOptions();
        try{installDiscovery();}catch(Exception | LinkageError e){bottomNote("resume discovery unavailable");}
        int available=0;
        if(watchConstructors(loader,AdaptiveLayout.NAV,ViewGroup.class,Widget.BOTTOM))available++;
        if(watchConstructors(loader,AdaptiveLayout.INPUT,android.widget.AutoCompleteTextView.class,Widget.INPUT))available++;
        if(watchConstructors(loader,AdaptiveLayout.PAGER,ViewGroup.class,Widget.HOME))available++;
        if(watchConstructors(loader,AdaptiveLayout.ENTRANCE,ViewGroup.class,Widget.ORCHARD))available++;
        try{
            Class<?> owner=Class.forName(AdaptiveLayout.FEED,false,loader);
            Class<?> fragment=Class.forName("androidx.fragment.app.Fragment",false,loader);
            Method method=owner.getDeclaredMethod("onViewCreated",View.class,android.os.Bundle.class);
            if(fragment.isAssignableFrom(owner)&&method.getReturnType()==void.class&&java.lang.reflect.Modifier.isPublic(method.getModifiers())&&!java.lang.reflect.Modifier.isStatic(method.getModifiers())){
                HookRuntime.hook(method,new HookRuntime.Callback(){@Override protected void after(HookRuntime.Call c){
                    if(!c.hasThrowable()&&c.thisObject!=null&&c.thisObject.getClass()==owner&&c.args[0] instanceof ViewGroup)watchWidget((View)c.args[0],Widget.MINE);
                }});available++;
            }
        }catch(Exception | LinkageError ignored){/* A changed Fragment is not a match. */}
        HookRuntime.log("MarketLite: adaptive widget capabilities available: "+available);
    }
    private boolean watchConstructors(ClassLoader loader,String name,Class<?> role,Widget kind){
        boolean registered=false;
        try{
            Class<?> type=Class.forName(name,false,loader);if(!role.isAssignableFrom(type))return false;
            Class<?> context=android.content.Context.class,attrs=android.util.AttributeSet.class;
            Class<?>[][] signatures={{context},{context,attrs},{context,attrs,int.class},{context,attrs,int.class,int.class}};
            HookRuntime.Callback cb=new HookRuntime.Callback(){@Override protected void after(HookRuntime.Call c){
                if(!c.hasThrowable()&&c.thisObject!=null&&c.thisObject.getClass()==type){View v=(View)c.thisObject;
                    if(kind==Widget.HOME||kind==Widget.ORCHARD)headerSeed(v,kind);else watchWidget(v,kind); }
            }};
            for(Class<?>[] sig:signatures)try{HookRuntime.hook(type.getDeclaredConstructor(sig),cb);registered=true;}catch(Exception | LinkageError ignored){}
        }catch(Exception | LinkageError ignored){}
        return registered;
    }
    private void bottomNote(String stage){if(observed.add("adaptive bottom "+stage))HookRuntime.log("MarketLite: adaptive bottom "+stage);}
    private void logBottomOptions(){int mask=(flags[ConfigProvider.SHORT_DRAMA]?1:0)|(flags[ConfigProvider.GAMES]?2:0)|(flags[ConfigProvider.MINI_GAMES]?4:0);
        if(mask!=lastBottomOptions){lastBottomOptions=mask;HookRuntime.log("MarketLite: adaptive bottom options mask="+mask+" (drama=1 game=2 mini=4), enabled="+Integer.bitCount(mask));}}
    private void watchWidget(View v,Widget kind){watchWidget(v,kind,false);}
    private void watchWidget(View v,Widget kind,boolean marketActivityScope){
        if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper()||(!marketActivityScope&&!MarketVersion.PACKAGE.equals(v.getContext().getPackageName())))return;
        java.lang.ref.WeakReference<AdaptiveBinding> ref=adaptiveSeen.get(v);AdaptiveBinding binding=ref==null?null:ref.get();
        if(binding!=null){if(marketActivityScope&&v.isAttachedToWindow())binding.onViewAttachedToWindow(v);return;}
        binding=new AdaptiveBinding(v,kind);adaptiveSeen.put(v,new java.lang.ref.WeakReference<>(binding));v.addOnAttachStateChangeListener(binding);
        if(v.isAttachedToWindow())binding.onViewAttachedToWindow(v);
    }
    private final java.util.Set<View> headerSeeds=java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    // A constructor nominates a seed, not an editable view: bind its stable store-owned scene at attach.
    private void headerSeed(View v,Widget kind){
        if(android.os.Looper.myLooper()!=android.os.Looper.getMainLooper()||!headerSeeds.add(v))return;
        View.OnAttachStateChangeListener listener=new View.OnAttachStateChangeListener(){
            @Override public void onViewAttachedToWindow(View seed){View scope=AdaptiveLayout.headerOwner(adaptiveTree,seed,kind==Widget.ORCHARD);
                if(scope!=null)watchWidget(scope,kind);}
            @Override public void onViewDetachedFromWindow(View seed){}
        };v.addOnAttachStateChangeListener(listener);if(v.isAttachedToWindow())listener.onViewAttachedToWindow(v);
    }
    private void installDiscovery(){
        if(!(settings.context instanceof android.app.Application))return;
        ((android.app.Application)settings.context).registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks(){
            final java.util.Map<Activity,BottomProbe> active=new java.util.IdentityHashMap<>();
            final java.util.Map<Activity,HeaderProbe> headers=new java.util.IdentityHashMap<>();
            @Override public void onActivityResumed(Activity a){try{
                if(!MarketVersion.PACKAGE.equals(a.getPackageName())||active.containsKey(a))return;
                View decor=a.getWindow().getDecorView();resumedDecors.add(decor);BottomProbe p=new BottomProbe(decor);active.put(a,p);p.queue(0);
                HeaderProbe h=new HeaderProbe(decor);headers.put(a,h);h.queue(0);
            }catch(Exception | LinkageError ignored){}}
            private void drop(Activity a){resumedDecors.remove(a.getWindow().getDecorView());BottomProbe p=active.remove(a);if(p!=null)p.close();HeaderProbe h=headers.remove(a);if(h!=null)h.close();}
            @Override public void onActivityPaused(Activity a){drop(a);}
            @Override public void onActivityDestroyed(Activity a){drop(a);}
            @Override public void onActivityCreated(Activity a,android.os.Bundle s){} @Override public void onActivityStarted(Activity a){}
            @Override public void onActivityStopped(Activity a){drop(a);} @Override public void onActivitySaveInstanceState(Activity a,android.os.Bundle s){}
        });
    }
    // Programmatic construction, existing tabs, and late content: up to three qualified lookups
    // per header role on resume/replacement. No window layout listener and no label search.
    private final class HeaderProbe implements Runnable,View.OnAttachStateChangeListener {
        final View decor;final int[] ids=new int[3];final View[] found=new View[2];int attempts;boolean closed,pending;
        HeaderProbe(View v){decor=v;String[] names={"sticky_header_wrapper","search_view_container","home_sticky_header_wrapper"};
            for(int i=0;i<ids.length;i++)ids[i]=v.getResources().getIdentifier(names[i],"id",MarketVersion.PACKAGE);}
        void queue(long ms){if(!closed&&!pending&&attempts<3){pending=true;decor.postDelayed(this,ms);}}
        @Override public void run(){pending=false;if(closed)return;attempts++;
            try{for(int i=0;i<2;i++)if(found[i]==null){View v=ids[i]==0?null:decor.findViewById(ids[i]);
                if(i==0&&v==null&&ids[2]!=0)v=decor.findViewById(ids[2]);
                if(AdaptiveLayout.headerScope(adaptiveTree,v,i==1)&&v.isAttachedToWindow()){
                    found[i]=v;v.addOnAttachStateChangeListener(this);watchWidget(v,i==0?Widget.HOME:Widget.ORCHARD,true);}}
                if(found[0]==null||found[1]==null)queue(attempts==1?300:1200);
            }catch(Exception | LinkageError ignored){close();}}
        @Override public void onViewAttachedToWindow(View v){}
        @Override public void onViewDetachedFromWindow(View v){v.removeOnAttachStateChangeListener(this);for(int i=0;i<2;i++)if(found[i]==v)found[i]=null;attempts=0;queue(0);}
        void close(){closed=true;decor.removeCallbacks(this);for(View v:found)if(v!=null)v.removeOnAttachStateChangeListener(this);}
    }
    // No global layout listener: at most three primary ID lookups (+ one fallback) per resume, not per frame.
    // Once found, watch only the small known bottom container. Late/replaced children get the same deduplicated binding.
    private final class BottomProbe implements Runnable,View.OnLayoutChangeListener,View.OnAttachStateChangeListener {
        final View decor;final int primary,secondary;View scope,nav;int attempts;boolean queued,closed;
        BottomProbe(View decor){this.decor=decor;primary=resource("tab_container_layout","bottom_tab_container_layout");secondary=resource("tab_container","bottom_tab_container");}
        int resource(String a,String b){android.content.res.Resources r=decor.getResources();int i=r.getIdentifier(a,"id",MarketVersion.PACKAGE);return i!=0?i:r.getIdentifier(b,"id",MarketVersion.PACKAGE);}
        void queue(long ms){if(!closed&&!queued&&(scope!=null||attempts<3)){queued=true;decor.postDelayed(this,ms);}}
        @Override public void run(){queued=false;if(closed)return;try{
            if(scope==null){
                if(++attempts>3)return;
                View found=primary!=0?decor.findViewById(primary):(secondary!=0?decor.findViewById(secondary):null);
                if(found==null&&attempts==3&&primary!=0&&secondary!=0)found=decor.findViewById(secondary);
                if(found==null&&attempts==3){found=AdaptiveLayout.lowerScope(adaptiveTree,decor,adaptiveTree);if(found!=null)bottomNote("semantic lower scope found");}
                if(!(found instanceof ViewGroup)){queue(attempts==1?300:1200);return;}
                scope=found;scope.addOnAttachStateChangeListener(this);scope.addOnLayoutChangeListener(this);bottomNote("resume scope found");
            }
            if(!scope.isAttachedToWindow()||(nav!=null&&nav.isAttachedToWindow()&&within(nav,scope)))return;
            forgetNav();View candidate=AdaptiveLayout.navigatorIn(adaptiveTree,scope);
            if(candidate!=null){nav=candidate;if(nav!=scope)nav.addOnAttachStateChangeListener(this);bottomNote("navigator found via resume scope");watchWidget(nav,Widget.BOTTOM,true);}
        }catch(Exception | LinkageError ignored){close();}}
        void forgetNav(){if(nav!=null&&nav!=scope)nav.removeOnAttachStateChangeListener(this);nav=null;}
        void forgetScope(){forgetNav();if(scope!=null){scope.removeOnAttachStateChangeListener(this);scope.removeOnLayoutChangeListener(this);scope=null;}}
        void close(){closed=true;decor.removeCallbacks(this);queued=false;forgetScope();}
        @Override public void onViewAttachedToWindow(View v){queue(0);}
        @Override public void onViewDetachedFromWindow(View v){if(v==scope)forgetScope();else if(v==nav)forgetNav();queue(80);}
        @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob){if(nav==null)queue(80);}
    }
    private static final class AdaptiveTree implements AdaptiveLayout.Tree<View>,AdaptiveLayout.Band<View> {
        private final int[] windowXY=new int[2],widgetXY=new int[2];
        @Override public boolean lower(View v,boolean bar){View window=v.getRootView();if(window==null||window.getWidth()<=0||v.getWidth()<=0)return false;
            window.getLocationInWindow(windowXY);v.getLocationInWindow(widgetXY);return AdaptiveLayout.inLowerBand(window.getHeight(),widgetXY[1]-windowXY[1],v.getHeight(),bar);
        }
        // Resource IDs are specific to Resources; a vendor overlay or another package must not match by entry name alone.
        private final java.util.Map<android.content.res.Resources,android.util.SparseArray<String>> names=new java.util.WeakHashMap<>();
        @Override public String id(View v){
            int key=v.getId();if(key==View.NO_ID)return "";
            android.content.res.Resources res=v.getResources();android.util.SparseArray<String> cache=names.get(res);
            if(cache==null){cache=new android.util.SparseArray<>();names.put(res,cache);}String name=cache.get(key);
            if(name!=null)return name;
            try{name=res.getResourceName(key);}catch(android.content.res.Resources.NotFoundException e){return "?";}
            if(cache.size()<192)cache.put(key,name);return name;
        }
        @Override public String type(View v){return v.getClass().getName();}
        @Override public boolean is(View v,AdaptiveLayout.Role role){switch(role){
            case GROUP:return v instanceof ViewGroup;case FRAME:return v instanceof android.widget.FrameLayout;
            case ROW:return v instanceof android.widget.LinearLayout&&((android.widget.LinearLayout)v).getOrientation()==android.widget.LinearLayout.HORIZONTAL;
            case IMAGE:return v instanceof android.widget.ImageView;case EDIT:return v instanceof android.widget.EditText;
            case TEXT:return v instanceof TextView&&!(v instanceof android.widget.EditText);default:return false;
        }}
        @Override public boolean clickable(View v){return v.isClickable();}
        static boolean hasAction(View v){return v.isClickable()||v.hasOnClickListeners()||v.isLongClickable()||v.isFocusable();}
        @Override public boolean actionable(View v){return hasAction(v);}
        @Override public int count(View v){return v instanceof ViewGroup?((ViewGroup)v).getChildCount():0;}
        @Override public View child(View v,int i){return ((ViewGroup)v).getChildAt(i);}
        @Override public View parent(View v){return v.getParent() instanceof View?(View)v.getParent():null;}
        @Override public CharSequence title(View v){return ((TextView)v).getText();}
        @Override public CharSequence description(View v){return v.getContentDescription();}
        @Override public boolean graphicText(View v){CharSequence text=((TextView)v).getText();if(!(text instanceof android.text.Spanned)||text.length()>32)return false;
            android.text.Spanned s=(android.text.Spanned)text;for(android.text.style.ReplacementSpan span:s.getSpans(0,s.length(),android.text.style.ReplacementSpan.class))
                if(s.getSpanStart(span)==0&&s.getSpanEnd(span)==s.length())return true;return false;}
        @Override public boolean spacing(View v){ViewGroup.LayoutParams p=v.getLayoutParams();return v instanceof android.widget.Space||
                p!=null&&(p.height==0||v.isLaidOut()&&v.getHeight()==0);}
        @Override public boolean passive(View v){return !hasAction(v)&&
                v.getContentDescription()==null&&v.getImportantForAccessibility()!=View.IMPORTANT_FOR_ACCESSIBILITY_YES;}
    }
    /** Optional read-only identity/title proof for an icon/span-only channel. The adapter class
     * name may be minified, but its UI owner, return namespace, instance getters, count and all
     * live tab references must agree. Missing/changed members never affect other channels. */
    private static final class HeaderTitles {
        final ViewAccess.Pager views;final Method adapter,count,title;
        HeaderTitles(ViewAccess.Pager v,Method a,Method c,Method t){views=v;adapter=a;count=c;title=t;}
        static HeaderTitles resolve(ClassLoader loader){try{
            Class<?> base=Class.forName("com.xiaomi.market.common.component.pager.BasePagerTabContainer",false,loader),
                    page=Class.forName("miuix.viewpager.widget.ViewPager",false,loader),original=Class.forName("androidx.viewpager.widget.OriginalViewPager",false,loader);
            Method a=original.getMethod("getAdapter");Class<?> owner=a.getReturnType();if(!owner.getName().startsWith("androidx.viewpager.widget.")||
                    !original.isAssignableFrom(page)||!ViewGroup.class.isAssignableFrom(original)||!ViewGroup.class.isAssignableFrom(base))return null;
            Method c=owner.getMethod("getCount"),t=owner.getMethod("getPageTitle",int.class);
            if(c.getReturnType()!=int.class||t.getReturnType()!=CharSequence.class||java.lang.reflect.Modifier.isStatic(a.getModifiers())||
                    java.lang.reflect.Modifier.isStatic(c.getModifiers())||java.lang.reflect.Modifier.isStatic(t.getModifiers()))return null;
            return new HeaderTitles(new ViewAccess.Pager(base,View.class,page,original),a,c,t);
        }catch(ReflectiveOperationException | RuntimeException | LinkageError unavailable){return null;}}
        void apply(AdaptiveLayout.Home<View> home){try{
            if(!home.needsModelTitles()||views.count(home.pager)!=home.cells.size())return;
            Object page=views.nativePager(home.pager);if(page==null)return;Object model=adapter.invoke(page);
            if(model==null||(int)count.invoke(model)!=home.cells.size())return;
            List<View> nativeTabs=new ArrayList<>();List<CharSequence> titles=new ArrayList<>();
            for(int i=0;i<home.cells.size();i++){Object v=views.tab(home.pager,i);AdaptiveLayout.HomeCell<View> c=home.cells.get(i);
                if(!(v instanceof View)||v!=c.slot&&v!=c.button)return;nativeTabs.add((View)v);}
            for(int i=0;i<nativeTabs.size();i++)titles.add((CharSequence)title.invoke(model,i));
            if(adapter.invoke(page)==model&&(int)count.invoke(model)==nativeTabs.size())home.modelTitles(nativeTabs,titles);
        }catch(ReflectiveOperationException | RuntimeException | LinkageError ignored){/* Visual witnesses remain authoritative. */}}
    }
    private AdaptiveLayout.Home<View> header(View scope,List<View> watched){AdaptiveLayout.Home<View> h=AdaptiveLayout.home(adaptiveTree,scope,watched);
        if(h!=null&&headerTitles!=null)headerTitles.apply(h);return h;}
    private boolean adaptiveEnabled(Widget kind){
        switch(kind){
            case BOTTOM:return flags[ConfigProvider.SHORT_DRAMA]||flags[ConfigProvider.GAMES]||flags[ConfigProvider.MINI_GAMES];
            case INPUT:return flags[ConfigProvider.SEARCH_HISTORY_ONLY];case MINE:return flags[ConfigProvider.MINE_RECOMMEND];
            case ORCHARD:return flags[ConfigProvider.ORCHARD];
            case HOME:return homeMask()!=0||launchOpen();
        }
        return false;
    }
    private int homeMask(){int mask=0;for(int i=0;i<ConfigProvider.HOME_LABELS.length;i++)if(flags[ConfigProvider.HOME_FIRST+i])mask|=1<<i;return mask;}
    private boolean launchOpen(){return launch!=null&&!launch.done&&launch.open(startTab,android.os.SystemClock.uptimeMillis());}
    private boolean hideDestination(int index){
        return (index==1&&flags[ConfigProvider.SHORT_DRAMA])||(index==2&&flags[ConfigProvider.GAMES])||(index==3&&flags[ConfigProvider.MINI_GAMES]);
    }
    private final class AdaptiveBinding implements View.OnAttachStateChangeListener,View.OnLayoutChangeListener,Runnable,AdaptiveLayout.HeaderState<View> {
        final View root;final Widget kind;final java.util.Map<View,OriginalView> edits=new java.util.IdentityHashMap<>();
        View layoutParent;boolean watching,pending;AdaptiveBottom bottom;HeaderWatch headerWatch;
        final AdaptiveLayout.Trace trace=new AdaptiveLayout.Trace();int retries;
        final int activitySlotId;int loggedSlotFlag=-1;java.util.Set<String> slotStages;
        void slotNote(String stage){if(slotStages==null)slotStages=new java.util.HashSet<>();if(slotStages.add(stage))
            HookRuntime.log("MarketLite: adaptive home activity slot host="+activitySlotId+" "+stage);}
        View expectedStart;final Runnable expireStart=this::refresh,clickStart=this::clickStart;
        boolean launchScene(AdaptiveLayout.Home<View> home){return home!=null&&root.hasWindowFocus()&&root.getWindowVisibility()==View.VISIBLE&&
                resumedDecors.contains(root.getRootView())&&root.isShown()&&!root.isLayoutRequested()&&!home.row.isLayoutRequested()&&!home.pager.isLayoutRequested();}
        boolean onScreen(View button){
            if(button==null||!button.isAttachedToWindow()||!button.isShown()||!button.isEnabled()||!button.isClickable()||!button.hasOnClickListeners()||
                    button.isPressed()||button.getWidth()<=0||button.getHeight()<=0)return false;
            for(View v=button;v!=null;v=adaptiveTree.parent(v))if(v.getAlpha()!=1f||v.isPressed())return false;
            Rect r=new Rect();return button.getLocalVisibleRect(r)&&r.left<=0&&r.top<=0&&r.right>=button.getWidth()&&r.bottom>=button.getHeight();
        }
        void prepareStart(AdaptiveLayout.Home<View> home){
            if(expectedStart!=null||!launchOpen()||!launchScene(home))return;
            View button=home.launchButton(adaptiveTree,this,startTab,homeMask());
            if(!onScreen(button)){launch.done=true;schedule();return;} // Never wait for the user to scroll a target into view.
            expectedStart=button;root.post(clickStart);
        }
        void clickStart(){View expected=expectedStart;expectedStart=null;
            if(expected==null||!launch.claim(startTab,android.os.SystemClock.uptimeMillis()))return;
            try{ // Queued after layout; re-prove window, identity, role, selection, settings and bounds after any rebind.
                AdaptiveLayout.Home<View> home=header(root,new ArrayList<>());
                if(watching&&launchScene(home)&&home.launchButton(adaptiveTree,this,startTab,homeMask())==expected&&onScreen(expected))expected.performClick();
            }catch(Exception | LinkageError ignored){}finally{schedule();}
        }
        final Runnable settle=new Runnable(){public void run(){if(watching&&bottom==null){refresh();if(watching&&bottom==null)retry();}}};
        void retry(){if(kind==Widget.BOTTOM&&retries<3){int step=retries++;root.postDelayed(settle,step==0?120:(step==1?500:1400));}}
        AdaptiveBinding(View root,Widget kind){this.root=root;this.kind=kind;this.activitySlotId=kind==Widget.ORCHARD?++activitySlotSequence:0;}
        @Override public void onViewAttachedToWindow(View v){adaptiveAttached.add(this);if(kind==Widget.BOTTOM)bottomNote("candidate attached");refresh();}
        @Override public void onViewDetachedFromWindow(View v){adaptiveAttached.remove(this);stop();}
        @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob){
            schedule();
        }
        void schedule(){if(watching&&!pending){pending=true;root.postOnAnimation(this);}}
        @Override public boolean active(View v){return v.isSelected()||v.isActivated();}
        @Override public boolean occupies(View v){OriginalView s=edits.get(v);return v.getVisibility()!=View.GONE||s!=null&&s.visibilityChanged&&s.visibility!=View.GONE;}
        @Override public boolean visible(View v){OriginalView state=edits.get(v);return v.isEnabled()&&(v.getVisibility()==View.VISIBLE||
                v.getVisibility()==View.GONE&&state!=null&&state.visibilityChanged&&state.visibility==View.VISIBLE); }
        @Override public void run(){pending=false;if(watching)refresh();}
        void refresh(){
            try{
                if(!root.isAttachedToWindow()){stop();return;}
                if(kind==Widget.ORCHARD){int value=flags[ConfigProvider.ORCHARD]?1:0;if(value!=loggedSlotFlag){loggedSlotFlag=value;
                    HookRuntime.log("MarketLite: adaptive home activity slot host="+activitySlotId+" ORCHARD="+value+" (local presentation)");}}
                if(!adaptiveEnabled(kind)){stop();return;}
                if(!watching){watching=true;root.addOnLayoutChangeListener(this);layoutParent=adaptiveTree.parent(root);if(layoutParent!=null)layoutParent.addOnLayoutChangeListener(this);retries=0;retry();
                    if(kind==Widget.HOME&&launchOpen())root.postDelayed(expireStart,Math.max(1,launch.until-android.os.SystemClock.uptimeMillis()+1));}
                if(kind==Widget.BOTTOM){
                    AdaptiveLayout.Bar<View> bar=AdaptiveLayout.bottom(adaptiveTree,root,trace);
                    if(bottom!=null&&!bottom.same(bar))releaseBottom();
                    if(bar!=null&&!adaptiveTree.lower(bar.frame,true)){releaseBottom();if(root.getHeight()>0)bottomNote("geometry pending: bottom placement");return;}
                    if(bar!=null){
                        bottomNote("fingerprint accepted, slots="+bar.tabs.size());
                        if(bottom==null)bottom=new AdaptiveBottom(this,bar);
                        if(bottom.align()){bottomNote("capsule active, visible="+(bar.tabs.size()-Integer.bitCount(bottom.hidden)));
                            root.removeCallbacks(settle);bottom.listen();}
                        else{if(root.getWidth()>0)bottomNote("geometry pending: "+bottom.stage);releaseBottom();}
                    }else if(root.getWidth()>0)bottomNote("fingerprint pending: "+trace.stage);
                    return;
                }
                List<View> want=new ArrayList<>(),watched=null,wrap=null;AdaptiveLayout.Home<View> home=null;
                if(kind==Widget.INPUT&&AdaptiveLayout.searchInput(adaptiveTree,root))want.add(root);
                else if(kind==Widget.MINE&&AdaptiveLayout.mineFeed(adaptiveTree,root,AdaptiveLayout.FEED))want.add(root);
                else if(kind==Widget.HOME||kind==Widget.ORCHARD){
                    watched=new ArrayList<>();watched.add(root);
                    if(kind==Widget.ORCHARD){View target=AdaptiveLayout.orchard(adaptiveTree,root,watched,trace);slotNote(trace.stage);if(target!=null)want.add(target);}
                    else{home=header(root,watched);
                        if(home!=null){want=home.hidden(this,homeMask());
                            // GONE reflows the real slots AND zero-height spacers. Preserve every child index,
                            // click listener, native relative edge/indicator and intrinsic touch-target size.
                            if(!want.isEmpty()){wrap=new ArrayList<>();int viewport=home.pager.getWidth();
                                for(View v=home.row;v!=home.pager;v=adaptiveTree.parent(v)){
                                    if(viewport<=0||v.getMinimumWidth()>viewport){want.clear();wrap.clear();break;}
                                    OriginalView s=edits.get(v);ViewGroup.LayoutParams p=v.getLayoutParams();
                                    if(p!=null&&(p.width>viewport||s!=null&&s.resized&&s.originalParams==p&&s.width>viewport&&p.width==s.appliedWidth))wrap.add(v);
                                }
                            }
                        }
                    }
                }
                java.util.Iterator<java.util.Map.Entry<View,OriginalView>> it=edits.entrySet().iterator();
                while(it.hasNext()){java.util.Map.Entry<View,OriginalView> e=it.next();if(!want.contains(e.getKey())&&(wrap==null||!wrap.contains(e.getKey()))){undo(e.getKey(),e.getValue());it.remove();}}
                if(wrap!=null)for(View v:wrap){ViewGroup.LayoutParams p=v.getLayoutParams();if(p.width<=0)continue;
                    // The host may have supplied fresh params or rewritten the width during rebinding.
                    edits.remove(v);OriginalView s=snapshot(v);s.resized=true;s.appliedWeight=s.weight;s.appliedWidth=ViewGroup.LayoutParams.WRAP_CONTENT;
                    p.width=s.appliedWidth;v.setLayoutParams(p);}
                for(View v:want){
                    if(kind==Widget.INPUT){TextView field=(TextView)v;ColorStateList previous=field.getHintTextColors();
                        if(previous!=null&&previous!=HIDDEN_HINT){OriginalView s=snapshot(v);s.previousHintColors=previous;s.searchHintChanged=true;field.setHintTextColor(HIDDEN_HINT);}
                    }else if(v.getVisibility()==View.VISIBLE||kind==Widget.HOME&&v.getVisibility()==View.INVISIBLE&&adaptiveTree.spacing(v)){
                        OriginalView s=snapshot(v);s.visibilityChanged=true;s.appliedVisibility=View.GONE;v.setVisibility(View.GONE);
                        if(kind==Widget.ORCHARD)slotNote("applied: activity branch GONE");}
                }
                if(watched!=null){if(headerWatch==null)headerWatch=new HeaderWatch(this);headerWatch.reset(watched,home);}
            }catch(Exception | LinkageError ignored){stop();}
        }
        private void undo(View v,OriginalView edit){boolean owned=kind==Widget.ORCHARD&&edit.visibilityChanged&&v.getVisibility()==edit.appliedVisibility;
            edit.restore(v);if(owned)slotNote("restored: activity branch visibility");}
        private OriginalView snapshot(View v){OriginalView s=edits.get(v);if(s==null){s=new OriginalView(v);edits.put(v,s);}return s;}
        void releaseBottom(){AdaptiveBottom old=bottom;bottom=null;if(old!=null)old.close();}
        void stop(){
            if(watching){watching=false;root.removeOnLayoutChangeListener(this);if(layoutParent!=null)layoutParent.removeOnLayoutChangeListener(this);layoutParent=null;}
            if(pending){root.removeCallbacks(this);pending=false;}root.removeCallbacks(settle);
            root.removeCallbacks(expireStart);root.removeCallbacks(clickStart);if(expectedStart!=null){expectedStart=null;launch.done=true;}
            releaseBottom();if(headerWatch!=null){headerWatch.close();headerWatch=null;}
            for(java.util.Map.Entry<View,OriginalView> e:edits.entrySet())try{undo(e.getKey(),e.getValue());}catch(Exception | LinkageError ignored){}
            edits.clear();
        }
    }

    /** A selected flag, a same-width title, an icon description, or a GONE child's binding can
     * change without any layout event. Compare ONLY the cached header witnesses on draw; rebuild
     * the bounded scene once on change. No drawing overrides, full-tree walks or per-frame allocations. */
    private static final class HeaderWatch implements android.view.ViewTreeObserver.OnPreDrawListener {
        final AdaptiveBinding owner;final android.view.ViewTreeObserver observer;View[] nodes=new View[0];
        ViewGroup[] parents;int[] positions,states,ids;String[] titles,descriptions;AdaptiveLayout.Home<View> home;
        HeaderWatch(AdaptiveBinding b){owner=b;observer=b.root.getViewTreeObserver();observer.addOnPreDrawListener(this);}
        static int state(View v){return (v instanceof ViewGroup?((ViewGroup)v).getChildCount()<<8:0)|v.getVisibility()|
                (v.getContentDescription()!=null||v.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_YES?1:0)|
                (AdaptiveTree.hasAction(v)?2:0)|(v.isSelected()?16:0)|(v.isActivated()?32:0)|(v.isEnabled()?64:0)|(v.isClickable()?128:0);}
        private static final String LONG_COPY="[long text outside the header label budget]";
        static String shortCopy(CharSequence s){return s==null?null:s.length()>32?LONG_COPY:s.toString();}
        static boolean same(String s,CharSequence c){return s==null?c==null:s==LONG_COPY?c!=null&&c.length()>32:c!=null&&s.contentEquals(c);}
        void reset(List<View> list,AdaptiveLayout.Home<View> header){
            if(home!=null&&(header==null||home.row!=header.row||home.pager!=header.pager)){home.row.removeOnLayoutChangeListener(owner);home.pager.removeOnLayoutChangeListener(owner);}
            if(header!=null&&(home==null||home.row!=header.row||home.pager!=header.pager)){header.row.addOnLayoutChangeListener(owner);header.pager.addOnLayoutChangeListener(owner);}
            home=header;nodes=list.toArray(new View[0]);int n=nodes.length;parents=new ViewGroup[n];positions=new int[n];states=new int[n];ids=new int[n];
            titles=owner.kind==Widget.HOME?new String[n]:null;descriptions=titles==null?null:new String[n];
            for(int i=0;i<n;i++){View v=nodes[i];ViewGroup p=v.getParent() instanceof ViewGroup?(ViewGroup)v.getParent():null;
                parents[i]=p;positions[i]=p==null?-1:p.indexOfChild(v);states[i]=state(v);ids[i]=v.getId();
                if(titles!=null){if(v instanceof TextView)titles[i]=shortCopy(((TextView)v).getText());descriptions[i]=shortCopy(v.getContentDescription());}}}
        @Override public boolean onPreDraw(){try{if(!owner.pending&&owner.watching&&owner.root.isShown())for(int i=0;i<nodes.length;i++){
            View v=nodes[i];ViewGroup p=parents[i];if(v.getParent()!=p||p!=null&&p.getChildAt(positions[i])!=v||state(v)!=states[i]||v.getId()!=ids[i]||
                    titles!=null&&(v instanceof TextView&&!same(titles[i],((TextView)v).getText())||!same(descriptions[i],v.getContentDescription()))){owner.schedule();return true;}}
            if(!owner.pending&&home!=null)owner.prepareStart(home);
            }catch(RuntimeException | LinkageError stale){owner.stop();}return true;}
        void close(){if(home!=null){home.row.removeOnLayoutChangeListener(owner);home.pager.removeOnLayoutChangeListener(owner);}if(observer.isAlive())observer.removeOnPreDrawListener(this);}
    }

    void install(ClassLoader loader){
        access=new ViewAccess(loader,View.class);
        installHomeIndicator(loader);
        installHomeTransitions(loader);
        installMineItemFallback(loader);
        HookRuntime.findAndHookMethod(Activity.class,"onResume",new HookRuntime.Callback(){
            @Override protected void after(HookRuntime.Call p){
                if(p.hasThrowable())return;
                Activity a=(Activity)p.thisObject;
                if(!"com.xiaomi.market".equals(a.getPackageName()))return;
                settings.refresh();
                View decor=a.getWindow().getDecorView();
                roots.add(decor);
                if(ViewAccess.marked(decor,ViewAccess.Mark.ACTIVITY_DECOR)){safeScan(decor);return;}
                ViewAccess.mark(decor,ViewAccess.Mark.ACTIVITY_DECOR,true);
                decor.getViewTreeObserver().addOnGlobalLayoutListener(new android.view.ViewTreeObserver.OnGlobalLayoutListener(){
                    boolean pending;
                    @Override public void onGlobalLayout(){
                        if(layoutFault||!hasUiRules())return;
                        try{applyFeaturedBeforeDraw(decor);}catch(Exception | LinkageError e){layoutFailure(e);return;}
                        // 合并密集布局事件，同时保证最后一次布局也能扫描，避免固定节流漏掉新控件。
                        if(pending)return;pending=true;decor.postDelayed(()->{pending=false;if(decor.isAttachedToWindow()&&decor.getWindowVisibility()==View.VISIBLE)safeScan(decor);},100);
                    }
                });
                safeScan(decor);
            }
        });
        {
            try {
                Class<?> cls=Class.forName("com.xiaomi.market.business_ui.search.NativeSearchGuideFragment",false,loader);
                try{HookRuntime.findAndHookMethod(cls,"onViewCreated",View.class,android.os.Bundle.class,new HookRuntime.Callback(){
                    @Override protected void after(HookRuntime.Call p){if(!p.hasThrowable()&&p.args[0] instanceof View){View root=(View)p.args[0];ViewAccess.mark(root,ViewAccess.Mark.SEARCH_GUIDE,true);safeScan(root);}}
                });}catch(Exception | LinkageError e){HookRuntime.log("MarketLite: search footer view not matched");}
                Class<?> historyType=Class.forName("com.xiaomi.market.common.component.componentbeans.SearchHistoryComponent",false,loader);
                Method parse=cls.getDeclaredMethod("parseResponseData",org.json.JSONObject.class,boolean.class);
                if(parse.getReturnType()!=List.class||java.lang.reflect.Modifier.isStatic(parse.getModifiers()))throw new NoSuchMethodException("search history shape");
                HookRuntime.hook(parse,new HookRuntime.Callback(){
                    @Override protected void after(HookRuntime.Call p){
                        if(p.hasThrowable()||!settings.flags[ConfigProvider.SEARCH_HISTORY_ONLY]||!(p.getResult() instanceof List))return;
                        List<?> result=(List<?>)p.getResult();List<Object> history=new ArrayList<>();
                        for(Object item:result)if(item!=null&&item.getClass()==historyType)history.add(item);
                        p.setResult(history);
                    }
                });
                HookRuntime.log("MarketLite attached: search guide history filter");
            }catch(Exception | LinkageError e){HookRuntime.log("MarketLite: search guide not matched");}
        }
    }
    private boolean homeCustomized(){if(layoutFault)return false;if(!SettingsPolicy.DEFAULT_ORDER.equals(order))return true;for(int i=ConfigProvider.HOME_FIRST;i<ConfigProvider.HOME_FIRST+SettingsPolicy.HOME_COUNT;i++)if(flags[i])return true;return false;}
    private boolean skipLongTransition(Object pager,int target){
        if(!homeCustomized()||!ViewAccess.marked(pager,ViewAccess.Mark.HOME_PAGER))return false;
        int current=access.pager.currentItem(pager);
        return current>=0&&target>=0&&current!=target&&(Math.abs(current-target)>1||!SettingsPolicy.DEFAULT_ORDER.equals(order));
    }
    private void installHomeTransitions(ClassLoader loader){
        try{Class<?> pager=Class.forName("androidx.viewpager.widget.OriginalViewPager",false,loader);
            HookRuntime.findAndHookMethod(pager,"setCurrentItem",int.class,new HookRuntime.Callback(){@Override protected void before(HookRuntime.Call p){int target=(Integer)p.args[0];if(skipLongTransition(p.thisObject,target)&&access.pager.selectWithoutAnimation(p.thisObject,target))p.setResult(null);}});
            HookRuntime.findAndHookMethod(pager,"setCurrentItem",int.class,boolean.class,new HookRuntime.Callback(){@Override protected void before(HookRuntime.Call p){if((Boolean)p.args[1]&&skipLongTransition(p.thisObject,(Integer)p.args[0]))p.args[1]=false;}});
            HookRuntime.log("MarketLite attached: compact home transitions");
        }catch(Exception | LinkageError e){HookRuntime.log("MarketLite: home transition not matched");}
    }
    private static final class MineBinding {
        final java.lang.ref.WeakReference<Object> adapter;
        final List<?> original;
        List<?> applied;boolean pending;
        MineBinding(Object adapter,List<?> data){this.adapter=new java.lang.ref.WeakReference<>(adapter);original=new ArrayList<>(data);applied=new ArrayList<>(data);}
    }
    private int mineIndex(Object item){
        String label=access.mine.name(item);if(label==null)return -1;
        for(int i=0;i<ConfigProvider.MINE_LABELS.length;i++)if(ConfigProvider.MINE_LABELS[i].equals(label))return i;
        return -1;
    }
    private List<Object> visibleMineItems(List<?> original){List<Object> result=new ArrayList<>();for(Object item:original){int index=mineIndex(item);if(layoutFault||index<0||!flags[ConfigProvider.MINE_FLAGS[index]])result.add(item);}return result;}
    private boolean anyMineHidden(){if(layoutFault)return false;for(int index:ConfigProvider.MINE_FLAGS)if(flags[index])return true;return false;}
    private boolean allMineHidden(){for(int index:ConfigProvider.MINE_FLAGS)if(!flags[index])return false;return true;}
    private void releaseMineView(View v){OriginalView state=changedViews.remove(v);if(state!=null)state.restore(v);}
    private void updateMineGrid(View grid,List<?> visible){if(visible.isEmpty()){if(changeVisibility(grid,View.GONE))HookRuntime.log("MarketLite UI: hidden empty mine shortcuts card");}else releaseMineView(grid);}
    // True only when the host adapter already contains the verified, filtered empty list.
    private boolean reconcileMineGrid(View grid){
        if(!anyMineHidden()&&!mineBindings.containsKey(grid))return false;
        try{
            Object adapter=access.mine.adapter(grid);List<?> raw=access.mine.data(adapter);
            if(raw==null){releaseMineView(grid);return false;}
            List<?> current=new ArrayList<>(raw);MineBinding binding=mineBindings.get(grid);
            if(binding==null||binding.adapter.get()!=adapter||!binding.applied.equals(current)){
                boolean known=false;for(Object item:current)if(mineIndex(item)>=0){known=true;break;}
                if(!known){mineBindings.remove(grid);releaseMineView(grid);return false;}
                binding=new MineBinding(adapter,current);mineBindings.put(grid,binding);
            }
            List<Object> visible=visibleMineItems(binding.original);
            if(current.equals(visible)){updateMineGrid(grid,visible);return visible.isEmpty();}
            if(binding.pending)return false;
            final MineBinding target=binding;target.pending=true;
            if(!grid.post(()->{try{
                if(mineBindings.get(grid)!=target||access.mine.adapter(grid)!=adapter)return;
                List<?> latest=access.mine.data(adapter);
                if(latest==null||!target.applied.equals(latest))return; // Don't overwrite a newer host bind.
                List<Object> next=visibleMineItems(target.original);
                if(latest.equals(next)){updateMineGrid(grid,next);return;} // Settings changed while queued; no redundant host call.
                if(!access.mine.replace(adapter,next)){mineRefreshUnavailable();return;}
                target.applied=new ArrayList<>(next);updateMineGrid(grid,next);
                HookRuntime.log("MarketLite UI: mine shortcuts "+target.original.size()+" -> "+next.size());
            }catch(Exception | LinkageError e){mineRefreshUnavailable();}finally{target.pending=false;}}))target.pending=false;
        }catch(Exception | LinkageError e){if(observed.add("mine adapter unavailable"))HookRuntime.log("MarketLite: mine adapter unavailable");}
        return false;
    }
    private void mineRefreshUnavailable(){if(observed.add("mine shortcut refresh unavailable"))HookRuntime.log("MarketLite: mine shortcut refresh unavailable");}
    private void installMineItemFallback(ClassLoader loader){
        try{Class<?> view=Class.forName("com.xiaomi.market.common.component.mine_middle.MineMiddleAppManagerItemView",false,loader);Class<?> context=Class.forName("com.xiaomi.market.common.component.base.INativeFragmentContext",false,loader);Class<?> bean=Class.forName("com.xiaomi.market.common.component.componentbeans.BaseNativeBean",false,loader);
            HookRuntime.findAndHookMethod(view,"onBindData",context,bean,int.class,new HookRuntime.Callback(){@Override protected void after(HookRuntime.Call p){if(!p.hasThrowable()&&p.thisObject instanceof View)applyMineItem((View)p.thisObject);}});
        }catch(Exception | LinkageError e){HookRuntime.log("MarketLite: mine item fallback unavailable");}
    }
    private void applyMineItem(View v){
        int index=-1;for(int i=0;i<ConfigProvider.MINE_LABELS.length;i++)if(text(v,ConfigProvider.MINE_LABELS[i])){index=i;break;}
        if(layoutFault||index<0||!flags[ConfigProvider.MINE_FLAGS[index]]){OriginalView state=changedViews.remove(v);if(state!=null)state.restore(v);return;}
        ViewGroup.LayoutParams lp=v.getLayoutParams();if(lp==null)return;
        if(lp.width!=0){OriginalView state=remember(v);state.resized=true;state.appliedWidth=0;state.appliedWeight=lp instanceof android.widget.LinearLayout.LayoutParams?((android.widget.LinearLayout.LayoutParams)lp).weight:0;lp.width=0;v.setLayoutParams(lp);}changeVisibility(v,View.GONE);
    }
    private void installHomeIndicator(ClassLoader loader){
        try{
            Class<?> base=Class.forName("com.xiaomi.market.common.component.pager.BasePagerTabContainer",false,loader);
            Class<?> pager=Class.forName("com.xiaomi.market.common.component.pager.PagerTabContainer",false,loader);
            HookRuntime.findAndHookMethod(pager,"performDraw",int.class,float.class,float.class,int.class,float.class,android.graphics.Paint.class,android.graphics.Canvas.class,new HookRuntime.Callback(){
                @Override protected void before(HookRuntime.Call p){
                    if(!(p.thisObject instanceof View)||!inside((View)p.thisObject,"sticky_header_wrapper"))return;
                    float offset=indicatorOffset(p.thisObject,access.pager.position(p.thisObject),access.pager.offset(p.thisObject));if(offset==0)return;
                    android.graphics.Canvas canvas=(android.graphics.Canvas)p.args[6];p.setObjectExtra("marketlite.indicatorSave",canvas.save());canvas.translate(offset,0);
                }
                @Override protected void after(HookRuntime.Call p){Object saved=p.getObjectExtra("marketlite.indicatorSave");if(saved instanceof Integer)((android.graphics.Canvas)p.args[6]).restoreToCount((Integer)saved);}
            });
            HookRuntime.findAndHookMethod(base,"getIndicatorPos",int.class,float.class,new HookRuntime.Callback(){
                @Override protected void after(HookRuntime.Call p){if(p.thisObject instanceof View&&inside((View)p.thisObject,"sticky_header_wrapper")&&p.getResult() instanceof android.graphics.Rect){float offset=indicatorOffset(p.thisObject,(Integer)p.args[0],(Float)p.args[1]);if(offset!=0){android.graphics.Rect rect=new android.graphics.Rect((android.graphics.Rect)p.getResult());rect.offset(Math.round(offset),0);p.setResult(rect);}}}
            });
            HookRuntime.findAndHookMethod(base,"scrollTab",int.class,float.class,new HookRuntime.Callback(){
                @Override protected void before(HookRuntime.Call p){if(homeTabsFit(p.thisObject)){View pager=(View)p.thisObject;if(pager.getScrollX()!=0)pager.scrollTo(0,pager.getScrollY());p.setResult(null);}}
            });
            HookRuntime.findAndHookMethod(android.widget.HorizontalScrollView.class,"scrollTo",int.class,int.class,new HookRuntime.Callback(){
                @Override protected void before(HookRuntime.Call p){if(homeTabsFit(p.thisObject))p.args[0]=0;}
            });
            HookRuntime.log("MarketLite attached: home indicator alignment");
        }catch(Exception | LinkageError e){HookRuntime.log("MarketLite: home indicator not matched");}
    }
    private boolean homeTabsFit(Object pager){return homeCustomized()&&pager instanceof View&&ViewAccess.marked(pager,ViewAccess.Mark.HOME_TABS_FIT)&&inside((View)pager,"sticky_header_wrapper");}
    private float indicatorOffset(Object pager,int index,float fraction){
        try{int count=access.pager.count(pager);if(index<0||index>=count||Float.isNaN(fraction))return 0;
            View current=(View)access.pager.tab(pager,index);if(current==null)return 0;float from=current.getTranslationX();
            if(fraction>0&&index+1<count){View next=(View)access.pager.tab(pager,index+1);if(next!=null)return from*(1-fraction)+next.getTranslationX()*fraction;}
            return from;
        }catch(Exception e){return 0;}
    }
    /** 只缓存目标进程中的资源名称，不记录用户文本、账号或网络数据。 */
    private static String id(View v){int id=v.getId();if(id==View.NO_ID)return "";String name=RESOURCE_NAMES.get(id);if(name!=null)return name;try{name=v.getResources().getResourceEntryName(id);}catch(Exception e){name="";}RESOURCE_NAMES.put(id,name);return name;}
    private static boolean text(View v,String label){if(v instanceof TextView && label.equals(((TextView)v).getText().toString().trim()))return true;if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)if(text(g.getChildAt(i),label))return true;}return false;}
    private static boolean isolated(View v,String label,String[] others){if(!text(v,label))return false;for(String other:others)if(!other.equals(label)&&text(v,other))return false;return true;}
    private static boolean inside(View v,String container){for(android.view.ViewParent p=v.getParent();p instanceof View;p=p.getParent())if(id((View)p).equals(container))return true;return false;}
    private static boolean insideSearchGuide(View v){for(View current=v;current!=null;current=current.getParent() instanceof View?(View)current.getParent():null)if(ViewAccess.marked(current,ViewAccess.Mark.SEARCH_GUIDE))return true;return false;}
    private void applyFeaturedBeforeDraw(View decor){
        if(!flags[ConfigProvider.FEATURED])return;
        if(detailViewId<0){detailViewId=decor.getResources().getIdentifier("detail_pager_tab_bg_layout","id","com.xiaomi.market");pagerViewId=decor.getResources().getIdentifier("pager_tab_container","id","com.xiaomi.market");}
        if(detailViewId==0||pagerViewId==0)return;View detail=decor.findViewById(detailViewId);if(detail==null)return;View pager=detail.findViewById(pagerViewId);if(pager instanceof ViewGroup)featuredTab((ViewGroup)pager);
    }
    private void searchPrompt(View view,String name){
        if(("search_text_switcher_one".equals(name)||"search_text_switcher_two".equals(name))&&view.getClass()==TextView.class){
            if(!(view.getParent() instanceof View))return;
            View parent=(View)view.getParent();
            if(!"search_text_switcher".equals(id(parent))||!"com.xiaomi.market.widget.SearchTextViewSwitcher".equals(parent.getClass().getName()))return;
            TextView label=(TextView)view;
            if(label.getTransformationMethod()!=HOME_SEARCH_LABEL){
                OriginalView state=remember(label);
                state.previousTransform=label.getTransformationMethod();state.searchLabelChanged=true;
                label.setTransformationMethod(HOME_SEARCH_LABEL);
            }
        }else if("input".equals(name)&&view instanceof android.widget.AutoCompleteTextView&&"ClearableAutoCompleteTextView".equals(view.getClass().getSimpleName())
                &&"android".equals(view.getResources().getResourcePackageName(view.getId()))){
            for(android.view.ViewParent p=view.getParent();p instanceof View;p=p.getParent()){
                View panel=(View)p;
                if(!"search_panel".equals(id(panel))||!"ActionBarSearchViewH5".equals(panel.getClass().getSimpleName()))continue;
                // 保留 hint 原值、输入文字及其颜色，避免干扰商店的空查询和输入法处理。
                TextView input=(TextView)view;
                if(input.getHintTextColors()!=HIDDEN_HINT){
                    OriginalView state=remember(input);state.previousHintColors=input.getHintTextColors();state.searchHintChanged=true;
                    input.setHintTextColor(HIDDEN_HINT);
                }
                break;
            }
        }
    }
    private void scan(View v){
        String n=id(v);boolean hide=false;
        if(n.equals("pager_tab_container")&&v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            if(inside(v,"sticky_header_wrapper"))homeTabs(group);
            else if(flags[ConfigProvider.FEATURED]&&inside(v,"detail_pager_tab_bg_layout"))featuredTab(group);
        }
        if(n.equals("tab_container")&&v instanceof ViewGroup&&inside(v,"tab_container_layout")){
            if("com.xiaomi.market.widget.BottomTabLayoutMiux4".equals(v.getClass().getName())){
                // 新容器内绝不走旧版递归文字匹配/平移路径，包含未知布局时也原样保留。
                miuxBottomTabs((ViewGroup)v);return;
            }
            bottomTabs((ViewGroup)v);
        }
        if(flags[ConfigProvider.ORCHARD]&&(n.equals("top_bar_orchard")||(n.equals("entrance")&&inside(v,"main_search_with_download"))))hide=true;
        if(flags[ConfigProvider.SEARCH_AD]&&n.equals("native_search_top_ad_view")){
            collapseAd(v);
            if(v.getParent() instanceof ViewGroup){
                ViewGroup wrapper=(ViewGroup)v.getParent();
                if(wrapper.getChildCount()==1 && wrapper.getParent() instanceof ViewGroup && ((ViewGroup)wrapper.getParent()).getClass().getName().contains("RecyclerView"))collapseAd(wrapper);
            }
            return;
        }
        if(flags[ConfigProvider.SEARCH_HISTORY_ONLY]){
            searchPrompt(v,n);
            if(n.equals("hot_word_root")||n.equals("hotwords_root")||n.equals("search_related_recommend_root"))hide=true;
        }
        if(flags[ConfigProvider.SEARCH_END]&&v instanceof TextView&&"到底啦".contentEquals(((TextView)v).getText())&&insideSearchGuide(v))hide=true;
        if(n.equals("tab_view_root")&&inside(v,"tab_container_layout")){
            String[] tabs={"首页","短剧","游戏","小游戏","我的"};
            if(v.getParent() instanceof ViewGroup)bottomTabs((ViewGroup)v.getParent());
            if((flags[ConfigProvider.SHORT_DRAMA]&&isolated(v,"短剧",tabs))||(flags[ConfigProvider.MINI_GAMES]&&isolated(v,"小游戏",tabs))||(flags[ConfigProvider.GAMES]&&isolated(v,"游戏",tabs))){
                if(v.getVisibility()==View.VISIBLE&&changeVisibility(v,View.INVISIBLE))HookRuntime.log("MarketLite UI: hidden bottom tab");return;
            }
        }
        if(flags[ConfigProvider.MINE_RECOMMEND]&&n.equals("mine_ad_container"))hide=true;
        if((n.equals("mine_middle_menu_container")||n.equals("mine_standard_product_menu_container"))&&v instanceof ViewGroup){
            ViewGroup menu=(ViewGroup)v;boolean confirmedEmpty=false;
            for(int i=0;i<menu.getChildCount();i++){View grid=menu.getChildAt(i);
                if("com.xiaomi.market.common.component.mine_middle.MineMiddleGridView".equals(grid.getClass().getName())&&reconcileMineGrid(grid))confirmedEmpty=true;
            }
            if(n.equals("mine_middle_menu_container")){
                if(allMineHidden()&&menu.getChildCount()==1&&confirmedEmpty)hide=true;else releaseMineView(menu);
            }
        }
        if("com.xiaomi.market.common.component.mine_middle.MineMiddleAppManagerItemView".equals(v.getClass().getName())&&inside(v,"mine_middle_menu_container"))applyMineItem(v);
        // 只精简重复图案；安全状态文字、安装环境风险提示及处理按钮保持原状。
        if(flags[ConfigProvider.SECURITY_COMPACT]&&n.equals("securityStatusIcon")&&inside(v,"mineSecurityView"))hide=true;
        if(hide){if(changeVisibility(v,View.GONE))HookRuntime.log("MarketLite UI: hidden "+n);return;}
        if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)scan(g.getChildAt(i));}
    }
    private void collapseAd(View v){
        ViewGroup.LayoutParams lp=v.getLayoutParams();boolean changed=false;
        if(lp!=null){if(lp.height!=0){remember(v).collapsed=true;lp.height=0;changed=true;}if(lp instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams m=(ViewGroup.MarginLayoutParams)lp;if(m.topMargin!=0||m.bottomMargin!=0){remember(v).collapsed=true;m.topMargin=0;m.bottomMargin=0;changed=true;}}if(changed)v.setLayoutParams(lp);}
        changed|=changeVisibility(v,View.GONE);
        if(changed)HookRuntime.log("MarketLite UI: collapsed search ad "+id(v));
    }
    private OriginalView remember(View v){OriginalView state=changedViews.get(v);if(state==null){state=new OriginalView(v);changedViews.put(v,state);}return state;}
    private boolean changeVisibility(View v,int visibility){if(v.getVisibility()==visibility)return false;OriginalView state=remember(v);state.visibilityChanged=true;state.appliedVisibility=visibility;v.setVisibility(visibility);return true;}
    private void hideTab(View v){if(v.getVisibility()==View.VISIBLE)changeVisibility(v,View.INVISIBLE);}
    private void moveTab(View v,float x){if(v.getTranslationX()!=x){OriginalView state=remember(v);state.translated=true;state.appliedTranslation=x;v.setTranslationX(x);}}
    private void featuredTab(ViewGroup pager){
        ViewGroup group=tabRow(pager);View target=null;List<View> remaining=new ArrayList<>();
        for(int i=0;i<group.getChildCount();i++){View tab=group.getChildAt(i);if(tab instanceof TextView&&text(tab,"精选"))target=tab;else if(tab instanceof TextView&&tab.getVisibility()==View.VISIBLE&&((TextView)tab).getText().length()>0)remaining.add(tab);}
        if(target==null)return;
        if(target.getVisibility()==View.VISIBLE&&changeVisibility(target,View.GONE))HookRuntime.log("MarketLite UI: hidden featured tab only");
        if(!(group instanceof android.widget.LinearLayout)||remaining.size()!=2||pager.getWidth()<=0)return;
        int available=pager.getWidth()-group.getPaddingLeft()-group.getPaddingRight();
        for(int i=0;i<group.getChildCount();i++){
            View child=group.getChildAt(i);if(child==target||child.getVisibility()==View.GONE)continue;
            ViewGroup.LayoutParams lp=child.getLayoutParams();if(lp instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams m=(ViewGroup.MarginLayoutParams)lp;available-=m.leftMargin+m.rightMargin;}
            if(!remaining.contains(child))available-=child.getWidth();
        }
        if(available<=0)return;
        for(int i=0;i<remaining.size();i++){View tab=remaining.get(i);ViewGroup.LayoutParams raw=tab.getLayoutParams();if(!(raw instanceof android.widget.LinearLayout.LayoutParams))continue;android.widget.LinearLayout.LayoutParams lp=(android.widget.LinearLayout.LayoutParams)raw;int width=available/2+(i==1?available%2:0);
            if(lp.width!=width||lp.weight!=0f){OriginalView state=remember(tab);state.resized=true;state.appliedWidth=width;state.appliedWeight=0;lp.width=width;lp.weight=0;tab.setLayoutParams(lp);}}
    }
    private static ViewGroup tabRow(ViewGroup group){
        while(group.getChildCount()==1&&group.getChildAt(0) instanceof ViewGroup)group=(ViewGroup)group.getChildAt(0);
        return group;
    }
    // 不占用 translationX（导航器可能正在动画）；宿主重新 layout 时以它给出的新 left 为基准。
    private static final class PhysicalX {
        final View view;int original,applied;boolean owned;
        PhysicalX(View view){this.view=view;}
        int base(){if(owned&&view.getLeft()!=applied)owned=false;return owned?original:view.getLeft();}
        void move(int left){int base=base();if(view.getLeft()!=left)view.offsetLeftAndRight(left-view.getLeft());original=base;applied=left;owned=base!=left;}
        void restore(){if(owned&&view.getLeft()==applied)view.offsetLeftAndRight(original-applied);owned=false;}
    }
    // 改的是原生玻璃容器本身的边界，不裁剪、不替换 Drawable，也不变更测量约束。
    private static final class PhysicalWidth {
        final View view;int left,right,appliedLeft,appliedRight;boolean owned;
        PhysicalWidth(View v){view=v;}
        void capture(){if(!owned||view.getLeft()!=appliedLeft||view.getRight()!=appliedRight){left=view.getLeft();right=view.getRight();owned=false;}}
        void bounds(int l,int r){if(view.getLeft()!=l)view.offsetLeftAndRight(l-view.getLeft());if(view.getRight()!=r)view.setRight(r);}
        void fit(int l,int width){int r=l+width;bounds(l,r);appliedLeft=l;appliedRight=r;owned=l!=left||r!=right;}
        void restore(){if(owned&&view.getLeft()==appliedLeft&&view.getRight()==appliedRight)bounds(left,right);owned=false;}
    }
    /** The bounded witness was matched by AdaptiveLayout. While drawing only read its (at most five)
     * slots, not the view hierarchy. Validate geometry before the first visibility/position write. */
    private final class AdaptiveBottom implements android.view.ViewTreeObserver.OnPreDrawListener {
        String stage="measurement";final AdaptiveBinding owner;final AdaptiveLayout.Bar<View> bar;final ViewGroup row;
        final PhysicalWidth plate,line;final PhysicalWidth[] sleeves;final PhysicalX[] slots;final PhysicalX overlay;
        final android.view.ViewParent rowParent,overlayParent;final android.view.ViewParent[] sleeveParents;
        final int[] xs,widths;int lastFull,lastSpace,lastMask,hidden;AdaptiveLayout.Pack plan;
        android.view.ViewTreeObserver observer;boolean shield,masked,applied;int originalAccessibility;float previousAlpha;
        AdaptiveBottom(AdaptiveBinding owner,AdaptiveLayout.Bar<View> bar){
            this.owner=owner;this.bar=bar;row=(ViewGroup)bar.row;plate=new PhysicalWidth(bar.frame);line=new PhysicalWidth(row);overlay=new PhysicalX(bar.overlay);
            rowParent=row.getParent();overlayParent=bar.overlay.getParent();sleeves=new PhysicalWidth[bar.sleeves.size()];sleeveParents=new android.view.ViewParent[sleeves.length];
            for(int i=0;i<sleeves.length;i++){View v=bar.sleeves.get(i);sleeves[i]=new PhysicalWidth(v);sleeveParents[i]=v.getParent();}
            int n=bar.tabs.size();slots=new PhysicalX[n];xs=new int[n];widths=new int[n];for(int i=0;i<n;i++)slots[i]=new PhysicalX(bar.tabs.get(i).slot);
        }
        boolean same(AdaptiveLayout.Bar<View> next){
            if(next==null||next.row!=row||next.frame!=bar.frame||next.overlay!=bar.overlay||next.tabs.size()!=slots.length||next.sleeves.size()!=sleeves.length)return false;
            for(int i=0;i<sleeves.length;i++)if(sleeves[i].view!=next.sleeves.get(i))return false;
            for(int i=0;i<slots.length;i++){AdaptiveLayout.Tab<View> a=bar.tabs.get(i),b=next.tabs.get(i);if(a.slot!=b.slot||a.button!=b.button||a.title!=b.title||a.icon!=b.icon||a.index!=b.index||!a.label.equals(b.label)||!a.titleId.equals(b.titleId)||!a.iconId.equals(b.iconId))return false;}
            return true;
        }
        void listen(){if(observer==null){observer=row.getViewTreeObserver();observer.addOnPreDrawListener(this);}}
        @Override public boolean onPreDraw(){
            if(owner.bottom==this)try{if(!align())owner.releaseBottom();}catch(Exception | LinkageError ignored){owner.releaseBottom();}
            return true;
        }
        private boolean coordinates(View v){return v.getTranslationX()==0f&&v.getScaleX()==1f&&v.getRotation()==0f&&v.getScrollX()==0;}
        private boolean usableButton(AdaptiveLayout.Tab<View> tab){
            if(!tab.button.isEnabled()||tab.button.getWidth()<=0||tab.button.getHeight()<=0||tab.slot.getAlpha()<=0f)return false;
            for(View v=tab.button;v!=tab.slot;v=adaptiveTree.parent(v))if(v==null||v.getVisibility()!=View.VISIBLE||v.getAlpha()<=0f)return false;
            return true;
        }
        boolean align(){
            stage="row or changed parents";if(!owner.root.isAttachedToWindow()||row.getChildCount()!=slots.length||row.hasOnClickListeners()||row.getVisibility()!=View.VISIBLE
                    ||row.getParent()!=rowParent||bar.overlay.getParent()!=overlayParent||!within(bar.frame,owner.root)||!coordinates(row)||bar.frame.getScrollX()!=0)return false;
            stage="plate and overlay measurement";plate.capture();line.capture();int full=plate.right-plate.left,ow=bar.overlay.getWidth();
            if(full<=0||ow<=0||line.left!=0||line.right!=full)return false;
            stage="decorative wrapper bounds";for(int i=0;i<sleeves.length;i++){PhysicalWidth sleeve=sleeves[i];View v=sleeve.view;sleeve.capture();
                if(v.getParent()!=sleeveParents[i]||sleeve.left!=0||sleeve.right!=full||!coordinates(v)||v.getPaddingLeft()!=0||v.getPaddingRight()!=0||v.getBackground()!=null||v.getForeground()!=null)return false;}
            int space=Math.round(8*row.getResources().getDisplayMetrics().density),mask=0,max=0,selected=-1;boolean hiddenSelected=false;
            stage="button geometry or stale roles";boolean dirty=full!=lastFull||space!=lastSpace||plan==null;
            for(int i=0;i<slots.length;i++){
                AdaptiveLayout.Tab<View> tab=bar.tabs.get(i);View v=slots[i].view;int bit=1<<i;
                if(row.getChildAt(i)!=v||!coordinates(v)||!AdaptiveLayout.liveBottomTab(adaptiveTree,tab)||!usableButton(tab))return false;
                if(v.getVisibility()!=View.VISIBLE&&((hidden&bit)==0||v.getVisibility()!=View.INVISIBLE))return false;
                int base=slots[i].base(),w=v.getWidth();if(xs[i]!=base||widths[i]!=w)dirty=true;xs[i]=base;widths[i]=w;max=Math.max(max,w);
                boolean active=tab.button.isSelected()||v.isSelected()||tab.button.isActivated();
                if(hideDestination(tab.index)){mask|=bit;hiddenSelected|=active;}else if(active)selected=i;
            }
            if(mask==0){stage="no matching enabled destinations";return false;}
            if(ow>max*1.5f){stage="selection overlay width";return false;}
            stage="slot bounds or overlap";
            if(dirty||mask!=lastMask){plan=AdaptiveLayout.pack(full,xs,widths,mask,space);lastFull=full;lastMask=mask;lastSpace=space;}
            if(plan==null)return false;
            applied=true;
            for(int i=0;i<slots.length;i++){
                int bit=1<<i;View v=slots[i].view;
                if((mask&bit)!=0){if(v.getVisibility()==View.VISIBLE){hidden|=bit;v.setVisibility(View.INVISIBLE);}slots[i].restore();}
                else if((hidden&bit)!=0){hidden&=~bit;if(v.getVisibility()==View.INVISIBLE)v.setVisibility(View.VISIBLE);}
            }
            // Consume touches in remaining inter-slot padding without ever replacing a native button/listener.
            if(!row.isClickable()){if(!shield){shield=true;originalAccessibility=row.getImportantForAccessibility();}
                if(originalAccessibility!=View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.setClickable(true);
            }
            plate.fit(plate.left+plan.left,plan.width);line.fit(0,plan.width);for(PhysicalWidth sleeve:sleeves)sleeve.fit(0,plan.width);
            int first=-1,last=-1;
            for(int i=0;i<slots.length;i++)if((mask&(1<<i))==0){slots[i].move(plan.x[i]);if(first<0||xs[i]<xs[first])first=i;if(last<0||xs[i]>xs[last])last=i;}
            boolean hideSelection=hiddenSelected&&selected<0;maskOverlay(hideSelection);
            if(hideSelection){overlay.restore();return true;}
            float start=compactCenter(first),end=compactCenter(last),raw=overlay.base()+ow*.5f,tx=bar.overlay.getTranslationX(),center;
            if(selected>=0){
                center=compactCenter(selected);
                if(Math.abs(raw-nativeCenter(selected))<=2f)center+=tx*(end-start)/(nativeCenter(last)-nativeCenter(first));
                else if(Math.abs(raw-center)<=2f)center+=tx;
            }else{
                // Native focus/selection animation may be entirely in the overlay's translation.
                float x=raw+tx;int a=first,b=last;
                for(int i=0;i<slots.length;i++)if((mask&(1<<i))==0){float c=nativeCenter(i);if(c<=x&&c>nativeCenter(a))a=i;if(c>=x&&c<nativeCenter(b))b=i;}
                center=a==b?compactCenter(a):compactCenter(a)+(x-nativeCenter(a))*(compactCenter(b)-compactCenter(a))/(nativeCenter(b)-nativeCenter(a));
            }
            overlay.move(Math.round(Math.max(start,Math.min(end,center))-ow*.5f-tx));return true;
        }
        private float nativeCenter(int i){return xs[i]+widths[i]*.5f;}
        private float compactCenter(int i){return plan.x[i]+widths[i]*.5f;}
        private void maskOverlay(boolean hide){
            float a=bar.overlay.getAlpha();if(hide&&a!=0f){previousAlpha=a;masked=true;bar.overlay.setAlpha(0f);}
            else if(!hide&&masked){if(a==0f)bar.overlay.setAlpha(previousAlpha);masked=false;}
        }
        void close(){
            if(observer!=null&&observer.isAlive())observer.removeOnPreDrawListener(this);observer=null;
            for(int i=0;i<slots.length;i++){View v=slots[i].view;if((hidden&(1<<i))!=0&&v.getVisibility()==View.INVISIBLE)v.setVisibility(View.VISIBLE);slots[i].restore();}
            if(shield){if(row.isClickable()&&!row.hasOnClickListeners())row.setClickable(false);
                if(row.getImportantForAccessibility()==View.IMPORTANT_FOR_ACCESSIBILITY_NO)row.setImportantForAccessibility(originalAccessibility);}
            maskOverlay(false);overlay.restore();line.restore();for(PhysicalWidth sleeve:sleeves)sleeve.restore();plate.restore();
            if(applied&&row.isAttachedToWindow())row.requestLayout();
        }
    }
    private final class MiuxCapsule implements android.view.ViewTreeObserver.OnPreDrawListener,View.OnAttachStateChangeListener {
        final ViewGroup frame,row;final View overlay;final PhysicalWidth plate,line;
        final PhysicalX o;final PhysicalX[] slots=new PhysicalX[5];final int[] shown=new int[5];
        final float[] nativeCenter=new float[5],compactCenter=new float[5];
        android.view.ViewTreeObserver observer;
        MiuxCapsule(ViewGroup frame,ViewGroup row,View overlay){
            this.frame=frame;this.row=row;this.overlay=overlay;plate=new PhysicalWidth(frame);line=new PhysicalWidth(row);o=new PhysicalX(overlay);
            for(int i=0;i<5;i++)slots[i]=new PhysicalX(row.getChildAt(i));
        }
        boolean matches(ViewGroup f,View v){if(f!=frame||overlay!=v||row.getChildCount()!=5)return false;for(int i=0;i<5;i++)if(row.getChildAt(i)!=slots[i].view)return false;return true;}
        void start(){row.addOnAttachStateChangeListener(this);observer=row.getViewTreeObserver();observer.addOnPreDrawListener(this);}
        boolean ownsOverlayAlpha;float hostOverlayAlpha;
        void maskHiddenSelection(boolean hide){
            float alpha=overlay.getAlpha();
            if(hide&&alpha!=0f){hostOverlayAlpha=alpha;ownsOverlayAlpha=true;overlay.setAlpha(0f);}
            else if(!hide&&ownsOverlayAlpha){if(alpha==0f)overlay.setAlpha(hostOverlayAlpha);ownsOverlayAlpha=false;}
        }
        void reset(){plate.restore();line.restore();for(PhysicalX slot:slots)slot.restore();o.restore();maskHiddenSelection(false);}
        void close(){
            miuxCapsules.remove(row);row.removeOnAttachStateChangeListener(this);
            if(observer!=null&&observer.isAlive())observer.removeOnPreDrawListener(this);
            reset();if(row.isAttachedToWindow())row.requestLayout(); // 仅退出时请宿主重排一次，包括自行变更过的选中浮层。
        }
        @Override public void onViewAttachedToWindow(View v){}
        @Override public void onViewDetachedFromWindow(View v){close();}
        @Override public boolean onPreDraw(){if(miuxCapsules.get(row)==this)try{align();}catch(Exception | LinkageError e){layoutFailure(e);}return true;}
        void align(){
            if(layoutFault||(!flags[ConfigProvider.SHORT_DRAMA]&&!flags[ConfigProvider.GAMES]&&!flags[ConfigProvider.MINI_GAMES])
                    ||row.getParent()!=frame||overlay.getParent()!=frame||!matches(frame,overlay)){reset();return;}
            plate.capture();line.capture();
            int fullWidth=plate.right-plate.left,ow=overlay.getWidth();
            // 只处理已知的全幅导航行，未知内边界不推测。始终以原始边界为基准，避免多帧越缩越窄。
            if(fullWidth<=0||ow<=0||line.left!=0||line.right!=fullWidth){reset();return;}
            int count=0,sum=0,maxWidth=0,selected=-1;boolean hiddenSelection=false;
            for(int i=0;i<5;i++){
                PhysicalX slot=slots[i];View item=slot.view;int width=item.getWidth();
                if(item.getVisibility()!=View.VISIBLE){
                    if(item.getVisibility()!=View.INVISIBLE||!miuxHidden.contains(item)){reset();return;}
                    hiddenSelection|=item.isSelected();slot.restore();continue;
                }
                if(width<=0||!item.isClickable()){reset();return;}
                nativeCenter[i]=slot.base()+width*.5f;sum+=width;maxWidth=Math.max(maxWidth,width);
                int j=count;while(j>0&&nativeCenter[shown[j-1]]>nativeCenter[i]){shown[j]=shown[j-1];j--;}shown[j]=i;count++;
                if(item.isSelected())selected=i;
            }
            if(count<2||count>4||sum>fullWidth||ow>maxWidth*1.5f){reset();return;}
            int dp8=Math.round(8*row.getResources().getDisplayMetrics().density),pad=Math.min(dp8,(fullWidth-sum)/2);
            int gap=Math.min(dp8,(fullWidth-sum-2*pad)/(count-1));
            int compact=sum+(count-1)*gap+2*pad,inset=(fullWidth-compact)/2;
            int left=pad;
            for(int j=0;j<count;j++){
                int i=shown[j],w=slots[i].view.getWidth();compactCenter[i]=left+w*.5f;left+=w+gap;
                if(j>0&&nativeCenter[i]<=nativeCenter[shown[j-1]]){reset();return;}
            }
            // 不通过 setLayoutParams 重新分配五个槽宽；按钮保持宿主测量值、点击监听和原始高度。
            plate.fit(plate.left+inset,compact);line.fit(0,compact);
            left=pad;for(int j=0;j<count;j++){PhysicalX slot=slots[shown[j]];slot.move(left);left+=slot.view.getWidth()+gap;}
            // 当前页面恰好是已隐藏入口时，不将其高亮冒充为另一个按钮，也不切换宿主当前页。
            maskHiddenSelection(hiddenSelection&&selected<0);
            if(hiddenSelection&&selected<0){o.restore();return;}
            float origin=row.getX()-row.getScrollX(),raw=o.base()+ow*.5f-origin,tx=overlay.getTranslationX();
            int first=shown[0],last=shown[count-1];float start=compactCenter[first],end=compactCenter[last],center;
            if(selected>=0){
                center=compactCenter[selected];
                if(Math.abs(raw-nativeCenter[selected])<=2)center+=tx*(end-start)/(nativeCenter[last]-nativeCenter[first]);
                else if(Math.abs(raw-center)<=2)center+=tx;
            }else{
                float x=raw+tx;center=end;
                for(int j=1;j<count;j++){int a=shown[j-1],b=shown[j];if(x<=nativeCenter[b]){center=compactCenter[a]+(x-nativeCenter[a])*(compactCenter[b]-compactCenter[a])/(nativeCenter[b]-nativeCenter[a]);break;}}
            }
            center=Math.max(start,Math.min(end,center));o.move(Math.round(origin+center-ow*.5f-tx));
        }
    }
    private void miuxBottomTabs(ViewGroup host){
        if(!flags[ConfigProvider.SHORT_DRAMA]&&!flags[ConfigProvider.GAMES]&&!flags[ConfigProvider.MINI_GAMES])return;
        if(!(host.getParent() instanceof View)||!"tab_container_layout".equals(id((View)host.getParent()))||host.getChildCount()!=1)return;
        View navigator=host.getChildAt(0);
        if(!(navigator instanceof ViewGroup)||!"miuix.bottomnavigation.BottomNavigator".equals(navigator.getClass().getName())||!"tab_container".equals(id(navigator)))return;
        ViewGroup nav=(ViewGroup)navigator;
        if(nav.getChildCount()!=1||!(nav.getChildAt(0) instanceof android.widget.FrameLayout))return;
        ViewGroup frame=(ViewGroup)nav.getChildAt(0);
        android.widget.LinearLayout row=null;View overlay=null;boolean duplicateOverlay=false;
        for(int i=0;i<frame.getChildCount();i++){
            View child=frame.getChildAt(i);
            if("OverlayView".equals(child.getClass().getSimpleName())){if(overlay!=null)duplicateOverlay=true;overlay=child;}
            if(child.getClass()!=android.widget.LinearLayout.class||child.getId()!=View.NO_ID)continue;
            android.widget.LinearLayout candidate=(android.widget.LinearLayout)child;
            if(candidate.getOrientation()!=android.widget.LinearLayout.HORIZONTAL)continue;
            if(row!=null)return;row=candidate;
        }
        if(row==null||row.getChildCount()!=5)return;
        java.util.Set<String> seen=new java.util.HashSet<>();List<View> targets=new ArrayList<>(3);View home=null,mine=null;
        for(int i=0;i<row.getChildCount();i++){
            View child=row.getChildAt(i);
            if(child.getClass()!=android.widget.LinearLayout.class||!child.isClickable())return;
            ViewGroup item=(ViewGroup)child;TextView title=null;boolean icon=false;
            if(item.getChildCount()!=2)return;
            for(int j=0;j<item.getChildCount();j++){
                View part=item.getChildAt(j);
                if(part instanceof android.widget.ImageView&&"navigation_icon".equals(id(part)))icon=true;
                else if(part instanceof TextView&&"navigation_title".equals(id(part)))title=(TextView)part;
                else return;
            }
            if(!icon||title==null)return;
            String label=title.getText().toString().trim();if(!seen.add(label))return;
            switch(label){
                case "首页":home=item;break;case "我的":mine=item;break;
                case "短剧":if(flags[ConfigProvider.SHORT_DRAMA])targets.add(item);break;
                case "游戏":if(flags[ConfigProvider.GAMES])targets.add(item);break;
                case "小游戏":if(flags[ConfigProvider.MINI_GAMES])targets.add(item);break;
                default:return;
            }
        }
        // 整行全部确认后再隐藏；2～4 个可见项按原生宽度收紧，5 项恢复。
        boolean hasHiddenSlot=false;
        for(View item:targets){
            if(item.getVisibility()==View.VISIBLE){miuxHidden.add(item);item.setVisibility(View.INVISIBLE);}
            if(miuxHidden.contains(item)&&item.getVisibility()==View.INVISIBLE){miuxWanted.add(item);hasHiddenSlot=true;}
        }
        if(hasHiddenSlot)shieldMiuxRow(row);
        if(hasHiddenSlot&&home!=null&&mine!=null&&overlay!=null&&!duplicateOverlay&&row.isAttachedToWindow()){
            MiuxCapsule c=miuxCapsules.get(row);
            if(c!=null&&!c.matches(frame,overlay)){c.close();c=null;}
            if(c==null){c=new MiuxCapsule(frame,row,overlay);miuxCapsules.put(row,c);c.start();}
            miuxWanted.add(overlay);c.align();
        }
    }
    private void bottomTabs(ViewGroup group){
        if(!flags[ConfigProvider.SHORT_DRAMA]&&!flags[ConfigProvider.MINI_GAMES]&&!flags[ConfigProvider.GAMES])return;
        if(!bottomVisited.add(group))return;
        String[] labels={"首页","短剧","游戏","小游戏","我的"};
        List<View> shown=new ArrayList<>();int matched=0;boolean home=false,mine=false;
        for(int i=0;i<group.getChildCount();i++){
            View tab=group.getChildAt(i);int j=-1;for(int k=0;k<labels.length;k++)if(isolated(tab,labels[k],labels)){j=k;break;}
            if(j<0)continue;matched++;home|=j==0;mine|=j==4;
            boolean hidden=(j==1&&flags[ConfigProvider.SHORT_DRAMA])||(j==2&&flags[ConfigProvider.GAMES])||(j==3&&flags[ConfigProvider.MINI_GAMES]);
            if(hidden)hideTab(tab);else if(tab.getVisibility()==View.VISIBLE&&tab.getWidth()>0)shown.add(tab);
        }
        if(!home||!mine||matched<2||shown.size()<2||group.getWidth()<=0)return;
        float spacing=Math.min(group.getWidth()/(float)shown.size(),120*group.getResources().getDisplayMetrics().density);
        for(int i=0;i<shown.size();i++){View tab=shown.get(i);float center=group.getWidth()/2f+(i-(shown.size()-1)/2f)*spacing;moveTab(tab,center-tab.getLeft()-tab.getWidth()/2f);}
        String key="bottom count="+shown.size();if(observed.add(key))HookRuntime.log("MarketLite UI: compact bottom tabs "+shown.size());
    }
    /** 只恢复模块实际改过且仍是模块设置值的属性，避免覆盖宿主后来更新的状态。 */
    private static final class OriginalView {
        final int visibility,height,width,top,bottom;
        final float weight;
        boolean resized,collapsed,visibilityChanged,translated,searchLabelChanged,searchHintChanged;
        TransformationMethod previousTransform;
        ColorStateList previousHintColors;
        int appliedWidth,appliedVisibility;float appliedWeight,appliedTranslation;
        final float translationX;
        final ViewGroup.LayoutParams originalParams;
        OriginalView(View v){
            visibility=v.getVisibility();translationX=v.getTranslationX();originalParams=v.getLayoutParams();height=originalParams!=null?originalParams.height:0;width=originalParams!=null?originalParams.width:0;weight=originalParams instanceof android.widget.LinearLayout.LayoutParams?((android.widget.LinearLayout.LayoutParams)originalParams).weight:0;
            if(originalParams instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams m=(ViewGroup.MarginLayoutParams)originalParams;top=m.topMargin;bottom=m.bottomMargin;}else{top=bottom=0;}
        }
        void restore(View v){
            if(v instanceof TextView){
                TextView text=(TextView)v;
                if(searchLabelChanged&&text.getTransformationMethod()==HOME_SEARCH_LABEL)text.setTransformationMethod(previousTransform);
                if(searchHintChanged&&text.getHintTextColors()==HIDDEN_HINT)text.setHintTextColor(previousHintColors);
            }
            if(visibilityChanged&&v.getVisibility()==appliedVisibility)v.setVisibility(visibility);
            if(translated&&v.getTranslationX()==appliedTranslation)v.setTranslationX(translationX);
            ViewGroup.LayoutParams lp=v.getLayoutParams();if(lp==originalParams&&lp!=null){boolean changed=false;
                if(collapsed){if(lp.height==0&&height!=0){lp.height=height;changed=true;}if(lp instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams m=(ViewGroup.MarginLayoutParams)lp;if(m.topMargin==0&&top!=0){m.topMargin=top;changed=true;}if(m.bottomMargin==0&&bottom!=0){m.bottomMargin=bottom;changed=true;}}}
                if(resized){if(lp.width==appliedWidth&&lp.width!=width){lp.width=width;changed=true;}if(lp instanceof android.widget.LinearLayout.LayoutParams){android.widget.LinearLayout.LayoutParams linear=(android.widget.LinearLayout.LayoutParams)lp;if(linear.weight==appliedWeight&&linear.weight!=weight){linear.weight=weight;changed=true;}}}if(changed)v.setLayoutParams(lp);}
        }
    }
    private void homeTabs(ViewGroup group){
        ViewGroup pager=group;
        ViewAccess.mark(access.pager.nativePager(group),ViewAccess.Mark.HOME_PAGER,true);
        group=tabRow(group);
        if(group.getChildCount()<2){ViewAccess.mark(pager,ViewAccess.Mark.HOME_TABS_FIT,false);return;}
        boolean custom=homeCustomized();
        if(!custom&&startTab==0){ViewAccess.mark(pager,ViewAccess.Mark.HOME_TABS_FIT,false);return;}
        View[] tabs=new View[8];int[] positions=new int[8];java.util.Arrays.fill(positions,-1);
        List<View> unknown=new ArrayList<>();
        for(int i=0;i<group.getChildCount();i++){
            View child=group.getChildAt(i);int matched=-1;
            for(int j=0;j<8;j++)if(isolated(child,ConfigProvider.HOME_LABELS[j],ConfigProvider.HOME_LABELS)){matched=j;break;}
            if(matched<0&&text(child,"影音VIP"))matched=3;
            if(matched<0||tabs[matched]!=null)unknown.add(child);else{tabs[matched]=child;positions[matched]=i;}
        }
        if(tabs[3]==null&&positions[2]>=0&&positions[4]==positions[2]+2){View candidate=group.getChildAt(positions[2]+1);if(unknown.remove(candidate))tabs[3]=candidate;}
        if(tabs[3]==null&&group.getChildCount()==15){
            boolean alternating=true;for(int i=0;i<8;i++)if(i!=3&&positions[i]!=2*i)alternating=false;
            if(alternating){View candidate=group.getChildAt(6);if(unknown.remove(candidate))tabs[3]=candidate;}
        }
        if(!SettingsPolicy.normalizeOrder(order).equals(order)){ViewAccess.mark(pager,ViewAccess.Mark.HOME_TABS_FIT,false);return;}
        StringBuilder found=new StringBuilder();for(int i=0;i<tabs.length;i++)if(tabs[i]!=null)found.append(ConfigProvider.HOME_LABELS[i]).append(',');
        String detected="home count="+group.getChildCount()+" matched="+found;if(observed.add(detected))HookRuntime.log("MarketLite UI: "+detected);
        // 只在八个已知标签全部识别时进行布局重排；未知结构仅处理已确认的单项。
        boolean allMatched=true;for(View tab:tabs)if(tab==null)allMatched=false;
        if(!allMatched){ViewAccess.mark(pager,ViewAccess.Mark.HOME_TABS_FIT,false);for(int i=0;i<tabs.length;i++)if(tabs[i]!=null&&flags[ConfigProvider.HOME_FIRST+i])hideTab(tabs[i]);return;}
        int cursor=Integer.MAX_VALUE;Class<?> tabClass=null;
        for(View tab:tabs)if(tab!=null&&tab.getWidth()>0){cursor=Math.min(cursor,tab.getLeft());tabClass=tab.getClass();}
        if(cursor==Integer.MAX_VALUE){ViewAccess.mark(pager,ViewAccess.Mark.HOME_TABS_FIT,false);return;}
        int gap=tabs[0]!=null&&tabs[1]!=null?Math.max(0,tabs[1].getLeft()-tabs[0].getRight()):0;
        for(int i=0;i<8;i++){
            int j=order.charAt(i)-'0';View tab=tabs[j];if(tab==null)continue;
            if(flags[ConfigProvider.HOME_FIRST+j]){hideTab(tab);continue;}
            if(custom&&tab.getVisibility()==View.VISIBLE&&tab.getWidth()>0){moveTab(tab,cursor-tab.getLeft());cursor+=tab.getWidth()+gap;}
            if(!initialTabAttempted&&startTab==j+1&&tab.isShown()&&tab.isClickable()){initialTabAttempted=true;tab.post(tab::performClick);}
        }
        if(custom)for(View tab:unknown)if(tab.getClass()==tabClass&&tab.isClickable()&&tab.getVisibility()==View.VISIBLE&&tab.getWidth()>0){moveTab(tab,cursor-tab.getLeft());cursor+=tab.getWidth()+gap;}
        boolean complete=true;for(View tab:tabs)if(tab==null||tab.getWidth()<=0)complete=false;
        boolean fits=custom&&complete&&pager.getWidth()>0&&group.getLeft()+cursor-gap+pager.getPaddingRight()<=pager.getWidth();
        ViewAccess.mark(pager,ViewAccess.Mark.HOME_TABS_FIT,fits);
        if(fits&&pager.getScrollX()!=0)pager.scrollTo(0,pager.getScrollY());
    }
}
