package io.github.marketlite;

import java.lang.reflect.Method;
import android.app.Application;
import android.app.Instrumentation;
import android.content.Context;
import android.database.Cursor;

/** Shared presentation rules for both APIs; no framework types may appear in this class. */
public final class MarketLite {
    private MarketLite() {}

    static void start(String packageName, String processName, ClassLoader loader, HookRuntime.Backend backend) {
        if (!KnownMarketBuild.isMainProcess(packageName,processName) || loader==null || !HookRuntime.bind(backend)) return;
        final java.util.concurrent.atomic.AtomicBoolean active=new java.util.concurrent.atomic.AtomicBoolean();
        try {
            // Public lifecycle boundary: context attached, target class loader ready, before Application.onCreate.
            HookRuntime.findAndHookMethod(Instrumentation.class,"callApplicationOnCreate",Application.class,new HookRuntime.Callback(){
                @Override protected void before(HookRuntime.Call call) {
                    Application app=(Application)call.args[0];
                    if(app==null||!MarketVersion.PACKAGE.equals(app.getPackageName())||!active.compareAndSet(false,true))return;
                    String protocol=backend.protocol();
                    HookRuntime.log("MarketLite: store presentation started via "+protocol);
                    LiveSettings settings=new LiveSettings(app,protocol,backend.framework());
                    settings.observe();settings.refresh();
                    // Only a specific, explicit request may write a supported official display setting.
                    try { MarketOfficialBridge.attach(app,loader); }
                    catch(RuntimeException | LinkageError e){ HookRuntime.log("MarketLite: optional official settings bridge not available"); }
                    try{MarketSettingsEntry.install(app,loader);}catch(Exception | LinkageError e){HookRuntime.log("MarketLite: optional settings entry registration failed ("+e.getClass().getSimpleName()+")");}
                    AdaptiveModelRules.installOptional(settings,loader);
                    MarketVersion.dispatch(MarketVersion.installed(app),()->installVerified(settings,loader),()->installCompatible(settings,app,loader));
                }
            });
        }catch(RuntimeException | LinkageError err){HookRuntime.log("MarketLite: application lifecycle registration failed ("+err.getClass().getSimpleName()+")");}
    }

    /** Exactly the 1.2.1 profile. No unknown build enters these private host hooks. */
    private static void installVerified(LiveSettings settings, ClassLoader loader) {
        suppress(settings,ConfigProvider.SPLASH,loader,boolean.class,false,"com.xiaomi.market.ui.splash.SplashManager","canShowSplash","needShowSplash");
        suppress(settings,ConfigProvider.SPLASH,loader,void.class,null,"com.xiaomi.market.ui.splash.SplashManager","trySplashWhenApplicationForeground");
        suppress(settings,ConfigProvider.DETAIL,loader,boolean.class,false,"com.xiaomi.market.common.network.retrofit.response.bean.AppDetailV3","showRecommend","showTopBanner","showTopVideo","needShowAds","getShowOpenScreenAd");
        installDownloadRecommendations(settings,loader);
        suppress(settings,ConfigProvider.UPDATE,loader,void.class,null,"com.xiaomi.market.ui.UpdateListRvAdapter","generateRecommendGroupItems");
        PresentationFilter filter=new PresentationFilter(settings);
        settings.onChange=filter::refresh;
        try{filter.install(loader);}catch(Exception | LinkageError e){HookRuntime.log("MarketLite: presentation initialization skipped ("+e.getClass().getSimpleName()+")");}
    }

    private static void installCompatible(LiveSettings settings, Application app, ClassLoader loader) {
        CompatiblePresentation filter = new CompatiblePresentation(settings);
        PresentationFilter layout = new PresentationFilter(settings);
        ExtraPresentation extra = new ExtraPresentation(settings);
        settings.onChange = () -> { try { filter.refresh(); } finally { try { layout.refresh(); } finally { extra.refresh(); } } };
        try { extra.install(app,loader); } catch (RuntimeException | LinkageError e) { HookRuntime.log("MarketLite: optional detail, shortcuts or footer not matched"); }
        AdaptiveModelRules.install(settings,loader);
        installDownloadRecommendations(settings,loader); // Only an exact, typed recommendation model copy.
        try { layout.installAdaptive(loader); } catch(Exception | LinkageError e) { HookRuntime.log("MarketLite: optional layout not matched"); }
        try { filter.install(app, loader); }
        catch (Exception | LinkageError e) { HookRuntime.log("MarketLite: optional presentation initialization skipped"); }
    }

