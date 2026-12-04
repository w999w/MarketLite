package io.github.marketlite;

import java.lang.reflect.Method;
import java.util.Map;

/** Independent, reversible switches. Missing or ambiguous display roles do not affect other capabilities. */
final class AdaptiveModelRules {
    private AdaptiveModelRules() {}
    static void install(MarketLite.LiveSettings s, ClassLoader loader){
        queries(s,loader,"com.xiaomi.market.ui.splash.SplashManager",true);
        // The Activity-argument display-only role was verified on-device; never suppress generic foreground callbacks.
        action(s,loader,"com.xiaomi.market.ui.splash.SplashManager","try (?:ad )?splash when application foreground",ConfigProvider.SPLASH,android.app.Activity.class);
        queries(s,loader,"com.xiaomi.market.common.network.retrofit.response.bean.AppDetailV3",false);
        action(s,loader,"com.xiaomi.market.ui.UpdateListRvAdapter","(?:generate|build) recommend(?:ation)? group items",ConfigProvider.UPDATE,java.util.ArrayList.class,int.class);
    }
    static void installOptional(MarketLite.LiveSettings s, ClassLoader loader){
        // Feature reference: moonbai/MiMarketPurify (AdBackFloatBlocker). Target the dedicated
        // promotion display step, not Activity.onBackPressed, ordinary Intents or notification delivery.
        action(s,loader,"com.xiaomi.market.business_core.ad.floatback.AdBackManager","parse and show(?: ad back float)?",ConfigProvider.AD_BACK_FLOAT,android.net.Uri.class,String.class);
    }
    private static void queries(MarketLite.LiveSettings s,ClassLoader l,String type,boolean splash){
        try{
            Class<?> owner=Class.forName(type,false,l);int count=0;
            for(Map.Entry<DisplayRoles.Role,Method> e:DisplayRoles.displayQueries(owner,splash,android.app.Activity.class).entrySet()){
                if(bind(e.getValue(),s,splash?ConfigProvider.SPLASH:ConfigProvider.DETAIL,Boolean.FALSE))count++;
            }
            HookRuntime.log("MarketLite: adaptive "+(splash?"splash":"detail")+" display queries: "+count);
        }catch(Exception|LinkageError ignored){}
    }
    private static void action(MarketLite.LiveSettings s,ClassLoader l,String owner,String shape,int flag,Class<?>... params){
        try{Method m=DisplayRoles.uniqueAction(Class.forName(owner,false,l),shape,params);if(m!=null&&bind(m,s,flag,null))HookRuntime.log("MarketLite: adaptive display action available: "+ConfigProvider.KEYS[flag]);}
        catch(Exception|LinkageError ignored){}
    }
    private static boolean bind(Method m,MarketLite.LiveSettings s,int flag,Object suppressed){
        try{HookRuntime.hook(m,new HookRuntime.Callback(){@Override protected void before(HookRuntime.Call c){if(s.flags[flag])c.setResult(suppressed);}});return true;}
        catch(RuntimeException|LinkageError ignored){return false;}
    }
}
