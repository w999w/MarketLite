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
        String type,id,text="",desc;boolean click,opaque,row,frame,group,selected,visible=true,action,graphic;int width,height;N parent;List<N> kids=new ArrayList<>();
        N(String type,String id,N... kids){this.type=type;this.id=id==null?"":ID+id;frame=FRAME.equals(type);group=frame||LINE.equals(type)||kids.length>0;for(N n:kids)add(n);}
        void add(N n){kids.add(n);n.parent=this;}
    }
    static N node(String type,String id,N... kids){return new N(type,id,kids);}
    static N frame(N... ns){return node(FRAME,null,ns);}
    static N row(N... ns){N n=node(LINE,null,ns);n.row=true;return n;}
    static N title(String id,String s){N n=node(TEXT,id);n.text=s;return n;}
    static final AdaptiveLayout.Tree<N> T=new AdaptiveLayout.Tree<N>(){
        public String type(N n){return n.type;}public String id(N n){return n.id;}
        public boolean clickable(N n){return n.click;}public boolean actionable(N n){return n.click||n.action;}public N child(N n,int i){return n.kids.get(i);}public N parent(N n){return n.parent;}
        public int count(N n){if(n.opaque)throw new AssertionError("walked into opaque list/content: "+n.type);reads++;return n.kids.size();}
        public CharSequence title(N n){return n.text;}public CharSequence description(N n){return n.desc;}
        public boolean passive(N n){return !n.click&&!n.action&&n.desc==null;}public boolean spacing(N n){return n.height==0;}public boolean graphicText(N n){return n.graphic;}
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
    static final String[] HOME={"推荐","榜单","必备","0.01影音VIP","金米奖","看好片","分类","软件"};
    static final int[] LEFT={84,306,528,740,1123,1404,1687,1909},RIGHT={211,433,655,1040,1313,1594,1814,2036};
    static final AdaptiveLayout.HeaderState<N> STATE=new AdaptiveLayout.HeaderState<N>(){
        public boolean active(N v){return v.selected;}public boolean visible(N v){return v.visible;}public boolean occupies(N v){return v.visible;}
    };
    static class Header{
        N line=row(),pager,scope;N[] cells=new N[8],gaps=new N[7];
        Header(){this(false);}Header(boolean wrapped){
            for(int i=0;i<8;i++){
                if(i>0){N gap=node("android.view.View",null);gaps[i-1]=gap;gap.width=LEFT[i]-RIGHT[i-1];line.add(gap);}
                N n=title(null,HOME[i]);n.click=true;n.width=RIGHT[i]-LEFT[i];line.add(cells[i]=n);}
            cells[0].selected=true;pager=node(AdaptiveLayout.PAGER,"pager_tab_container",wrapped?frame(line):line);
            scope=node(FRAME,"sticky_header_wrapper",wrapped?frame(pager):pager);}
        void replace(int i,N n){n.width=cells[i].width;cells[i].parent=null;line.kids.set(i*2,n);n.parent=line;cells[i]=n;}
        AdaptiveLayout.Home<N> match(){return AdaptiveLayout.home(T,scope,new ArrayList<>());}
        List<N> hide(int mask){return match().hidden(STATE,mask);}
    }
    static void nativeGeometry(Header h,int mask,int selected){
        for(int i=0;i<8;i++)h.cells[i].selected=i==selected;
        List<N> hidden=h.hide(mask);int x=84,kept=0,gaps=0;boolean lastGap=false;
        for(N child:h.line.kids){if(hidden.contains(child))continue;
            if(child.click){int index=Arrays.asList(h.cells).indexOf(child);check(index==selected||(mask&(1<<index))==0,"only requested unselected channels disappear");
                check(kept==0?!lastGap:lastGap,"exactly one real spacer between hit targets");
                if((mask&~(1<<selected))==0)check(x==LEFT[index]&&x+child.width==RIGHT[index],"off restores exact native hit/indicator edges "+index);
                kept++;lastGap=false;
            }else{check(!lastGap&&kept>0,"no leading or doubled spacers");gaps++;lastGap=true;}
            x+=child.width;
        }
        check(!lastGap&&gaps==kept-1&&kept==8-Integer.bitCount(mask&~(1<<selected)),"no trailing hole; current item preserved");
        check(x+84<=2120&&((mask&~(1<<selected))!=0||x+84==2120),"original 2120px scroll extent restored");
    }
    static void home(){
        Header h=new Header(true);check(h.match()!=null&&h.match().row==h.line&&h.match().cells.size()==8,"qualified nested native strip");
        check(AdaptiveLayout.headerOwner(T,h.cells[3],false)==h.scope,"find existing or programmatic pager's stable owner");
        for(int i=0;i<8;i++)check(h.match().cells.get(i).index==i,"role from ordered native title "+i);
        for(int mask=0;mask<256;mask++)nativeGeometry(h,mask,mask%8);
        h=new Header();List<N> want=h.hide(60);for(int i=0;i<8;i++)check(want.contains(h.cells[i])==(i>=2&&i<=5),"four named regressions "+i);
        // The adapter can supply styled text, separate price/title, a description, or an owned role icon.
        N a=title(null,"0.01"),b=title(null,"影音VIP"),group=frame(a,frame(b));group.click=true;h.replace(3,frame(group));
        check(h.match().cells.get(3).index==3&&h.hide(60).contains(h.cells[3]),"separate native price / VIP title, hide exclusive slot wrapper");
        N glyph=node(IMAGE,null);glyph.click=true;glyph.desc="影音VIP";h.replace(3,glyph);
        check(h.hide(60).contains(glyph),"icon accessibility role inside header");glyph.desc=null;glyph.id=ID+"home_tab_video_vip_icon";
        check(h.hide(60).contains(glyph),"owned explicit VIP role survives new copy");glyph.id="foreign:id/home_tab_video_vip_icon";
        check(!h.hide(60).contains(glyph)&&h.hide(60).contains(h.cells[2])&&h.hide(60).contains(h.cells[5]),"unidentified image kept; never infer 4th by position or width");
        h.cells[4].text="全新频道";check(!h.hide(60).contains(h.cells[4])&&h.hide(60).contains(h.cells[5]),"copy rebound to unknown, restore only that view");
        h.cells[4].id=ID+"home_tab_jinmi_award_title";h.cells[4].desc="金米奖";check(!h.hide(60).contains(h.cells[4])&&h.hide(60).contains(h.cells[5]),"stale owned ID and accessibility copy cannot override a new human title");
        h.cells[4].id="";h.cells[4].desc=null;
        h.cells[4].text="必备";check(!h.hide(60).contains(h.cells[2])&&!h.hide(60).contains(h.cells[4])&&h.hide(60).contains(h.cells[5]),"duplicate roles preserved locally");
        h=new Header();group=frame(title(null,"必备"),title(null,"看好片"));group.click=true;h.replace(2,group);
        check(!h.hide(60).contains(group)&&h.hide(60).contains(h.cells[4]),"conflicting title roles don't suppress independent witnesses");
        group.kids.get(1).text="优选直播";check(!h.hide(60).contains(group)&&h.hide(60).contains(h.cells[4]),"one familiar word in a new multipart channel is not the whole title");
        N safety=title("security_status","金米奖");safety.click=true;h.replace(4,safety);check(!h.hide(60).contains(safety),"protected control is never a channel target");
        h.cells[0].selected=false;check(h.hide(255).isEmpty(),"no native selection: fail open");h.cells[3].selected=true;
        check(!h.hide(60).contains(h.cells[3])&&h.hide(60).contains(h.cells[5]),"swipe to filtered page: keep its current bound view");
        h.cells[0].text="首页新文案";h.cells[1].text="今日";check(h.hide(60).contains(h.cells[5]),"changed Recommend & Rank do not disable others");
        h.scope.id=ID+"detail_pager_tab_bg_layout";check(h.match()==null,"detail pager cannot nominate a home strip");h.scope.id="another:id/sticky_header_wrapper";
        check(h.match()==null,"foreign sticky id");h=new Header();h.pager.id="other:id/pager_tab_container";check(h.match()==null,"foreign pager id");
        h=new Header();h.pager.add(frame());check(h.match()==null,"no unrelated page-content branches");h=new Header();h.scope.add(node(AdaptiveLayout.PAGER,"pager_tab_container",row()));check(h.match()==null,"ambiguous second pager");
        h=new Header();h.gaps[0].height=20;check(h.match()==null,"visible unlabeled graphic is not a zero-height spacer");h.gaps[0].height=0;h.gaps[0].desc="安全检测";
        check(h.match()==null,"accessible control is not a blank divider");h=new Header();h.cells[4].visible=false;check(!h.hide(60).contains(h.cells[4]),"already host-hidden tab never owned");
        want=h.hide(60);int visibleGaps=0;for(N gap:h.gaps)if(!want.contains(gap))visibleGaps++;check(visibleGaps==3,"no phantom gap beside an already host-GONE native slot");
        h.scope.kids.clear();check(h.match()==null,"resume before programmatic population");h.scope.add(h.pager);check(h.match()!=null,"bounded rediscovery sees late pager");
    }
    static void iconModel(){
        Header h=new Header();N icon=h.cells[3];icon.text="\ufffc";List<N> buttons=Arrays.asList(h.cells);List<CharSequence> titles=new ArrayList<>(Arrays.asList(HOME));
        AdaptiveLayout.Home<N> home=h.match();check(home.needsModelTitles()&&!home.hidden(STATE,60).contains(icon),"fully opaque 4th channel never guessed from adjacent roles");
        home.modelTitles(buttons,titles);check(home.hidden(STATE,60).contains(icon),"opaque slot IDENTITY and its own live adapter title prove VIP");
        home=h.match();List<N> swapped=new ArrayList<>(buttons);java.util.Collections.swap(swapped,2,3);home.modelTitles(swapped,titles);
        check(!home.hidden(STATE,60).contains(icon),"adapter order alone is not identity");home.modelTitles(buttons,titles.subList(0,7));check(!home.hidden(STATE,60).contains(icon),"rebound count must agree");
        titles.set(0,"软件");home.modelTitles(buttons,titles);check(!home.hidden(STATE,60).contains(icon),"changed/stale adapter disagreement");
        titles.set(0,"推荐");for(int i=1;i<8;i++)if(i!=3)titles.set(i,null);home.modelTitles(buttons,titles);check(!home.hidden(STATE,60).contains(icon),"one coincidental agreement is not a model proof");
        titles=new ArrayList<>(Arrays.asList(HOME));icon.text="其他活动";home=h.match();home.modelTitles(buttons,titles);check(!home.hidden(STATE,60).contains(icon),"do not override actual unknown human copy with a stale title");
        icon.text="rendered image span";icon.graphic=true;home=h.match();home.modelTitles(buttons,titles);check(home.hidden(STATE,60).contains(icon),"full replacement span plus bound model, never pixel width");
        titles.set(0,"全新首页");home.modelTitles(buttons,titles);check(!home.hidden(STATE,60).contains(icon),"conflicting unknown model title invalidates only inference, not native titles");
        icon.text="必备";home=h.match();check(home.needsModelTitles()&&!home.hidden(STATE,60).contains(icon),"backing string fully painted by a graphic is not a visible channel title");
    }
    static void launch(){
        Header h=new Header();AdaptiveLayout.Home<N> model=h.match();
        check(model.launchButton(T,STATE,3,0)==h.cells[2],"unique clickable native start button from selected 推荐");
        check(model.launchButton(T,STATE,1,0)==null,"never click the already active destination");
        check(model.launchButton(T,STATE,3,4)==null,"hidden requested start cannot be clicked");
        h.cells[0].selected=false;h.cells[1].selected=true;check(h.match().launchButton(T,STATE,3,0)==null,"returning to a manually/restored tab does not redirect");
        h.cells[0].selected=true;check(h.match().launchButton(T,STATE,3,0)==null,"ambiguous active state does not navigate");h.cells[1].selected=false;
        h.cells[6].text="必备";check(h.match().launchButton(T,STATE,3,0)==null,"duplicate target cannot be auto-clicked");h.cells[6].text="分类";
        h.cells[2].visible=false;check(h.match().launchButton(T,STATE,3,0)==null,"host-hidden/disabled button cannot be auto-clicked");h.cells[2].visible=true;
        N link=frame(title(null,"必备"));link.click=true;h.replace(2,link);check(h.match().launchButton(T,STATE,3,0)==null,"a generic clickable group/promo is not a startup navigation target");
        AdaptiveLayout.HomeLaunch gate=new AdaptiveLayout.HomeLaunch(3,100);check(gate.open(3,300)&&gate.claim(3,302)&&!gate.claim(3,303),"not repeated across rebind/resume");
        gate=new AdaptiveLayout.HomeLaunch(3,100);check(!gate.open(0,105)&&!gate.claim(3,106),"cancellation before the queued click is final");
        gate=new AdaptiveLayout.HomeLaunch(3,100);check(!gate.claim(3,6100),"never redirect late in a live session");
    }
    static class Orchard{
        N icon=node(IMAGE,"entrance_icon"),gif=node(IMAGE,"entrance_gif"),lottie=node(IMAGE,"entrance_lottie"),
                entrance=node(AdaptiveLayout.ENTRANCE,"entrance",icon,frame(gif,lottie)),
                search=node(AdaptiveLayout.MARKET+".widget.MainSearchView","search_view"),download=node(AdaptiveLayout.MARKET+".widget.DownloadWithCheckin","download_with_checkin"),
                mark=node(IMAGE,"orchard_tag_img"),holder,bar,scope;
        Orchard(boolean wrappers){search.opaque=download.opaque=true;holder=wrappers?frame(frame(entrance)):entrance;
            bar=node("android.widget.RelativeLayout","main_search_with_download",holder,wrappers?frame(search):search,download,mark);
            scope=node(AdaptiveLayout.SEARCH_HOST,"search_view_container",wrappers?frame(bar):bar);}
        N settings,elder;
        void standard(){bar.kids.remove(mark);lottie.type=AdaptiveLayout.MARKET+".ui.SafeLottieAnimationView";
            settings=node(IMAGE,"setting_icon");settings.click=true;
            elder=node(AdaptiveLayout.MARKET+".widget.ElderDownloadView","elder_download_view_with_text");elder.opaque=true;
            bar.add(settings);bar.add(elder);}
        // Xiaomi 14 Pro, 4.131.10/40008800: exact native child order; the clickable entrance owns all media.
        void device(){standard();entrance.click=true;bar.kids.clear();for(N v:Arrays.asList(download,settings,elder,holder,search))bar.add(v);}
        N target(){return AdaptiveLayout.orchard(T,scope,new ArrayList<>()); }
        String stage(){AdaptiveLayout.Trace trace=new AdaptiveLayout.Trace();AdaptiveLayout.orchard(T,scope,new ArrayList<>(),trace);return trace.stage;}
    }
    static void orchard(){
        Orchard o=new Orchard(false);check(o.target()==o.entrance,"native local layers and orchard tag; no search/download descent");
        o=new Orchard(true);check(o.target()==o.holder,"collapse only exclusive sleeve; no empty fixed-width placeholder");
        check(AdaptiveLayout.headerOwner(T,o.entrance,true)==o.scope,"programmatic orchard anchor");
        o.mark.type=FRAME;o.mark.group=true;o.mark.id=ID+"orchard_water_button_layout";check(o.target()==o.holder,"alternate same-group watering proof");
        o.bar.kids.remove(o.mark);o.scope.add(o.mark);check(o.target()==o.holder,"marker beside the search-with-download group still inside same store header");
        o.mark.id="other:id/orchard_water_button_layout";check(o.target()==null,"foreign activity marker");
        o=new Orchard(false);o.bar.kids.remove(o.mark);N fake=title(null,"种果树");o.bar.add(fake);check(o.target()==null,"word or generic animated entrance without orchard proof is not an orchard");
        o=new Orchard(false);o.entrance.add(title("security_status","安全检测"));check(o.target()==null,"new sensitive action/label within would-be hidden branch");
        o=new Orchard(false);o.search.type="other.MainSearchView";check(o.target()==null,"both exact independent sibling classes required");
        o=new Orchard(false);o.download.id="other:id/download_with_checkin";check(o.target()==null,"foreign download anchor");
        o=new Orchard(false);o.icon.id="android:id/entrance_icon";check(o.target()==null,"foreign rendering layer");o=new Orchard(false);o.gif.id=ID+"ordinary_gif";check(o.target()==null,"changed layout is not the dedicated entrance");
        o=new Orchard(false);o.entrance.type=AdaptiveLayout.MARKET+".widget.SecurityEntranceView";check(o.target()==null,"different store business not hidden even with orchard marker nearby");
        o=new Orchard(false);o.bar.kids.remove(o.entrance);check(o.target()==null,"not yet bound at resume");o.bar.add(o.entrance);check(o.target()==o.entrance,"late-created or replaced entrance");
        o.bar.add(node(AdaptiveLayout.ENTRANCE,"entrance"));check(o.target()==null,"two alternative entrances are ambiguous");
        o=new Orchard(false);check(o.stage().equals("matched: explicit orchard"),"explicit orchard reported as distinct from a campaign");
        o.device();check(o.target()==o.entrance&&o.stage().equals("matched: standard home activity slot"),"40008800: exact order, clickable entrance + dedicated media; no orchard resource needed");
        check(o.target().parent==o.bar&&o.target()!=o.search&&o.target()!=o.download&&o.target()!=o.settings&&o.target()!=o.elder,"only the dedicated branch, never the bar or its four independent controls");
        o=new Orchard(true);o.standard();check(o.target()==o.holder,"independent passive sleeves around the verified home media slot");
        o.bar.kids.remove(o.elder);Orchard other=new Orchard(false);frame(o.scope,other.scope);check(o.target()==null&&o.stage().equals("pending: standard home peers"),"another preloaded page cannot donate its orchard proof");
        o.bar.add(o.elder);o.elder.type="foreign.ElderDownloadView";check(o.target()==null,"foreign elder class not proof");
        o=new Orchard(false);o.standard();o.settings.id="other:id/setting_icon";check(o.target()==null,"foreign settings resource");
        o=new Orchard(false);o.standard();o.bar.add(node(IMAGE,"setting_icon"));check(o.target()==null,"ambiguous settings peer");
        o=new Orchard(false);o.standard();o.bar.kids.remove(o.elder);o.bar.add(frame(o.elder,title(null,"设置")));check(o.target()==null,"control in independent business branch is not a sibling");
        o=new Orchard(false);o.standard();o.lottie.type=IMAGE;check(o.target()==null&&o.stage().equals("pending: standard home media"),"ordinary second icon is not the native home animation");
        o=new Orchard(false);o.standard();o.gif.parent.kids.remove(o.lottie);o.entrance.add(o.lottie);check(o.target()==null,"both animation layers must belong to one frame");
        o=new Orchard(false);o.standard();o.entrance.add(title("security_status","安全"));check(o.target()==null,"unchanged when a sensitive child is added to campaign media");
        o=new Orchard(false);o.device();N animation=o.gif.parent;java.util.Collections.reverse(o.bar.kids);java.util.Collections.reverse(o.entrance.kids);java.util.Collections.reverse(animation.kids);
        check(o.target()==o.entrance,"all three peer orders reversed; roles are not child indices");
        animation.kids.clear();animation.add(frame(o.lottie));animation.add(frame(frame(o.gif)));o.entrance.kids.clear();o.entrance.add(frame(frame(o.icon),frame(animation)));
        o.icon.desc="活动入口";check(o.target()==o.entrance,"nested neutral media wrappers, caption but no extra action");
        o.lottie.action=true;check(o.target()==null&&o.stage().equals("pending: interactive media child"),"long-click/focus inside media is a separate control");
        o=new Orchard(false);o.bar.kids.remove(o.mark);o.bar.add(frame(o.mark,title(null,"其他活动")));check(o.target()==null,"no orchard proof borrowed from a separate business branch");
        o=new Orchard(false);o.bar.kids.remove(o.search);o.bar.add(frame(o.search,title(null,"其他控件")));check(o.target()==null,"even an explicit marker cannot turn an unrelated nested search into a peer");
        o=new Orchard(false);o.device();animation=o.gif.parent;animation.kids.remove(o.lottie);List<N> watched=new ArrayList<>();
        check(AdaptiveLayout.orchard(T,o.scope,watched)==null&&watched.contains(animation),"incomplete animation stays native and its local parent remains watched");
        animation.add(o.lottie);check(o.target()==o.entrance,"late Lottie completes the exact originally incomplete entrance");
        N staging=frame();for(int i=0;i<25;i++)staging.add(frame());o.entrance.add(staging);watched.clear();
        check(AdaptiveLayout.orchard(T,o.scope,watched)==null&&watched.contains(staging),"over-budget child retained only as observer for a later bounded replacement");
        o.entrance.kids.remove(staging);check(o.target()==o.entrance,"unknown media shape replaced by dedicated media");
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
    public static void main(String[] args){bottom();search();mine();home();iconModel();launch();orchard();geometry();System.out.println("AdaptiveLayout: "+checks+" checks passed");}
}
