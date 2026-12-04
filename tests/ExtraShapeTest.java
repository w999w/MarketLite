package io.github.marketlite;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Pure JVM (no hidden Android methods, network, storage or device). Exercises the production selectors and leases. */
public final class ExtraShapeTest {
    private static int checks;
    private static void check(boolean ok, String why) { if(!ok) throw new AssertionError(why); checks++; }
    public static class Signatures {
        public void bind(List<?> list, boolean more) { }
        public static void staticBind(List<?> list, boolean more) { }
        public native void nativeBind(List<?> list, boolean more);
        public Boolean boxed() { return true; }
    }
    private static class Child extends Signatures { }
    private static void signatures() {
        check(ExtraShape.declared(Signatures.class,"bind",void.class,List.class,boolean.class)!=null,"exact display declaration");
        check(ExtraShape.declared(Signatures.class,"bind",int.class,List.class,boolean.class)==null,"changed return");
        check(ExtraShape.declared(Signatures.class,"bind",void.class,ArrayList.class,boolean.class)==null,"no assignability widening");
        check(ExtraShape.declared(Signatures.class,"bind",void.class,List.class,Boolean.class)==null,"no boxed arguments");
        check(ExtraShape.declared(Signatures.class,"staticBind",void.class,List.class,boolean.class)==null,"no static");
        check(ExtraShape.declared(Signatures.class,"nativeBind",void.class,List.class,boolean.class)==null,"no native");
        check(ExtraShape.declared(Signatures.class,"boxed",boolean.class)==null,"no boxed return");
        check(ExtraShape.declared(Child.class,"bind",void.class,List.class,boolean.class)==null,"inherited declaration must be selected explicitly");
        check(ExtraShape.declared(Signatures.class,"bind",void.class,List.class,null)==null,"missing parameter owner");
    }
    private static void detail() {
        String[] labels={"详情","评论 3.0万","精选"};boolean[] selected={true,false,false};
        check(ExtraShape.featured(labels,selected,0)==2,"only actual third featured");
        check(ExtraShape.featured(new String[]{"精选","詳情","評論3.4萬"},new boolean[]{false,false,true},2)==0,"never assume index");
        check(ExtraShape.featured(labels,new boolean[]{false,false,true},2)==-1,"swipe onto featured restores tab");
        check(ExtraShape.featured(labels,selected,2)==-1,"conflicting native selection");
        check(ExtraShape.featured(labels,selected,-1)==-1,"unproven pager selection");
        check(ExtraShape.featured(new String[]{"详情","评论及风险提醒","精选"},selected,0)==-1,"not a substring match");
        check(ExtraShape.featured(new String[]{"精选","评论","精选"},selected,0)==-1,"ambiguous name");
        check(ExtraShape.featured(new String[]{"首页","推荐","精选"},selected,0)==-1,"not the detail triple");
        check(ExtraShape.featured(new String[]{"详情","评论","精选","更多"},new boolean[4],0)==-1,"extra destination");
        CompatibleLayout.HideLease lease=new CompatibleLayout.HideLease(0,8);
        check(lease.next(0,true)==8&&lease.next(8,false)==0,"disable restores only a visible tab we hid");
        check(lease.next(8,true)==8&&lease.next(8,false)==8,"preexisting hidden tab stays hidden");
        check(lease.next(0,true)==8&&lease.next(4,false)==4,"preserve intervening host visibility");
    }
    private static final String[] LABELS={"安装记录","预约游戏","官方应用","应用双开","应用锁","权限管理","互联升级"};
    private static final class Menu {
        final String name; Menu(String name){this.name=name;}
        @Override public boolean equals(Object o){throw new AssertionError("never call host equals");}
        @Override public int hashCode(){throw new AssertionError("never call host hashCode");}
    }
    private static final ExtraShape.MenuName NAMES=x->x instanceof Menu?((Menu)x).name:null;
    private static final class Data implements ExtraShape.Data {
        List<?> current; int writes; boolean fail,copies,stableBacking;
        Data(List<?> list){current=list;}
        @Override public List<?> get(){return copies?new ArrayList<>(current):current;}
        @Override @SuppressWarnings("unchecked") public boolean set(List<?> values){
            if(fail)return false;writes++;if(stableBacking){List<Object> target=(List<Object>)current;target.clear();target.addAll(values);}else current=values;return true;
        }
    }
    private static void mine() {
        List<Object> source=new ArrayList<>();for(String s:LABELS)source.add(new Menu(s));Menu other=new Menu("应用升级");source.add(other);
        Data data=new Data(source);ExtraShape.Rows lease=new ExtraShape.Rows();
        for(int i=0;i<LABELS.length;i++){
            final int bits=1<<i;ExtraShape.Filter filter=rows->ExtraShape.mineRows(rows,NAMES,LABELS,bits);
            lease.reconcile(data,filter);check(lease.owned()&&data.current.size()==7&&data.current.get(6)==other,"filter the selected shortcut only");
            int k=0;for(int j=0;j<source.size();j++)if(j!=i)check(data.current.get(k++)==source.get(j),"original order/identity");
            int writes=data.writes;lease.reconcile(data,filter);check(data.writes==writes,"idempotent while attached");
        }
        lease.reconcile(data,null);check(!lease.owned()&&ExtraShape.sameRows(data.current,source)&&source.size()==8,"all switches off: original identity/order, input list intact");
        check(ExtraShape.mineRows(Arrays.asList(new Menu("应用锁"),new Menu("应用锁")),NAMES,LABELS,16)==null,"ambiguous shortcut");
        String[] row={"应用锁","安装记录","互联升级"};
        check(ExtraShape.standaloneShortcut("安装记录",row,1,LABELS)==0,"bound item and unique standalone title agree");
        check(ExtraShape.standaloneShortcut("安装记录",row,0,LABELS)==-1,"recycled slot has different bound label");
        check(ExtraShape.standaloneShortcut("安装记录",new String[]{"安装记录","安装记录"},0,LABELS)==-1,"duplicate row semantics");
        check(ExtraShape.standaloneShortcut("安装记录",new String[]{"安装记录","安装与安全"},0,LABELS)==-1,"unclassified action makes standalone row ambiguous");
        check(ExtraShape.mineRows(Arrays.asList(new Menu("安装记录"),new Object()),NAMES,LABELS,1)==null,"don't filter an untyped app/task list");
        check(ExtraShape.mineRows(Collections.nCopies(25,other),NAMES,LABELS,1)==null,"bounded menu scan");
        check(ExtraShape.mineRows(Collections.singletonList(new Menu("安装记录和风险提示")),NAMES,LABELS,1)==null,"not fuzzy");
        data=new Data(new ArrayList<>(source.subList(0,7)));data.stableBacking=true;
        lease.reconcile(data,rows->ExtraShape.mineRows(rows,NAMES,LABELS,127));check(lease.confirmedEmpty()&&data.current.isEmpty(),"only a verified all-hidden grid can collapse");
        lease.reconcile(data,null);check(!lease.confirmedEmpty()&&data.current.size()==7,"restore stable backing list");
    }
    private static final String HIST=ExtraShape.BEAN+"SearchHistoryComponent",HOT=ExtraShape.BEAN+"HorizontalHotWordsComponent",REL=ExtraShape.BEAN+"RelatedSearchComponent";
    private static ExtraShape.Filter history=rows->ExtraShape.historyRows(rows,item->ExtraShape.guidePart((String)item));
    public static class BaseBean { }
    public static class NamedBean extends BaseBean { }
    public static class OtherBean extends BaseBean { }
    public static class BaseComponent {
        BaseBean data; int reads; public BaseBean getDataBean(){reads++;return data;}
    }
    public static class GridComponent extends BaseComponent { }
    public static class OtherComponent extends BaseComponent { }
    public static class WrongGetter { public Object getDataBean(){throw new AssertionError("wrong generic return");} }
    private static void wrappers(){
        ExtraShape.MenuName access=x->x!=null&&x.getClass()==NamedBean.class?"权限管理":null;
        ExtraShape.MenuModels wrapped=new ExtraShape.MenuModels(access,BaseComponent.class,BaseBean.class);
        wrapped.add(GridComponent.class,NamedBean.class); GridComponent grid=new GridComponent();grid.data=new NamedBean();
        check("权限管理".equals(wrapped.name(grid)) && grid.reads==1,"unwrap the exact display component via typed getter");
        check("权限管理".equals(wrapped.name(grid.data)),"direct bean variant supported too");
        grid.data=new OtherBean();check(wrapped.name(grid)==null,"mismatched payload type");
        GridComponent subtype=new GridComponent(){};subtype.data=new NamedBean();check(wrapped.name(subtype)==null&&subtype.reads==0,"unverified wrapper subclass never invoked");
        OtherComponent reused=new OtherComponent();reused.data=new NamedBean();check(wrapped.name(reused)==null&&reused.reads==0,"unknown owner never unwrapped");
        ExtraShape.MenuModels changed=new ExtraShape.MenuModels(access,WrongGetter.class,BaseBean.class);
        changed.add(WrongGetter.class,NamedBean.class);check(changed.name(new WrongGetter())==null,"changed wrapper contract fails open");
    }
    private static void guide() {
        List<String> original=Arrays.asList(HOT,HIST,REL);ExtraShape.Rows lease=new ExtraShape.Rows();Data d=new Data(original);
        lease.reconcile(d,history);check(lease.owned()&&d.current.size()==1&&d.current.get(0)==HIST,"keep exact history instance without reading it");
        lease.reconcile(d,null);check(ExtraShape.sameRows(original,d.current),"restore hot/history/related native order");
        for(String unsafe:new String[]{ExtraShape.BEAN+"SearchTipsComponent",ExtraShape.BEAN+"SearchResultComponent","foreign.SearchHistoryComponent",null})
            check(history.select(Arrays.asList(HIST,HOT,unsafe))==null,"never drop unknown, result or warning");
        check(history.select(Arrays.asList(HOT,REL))==null&&history.select(Arrays.asList(HOT,HIST,HIST))==null,"missing or duplicate history is ambiguous");
        d=new Data(original);lease.reconcile(d,history);int once=d.writes;d.current=new ArrayList<>(d.current);lease.reconcile(d,null);
        check(!lease.owned()&&d.current.size()==1&&d.writes==once,"host republished even identical history objects in another list");
        d=new Data(new ArrayList<>(original));d.stableBacking=true;lease.reconcile(d,history);once=d.writes;lease.published();lease.reconcile(d,null);
        check(d.current.size()==1&&d.writes==once,"explicit host bind beats saved rows with identical backing and contents");
        d=new Data(new ArrayList<>(original));d.stableBacking=true;lease.reconcile(d,history);d.current.clear();lease.reconcile(d,null);
        check(d.current.isEmpty()&&!lease.owned(),"cleared history never resurrected");
        d=new Data(original);d.fail=true;lease.reconcile(d,history);check(!lease.owned()&&d.writes==0&&d.current==original,"broken adapter remains native");
        d=new Data(original);d.copies=true;lease.reconcile(d,history);check(!lease.owned()&&d.writes==0,"unstable getter supplies no ownership proof");
        check(history.select(Collections.nCopies(49,HOT))==null,"oversize/unrecognized guide rejected");
    }
    private static void endAndSecurity() {
        String prefix="com.xiaomi.market:id/",end=prefix+"load_more_load_end_view",txt=prefix+"tv_load_end",icon=prefix+"load_end_comment_img";
        check(ExtraShape.guideEnd(ExtraShape.GUIDE,end,txt,icon,2,true),"guide's native end display");
        check(!ExtraShape.guideEnd(ExtraShape.DETAIL,end,txt,icon,2,true),"same footer in a different page");
        check(!ExtraShape.guideEnd(ExtraShape.GUIDE,prefix+"load_more_load_fail_view",txt,icon,2,true),"fail/retry state");
        check(!ExtraShape.guideEnd(ExtraShape.GUIDE,end,"android:id/input",icon,2,true),"not an input");
        check(!ExtraShape.guideEnd(ExtraShape.GUIDE,end,txt,icon,3,true)&&!ExtraShape.guideEnd(ExtraShape.GUIDE,end,txt,icon,2,false),"changed shape or interactive label");
        check(!ExtraShape.guideEnd(ExtraShape.GUIDE,end,txt,"other:id/load_end_comment_img",2,true),"foreign ID not evidence");
        check(ExtraShape.safeDecoration("TOTAL_EXCELLENT",true,true,true,true),"only passive positive image with separate text");
        for(String risk:new String[]{"TOTAL_BAD","TOTAL_AVERAGE","TOTAL_GOOD","PENDING",null})check(!ExtraShape.safeDecoration(risk,true,true,true,true),"unknown/less than excellent statuses unaffected");
        for(int flags=0;flags<15;flags++)check(!ExtraShape.safeDecoration("TOTAL_EXCELLENT",(flags&1)!=0,(flags&2)!=0,(flags&4)!=0,(flags&8)!=0),"no progress, ambiguous/inaccessible/dedicated risk imagery");
    }
    public static void main(String[] args){signatures();detail();mine();wrappers();guide();endAndSecurity();System.out.println("ExtraShape: "+checks+" checks passed");}
}
