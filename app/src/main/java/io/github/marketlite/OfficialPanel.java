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
        final String key, name, closeLabel, help;
        Feature(String key,String name,String help){this.key=key;this.name=name;this.closeLabel="关闭"+name;this.help=help;}
    }
    // Display metadata, not proof of support. Do not map a bottom navigation button to a service.
    private static final Feature[] FEATURES={
        new Feature("orchard","果园入口","打开此项后，商店不再展示果园入口。"),
        new Feature("welfare","福利活动","关闭福利活动后，将无法使用相关功能。"),
        new Feature("campaign","活动专题页","打开此项后，商店不再展示活动专题内容。"),
        new Feature("video","视频专区","打开此项后，商店会用榜单专区替换视频专区。"),
        new Feature("software_quick","软件页快应用入口","只隐藏软件页的快应用入口，不卸载快应用框架。"),
        new Feature("software_global","软件页全球上网入口","只隐藏软件页的全球上网入口，不更改网络设置。")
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

    OfficialPanel(MainActivity activity,LinearLayout card,LinearLayout fallback,SharedPreferences prefs,Runnable openOfficialSettings){
        ui=activity;app=activity.getApplicationContext();this.prefs=prefs;localOrchard=fallback;
        localHide=ui.settingSwitch(fallback,"关闭首页左侧活动入口（含果树，模块过滤）",localHidden());
        localHide.setSaveEnabled(false);
        localHide.setOnCheckedChangeListener((view,hidden)->{
            if(bindingLocal)return;
            // This is the old local hide flag, NOT the positive native display switch.
            if(listening&&!MarketOfficialBridge.nativeOrchard())prefs.edit().putBoolean(ORCHARD,hidden).apply();
            else update();
        });
        note(card,"打开「关闭…」表示不展示或停用该功能，关掉此选项则允许展示或使用。只列出商店已读回的官方设置，不受模块展示总开关控制。");
        note(card,"这里修改较慢：需要等待商店确认，本机实测约 12 秒。想更快关闭，点下方按钮，再选「功能设置」手动修改。");
        ui.lineButton(ui.actionLine(card),"去官方设置",false,openOfficialSettings);
        for(int i=0;i<FEATURES.length;i++){rows[i]=new Row(FEATURES[i]);card.addView(rows[i]);}
        status=note(card,"");status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout actions=ui.actionLine(card);
        refresh=ui.lineButton(actions,"重新读取",false,this::refresh);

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
            if(s.pending){lastRequested=row.feature.key;pending=row.feature.name+"："+s.status;}
            if(row.feature.key.equals(lastRequested))result=row.feature.name+"："+s.status;
            if(s.value!=null)known++;
            row.bind(s.value,listening&&!busy&&!s.pending,s.pending);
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
        if(row.nativeVisible==null||!listening)return;
        boolean wasVisible=row.nativeVisible;
        if(!ready(row,wasVisible)){update();return;}
        // A tap toggles the native baseline, never the already-inverted indicator.
        if(wasVisible&&"welfare".equals(row.feature.key)){
            new ModuleDialogs.Builder(ui).setTitle("关闭福利活动？").setMessage(row.feature.help)
                    .setNegativeButton("取消",null).setPositiveButton("确认关闭",(d,w)->send(row,wasVisible)).show();
        }else send(row,wasVisible);
    }
    private boolean ready(Row row,boolean wasVisible){
        if(!listening||ui.isFinishing()||ui.isDestroyed()||MarketOfficialBridge.busy(app))return false;
        MarketOfficialBridge.Snapshot s=MarketOfficialBridge.snapshot(app,row.feature.key);
        return !s.pending&&s.value!=null&&s.value.booleanValue()==wasVisible;
    }
    private void send(Row row,boolean wasVisible){
        // Recheck even after a confirmation dialog: another official change may have arrived meanwhile.
        if(!ready(row,wasVisible)){
            if(listening){update();status.setText("状态已变化或正在处理其他请求，本次未提交。请核对最新读数再操作。");}
            return;
        }
        lastRequested=row.feature.key;
        MarketOfficialBridge.request(app,row.feature.key,!wasVisible); // bridge always takes positive visibility
        update();
    }

    /** Single clickable accessibility node. The indicator cannot be toggled by touch, restore or binding. */
    private final class Row extends LinearLayout {
        final Feature feature;
        Boolean nativeVisible;
        private Switch indicator;
        private TextView detail;
        Row(Feature feature){
            super(ui);this.feature=feature;setOrientation(VERTICAL);setVisibility(GONE);
            setSaveEnabled(false);setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);ui.selectable(this);
            setContentDescription(feature.closeLabel+"。"+feature.help);setOnClickListener(v->choose(this));
        }
        void bind(Boolean readbackVisible,boolean enabled,boolean pending){
            nativeVisible=readbackVisible;
            if(nativeVisible==null){
                setVisibility(GONE);setEnabled(false);
                if(android.os.Build.VERSION.SDK_INT>=30)setStateDescription(null);
                return;
            }
            boolean closed=!nativeVisible; // only a real native readback can check this row
            if(indicator==null){
                indicator=ui.settingSwitch(this,feature.closeLabel,closed);indicator.setSaveEnabled(false);
                indicator.setClickable(false);indicator.setFocusable(false);indicator.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
                indicator.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
                detail=note(this,feature.help);detail.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            String message=pending?"正在修改，等待商店确认…":feature.help;
            if(!android.text.TextUtils.equals(detail.getText(),message))detail.setText(message);
            indicator.setChecked(closed);indicator.setEnabled(enabled);setEnabled(enabled);setVisibility(VISIBLE);
            if(android.os.Build.VERSION.SDK_INT>=30)setStateDescription(pending?message:(closed?"已关闭":"未关闭")+feature.name);
        }
        @Override public boolean onInterceptTouchEvent(MotionEvent event){return true;}
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);info.setClassName(Switch.class.getName());
            info.setCheckable(nativeVisible!=null);if(nativeVisible!=null)info.setChecked(!nativeVisible);
        }
    }
}
