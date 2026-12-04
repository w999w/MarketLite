package io.github.marketlite;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** 单独的配置应用：页面、权限检测、用户主动的系统工具操作均在本进程中执行。 */
public final class MainActivity extends Activity {
    private int INK,MUTED,ACCENT,surface,selection,border;
    private boolean flat;
    // Keep the original page IDs so a saved configuration/guide position survives an upgrade.
    private static final int HOME=0, CONFIG=1, ABOUT=2, HELP=3, SETTINGS=4;
    private static final int[] DOCK_PAGES={HOME,CONFIG,SETTINGS};
    private static final int ADS=0, INTERFACE=1, TOOLS=2;
    private static final String[] CATEGORIES={"去广告","界面","工具"};
    private static final String KERNELSU="me.weishu.kernelsu", VERIFY_AFTER="market_verify_after";
    private static final String PROJECT_URL=GithubUpdates.PROJECT, ISSUES_URL=PROJECT_URL+"/issues/new/choose";
    private static final String REOPEN_COMMAND="adb shell am start -a android.intent.action.MAIN "
            +"-c de.robv.android.xposed.category.MODULE_SETTINGS "
            +"-n io.github.w999w.marketlite/io.github.marketlite.MainActivity";
    private LinearLayout content,rootActions,compatibilityCard;
    private ScrollView scroll;
    private final int[] offsets=new int[SETTINGS+1], tabOffsets=new int[CATEGORIES.length];
    private int page=HOME,helpOrigin=CONFIG,configTab=ADS;
    private boolean rootExpanded,updatingLauncherSwitch,externalSettings,started;
    private OfficialPanel officialPanel;
    private enum HomeTarget { SAVED, FRAMEWORK, ROOT }
    private View frameworkCard,rootCard;
    private TextView moduleNotice,frameworkStatus,frameworkEvidence;
    private TextView rootStatus,rootNotice,quickStatus,marketStatus,marketVersion,launcherHint;
    private Switch launcherSwitch;
    private SharedPreferences prefs,permissions;
    private long installedAt,lastRootCheck;
    private int rootState=-1;
    private boolean probingRoot,checkingUpdate;
    private final SharedPreferences.OnSharedPreferenceChangeListener permissionChanges=(p,k)->{if(ConfigProvider.MARKET_SEEN.equals(k))runOnUiThread(this::refreshPermissions);};

    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    @Override public void onCreate(Bundle state){
        super.onCreate(state);AppErrors.install(this);
        prefs=getSharedPreferences(ConfigProvider.PREFS,0);permissions=getSharedPreferences(ConfigProvider.PERMISSIONS,0);
        try{installedAt=getPackageManager().getPackageInfo(getPackageName(),0).lastUpdateTime;}catch(Exception ignored){}
        permissions.registerOnSharedPreferenceChangeListener(permissionChanges);
        externalSettings=ModuleEntryIntent.isSettings(getIntent());
        if(state==null && externalSettings)page=SETTINGS;
        if(state!=null){
            page=state.getInt("page",HOME);helpOrigin=state.getInt("origin",CONFIG);
            if(page<HOME||page>SETTINGS)page=HOME;
            if(helpOrigin!=ABOUT&&helpOrigin!=CONFIG)helpOrigin=CONFIG;
            configTab=state.getInt("settings_tab",ADS);
            if(configTab<ADS||configTab>TOOLS)configTab=ADS;
            rootExpanded=state.getBoolean("expanded");
            restoreOffsets(state,"offsets",offsets);restoreOffsets(state,"tab_offsets",tabOffsets);
        }
        render();String crash=AppErrors.takePending(this);
        if(crash!=null)AppErrors.show(this,crash);else if(!permissions.getBoolean("intro_seen",false)){permissions.edit().putBoolean("intro_seen",true).apply();permissionGuide();}
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);setIntent(intent);externalSettings=ModuleEntryIntent.isSettings(intent);
        if(externalSettings)show(SETTINGS);
    }
    private static void restoreOffsets(Bundle state,String key,int[] target){
        int[] saved=state.getIntArray(key);if(saved!=null)System.arraycopy(saved,0,target,0,Math.min(saved.length,target.length));
    }
    private void rememberScroll(){if(scroll==null)return;if(page==CONFIG)tabOffsets[configTab]=scroll.getScrollY();else offsets[page]=scroll.getScrollY();}
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);rememberScroll();out.putIntArray("offsets",offsets);out.putIntArray("tab_offsets",tabOffsets);
        out.putInt("page",page);out.putInt("settings_tab",configTab);out.putInt("origin",helpOrigin);out.putBoolean("expanded",rootExpanded);
    }
    @Override protected void onStart(){super.onStart();started=true;if(officialPanel!=null)officialPanel.start();}
    @Override protected void onStop(){started=false;if(officialPanel!=null)officialPanel.stop();super.onStop();}
    @Override protected void onResume(){
        super.onResume();refreshQuickStatus();refreshPermissions();refreshLauncherIcon();
        try{getContentResolver().notifyChange(ConfigProvider.FLAGS_URI,null);}catch(Exception e){AppErrors.show(this,"通知模块刷新",e,null);}
        if(permissions.getBoolean("auto_root_check",false)&&android.os.SystemClock.elapsedRealtime()-lastRootCheck>3000)checkRoot(false);
    }

    @Override protected void onDestroy(){if(permissions!=null)permissions.unregisterOnSharedPreferenceChangeListener(permissionChanges);super.onDestroy();}
    private TextView text(String s,int size,int color,boolean bold){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setTextColor(color);if(bold)v.setTypeface(null,Typeface.BOLD);return v;}
    private GradientDrawable round(int color,int radius){GradientDrawable b=new GradientDrawable();b.setColor(color);b.setCornerRadius(dp(radius));return b;}
    private LinearLayout column(){LinearLayout c=new LinearLayout(this);c.setOrientation(LinearLayout.VERTICAL);return c;}
    private LinearLayout.LayoutParams full(){return new LinearLayout.LayoutParams(-1,-2);}
    private LinearLayout.LayoutParams share(){return new LinearLayout.LayoutParams(0,-2,1);}
    private void pad(View v,int left,int top,int right,int bottom){v.setPadding(dp(left),dp(top),dp(right),dp(bottom));}
    private boolean narrow(){android.content.res.Configuration c=getResources().getConfiguration();return c.fontScale>1.25f||c.screenWidthDp<350;}
    void selectable(View v){android.util.TypedValue out=new android.util.TypedValue();if(getTheme().resolveAttribute(android.R.attr.selectableItemBackground,out,true)&&out.resourceId!=0)v.setForeground(getDrawable(out.resourceId));v.setFocusable(true);}
    private void divider(LinearLayout c){
        if(flat){c.addView(new Space(this),new LinearLayout.LayoutParams(-1,dp(6)));return;}
        View line=new View(this);line.setBackgroundColor(border);c.addView(line,new LinearLayout.LayoutParams(-1,dp(1)));
    }
    private void openKernelSu(){
        try{
            Intent intent=getPackageManager().getLaunchIntentForPackage(KERNELSU);
            if(intent!=null)startActivity(intent);
            else Toast.makeText(this,"没有可打开的 KernelSU 入口，请在自己的 Root 管理器中授权。",Toast.LENGTH_LONG).show();
        }catch(Exception e){AppErrors.show(this,"打开 KernelSU",e,null);}
    }
    private ModuleDialogs.Builder dialogBuilder(){return new ModuleDialogs.Builder(this);}
    private void permissionGuide(){
        dialogBuilder().setTitle("框架与权限说明").setMessage(
                "当前安装包："+ModuleEdition.display(ModuleEdition.installed(this))+"。\n\n1. 本版只支持 libxposed API 102。请在支持这一接口的框架管理器中启用「商店轻享」。只支持旧接口的框架可保留历史版 1.3.0。\n\n"
                +"2. 本模块声明的唯一目标是当前用户的小米应用商店（com.xiaomi.market）。请在管理器核对实际作用域；声明目标不等于已经授权。启用后，在系统应用信息中强行停止商店，再重新打开。\n\n"
                +"3. 首页显示商店主进程最近读取配置的时间、入口，以及框架实际报告的名称和版本（如有）。这是一次加载的回执，不代表始终在线。安装了管理器或授予 Root 都不是连接凭据。模块过滤偏好可离线保存；商店功能开关必须等商店读回。\n\n"
                +"Root 工具单独授权。只有终止商店进程及卸载／恢复快应用框架需要本应用的 Root 权限；不用这些工具就不必授权。无需相册、通讯录或无障碍权限。")
                .setNegativeButton("关闭",null).setPositiveButton("打开应用商店",(d,w)->openMarket()).show();
    }
    private void setEnabledTree(View v,boolean enabled){v.setEnabled(enabled);if(v instanceof android.view.ViewGroup){android.view.ViewGroup g=(android.view.ViewGroup)v;for(int i=0;i<g.getChildCount();i++)setEnabledTree(g.getChildAt(i),enabled);}}
    private void gate(View view,boolean allowed){if(view==null)return;view.setAlpha(allowed?1f:.43f);setEnabledTree(view,allowed);}
    private String storeBuild(PackageInfo market){
        if(market==null)return "未检测到小米应用商店";
        String name=market.versionName==null||market.versionName.isEmpty()?"未提供":market.versionName;
        return "小米应用商店  "+name+"（版本码 "+MarketVersion.code(market)+"）";
    }
    private void refreshPermissions(){
        if(permissions==null)return;
        PackageInfo market=MarketVersion.installed(this);
        boolean known=MarketVersion.matchesKnownBuild(market),unverified=market!=null&&!known;
        long seen=permissions.getLong(ConfigProvider.MARKET_SEEN,0);
        // A receipt is historical evidence, not a promise that every switch works now.
        // Do not reuse a receipt from before either APK was updated.
        String protocol=permissions.getString(ConfigProvider.MARKET_PROTOCOL,"unknown");
        ActivationReceipt receipt=ActivationReceipt.assess(market!=null,seen,market==null?installedAt:Math.max(installedAt,market.lastUpdateTime),permissions.getLong(VERIFY_AFTER,0),protocol);
        boolean readThisBuild=receipt==ActivationReceipt.WAITING||receipt==ActivationReceipt.VERIFIED;
        boolean read=receipt==ActivationReceipt.VERIFIED;
        if(marketStatus!=null)marketStatus.setText(market==null?"未检测到小米应用商店":known?"已适配":"按控件特征适配");
        if(marketVersion!=null){
            marketVersion.setVisibility(market==null?View.GONE:View.VISIBLE);
            if(market!=null)marketVersion.setText(storeBuild(market));
        }
        if(compatibilityCard!=null)compatibilityCard.setVisibility(unverified?View.VISIBLE:View.GONE);
        if(frameworkStatus!=null){
            frameworkStatus.setText(read?"主进程已读取":"待主进程验证");frameworkStatus.setTextColor(read?ACCENT:MUTED);
            if(readThisBuild){
                String when=DateUtils.formatDateTime(this,seen,DateUtils.FORMAT_SHOW_DATE|DateUtils.FORMAT_SHOW_YEAR|DateUtils.FORMAT_SHOW_TIME);
                String framework=permissions.getString(ConfigProvider.MARKET_FRAMEWORK,"");
                frameworkEvidence.setText((read?"最近读取：":"等待再次读取。上次：")+when+"\n主进程入口："+ModuleEdition.display(protocol)+"\n框架实报："+(framework.isEmpty()?"未提供名称或版本":framework));
            }else{
                frameworkEvidence.setText(receipt==ActivationReceipt.WRONG_ENTRY?"商店读过配置，但未报告 API 102。请强行停止并重新打开商店。":market==null?"尚未检测到商店，仍可预先保存模块过滤偏好。":
                        "当前版本尚无读取记录。启用模块并设好作用域后，重新打开商店。");
            }
        }
        if(moduleNotice!=null){
            moduleNotice.setText(market==null?"未检测到商店 · 可先保存模块过滤偏好，查看连接 ›":readThisBuild?
                    "等待商店再次读取 · 查看连接 ›":"尚未验证 API 102 连接 · 查看详情 ›");
            moduleNotice.setVisibility(read?View.GONE:View.VISIBLE);
        }
        // Configuration is always editable; only the separate privileged tools depend on Root.
        if(rootStatus!=null){rootStatus.setText(probingRoot?"检查中…":rootState==1?"已授权":rootState==0?"验证失败":"未验证");rootStatus.setTextColor(rootState==1?ACCENT:MUTED);}
        if(rootNotice!=null){rootNotice.setText(probingRoot?"正在检查 Root…":rootState==0?"Root 验证失败 · 前往检查 ›":"Root 未验证 · 前往检查 ›");rootNotice.setVisibility(rootState==1&&!probingRoot?View.GONE:View.VISIBLE);}
        gate(rootActions,rootState==1&&!probingRoot&&RootCommands.primaryUser());
    }
    private interface RootFinished{void complete(RootCommands.Result result,Throwable failure);}
    private void executeRoot(RootCommands.Operation operation,RootFinished callback){new Thread(()->{RootCommands.Result value=null;Throwable failure=null;try{value=RootCommands.run(operation);}catch(Exception | LinkageError e){failure=e;}final RootCommands.Result result=value;final Throwable error=failure;runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())callback.complete(result,error);});},"marketlite-root-command").start();}
    private void checkRoot(boolean manual){
        if(probingRoot)return;probingRoot=true;lastRootCheck=android.os.SystemClock.elapsedRealtime();refreshPermissions();
        executeRoot(RootCommands.Operation.CHECK,(result,error)->{rootState=result!=null&&result.isRoot()?1:result!=null&&result.timedOut?-1:0;probingRoot=false;permissions.edit().putBoolean("auto_root_check",rootState==1).apply();refreshPermissions();if(manual&&rootState!=1)AppErrors.show(this,"检查 Root 权限",error,result==null?null:result.details(RootCommands.Operation.CHECK));});
    }
    private TextView heading(String title){TextView t=text(title,15,flat?MUTED:ACCENT,true);pad(t,4,6,4,8);content.addView(t);return t;}
    private LinearLayout card(boolean hero){
        LinearLayout c=column();c.setBackground(GlassUi.panel(this,hero));pad(c,18,15,18,14);
        LinearLayout.LayoutParams lp=full();lp.bottomMargin=dp(12);content.addView(c,lp);return c;
    }
    private LinearLayout card(){return card(false);}
    private void row(LinearLayout c,String title,String note){TextView t=text(title,16,INK,true);pad(t,0,6,0,3);c.addView(t);TextView v=text(note,14,MUTED,false);pad(v,0,0,0,8);c.addView(v);}
    Switch settingSwitch(LinearLayout c,String label,boolean value){
        Switch s=new Switch(this);s.setText(label);s.setTextColor(INK);s.setTextSize(16);s.setSwitchPadding(dp(12));s.setMinHeight(dp(48));s.setSingleLine(false);s.setChecked(value);
        styleSwitch(s);c.addView(s,full());return s;
    }
    private void styleSwitch(Switch s){
        int[][] states={{android.R.attr.state_checked},{}};
        s.setThumbTintList(new android.content.res.ColorStateList(states,new int[]{ACCENT,flat?surface:0xfff2f6fd}));
        s.setTrackTintList(new android.content.res.ColorStateList(states,new int[]{flat?selection:0xffaebef7,flat?MUTED:0xff97a5b7}));
    }
    // Local filter flags store true = hide; the positive master and launcher state are bound separately.
    private boolean hiddenFlag(String key){return prefs.getBoolean(key,ConfigProvider.defaultValue(key));}
    private void setHiddenFlag(String key,boolean hidden){prefs.edit().putBoolean(key,hidden).apply();}
    private void filterToggle(LinearLayout c,String label,String note,String key){
        Switch s=settingSwitch(c,label,hiddenFlag(key));
        s.setOnCheckedChangeListener((b,closed)->setHiddenFlag(key,closed));storeHint(c,note,key);
    }
    private void functionHeader(LinearLayout c,String title,TextView action){
        LinearLayout top=new LinearLayout(this);top.setGravity(Gravity.CENTER_VERTICAL);top.setMinimumHeight(dp(32));top.addView(text(title,16,INK,false),new LinearLayout.LayoutParams(0,-2,1));if(action!=null)top.addView(action);c.addView(top,new LinearLayout.LayoutParams(-1,-2));
    }
    private static boolean allClosed(Switch[] switches){
        for(Switch s:switches)if(!s.isChecked())return false;
        return true;
    }
    private void mineShortcuts(LinearLayout c){
        Switch[] switches=new Switch[ConfigProvider.MINE_LABELS.length];
        TextView all=text("",14,ACCENT,true);all.setGravity(Gravity.CENTER);pad(all,8,2,8,2);all.setMinimumHeight(dp(48));selectable(all);functionHeader(c,"快捷入口",all);
        Runnable refresh=()->all.setText(allClosed(switches)?"全部恢复":"全部关闭");
        boolean[] batching={false};
        for(int i=0;i<switches.length;i++){
            String key=ConfigProvider.KEYS[ConfigProvider.MINE_FLAGS[i]];
            Switch s=settingSwitch(c,"关闭"+ConfigProvider.MINE_LABELS[i]+"入口",hiddenFlag(key));switches[i]=s;
            s.setOnCheckedChangeListener((b,closed)->{if(!batching[0]){setHiddenFlag(key,closed);refresh.run();}});
            storeHint(c,"勾选只隐藏这个快捷入口，不影响对应功能。",key);
        }
        all.setOnClickListener(v->{
            boolean close=!allClosed(switches);
            SharedPreferences.Editor edit=prefs.edit();
            for(int index:ConfigProvider.MINE_FLAGS)edit.putBoolean(ConfigProvider.KEYS[index],close);
            edit.apply();
            batching[0]=true;
            try{for(Switch s:switches)s.setChecked(close);}finally{batching[0]=false;}
            refresh.run();
        });refresh.run();
    }
    private void note(LinearLayout c,String message){
        TextView text=text(message,13,MUTED,false);pad(text,0,0,0,8);c.addView(text,full());
    }
    private void storeHint(LinearLayout c,String message,String key){
        String path=StoreLocation.forFeature(key);
        if(path==null){note(c,message);return;}
        TextView v=text("",13,MUTED,false);
        android.text.SpannableString body=new android.text.SpannableString(message+"  ⓘ");
        body.setSpan(new android.text.style.ForegroundColorSpan(ACCENT),body.length()-1,body.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        v.setText(body);pad(v,0,0,0,6);v.setGravity(Gravity.CENTER_VERTICAL);v.setMinHeight(dp(48));v.setContentDescription(message+" 查看商店内的位置");
        selectable(v);v.setOnClickListener(view->dialogBuilder().setTitle("在小米应用商店中的位置").setMessage(path).setPositiveButton("知道了",null).show());
        c.addView(v,full());
    }
    private Button button(String label,boolean primary,Runnable run){
        Button b=new Button(this);b.setText(label);b.setTextSize(15);b.setTextColor(primary?ModuleTheme.onPrimary(this):ACCENT);b.setAllCaps(false);
        b.setTypeface(null,primary?Typeface.BOLD:Typeface.NORMAL);b.setSingleLine(false);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setGravity(primary?Gravity.CENTER:Gravity.START|Gravity.CENTER_VERTICAL);b.setStateListAnimator(null);b.setBackgroundTintList(null);
        if(primary)b.setBackground(GlassUi.button(this,true));else{b.setBackgroundColor(Color.TRANSPARENT);selectable(b);}
        pad(b,primary?16:2,5,primary?16:2,5);b.setOnClickListener(v->{try{run.run();}catch(Exception | LinkageError error){AppErrors.show(this,label,error,null);}});return b;
    }
    private void action(LinearLayout c,String label,boolean primary,Runnable run){c.addView(button(label,primary,run),full());}
    LinearLayout actionLine(LinearLayout c){LinearLayout line=new LinearLayout(this);if(narrow())line.setOrientation(LinearLayout.VERTICAL);c.addView(line,full());return line;}
    Button lineButton(LinearLayout line,String label,boolean primary,Runnable run){
        Button b=button(label,primary,run);b.setGravity(Gravity.CENTER);boolean stacked=line.getOrientation()==LinearLayout.VERTICAL;
        LinearLayout.LayoutParams lp=stacked?full():share();
        if(flat){if(!primary)b.setBackground(GlassUi.button(this,false));if(line.getChildCount()>0){if(stacked)lp.topMargin=dp(6);else lp.setMarginStart(dp(8));}}
        line.addView(b,lp);return b;
    }
    private LinearLayout pageCard(String title){LinearLayout c=card();c.addView(text(title,14,flat?MUTED:ACCENT,true));return c;}

    private void openOfficialSettings(){
        try {
            startActivity(new Intent().setClassName(MarketVersion.PACKAGE,"com.xiaomi.market.ui.MarketPreferenceActivity"));
        } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            openMarket();
            Toast.makeText(this,"无法直接打开官方设置，请在商店选择「我的 → 设置 → 功能设置」。",Toast.LENGTH_LONG).show();
        }
    }
    private void openMarket(){openMarket(false);}
    private void openMarket(boolean verify){
        try{
            Intent launch=getPackageManager().getLaunchIntentForPackage(MarketVersion.PACKAGE);
            if(launch==null){Toast.makeText(this,"没有可打开的小米应用商店入口",Toast.LENGTH_LONG).show();return;}
            long start=System.currentTimeMillis();startActivity(launch);
            // A recheck waits for a new receipt; a failed launch never discards prior evidence.
            if(verify){permissions.edit().putLong(VERIFY_AFTER,start).apply();refreshPermissions();}
        }catch(Exception e){AppErrors.show(this,"打开应用商店",e,null);}
    }
    private void openUrl(String url){try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}catch(Exception e){AppErrors.show(this,"打开网页",e,null);}}
    private void stopMarket(){if(rootState!=1||probingRoot){Toast.makeText(this,"请先在首页检查 Root 权限",Toast.LENGTH_LONG).show();return;}executeRoot(RootCommands.Operation.STOP_MARKET,(result,error)->{if(result!=null&&result.success())Toast.makeText(this,"已终止应用商店",Toast.LENGTH_LONG).show();else{rootState=-1;refreshPermissions();AppErrors.show(this,"终止应用商店",error,result==null?null:result.details(RootCommands.Operation.STOP_MARKET));}});}
    private void menu(){
        String[] labels={"终止应用商店进程","打开应用商店","查看连接与权限","框架与权限说明"};
        ModuleDialogs.choose(this,"更多操作",labels,-1,new boolean[]{rootState==1&&!probingRoot&&RootCommands.primaryUser(),true,true,true},(dialog,index)->{
            switch(index){case 0:stopMarket();break;case 1:openMarket();break;case 2:openHome(HomeTarget.FRAMEWORK);break;case 3:permissionGuide();break;}
        });
    }
    private void orderEditor(LinearLayout c,boolean canReorder){
        char[] ordered=(canReorder?SettingsPolicy.normalizeOrder(prefs.getString("home_order",SettingsPolicy.DEFAULT_ORDER)):SettingsPolicy.DEFAULT_ORDER).toCharArray();
        LinearLayout list=new LinearLayout(this);list.setOrientation(1);c.addView(list);
        Runnable refresh=new Runnable(){public void run(){
            list.removeAllViews();
            for(int k=0;k<ordered.length;k++){
                final int index=k, tab=ordered[k]-'0';
                LinearLayout row=new LinearLayout(MainActivity.this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(52));
                TextView grip=text("⠛",26,MUTED,true);grip.setGravity(Gravity.CENTER);grip.setContentDescription("长按拖动 "+ConfigProvider.HOME_LABELS[tab]);
                row.addView(grip,new LinearLayout.LayoutParams(dp(48),dp(52)));
                String target=ConfigProvider.HOME_LABELS[tab],closeLabel="关闭「"+target+"」标签";
                TextView label=text(closeLabel,16,INK,false);label.setPadding(dp(10),0,0,0);label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
                String key=ConfigProvider.KEYS[ConfigProvider.HOME_FIRST+tab];
                Switch closed=new Switch(MainActivity.this);styleSwitch(closed);closed.setMinimumHeight(dp(48));closed.setMinimumWidth(dp(48));
                closed.setContentDescription(closeLabel);closed.setChecked(hiddenFlag(key));
                closed.setOnCheckedChangeListener((b,hide)->setHiddenFlag(key,hide));row.addView(closed,new LinearLayout.LayoutParams(-2,-2));
                if(!canReorder){grip.setVisibility(View.GONE);list.addView(row,full());continue;}
                final float[] touchX={dp(21)};
                grip.setOnTouchListener((v,event)->{if(event.getAction()==android.view.MotionEvent.ACTION_DOWN)touchX[0]=event.getX();return false;});
                grip.setOnLongClickListener(v->row.startDragAndDrop(android.content.ClipData.newPlainText("tab",""),new View.DragShadowBuilder(label){
                    private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                    private int width,height,gap;
                    @Override public void onProvideShadowMetrics(android.graphics.Point size,android.graphics.Point touch){
                        gap=Math.max(0,Math.round(label.getLeft()-grip.getLeft()+label.getPaddingLeft()-touchX[0])-dp(8));
                        paint.setTextSize(label.getTextSize());width=gap+(int)Math.ceil(paint.measureText(target))+dp(20);height=dp(44);
                        size.set(width,height);touch.set(0,height/2);
                    }
                    @Override public void onDrawShadow(android.graphics.Canvas canvas){
                        paint.setColor(selection);canvas.drawRoundRect(gap,0,width,height,dp(12),dp(12),paint);
                        paint.setColor(INK);canvas.drawText(target,gap+dp(8),height/2f-(paint.ascent()+paint.descent())/2f,paint);
                    }
                },index,0));
                row.setOnDragListener((v,event)->{
                    switch(event.getAction()){
                        case android.view.DragEvent.ACTION_DRAG_STARTED:return event.getLocalState() instanceof Integer;
                        case android.view.DragEvent.ACTION_DRAG_ENTERED:row.setBackgroundColor(selection);return true;
                        case android.view.DragEvent.ACTION_DRAG_EXITED:case android.view.DragEvent.ACTION_DRAG_ENDED:row.setBackgroundColor(Color.TRANSPARENT);return true;
                        case android.view.DragEvent.ACTION_DROP:
                            int from=(Integer)event.getLocalState();if(from==index)return true;
                            char moving=ordered[from];if(from<index)System.arraycopy(ordered,from+1,ordered,from,index-from);else System.arraycopy(ordered,index,ordered,index+1,from-index);
                            ordered[index]=moving;prefs.edit().putString("home_order",new String(ordered)).apply();list.post(this);return true;
                        default:return true;
                    }
                });list.addView(row);
            }
        }};refresh.run();
    }
    private enum QuickState{ENABLED("已安装 · 已启用"),DISABLED("已安装 · 已停用"),UNINSTALLED("已卸载（当前用户）"),MISSING("未检测到组件"),UNKNOWN("无法读取状态");final String label;QuickState(String label){this.label=label;}}
    private QuickState quickState(){
        try{android.content.pm.ApplicationInfo info=getPackageManager().getApplicationInfo(RootCommands.QUICK_PACKAGE,android.content.pm.PackageManager.MATCH_UNINSTALLED_PACKAGES|android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS);
            return (info.flags&android.content.pm.ApplicationInfo.FLAG_INSTALLED)==0?QuickState.UNINSTALLED:info.enabled?QuickState.ENABLED:QuickState.DISABLED;
        }catch(android.content.pm.PackageManager.NameNotFoundException e){return QuickState.MISSING;}catch(Exception e){return QuickState.UNKNOWN;}
    }
    private void refreshQuickStatus(){if(quickStatus!=null)quickStatus.setText(RootCommands.primaryUser()?"当前状态："+quickState().label:"仅主用户可操作；不会从本用户更改主用户组件。");}
    private void quickAction(boolean restore){
        if(rootState!=1||probingRoot){Toast.makeText(this,"请先在首页检查 Root 权限",Toast.LENGTH_LONG).show();return;}
        RootCommands.Operation op=restore?RootCommands.Operation.RESTORE_QUICK:RootCommands.Operation.UNINSTALL_QUICK;
        dialogBuilder().setTitle(restore?"恢复快应用框架":"卸载快应用框架").setMessage(restore?"恢复系统预装组件。":"仅为当前主用户卸载快应用框架，保留系统镜像中的原始组件。此操作独立于模块，卸载商店轻享不会自动恢复。需要 Root 授权。").setNegativeButton("取消",null).setPositiveButton("确认",(d,w)->executeRoot(op,(result,error)->{
            QuickState state=quickState();refreshQuickStatus();boolean verified=restore?(state==QuickState.ENABLED||state==QuickState.DISABLED):state==QuickState.UNINSTALLED;
            if(result!=null&&result.success()&&verified)Toast.makeText(this,restore?"已恢复快应用框架":"已卸载主用户的快应用框架",Toast.LENGTH_LONG).show();
            else AppErrors.show(this,restore?"恢复快应用框架":"卸载快应用框架",error,(result==null?"":result.details(op)+"\n")+"实际状态："+state.label);
        })).show();
    }
    private void commandText(LinearLayout c,String value){TextView command=text(value,13,INK,false);command.setTypeface(Typeface.MONOSPACE);command.setTextIsSelectable(true);command.setPadding(dp(10),dp(10),dp(10),dp(10));command.setBackground(round(flat?selection:0xffeaf0fa,8));c.addView(command,new LinearLayout.LayoutParams(-1,-2));}
    private String appVersion(){try{return getPackageManager().getPackageInfo(getPackageName(),0).versionName;}catch(Exception e){return "unknown";}}
    private void checkUpdates(){
        if(checkingUpdate)return;checkingUpdate=true;
        Toast.makeText(this,"正在检查 GitHub Releases…",Toast.LENGTH_SHORT).show();
        new Thread(()->{
            try{
                GithubUpdates.Release release=GithubUpdates.latest();String current=appVersion();
                runOnUiThread(()->{
                    checkingUpdate=false;if(isFinishing()||isDestroyed())return;
                    if(release==null){dialogBuilder().setTitle("检查更新").setMessage("未找到已发布的安装包。").setPositiveButton("查看 Releases",(d,w)->openUrl(GithubUpdates.RELEASES)).setNegativeButton("关闭",null).show();return;}
                    boolean newer=ReleaseVersion.valid(current)&&ReleaseVersion.compare(release.tag,current)>0;
                    String notes=release.notes.length()>2000?release.notes.substring(0,2000)+"…":release.notes;
                    ModuleDialogs.Builder dialog=dialogBuilder().setTitle(ReleaseVersion.updateTitle(current,release.tag)).setMessage("当前安装："+ReleaseVersion.display(current)+"\n最新正式版："+ReleaseVersion.display(release.tag)+(newer&&!notes.isEmpty()?"\n\n"+notes:""));
                    if(newer){if(release.apk!=null)dialog.setPositiveButton("下载 APK",(d,w)->openUrl(release.apk)).setNeutralButton("发布详情",(d,w)->openUrl(release.page));else dialog.setPositiveButton("查看发布并下载",(d,w)->openUrl(release.page));}else dialog.setPositiveButton("查看 Releases",(d,w)->openUrl(GithubUpdates.RELEASES));
                    dialog.setNegativeButton("关闭",null).show();
                });
            }catch(Exception e){runOnUiThread(()->{checkingUpdate=false;if(!isFinishing()&&!isDestroyed())AppErrors.show(this,"检查 GitHub 更新",e,e instanceof java.io.IOException&&e.getMessage()!=null&&e.getMessage().matches("GitHub HTTP \\d{3}")?e.getMessage():"请检查网络后重试，也可在关于页打开 Releases。");});}
        },"marketlite-release-check").start();
    }
    private void show(int destination){
        rememberScroll();
        if(destination==HELP&&page!=HELP){helpOrigin=page;offsets[HELP]=0;}
        if(destination==ABOUT&&page==SETTINGS)offsets[ABOUT]=0;
        page=destination;render();
    }
    private void openConfigTab(int tab){
        if(page==CONFIG&&configTab==tab)return;
        rememberScroll();configTab=tab;page=CONFIG;render();
    }
    private void openHome(HomeTarget target){
        rememberScroll();if(target==HomeTarget.ROOT)rootExpanded=true;page=HOME;render(target);
    }
    @Override public void onBackPressed(){
        if(page==HELP){show(helpOrigin);return;}
        if(page==ABOUT){show(SETTINGS);return;}
        if(page==SETTINGS && externalSettings){finish();return;}
        if(page!=HOME){show(HOME);return;}
        super.onBackPressed();
    }
    private static final class ModernBack {
        private android.window.OnBackInvokedCallback callback;
        void sync(MainActivity activity){
            if(activity.page!=HOME && callback==null){
                callback=activity::onBackPressed;
                activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,callback);
            }else if(activity.page==HOME && callback!=null){
                activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(callback);callback=null;
            }
        }
    }
    private ModernBack modernBack;
    private void render(){render(HomeTarget.SAVED);}
    private void render(HomeTarget homeTarget){
        if(officialPanel!=null){officialPanel.stop();officialPanel=null;}
        flat=ModuleTheme.flat(this);INK=ModuleTheme.ink(this);MUTED=ModuleTheme.muted(this);ACCENT=ModuleTheme.accent(this);
        surface=flat?ModuleTheme.palette(this).surface:0xfff1f6ff;selection=flat?ModuleTheme.palette(this).selection:0xffdce9ff;
        border=flat?ModuleTheme.palette(this).border:0x2549608c;
        if(Build.VERSION.SDK_INT>=33){if(modernBack==null)modernBack=new ModernBack();modernBack.sync(this);}
        marketStatus=marketVersion=frameworkStatus=frameworkEvidence=moduleNotice=null;
        rootStatus=rootNotice=quickStatus=launcherHint=null;launcherSwitch=null;
        rootActions=compatibilityCard=null;frameworkCard=rootCard=null;
        LinearLayout root=column();root.setGravity(Gravity.CENTER_HORIZONTAL);root.setBackground(GlassUi.backdrop(this));
        getWindow().setStatusBarColor(Color.TRANSPARENT);getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});
        }else{int bars=flat?ModuleTheme.palette(this).background:0xffe6effb;getWindow().setStatusBarColor(bars);getWindow().setNavigationBarColor(bars);}
        scroll=new ScrollView(this);scroll.setVerticalScrollBarEnabled(false);scroll.setFillViewport(true);
        int width=getResources().getConfiguration().screenWidthDp>=680?dp(640):-1;
        if(page==CONFIG){
            LinearLayout top=column();pad(top,20,14,20,4);top.addView(header("模块配置",null,true),full());configTabs(top);
            root.addView(top,new LinearLayout.LayoutParams(width,-2));
        }
        content=column();pad(content,20,page==CONFIG?8:18,20,6);scroll.addView(content);
        root.addView(scroll,new LinearLayout.LayoutParams(width,0,1));
        switch(page){
            case CONFIG:configPage();break;
            case SETTINGS:settingsPage();break;
            case ABOUT:aboutPage();break;
            case HELP:recoveryPage();break;
            default:homePage();
        }
        dock(root);setContentView(root);root.requestApplyInsets();refreshPermissions();refreshQuickStatus();refreshLauncherIcon();
        if(started&&officialPanel!=null)officialPanel.start();
        final ScrollView target=scroll;final int y=page==CONFIG?tabOffsets[configTab]:offsets[page];
        final View anchor=homeTarget==HomeTarget.ROOT?rootCard:homeTarget==HomeTarget.FRAMEWORK?frameworkCard:null;
        if(anchor!=null||y>0)target.addOnLayoutChangeListener(new View.OnLayoutChangeListener(){
            @Override public void onLayoutChange(View v,int l,int t,int r,int b,int ol,int ot,int or,int ob){
                target.removeOnLayoutChangeListener(this);target.scrollTo(0,anchor!=null?anchor.getTop():y);
            }
        });
    }
    private LinearLayout header(String title,String subtitle,boolean menuVisible){
        LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);pad(line,2,0,0,8);
        LinearLayout words=column();words.addView(text(title,28,INK,true));if(subtitle!=null)words.addView(text(subtitle,14,MUTED,false));line.addView(words,share());
        if(menuVisible){Button more=button("⋮",false,this::menu);more.setTextSize(24);more.setGravity(Gravity.CENTER);more.setContentDescription("更多操作");line.addView(more,new LinearLayout.LayoutParams(dp(48),-2));}
        return line;
    }
    private void dock(LinearLayout root){
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER);bar.setBackground(GlassUi.dock(this));bar.setElevation(flat?0:dp(5));pad(bar,5,4,5,4);
        String[] labels={"首页","配置","设置"};int active=page==HELP?helpOrigin:page;
        if(active==ABOUT)active=SETTINGS;
        for(int i=0;i<DOCK_PAGES.length;i++){
            final int destination=DOCK_PAGES[i];boolean selected=destination==active;LinearLayout tab=new LinearLayout(this);tab.setGravity(Gravity.CENTER);
            if(narrow())tab.setOrientation(LinearLayout.VERTICAL);pad(tab,2,4,2,4);tab.setMinimumHeight(dp(48));tab.setSelected(selected);
            if(selected)tab.setBackground(GlassUi.pill(this));selectable(tab);
            ImageView icon=new ImageView(this);icon.setImageDrawable(GlassUi.icon(this,i,selected));icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            tab.addView(icon,new LinearLayout.LayoutParams(dp(21),dp(21)));TextView label=text(labels[i],14,selected?ACCENT:MUTED,selected);if(!narrow())pad(label,6,0,0,0);
            label.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);tab.addView(label);tab.setContentDescription(labels[i]);
            tab.setOnClickListener(v->{if(destination==page)scroll.smoothScrollTo(0,0);else show(destination);});bar.addView(tab,share());
        }
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(!flat&&getResources().getConfiguration().screenWidthDp>=550?dp(430):-1,-2);
        if(!flat)lp.setMargins(dp(20),dp(4),dp(20),dp(10));root.addView(bar,lp);
    }
    private void homePage(){
        content.addView(header("商店轻享",null,true),full());
        LinearLayout c=card(true);int heroInk=ModuleTheme.onHero(this);
        marketStatus=text("",23,heroInk,true);c.addView(marketStatus);
        marketVersion=text("",14,flat?heroInk:MUTED,false);pad(marketVersion,0,3,0,0);c.addView(marketVersion);
        LinearLayout.LayoutParams primary=full();primary.topMargin=dp(12);
        c.addView(button("去广告配置",true,()->openConfigTab(ADS)),primary);

        homeCompatibilityCard();
        c=card();frameworkCard=c;LinearLayout statusLine=new LinearLayout(this);statusLine.setGravity(Gravity.CENTER_VERTICAL);
        statusLine.addView(text("框架连接",18,INK,true),share());frameworkStatus=text("",14,MUTED,false);
        statusLine.addView(frameworkStatus);c.addView(statusLine,full());
        frameworkEvidence=text("",14,MUTED,false);pad(frameworkEvidence,0,5,0,3);c.addView(frameworkEvidence,full());
        TextView scope=text("声明作用域：仅小米应用商店。实际勾选以框架管理器为准。",14,MUTED,false);c.addView(scope);
        LinearLayout actions=actionLine(c);lineButton(actions,"设置说明",false,this::permissionGuide);
        lineButton(actions,"打开商店验证",false,()->openMarket(true));
        rootCard();changelogCard();
    }
    // The adjacent version card already identifies the store; do not repeat the warning on configuration tabs.
    private void homeCompatibilityCard(){
        compatibilityCard=card();compatibilityCard.setVisibility(View.GONE);
        row(compatibilityCard,"尽力兼容，不保证全部功能有效",
                "模块只调整能识别的商店控件。某个入口未匹配，不影响其他开关；商店自己的设置以实际读回为准。遇到无效、错位或闪退，可在这里反馈。");
        action(compatibilityCard,"反馈兼容性问题  ›",false,this::feedbackGuide);
    }
    private void feedbackGuide(){
        String environment=Build.MANUFACTURER+" "+Build.MODEL+" · Android "+Build.VERSION.RELEASE+"（API "+Build.VERSION.SDK_INT+"）";
        dialogBuilder().setTitle("反馈兼容性问题").setMessage(
                "可在 GitHub Issue 中填写以下信息，方便复现：\n\n"
                +"设备与系统："+environment+"，请补充系统版本（如 HyperOS 版本）。\n"
                +"商店版本："+storeBuild(MarketVersion.installed(this))+"\n"
                +"模块：商店轻享 "+appVersion()+"\n"
                +"框架与作用域：填写实际使用的框架名称、版本，以及是否已启用模块、是否勾选当前用户的小米应用商店。\n\n"
                +"重现步骤：涉及的页面、操作顺序、开关及其状态；分别说明实际表现和期望结果。\n\n"
                +"附件可选：脱敏截图或与问题直接相关的日志片段。请遮住账号、订单、设备标识等私人信息，不要附完整日志。\n\n"
                +"本应用不收集私人信息，不自动上传。打开反馈页不会附带上述内容，由你决定是否提交。")
                .setNegativeButton("关闭",null).setPositiveButton("打开 GitHub 反馈页",(d,w)->openUrl(ISSUES_URL)).show();
    }
    private void rootCard(){
        LinearLayout c=card();rootCard=c;pad(c,18,4,18,4);
        LinearLayout disclosure=new LinearLayout(this);disclosure.setGravity(Gravity.CENTER_VERTICAL);disclosure.setMinimumHeight(dp(54));selectable(disclosure);
        disclosure.addView(text("Root 工具",16,INK,true),share());rootStatus=text("",14,MUTED,false);disclosure.addView(rootStatus);
        TextView arrow=text("",18,MUTED,false);pad(arrow,10,0,0,0);disclosure.addView(arrow);c.addView(disclosure,full());
        LinearLayout body=column();c.addView(body,full());divider(body);
        toolRow(body,"可选授权入口","KernelSU",this::openKernelSu);divider(body);
        toolRow(body,"权限检查","检查 Root",()->checkRoot(true));divider(body);
        toolRow(body,"其他工具","快应用框架",()->openConfigTab(TOOLS));
        Runnable fold=()->{arrow.setText(rootExpanded?"▴":"▾");arrow.setContentDescription(rootExpanded?"收起":"展开");body.setVisibility(rootExpanded?View.VISIBLE:View.GONE);};
        disclosure.setOnClickListener(v->{rootExpanded=!rootExpanded;fold.run();});fold.run();
    }
    private void toolRow(LinearLayout body,String label,String action,Runnable run){
        LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);line.setMinimumHeight(dp(48));
        line.addView(text(label,14,MUTED,false),share());line.addView(text(action+"  ›",15,INK,false));
        selectable(line);line.setOnClickListener(v->run.run());body.addView(line,full());
    }
    private void settingsPage(){
        content.addView(header("设置",null,false),full());
        settingsLink("外观主题",flat?"清晰纯色":"玻璃",()->ThemePicker.show(this,()->{rememberScroll();render();}));
        launcherIconCard();
        settingsLink("关于",null,()->show(ABOUT));
    }
    private void settingsLink(String title,String note,Runnable open){
        LinearLayout c=card();c.setMinimumHeight(dp(note==null?60:80));c.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout line=new LinearLayout(this);line.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout words=column();words.addView(text(title,18,INK,true));
        if(note!=null){TextView detail=text(note,14,MUTED,false);pad(detail,0,4,0,0);words.addView(detail);}
        line.addView(words,share());line.addView(text("›",22,MUTED,false));c.addView(line,full());
        selectable(c);c.setContentDescription(note==null?title:title+"，当前"+note);c.setOnClickListener(v->open.run());
    }
    private void launcherIconCard(){
        LinearLayout c=card();launcherSwitch=settingSwitch(c,"关闭桌面图标",false);
        launcherSwitch.setSaveEnabled(false);launcherSwitch.setEnabled(false); // Render/resume will bind the actual alias.
        launcherHint=text("",14,MUTED,false);pad(launcherHint,0,3,0,0);c.addView(launcherHint,full());
        launcherSwitch.setOnCheckedChangeListener((button,closed)->{
            if(updatingLauncherSwitch)return;
            if(!closed){setLauncherVisible(true);return;}
            // Undo the tentative check while waiting: hiding needs confirmation; restoring does not.
            if(!Boolean.TRUE.equals(refreshLauncherIcon()))return;
            dialogBuilder().setTitle("关闭桌面图标？").setMessage(
                    "这只会关闭桌面启动入口，不会停用模块。关闭前请确认至少有一种重新进入设置的方法：\n\n"
                    +"• 若商店设置页已显示「商店轻享设置」，也可从该按钮打开。\n\n"
                    +"• 若框架管理器提供「模块设置」，在模块列表中打开「商店轻享」的设置。不是所有管理器都有此入口。\n\n"
                    +"• 或在已授权的 ADB 电脑上显式打开应用：\n"+REOPEN_COMMAND
                    +"\n\n进入本应用后，点底部「设置」，取消勾选「关闭桌面图标」即可恢复。")
                    .setNegativeButton("取消",null).setPositiveButton("确认关闭",(d,w)->setLauncherVisible(false))
                    .show().setOnDismissListener(d->refreshLauncherIcon());
        });
    }
    /** The launcher alias, not a local preference or the launcher's cache, owns this state. */
    private Boolean refreshLauncherIcon(){
        if(launcherSwitch==null)return null;
        updatingLauncherSwitch=true;
        try{
            boolean visible=LauncherIcon.visible(this);
            launcherSwitch.setChecked(!visible);launcherSwitch.setEnabled(true);launcherSwitch.setVisibility(View.VISIBLE);
            launcherHint.setText(visible?"桌面图标当前显示。勾选后需确认才会隐藏。":"桌面图标已隐藏。取消勾选即可恢复，桌面可能稍后刷新。");
            return visible;
        }catch(RuntimeException error){
            launcherSwitch.setEnabled(false);launcherSwitch.setVisibility(View.GONE);
            launcherHint.setText("无法读取系统桌面图标状态，请重新进入设置再试。");return null;
        }finally{updatingLauncherSwitch=false;}
    }
    private void setLauncherVisible(boolean visible){
        try{LauncherIcon.setVisible(this,visible);}
        catch(RuntimeException error){refreshLauncherIcon();AppErrors.show(this,"设置桌面图标",error,null);return;}
        Boolean actual=refreshLauncherIcon();
        if(actual==null||actual!=visible){AppErrors.show(this,"设置桌面图标",null,"未能确认系统已切换启动入口，请重新进入设置查看。");return;}
        Toast.makeText(this,visible?"已显示桌面启动入口":"已隐藏桌面启动入口",Toast.LENGTH_SHORT).show();
    }
    private void changelogCard(){
        LinearLayout c=card();c.addView(text("更新日志",18,INK,true));
        for(int i=0;i<Math.min(3,RECENT_RELEASES.length);i++)row(c,RECENT_RELEASES[i][0],RECENT_RELEASES[i][1]);
        action(c,"完整更新日志 · GitHub Releases",false,()->openUrl(GithubUpdates.RELEASES));
    }
    // Newest first. The home page intentionally shows at most three releases.
    private static final String[][] RECENT_RELEASES={
        {"1.4.1 · 正式版","开关统一为「关闭…」，保留已有选择。修复首页果树、频道和其他页面的展示规则。兼容提示集中在首页；配置页只提示功能在商店中的位置。"},
        {"1.4.0 · 正式版","商店规则按 API 102 加载，按布局、资源语义和方法签名识别功能。新增展示总开关与返回推广浮窗选项；连接卡显示框架实报信息。界面页可读取并修改已确认的商店功能开关。"},
        {"1.3.0","新增设置页，可切换主题、隐藏或恢复桌面图标。匹配的商店设置页也可直接打开模块设置。框架连接以商店读取配置为准；未验证商店可保存配置，尝试有限的展示规则，并可反馈异常。"},
        {"1.2.1","新增可自定义配色的清晰纯色主题。配置分为去广告、界面、工具三个标签；「去除游戏」默认开启，已保存的选择不变。"},
        {"1.2.0","更换街角铺图标和玻璃设置页。商店底栏背景根据可见按钮数量自动收窄。"}
    };
    private void configTabs(LinearLayout parent){
        LinearLayout tabs=new LinearLayout(this);tabs.setBackground(GlassUi.panel(this,false));pad(tabs,4,4,4,4);
        for(int i=0;i<CATEGORIES.length;i++){
            final int index=i;boolean active=i==configTab;Button tab=button(CATEGORIES[i],false,()->openConfigTab(index));
            tab.setGravity(Gravity.CENTER);tab.setSelected(active);tab.setTextColor(active?ACCENT:MUTED);
            if(active){tab.setTypeface(null,Typeface.BOLD);tab.setBackground(GlassUi.pill(this));}
            tabs.addView(tab,share());
        }
        parent.addView(tabs,full());
    }
    private void configPage(){
        if(configTab==TOOLS){toolSettings();return;}
        moduleNotice=text("",14,ACCENT,true);moduleNotice.setGravity(Gravity.CENTER_VERTICAL);moduleNotice.setMinimumHeight(dp(48));pad(moduleNotice,4,4,4,8);selectable(moduleNotice);content.addView(moduleNotice,full());
        moduleNotice.setOnClickListener(v->openHome(HomeTarget.FRAMEWORK));
        if(configTab==INTERFACE)interfaceSettings();else adSettings();
    }
    private void adSettings(){
        LinearLayout master=pageCard("展示优化");
        // display_master remains a positive preference: true runs the filters and displays an unchecked switch.
        boolean active=prefs.getBoolean(ConfigProvider.MASTER,ConfigProvider.defaultValue(ConfigProvider.MASTER));
        Switch pause=settingSwitch(master,"关闭展示优化",!active);
        pause.setOnCheckedChangeListener((b,closed)->prefs.edit().putBoolean(ConfigProvider.MASTER,!closed).apply());
        note(master,"打开：广告、推荐和入口按商店原样显示。\n关掉：继续按你之前选的设置隐藏。\n你的选择会保留，商店自己的开关也不会变。");
        LinearLayout c=pageCard("开屏与详情");
        filterToggle(c,"关闭开屏广告","包括切回前台时的开屏展示。","splash");divider(c);
        filterToggle(c,"关闭返回推广浮窗","默认保留。勾选只隐藏第三方应用的推广浮窗，不影响系统返回。","ad_back_float");divider(c);
        filterToggle(c,"关闭详情页广告与推荐","包括广告、横幅、视频与推荐。","detail");
        c=pageCard("搜索");
        filterToggle(c,"关闭搜索结果广告","隐藏结果页顶部广告。","search_ad");divider(c);
        filterToggle(c,"关闭搜索引导推荐（实验）","隐藏搜索框推广词，引导页仅保留搜索历史，不改输入的关键词。","search_history_only");
        c=pageCard("下载与我的");
        filterToggle(c,"关闭下载页推荐（实验）","仅处理已识别的下载推荐。","download");divider(c);
        filterToggle(c,"关闭升级页推荐","仅处理应用升级的推荐分组。","update");divider(c);
        filterToggle(c,"关闭「我的」页底部推荐","隐藏「我的」页面底部广告。","mine_recommend");
    }
    private void interfaceSettings(){
        LinearLayout official=pageCard("商店功能设置"),localOrchard=column();
        officialPanel=new OfficialPanel(this,official,localOrchard,prefs,this::openOfficialSettings);
        storeHint(localOrchard,"只隐藏首页搜索框左侧已识别的活动图标（含果树），不改变商店官方开关，也不隐藏搜索和下载按钮。","orchard");
        String[] names={"首页与标签","搜索与详情","底部导航","我的页面"};
        for(int i=0;i<names.length;i++){
            LinearLayout body=pageCard(names[i]);
            switch(i){
                case 0:body.addView(localOrchard,full());tabSettings(body);break;
                case 1:
                    filterToggle(body,"关闭「到底啦」提示","隐藏搜索引导页底部提示，默认保留。","search_end");
                    filterToggle(body,"关闭详情页精选标签","仅隐藏精选标签，保留详情和评论。","featured");break;
                case 2:
                    filterToggle(body,"关闭底部短剧入口","只隐藏底部导航中的短剧入口。","short_drama");
                    filterToggle(body,"关闭底部小游戏入口","只隐藏底部导航按钮，不关闭小游戏服务。","mini_games");
                    filterToggle(body,"关闭底部游戏入口","默认隐藏普通游戏入口，取消勾选即可保留。","games");break;
                default:
                    mineShortcuts(body);divider(body);
                    filterToggle(body,"关闭安全检测的重复图标","只隐藏重复图案，保留安全检测、结果、风险提示与处理入口。","mine_security_compact");break;
            }
        }
    }
    private void tabSettings(LinearLayout c){
        divider(c);functionHeader(c,"标签管理（实验）",null);boolean canReorder=MarketVersion.matchesKnownBuild(MarketVersion.installed(this));
        note(c,canReorder?"勾选关闭对应标签，长按手柄可拖动排序。":"勾选关闭对应标签。当前商店版本保留原生排序；不会清除已保存的顺序。");orderEditor(c,canReorder);
        functionHeader(c,"默认进入标签",null);note(c,"启动商店时优先打开选中的标签；标签已关闭或不在屏幕内时不跳转。");
        String[] options=new String[ConfigProvider.HOME_LABELS.length+1];options[0]="商店默认";
        System.arraycopy(ConfigProvider.HOME_LABELS,0,options,1,ConfigProvider.HOME_LABELS.length);
        final int[] selected={Math.min(options.length-1,Math.max(0,prefs.getInt("home_start",0)))};
        Button choose=button(options[selected[0]]+"  ▾",false,()->{});choose.setContentDescription("默认进入标签："+options[selected[0]]);
        choose.setOnClickListener(v->ModuleDialogs.choose(this,"默认进入标签",options,selected[0],null,(dialog,index)->{
            if(!choose.isEnabled()||index==selected[0])return;
            selected[0]=index;prefs.edit().putInt("home_start",index).apply();choose.setText(options[index]+"  ▾");choose.setContentDescription("默认进入标签："+options[index]);
        }));c.addView(choose,full());
    }
    private void toolSettings(){
        LinearLayout c=card();c.addView(text("快应用框架",19,INK,true));note(c,"卸载或恢复仅对主用户生效。");quickStatus=text("",15,ACCENT,true);c.addView(quickStatus);
        action(c,"刷新状态",false,this::refreshQuickStatus);divider(c);rootNotice=text("",14,ACCENT,true);rootNotice.setGravity(Gravity.CENTER_VERTICAL);rootNotice.setMinimumHeight(dp(48));selectable(rootNotice);rootNotice.setOnClickListener(v->openHome(HomeTarget.ROOT));c.addView(rootNotice,full());
        rootActions=column();c.addView(rootActions,full());action(rootActions,"卸载快应用框架",false,()->quickAction(false));action(rootActions,"恢复快应用框架",false,()->quickAction(true));
        c=card();row(c,"命令与恢复","卸载本应用不会自动恢复快应用框架。请保留恢复方法。");action(c,"查看命令与恢复方法",false,()->show(HELP));
    }
    private void aboutPage(){
        action(content,"‹ 返回设置",false,()->show(SETTINGS));
        content.addView(header("关于商店轻享","版本、开源信息与恢复指南。",false),full());
        LinearLayout c=card(!flat);LinearLayout identity=new LinearLayout(this);identity.setGravity(Gravity.CENTER_VERTICAL);ImageView icon=new ImageView(this);icon.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));identity.addView(icon,new LinearLayout.LayoutParams(dp(56),dp(56)));
        LinearLayout words=column();pad(words,14,0,0,0);words.addView(text("MarketLite",24,INK,true));words.addView(text("版本 "+appVersion()+"  ·  libxposed API 102",13,MUTED,false));identity.addView(words,share());c.addView(identity,full());
        TextView intro=text("小米应用商店的界面自定义模块。由 ChatGPT 编写，与用户共同实机测试；可用功能取决于商店版本。",14,MUTED,false);pad(intro,0,12,0,0);c.addView(intro);
        c=card();c.addView(text("项目与更新",17,INK,true));action(c,"检查更新",false,this::checkUpdates);divider(c);action(c,"打开 GitHub 项目",false,()->openUrl(PROJECT_URL));action(c,"问题反馈",false,this::feedbackGuide);action(c,"GitHub Releases",false,()->openUrl(GithubUpdates.RELEASES));action(c,"查看许可证（免费）",false,()->openUrl("https://www.gnu.org/licenses/gpl-3.0.html"));action(c,"查看参考项目",false,()->openUrl("https://github.com/callng/NewFuckMarketAds"));
        heading("卸载与恢复");c=card();row(c,"恢复商店界面","停用或卸载「商店轻享」，再强行停止并重新打开商店，可撤销模块展示过滤。已写回商店的功能开关不会随模块卸载而复原；请到商店的「功能设置」按需调回。");row(c,"快应用框架需单独恢复","请先恢复快应用框架，或使用恢复命令。卸载本应用既不会重新安装框架，也不会取消手机 Root。");action(c,"查看快应用恢复说明",false,()->show(HELP));
        c=card();row(c,"运行环境",Build.MODEL+"  ·  Android "+Build.VERSION.RELEASE);c.addView(text("模块作用域：仅小米应用商店",13,MUTED,false));
    }
    private void recoveryPage(){
        action(content,helpOrigin==ABOUT?"‹ 返回关于":"‹ 返回配置",false,()->show(helpOrigin));
        content.addView(header("快应用恢复指南","适用于系统预装的快应用框架。",false),full());
        LinearLayout c=card();row(c,"适用范围","仅对 Android 主用户 0 的系统预装快应用框架操作，包名 com.miui.hybrid；不删除系统分区。若本机没有该预装包，请勿强刷其他机型组件。");row(c,"卸载命令","点击卸载并确认后执行：");commandText(c,"su -c \""+RootCommands.Operation.UNINSTALL_QUICK.command+"\"");row(c,"恢复命令","点击恢复并确认后执行：");commandText(c,"su -c \""+RootCommands.Operation.RESTORE_QUICK.command+"\"");row(c,"本应用无法打开时","先在当前框架中停用「商店轻享」，再强行停止并重新打开商店。若快应用框架此前已卸载，可通过已授权的 ADB 检查并恢复：");commandText(c,"adb shell pm list packages -u --user 0 com.miui.hybrid\nadb shell cmd package install-existing --user 0 com.miui.hybrid");row(c,"恢复注意事项","若 ADB 提示权限不足，请在已授权的 Root 终端执行上方恢复命令。恢复要求官方系统仍包含原始组件；命令失败时保留错误信息，不尝试刷写分区。恢复后刷新状态。卸载本应用不会自动恢复快应用框架。");action(c,"GitHub 恢复文档",false,()->openUrl(PROJECT_URL+"/blob/main/docs/quick-app-recovery.md"));
        action(c,helpOrigin==ABOUT?"返回关于":"返回配置",true,()->show(helpOrigin));
    }
}

