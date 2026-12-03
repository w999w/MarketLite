package io.github.marketlite;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Offline widget fixtures. No Android framework, host classes, device or module manager required. */
public final class AdaptiveLayoutTest {
    static final String ID="com.xiaomi.market:id/", FRAME="android.widget.FrameLayout", LINE="android.widget.LinearLayout";
    static final String HOST="com.xiaomi.market.widget.BottomTabLayoutMiux4", OVER="miuix.navigation.OverlayView";
    static final String TEXT="android.widget.TextView",IMAGE="android.widget.ImageView";
    static int checks,reads;
    static class N {
        String type,id,text="";boolean click,opaque,row,frame,group;N parent;List<N> kids=new ArrayList<>();
        N(String type,String id,N... kids){this.type=type;this.id=id==null?"":ID+id;frame=FRAME.equals(type);group=frame||LINE.equals(type)||kids.length>0;for(N n:kids)add(n);}
        void add(N n){kids.add(n);n.parent=this;}
    }
    static N node(String type,String id,N... kids){return new N(type,id,kids);}
    static N frame(N... ns){return node(FRAME,null,ns);}
    static N row(N... ns){N n=node(LINE,null,ns);n.row=true;return n;}
    static N title(String id,String s){N n=node(TEXT,id);n.text=s;return n;}
    static final AdaptiveLayout.Tree<N> T=new AdaptiveLayout.Tree<N>(){
        public String type(N n){return n.type;}public String id(N n){return n.id;}
        public boolean clickable(N n){return n.click;}public N child(N n,int i){return n.kids.get(i);}public N parent(N n){return n.parent;}
        public int count(N n){if(n.opaque)throw new AssertionError("walked into opaque list/content: "+n.type);reads++;return n.kids.size();}
        public CharSequence title(N n){return n.text;}
        public boolean is(N n,AdaptiveLayout.Role r){switch(r){case FRAME:return n.frame;case ROW:return n.row;case GROUP:return n.group;
            case TEXT:return TEXT.equals(n.type);case IMAGE:return IMAGE.equals(n.type);case EDIT:return AdaptiveLayout.INPUT.equals(n.type);default:return false;}}
    };
    static void check(boolean yes,String caseName){if(!yes)throw new AssertionError(caseName);checks++;}
    static N item(String label,boolean wrapped){
        N icon=node(IMAGE,wrapped?"navigation_item_icon":"navigation_icon"),name=title(wrapped?"navigation_item_title":"navigation_title",label);
        N btn=wrapped?frame(frame(name),node("android.view.View",null),frame(icon)):node(LINE,null,icon,name);
        btn.click=true;return wrapped?frame(btn):btn;
    }
    static class Fixture {
        N nav,plate,host,base,line,overlay;N[] slots;
        Fixture(boolean wrapped,String... labels){
            slots=new N[labels.length];for(int i=0;i<slots.length;i++)slots[i]=item(labels[i],wrapped);
            line=row(slots);overlay=node(OVER,null);
            plate=wrapped?frame(frame(overlay),frame(line)):frame(line,overlay);
            nav=node(AdaptiveLayout.NAV,"tab_container",wrapped?frame(plate):plate);
            host=node(wrapped?"com.xiaomi.market.widget.BottomTabLayoutMiuix4":HOST,"tab_container",wrapped?frame(nav):nav);
            base=node(FRAME,"tab_container_layout",wrapped?frame(host):host);
        }
        AdaptiveLayout.Bar<N> match(){return AdaptiveLayout.bottom(T,nav);}
    }
    static Fixture bar(){return new Fixture(false,"首页","短剧","游戏","小游戏","我的");}
    static void bottom(){
        discovery();Fixture f=bar();AdaptiveLayout.Bar<N> b=f.match();check(b!=null&&b.row==f.line&&b.frame==f.plate&&b.overlay==f.overlay,"native five");
        check(b.tabs.get(0).slot==f.slots[0]&&b.tabs.get(4).button==f.slots[4],"original clickable widgets retained");
        f=new Fixture(true,"我的","小游戏中心","主页","短剧场","游戏中心");b=f.match();check(b!=null&&b.sleeves.size()==2,"decoration sleeves and order");
        int[] expected={4,3,0,1,2};for(int i=0;i<expected.length;i++)check(b.tabs.get(i).index==expected[i]&&b.tabs.get(i).button==f.slots[i].kids.get(0),"unique renamed anchor "+i);
        check(new Fixture(false,"我的","首页").match()!=null&&new Fixture(false,"游戏","我的","首页").match()!=null,"known subsets");
        AdaptiveLayout.Bar<N> extra=new Fixture(false,"推荐","我的","首页").match();check(extra!=null&&extra.tabs.get(0).index==-1,"unknown native destination is not a filter target");
        check(new Fixture(false,"新页","我的","新页","首页").match()==null,"duplicate unknown labels");
        Fixture changed=new Fixture(false,"首页","短剧","游戏","服务","小游戏","更新","我的");changed.host.type="com.xiaomi.market.shell.MainBottomTabs";
        changed.host.id=ID+"destinations_strip";changed.nav.type="miuix.newui.BottomNavigationBar";changed.overlay.type="com.xiaomi.market.widget.ActiveTabIndicator";
        for(N slot:changed.slots){slot.kids.get(0).id=ID+"destination_image";slot.kids.get(1).id=ID+"destination_caption";}
        AdaptiveLayout.Bar<N> seven=changed.match();check(seven!=null&&seven.tabs.size()==7&&seven.tabs.get(3).index==-1&&seven.tabs.get(5).index==-1,"seven destinations with renamed native roles");
        check(AdaptiveLayout.navigatorIn(T,changed.host)==changed.nav,"discover renamed navigation family");
        for(N slot:changed.slots){slot.kids.get(0).id=ID+"glyph_v2";slot.kids.get(1).id=ID+"caption_v2";}
        check(changed.match()!=null,"uniform qualified roles independent of ID spelling");
        changed.slots[1].kids.get(0).id=ID+"unrelated";check(changed.match()==null,"mixed arbitrary resource roles");
        check(new Fixture(false,"首页","短剧","游戏","小游戏","甲","乙","丙","我的").match()==null,"bounded native destinations");
        check(new Fixture(false,"个人中心","首页","我的").match()==null,"duplicate after normalization");
        check(new Fixture(false,"游戏","短剧","我的").match()==null,"missing home");
        f=bar();f.host.type="foreign.widget.BottomTabLayoutMiux4";check(f.match()==null,"foreign host");
        f=bar();f.nav.type="some.BottomNavigator";check(f.match()==null,"foreign navigator");
        f=bar();f.host.id="other:id/tab_container";f.base.id="other:id/tab_container_layout";check(f.match()==null,"foreign host IDs");
        f=bar();f.slots[3].kids.get(0).id="android:id/navigation_icon";check(f.match()==null,"foreign icon");
        f=bar();f.slots[3].kids.get(1).id="thirdparty:id/navigation_title";check(f.match()==null,"foreign title");
        f=bar();f.slots[2].add(title("navigation_title","游戏"));check(f.match()==null,"duplicate title within slot");
        f=bar();f.plate.add(node(OVER,null));check(f.match()==null,"ambiguous glass");
        f=bar();f.plate.kids.remove(f.overlay);check(f.match()==null,"missing selection overlay");
        f=bar();f.slots[1].click=false;check(f.match()==null,"not a button");
        f=bar();f.slots[1].kids.get(0).click=true;check(f.match()==null,"conflicting nested action");
        f=bar();N app=title("app_name","短剧");app.click=true;f.plate.add(app);check(f.match()==null,"unrelated clickable sibling not a decoration");
        f=bar();N badge=title("navigation_badge","1");f.slots[4].add(badge);check(f.match()!=null,"native non-action badge");
        f=bar();N list=node("androidx.recyclerview.widget.RecyclerView",null);list.opaque=true;f.nav.add(list);check(f.match()==null,"never inspect app lists");
        f=bar();for(int i=0;i<25;i++)f.nav.add(frame());reads=0;check(f.match()==null&&reads<=1,"reject over-wide layout before traversal");
        f=bar();N deep=f.slots[0];for(int i=0;i<AdaptiveLayout.MAX_DEPTH+1;i++){N wrap=frame();deep.add(wrap);deep=wrap;}check(f.match()==null,"depth budget");
        f=bar();for(int i=0;i<8;i++){N group=frame();f.nav.add(group);for(int j=0;j<12;j++)group.add(frame());}reads=0;check(f.match()==null&&reads<=AdaptiveLayout.MAX_NODES,"node budget");
        f=bar();b=f.match();AdaptiveLayout.Tab<N> tab=b.tabs.get(0);check(AdaptiveLayout.liveBottomTab(T,tab),"live cached witness");
        tab.title.text="我的";check(!AdaptiveLayout.liveBottomTab(T,tab),"rebound label");tab.title.text="首页";tab.icon.parent=null;check(!AdaptiveLayout.liveBottomTab(T,tab),"detached icon");
        tab.icon.parent=tab.button;tab.icon.id="other:id/navigation_icon";check(!AdaptiveLayout.liveBottomTab(T,tab),"reused icon ID");
    }
    static void discovery(){
        Fixture f=bar();f.nav.opaque=true;reads=0;
        check(AdaptiveLayout.navigatorIn(T,f.base)==f.nav&&reads<=2,"resume locates navigator without touching unbound or recycled contents");
        check(AdaptiveLayout.navigatorIn(T,f.host)==f.nav&&AdaptiveLayout.navigatorIn(T,f.nav)==f.nav,"exact inner fallback anchors");
        N shell=node(FRAME,"tab_container_layout");check(AdaptiveLayout.navigatorIn(T,shell)==null,"asynchronous empty shell");
        shell.add(f.host);check(AdaptiveLayout.navigatorIn(T,shell)==f.nav,"late inflation found");
        Fixture next=bar();shell.kids.clear();shell.add(next.host);check(AdaptiveLayout.navigatorIn(T,shell)==next.nav,"only the newly attached hierarchy");
        shell.add(f.host);check(AdaptiveLayout.navigatorIn(T,shell)==null,"ambiguous duplicate navigators skipped");
        shell.id="foreign:id/tab_container_layout";check(AdaptiveLayout.navigatorIn(T,shell)==null,"qualified store resources only");
        N list=node("androidx.recyclerview.widget.RecyclerView","tab_container_layout");list.group=true;list.opaque=true;
        check(AdaptiveLayout.navigatorIn(T,list)==null,"no app-list traversal during discovery");
        f=bar();f.plate.click=true;f.overlay.type="miuix.bottomnavigation.widget.OverlayView";
        check(f.match()!=null,"native clickable plate and MIUIX-owned overlay role");f.overlay.type="other.OverlayView";check(f.match()==null,"foreign overlay");
        AdaptiveLayout.Trace trace=new AdaptiveLayout.Trace();AdaptiveLayout.bottom(T,f.nav,trace);check("selection overlay".equals(trace.stage),"sanitized failure stage");
        int[] nativeX={11,254,497,740,983},nativeW={278,278,278,278,278}; // 4.131.10/40008800, 1440px device, native plate [84,1356].
        for(int mask=2;mask<=14;mask+=2){AdaptiveLayout.Pack p=AdaptiveLayout.pack(1272,nativeX,nativeW,mask,28);
            check(p!=null&&p.width+2*p.left==1272,"real 35px native overlap accepted mask "+mask);
            int right=-1;for(int i=0;i<5;i++)if((mask&(1<<i))==0){if(right>=0)check(p.x[i]-right==p.gap&&p.gap>0,"output hit zones do not overlap");right=p.x[i]+nativeW[i];}
        }
        check(AdaptiveLayout.pack(954,new int[]{8,191,373,555,737},new int[]{208,208,209,208,209},14,21)!=null,"scaled native negative margins");
        check(AdaptiveLayout.pack(600,new int[]{0,82,240,340},new int[]{100,100,100,100},2,8)==null,"irregular center strides");
        check(AdaptiveLayout.pack(600,new int[]{0,15,30,45},new int[]{100,100,100,100},2,8)==null,"nonadjacent overlaps");
        check(AdaptiveLayout.pack(600,new int[]{0,30,200},new int[]{120,60,100},2,8)==null,"nested same-center slots");
        check(AdaptiveLayout.inLowerBand(3200,2860,190,true)&&!AdaptiveLayout.inLowerBand(3200,260,190,true)&&!AdaptiveLayout.inLowerBand(3200,0,3000,true),"bottom bar, not ordinary content");
        N page=frame(),scroll=node("androidx.recyclerview.widget.RecyclerView",null);scroll.group=true;scroll.opaque=true;
        f=bar();f.base.id=ID+"bottom_destination_panel";page.add(scroll);page.add(f.base);
        check(AdaptiveLayout.lowerScope(T,page,(v,bar)->true)==f.base,"semantic scope discovery skips app lists");
        check(AdaptiveLayout.lowerScope(T,page,(v,bar)->!bar)==null,"wrong region");
    }
    static void search(){
        N input=node(AdaptiveLayout.INPUT,null);input.id="android:id/input";
        N box=node(FRAME,"search_shadow_content",frame(input)),panel=node("com.xiaomi.market.ui.ActionBarSearchViewH5","search_panel",frame(box));
        check(AdaptiveLayout.searchInput(T,input),"H5 editable hint");panel.type="com.xiaomi.market.ui.ActionBarSearchViewNative";check(AdaptiveLayout.searchInput(T,input),"native editable hint");
        input.id="other:id/input";check(!AdaptiveLayout.searchInput(T,input),"foreign input");input.id="android:id/input";
        panel.id="other:id/search_panel";check(!AdaptiveLayout.searchInput(T,input),"foreign panel");panel.id=ID+"search_panel";
        box.id=ID+"login_container";check(!AdaptiveLayout.searchInput(T,input),"ordinary editor");box.id=ID+"search_container";
        panel.type="some.app.ActionBarSearchViewH5";check(!AdaptiveLayout.searchInput(T,input),"foreign panel class");
        check(!AdaptiveLayout.searchInput(T,title("search_text_switcher_one","搜索")),"home carousel belongs to CompatiblePresentation");
    }
    static void mine(){
        N list=node("miuix.recyclerview.widget.RecyclerView","recycler_view");list.group=true;list.opaque=true;
        N loading=node(FRAME,"empty_loading_view");loading.opaque=true;N feed=frame(frame(loading),list);
        check(AdaptiveLayout.mineFeed(T,feed,AdaptiveLayout.FEED),"verified separate recommendation fragment root");
        feed.id=ID+"mine_ad_container";check(AdaptiveLayout.mineFeed(T,feed,AdaptiveLayout.FEED),"explicit mine container");
        check(!AdaptiveLayout.mineFeed(T,feed,"another.Fragment"),"only the recommendation lifecycle");
        feed.id="other:id/mine_ad_container";check(!AdaptiveLayout.mineFeed(T,feed,AdaptiveLayout.FEED),"same ID name in other package");feed.id="";
        list.id=ID+"installed_apps";check(!AdaptiveLayout.mineFeed(T,feed,AdaptiveLayout.FEED),"installed-app list untouched");list.id=ID+"recycler_view";
        feed.add(title("app_name","推荐"));check(!AdaptiveLayout.mineFeed(T,feed,AdaptiveLayout.FEED),"unknown sibling retained");
    }
    static void home(){
        N a=title(null,"榜单"),b=title(null,"推荐"),c=title(null,"影音VIP");a.click=b.click=c.click=true;
        N row=row(frame(a),node("android.view.View",null),b,c),pager=node(AdaptiveLayout.PAGER,"pager_tab_container",frame(row));
        N sticky=node(FRAME,"sticky_header_wrapper",frame(pager));List<AdaptiveLayout.Tab<N>> tabs=AdaptiveLayout.home(T,pager);
        check(tabs!=null&&tabs.size()==3&&tabs.get(0).index==1&&tabs.get(2).index==3,"ordered actual home strip, delimiter and wrapper");
        c.text="普通应用";check(AdaptiveLayout.home(T,pager)==null,"no text guess for ordinary home content");c.text="推荐";check(AdaptiveLayout.home(T,pager)==null,"duplicate home title");c.text="必备";
        sticky.id=ID+"detail_pager_tab_bg_layout";check(AdaptiveLayout.home(T,pager)==null,"detail pager is not a home header");sticky.id=ID+"sticky_header_wrapper";
        pager.add(frame());check(AdaptiveLayout.home(T,pager)==null,"page-content branches cannot be home tabs");pager.kids.remove(1);
        pager.id="other:id/pager_tab_container";check(AdaptiveLayout.home(T,pager)==null,"foreign pager id");
    }
    static void geometry(){
        int[] x={0,288,576,864,1152},w={288,288,288,288,288};
        for(int mask=2;mask<=14;mask+=2){AdaptiveLayout.Pack p=AdaptiveLayout.pack(1440,x,w,mask,28);check(p!=null,"1440 layout mask "+mask);
            int count=5-Integer.bitCount(mask);check(p.width==count*288+(count-1)*28+2*28&&2*p.left+p.width==1440,"center and native plate size");
            int end=-1;for(int i=0;i<5;i++)if((mask&(1<<i))==0){if(end>=0)check(p.x[i]-end==p.gap,"gap between real hit targets");end=p.x[i]+w[i];}
        }
        check(Arrays.equals(x,new int[]{0,288,576,864,1152}),"host coordinate inputs never mutated");
        AdaptiveLayout.Pack rtl=AdaptiveLayout.pack(400,new int[]{300,200,100,0},new int[]{100,100,100,100},6,8);
        check(rtl!=null&&rtl.x[0]>rtl.x[3]&&rtl.x[0]-rtl.x[3]==108,"RTL/host order preserved");
        check(AdaptiveLayout.pack(1440,x,w,0,28)==null,"five enabled: no geometry ownership");
        check(AdaptiveLayout.pack(1440,x,w,30,28)==null,"never keep only one destination");
        check(AdaptiveLayout.pack(400,new int[]{0,100,150},new int[]{100,100,100},2,8)==null,"overlapping original hit zones");
        check(AdaptiveLayout.pack(400,new int[]{0,100,200},new int[]{100,0,100},2,8)==null,"wait for measurement");
        check(AdaptiveLayout.pack(400,new int[]{0,100,370},new int[]{100,100,100},2,8)==null,"unknown original bounds");
    }
    public static void main(String[] args){bottom();search();mine();home();geometry();System.out.println("AdaptiveLayout: "+checks+" checks passed");}
}