    /** 下载推荐使用独立展示模型，复制为空推荐列表，不返回 null、不修改下载任务。 */
    private static void installDownloadRecommendations(LiveSettings settings,ClassLoader loader){
        try{
            Class<?> fragment=Class.forName("com.xiaomi.market.ui.DownloadListFragment",false,loader);
            Class<?> result=Class.forName("com.xiaomi.market.viewmodels.RecommendGroupResult",false,loader);
            Method parse=fragment.getDeclaredMethod("parseRecommendGroupResult",org.json.JSONObject.class);
            Method copy=result.getMethod("copy",java.util.ArrayList.class);
            if(parse.getReturnType()!=result||copy.getReturnType()!=result)throw new NoSuchMethodException("recommendation model changed");
            HookRuntime.hook(parse,new HookRuntime.Callback(){@Override protected void after(HookRuntime.Call p){
                if(!settings.flags[ConfigProvider.DOWNLOAD]||!result.isInstance(p.getResult()))return;
                try{p.setResult(copy.invoke(p.getResult(),new java.util.ArrayList<>()));}catch(Exception | LinkageError e){HookRuntime.log("MarketLite: download recommendation unchanged");}
            }});
            HookRuntime.log("MarketLite attached: download recommendation model");
        }catch(Exception | LinkageError e){HookRuntime.log("MarketLite unsupported: download suggestion model");}
    }

    private static void suppress(LiveSettings settings,int flag,ClassLoader loader,Class<?> expected,Object value,String type,String... names) {
        try {
            int matches=0;
            for (Method method : Class.forName(type, false, loader).getDeclaredMethods()) {
                if (!java.util.Arrays.asList(names).contains(method.getName())||method.getReturnType()!=expected) continue;
                try {
                    HookRuntime.hook(method,new HookRuntime.Callback(){@Override protected void before(HookRuntime.Call p){if(settings.flags[flag])p.setResult(value);}});
                    matches++;
                    HookRuntime.log("MarketLite attached: " + type + "#" + method.getName());
                }
                catch (Exception | LinkageError e) { HookRuntime.log("MarketLite skipped: " + method.getName()); }
            }
            if(matches==0)HookRuntime.log("MarketLite unsupported: "+ConfigProvider.KEYS[flag]+" (no matching signature)");
        } catch (ClassNotFoundException | LinkageError e) { HookRuntime.log("MarketLite unsupported: " + type); }
    }

    /** 设置快照。读不到配置信息时全部关闭；不会保留可能已卸载模块的旧配置。 */
    static final class LiveSettings {
        final Context context;
        volatile boolean[] flags=new boolean[ConfigProvider.KEYS.length];
        int startTab;
        String order=SettingsPolicy.DEFAULT_ORDER;
        Runnable onChange;
        final android.os.Handler handler=new android.os.Handler(android.os.Looper.getMainLooper());
        final Runnable pendingRefresh=this::refresh;
        private boolean unavailable, observing, observerFailed;
        final android.net.Uri requestUri;
        LiveSettings(Context context,String protocol,String framework){
            this.context=context;
            requestUri=ConfigProvider.FLAGS_URI.buildUpon().appendQueryParameter("protocol",protocol)
                    .appendQueryParameter("framework",FrameworkLabel.clean(framework)).build();
        }
        void refresh(){
            try(Cursor c=context.getContentResolver().query(requestUri,null,null,null,null)){
                if(c==null||!c.moveToFirst()){failOpen();return;}
                // 按列名读取，旧版设置缺少新开关时默认不修改，不错位读取其他字段。
                boolean[] next=new boolean[flags.length];for(int i=0;i<next.length;i++){int col=c.getColumnIndex(ConfigProvider.KEYS[i]);next[i]=col>=0&&c.getInt(col)!=0;}
                int startCol=c.getColumnIndex("home_start"),orderCol=c.getColumnIndex("home_order");
                unavailable=false;
                apply(next,SettingsPolicy.normalizeStart(startCol>=0?c.getInt(startCol):0),SettingsPolicy.normalizeOrder(orderCol>=0?c.getString(orderCol):null));
            }catch(Exception | LinkageError e){failOpen();}
        }
        private void failOpen(){
            if(!unavailable)HookRuntime.log("MarketLite: settings unavailable; restoring native presentation");
            unavailable=true;apply(new boolean[flags.length],0,SettingsPolicy.DEFAULT_ORDER);
        }
        private void apply(boolean[] next,int start,String nextOrder){
            if(java.util.Arrays.equals(flags,next)&&startTab==start&&java.util.Objects.equals(order,nextOrder))return;
            flags=next;startTab=start;order=nextOrder;
            if(onChange!=null)try{onChange.run();}catch(Exception | LinkageError e){HookRuntime.log("MarketLite: presentation refresh skipped ("+e.getClass().getSimpleName()+")");}
            HookRuntime.log("MarketLite: live settings refreshed");
        }
        void observe(){
            if(observing)return;
            try{context.getContentResolver().registerContentObserver(ConfigProvider.FLAGS_URI,false,new android.database.ContentObserver(handler){
                // 批量按钮一次改多个配置，只合并成一次跨进程读取与界面刷新。
                @Override public void onChange(boolean selfChange){handler.removeCallbacks(pendingRefresh);handler.postDelayed(pendingRefresh,75);}
            });observing=true;}catch(Exception | LinkageError e){if(!observerFailed)HookRuntime.log("MarketLite: live observer unavailable");observerFailed=true;}
        }
    }

}
