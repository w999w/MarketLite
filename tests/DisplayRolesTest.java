package io.github.marketlite;
import java.util.Map;
import java.lang.reflect.Method;
public final class DisplayRolesTest {
 static class Detail {boolean getShowAds(){return true;} boolean canDisplayTopBanner(){return true;} boolean showTopVideo(){return true;} boolean shouldDisplayTopVideo(){return true;} boolean downloadAds(){return true;} boolean isAdapterReady(){return true;} boolean showAds(int id){return true;} String showRecommend(){return "";} }
 static class Splash {boolean needShowSplash(){return true;} boolean canShowSplash(){return true;} boolean canRequestSplash(){return true;}}
 static class Screen {}
 static class WithScreen {boolean canShowSplash(Screen v){return true;} boolean needShowSplash(Object v){return true;}}
 static class FloatView {void parseAndShow(String a,String b){} void parseIntent(String a,String b){} }
 static void ok(boolean x){if(!x)throw new AssertionError();}
 public static void main(String[] args){
  Map<DisplayRoles.Role,Method> d=DisplayRoles.displayQueries(Detail.class,false);ok(d.size()==2);ok(d.containsKey(DisplayRoles.Role.DETAIL_PROMO));ok(d.containsKey(DisplayRoles.Role.DETAIL_BANNER));ok(!d.containsKey(DisplayRoles.Role.DETAIL_VIDEO));
  ok(DisplayRoles.displayQueries(WithScreen.class,true,Screen.class).size()==1);ok(DisplayRoles.displayQueries(WithScreen.class,false,Screen.class).isEmpty());
  ok(DisplayRoles.displayQueries(Splash.class,true).size()==2);ok(DisplayRoles.role("isAdDownloadAllowed",false,true)==null);ok(DisplayRoles.role("showSecurityRecommendation",false,true)==null);
  ok(DisplayRoles.uniqueAction(FloatView.class,"parse and show",String.class,String.class)!=null);ok(DisplayRoles.uniqueAction(FloatView.class,"parse and show",String.class)==null);ok(DisplayRoles.uniqueAction(FloatView.class,"parse .*",String.class,String.class)==null);
  System.out.println("DisplayRoles: semantic variants, ambiguity, return/signature, negative controls passed");
 }
}
