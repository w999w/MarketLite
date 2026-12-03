import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.zip.*;

/** Offline maintenance tool, NOT part of the module. JDK 8 / Android app_process.
 * Reads an APK as a zip; never loads host classes, invokes app functions, or reads app data.
 * On a device it prints only fixed-scope method signatures, linkage labels and fingerprints;
 * it never writes a dex, resources, preferences or a dump of host instructions. */
public final class OfficialFeatureAudit {
    private static final String M = "Lcom/xiaomi/market/", F = M+"business_ui/settings/function/FunctionSettingsFragment",
        U = M+"util/SettingsUtils;", H = M+"business_ui/settings/PreferenceHelperKt;", P = M+"util/PrefUtils;",
        O = M+"util/OrchardEntranceManager;", B = M+"util/eventbus/EventBusWrapper;", S=M+"common/component/componentbeans/SettingChangedEvent;",
        C=M+"model/PageConfig;";
    private static final String[] KEYS={"pref_key_orchard","pref_key_need_welfare","pref_key_h5_topic","pref_key_quick_app","pref_key_global_net","pref_key_short_play","pref_key_support_game_lottery"};
    private static boolean in(String s, String... list) { for (String x:list) if (s.equals(x)) return true; return false; }
    private static boolean owner(String c){return in(c,U,H,P,O,B,S,C,F+";",F+"$WelfareSettingsData;",F+"$OrchardSwitchChangedData;");}
    private static boolean method(String c,String n) {
        if(c.equals(U)) return in(n,"isOrchardEnabled","setOrchardEnabled","needBlockWelfare","setNeedBlockWelfare","isH5TopicEnabled","setH5TopicEnabled","isQuickAppEnabled","setQuickAppEnabled","isGlobalNetEnabled","setGlobalNetEnabled","supportGameLottery","setSupportGameLottery");
        if(c.equals(H))return in(n,"onPreferenceKeyChange","onPreferenceKeyClick","refreshTabs");
        if(c.equals(F+";"))return in(n,"onCreatePreferences","onPreferenceChange","onPreferenceClick","initSettingSwitch","initSettingSwitch$default","onPause","onStop");
        if(c.equals(O))return in(n,"isOrchardSupported","isSwitchVisible");
        if(c.equals(C))return in(n,"get","useShortplayTab");
        if(c.equals(P))return in(n,"getBoolean","setBoolean","getSharedPrefFromParams","getSharedPref","getDefaultSharedPreferencesName");
        return c.equals(B)?n.equals("post"):n.equals("<init>");
    }
    private final byte[] raw; private final ByteBuffer b;
    private OfficialFeatureAudit(byte[] raw){this.raw=raw;b=ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);}
    private int i(int at){return b.getInt(at);} private int h(int at){return b.getShort(at)&65535;}
    private int leb(int[] at){int v=0;for(int s=0;s<35;s+=7){int a=raw[at[0]++]&255;v|=(a&127)<<s;if(a<128)return v;}throw new IllegalArgumentException("leb");}
    private String string(int n){int[] at={i(i(60)+4*n)};leb(at);int p=at[0];while(raw[p]!=0)p++;return new String(raw,at[0],p-at[0],StandardCharsets.UTF_8);}
    private String type(int n){return string(i(i(68)+n*4));}
    private String field(int n){int a=i(84)+8*n;return type(h(a))+"->"+string(i(a+4))+":"+type(h(a+2));}
    private String meth(int n){int a=i(92)+8*n,p=i(76)+12*h(a+2),q=i(p+8);StringBuilder s=new StringBuilder(type(h(a))).append("->").append(string(i(a+4))).append('(');if(q!=0)for(int j=0;j<i(q);j++)s.append(type(h(q+4+j*2)));return s.append(')').append(type(i(p+4))).toString();}
    private int width(int p,int a){int op=a&255;
        if(op==0 && a!=0){if(a==0x100)return 4+2*h(p+2);if(a==0x200)return 2+4*h(p+2);if(a==0x300)return 4+(h(p+2)*i(p+4)+1)/2;throw new IllegalArgumentException("payload");}
        if(op==0x18)return 5;if(op==0xfa||op==0xfb)return 4;
        if(inInt(op,0x03,0x06,0x09,0x14,0x17,0x1b,0x24,0x25,0x26,0x2a,0x2b,0x2c,0xfc,0xfd)||(op>=0x6e&&op<=0x72)||(op>=0x74&&op<=0x78))return 3;
        if(inInt(op,0x02,0x05,0x08,0x13,0x15,0x16,0x19,0x1a,0x1c,0x1f,0x20,0x22,0x23,0x29,0xfe,0xff)||(op>=0x2d&&op<=0x3d)||(op>=0x44&&op<=0x6d)||(op>=0x90&&op<=0xaf)||(op>=0xd0&&op<=0xe2))return 2;
        return 1;
    }
    private static boolean inInt(int op,int... xs){for(int x:xs)if(op==x)return true;return false;}
    private static final class Ins {int op,at,branch=Integer.MIN_VALUE;String ref,token;}
    private List<Ins> readCode(int c){List<Ins> list=new ArrayList<>();int end=i(c+12);if(end>16000)throw new IllegalArgumentException("method size");
        for(int x=0;x<end;){int p=c+16+2*x,a=h(p),op=a&255,w=width(p,a);if(w<1||x+w>end)throw new IllegalArgumentException("width");Ins e=new Ins();e.at=x;e.op=op;String ref=null;int idx=w>=2?h(p+2):0;
            if(op==0x1a||op==0x1b)ref=string(op==0x1a?idx:i(p+2));
            else if(inInt(op,0x1c,0x1f,0x20,0x22,0x23,0x24,0x25))ref=type(idx);
            else if(op>=0x52&&op<=0x6d)ref=field(idx);
            else if((op>=0x6e&&op<=0x72)||(op>=0x74&&op<=0x78))ref=meth(idx);
            else if(op==0x28)e.branch=x+(byte)(a>>8);else if(op==0x29||(op>=0x32&&op<=0x3d))e.branch=x+(short)idx;else if(op==0x2a||op==0x2b||op==0x2c||op==0x26)e.branch=x+i(p+2);
            StringBuilder t=new StringBuilder();t.append(Integer.toHexString(op==0x1b?(a&0xff00)|0x1a:op==0x28?op:a));
            if(ref!=null){t.append('=').append(ref);if(w==3&&op!=0x1b)t.append(',').append(h(p+4));}
            else if(e.branch==Integer.MIN_VALUE)for(int j=1;j<w;j++)t.append(',').append(h(p+j*2));
            e.ref=ref;e.token=t.toString();list.add(e);x+=w;
        }return list;
    }
    private static int index(List<Ins> xs,int target){for(int k=0;k<xs.size();k++)if(xs.get(k).at==target)return k;throw new IllegalArgumentException("jump");}
    private static String digest(List<Ins> xs,int lo,int hi,int tries)throws Exception{
        StringBuilder all=new StringBuilder().append(tries);for(int n=lo;n<hi;n++){Ins e=xs.get(n);all.append('|').append(e.token);if(e.branch!=Integer.MIN_VALUE){int dest=index(xs,e.branch);all.append('@').append(dest<lo||dest>=hi?"out":Integer.toString(dest-lo));}}
        byte[] hash=MessageDigest.getInstance("SHA-256").digest(all.toString().getBytes(StandardCharsets.UTF_8));StringBuilder s=new StringBuilder();for(byte x:hash)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();
    }
    private static boolean has(Ins x,String part){return x.ref!=null&&x.ref.contains(part);}
    private static String marker(String r){if(r==null)return null;if(in(r,KEYS))return r;
        if(r.equals("com.xiaomi.market_preferences"))return r;
        int arrow=r.indexOf("->");if(arrow>0){String c=r.substring(0,arrow),n=r.substring(arrow+2);int sep=n.indexOf('(');if(sep>0){n=n.substring(0,sep);if(owner(c)&&method(c,n)||in(n,"setChecked","isChecked","setVisible","setOnPreferenceChangeListener","addPreferencesFromResource","getDefaultSharedPreferences","getSharedPreferences","putBoolean","getBoolean","setBoolean","updateTabs"))return n;}
            else if(c.equals(U)&&(n.startsWith("cache")||n.startsWith("cached")))return n.split(":")[0];}
        if(r.endsWith("$WelfareSettingsData;"))return "new:WelfareSettingsData";if(r.endsWith("$OrchardSwitchChangedData;"))return "new:OrchardSwitchChangedData";if(r.equals(S))return "new:SettingChangedEvent";return null;
    }
    private void span(String label,List<Ins> xs,int lo,int hi,int tries)throws Exception{StringBuilder names=new StringBuilder();for(int k=lo;k<hi;k++){String m=marker(xs.get(k).ref);if(m!=null)names.append(' ').append(m);}System.out.println(label+" "+digest(xs,lo,hi,tries)+names);}
    private void audit(String c,String n,String sig,int flags,int at)throws Exception{if(at==0)return;List<Ins> xs=readCode(at);int lo=0,tries=h(at+6);
        for(int j=0;j+1<Math.min(36,xs.size());j++)if(has(xs.get(j),"PatchProxyResult;->isSupported:Z")&&xs.get(j+1).op==0x38){lo=index(xs,xs.get(j+1).branch);break;}
        if(in(n,"onCreatePreferences","onPreferenceKeyChange","onPreferenceKeyClick")){
            System.out.println(sig+" "+Integer.toHexString(flags)+" "+digest(xs,lo,xs.size(),tries));
            for(String key:KEYS){for(int j=lo;j<xs.size();j++){if(!key.equals(xs.get(j).ref))continue;int end=j+1,start=j;
                if(n.equals("onPreferenceKeyChange")||n.equals("onPreferenceKeyClick")){while(end<xs.size()&&!(xs.get(end).op>=0x0e&&xs.get(end).op<=0x11))end++;if(end<xs.size())end++;}
                else if(in(key,KEYS[0],KEYS[2],KEYS[3],KEYS[4])){String getter=key.equals(KEYS[0])?"isOrchardEnabled(":key.equals(KEYS[2])?"isH5TopicEnabled(":key.equals(KEYS[3])?"isQuickAppEnabled(":"isGlobalNetEnabled(";while(start>lo&&j-start<24&&!has(xs.get(start),"->"+getter))start--;while(end<xs.size()&&!has(xs.get(end),"->initSettingSwitch"))end++;if(end<xs.size())end++;}
                else {while(end<xs.size()&&(xs.get(end).ref==null||!xs.get(end).ref.startsWith("pref_key_")))end++;}
                span("  "+n+" "+key,xs,start,end,tries);break;}}
        }else span(sig+" "+Integer.toHexString(flags),xs,lo,xs.size(),tries);
    }
    private void scan()throws Exception{for(int j=0;j<i(96);j++){int o=i(100)+j*32;String c=type(i(o));if(!owner(c))continue;int[] p={i(o+24)};if(p[0]==0)continue;int a=leb(p),b=leb(p),d=leb(p),v=leb(p);for(int k=0;k<(a+b)*2;k++)leb(p);for(int count:new int[]{d,v}){int idx=0;for(int k=0;k<count;k++){idx+=leb(p);int fl=leb(p),code=leb(p),slot=i(92)+8*idx;String n=string(i(slot+4));if(method(c,n))audit(c,n,meth(idx),fl,code);}}}}
    public static void main(String[] args)throws Exception{if(args.length!=1)throw new IllegalArgumentException("path to market APK only");try(ZipFile z=new ZipFile(args[0])){int count=0;long total=0;for(Enumeration<? extends ZipEntry> it=z.entries();it.hasMoreElements();){ZipEntry e=it.nextElement();if(!e.getName().matches("classes([0-9]+)?[.]dex"))continue;long size=e.getSize();if(++count>16||size<112||size>64000000||(total+=size)>360000000)throw new IllegalArgumentException("apk bound");byte[] buf=new byte[(int)size];try(DataInputStream in=new DataInputStream(z.getInputStream(e))){in.readFully(buf);}new OfficialFeatureAudit(buf).scan();}}}
}
