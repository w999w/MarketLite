package io.github.marketlite;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.MotionEvent;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

/** The visible configuration tab subscribes to readbacks; drawing a row never submits a write. */
final class OfficialPanel {
    private static final class Feature {
        final String key, title, help;
        Feature(String key,String title,String help){this.key=key;this.title=title;this.help=help;}
    }
    // Display metadata, not proof of support. Do not map a bottom navigation button to a service.
    private static final Feature[] FEATURES={
        new Feature("orchard","果园入口","开启时允许商店显示果园入口；关闭后不展示。"),
        new Feature("welfare","显示福利活动","关闭后将无法使用福利活动相关功能。"),
        new Feature("campaign","活动专题页","关闭后不展示活动专题内容。"),
        new Feature("video","视频专区","关闭后，商店会用榜单专区替换视频专区。"),
        new Feature("software_quick","软件-快应用","只控制软件页的快应用入口，不卸载快应用框架。"),
        new Feature("software_global","软件-全球上网","只控制软件页的全球上网入口，不更改网络设置。")
    };
    private static final String ORCHARD="orchard";
    private final MainActivity ui;
    private final Context app;
    private final SharedPreferences prefs;
    private final LinearLayout localOrchard;
    private final Switch localHide;
    private final Row[] rows=new Row[FEATURES.length];
    private final TextView status;
    private final Button refresh;
    private final Runnable changed=this::update;
    private boolean listening,bindingLocal;
    private String lastRequested;

    OfficialPanel(MainActivity activity,LinearLayout card,LinearLayout fallback,SharedPreferences prefs,Runnable openMarket){
        ui=activity;app=activity.getApplicationContext();this.prefs=prefs;localOrchard=fallback;
        localHide=ui.settingSwitch(fallback,"隐藏首页果园入口（模块过滤）",localHidden());
        localHide.setSaveEnabled(false);
        localHide.setOnCheckedChangeListener((view,hidden)->{
            if(bindingLocal)return;
            // This is the old local hide flag, NOT the positive native display switch.
            if(listening&&!MarketOfficialBridge.nativeOrchard())prefs.edit().putBoolean(ORCHARD,hidden).apply();
            else update();
        });
        note(card,"这些是商店自己的开关，不受模块展示总开关控制。只显示商店已读回的项目。");
        for(int i=0;i<FEATURES.length;i++){rows[i]=new Row(FEATURES[i]);card.addView(rows[i]);}
        status=note(card,"");status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout actions=ui.actionLine(card);
        refresh=ui.lineButton(actions,"重新读取",false,this::refresh);
        ui.lineButton(actions,"打开商店",false,openMarket);
        update();
    }
    private boolean localHidden(){return prefs.getBoolean(ORCHARD,ConfigProvider.defaultValue(ORCHARD));}
    private TextView note(LinearLayout parent,String message){
        TextView v=new TextView(ui);v.setText(message);v.setTextSize(14);v.setTextColor(ModuleTheme.muted(ui));
        int gap=(int)(5*ui.getResources().getDisplayMetrics().density+.5f);v.setPadding(0,gap,0,gap);
        parent.addView(v);return v;
    }
    void start(){
        if(listening)return;
        listening=true;MarketOfficialBridge.addListener(changed);refresh();
    }
    void stop(){
        if(!listening)return;
        listening=false;MarketOfficialBridge.removeListener(changed);
    }
    private void refresh(){
        if(!listening)return;
        if(!MarketOfficialBridge.busy(app)){lastRequested=null;MarketOfficialBridge.refresh(app);}
        update();
    }
    private void update(){
        boolean busy=MarketOfficialBridge.busy(app),ownsOrchard=MarketOfficialBridge.nativeOrchard();
        int known=0;String first="",pending=null,result=null;
        for(int i=0;i<rows.length;i++){
            Row row=rows[i];MarketOfficialBridge.Snapshot s=MarketOfficialBridge.snapshot(app,row.feature.key);
            if(ORCHARD.equals(row.feature.key)){first=s.status;ownsOrchard|=s.value!=null||s.pending;}
            if(s.pending){lastRequested=row.feature.key;pending=row.feature.title+"："+s.status;}
            if(row.feature.key.equals(lastRequested))result=row.feature.title+"："+s.status;
            if(s.value!=null)known++;
            row.bind(s.value,listening&&!busy&&!s.pending);
        }
        String message=pending!=null?pending:result;
        if(message==null)message=known==0?"暂无已确认的开关。"+first:"最近从商店读回 "+known+" 项。修改后以商店再次读回的结果为准。";
        if(!android.text.TextUtils.equals(status.getText(),message))status.setText(message);
        refresh.setEnabled(listening&&!busy);
        // A stale native sample is not an OFF value or permission to enable a conflicting local row.
        localOrchard.setVisibility(ownsOrchard?View.GONE:View.VISIBLE);
        bindingLocal=true;
        try{localHide.setChecked(localHidden());localHide.setEnabled(listening&&!ownsOrchard);}finally{bindingLocal=false;}
    }
    private void choose(Row row){
        if(row.actual==null||!listening)return;
        boolean previous=row.actual;
        if(!ready(row,previous)){update();return;}
        if(previous&&"welfare".equals(row.feature.key)){
            new ModuleDialogs.Builder(ui).setTitle("关闭福利活动？").setMessage(row.feature.help)
                    .setNegativeButton("取消",null).setPositiveButton("确认关闭",(d,w)->send(row,previous)).show();
        }else send(row,previous);
    }
    private boolean ready(Row row,boolean previous){
        if(!listening||ui.isFinishing()||ui.isDestroyed()||MarketOfficialBridge.busy(app))return false;
        MarketOfficialBridge.Snapshot s=MarketOfficialBridge.snapshot(app,row.feature.key);
        return !s.pending&&s.value!=null&&s.value.booleanValue()==previous;
    }
    private void send(Row row,boolean previous){
        // Recheck even after a confirmation dialog: another official change may have arrived meanwhile.
        if(!ready(row,previous)){
            if(listening){update();status.setText("状态已变化或正在处理其他请求，本次未提交。请核对最新读数再操作。");}
            return;
        }
        lastRequested=row.feature.key;
        MarketOfficialBridge.request(app,row.feature.key,!previous); // official polarity: true = on/display
        update();
    }

    /** Single clickable accessibility node. The indicator cannot be toggled by touch, restore or binding. */
    private final class Row extends LinearLayout {
        final Feature feature;
        Boolean actual;
        private Switch indicator;
        Row(Feature feature){
            super(ui);this.feature=feature;setOrientation(VERTICAL);setVisibility(GONE);
            setSaveEnabled(false);setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);ui.selectable(this);
            setContentDescription(feature.title+"。"+feature.help);setOnClickListener(v->choose(this));
        }
        void bind(Boolean read,boolean enabled){
            actual=read;
            if(read==null){setVisibility(GONE);setEnabled(false);return;}
            if(indicator==null){
                indicator=ui.settingSwitch(this,feature.title,read);indicator.setSaveEnabled(false);
                indicator.setClickable(false);indicator.setFocusable(false);indicator.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                indicator.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
                note(this,feature.help).setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            indicator.setChecked(read);indicator.setEnabled(enabled);setEnabled(enabled);setVisibility(VISIBLE);
        }
        @Override public boolean onInterceptTouchEvent(MotionEvent event){return true;}
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);info.setClassName(Switch.class.getName());
            info.setCheckable(actual!=null);if(actual!=null)info.setChecked(actual);
        }
    }
}
