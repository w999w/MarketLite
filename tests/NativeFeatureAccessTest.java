package io.github.marketlite;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** JVM fixture: real production bindings and queue gate; no APK, device or framework needed. */
public final class NativeFeatureAccessTest {
    static final Map<String,Boolean> stored = new HashMap<>(), cache = new HashMap<>();
    static final List<String> calls = new ArrayList<>();
    static boolean orchard, orchardVisible, video, failPost;
    static void yes(boolean v) { if (!v) throw new AssertionError("calls=" + calls); }
    static void equal(Object expected, Object value) { if (!Objects.equals(expected, value)) throw new AssertionError(expected + " != " + value); }
    static void reset() { stored.clear(); cache.clear(); calls.clear(); orchard=orchardVisible=video=true; failPost=false; }
    public enum PrefFile { DEFAULT }
    public static final class Prefs {
        public static boolean getBoolean(String k, boolean def, PrefFile... files) {
            yes(def && files.length == 0 && allowed(k)); return stored.getOrDefault(k, def);
        }
        public static void setBoolean(String k, boolean v, PrefFile... files) {
            yes(files.length == 0 && allowed(k)); stored.put(k,v); calls.add("stored:" + k + "=" + v);
        }
        static boolean allowed(String key) {
            for (NativeFeatureAccess.Feature f : NativeFeatureAccess.Feature.values()) if(f.pref.equals(key)) return true;
            return false;
        }
    }
    public static final class Models {
        static boolean get(String key) { return cache.getOrDefault(key, Prefs.getBoolean("pref_key_" + key, true)); }
        static void set(String key, boolean v) { cache.put(key,v); calls.add("model:"+key+"="+v); Prefs.setBoolean("pref_key_" + key, v); }
        public static boolean isOrchardEnabled() { return get("orchard"); }
        public static void setOrchardEnabled(boolean v) { set("orchard",v); }
        public static boolean needBlockWelfare() { return cache.getOrDefault("blocked", !Prefs.getBoolean("pref_key_need_welfare",true)); }
        public static void setNeedBlockWelfare(boolean v) { cache.put("blocked",v); calls.add("blocked="+v); }
        public static boolean isH5TopicEnabled() { return get("h5_topic"); }
        public static void setH5TopicEnabled(boolean v) { set("h5_topic",v); }
        public static boolean isQuickAppEnabled() { return get("quick_app"); }
        public static void setQuickAppEnabled(boolean v) { set("quick_app",v); }
        public static boolean isGlobalNetEnabled() { return get("global_net"); }
        public static void setGlobalNetEnabled(boolean v) { set("global_net",v); }
    }
    public static final class OrchardGate {
        public static boolean isOrchardSupported(){return orchard;}
        public static boolean isSwitchVisible(){return orchardVisible;}
    }
    public static final class Page {
        public static Page get(){return new Page();}
        public boolean useShortplayTab(){return video;}
    }
    public interface Redirect {}
    public static final class Fragment { public static Redirect changeQuickRedirect; }
    public static final class Helper {
        public static Redirect changeQuickRedirect;
        private static void refreshTabs(){calls.add("refresh");}
    }
    public static final class WelfareEvent { public WelfareEvent(){} }
    public static final class OrchardEvent { public OrchardEvent(){} }
    public static final class SoftwareEvent { final String pref; public SoftwareEvent(String pref){this.pref=pref;} }
    public static final class Bus {
        public static void post(Object data){
            if(failPost){ failPost=false; throw new IllegalStateException("one notification failed"); }
            calls.add(data instanceof SoftwareEvent ? "post:"+((SoftwareEvent)data).pref : "post:"+data.getClass().getSimpleName());
        }
    }
    public static final class WrongGetter { // Existence by name alone is insufficient.
        public static Boolean isH5TopicEnabled(){ return true; }
        public static void setH5TopicEnabled(boolean v){ throw new AssertionError(); }
    }
    static Class<?> type(String name) throws ClassNotFoundException {
        switch(name) {
            case "com.xiaomi.gamecenter.sdk.robust.ChangeQuickRedirect":return Redirect.class;
            case "com.xiaomi.market.business_ui.settings.function.FunctionSettingsFragment":return Fragment.class;
            case "com.xiaomi.market.util.PrefUtils":return Prefs.class;
            case "com.xiaomi.market.util.PrefUtils$PrefFile":return PrefFile.class;
            case "com.xiaomi.market.util.SettingsUtils":return Models.class;
            case "com.xiaomi.market.util.OrchardEntranceManager":return OrchardGate.class;
            case "com.xiaomi.market.model.PageConfig":return Page.class;
            case "com.xiaomi.market.business_ui.settings.PreferenceHelperKt":return Helper.class;
            case "com.xiaomi.market.business_ui.settings.function.FunctionSettingsFragment$WelfareSettingsData":return WelfareEvent.class;
            case "com.xiaomi.market.business_ui.settings.function.FunctionSettingsFragment$OrchardSwitchChangedData":return OrchardEvent.class;
            case "com.xiaomi.market.common.component.componentbeans.SettingChangedEvent":return SoftwareEvent.class;
            case "com.xiaomi.market.util.eventbus.EventBusWrapper":return Bus.class;
            default:throw new ClassNotFoundException(name);
        }
    }
    static NativeFeatureAccess.Binding binding(String id) throws Exception {
        return new NativeFeatureAccess.Binding(NativeFeatureAccess.Feature.forId(id), NativeFeatureAccessTest::type);
    }
    static void roundTrip(String key,String... expected) throws Exception {
        reset(); NativeFeatureAccess.Binding b=binding(key);
        equal(true,b.current()); yes(b.change(false)); equal(false,b.current());equal(Arrays.asList(expected),calls);
        calls.clear(); yes(b.change(false));yes(calls.isEmpty()); yes(b.change(true));equal(true,b.current());
        equal(Collections.singleton(b.f.pref),stored.keySet());
    }
    public static void main(String[] args) throws Exception {
        NativeFeatureAccess absent = new NativeFeatureAccess(null, null); equal(null, absent.read("orchard")); yes(!absent.write("welfare", false));
        equal(java.util.EnumSet.of(NativeFeatureAccess.Feature.ORCHARD, NativeFeatureAccess.Feature.WELFARE,
                NativeFeatureAccess.Feature.CAMPAIGN, NativeFeatureAccess.Feature.VIDEO,
                NativeFeatureAccess.Feature.SOFTWARE_QUICK, NativeFeatureAccess.Feature.SOFTWARE_GLOBAL),
                NativeFeatureAccess.verifiedFeatures("4.131.s.00",40008780L));
        yes(NativeFeatureAccess.verifiedFeatures("4.131.s.00",40008800L).isEmpty());
        equal(java.util.EnumSet.of(NativeFeatureAccess.Feature.ORCHARD, NativeFeatureAccess.Feature.WELFARE,
                NativeFeatureAccess.Feature.CAMPAIGN, NativeFeatureAccess.Feature.VIDEO,
                NativeFeatureAccess.Feature.SOFTWARE_QUICK, NativeFeatureAccess.Feature.SOFTWARE_GLOBAL),
                NativeFeatureAccess.verifiedFeatures("4.131.10",40008800L));
        yes(NativeFeatureAccess.verifiedFeatures("4.131.10",40008780L).isEmpty());
        yes(NativeFeatureAccess.verifiedFeatures("4.999.00",40008780L).isEmpty());
        yes(NativeFeatureAccess.verifiedFeatures(null,0).isEmpty());
        for(String key:new String[]{null,"","pref_key_orchard","lottery","mini_service","recent_mini","permissions","auto_install"}) equal(null,NativeFeatureAccess.Feature.forId(key));
        roundTrip("orchard","model:orchard=false","stored:pref_key_orchard=false","post:OrchardEvent");
        roundTrip("welfare","stored:pref_key_need_welfare=false","blocked=true","post:WelfareEvent");
        equal(false,cache.get("blocked")); // UI visible=true means business cache block=false.
        roundTrip("campaign","model:h5_topic=false","stored:pref_key_h5_topic=false","refresh");
        roundTrip("video","stored:pref_key_short_play=false","refresh");
        roundTrip("software_quick","model:quick_app=false","stored:pref_key_quick_app=false","refresh","post:pref_key_quick_app");
        roundTrip("software_global","model:global_net=false","stored:pref_key_global_net=false","refresh","post:pref_key_global_net");
        reset();NativeFeatureAccess.Binding b=binding("orchard");orchard=false;equal(null,b.current());yes(!b.change(false));
        orchard=true;orchardVisible=false;equal(null,b.current());yes(!b.change(false));
        video=false;equal(null,binding("video").current());yes(!binding("video").change(false));yes(calls.isEmpty());
        reset();b=binding("welfare");cache.put("blocked",true);equal(null,b.current());yes(!b.change(false));yes(calls.isEmpty());
        reset();b=binding("campaign");Helper.changeQuickRedirect=new Redirect(){};equal(null,b.current());yes(!b.change(false));yes(calls.isEmpty());Helper.changeQuickRedirect=null;
        reset();b=binding("software_global");failPost=true;yes(!b.change(false));equal(true,b.current());equal(true,stored.get(b.f.pref));
        reset();try { new NativeFeatureAccess.Binding(NativeFeatureAccess.Feature.CAMPAIGN,n->n.endsWith("SettingsUtils") ? WrongGetter.class : type(n));throw new AssertionError("wrong return accepted"); }
        catch(NoSuchMethodException expected) { yes(calls.isEmpty()); }
        try { new NativeFeatureAccess.Binding(NativeFeatureAccess.Feature.ORCHARD,n->{if(n.endsWith("EventBusWrapper"))throw new ClassNotFoundException(n);return type(n);});throw new AssertionError("missing event accepted"); }
        catch(ClassNotFoundException expected) { yes(calls.isEmpty()); }
        AtomicInteger count=new AtomicInteger();NativeFeatureAccess.MainCall<Boolean> abandoned=new NativeFeatureAccess.MainCall<>(()->{count.incrementAndGet();return true;});
        equal(null,abandoned.await(0));abandoned.run();equal(0,count.get()); // Returning failure cannot leave a scheduled write.
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        NativeFeatureAccess.MainCall<Boolean> running=new NativeFeatureAccess.MainCall<>(()->{entered.countDown();release.await();count.incrementAndGet();return true;});
        Thread worker=new Thread(running);worker.start();yes(entered.await(5,TimeUnit.SECONDS));
        FutureTask<Boolean> result=new FutureTask<>(()->running.await(0));new Thread(result).start();release.countDown();
        equal(true,result.get(5,TimeUnit.SECONDS));worker.join(5000);yes(!worker.isAlive());equal(1,count.get());
        System.out.println("NativeFeatureAccessTest: OK (six positive models, gates, persistence, side effects, rollback, queue cancellation)");
    }
}
