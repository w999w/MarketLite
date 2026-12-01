package io.github.marketlite;
public final class ReleaseVersionTest {
    public static void main(String[] args){
        check("v0.4.1-alpha","0.4.0-alpha",1);
        check("v0.4.1-alpha","0.4.1-alpha",0);
        check("0.4.1","v0.4.1-rc2",1);
        check("0.4.1-alpha2","v0.4.1-alpha10",-1);
        check("0.10.0-beta","v0.9.9",1);
        if(ReleaseVersion.valid("not-a-release"))throw new AssertionError();
        if(!ReleaseVersion.display("v1.2.1").equals(ReleaseVersion.display("1.2.1")))throw new AssertionError("tag prefix");
        if(!ReleaseVersion.stable("v1.2.1")||ReleaseVersion.stable("v1.3.0-alpha"))throw new AssertionError("stable releases");
        if(!ReleaseVersion.updateTitle("1.2.1","v1.2.1").equals("已是最新版本"))throw new AssertionError("equal");
        if(!ReleaseVersion.updateTitle("1.2.1","v1.2.0").equals("当前安装版本高于发布版"))throw new AssertionError("ahead");
        if(!ReleaseVersion.updateTitle("1.2.0","v1.2.1").equals("发现新版本"))throw new AssertionError("update");
        if(!ReleaseVersion.updateTitle(null,"v1.2.1").equals("无法比较版本"))throw new AssertionError("unknown");
        System.out.println("ReleaseVersion: 12 checks passed");
    }
    private static void check(String a,String b,int expected){if(Integer.signum(ReleaseVersion.compare(a,b))!=expected)throw new AssertionError(a+" vs "+b);}
}
